package com.davecraft.studio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

// Stage 4 automation lane editor. Points are edited on a 32-bar (64 s)
// lane: tap empty space to add a point, tap a point to select it, then use
// the sliders below. Automation is evaluated in MainActivity while playing
// (Read/Write) and pushed to the native mixer.
private val AutoBg = Color(0xFF111C27)
private val AutoBg2 = Color(0xFF172532)
private val AutoCyan = Color(0xFF26D7D0)
private val AutoBlue = Color(0xFF48A9FF)
private val AutoAmber = Color(0xFFFFB86B)
private val AutoMuted = Color(0xFF8DA2B4)
private val AutoWhite = Color(0xFFF2F8FC)
private val AutoRed = Color(0xFFFF7180)

private fun laneValueRange(lane: AutomationLane): ClosedFloatingPointRange<Float> = when (lane) {
    AutomationLane.VOLUME -> 0f..1f
    AutomationLane.PAN -> -1f..1f
    AutomationLane.REVERB -> 0f..1f
}

private fun laneDefaultValue(lane: AutomationLane, track: AudioTrack): Float = when (lane) {
    AutomationLane.VOLUME -> track.volume
    AutomationLane.PAN -> track.pan
    AutomationLane.REVERB -> track.fx.reverbSend
}

private fun laneValueLabel(lane: AutomationLane, value: Float): String = when (lane) {
    AutomationLane.VOLUME -> "${(value * 100).roundToInt()}%"
    AutomationLane.PAN -> if (value == 0f) "C" else if (value < 0) "L${(-value * 50).roundToInt()}" else "R${(value * 50).roundToInt()}"
    AutomationLane.REVERB -> "${(value * 100).roundToInt()}%"
}

/** Maps a lane value to a vertical fraction (0 = top of the lane). */
private fun valueToFraction(lane: AutomationLane, value: Float): Float = when (lane) {
    AutomationLane.VOLUME, AutomationLane.REVERB -> 1f - value.coerceIn(0f, 1f)
    AutomationLane.PAN -> 0.5f - value.coerceIn(-1f, 1f) * 0.5f
}

private fun fractionToValue(lane: AutomationLane, fraction: Float): Float = when (lane) {
    AutomationLane.VOLUME, AutomationLane.REVERB -> (1f - fraction).coerceIn(0f, 1f)
    AutomationLane.PAN -> ((0.5f - fraction) * 2f).coerceIn(-1f, 1f)
}

@Composable
internal fun AutomationPanel(
    tracks: List<AudioTrack>,
    selectedTrackId: Int,
    onSelectTrack: (Int) -> Unit,
    mode: AutomationMode,
    onModeChange: (AutomationMode) -> Unit,
    playheadProgress: Float,
    modifier: Modifier = Modifier
) {
    val track = tracks.firstOrNull { it.id == selectedTrackId } ?: tracks.firstOrNull()
    var lane by remember { mutableStateOf(AutomationLane.VOLUME) }
    var selectedPoint by remember(track?.id, lane) { mutableStateOf<AutomationPoint?>(null) }
    var laneSize by remember { mutableStateOf(IntSize.Zero) }

    Column(
        modifier
            .fillMaxWidth()
            .background(AutoBg, RoundedCornerShape(18.dp))
            .border(1.dp, Color(0xFF233746), RoundedCornerShape(18.dp))
            .padding(14.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("AUTOMATION", color = AutoMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Volume · Pan · Reverb send — applied while playing",
                    color = AutoWhite, fontSize = 12.sp
                )
            }
            AutomationMode.values().forEach { m ->
                val selected = mode == m
                Button(
                    onClick = { onModeChange(m) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selected) AutoCyan else AutoBg2,
                        contentColor = if (selected) Color(0xFF090F16) else AutoMuted
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.padding(start = 4.dp)
                ) { Text(m.title, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }
        }
        Text(
            when (mode) {
                AutomationMode.OFF -> "Automation off — faders and FX send drive the mix."
                AutomationMode.READ -> "Read — lanes override volume / pan / reverb send during playback."
                AutomationMode.WRITE -> "Write — move a fader while playing to record points at the playhead."
            },
            color = AutoMuted, fontSize = 11.sp
        )

        // Track selector
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            tracks.forEach { t ->
                val selected = t.id == track?.id
                Button(
                    onClick = { onSelectTrack(t.id) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selected) t.color.copy(alpha = 0.35f) else AutoBg2,
                        contentColor = if (selected) AutoWhite else AutoMuted
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) { Text(t.name, fontSize = 11.sp, maxLines = 1) }
            }
        }

        if (track == null) {
            Text("Add a track first.", color = AutoMuted, fontSize = 12.sp)
        } else {

        // Lane selector
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AutomationLane.values().forEach { l ->
                val points = track.automationPoints(l)
                val selected = lane == l
                OutlinedButton(
                    onClick = { lane = l },
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = if (selected) AutoCyan else AutoMuted
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) { Text("${l.title} (${points.size})", fontSize = 11.sp) }
            }
        }

        val points = track.automationPoints(lane)
        val range = laneValueRange(lane)

        // Visual lane: tap to add / select a point.
        Box(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            Box(
                Modifier
                    .width(832.dp)
                    .height(150.dp)
                    .background(AutoBg2, RoundedCornerShape(12.dp))
                    .border(1.dp, Color(0xFF263947), RoundedCornerShape(12.dp))
                    .onSizeChanged { laneSize = it }
                    .pointerInput(track.id, lane, points.size) {
                        detectTapGestures { offset ->
                            if (laneSize.width <= 0 || laneSize.height <= 0) return@detectTapGestures
                            val time = (offset.x / laneSize.width.toFloat() * STAGE4_TIMELINE_SECONDS).toDouble()
                            val value = fractionToValue(lane, offset.y / laneSize.height.toFloat())
                            val nearest = points.minByOrNull {
                                kotlin.math.abs(it.timeSeconds - time) * laneSize.width / STAGE4_TIMELINE_SECONDS +
                                    kotlin.math.abs(valueToFraction(lane, it.value) * laneSize.height - offset.y)
                            }
                            val nearEnough = nearest != null &&
                                kotlin.math.abs(nearest.timeSeconds - time) < 1.0 &&
                                kotlin.math.abs(valueToFraction(lane, nearest.value) * laneSize.height - offset.y) < 28f
                            if (nearEnough) {
                                selectedPoint = nearest
                            } else {
                                upsertAutomationPoint(points, time, value)
                                selectedPoint = points.minByOrNull { kotlin.math.abs(it.timeSeconds - time) }
                            }
                        }
                    }
            ) {
                Canvas(Modifier.fillMaxWidth().height(150.dp)) {
                    val width = size.width
                    val height = size.height
                    // Bar grid (every 4 bars) + centre line for Pan.
                    for (bar in 0..32 step 4) {
                        val x = bar / 32f * width
                        drawLine(Color(0xFF263947), Offset(x, 0f), Offset(x, height), strokeWidth = 1f)
                    }
                    if (lane == AutomationLane.PAN) {
                        drawLine(Color(0xFF3A5468), Offset(0f, height / 2), Offset(width, height / 2), strokeWidth = 1f)
                    }
                    // Playhead.
                    val px = playheadProgress.coerceIn(0f, 1f) * width
                    drawLine(AutoCyan, Offset(px, 0f), Offset(px, height), strokeWidth = 2f)
                    // Curve through the points.
                    val sorted = points.sortedBy { it.timeSeconds }
                    if (sorted.size >= 2) {
                        val path = Path()
                        sorted.forEachIndexed { index, p ->
                            val x = (p.timeSeconds / STAGE4_TIMELINE_SECONDS).toFloat() * width
                            val y = valueToFraction(lane, p.value) * height
                            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, AutoCyan, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f))
                    }
                    sorted.forEach { p ->
                        val x = (p.timeSeconds / STAGE4_TIMELINE_SECONDS).toFloat() * width
                        val y = valueToFraction(lane, p.value) * height
                        drawCircle(
                            color = if (p == selectedPoint) AutoAmber else AutoCyan,
                            radius = if (p == selectedPoint) 10f else 7f,
                            center = Offset(x, y)
                        )
                    }
                }
            }
        }
        Text("Tap the lane to add a point · tap a point to select it · 32 bars = 64 s", color = AutoMuted, fontSize = 10.sp)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val time = playheadProgress.toDouble() * STAGE4_TIMELINE_SECONDS
                    upsertAutomationPoint(points, time, laneDefaultValue(lane, track))
                },
                colors = ButtonDefaults.buttonColors(containerColor = AutoCyan, contentColor = Color(0xFF090F16)),
                shape = RoundedCornerShape(10.dp)
            ) { Text("+ Point at playhead", fontSize = 11.sp) }
            OutlinedButton(
                onClick = { points.clear(); selectedPoint = null },
                shape = RoundedCornerShape(10.dp)
            ) { Text("Clear ${lane.title} lane", color = AutoRed, fontSize = 11.sp) }
        }

        // Selected-point editor (also the fallback editor without gestures).
        val point = selectedPoint
        if (point != null) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(AutoBg2, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Selected point", color = AutoWhite, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { points.remove(point); selectedPoint = null }) {
                        Text("Delete", color = AutoRed, fontSize = 11.sp)
                    }
                }
                Text("Time: ${String.format("%.1f", point.timeSeconds)} s · bar ${(point.timeSeconds / 2.0).toInt() + 1}", color = AutoMuted, fontSize = 11.sp)
                Slider(
                    value = point.timeSeconds.toFloat(),
                    onValueChange = {
                        // Keep the list sorted after a time change.
                        points.remove(point)
                        val moved = AutomationPoint(it.toDouble(), point.value)
                        upsertAutomationPoint(points, moved.timeSeconds, moved.value, toleranceSeconds = 0.0)
                        selectedPoint = points.minByOrNull { kotlin.math.abs(it.timeSeconds - moved.timeSeconds) }
                    },
                    valueRange = 0f..STAGE4_TIMELINE_SECONDS.toFloat(),
                    colors = SliderDefaults.colors(thumbColor = AutoCyan, activeTrackColor = AutoCyan, inactiveTrackColor = Color(0xFF223544))
                )
                Text("${lane.title}: ${laneValueLabel(lane, point.value)}", color = AutoWhite, fontSize = 11.sp)
                Slider(
                    value = point.value,
                    onValueChange = { point.value = it },
                    valueRange = range,
                    colors = SliderDefaults.colors(thumbColor = AutoCyan, activeTrackColor = AutoCyan, inactiveTrackColor = Color(0xFF223544))
                )
            }
        } else {
            Text("No point selected — tap the lane or add a point at the playhead.", color = AutoMuted, fontSize = 11.sp)
        }

        // Point list (reliable editing path on small screens).
        if (points.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("POINTS (${points.size})", color = AutoMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                points.sortedBy { it.timeSeconds }.forEach { p ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (p == selectedPoint) AutoCyan.copy(alpha = 0.12f) else Color.Transparent, RoundedCornerShape(8.dp))
                            .clickable { selectedPoint = p }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Bar ${(p.timeSeconds / 2.0).toInt() + 1} · ${String.format("%.1f", p.timeSeconds)} s", color = AutoWhite, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        Text(laneValueLabel(lane, p.value), color = AutoCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        }
    }
}
