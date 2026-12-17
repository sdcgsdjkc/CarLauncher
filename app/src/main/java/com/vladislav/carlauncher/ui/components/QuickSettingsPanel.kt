package com.vladislav.carlauncher.ui.components

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vladislav.carlauncher.ui.theme.*

@Composable
fun QuickSettingsPanel(
    isDark: Boolean,
    onDismiss: () -> Unit,
    onOpenNotifications: () -> Unit
) {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    val maxVol = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }
    var volume by remember { mutableIntStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)) }

    val panelBg = if (isDark) Color(0xFF0E0E22).copy(alpha = 0.96f)
                  else Color.White.copy(alpha = 0.96f)
    val textCol = if (isDark) White else LightText
    val textSub = if (isDark) Gray60 else LightTextSub
    val divColor = if (isDark) Divider else LightDivider

    // Scrim
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.4f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        // Panel
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
                .background(panelBg)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {} // consume click
                )
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .align(Alignment.TopCenter)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Быстрые настройки",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isDark) White else LightText
                )
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(TouchMin)
                        .clip(CircleShape)
                        .background(if (isDark) Gray20 else LightDivider)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Close, "Закрыть", tint = textCol, modifier = Modifier.size(24.dp))
                }
            }

            Spacer(Modifier.height(16.dp))

            // Volume slider
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.VolumeUp, null, tint = Accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Громкость", fontSize = 13.sp, color = textCol)
                    Spacer(Modifier.weight(1f))
                    Text("${if (maxVol > 0) (volume * 100 / maxVol) else 0}%", fontSize = 12.sp, color = textSub)
                }
                Spacer(Modifier.height(6.dp))
                Slider(
                    value = if (maxVol > 0) volume.toFloat() / maxVol else 0f,
                    onValueChange = {
                        val newVol = (it * maxVol).toInt()
                        volume = newVol
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, AudioManager.FLAG_SHOW_UI)
                    },
                    colors = sliderColors(isDark),
                    modifier = Modifier.height(36.dp)
                )
            }

            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(divColor))
            Spacer(Modifier.height(14.dp))

            // Quick action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                QsButton(Icons.Rounded.Wifi, "WiFi", isDark) {
                    context.startActivity(
                        Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    onDismiss()
                }
                QsButton(Icons.Rounded.Bluetooth, "Bluetooth", isDark) {
                    context.startActivity(
                        Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    onDismiss()
                }
                QsButton(Icons.Rounded.VolumeUp, "Звук", isDark) {
                    context.startActivity(
                        Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    onDismiss()
                }
                QsButton(Icons.Rounded.Brightness6, "Дисплей", isDark) {
                    context.startActivity(
                        Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    onDismiss()
                }
                QsButton(Icons.Rounded.Notifications, "Уведомления", isDark, onClick = onOpenNotifications)
            }
        }
    }
}

@Composable
private fun QsButton(icon: ImageVector, label: String, isDark: Boolean, onClick: () -> Unit) {
    val bg = if (isDark) Color(0xFF1A1A35) else Color(0xFFF0F0F8)
    val textCol = if (isDark) Gray80 else LightText

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = Accent, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 12.sp, color = textCol)
    }
}

@Composable
private fun sliderColors(isDark: Boolean) = SliderDefaults.colors(
    thumbColor = Accent,
    activeTrackColor = Accent,
    inactiveTrackColor = if (isDark) Gray20 else LightDivider
)
