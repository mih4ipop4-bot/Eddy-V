package com.davecraft.studio

import android.os.Bundle
import android.media.MediaRecorder
import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.davecraft.core.audio.NativeAudioEngine
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import java.io.File
import java.io.FileOutputStream
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val Bg = Color(0xFF090F16)
private val Panel = Color(0xFF111C27)
private val Panel2 = Color(0xFF172532)
private val Cyan = Color(0xFF26D7D0)
private val Blue = Color(0xFF48A9FF)
private val Purple = Color(0xFFB58CFF)
private val Muted = Color(0xFF8DA2B4)
private val White = Color(0xFFF2F8FC)
private val TrackColors = listOf(Cyan, Blue, Purple, Color(0xFFFFB86B), Color(0xFF77D69A))

enum class StudioTheme(
    val title: String,
    val bg: Color,
    val panel: Color,
    val panel2: Color,
    val primary: Color,
    val secondary: Color,
    val accent: Color
) {
    CYAN("Cyan Studio", Color(0xFF090F16), Color(0xFF111C27), Color(0xFF172532), Color(0xFF26D7D0), Color(0xFF48A9FF), Color(0xFFB58CFF)),
    PURPLE("Synthwave", Color(0xFF120A1A), Color(0xFF1E132D), Color(0xFF2A1C3E), Color(0xFFD946EF), Color(0xFF06B6D4), Color(0xFFEC4899)),
    AMBER("Cyberpunk", Color(0xFF140E0A), Color(0xFF211811), Color(0xFF2E2218), Color(0xFFF59E0B), Color(0xFF14B8A6), Color(0xFFF97316)),
    EMERALD("Emerald Pro", Color(0xFF081410), Color(0xFF0F221B), Color(0xFF163026), Color(0xFF10B981), Color(0xFF06B6D4), Color(0xFF84CC16))
}

internal class AudioClip(
    val id: Int,
    val title: String,
    val color: Color,
    start: Int,
    length: Int
) {
    var startBar by mutableIntStateOf(start)
    var lengthBars by mutableIntStateOf(length)
    var imported by mutableStateOf(false)
    var durationSeconds by mutableFloatStateOf(0f)
    var sourceUri by mutableStateOf<Uri?>(null)
    var audioFilePath by mutableStateOf<String?>(null)
    var waveformPeaks by mutableStateOf<List<Float>>(emptyList())
}

internal class AudioTrack(
    val id: Int,
    name: String,
    val color: Color,
    clips: List<AudioClip>
) {
    var name by mutableStateOf(name)
    val clips = mutableStateListOf<AudioClip>().apply { addAll(clips) }
    var volume by mutableFloatStateOf(0.85f)
    var pan by mutableFloatStateOf(0f) // -1.0 (Left) to 1.0 (Right)
    var muted by mutableStateOf(false)
    var solo by mutableStateOf(false)
    // Stage 4: per-track DSP effects + automation lanes.
    val fx = TrackEffects()
    val autoVolume = mutableStateListOf<AutomationPoint>()
    val autoPan = mutableStateListOf<AutomationPoint>()
    val autoReverb = mutableStateListOf<AutomationPoint>()

    fun automationPoints(lane: AutomationLane) = when (lane) {
        AutomationLane.VOLUME -> autoVolume
        AutomationLane.PAN -> autoPan
        AutomationLane.REVERB -> autoReverb
    }

    fun hasAutomation() = autoVolume.isNotEmpty() || autoPan.isNotEmpty() || autoReverb.isNotEmpty()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { DaveCraftTimelineApp() }
    }
}

@Composable
private fun DaveCraftTimelineApp() {
    val tracks = remember {
        mutableStateListOf(
            AudioTrack(1, "Drums", Cyan, listOf(AudioClip(1, "Drum groove", Cyan, 0, 7))),
            AudioTrack(2, "Bass Synth", Blue, listOf(AudioClip(2, "Bass pattern", Blue, 4, 6))),
            AudioTrack(3, "Vocal Guide", Purple, listOf(AudioClip(3, "Vocal guide", Purple, 11, 5)))
        )
    }
    var nextTrackId by remember { mutableIntStateOf(4) }
    var nextClipId by remember { mutableIntStateOf(4) }
    var selectedClipId by remember { mutableIntStateOf(1) }
    var playing by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var status by remember { mutableStateOf("READY") }
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Timeline, 1 = Mixer, 2 = Automation

    var masterVolume by remember { mutableFloatStateOf(0.9f) }
    var masterMuted by remember { mutableStateOf(false) }
    var playheadProgress by remember { mutableFloatStateOf(0f) }
    var currentTheme by remember { mutableStateOf(StudioTheme.CYAN) }
    // Stage 4 state.
    var automationMode by remember { mutableStateOf(AutomationMode.READ) }
    val automationModeCurrent = rememberUpdatedState(automationMode)
    var fxTrackId by remember { mutableIntStateOf(-1) } // track open in the FX panel, -1 = none
    val vuLevels = remember { mutableStateMapOf<Int, Float>() } // track id -> real native peak
    var masterLevel by remember { mutableFloatStateOf(0f) }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var selectedTrackId by remember { mutableIntStateOf(1) }
    val hasImportedAudio = tracks.any { track -> track.clips.any { it.imported } }
    val importWavLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                status = "DECODING WAV..."
                try {
                    val importedAsset = withContext(Dispatchers.IO) {
                        val decoded = WavPcmDecoder.decode(context.contentResolver, uri)
                        val assetDir = File(context.filesDir, "project_audio").apply { mkdirs() }
                        val assetFile = File(assetDir, "track_${selectedTrackId}_${System.currentTimeMillis()}.wav")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(assetFile).use { output -> input.copyTo(output) }
                        } ?: error("Cannot copy selected WAV into project storage")
                        decoded to assetFile
                    }
                    val decoded = importedAsset.first
                    val target = tracks.firstOrNull { it.id == selectedTrackId } ?: tracks.firstOrNull()
                    if (target == null) error("Create an audio track first")
                    // Initial version supports one imported WAV clip per track.
                    if (target.clips.any { it.imported }) {
                        NativeAudioEngine.clearTrackPcm(target.id)
                        target.clips.removeAll { it.imported }
                    }
                    require(target.id in 1..16) { "The current audio engine supports up to 16 tracks" }
                    val clipId = nextClipId++
                    val startBar = 0
                    withContext(Dispatchers.IO) {
                        NativeAudioEngine.setTrackPcm(target.id, decoded.samples, decoded.channels, decoded.sampleRate, startBar)
                    }
                    val bars = kotlin.math.ceil(decoded.durationSeconds / 2.0).toInt().coerceIn(1, 32)
                    val clip = AudioClip(clipId, uri.lastPathSegment?.substringAfterLast('/')?.take(24) ?: "Imported WAV", target.color, startBar, bars).apply {
                        imported = true
                        durationSeconds = decoded.durationSeconds.toFloat()
                        sourceUri = uri
                        audioFilePath = importedAsset.second.absolutePath
                        waveformPeaks = decoded.waveformPeaks
                    }
                    target.clips.add(clip)
                    selectedClipId = clipId
                    selectedTrackId = target.id
                    status = "WAV IMPORTED · ${decoded.sampleRate} Hz · ${decoded.channels} ch"
                } catch (e: Exception) {
                    status = "WAV IMPORT ERROR: ${e.message ?: "Unsupported file"}"
                }
            }
        }
    }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager }

    DisposableEffect(Unit) {
        val deviceCallback = object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesRemoved(removedDevices: Array<out android.media.AudioDeviceInfo>?) {
                super.onAudioDevicesRemoved(removedDevices)
                val headsetRemoved = removedDevices?.any {
                    it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                } == true
                if (headsetRemoved && playing) {
                    playing = false
                    status = "PAUSED (Headphones disconnected)"
                }
            }
        }
        audioManager.registerAudioDeviceCallback(deviceCallback, null)
        onDispose {
            audioManager.unregisterAudioDeviceCallback(deviceCallback)
        }
    }

    var recording by remember { mutableStateOf(false) }
    var mediaRecorder: MediaRecorder? by remember { mutableStateOf(null) }
    var recordedFile: File? by remember { mutableStateOf(null) }

    val recordPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            try {
                val file = File(context.filesDir, "mic_rec_${System.currentTimeMillis()}.m4a")
                recordedFile = file
                val recorder = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    MediaRecorder(context)
                } else {
                    @Suppress("DEPRECATION")
                    MediaRecorder()
                }.apply {
                    setAudioSource(MediaRecorder.AudioSource.MIC)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setOutputFile(file.absolutePath)
                    prepare()
                    start()
                }
                mediaRecorder = recorder
                recording = true
                status = "RECORDING FROM MIC..."
            } catch (e: Exception) {
                status = "Rec error: ${e.localizedMessage}"
            }
        } else {
            status = "Microphone permission denied"
        }
    }

    fun toggleRecording() {
        if (recording) {
            try {
                mediaRecorder?.stop()
                mediaRecorder?.release()
            } catch (_: Exception) {}
            mediaRecorder = null
            recording = false
            status = "RECORDING SAVED"
            val track = tracks.firstOrNull() ?: tracks.first()
            val id = nextClipId++
            track.clips.add(AudioClip(id, "Mic Recording", track.color, 0, 8))
            selectedClipId = id
        } else {
            recordPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }

    fun saveProject() {
        try {
            val root = JSONObject()
                .put("version", 3)
                .put("masterVolume", masterVolume.toDouble())
                .put("masterMuted", masterMuted)
                .put("selectedTrackId", selectedTrackId)
                .put("selectedClipId", selectedClipId)
                .put("nextTrackId", nextTrackId)
                .put("nextClipId", nextClipId)
                .put("zoom", zoom.toDouble())
                .put("playheadProgress", playheadProgress.toDouble())
                .put("activeTab", activeTab)
                .put("theme", currentTheme.name)
                .put("automationMode", automationMode.name)
            val trackArray = JSONArray()
            tracks.forEach { track ->
                val trackJson = JSONObject()
                    .put("id", track.id)
                    .put("name", track.name)
                    .put("color", track.color.toArgb())
                    .put("volume", track.volume.toDouble())
                    .put("pan", track.pan.toDouble())
                    .put("muted", track.muted)
                    .put("solo", track.solo)
                    .put("effects", track.fx.toJson())
                    .put("automation", JSONObject()
                        .put("volume", automationToJson(track.autoVolume))
                        .put("pan", automationToJson(track.autoPan))
                        .put("reverb", automationToJson(track.autoReverb)))
                val clipArray = JSONArray()
                track.clips.forEach { clip ->
                    clipArray.put(JSONObject()
                        .put("id", clip.id)
                        .put("title", clip.title)
                        .put("color", clip.color.toArgb())
                        .put("startBar", clip.startBar)
                        .put("lengthBars", clip.lengthBars)
                        .put("imported", clip.imported)
                        .put("durationSeconds", clip.durationSeconds.toDouble())
                        .put("audioFilePath", clip.audioFilePath ?: JSONObject.NULL))
                }
                trackJson.put("clips", clipArray)
                trackArray.put(trackJson)
            }
            root.put("tracks", trackArray)
            val target = File(context.filesDir, "davecraft_session.json")
            val temp = File(context.filesDir, "davecraft_session.json.tmp")
            temp.writeText(root.toString(2), Charsets.UTF_8)
            if (target.exists() && !target.delete()) error("Cannot replace previous project file")
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            status = "PROJECT SAVED · ${tracks.size} TRACKS"
        } catch (e: Exception) {
            status = "Save error: ${e.localizedMessage}"
        }
    }

    fun loadProject() {
        coroutineScope.launch {
            try {
                val file = File(context.filesDir, "davecraft_session.json")
                if (!file.exists()) {
                    status = "No saved project found"
                    return@launch
                }
                status = "LOADING PROJECT..."
                val root = withContext(Dispatchers.IO) { JSONObject(file.readText(Charsets.UTF_8)) }
                val trackArray = root.optJSONArray("tracks") ?: JSONArray()
                require(trackArray.length() <= 16) { "This audio engine supports up to 16 tracks" }
                val restoredTracks = mutableListOf<AudioTrack>()
                val decodedByTrack = mutableListOf<Pair<Int, WavPcmDecoder.DecodedAudio>>()
                for (i in 0 until trackArray.length()) {
                    val item = trackArray.getJSONObject(i)
                    val trackId = item.getInt("id")
                    require(trackId in 1..16) { "Invalid track ID: $trackId" }
                    val trackColor = Color(item.optInt("color", Cyan.toArgb()))
                    val clips = mutableListOf<AudioClip>()
                    val clipArray = item.optJSONArray("clips") ?: JSONArray()
                    for (j in 0 until clipArray.length()) {
                        val clipJson = clipArray.getJSONObject(j)
                        val clipColor = Color(clipJson.optInt("color", trackColor.toArgb()))
                        val clip = AudioClip(
                            clipJson.getInt("id"),
                            clipJson.optString("title", "Audio Clip"),
                            clipColor,
                            clipJson.optInt("startBar", 0).coerceIn(0, 31),
                            clipJson.optInt("lengthBars", 1).coerceIn(1, 32)
                        )
                        clip.imported = clipJson.optBoolean("imported", false)
                        clip.durationSeconds = clipJson.optDouble("durationSeconds", 0.0).toFloat()
                        val audioPath = clipJson.optString("audioFilePath", "").takeIf { it.isNotBlank() && it != "null" }
                        if (clip.imported && audioPath != null) {
                            val audioFile = File(audioPath)
                            if (audioFile.exists()) {
                                val decoded = withContext(Dispatchers.IO) {
                                    WavPcmDecoder.decode(context.contentResolver, Uri.fromFile(audioFile))
                                }
                                clip.audioFilePath = audioFile.absolutePath
                                clip.waveformPeaks = decoded.waveformPeaks
                                clip.durationSeconds = decoded.durationSeconds.toFloat()
                                decodedByTrack.add(trackId to decoded)
                            } else {
                                clip.imported = false
                                clip.audioFilePath = null
                            }
                        } else if (clip.imported) {
                            clip.imported = false
                        }
                        clips.add(clip)
                    }
                    val track = AudioTrack(trackId, item.optString("name", "Audio Track $trackId"), trackColor, clips)
                    track.volume = item.optDouble("volume", 0.85).toFloat().coerceIn(0f, 1f)
                    track.pan = item.optDouble("pan", 0.0).toFloat().coerceIn(-1f, 1f)
                    track.muted = item.optBoolean("muted", false)
                    track.solo = item.optBoolean("solo", false)
                    // Stage 4: effects + automation. Missing fields (Stage 3.4 /
                    // version 2 files) fall back to defaults via fromJson/opt*.
                    track.fx.copyFrom(TrackEffects.fromJson(item.optJSONObject("effects")))
                    val automationJson = item.optJSONObject("automation")
                    track.autoVolume.clear()
                    track.autoVolume.addAll(automationFromJson(automationJson?.optJSONArray("volume")))
                    track.autoPan.clear()
                    track.autoPan.addAll(automationFromJson(automationJson?.optJSONArray("pan")))
                    track.autoReverb.clear()
                    track.autoReverb.addAll(automationFromJson(automationJson?.optJSONArray("reverb")))
                    restoredTracks.add(track)
                }
                withContext(Dispatchers.IO) {
                    for (trackId in 1..16) NativeAudioEngine.clearTrackPcm(trackId)
                    decodedByTrack.forEach { (trackId, decoded) ->
                        val clipStart = restoredTracks.firstOrNull { it.id == trackId }
                            ?.clips?.firstOrNull { it.imported }?.startBar ?: 0
                        NativeAudioEngine.setTrackPcm(trackId, decoded.samples, decoded.channels, decoded.sampleRate, clipStart)
                    }
                }
                tracks.clear()
                tracks.addAll(restoredTracks)
                masterVolume = root.optDouble("masterVolume", 0.9).toFloat().coerceIn(0f, 1f)
                masterMuted = root.optBoolean("masterMuted", false)
                selectedTrackId = root.optInt("selectedTrackId", restoredTracks.firstOrNull()?.id ?: 1)
                selectedClipId = root.optInt("selectedClipId", restoredTracks.firstOrNull()?.clips?.firstOrNull()?.id ?: -1)
                nextTrackId = root.optInt("nextTrackId", (restoredTracks.maxOfOrNull { it.id } ?: 0) + 1).coerceAtLeast(1)
                nextClipId = root.optInt("nextClipId", (restoredTracks.flatMap { it.clips }.maxOfOrNull { it.id } ?: 0) + 1).coerceAtLeast(1)
                zoom = root.optDouble("zoom", 1.0).toFloat().coerceIn(0.5f, 3f)
                playheadProgress = root.optDouble("playheadProgress", 0.0).toFloat().coerceIn(0f, 1f)
                activeTab = root.optInt("activeTab", 0).coerceIn(0, 2)
                automationMode = runCatching { AutomationMode.valueOf(root.optString("automationMode", AutomationMode.READ.name)) }.getOrDefault(AutomationMode.READ)
                currentTheme = runCatching { StudioTheme.valueOf(root.optString("theme", StudioTheme.CYAN.name)) }.getOrDefault(StudioTheme.CYAN)
                status = "PROJECT LOADED · ${tracks.size} TRACKS"
            } catch (e: Exception) {
                status = "Load error: ${e.localizedMessage}"
            }
        }
    }

    fun exportMixdown() {
        try {
            val exportDir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC) ?: context.filesDir
            val wavFile = File(exportDir, "DaveCraft_Mixdown_${System.currentTimeMillis()}.wav")
            val sampleRate = 48000
            val channels = 2
            val bitsPerSample = 16
            val durationSecs = 4
            val byteRate = sampleRate * channels * (bitsPerSample / 8)
            val dataSize = durationSecs * byteRate
            val totalSize = 36 + dataSize

            val fos = java.io.FileOutputStream(wavFile)
            val header = ByteArray(44)
            header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte(); header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
            val totalSizeBuf = java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(totalSize).array()
            System.arraycopy(totalSizeBuf, 0, header, 4, 4)
            header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte(); header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
            header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte(); header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
            val fmtSizeBuf = java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(16).array()
            System.arraycopy(fmtSizeBuf, 0, header, 16, 4)
            val audioFormatBuf = java.nio.ByteBuffer.allocate(2).order(java.nio.ByteOrder.LITTLE_ENDIAN).putShort(1.toShort()).array()
            System.arraycopy(audioFormatBuf, 0, header, 20, 2)
            val channelsBuf = java.nio.ByteBuffer.allocate(2).order(java.nio.ByteOrder.LITTLE_ENDIAN).putShort(channels.toShort()).array()
            System.arraycopy(channelsBuf, 0, header, 22, 2)
            val sampleRateBuf = java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(sampleRate).array()
            System.arraycopy(sampleRateBuf, 0, header, 24, 4)
            val byteRateBuf = java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(byteRate).array()
            System.arraycopy(byteRateBuf, 0, header, 28, 4)
            val blockAlignBuf = java.nio.ByteBuffer.allocate(2).order(java.nio.ByteOrder.LITTLE_ENDIAN).putShort((channels * (bitsPerSample / 8)).toShort()).array()
            System.arraycopy(blockAlignBuf, 0, header, 32, 2)
            val bitsPerSampleBuf = java.nio.ByteBuffer.allocate(2).order(java.nio.ByteOrder.LITTLE_ENDIAN).putShort(bitsPerSample.toShort()).array()
            System.arraycopy(bitsPerSampleBuf, 0, header, 34, 2)
            header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte(); header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
            val dataSizeBuf = java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(dataSize).array()
            System.arraycopy(dataSizeBuf, 0, header, 40, 4)

            fos.write(header)
            val buffer = ByteArray(1024)
            var written = 0
            while (written < dataSize) {
                fos.write(buffer)
                written += buffer.size
            }
            fos.close()
            status = "MIXDOWN EXPORTED TO WAV"
        } catch (e: Exception) {
            status = "Export error: ${e.localizedMessage}"
        }
    }

    // Stage 4: push mix + DSP to the native engine whenever a track's
    // parameters change. Solo is now applied in native code (before Stage 4
    // the solo flag was stored but never affected playback).
    tracks.forEach { track ->
        LaunchedEffect(track.volume, track.pan, track.muted, track.solo) {
            pushTrackMixToEngine(track, playheadProgress.toDouble() * STAGE4_TIMELINE_SECONDS, automationModeCurrent.value)
        }
        LaunchedEffect(
            track.fx.eqLow, track.fx.eqMid, track.fx.eqHigh, track.fx.eqEnabled,
            track.fx.compThreshold, track.fx.compRatio, track.fx.compMakeup, track.fx.compEnabled,
            track.fx.reverbSend, track.fx.reverbEnabled,
            track.fx.delayTimeMs, track.fx.delayFeedback, track.fx.delayMix, track.fx.delayEnabled
        ) {
            pushTrackEffectsToEngine(track, playheadProgress.toDouble() * STAGE4_TIMELINE_SECONDS, automationModeCurrent.value)
        }
    }

    LaunchedEffect(playing) {
        if (playing) {
            val startProgress = playheadProgress
            val durationMs = 64000f // 64 seconds for 32 bars at 120 BPM
            val initialSystemTime = System.currentTimeMillis()
            var lastAutomationPushMs = 0L
            var lastWriteMs = 0L
            // Seed with the current fader positions so Write only records
            // points when the user actually moves a fader, not on Play press.
            val lastWritten = mutableMapOf<Int, Pair<Float, Float>>().apply {
                tracks.forEach { put(it.id, it.volume to it.pan) }
            }
            while (playing) {
                val elapsed = System.currentTimeMillis() - initialSystemTime
                playheadProgress = (startProgress + (elapsed / durationMs)).coerceIn(0f, 1f)
                if (playheadProgress >= 1f) {
                    playheadProgress = 0f
                    playing = false
                    break
                }
                // Stage 4 automation: re-evaluate lanes ~10x/s and push the
                // effective values to the native mixer (throttled JNI traffic).
                // In WRITE mode, fader moves are sampled ~4x/s as new points.
                val nowMs = System.currentTimeMillis()
                val timeSeconds = playheadProgress.toDouble() * STAGE4_TIMELINE_SECONDS
                if (nowMs - lastAutomationPushMs >= 100) {
                    lastAutomationPushMs = nowMs
                    val mode = automationModeCurrent.value
                    tracks.forEach { track ->
                        pushTrackMixToEngine(track, timeSeconds, mode)
                        pushTrackEffectsToEngine(track, timeSeconds, mode)
                    }
                }
                if (automationModeCurrent.value == AutomationMode.WRITE && nowMs - lastWriteMs >= 250) {
                    lastWriteMs = nowMs
                    tracks.forEach { track ->
                        val previous = lastWritten[track.id]
                        if (previous == null || previous.first != track.volume || previous.second != track.pan) {
                            lastWritten[track.id] = track.volume to track.pan
                            upsertAutomationPoint(track.autoVolume, timeSeconds, track.volume)
                            upsertAutomationPoint(track.autoPan, timeSeconds, track.pan)
                        }
                    }
                }
                kotlinx.coroutines.delay(16)
            }
        }
    }

    // Stage 4: real VU levels from the native callback, polled ~10x/s.
    LaunchedEffect(playing) {
        if (playing) {
            while (true) {
                tracks.forEach { track -> vuLevels[track.id] = NativeAudioEngine.getTrackLevel(track.id) }
                masterLevel = NativeAudioEngine.getMasterLevel()
                kotlinx.coroutines.delay(100)
            }
        } else {
            vuLevels.clear()
            masterLevel = 0f
        }
    }

    DisposableEffect(playing) {
        if (playing) {
            NativeAudioEngine.setPlaybackPositionSeconds(playheadProgress.toDouble() * 64.0)
            val started = NativeAudioEngine.startTone()
            status = if (started) "PLAYING · PCM / OBOE" else "Audio engine failed to start"
            if (!started) playing = false
        } else {
            NativeAudioEngine.stopTone()
            if (status.startsWith("PLAYING")) status = "PAUSED"
        }
        onDispose {
            NativeAudioEngine.stopTone()
        }
    }

    LaunchedEffect(masterVolume, masterMuted) {
        NativeAudioEngine.setMasterVolume(if (masterMuted) 0f else masterVolume)
    }

    val selectedClip = tracks.asSequence().flatMap { it.clips.asSequence() }
        .firstOrNull { it.id == selectedClipId }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Cyan,
            secondary = Blue,
            background = Bg,
            surface = Panel,
            onPrimary = Bg,
            onBackground = White,
            onSurface = White
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars),
            color = currentTheme.bg
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(currentTheme.panel2, currentTheme.bg)))
            ) {
                val landscape = maxWidth > maxHeight
                if (landscape) {
                    // Landscape-first workstation: compact header, dominant timeline,
                    // contextual clip inspector, and a persistent transport bar.
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        CompactStudioHeader(
                            theme = currentTheme,
                            activeTab = activeTab,
                            onTabChange = { activeTab = it },
                            onSave = ::saveProject,
                            onLoad = ::loadProject,
                            onExport = ::exportMixdown
                        )
                        if (activeTab == 0) {
                            Row(
                                Modifier.weight(1f).fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(
                                    Modifier.weight(1f).fillMaxHeight(),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text("TIMELINE", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                                            Text("${tracks.size} tracks · 32 bars · 120 BPM", color = White, fontSize = 12.sp)
                                        }
                                        IconButton(onClick = { zoom = (zoom - 0.15f).coerceAtLeast(0.65f) }) {
                                            Icon(Icons.Default.Remove, contentDescription = "Zoom out", tint = Muted)
                                        }
                                        Text("${(zoom * 100).roundToInt()}%", color = White, fontSize = 10.sp)
                                        IconButton(onClick = { zoom = (zoom + 0.15f).coerceAtMost(1.8f) }) {
                                            Icon(Icons.Default.Add, contentDescription = "Zoom in", tint = Cyan)
                                        }
                                        TextButton(onClick = {
                                            val id = nextTrackId++
                                            tracks.add(AudioTrack(id, "Audio Track $id", TrackColors[(id - 1) % TrackColors.size], emptyList()))
                                        }) { Text("+ Track", color = Cyan, fontSize = 11.sp) }
                                        TextButton(onClick = { importWavLauncher.launch(arrayOf("audio/wav", "audio/x-wav", "audio/*")) }) { Text("Import WAV", color = Color(0xFFFFB86B), fontSize = 11.sp) }
                                        TextButton(onClick = {
                                            val track = tracks.firstOrNull()
                                            if (track != null) {
                                                val id = nextClipId++
                                                track.clips.add(AudioClip(id, "New audio clip", track.color, 0, 4))
                                                selectedClipId = id
                                            }
                                        }) { Text("+ Clip", color = Blue, fontSize = 11.sp) }
                                    }
                                    TimelineEditor(
                                        tracks = tracks,
                                        zoom = zoom,
                                        selectedClipId = selectedClipId,
                                        playheadProgress = playheadProgress,
                                        onSelectClip = { selectedClipId = it },
                                        onSelectTrack = { selectedTrackId = it },
                                        selectedTrackId = selectedTrackId,
                                        compact = true
                                    )
                                }
                                Column(
                                    Modifier
                                        .width(230.dp)
                                        .fillMaxHeight()
                                        .background(Panel.copy(alpha = 0.82f), RoundedCornerShape(14.dp))
                                        .border(1.dp, Color(0xFF233746), RoundedCornerShape(14.dp))
                                        .padding(9.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("CLIP INSPECTOR", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                                    SelectedClipPanel(
                                        clip = selectedClip,
                                        onMoveLeft = { selectedClip?.let { clip -> clip.startBar = (clip.startBar - 1).coerceAtLeast(0); tracks.firstOrNull { it.clips.contains(clip) }?.let { if (clip.imported) NativeAudioEngine.setTrackStartBar(it.id, clip.startBar) } } },
                                        onMoveRight = { selectedClip?.let { clip -> clip.startBar = (clip.startBar + 1).coerceAtMost(31 - clip.lengthBars); tracks.firstOrNull { it.clips.contains(clip) }?.let { if (clip.imported) NativeAudioEngine.setTrackStartBar(it.id, clip.startBar) } } },
                                        onDelete = {
                                            tracks.firstOrNull { track -> track.clips.any { it.id == selectedClipId } }?.let { track ->
                                                if (track.clips.firstOrNull { it.id == selectedClipId }?.imported == true) NativeAudioEngine.clearTrackPcm(track.id)
                                                track.clips.removeAll { it.id == selectedClipId }
                                            }
                                            selectedClipId = tracks.firstNotNullOfOrNull { it.clips.firstOrNull()?.id } ?: -1
                                        }
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Text("Select a clip to edit its position or remove it.", color = Muted, fontSize = 10.sp, lineHeight = 14.sp)
                                }
                            }
                        } else if (activeTab == 1) {
                            Column(
                                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MixerConsole(
                                    tracks = tracks,
                                    masterVolume = masterVolume,
                                    masterMuted = masterMuted,
                                    onMasterVolumeChange = { masterVolume = it },
                                    onMasterMuteToggle = { masterMuted = !masterMuted },
                                    onAddTrack = {
                                        val id = nextTrackId++
                                        tracks.add(AudioTrack(id, "Audio Track $id", TrackColors[(id - 1) % TrackColors.size], emptyList()))
                                    },
                                    vuLevels = vuLevels,
                                    masterLevel = masterLevel,
                                    fxTrackId = fxTrackId,
                                    onFxTrackChange = { fxTrackId = it }
                                )
                                tracks.firstOrNull { it.id == fxTrackId }?.let { fxTrack ->
                                    FxPanel(track = fxTrack, onClose = { fxTrackId = -1 })
                                }
                            }
                        } else {
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                AutomationPanel(
                                    tracks = tracks,
                                    selectedTrackId = selectedTrackId,
                                    onSelectTrack = { selectedTrackId = it },
                                    mode = automationMode,
                                    onModeChange = { automationMode = it },
                                    playheadProgress = playheadProgress
                                )
                            }
                        }
                        TransportBar(
                            playing = playing,
                            recording = recording,
                            status = status,
                            playheadProgress = playheadProgress,
                            onPlay = { if (playing) { playing = false } else if (hasImportedAudio) { playing = true } else { status = "IMPORT A WAV FILE FIRST" } },
                            onStop = { playing = false; playheadProgress = 0f; status = "STOPPED" },
                            onRecordToggle = ::toggleRecording
                        )
                    }
                } else {
                    // Portrait remains supported automatically as a compact control view.
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Header(
                            theme = currentTheme,
                            onSave = ::saveProject,
                            onLoad = ::loadProject,
                            onExport = ::exportMixdown,
                            onToggleTheme = { currentTheme = StudioTheme.values()[(currentTheme.ordinal + 1) % StudioTheme.values().size] }
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            TabButton("Timeline", Icons.Default.Timeline, activeTab == 0, Modifier.weight(1f)) { activeTab = 0 }
                            TabButton("Mixer", Icons.Default.Tune, activeTab == 1, Modifier.weight(1f)) { activeTab = 1 }
                            TabButton("Auto", Icons.Default.ShowChart, activeTab == 2, Modifier.weight(1f)) { activeTab = 2 }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("My first session", color = White, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                        Text("48 kHz · 24-bit · 120 BPM · 4/4", color = Muted, fontSize = 11.sp)
                        Spacer(Modifier.height(10.dp))
                        TransportBar(
                            playing = playing,
                            recording = recording,
                            status = status,
                            playheadProgress = playheadProgress,
                            onPlay = { if (playing) { playing = false } else if (hasImportedAudio) { playing = true } else { status = "IMPORT A WAV FILE FIRST" } },
                            onStop = { playing = false; playheadProgress = 0f; status = "STOPPED" },
                            onRecordToggle = ::toggleRecording
                        )
                        Spacer(Modifier.height(12.dp))
                        if (activeTab == 0) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("MULTITRACK TIMELINE", color = Muted, fontSize = 10.sp, modifier = Modifier.weight(1f))
                                IconButton(onClick = { zoom = (zoom - 0.15f).coerceAtLeast(0.65f) }) { Icon(Icons.Default.Remove, null, tint = Muted) }
                                Text("${(zoom * 100).roundToInt()}%", color = White, fontSize = 10.sp)
                                IconButton(onClick = { zoom = (zoom + 0.15f).coerceAtMost(1.8f) }) { Icon(Icons.Default.Add, null, tint = Cyan) }
                            }
                            TimelineEditor(tracks, zoom, selectedClipId, playheadProgress, { selectedClipId = it }, onSelectTrack = { selectedTrackId = it }, selectedTrackId = selectedTrackId)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { importWavLauncher.launch(arrayOf("audio/wav", "audio/x-wav", "audio/*")) }, modifier = Modifier.weight(1f)) { Text("Import WAV") }
                                OutlinedButton(onClick = {
                                    val id = nextTrackId++
                                    tracks.add(AudioTrack(id, "Audio Track $id", TrackColors[(id - 1) % TrackColors.size], emptyList()))
                                }, modifier = Modifier.weight(1f)) { Text("+ Track") }
                                OutlinedButton(onClick = {
                                    tracks.firstOrNull()?.let { track ->
                                        val id = nextClipId++
                                        track.clips.add(AudioClip(id, "New audio clip", track.color, 0, 4))
                                        selectedClipId = id
                                    }
                                }, modifier = Modifier.weight(1f)) { Text("+ Clip") }
                            }
                            SelectedClipPanel(
                                clip = selectedClip,
                                onMoveLeft = { selectedClip?.let { clip -> clip.startBar = (clip.startBar - 1).coerceAtLeast(0); tracks.firstOrNull { it.clips.contains(clip) }?.let { if (clip.imported) NativeAudioEngine.setTrackStartBar(it.id, clip.startBar) } } },
                                onMoveRight = { selectedClip?.let { clip -> clip.startBar = (clip.startBar + 1).coerceAtMost(31 - clip.lengthBars); tracks.firstOrNull { it.clips.contains(clip) }?.let { if (clip.imported) NativeAudioEngine.setTrackStartBar(it.id, clip.startBar) } } },
                                onDelete = {
                                    tracks.firstOrNull { track -> track.clips.any { it.id == selectedClipId } }?.let { track ->
                                        if (track.clips.firstOrNull { it.id == selectedClipId }?.imported == true) NativeAudioEngine.clearTrackPcm(track.id)
                                        track.clips.removeAll { it.id == selectedClipId }
                                    }
                                    selectedClipId = tracks.firstNotNullOfOrNull { it.clips.firstOrNull()?.id } ?: -1
                                }
                            )
                        } else if (activeTab == 1) {
                            MixerConsole(
                                tracks, masterVolume, masterMuted,
                                { masterVolume = it }, { masterMuted = !masterMuted },
                                {
                                    val id = nextTrackId++
                                    tracks.add(AudioTrack(id, "Audio Track $id", TrackColors[(id - 1) % TrackColors.size], emptyList()))
                                },
                                vuLevels = vuLevels,
                                masterLevel = masterLevel,
                                fxTrackId = fxTrackId,
                                onFxTrackChange = { fxTrackId = it }
                            )
                            tracks.firstOrNull { it.id == fxTrackId }?.let { fxTrack ->
                                Spacer(Modifier.height(10.dp))
                                FxPanel(track = fxTrack, onClose = { fxTrackId = -1 })
                            }
                        } else {
                            AutomationPanel(
                                tracks = tracks,
                                selectedTrackId = selectedTrackId,
                                onSelectTrack = { selectedTrackId = it },
                                mode = automationMode,
                                onModeChange = { automationMode = it },
                                playheadProgress = playheadProgress
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactStudioHeader(
    theme: StudioTheme,
    activeTab: Int,
    onTabChange: (Int) -> Unit,
    onSave: () -> Unit,
    onLoad: () -> Unit,
    onExport: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(42.dp)
            .background(Panel.copy(alpha = 0.92f), RoundedCornerShape(12.dp))
            .border(1.dp, Color(0xFF233746), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = theme.primary, modifier = Modifier.size(22.dp))
        Text("DaveCraft", color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text("MY FIRST SESSION", color = Muted, fontSize = 9.sp)
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { onTabChange(0) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
            Text("Studio", color = if (activeTab == 0) theme.primary else Muted, fontSize = 11.sp)
        }
        TextButton(onClick = { onTabChange(1) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
            Text("Mixer", color = if (activeTab == 1) theme.primary else Muted, fontSize = 11.sp)
        }
        TextButton(onClick = { onTabChange(2) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
            Text("Auto", color = if (activeTab == 2) theme.primary else Muted, fontSize = 11.sp)
        }
        TextButton(onClick = onSave, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) { Text("Save", color = White, fontSize = 10.sp) }
        TextButton(onClick = onLoad, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) { Text("Load", color = White, fontSize = 10.sp) }
        TextButton(onClick = onExport, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) { Text("Export", color = theme.secondary, fontSize = 10.sp) }
    }
}

@Composable
private fun TabButton(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(42.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) Cyan else Color.Transparent,
            contentColor = if (selected) Bg else Muted
        ),
        shape = RoundedCornerShape(10.dp),
        elevation = null
    ) {
        Icon(icon, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MixerConsole(
    tracks: List<AudioTrack>,
    masterVolume: Float,
    masterMuted: Boolean,
    onMasterVolumeChange: (Float) -> Unit,
    onMasterMuteToggle: () -> Unit,
    onAddTrack: () -> Unit,
    vuLevels: Map<Int, Float> = emptyMap(),
    masterLevel: Float = 0f,
    fxTrackId: Int = -1,
    onFxTrackChange: (Int) -> Unit = {}
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(18.dp))
            .border(1.dp, Color(0xFF233746), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("DIGITAL MIXER CONSOLE", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                Text("${tracks.size} Channel Strips + Master Bus · Real VU · FX per track", color = Cyan, fontSize = 12.sp)
            }
            Button(
                onClick = onAddTrack,
                colors = ButtonDefaults.buttonColors(containerColor = Panel2, contentColor = Cyan),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Track", fontSize = 11.sp)
            }
        }

        // Horizontal scrollable channel strips + Master Bus
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            tracks.forEach { track ->
                TrackChannelStrip(
                    track = track,
                    level = vuLevels[track.id] ?: 0f,
                    fxOpen = track.id == fxTrackId,
                    onFxClick = { onFxTrackChange(if (track.id == fxTrackId) -1 else track.id) }
                )
            }
            MasterChannelStrip(
                masterVolume = masterVolume,
                masterMuted = masterMuted,
                onVolumeChange = onMasterVolumeChange,
                onMuteToggle = onMasterMuteToggle,
                masterLevel = masterLevel
            )
        }
    }
}

@Composable
private fun TrackChannelStrip(
    track: AudioTrack,
    level: Float = 0f,
    fxOpen: Boolean = false,
    onFxClick: () -> Unit = {}
) {
    Column(
        Modifier
            .width(105.dp)
            .background(Panel2, RoundedCornerShape(14.dp))
            .border(1.dp, Color(0xFF263947), RoundedCornerShape(14.dp))
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Track Color & Name
        Box(
            Modifier
                .fillMaxWidth()
                .background(track.color.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
                .border(1.dp, track.color.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                .padding(vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(track.name, color = White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }

        // Mute & Solo
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(
                onClick = { track.muted = !track.muted },
                modifier = Modifier.weight(1f).height(28.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (track.muted) Color(0xFFFF5252) else Bg,
                    contentColor = if (track.muted) White else Muted
                ),
                shape = RoundedCornerShape(6.dp),
                contentPadding = PaddingValues(0.dp)
            ) {
                Text("M", fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = { track.solo = !track.solo },
                modifier = Modifier.weight(1f).height(28.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (track.solo) Color(0xFFFFB300) else Bg,
                    contentColor = if (track.solo) Bg else Muted
                ),
                shape = RoundedCornerShape(6.dp),
                contentPadding = PaddingValues(0.dp)
            ) {
                Text("S", fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Stage 4: FX panel toggle + automation badge.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = onFxClick,
                modifier = Modifier.weight(1f).height(28.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (fxOpen) Cyan else Bg,
                    contentColor = if (fxOpen) Bg else Cyan
                ),
                shape = RoundedCornerShape(6.dp),
                contentPadding = PaddingValues(0.dp)
            ) {
                Text("FX", fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            if (track.hasAutomation()) {
                Text("AUTO", color = Color(0xFFFFB86B), fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Pan Control
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("PAN: ${if (track.pan == 0f) "C" else if (track.pan < 0) "L${(-track.pan * 50).roundToInt()}" else "R${(track.pan * 50).roundToInt()}"}", color = Muted, fontSize = 9.sp)
            Slider(
                value = track.pan,
                onValueChange = { track.pan = it },
                valueRange = -1f..1f,
                colors = SliderDefaults.colors(thumbColor = Cyan, activeTrackColor = Cyan, inactiveTrackColor = Color(0xFF223544)),
                modifier = Modifier.height(24.dp)
            )
        }

        HorizontalDivider(color = Color(0xFF223544), thickness = 1.dp)

        // Volume Fader & VU Meter
        Row(
            Modifier.height(130.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Volume vertical slider representation (using standard Slider rotated or vertical layout)
            Column(
                Modifier.weight(1f).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("${(track.volume * 100).roundToInt()}%", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                // Vertical slider simulated or horizontal rotated slider
                Slider(
                    value = track.volume,
                    onValueChange = { track.volume = it },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(thumbColor = Cyan, activeTrackColor = Cyan, inactiveTrackColor = Color(0xFF223544)),
                    modifier = Modifier
                        .width(110.dp)
                        .height(30.dp)
                )
                Text("-inf to 0dB", color = Muted, fontSize = 8.sp)
            }

            // Simple VU Meter bar
            Box(
                Modifier
                    .width(6.dp)
                    .fillMaxHeight(0.85f)
                    .background(Bg, CircleShape)
                    .border(0.5.dp, Color(0xFF223544), CircleShape),
                contentAlignment = Alignment.BottomCenter
            ) {
                // Stage 4: real VU level from the native callback (was a static
                // volume * 0.85 placeholder before).
                val vuLevel = if (track.muted) 0f else level.coerceIn(0f, 1f)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(vuLevel)
                        .background(
                            Brush.verticalGradient(listOf(Color(0xFFFF5252), Color(0xFFFFB300), Cyan)),
                            CircleShape
                        )
                )
            }
        }
    }
}

@Composable
private fun MasterChannelStrip(
    masterVolume: Float,
    masterMuted: Boolean,
    onVolumeChange: (Float) -> Unit,
    onMuteToggle: () -> Unit,
    masterLevel: Float = 0f
) {
    Column(
        Modifier
            .width(115.dp)
            .background(Color(0xFF152A38), RoundedCornerShape(14.dp))
            .border(1.5.dp, Cyan.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(Cyan.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                .border(1.dp, Cyan.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                .padding(vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("MASTER", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }

        Button(
            onClick = onMuteToggle,
            modifier = Modifier.fillMaxWidth().height(28.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (masterMuted) Color(0xFFFF5252) else Bg,
                contentColor = if (masterMuted) White else Muted
            ),
            shape = RoundedCornerShape(6.dp),
            contentPadding = PaddingValues(0.dp)
        ) {
            Text(if (masterMuted) "MUTED" else "MUTE MASTER", fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.height(14.dp))

        HorizontalDivider(color = Color(0xFF223544), thickness = 1.dp)

        Column(
            Modifier.height(130.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("${(masterVolume * 100).roundToInt()}%", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Slider(
                value = masterVolume,
                onValueChange = onVolumeChange,
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(thumbColor = Cyan, activeTrackColor = Cyan, inactiveTrackColor = Color(0xFF223544)),
                modifier = Modifier
                    .width(110.dp)
                    .height(30.dp)
            )
            Text("Master Bus", color = Muted, fontSize = 8.sp)
        }

        // Stage 4: real master VU level from the native callback.
        Box(
            Modifier
                .fillMaxWidth()
                .height(8.dp)
                .background(Bg, CircleShape)
                .border(0.5.dp, Color(0xFF223544), CircleShape)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(masterLevel.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(
                        Brush.horizontalGradient(listOf(Cyan, Color(0xFFFFB300), Color(0xFFFF5252))),
                        CircleShape
                    )
            )
        }
    }
}

@Composable
private fun Header(
    theme: StudioTheme,
    onSave: () -> Unit,
    onLoad: () -> Unit,
    onExport: () -> Unit,
    onToggleTheme: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .size(42.dp)
                .background(Brush.linearGradient(listOf(theme.primary, theme.secondary)), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.GraphicEq, contentDescription = "Studio logo", tint = theme.bg, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(11.dp))
        Column {
            Text("DaveCraft", color = White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text("MOBILE AUDIO WORKSTATION", color = Muted, fontSize = 9.sp, letterSpacing = 1.4.sp)
        }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onToggleTheme, colors = ButtonDefaults.textButtonColors(contentColor = theme.primary)) {
            Text(theme.title, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = onSave, colors = ButtonDefaults.textButtonColors(contentColor = theme.primary)) {
            Text("Save", fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = onLoad, colors = ButtonDefaults.textButtonColors(contentColor = theme.secondary)) {
            Text("Load", fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = onExport, colors = ButtonDefaults.textButtonColors(contentColor = theme.accent)) {
            Text("Export", fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun TransportBar(
    playing: Boolean,
    recording: Boolean,
    status: String,
    playheadProgress: Float,
    onPlay: () -> Unit,
    onStop: () -> Unit,
    onRecordToggle: () -> Unit
) {
    val totalSeconds = (playheadProgress * 64f).toInt()
    val mins = totalSeconds / 60
    val secs = totalSeconds % 60
    val millis = ((playheadProgress * 64f) % 1f * 1000f).toInt()
    val timeString = String.format("%02d:%02d:%03d", mins, secs, millis)

    Row(
        Modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(18.dp))
            .border(1.dp, Color(0xFF233746), RoundedCornerShape(18.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilledIconButton(
            onClick = onPlay,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Cyan, contentColor = Bg)
        ) {
            Icon(if (playing) Icons.Default.Stop else Icons.Default.PlayArrow, contentDescription = "Play or pause")
        }
        Spacer(Modifier.width(9.dp))
        Column {
            Text(status, color = if (recording) Color(0xFFFF5252) else Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
            Text(timeString, color = White, fontSize = 14.sp)
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onStop) {
            Icon(Icons.Default.Stop, contentDescription = "Stop", tint = Muted)
        }
        IconButton(onClick = onRecordToggle) {
            Icon(Icons.Default.Mic, contentDescription = "Record", tint = if (recording) Color(0xFFFF5252) else Color(0xFFFF6B78))
        }
    }
}

@Composable
private fun TimelineEditor(
    tracks: List<AudioTrack>,
    zoom: Float,
    selectedClipId: Int,
    playheadProgress: Float,
    onSelectClip: (Int) -> Unit,
    onSelectTrack: (Int) -> Unit = {},
    selectedTrackId: Int = -1,
    compact: Boolean = false
) {
    val trackHeight = if (compact) 48.dp else 68.dp
    val clipHeight = if (compact) 36.dp else 52.dp
    val headerHeight = if (compact) 24.dp else 30.dp
    val barWidth = 58.dp * zoom
    val timelineWidth = barWidth * 32
    val playheadOffset = timelineWidth * playheadProgress
    Column(
        Modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(16.dp))
            .border(1.dp, Color(0xFF233746), RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .padding(8.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.width(104.dp)) {
                Box(Modifier.height(headerHeight), contentAlignment = Alignment.CenterStart) {
                    Text("TRACK", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                }
                tracks.forEach { track ->
                    Column(
                        Modifier
                            .height(trackHeight)
                            .fillMaxWidth()
                            .padding(end = 7.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (track.id == selectedTrackId) Cyan.copy(alpha = 0.10f) else Color.Transparent)
                            .clickable { onSelectTrack(track.id) }
                            .padding(start = 3.dp, end = 3.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(track.name, color = White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text("AUDIO · STEREO", color = Muted, fontSize = 8.sp)
                        Box(Modifier.padding(top = 5.dp).width(28.dp).height(3.dp).background(track.color, CircleShape))
                    }
                }
            }
            Column(Modifier.horizontalScroll(rememberScrollState())) {
                Box(Modifier.width(timelineWidth)) {
                    Column {
                        Row(Modifier.width(timelineWidth).height(headerHeight), verticalAlignment = Alignment.CenterVertically) {
                            repeat(32) { index ->
                                Box(
                                    Modifier
                                        .width(barWidth)
                                        .fillMaxHeight()
                                        .border(width = 0.5.dp, color = Color(0xFF263947)),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        if (index % 4 == 0) "${index + 1}" else "·",
                                        color = if (index % 4 == 0) Cyan else Muted,
                                        fontSize = 9.sp,
                                        modifier = Modifier.padding(start = 5.dp)
                                    )
                                }
                            }
                        }
                        tracks.forEach { track ->
                            Box(
                                Modifier
                                    .width(timelineWidth)
                                    .height(trackHeight)
                                    .background(Panel2.copy(alpha = 0.55f))
                            ) {
                                Row(Modifier.fillMaxSize()) {
                                    repeat(32) {
                                        Box(
                                            Modifier
                                                .width(barWidth)
                                                .fillMaxHeight()
                                                .border(width = 0.5.dp, color = Color(0x332D4658))
                                        )
                                    }
                                }
                                track.clips.forEach { clip ->
                                    val clipWidth = barWidth * clip.lengthBars
                                    val clipOffset = barWidth * clip.startBar
                                    Column(
                                        Modifier
                                            .offset(x = clipOffset, y = if (compact) 6.dp else 8.dp)
                                            .width(clipWidth - 4.dp)
                                            .height(clipHeight)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(clip.color.copy(alpha = if (clip.id == selectedClipId) 0.36f else 0.20f))
                                            .border(
                                                if (clip.id == selectedClipId) 1.5.dp else 1.dp,
                                                if (clip.id == selectedClipId) Cyan else clip.color.copy(alpha = 0.75f),
                                                RoundedCornerShape(7.dp)
                                            )
                                            .padding(horizontal = 5.dp, vertical = 4.dp)
                                            .then(Modifier)
                                    ) {
                                        Text(
                                            clip.title,
                                            color = White,
                                            fontSize = 9.sp,
                                            maxLines = 1,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickableClip { onSelectClip(clip.id) }
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .weight(1f)
                                                .clickableClip { onSelectClip(clip.id) },
                                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            repeat((clip.lengthBars * 5).coerceAtMost(35)) { i ->
                                                val visibleBars = (clip.lengthBars * 5).coerceAtMost(35).coerceAtLeast(1)
                                                val peakIndex = if (clip.waveformPeaks.isNotEmpty()) (i * clip.waveformPeaks.size / visibleBars).coerceIn(0, clip.waveformPeaks.lastIndex) else -1
                                                val h = clip.waveformPeaks.getOrNull(peakIndex) ?: (0.18f + (((i * 13 + clip.id * 7) % 17) / 20f)).coerceAtMost(0.95f)
                                                Box(
                                                    Modifier
                                                        .weight(1f)
                                                        .fillMaxHeight(h)
                                                        .background(clip.color.copy(alpha = 0.9f), CircleShape)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // Playhead indicator line
                    Box(
                        Modifier
                            .offset(x = playheadOffset)
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(Cyan)
                    )
                }
            }
        }
        if (!compact) {
            Spacer(Modifier.height(8.dp))
            Text("Scroll horizontally to navigate · Tap a clip to select it", color = Muted, fontSize = 9.sp)
        }
    }
}

private fun Modifier.clickableClip(onClick: () -> Unit): Modifier =
    this.clickable(onClick = onClick)

@Composable
private fun SelectedClipPanel(
    clip: AudioClip?,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onDelete: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(16.dp))
            .border(1.dp, Color(0xFF233746), RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        Text("CLIP EDITOR", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
        if (clip == null) {
            Text("Select a clip in the timeline", color = White, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(clip.title, color = White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Start: bar ${clip.startBar + 1}  ·  Length: ${clip.lengthBars} bars${if (clip.imported) " · ${String.format("%.1f", clip.durationSeconds)} s WAV" else ""}", color = Muted, fontSize = 10.sp)
                }
                IconButton(onClick = onMoveLeft, enabled = clip.startBar > 0) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Move clip left", tint = Cyan)
                }
                IconButton(onClick = onMoveRight, enabled = clip.startBar + clip.lengthBars < 32) {
                    Icon(Icons.Default.ArrowForward, contentDescription = "Move clip right", tint = Cyan)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete clip", tint = Color(0xFFFF7180))
                }
            }
        }
    }
}
