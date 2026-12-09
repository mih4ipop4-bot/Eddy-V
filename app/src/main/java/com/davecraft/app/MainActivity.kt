package com.davecraft.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.davecraft.core.audio.NativeAudioEngine
import com.davecraft.app.ui.theme.DaveCraftTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { DaveCraftTheme { DaveCraftHome() } }
    }
}

@Composable
private fun DaveCraftHome() {
    var playing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Ready to create") }

    DisposableEffect(Unit) {
        onDispose { NativeAudioEngine.stopTone() }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF090F15)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF12242B), Color(0xFF090F15), Color(0xFF080C11))
                    )
                )
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color(0xFF123D43), RoundedCornerShape(15.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.GraphicEq, null, tint = Color(0xFF48E0D0), modifier = Modifier.size(29.dp))
                }
                Column(Modifier.padding(start = 12.dp)) {
                    Text("DaveCraft", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("MOBILE DIGITAL AUDIO WORKSTATION", fontSize = 9.sp, color = Color(0xFF73BFC0), letterSpacing = 1.2.sp)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("Your studio. Anywhere.", fontSize = 27.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Text("Record, edit and mix your ideas.", color = Color(0xFF9BAEB6), fontSize = 14.sp)
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF111D25))
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("SESSION 01", color = Color(0xFF63D8CE), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        Text("48 kHz  ·  24-bit", color = Color(0xFF82949D), fontSize = 11.sp)
                    }
                    WaveformPreview()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("00:00", color = Color.White, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.weight(1f))
                        Text("No tracks yet", color = Color(0xFF82949D), fontSize = 12.sp)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionTile("New project", "Start a session", Icons.Default.LibraryMusic, Modifier.weight(1f))
                ActionTile("Record", "Capture audio", Icons.Default.Mic, Modifier.weight(1f))
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF10252A))
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("AUDIO ENGINE TEST", color = Color(0xFF62D9CE), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text(status, color = Color.White, fontSize = 14.sp)
                    Button(
                        onClick = {
                            if (playing) {
                                NativeAudioEngine.stopTone()
                                playing = false
                                status = "Tone stopped"
                            } else {
                                val started = NativeAudioEngine.startTone()
                                playing = started
                                status = if (started) "Playing 440 Hz test tone" else "Audio engine could not start on this device"
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF20B9B0)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(if (playing) Icons.Default.Stop else Icons.Default.PlayArrow, null)
                        Text(if (playing) "Stop test tone" else "Test tone", modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }

            Spacer(Modifier.weight(1f))
            Text("STAGE 1  •  PROJECT FOUNDATION", color = Color(0xFF557078), fontSize = 10.sp, letterSpacing = 1.1.sp)
        }
    }
}

@Composable
private fun ActionTile(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF14212A))
    ) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, tint = Color(0xFF55D8CF), modifier = Modifier.size(24.dp))
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Color(0xFF91A4AD), fontSize = 11.sp)
        }
    }
}

@Composable
private fun WaveformPreview() {
    val heights = listOf(14, 25, 18, 35, 22, 43, 29, 17, 38, 48, 25, 34, 16, 42, 27, 19, 37, 46, 22, 31, 15, 40, 26, 34, 18, 45, 28, 20, 36, 24, 42, 16, 30, 47, 21, 33)
    Row(
        modifier = Modifier.fillMaxWidth().height(64.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        heights.forEachIndexed { index, height ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(height.dp)
                    .background(
                        if (index < 12) Color(0xFF35CFC2) else Color(0xFF286D72),
                        CircleShape
                    )
            )
        }
    }
}
