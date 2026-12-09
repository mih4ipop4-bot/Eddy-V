#include <jni.h>
#include <android/log.h>
#include <oboe/Oboe.h>

#include <array>
#include <atomic>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <memory>
#include <mutex>
#include <vector>

namespace {
constexpr char kTag[] = "NativeAudioEngine";
constexpr int kMaxTracks = 16;
constexpr double kSecondsPerBar = 2.0; // 120 BPM, 4/4
constexpr double kPi = 3.14159265358979323846;

// ---------------------------------------------------------------------------
// Stage 4 DSP design (see STAGE4-MIXER-DSP-AUTOMATION.md)
// Signal chain per track, all in the Oboe callback (real-time thread):
//   PCM sample -> 3-band EQ -> linked stereo compressor -> fader volume/pan
//              -> delay (insert, wet/dry mix) -> reverb (parallel send)
//              -> stereo bus -> master gain -> soft saturation.
// No allocation happens in the callback: delay/reverb buffers are allocated
// once in startTone(), after the stream sample rate is known. Parameters are
// atomics written from JNI; volume/pan/mix/send are one-pole smoothed per
// frame so slider moves never zipper/click. EQ coefficients are recomputed
// once per audio block, only when a parameter version changes.
// ---------------------------------------------------------------------------

struct TrackAudio {
    std::vector<float> samples; // interleaved normalized float PCM
    int channels = 1;
    int sampleRate = 48000;
    double startSeconds = 0.0;
};

// --- RBJ biquad (Direct Form II transposed). Coefficients are set from the
// --- UI thread's parameter version; z1/z2 live only on the audio thread.
struct Biquad {
    float b0 = 1.0f, b1 = 0.0f, b2 = 0.0f, a1 = 0.0f, a2 = 0.0f;
    float z1 = 0.0f, z2 = 0.0f;
    void reset() { z1 = 0.0f; z2 = 0.0f; }
    float process(float x) {
        const float y = b0 * x + z1;
        z1 = b1 * x - a1 * y + z2;
        z2 = b2 * x - a2 * y;
        return y;
    }
};

void setLowShelf(Biquad& q, double sampleRate, double gainDb) {
    const double w0 = 2.0 * kPi * 200.0 / sampleRate;
    const double a = std::pow(10.0, gainDb / 40.0);
    const double alpha = std::sin(w0) / 2.0 * std::sqrt((a + 1.0 / a) * (1.0 - 1.0) + 2.0);
    const double cosW = std::cos(w0);
    const double sqrtA = std::sqrt(a);
    const double b0 = a * ((a + 1.0) - (a - 1.0) * cosW + 2.0 * sqrtA * alpha);
    const double b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW);
    const double b2 = a * ((a + 1.0) - (a - 1.0) * cosW - 2.0 * sqrtA * alpha);
    const double a0 = (a + 1.0) + (a - 1.0) * cosW + 2.0 * sqrtA * alpha;
    const double a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW);
    const double a2 = (a + 1.0) + (a - 1.0) * cosW - 2.0 * sqrtA * alpha;
    q.b0 = static_cast<float>(b0 / a0); q.b1 = static_cast<float>(b1 / a0); q.b2 = static_cast<float>(b2 / a0);
    q.a1 = static_cast<float>(a1 / a0); q.a2 = static_cast<float>(a2 / a0);
}

void setHighShelf(Biquad& q, double sampleRate, double gainDb) {
    const double w0 = 2.0 * kPi * 4000.0 / sampleRate;
    const double a = std::pow(10.0, gainDb / 40.0);
    const double alpha = std::sin(w0) / 2.0 * std::sqrt((a + 1.0 / a) * (1.0 - 1.0) + 2.0);
    const double cosW = std::cos(w0);
    const double sqrtA = std::sqrt(a);
    const double b0 = a * ((a + 1.0) + (a - 1.0) * cosW + 2.0 * sqrtA * alpha);
    const double b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW);
    const double b2 = a * ((a + 1.0) + (a - 1.0) * cosW - 2.0 * sqrtA * alpha);
    const double a0 = (a + 1.0) - (a - 1.0) * cosW + 2.0 * sqrtA * alpha;
    const double a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW);
    const double a2 = (a + 1.0) - (a - 1.0) * cosW - 2.0 * sqrtA * alpha;
    q.b0 = static_cast<float>(b0 / a0); q.b1 = static_cast<float>(b1 / a0); q.b2 = static_cast<float>(b2 / a0);
    q.a1 = static_cast<float>(a1 / a0); q.a2 = static_cast<float>(a2 / a0);
}

void setPeaking(Biquad& q, double sampleRate, double gainDb) {
    const double w0 = 2.0 * kPi * 1000.0 / sampleRate;
    const double a = std::pow(10.0, gainDb / 40.0);
    const double alpha = std::sin(w0) / (2.0 * 1.0); // Q = 1.0
    const double cosW = std::cos(w0);
    const double b0 = 1.0 + alpha * a;
    const double b1 = -2.0 * cosW;
    const double b2 = 1.0 - alpha * a;
    const double a0 = 1.0 + alpha / a;
    const double a1 = -2.0 * cosW;
    const double a2 = 1.0 - alpha / a;
    q.b0 = static_cast<float>(b0 / a0); q.b1 = static_cast<float>(b1 / a0); q.b2 = static_cast<float>(b2 / a0);
    q.a1 = static_cast<float>(a1 / a0); q.a2 = static_cast<float>(a2 / a0);
}

// Per-track DSP state. Only the audio callback touches this (plus the
// one-time buffer allocation in startTone, while the stream is stopped).
struct TrackDspState {
    float smoothVolume = 0.85f;
    float smoothPan = 0.0f;
    float smoothDelayMix = 0.0f;
    float smoothReverbSend = 0.0f;
    int eqVersionSeen = -1;
    Biquad eqL[3]; // low shelf (200 Hz), peaking (1 kHz), high shelf (4 kHz)
    Biquad eqR[3];
    float compEnv = 0.0f;
    float compGainDb = 0.0f;
    // Delay (insert): one circular buffer per channel.
    std::vector<float> delayL, delayR;
    size_t delayWrite = 0;
    // Reverb (parallel send, mono network): 4 feedback combs + 2 allpasses.
    std::vector<float> comb[4];
    size_t combWrite[4] = {0, 0, 0, 0};
    float combLp[4] = {0.0f, 0.0f, 0.0f, 0.0f};
    std::vector<float> allpass[2];
    size_t allpassWrite[2] = {0, 0};
    void resetFilters() {
        for (int i = 0; i < 3; ++i) { eqL[i].reset(); eqR[i].reset(); }
        compEnv = 0.0f; compGainDb = 0.0f;
        delayWrite = 0;
        for (int i = 0; i < 4; ++i) { combWrite[i] = 0; combLp[i] = 0.0f; }
        for (int i = 0; i < 2; ++i) allpassWrite[i] = 0;
    }
};

std::array<std::shared_ptr<TrackAudio>, kMaxTracks> gTrackAudio;
std::array<std::atomic<float>, kMaxTracks> gTrackVolumes = {
    0.85f, 0.85f, 0.85f, 0.85f, 0.85f, 0.85f, 0.85f, 0.85f,
    0.85f, 0.85f, 0.85f, 0.85f, 0.85f, 0.85f, 0.85f, 0.85f
};
std::array<std::atomic<bool>, kMaxTracks> gTrackMutes = {
    false, false, false, false, false, false, false, false,
    false, false, false, false, false, false, false, false
};
std::array<std::atomic<bool>, kMaxTracks> gTrackSolos = {
    false, false, false, false, false, false, false, false,
    false, false, false, false, false, false, false, false
};
std::array<std::atomic<float>, kMaxTracks> gTrackPans = {
    0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f,
    0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f
};
std::atomic<float> gMasterVolume{0.9f};
std::atomic<double> gPlaybackSeconds{0.0};

// Stage 4 effect parameters (atomics, written from JNI).
std::array<std::atomic<float>, kMaxTracks> gEqLow = {
    0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f
};
std::array<std::atomic<float>, kMaxTracks> gEqMid = {
    0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f
};
std::array<std::atomic<float>, kMaxTracks> gEqHigh = {
    0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f
};
std::array<std::atomic<bool>, kMaxTracks> gEqEnabled = {
    false, false, false, false, false, false, false, false,
    false, false, false, false, false, false, false, false
};
std::array<std::atomic<float>, kMaxTracks> gCompThreshold = {
    -18.f, -18.f, -18.f, -18.f, -18.f, -18.f, -18.f, -18.f,
    -18.f, -18.f, -18.f, -18.f, -18.f, -18.f, -18.f, -18.f
};
std::array<std::atomic<float>, kMaxTracks> gCompRatio = {
    4.f, 4.f, 4.f, 4.f, 4.f, 4.f, 4.f, 4.f,
    4.f, 4.f, 4.f, 4.f, 4.f, 4.f, 4.f, 4.f
};
std::array<std::atomic<float>, kMaxTracks> gCompMakeup = {
    0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f
};
std::array<std::atomic<bool>, kMaxTracks> gCompEnabled = {
    false, false, false, false, false, false, false, false,
    false, false, false, false, false, false, false, false
};
std::array<std::atomic<float>, kMaxTracks> gReverbSend = {
    0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f
};
std::array<std::atomic<bool>, kMaxTracks> gReverbEnabled = {
    false, false, false, false, false, false, false, false,
    false, false, false, false, false, false, false, false
};
std::array<std::atomic<float>, kMaxTracks> gDelayTimeMs = {
    250.f, 250.f, 250.f, 250.f, 250.f, 250.f, 250.f, 250.f,
    250.f, 250.f, 250.f, 250.f, 250.f, 250.f, 250.f, 250.f
};
std::array<std::atomic<float>, kMaxTracks> gDelayFeedback = {
    0.35f, 0.35f, 0.35f, 0.35f, 0.35f, 0.35f, 0.35f, 0.35f,
    0.35f, 0.35f, 0.35f, 0.35f, 0.35f, 0.35f, 0.35f, 0.35f
};
std::array<std::atomic<float>, kMaxTracks> gDelayMix = {
    0.3f, 0.3f, 0.3f, 0.3f, 0.3f, 0.3f, 0.3f, 0.3f,
    0.3f, 0.3f, 0.3f, 0.3f, 0.3f, 0.3f, 0.3f, 0.3f
};
std::array<std::atomic<bool>, kMaxTracks> gDelayEnabled = {
    false, false, false, false, false, false, false, false,
    false, false, false, false, false, false, false, false
};
// Bumped from every FX setter so the callback recomputes EQ coefficients.
std::array<std::atomic<int>, kMaxTracks> gFxVersion = {
    0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
};
// Real VU levels (smoothed peaks, written by the callback, read via JNI).
std::array<std::atomic<float>, kMaxTracks> gTrackLevels = {
    0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f, 0.f
};
std::atomic<float> gMasterLevel{0.0f};

std::array<TrackDspState, kMaxTracks> gDsp;
float gSmoothMaster = 0.9f;
int gStreamSampleRate = 48000;

std::mutex gStreamMutex;
std::shared_ptr<oboe::AudioStream> gStream;

// Allocates delay/reverb buffers for the stream sample rate. Called only
// from startTone() while the stream is stopped, never in the callback.
void allocateDspBuffers(int sampleRate) {
    gStreamSampleRate = std::clamp(sampleRate, 8000, 96000);
    const double scale = static_cast<double>(gStreamSampleRate) / 48000.0;
    const size_t delaySize = static_cast<size_t>(std::ceil(0.6 * gStreamSampleRate)) + 1; // 600 ms max
    const size_t combLen[4] = {
        static_cast<size_t>(std::max(1.0, 1116.0 * scale)),
        static_cast<size_t>(std::max(1.0, 1188.0 * scale)),
        static_cast<size_t>(std::max(1.0, 1277.0 * scale)),
        static_cast<size_t>(std::max(1.0, 1356.0 * scale)),
    };
    const size_t apLen[2] = {
        static_cast<size_t>(std::max(1.0, 556.0 * scale)),
        static_cast<size_t>(std::max(1.0, 441.0 * scale)),
    };
    for (int t = 0; t < kMaxTracks; ++t) {
        TrackDspState& d = gDsp[t];
        d.delayL.assign(delaySize, 0.0f);
        d.delayR.assign(delaySize, 0.0f);
        for (int i = 0; i < 4; ++i) d.comb[i].assign(combLen[i], 0.0f);
        for (int i = 0; i < 2; ++i) d.allpass[i].assign(apLen[i], 0.0f);
        d.resetFilters();
        d.eqVersionSeen = -1; // force EQ coefficient recompute on next block
    }
    gSmoothMaster = gMasterVolume.load(std::memory_order_relaxed);
}

class PcmCallback final : public oboe::AudioStreamDataCallback {
public:
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* audioData, int32_t numFrames) override {
        if (!stream || !audioData || numFrames <= 0) return oboe::DataCallbackResult::Stop;
        const int channels = stream->getChannelCount();
        const int sampleRate = stream->getSampleRate();
        if (channels <= 0 || sampleRate <= 0) return oboe::DataCallbackResult::Stop;
        auto* out = static_cast<float*>(audioData);
        std::fill(out, out + static_cast<size_t>(numFrames) * channels, 0.0f);

        std::array<std::shared_ptr<TrackAudio>, kMaxTracks> tracks;
        for (int i = 0; i < kMaxTracks; ++i) tracks[i] = std::atomic_load_explicit(&gTrackAudio[i], std::memory_order_acquire);

        // Solo: if any track is soloed, non-solo tracks are silent.
        bool anySolo = false;
        for (int i = 0; i < kMaxTracks; ++i) {
            if (gTrackSolos[i].load(std::memory_order_relaxed)) { anySolo = true; break; }
        }

        // Per-block EQ coefficient refresh (only for tracks whose FX changed).
        for (int t = 0; t < kMaxTracks; ++t) {
            TrackDspState& d = gDsp[t];
            const int version = gFxVersion[t].load(std::memory_order_relaxed);
            if (version != d.eqVersionSeen) {
                d.eqVersionSeen = version;
                const double low = std::clamp(gEqLow[t].load(std::memory_order_relaxed), -12.0f, 12.0f);
                const double mid = std::clamp(gEqMid[t].load(std::memory_order_relaxed), -12.0f, 12.0f);
                const double high = std::clamp(gEqHigh[t].load(std::memory_order_relaxed), -12.0f, 12.0f);
                for (int c = 0; c < 2; ++c) {
                    Biquad* eq = (c == 0) ? d.eqL : d.eqR;
                    setLowShelf(eq[0], sampleRate, low);
                    setPeaking(eq[1], sampleRate, mid);
                    setHighShelf(eq[2], sampleRate, high);
                }
            }
        }

        const float compAttack = 1.0f - std::exp(-1.0f / (0.003f * static_cast<float>(sampleRate)));
        const float compRelease = 1.0f - std::exp(-1.0f / (0.150f * static_cast<float>(sampleRate)));
        const float peakDecay = 0.9995f; // VU falloff per frame

        double time = gPlaybackSeconds.load(std::memory_order_relaxed);
        const double timeStep = 1.0 / static_cast<double>(sampleRate);
        const float masterTarget = std::clamp(gMasterVolume.load(std::memory_order_relaxed), 0.0f, 1.5f);

        for (int frame = 0; frame < numFrames; ++frame, time += timeStep) {
            float left = 0.0f;
            float right = 0.0f;
            for (int t = 0; t < kMaxTracks; ++t) {
                const auto& audio = tracks[t];
                if (!audio || audio->samples.empty() || gTrackMutes[t].load(std::memory_order_relaxed)) continue;
                if (anySolo && !gTrackSolos[t].load(std::memory_order_relaxed)) continue;
                const double sourceFrame = (time - audio->startSeconds) * audio->sampleRate;
                if (sourceFrame < 0.0) continue;
                const size_t frame0 = static_cast<size_t>(sourceFrame);
                const size_t totalFrames = audio->samples.size() / static_cast<size_t>(audio->channels);
                if (frame0 >= totalFrames) continue;
                const size_t frame1 = std::min(frame0 + 1, totalFrames - 1);
                const float frac = static_cast<float>(sourceFrame - static_cast<double>(frame0));
                const size_t i0 = frame0 * static_cast<size_t>(audio->channels);
                const size_t i1 = frame1 * static_cast<size_t>(audio->channels);
                const float s0l = audio->samples[i0];
                const float s1l = audio->samples[i1];
                float sampleL = s0l + (s1l - s0l) * frac;
                float sampleR = sampleL;
                if (audio->channels > 1) {
                    const float s0r = audio->samples[i0 + 1];
                    const float s1r = audio->samples[i1 + 1];
                    sampleR = s0r + (s1r - s0r) * frac;
                }

                TrackDspState& d = gDsp[t];

                // --- EQ (3 bands, per channel) ---
                if (gEqEnabled[t].load(std::memory_order_relaxed)) {
                    for (int b = 0; b < 3; ++b) sampleL = d.eqL[b].process(sampleL);
                    for (int b = 0; b < 3; ++b) sampleR = d.eqR[b].process(sampleR);
                }

                // --- Compressor (stereo-linked envelope) ---
                if (gCompEnabled[t].load(std::memory_order_relaxed)) {
                    const float peak = std::max(std::fabs(sampleL), std::fabs(sampleR));
                    const float coeff = peak > d.compEnv ? compAttack : compRelease;
                    d.compEnv += (peak - d.compEnv) * coeff;
                    const float envDb = 20.0f * std::log10(d.compEnv + 1e-6f);
                    const float threshold = std::clamp(gCompThreshold[t].load(std::memory_order_relaxed), -40.0f, 0.0f);
                    const float ratio = std::max(1.0f, gCompRatio[t].load(std::memory_order_relaxed));
                    float targetGainDb = 0.0f;
                    if (envDb > threshold) targetGainDb = threshold + (envDb - threshold) / ratio - envDb;
                    const float gainCoeff = targetGainDb < d.compGainDb ? compAttack : compRelease;
                    d.compGainDb += (targetGainDb - d.compGainDb) * gainCoeff;
                    const float makeup = std::clamp(gCompMakeup[t].load(std::memory_order_relaxed), 0.0f, 24.0f);
                    const float gain = std::pow(10.0f, (d.compGainDb + makeup) / 20.0f);
                    sampleL *= gain;
                    sampleR *= gain;
                }

                // --- Fader volume / pan (smoothed, no zipper noise) ---
                const float volTarget = std::clamp(gTrackVolumes[t].load(std::memory_order_relaxed), 0.0f, 1.5f);
                const float panTarget = std::clamp(gTrackPans[t].load(std::memory_order_relaxed), -1.0f, 1.0f);
                d.smoothVolume += (volTarget - d.smoothVolume) * 0.002f;
                d.smoothPan += (panTarget - d.smoothPan) * 0.002f;
                const float gainL = d.smoothPan > 0.0f ? 1.0f - d.smoothPan : 1.0f;
                const float gainR = d.smoothPan < 0.0f ? 1.0f + d.smoothPan : 1.0f;
                sampleL *= d.smoothVolume * gainL;
                sampleR *= d.smoothVolume * gainR;

                // --- Delay (insert, wet/dry mix, smoothed) ---
                if (gDelayEnabled[t].load(std::memory_order_relaxed) && !d.delayL.empty()) {
                    const float mixTarget = std::clamp(gDelayMix[t].load(std::memory_order_relaxed), 0.0f, 1.0f);
                    d.smoothDelayMix += (mixTarget - d.smoothDelayMix) * 0.001f;
                    const float feedback = std::clamp(gDelayFeedback[t].load(std::memory_order_relaxed), 0.0f, 0.8f);
                    const float timeMs = std::clamp(gDelayTimeMs[t].load(std::memory_order_relaxed), 0.0f, 600.0f);
                    const size_t size = d.delayL.size();
                    size_t delaySamples = static_cast<size_t>(timeMs * sampleRate / 1000.0f);
                    if (delaySamples < 1) delaySamples = 1; // 0 ms = ~no delay, not a full buffer
                    if (delaySamples >= size) delaySamples = size - 1;
                    const size_t readPos = (d.delayWrite + size - delaySamples) % size;
                    const float wetL = d.delayL[readPos];
                    const float wetR = d.delayR[readPos];
                    d.delayL[d.delayWrite] = sampleL + wetL * feedback;
                    d.delayR[d.delayWrite] = sampleR + wetR * feedback;
                    d.delayWrite = (d.delayWrite + 1) % size;
                    sampleL = sampleL * (1.0f - d.smoothDelayMix) + wetL * d.smoothDelayMix;
                    sampleR = sampleR * (1.0f - d.smoothDelayMix) + wetR * d.smoothDelayMix;
                }

                // --- Reverb (parallel send: mono comb network, wet added) ---
                if (gReverbEnabled[t].load(std::memory_order_relaxed) && !d.comb[0].empty()) {
                    const float sendTarget = std::clamp(gReverbSend[t].load(std::memory_order_relaxed), 0.0f, 1.0f);
                    d.smoothReverbSend += (sendTarget - d.smoothReverbSend) * 0.001f;
                    const float monoIn = (sampleL + sampleR) * 0.5f;
                    float wet = 0.0f;
                    for (int c = 0; c < 4; ++c) {
                        auto& buf = d.comb[c];
                        const size_t w = d.combWrite[c];
                        const float delayed = buf[w];
                        // Damped feedback: lowpass the feedback path.
                        d.combLp[c] += 0.25f * (delayed - d.combLp[c]);
                        buf[w] = monoIn + d.combLp[c] * 0.84f;
                        d.combWrite[c] = (w + 1) % buf.size();
                        wet += delayed;
                    }
                    wet *= 0.25f;
                    for (int a = 0; a < 2; ++a) {
                        auto& buf = d.allpass[a];
                        const size_t w = d.allpassWrite[a];
                        const float delayed = buf[w];
                        const float y = -0.5f * wet + delayed;
                        buf[w] = wet + 0.5f * delayed;
                        d.allpassWrite[a] = (w + 1) % buf.size();
                        wet = y;
                    }
                    const float wetOut = wet * d.smoothReverbSend * 0.6f;
                    sampleL += wetOut;
                    sampleR += wetOut;
                }

                left += sampleL;
                right += sampleR;
                const float trackPeak = std::max(std::fabs(sampleL), std::fabs(sampleR));
                const float prevLevel = gTrackLevels[t].load(std::memory_order_relaxed);
                gTrackLevels[t].store(std::max(prevLevel * peakDecay, trackPeak), std::memory_order_relaxed);
            }
            // Tracks with no audio this frame: let their VU decay.
            for (int t = 0; t < kMaxTracks; ++t) {
                const float prev = gTrackLevels[t].load(std::memory_order_relaxed);
                if (prev > 0.0f) gTrackLevels[t].store(prev * peakDecay, std::memory_order_relaxed);
            }
            gSmoothMaster += (masterTarget - gSmoothMaster) * 0.002f;
            left *= gSmoothMaster;
            right *= gSmoothMaster;
            const float masterPeak = std::max(std::fabs(left), std::fabs(right));
            const float prevMaster = gMasterLevel.load(std::memory_order_relaxed);
            gMasterLevel.store(std::max(prevMaster * peakDecay, masterPeak), std::memory_order_relaxed);
            // Gentle saturation prevents hard clipping when several tracks overlap.
            left = std::tanh(left);
            right = std::tanh(right);
            if (channels == 1) out[frame] = (left + right) * 0.5f;
            else {
                out[frame * channels] = left;
                out[frame * channels + 1] = right;
                for (int c = 2; c < channels; ++c) out[frame * channels + c] = 0.0f;
            }
        }
        gPlaybackSeconds.store(time, std::memory_order_relaxed);
        return oboe::DataCallbackResult::Continue;
    }
};

std::shared_ptr<PcmCallback> gCallback;
void stopStreamLocked() {
    if (gStream) {
        gStream->requestStop();
        gStream->close();
        gStream.reset();
    }
    gCallback.reset();
}
} // namespace

extern "C" {
JNIEXPORT jboolean JNICALL Java_com_davecraft_core_audio_NativeAudioEngine_startTone(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> lock(gStreamMutex);
    if (gStream && gStream->getState() == oboe::StreamState::Started) return JNI_TRUE;
    stopStreamLocked();
    gCallback = std::make_shared<PcmCallback>();
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Shared)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Stereo)
        ->setDataCallback(gCallback.get());
    const oboe::Result result = builder.openStream(gStream);
    if (result != oboe::Result::OK || !gStream) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "openStream failed: %s", oboe::convertToText(result));
        stopStreamLocked();
        return JNI_FALSE;
    }
    // Allocate DSP delay/reverb buffers now (stream stopped / not yet
    // started, so the callback cannot be running). Never in the callback.
    allocateDspBuffers(gStream->getSampleRate());
    const auto startResult = gStream->requestStart();
    if (startResult != oboe::Result::OK) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "requestStart failed: %s", oboe::convertToText(startResult));
        stopStreamLocked();
        return JNI_FALSE;
    }
    return JNI_TRUE;
}

JNIEXPORT void JNICALL Java_com_davecraft_core_audio_NativeAudioEngine_stopTone(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> lock(gStreamMutex);
    stopStreamLocked();
}

JNIEXPORT void JNICALL Java_com_davecraft_core_audio_NativeAudioEngine_setPlaybackPositionSeconds(JNIEnv*, jclass, jdouble seconds) {
    gPlaybackSeconds.store(std::max(0.0, seconds), std::memory_order_relaxed);
}

JNIEXPORT void JNICALL Java_com_davecraft_core_audio_NativeAudioEngine_setTrackPcm(JNIEnv* env, jclass, jint trackId, jfloatArray pcm, jint channels, jint sampleRate, jint startBar) {
    const int index = trackId - 1;
    if (index < 0 || index >= kMaxTracks || channels < 1 || channels > 2 || sampleRate < 8000 || sampleRate > 192000 || pcm == nullptr) return;
    const jsize length = env->GetArrayLength(pcm);
    if (length <= 0 || length > 32 * 1024 * 1024) return;
    auto audio = std::make_shared<TrackAudio>();
    audio->channels = channels;
    audio->sampleRate = sampleRate;
    audio->startSeconds = std::max(0, startBar) * kSecondsPerBar;
    audio->samples.resize(static_cast<size_t>(length));
    env->GetFloatArrayRegion(pcm, 0, length, audio->samples.data());
    if (env->ExceptionCheck()) { env->ExceptionClear(); return; }
    std::atomic_store_explicit(&gTrackAudio[index], std::move(audio), std::memory_order_release);
}

JNIEXPORT void JNICALL Java_com_davecraft_core_audio_NativeAudioEngine_setTrackStartBar(JNIEnv*, jclass, jint trackId, jint startBar) {
    const int index = trackId - 1;
    if (index < 0 || index >= kMaxTracks) return;
    auto current = std::atomic_load_explicit(&gTrackAudio[index], std::memory_order_acquire);
    if (!current) return;
    auto updated = std::make_shared<TrackAudio>(*current);
    updated->startSeconds = std::max(0, startBar) * kSecondsPerBar;
    std::atomic_store_explicit(&gTrackAudio[index], std::move(updated), std::memory_order_release);
}

JNIEXPORT void JNICALL Java_com_davecraft_core_audio_NativeAudioEngine_clearTrackPcm(JNIEnv*, jclass, jint trackId) {
    const int index = trackId - 1;
    if (index >= 0 && index < kMaxTracks) std::atomic_store_explicit(&gTrackAudio[index], std::shared_ptr<TrackAudio>{}, std::memory_order_release);
}

JNIEXPORT void JNICALL Java_com_davecraft_core_audio_NativeAudioEngine_setMasterVolume(JNIEnv*, jclass, jfloat volume) {
    gMasterVolume.store(std::clamp(volume, 0.0f, 1.5f), std::memory_order_relaxed);
}
JNIEXPORT void JNICALL Java_com_davecraft_core_audio_NativeAudioEngine_setTrackVolume(JNIEnv*, jclass, jint trackId, jfloat volume) {
    const int i = trackId - 1; if (i >= 0 && i < kMaxTracks) gTrackVolumes[i].store(std::clamp(volume, 0.0f, 1.5f));
}
JNIEXPORT void JNICALL Java_com_davecraft_core_audio_NativeAudioEngine_setTrackMute(JNIEnv*, jclass, jint trackId, jboolean muted) {
    const int i = trackId - 1; if (i >= 0 && i < kMaxTracks) gTrackMutes[i].store(muted == JNI_TRUE);
}
JNIEXPORT void JNICALL Java_com_davecraft_core_audio_NativeAudioEngine_setTrackSolo(JNIEnv*, jclass, jint trackId, jboolean solo) {
    const int i = trackId - 1; if (i >= 0 && i < kMaxTracks) gTrackSolos[i].store(solo == JNI_TRUE);
}
JNIEXPORT void JNICALL Java_com_davecraft_core_audio_NativeAudioEngine_setTrackPan(JNIEnv*, jclass, jint trackId, jfloat pan) {
    const int i = trackId - 1; if (i >= 0 && i < kMaxTracks) gTrackPans[i].store(std::clamp(pan, -1.0f, 1.0f));
}

// --- Stage 4: per-track DSP parameter setters. Each bumps the FX version
// --- so the callback recomputes EQ coefficients once per block.
JNIEXPORT void JNICALL Java_com_davecraft_core_audio_NativeAudioEngine_setTrackEq(JNIEnv*, jclass, jint trackId, jfloat lowDb, jfloat midDb, jfloat highDb, jboolean enabled) {
    const int i = trackId - 1; if (i < 0 || i >= kMaxTracks) return;
    gEqLow[i].store(std::clamp(lowDb, -12.0f, 12.0f));
    gEqMid[i].store(std::clamp(midDb, -12.0f, 12.0f));
    gEqHigh[i].store(std::clamp(highDb, -12.0f, 12.0f));
    gEqEnabled[i].store(enabled == JNI_TRUE);
    gFxVersion[i].fetch_add(1);
}
JNIEXPORT void JNICALL Java_com_davecraft_core_audio_NativeAudioEngine_setTrackCompressor(JNIEnv*, jclass, jint trackId, jfloat thresholdDb, jfloat ratio, jfloat makeupDb, jboolean enabled) {
    const int i = trackId - 1; if (i < 0 || i >= kMaxTracks) return;
    gCompThreshold[i].store(std::clamp(thresholdDb, -40.0f, 0.0f));
    gCompRatio[i].store(std::clamp(ratio, 1.0f, 20.0f));
    gCompMakeup[i].store(std::clamp(makeupDb, 0.0f, 24.0f));
    gCompEnabled[i].store(enabled == JNI_TRUE);
    gFxVersion[i].fetch_add(1);
}
JNIEXPORT void JNICALL Java_com_davecraft_core_audio_NativeAudioEngine_setTrackReverb(JNIEnv*, jclass, jint trackId, jfloat send, jboolean enabled) {
    const int i = trackId - 1; if (i < 0 || i >= kMaxTracks) return;
    gReverbSend[i].store(std::clamp(send, 0.0f, 1.0f));
    gReverbEnabled[i].store(enabled == JNI_TRUE);
    gFxVersion[i].fetch_add(1);
}
JNIEXPORT void JNICALL Java_com_davecraft_core_audio_NativeAudioEngine_setTrackDelay(JNIEnv*, jclass, jint trackId, jfloat timeMs, jfloat feedback, jfloat mix, jboolean enabled) {
    const int i = trackId - 1; if (i < 0 || i >= kMaxTracks) return;
    gDelayTimeMs[i].store(std::clamp(timeMs, 0.0f, 600.0f));
    gDelayFeedback[i].store(std::clamp(feedback, 0.0f, 0.8f));
    gDelayMix[i].store(std::clamp(mix, 0.0f, 1.0f));
    gDelayEnabled[i].store(enabled == JNI_TRUE);
    gFxVersion[i].fetch_add(1);
}
JNIEXPORT jfloat JNICALL Java_com_davecraft_core_audio_NativeAudioEngine_getTrackLevel(JNIEnv*, jclass, jint trackId) {
    const int i = trackId - 1;
    if (i < 0 || i >= kMaxTracks) return 0.0f;
    return std::clamp(gTrackLevels[i].load(std::memory_order_relaxed), 0.0f, 1.5f);
}
JNIEXPORT jfloat JNICALL Java_com_davecraft_core_audio_NativeAudioEngine_getMasterLevel(JNIEnv*, jclass) {
    return std::clamp(gMasterLevel.load(std::memory_order_relaxed), 0.0f, 1.5f);
}
} // extern "C"
