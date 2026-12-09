package com.davecraft.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

// Stage 4 per-track effects panel. Colours intentionally mirror the studio
// palette (same hex values as MainActivity.kt) under local names to avoid
// clashing with that file's private constants.
private val FxPanelBg = Color(0xFF111C27)
private val FxPanelBg2 = Color(0xFF172532)
private val FxCyan = Color(0xFF26D7D0)
private val FxBlue = Color(0xFF48A9FF)
private val FxMuted = Color(0xFF8DA2B4)
private val FxWhite = Color(0xFFF2F8FC)
private val FxSliderTrack = Color(0xFF223544)

@Composable
internal fun FxPanel(
    track: AudioTrack,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fx = track.fx
    Column(
        modifier
            .fillMaxWidth()
            .background(FxPanelBg, RoundedCornerShape(16.dp))
            .border(1.dp, Color(0xFF233746), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("FX · ${track.name}", color = FxWhite, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(
                    "EQ 200 Hz / 1 kHz / 4 kHz · Compressor · Reverb send · Delay",
                    color = FxMuted, fontSize = 10.sp
                )
            }
            TextButton(onClick = { fx.reset() }) { Text("Reset FX", color = FxBlue, fontSize = 11.sp) }
            TextButton(onClick = onClose) { Text("Close", color = FxMuted, fontSize = 11.sp) }
        }

        FxSection(
            title = "EQ · 3 BANDS",
            enabled = fx.eqEnabled,
            onEnabledChange = { fx.eqEnabled = it }
        ) {
            FxSlider("Low · 200 Hz", fx.eqLow, -12f..12f, { fx.eqLow = it }) { "${it.roundToInt()} dB" }
            FxSlider("Mid · 1 kHz", fx.eqMid, -12f..12f, { fx.eqMid = it }) { "${it.roundToInt()} dB" }
            FxSlider("High · 4 kHz", fx.eqHigh, -12f..12f, { fx.eqHigh = it }) { "${it.roundToInt()} dB" }
        }

        FxSection(
            title = "COMPRESSOR",
            enabled = fx.compEnabled,
            onEnabledChange = { fx.compEnabled = it }
        ) {
            FxSlider("Threshold", fx.compThreshold, -40f..0f, { fx.compThreshold = it }) { "${it.roundToInt()} dB" }
            FxSlider("Ratio", fx.compRatio, 1f..20f, { fx.compRatio = it }) { "${String.format("%.1f", it)} : 1" }
            FxSlider("Makeup gain", fx.compMakeup, 0f..24f, { fx.compMakeup = it }) { "${it.roundToInt()} dB" }
        }

        FxSection(
            title = "REVERB · SEND",
            enabled = fx.reverbEnabled,
            onEnabledChange = { fx.reverbEnabled = it }
        ) {
            FxSlider("Send level", fx.reverbSend, 0f..1f, { fx.reverbSend = it }) { "${(it * 100).roundToInt()}%" }
            Text("Parallel send reverb (comb + allpass network). Can also be automated.", color = FxMuted, fontSize = 10.sp)
        }

        FxSection(
            title = "DELAY / ECHO · INSERT",
            enabled = fx.delayEnabled,
            onEnabledChange = { fx.delayEnabled = it }
        ) {
            FxSlider("Time", fx.delayTimeMs, 0f..600f, { fx.delayTimeMs = it }) { "${it.roundToInt()} ms" }
            FxSlider("Feedback", fx.delayFeedback, 0f..0.8f, { fx.delayFeedback = it }) { "${(it * 100).roundToInt()}%" }
            FxSlider("Mix", fx.delayMix, 0f..1f, { fx.delayMix = it }) { "${(it * 100).roundToInt()}%" }
        }
    }
}

@Composable
private fun FxSection(
    title: String,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(FxPanelBg2, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = if (enabled) FxCyan else FxMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(if (enabled) "ON" else "BYPASS", color = if (enabled) FxCyan else FxMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Switch(
                checked = enabled,
                onCheckedChange = onEnabledChange,
                colors = SwitchDefaults.colors(checkedThumbColor = FxCyan, checkedTrackColor = FxCyan.copy(alpha = 0.4f))
            )
        }
        if (enabled) content() else {
            Text("Bypassed — enable to hear the effect.", color = FxMuted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun FxSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    format: (Float) -> String
) {
    Column {
        Row {
            Text(label, color = FxWhite, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text(format(value), color = FxCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = FxCyan,
                activeTrackColor = FxCyan,
                inactiveTrackColor = FxSliderTrack
            ),
            modifier = Modifier.height(24.dp)
        )
    }
}
