package com.davecraft.studio

import android.content.ContentResolver
import android.net.Uri

/** Decodes uncompressed integer PCM WAV (8/16/24/32-bit, mono or stereo) to normalized float PCM. */
internal object WavPcmDecoder {
    private const val MAX_FILE_BYTES = 64 * 1024 * 1024

    data class DecodedAudio(
        val samples: FloatArray,
        val channels: Int,
        val sampleRate: Int,
        val durationSeconds: Double,
        val waveformPeaks: List<Float>
    )

    fun decode(resolver: ContentResolver, uri: Uri): DecodedAudio {
        resolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
            require(descriptor.length < 0 || descriptor.length <= MAX_FILE_BYTES) { "WAV file exceeds 64 MB limit" }
        }
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(32 * 1024)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= MAX_FILE_BYTES) { "WAV file exceeds 64 MB limit" }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        } ?: error("Cannot open selected audio file")
        require(bytes.size >= 44) { "File is too small to be a WAV file" }
        fun ascii(offset: Int, count: Int) = String(bytes, offset, count, Charsets.US_ASCII)
        fun u16(offset: Int): Int = (bytes[offset].toInt() and 0xff) or ((bytes[offset + 1].toInt() and 0xff) shl 8)
        fun u32(offset: Int): Long = (u16(offset).toLong() or (u16(offset + 2).toLong() shl 16))

        require(ascii(0, 4) == "RIFF" && ascii(8, 4) == "WAVE") { "Only RIFF/WAVE files are supported" }
        var format = -1
        var channels = 0
        var sampleRate = 0
        var bits = 0
        var dataOffset = -1
        var dataSize = 0
        var pos = 12
        while (pos + 8 <= bytes.size) {
            val id = ascii(pos, 4)
            val chunkSizeLong = u32(pos + 4)
            require(chunkSizeLong <= Int.MAX_VALUE) { "Invalid WAV chunk size" }
            val chunkSize = chunkSizeLong.toInt()
            val start = pos + 8
            require(start.toLong() + chunkSize <= bytes.size.toLong()) { "WAV chunk is truncated" }
            when (id) {
                "fmt " -> {
                    require(chunkSize >= 16) { "Invalid WAV format chunk" }
                    format = u16(start)
                    channels = u16(start + 2)
                    sampleRate = u32(start + 4).toInt()
                    bits = u16(start + 14)
                }
                "data" -> { dataOffset = start; dataSize = chunkSize }
            }
            pos = start + chunkSize + (chunkSize and 1)
        }
        require(format == 1) { "WAV must use uncompressed integer PCM (not float/compressed)" }
        require(channels in 1..2) { "Only mono and stereo WAV files are supported" }
        require(sampleRate in 8000..192000) { "Unsupported WAV sample rate" }
        require(bits == 8 || bits == 16 || bits == 24 || bits == 32) { "Supported WAV bit depths: 8, 16, 24 or 32-bit PCM" }
        require(dataOffset >= 0 && dataSize > 0) { "WAV audio data chunk not found" }
        val bytesPerSample = bits / 8
        val frameSize = bytesPerSample * channels
        val sampleCount = dataSize / bytesPerSample
        require(dataSize % frameSize == 0) { "WAV data does not contain complete audio frames" }
        require(sampleCount > 0 && sampleCount <= 8 * 1024 * 1024) { "WAV is too large for the current mobile playback buffer (8 million samples maximum)" }
        val output = FloatArray(sampleCount)
        var p = dataOffset
        for (i in output.indices) {
            val value = when (bits) {
                8 -> ((bytes[p].toInt() and 0xff) - 128).toFloat() / 128f
                16 -> {
                    var v = (bytes[p].toInt() and 0xff) or ((bytes[p + 1].toInt() and 0xff) shl 8)
                    if (v >= 0x8000) v -= 0x10000
                    v.toFloat() / 32768f
                }
                24 -> {
                    var v = (bytes[p].toInt() and 0xff) or ((bytes[p + 1].toInt() and 0xff) shl 8) or ((bytes[p + 2].toInt() and 0xff) shl 16)
                    if ((v and 0x800000) != 0) v = v or -0x1000000
                    v.toFloat() / 8388608f
                }
                else -> {
                    val v = (bytes[p].toInt() and 0xff) or ((bytes[p + 1].toInt() and 0xff) shl 8) or
                        ((bytes[p + 2].toInt() and 0xff) shl 16) or (bytes[p + 3].toInt() shl 24)
                    v.toFloat() / 2147483648f
                }
            }
            output[i] = value.coerceIn(-1f, 1f)
            p += bytesPerSample
        }
        val frames = dataSize / frameSize
        val peakCount = 100
        val peaks = (0 until peakCount).map { bucket ->
            val from = (bucket.toLong() * frames / peakCount).toInt()
            val until = (((bucket + 1L) * frames / peakCount).toInt()).coerceAtLeast(from + 1).coerceAtMost(frames)
            var peak = 0f
            for (frame in from until until) {
                for (channel in 0 until channels) {
                    peak = maxOf(peak, kotlin.math.abs(output[frame * channels + channel]))
                }
            }
            peak.coerceIn(0.04f, 1f)
        }
        return DecodedAudio(output, channels, sampleRate, frames.toDouble() / sampleRate, peaks)
    }
}
