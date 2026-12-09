package com.davecraft.studio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.davecraft.core.audio.NativeAudioEngine
import org.json.JSONArray
import org.json.JSONObject

// ---------------------------------------------------------------------------
// Stage 4 models: per-track DSP effects + automation lanes.
// Kept out of MainActivity.kt so the timeline file stays readable.
// All state is Compose-observable; JSON (de)serialisation is versioned and
// tolerant: missing fields fall back to the defaults below, so Stage 3.4
// (version 2) project files load unchanged.
// ---------------------------------------------------------------------------

/** Timeline length in seconds: 32 bars at 120 BPM, 2 s per bar. */
internal const val STAGE4_TIMELINE_SECONDS = 64.0

enum class AutomationLane(val title: String) {
    VOLUME("Volume"),
    PAN("Pan"),
    REVERB("Reverb send")
}

enum class AutomationMode(val title: String) {
    OFF("Off"),
    READ("Read"),
    WRITE("Write")
}

/** One automation point: absolute time on the 64 s timeline + value. */
class AutomationPoint(val timeSeconds: Double, value: Float) {
    var value by mutableFloatStateOf(value)

    fun toJson(): JSONObject = JSONObject()
        .put("t", timeSeconds)
        .put("v", value.toDouble())
}

/** Per-track DSP effect state. Ranges match the native clamps. */
class TrackEffects {
    // EQ: 3 bands, dB. Low shelf 200 Hz / peaking 1 kHz / high shelf 4 kHz.
    var eqLow by mutableFloatStateOf(0f)
    var eqMid by mutableFloatStateOf(0f)
    var eqHigh by mutableFloatStateOf(0f)
    var eqEnabled by mutableStateOf(false)

    // Compressor: threshold dB, ratio, makeup gain dB.
    var compThreshold by mutableFloatStateOf(-18f)
    var compRatio by mutableFloatStateOf(4f)
    var compMakeup by mutableFloatStateOf(0f)
    var compEnabled by mutableStateOf(false)

    // Reverb: parallel send, 0..1.
    var reverbSend by mutableFloatStateOf(0.25f)
    var reverbEnabled by mutableStateOf(false)

    // Delay/echo (insert): time ms, feedback, wet/dry mix.
    var delayTimeMs by mutableFloatStateOf(250f)
    var delayFeedback by mutableFloatStateOf(0.35f)
    var delayMix by mutableFloatStateOf(0.3f)
    var delayEnabled by mutableStateOf(false)

    fun reset() {
        eqLow = 0f; eqMid = 0f; eqHigh = 0f; eqEnabled = false
        compThreshold = -18f; compRatio = 4f; compMakeup = 0f; compEnabled = false
        reverbSend = 0.25f; reverbEnabled = false
        delayTimeMs = 250f; delayFeedback = 0.35f; delayMix = 0.3f; delayEnabled = false
    }

    /** Copies another instance's values (used when restoring a saved project). */
    fun copyFrom(other: TrackEffects) {
        eqLow = other.eqLow; eqMid = other.eqMid; eqHigh = other.eqHigh; eqEnabled = other.eqEnabled
        compThreshold = other.compThreshold; compRatio = other.compRatio
        compMakeup = other.compMakeup; compEnabled = other.compEnabled
        reverbSend = other.reverbSend; reverbEnabled = other.reverbEnabled
        delayTimeMs = other.delayTimeMs; delayFeedback = other.delayFeedback
        delayMix = other.delayMix; delayEnabled = other.delayEnabled
    }

    fun toJson(): JSONObject = JSONObject()
        .put("eqLow", eqLow.toDouble())
        .put("eqMid", eqMid.toDouble())
        .put("eqHigh", eqHigh.toDouble())
        .put("eqEnabled", eqEnabled)
        .put("compThreshold", compThreshold.toDouble())
        .put("compRatio", compRatio.toDouble())
        .put("compMakeup", compMakeup.toDouble())
        .put("compEnabled", compEnabled)
        .put("reverbSend", reverbSend.toDouble())
        .put("reverbEnabled", reverbEnabled)
        .put("delayTimeMs", delayTimeMs.toDouble())
        .put("delayFeedback", delayFeedback.toDouble())
        .put("delayMix", delayMix.toDouble())
        .put("delayEnabled", delayEnabled)

    companion object {
        fun fromJson(obj: JSONObject?): TrackEffects {
            val fx = TrackEffects()
            if (obj == null) return fx
            fx.eqLow = obj.optDouble("eqLow", 0.0).toFloat().coerceIn(-12f, 12f)
            fx.eqMid = obj.optDouble("eqMid", 0.0).toFloat().coerceIn(-12f, 12f)
            fx.eqHigh = obj.optDouble("eqHigh", 0.0).toFloat().coerceIn(-12f, 12f)
            fx.eqEnabled = obj.optBoolean("eqEnabled", false)
            fx.compThreshold = obj.optDouble("compThreshold", -18.0).toFloat().coerceIn(-40f, 0f)
            fx.compRatio = obj.optDouble("compRatio", 4.0).toFloat().coerceIn(1f, 20f)
            fx.compMakeup = obj.optDouble("compMakeup", 0.0).toFloat().coerceIn(0f, 24f)
            fx.compEnabled = obj.optBoolean("compEnabled", false)
            fx.reverbSend = obj.optDouble("reverbSend", 0.25).toFloat().coerceIn(0f, 1f)
            fx.reverbEnabled = obj.optBoolean("reverbEnabled", false)
            fx.delayTimeMs = obj.optDouble("delayTimeMs", 250.0).toFloat().coerceIn(0f, 600f)
            fx.delayFeedback = obj.optDouble("delayFeedback", 0.35).toFloat().coerceIn(0f, 0.8f)
            fx.delayMix = obj.optDouble("delayMix", 0.3).toFloat().coerceIn(0f, 1f)
            fx.delayEnabled = obj.optBoolean("delayEnabled", false)
            return fx
        }
    }
}

// --- Automation ------------------------------------------------------------

/** Linear interpolation between points. Null when the lane is empty. */
internal fun interpolateAutomation(
    points: List<AutomationPoint>,
    timeSeconds: Double
): Float? {
    if (points.isEmpty()) return null
    val sorted = points.sortedBy { it.timeSeconds }
    if (sorted.size == 1) return sorted[0].value
    if (timeSeconds <= sorted.first().timeSeconds) return sorted.first().value
    if (timeSeconds >= sorted.last().timeSeconds) return sorted.last().value
    for (i in 0 until sorted.size - 1) {
        val a = sorted[i]
        val b = sorted[i + 1]
        if (timeSeconds in a.timeSeconds..b.timeSeconds) {
            val span = (b.timeSeconds - a.timeSeconds).coerceAtLeast(1e-6)
            val frac = ((timeSeconds - a.timeSeconds) / span).toFloat().coerceIn(0f, 1f)
            return a.value + (b.value - a.value) * frac
        }
    }
    return sorted.last().value
}

/**
 * Effective mix values for a track at a given timeline time.
 * In READ/WRITE mode an automation lane, when it has points, drives its
 * parameter absolutely (this is standard DAW Read behaviour: the fader still
 * shows its manual value, automation wins during playback). In OFF mode, or
 * for lanes without points, the manual fader / FX values are used.
 * Returns Triple(volume 0..1, pan -1..1, reverbSend 0..1).
 */
internal fun effectiveTrackParams(
    track: AudioTrack,
    timeSeconds: Double,
    mode: AutomationMode
): Triple<Float, Float, Float> {
    var volume = track.volume
    var pan = track.pan
    var reverbSend = track.fx.reverbSend
    if (mode != AutomationMode.OFF) {
        interpolateAutomation(track.autoVolume, timeSeconds)?.let { volume = it.coerceIn(0f, 1f) }
        interpolateAutomation(track.autoPan, timeSeconds)?.let { pan = it.coerceIn(-1f, 1f) }
        interpolateAutomation(track.autoReverb, timeSeconds)?.let { reverbSend = it.coerceIn(0f, 1f) }
    }
    return Triple(volume, pan, reverbSend)
}

/** Insert a point, replacing the nearest one within [toleranceSeconds]. Caps the lane at 128 points. */
internal fun upsertAutomationPoint(
    points: SnapshotStateList<AutomationPoint>,
    timeSeconds: Double,
    value: Float,
    toleranceSeconds: Double = 0.5
) {
    val clampedTime = timeSeconds.coerceIn(0.0, STAGE4_TIMELINE_SECONDS)
    val nearest = points.minByOrNull { kotlin.math.abs(it.timeSeconds - clampedTime) }
    if (nearest != null && kotlin.math.abs(nearest.timeSeconds - clampedTime) <= toleranceSeconds) {
        nearest.value = value
        return
    }
    if (points.size >= 128) return
    val point = AutomationPoint(clampedTime, value)
    val index = points.indexOfFirst { it.timeSeconds > clampedTime }.takeIf { it >= 0 } ?: points.size
    points.add(index, point)
}

internal fun automationToJson(points: List<AutomationPoint>): JSONArray {
    val array = JSONArray()
    points.sortedBy { it.timeSeconds }.forEach { array.put(it.toJson()) }
    return array
}

internal fun automationFromJson(array: JSONArray?): SnapshotStateList<AutomationPoint> {
    val points = mutableStateListOf<AutomationPoint>()
    if (array == null) return points
    for (i in 0 until array.length()) {
        val item = array.optJSONObject(i) ?: continue
        val time = item.optDouble("t", 0.0).coerceIn(0.0, STAGE4_TIMELINE_SECONDS)
        val lane = item.optDouble("v", 0.0)
        points.add(AutomationPoint(time, lane.toFloat()))
    }
    points.sortBy { it.timeSeconds }
    return points
}

// --- Native push helpers (single place that talks to the engine) -----------

/** Pushes fader volume/pan + mute/solo to the native mixer, applying automation when active. */
internal fun pushTrackMixToEngine(track: AudioTrack, timeSeconds: Double, mode: AutomationMode) {
    val (volume, pan, _) = effectiveTrackParams(track, timeSeconds, mode)
    NativeAudioEngine.setTrackVolume(track.id, volume)
    NativeAudioEngine.setTrackPan(track.id, pan)
    NativeAudioEngine.setTrackMute(track.id, track.muted)
    NativeAudioEngine.setTrackSolo(track.id, track.solo)
}

/** Pushes all DSP effect parameters; reverb send follows automation when active. */
internal fun pushTrackEffectsToEngine(track: AudioTrack, timeSeconds: Double, mode: AutomationMode) {
    val fx = track.fx
    NativeAudioEngine.setTrackEq(track.id, fx.eqLow, fx.eqMid, fx.eqHigh, fx.eqEnabled)
    NativeAudioEngine.setTrackCompressor(track.id, fx.compThreshold, fx.compRatio, fx.compMakeup, fx.compEnabled)
    val (_, _, reverbSend) = effectiveTrackParams(track, timeSeconds, mode)
    NativeAudioEngine.setTrackReverb(track.id, reverbSend, fx.reverbEnabled)
    NativeAudioEngine.setTrackDelay(track.id, fx.delayTimeMs, fx.delayFeedback, fx.delayMix, fx.delayEnabled)
}
