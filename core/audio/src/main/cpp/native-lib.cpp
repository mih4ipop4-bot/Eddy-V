#include <jni.h>
#include <oboe/Oboe.h>
#include <android/log.h>
#include <cmath>
#include <memory>
#include <mutex>

namespace {
constexpr const char* TAG = "DaveCraftAudio";
constexpr double PI = 3.14159265358979323846;

class ToneCallback final : public oboe::AudioStreamDataCallback {
public:
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* data,
                                          int32_t frames) override {
        if (stream == nullptr || data == nullptr || frames <= 0) return oboe::DataCallbackResult::Stop;
        const int32_t channels = stream->getChannelCount();
        const int32_t rate = stream->getSampleRate();
        if (channels <= 0 || rate <= 0) return oboe::DataCallbackResult::Stop;
        auto* out = static_cast<float*>(data);
        const double step = 2.0 * PI * 440.0 / static_cast<double>(rate);
        for (int32_t f = 0; f < frames; ++f) {
            const float sample = 0.12f * static_cast<float>(std::sin(phase));
            phase += step;
            if (phase >= 2.0 * PI) phase -= 2.0 * PI;
            for (int32_t c = 0; c < channels; ++c) out[f * channels + c] = sample;
        }
        return oboe::DataCallbackResult::Continue;
    }
private:
    double phase = 0.0;
};

std::mutex gMutex;
std::shared_ptr<ToneCallback> gCallback;
std::shared_ptr<oboe::AudioStream> gStream;

void stopStreamLocked() {
    if (gStream) {
        gStream->requestStop();
        gStream->close();
        gStream.reset();
    }
    gCallback.reset();
}
} // namespace

extern "C" JNIEXPORT jboolean JNICALL
Java_com_davecraft_core_audio_NativeAudioEngine_startTone(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> lock(gMutex);
    stopStreamLocked();
    gCallback = std::make_shared<ToneCallback>();
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Shared)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Stereo)
        ->setDataCallback(gCallback.get());
    const auto openResult = builder.openStream(gStream);
    if (openResult != oboe::Result::OK || !gStream) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "openStream failed: %s", oboe::convertToText(openResult));
        stopStreamLocked();
        return JNI_FALSE;
    }
    const auto startResult = gStream->requestStart();
    if (startResult != oboe::Result::OK) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "requestStart failed: %s", oboe::convertToText(startResult));
        stopStreamLocked();
        return JNI_FALSE;
    }
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_davecraft_core_audio_NativeAudioEngine_stopTone(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> lock(gMutex);
    stopStreamLocked();
}
