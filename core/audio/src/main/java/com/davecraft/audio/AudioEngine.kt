package com.davecraft.audio

class AudioEngine {
    companion object { init { System.loadLibrary("davecraft_audio") } }
    private external fun nativeStart(): Boolean
    private external fun nativeStop()
    fun start(): Boolean = nativeStart()
    fun stop() = nativeStop()
}
