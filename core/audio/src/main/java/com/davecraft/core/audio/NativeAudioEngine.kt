package com.davecraft.core.audio

/** Native Oboe mixer. PCM is copied into native memory before playback. */
class NativeAudioEngine {
    companion object {
        init { System.loadLibrary("davecraft_audio") }

        /** Starts the Oboe output stream. Audio comes from loaded PCM tracks, not a test oscillator. */
        @JvmStatic external fun startTone(): Boolean
        @JvmStatic external fun stopTone()
        @JvmStatic external fun setPlaybackPositionSeconds(seconds: Double)
        @JvmStatic external fun setTrackPcm(trackId: Int, pcm: FloatArray, channels: Int, sampleRate: Int, startBar: Int)
        @JvmStatic external fun clearTrackPcm(trackId: Int)
        @JvmStatic external fun setTrackStartBar(trackId: Int, startBar: Int)
        @JvmStatic external fun setMasterVolume(volume: Float)
        @JvmStatic external fun setTrackVolume(trackId: Int, volume: Float)
        @JvmStatic external fun setTrackMute(trackId: Int, muted: Boolean)
        @JvmStatic external fun setTrackPan(trackId: Int, pan: Float)

        // --- Stage 4: mixer solo, per-track DSP, real VU levels. ---
        // JNI names/signatures must match native_audio.cpp exactly.
        @JvmStatic external fun setTrackSolo(trackId: Int, solo: Boolean)
        /** EQ gains in dB (-12..+12): Low shelf 200 Hz, peaking 1 kHz, high shelf 4 kHz. */
        @JvmStatic external fun setTrackEq(trackId: Int, lowDb: Float, midDb: Float, highDb: Float, enabled: Boolean)
        /** Compressor: threshold dB (-40..0), ratio (1..20), makeup dB (0..24). */
        @JvmStatic external fun setTrackCompressor(trackId: Int, thresholdDb: Float, ratio: Float, makeupDb: Float, enabled: Boolean)
        /** Reverb send level (0..1). The reverb itself is a parallel send in native code. */
        @JvmStatic external fun setTrackReverb(trackId: Int, send: Float, enabled: Boolean)
        /** Delay/echo: time ms (0..600), feedback (0..0.8), mix (0..1). Insert effect. */
        @JvmStatic external fun setTrackDelay(trackId: Int, timeMs: Float, feedback: Float, mix: Float, enabled: Boolean)
        /** Smoothed post-DSP peak level for the VU meter (0..~1.5). 0 when silent. */
        @JvmStatic external fun getTrackLevel(trackId: Int): Float
        /** Smoothed post-master peak level for the master VU meter. */
        @JvmStatic external fun getMasterLevel(): Float
    }
}
