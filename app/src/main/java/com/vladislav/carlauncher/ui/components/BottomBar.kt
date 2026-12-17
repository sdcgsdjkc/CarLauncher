package com.vladislav.carlauncher.ui.components

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vladislav.carlauncher.ui.theme.*
import kotlinx.coroutines.delay
import java.util.*

private val LocalBarDark = compositionLocalOf { true }

@Composable
fun BottomBar(
    isDark: Boolean,
    onOpenDrawer: () -> Unit,
    onOpenSettings: () -> Unit,
    onGoHome: () -> Unit = {},
    /** Есть куда возвращаться кнопкой «Назад»; на главном без правки — нет, кнопка приглушена (аудит 2, #1) */
    backEnabled: Boolean = true,
    /** Сейчас открыт главный экран — только тогда «Домой» подсвечен */
    homeActive: Boolean = true,
    hideMusic: Boolean = false,
    mediaTitle: String = "Воспроизведение",
    mediaArtist: String = "Нет медиа",
    mediaArtwork: Bitmap? = null,
    mediaPlaying: Boolean = false,
    btDeviceName: String? = null,
    btConnected: Boolean = false,
    obdData: () -> com.vladislav.carlauncher.data.Obd2Data = { com.vladislav.carlauncher.data.Obd2Data() },
    obdConnected: Boolean = false,
    starline: com.vladislav.carlauncher.data.StarlineState? = null,
    wifiConnected: Boolean = false,
    internetOnline: Boolean = false,
    onCellular: Boolean = false,
    gpsHasFix: Boolean = false,
    onOpenEqualizer: () -> Unit = {},
    onPlayPause: () -> Unit = {},
    onSkipPrevious: () -> Unit = {},
    onSkipNext: () -> Unit = {},
    onExpandPlayer: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context  = LocalContext.current
    val barBg    = if (isDark) Color(0xFF0A0B18) else Color(0xFFF6F6FB)
    val divColor = if (isDark) Color(0xFF1A1A30) else Color(0xFFD8D8E4)

    CompositionLocalProvider(LocalBarDark provides isDark) {
        Column(modifier = modifier) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(divColor))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .background(barBg)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // ── Nav buttons ───────────────────────────────────
                NavBtn(icon = Icons.AutoMirrored.Rounded.ArrowBack, desc = "Назад", enabled = backEnabled,
                    onClick = { (context as? Activity)?.onBackPressed() })
                Spacer(Modifier.width(4.dp))
                NavBtn(icon = Icons.Rounded.Home, desc = "Домой", tint = if (homeActive) Accent else null, onClick = onGoHome)
                Spacer(Modifier.width(4.dp))
                NavBtn(icon = Icons.Rounded.Apps, desc = "Все приложения", onClick = onOpenDrawer)

                if (!hideMusic) {
                    BarDivider()

                    // ── Music player ──────────────────────────────────
                    MusicPlayer(
                        modifier = Modifier.weight(1f),
                        title = mediaTitle,
                        artist = mediaArtist,
                        artwork = mediaArtwork,
                        playing = mediaPlaying,
                        onPlayPause = onPlayPause,
                        onSkipPrevious = onSkipPrevious,
                        onSkipNext = onSkipNext,
                        onExpand = onExpandPlayer,
                        context = context
                    )

                    BarDivider()
                } else {
                    Spacer(Modifier.weight(1f))
                    BarDivider()
                }

                // ── Shortcuts ─────────────────────────────────────
                ShortcutBtn(
                    icon = Icons.Rounded.Navigation, desc = "2ГИС",
                    tint = Accent,
                    onClick = { launchPackageOrAction(context, "ru.dublgis.dgismobile",
                        Intent(Intent.ACTION_VIEW, android.net.Uri.parse("dgis://"))) }
                )
                Spacer(Modifier.width(8.dp))
                ShortcutBtn(icon = Icons.Rounded.GraphicEq, desc = "Эквалайзер", onClick = onOpenEqualizer)
                Spacer(Modifier.width(8.dp))
                ShortcutBtn(icon = Icons.Rounded.Settings, desc = "Настройки", onClick = onOpenSettings)

                BarDivider()

                // ── Status + OBD column ──────────────────────────
                val statusTint = if (isDark) Gray60 else LightTextSub
                val offTint = if (isDark) Color(0xFF2A2A40) else Color(0xFFCCCCD5)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BtStatus(deviceName = btDeviceName, connected = btConnected, isDark = isDark)
                        Spacer(Modifier.width(8.dp))
                        // Wi-Fi → значок Wi-Fi; иначе SIM → значок сотовой сети.
                        // Яркий — есть интернет; приглушённый — сеть без интернета (напр. AP регистратора).
                        val netIcon = if (!wifiConnected && onCellular) Icons.Rounded.SignalCellularAlt else Icons.Rounded.Wifi
                        val netTint = when {
                            internetOnline -> Accent
                            wifiConnected -> statusTint
                            else -> offTint
                        }
                        Icon(netIcon, null, tint = netTint, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Rounded.GpsFixed, null,
                            tint = if (gpsHasFix) Accent else offTint,
                            modifier = Modifier.size(20.dp))
                    }
                    if (obdConnected) {
                        Spacer(Modifier.height(4.dp))
                        ObdMiniStatus(obdData, statusTint)
                    } else if (starline?.ok == true && (starline.voltage != null || starline.engineTempC != null)) {
                        // OBD нет — показываем вольтаж и температуру двигателя со StarLine
                        Spacer(Modifier.height(4.dp))
                        VoltTempStatus(starline.voltage, starline.engineTempC, statusTint)
                    }
                }

                Spacer(Modifier.width(14.dp))

                // ── Clock ─────────────────────────────────────────
                LiveClock()
            }
        }
    }
}

// ── BT status with device name ────────────────────────────────────────────
@Composable
private fun BtStatus(deviceName: String?, connected: Boolean, isDark: Boolean) {
    // Выкл — серый ≥3:1 и перечёркнутый значок (не только цветом), аудит #5
    val btColor   = if (connected) accentText(isDark) else (if (isDark) Gray60 else LightTextSub)

    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(if (connected) Icons.Rounded.Bluetooth else Icons.Rounded.BluetoothDisabled,
            if (connected) "Bluetooth подключён" else "Bluetooth не подключён", tint = btColor, modifier = Modifier.size(24.dp))
        if (connected && deviceName != null) {
            Spacer(Modifier.width(4.dp))
            Text(
                text = deviceName.take(12),
                fontSize = 13.sp,
                color = btColor,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ── Music player widget ───────────────────────────────────────────────────
@Composable
private fun MusicPlayer(
    modifier: Modifier = Modifier,
    title: String,
    artist: String,
    artwork: Bitmap?,
    playing: Boolean,
    onPlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onExpand: () -> Unit,
    context: Context
) {
    val dark     = LocalBarDark.current
    val albumBg  = if (dark) Color(0xFF1C1F3C) else Color(0xFFE9E9F1)
    val titleCol = if (dark) Gray80 else LightText
    val subCol   = if (dark) Gray60 else LightTextSub

    Row(
        modifier = modifier.padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Album art (tap to expand)
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(albumBg)
                .clickable(onClick = onExpand),
            contentAlignment = Alignment.Center
        ) {
            if (artwork != null) {
                Image(
                    bitmap = artwork.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = artworkFilter(dark),
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Rounded.MusicNote, null,
                    tint = if (dark) Gray60 else LightTextSub,
                    modifier = Modifier.size(36.dp))
            }
        }

        Spacer(Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f).clickable(onClick = onExpand)) {
            // Заглушки «Воспроизведение»/«Нет медиа» → понятный текст (аудит 2, #12)
            Text(com.vladislav.carlauncher.ui.mediaTitleText(title), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = titleCol,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(com.vladislav.carlauncher.ui.mediaArtistText(title, artist), fontSize = 14.sp, fontWeight = FontWeight.Light, color = subCol,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        Spacer(Modifier.width(6.dp))

        // Transport controls
        CircleIconBtn(icon = Icons.Rounded.SkipPrevious, desc = "Предыдущий трек", onClick = onSkipPrevious)
        Spacer(Modifier.width(8.dp))
        CircleIconBtn(
            icon = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            desc = if (playing) "Пауза" else "Воспроизвести",
            primary = true,
            onClick = onPlayPause
        )
        Spacer(Modifier.width(8.dp))
        CircleIconBtn(icon = Icons.Rounded.SkipNext, desc = "Следующий трек", onClick = onSkipNext)
    }
}

// ── Live clock ────────────────────────────────────────────────────────────
@Composable
private fun LiveClock() {
    val dark = LocalBarDark.current
    var timeStr by remember { mutableStateOf(clockStr()) }
    var dateStr by remember { mutableStateOf(dateStr()) }
    LaunchedEffect(Unit) { while (true) { timeStr = clockStr(); dateStr = dateStr(); delay(10_000) } }

    Column(horizontalAlignment = Alignment.End) {
        Text(timeStr, fontSize = 32.sp, fontWeight = FontWeight.Light,
            color = if (dark) White else LightText, letterSpacing = (-0.5).sp, lineHeight = 32.sp)
        Text(dateStr, fontSize = 12.sp, color = if (dark) Gray60 else LightTextSub,
            letterSpacing = 0.5.sp)
    }
}

private fun dateStr(): String {
    val c = Calendar.getInstance()
    val days = arrayOf("Вс", "Пн", "Вт", "Ср", "Чт", "Пт", "Сб")
    val months = arrayOf("янв", "фев", "мар", "апр", "май", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
    return "${days[c.get(Calendar.DAY_OF_WEEK) - 1]}, ${c.get(Calendar.DAY_OF_MONTH)} ${months[c.get(Calendar.MONTH)]}"
}

private fun clockStr(): String {
    val c = Calendar.getInstance()
    return String.format("%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
}

// ── Helpers ───────────────────────────────────────────────────────────────
@Composable
private fun NavBtn(icon: ImageVector, desc: String, tint: Color? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val dark = LocalBarDark.current
    val defaultTint = if (dark) Gray60 else LightTextSub
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.82f else 1f, tween(100), label = "s")

    Box(
        modifier = Modifier.size(62.dp).graphicsLayer { scaleX = s; scaleY = s; alpha = if (enabled) 1f else 0.3f }.clip(CircleShape)
            .clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc,
            tint = if (pressed) (if (dark) White else LightText) else (tint ?: defaultTint),
            modifier = Modifier.size(36.dp))
    }
}

@Composable
private fun ShortcutBtn(icon: ImageVector, desc: String, tint: Color? = null, onClick: () -> Unit) {
    val dark     = LocalBarDark.current
    val normBg   = if (dark) Color(0xFF1C1F3C) else Color(0xFFE9E9F1)
    val pressBg  = if (dark) Color(0xFF2A2E55) else LightPress
    val defTint  = if (dark) Gray80 else LightTextSub
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val shape = RoundedCornerShape(18.dp)

    Box(
        modifier = Modifier.size(62.dp).clip(shape)
            .background(if (pressed) pressBg else normBg)
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc,
            tint = if (pressed) (if (dark) White else LightText) else (tint ?: defTint),
            modifier = Modifier.size(30.dp))
    }
}

@Composable
private fun CircleIconBtn(icon: ImageVector, desc: String, primary: Boolean = false, onClick: () -> Unit) {
    val dark = LocalBarDark.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val bg = when {
        primary -> if (pressed) Accent.copy(alpha = 0.7f) else Accent
        pressed -> if (dark) Color(0xFF2A2E55) else LightPress
        else -> if (dark) Color(0x1FFFFFFF) else Color(0x14000000)
    }
    Box(
        modifier = Modifier.size(if (primary) 60.dp else 52.dp).clip(CircleShape).background(bg)
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = if (primary || dark) White else LightText,
            modifier = Modifier.size(if (primary) 32.dp else 28.dp))
    }
}

@Composable
private fun BarDivider() {
    val dark = LocalBarDark.current
    Box(Modifier.padding(horizontal = 10.dp).width(1.dp).height(72.dp)
        .background(if (dark) Divider else LightDivider))
}

private fun launchPackageOrAction(context: Context, pkg: String, fallback: Intent) {
    (context.packageManager.getLaunchIntentForPackage(pkg)
        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ?: fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        .let { try { context.startActivity(it) } catch (_: Exception) {} }
}


/** Отдельная composable: данные OBD читаются здесь, перекомпоновывается только эта строка. */
@Composable
private fun ObdMiniStatus(obdData: () -> com.vladislav.carlauncher.data.Obd2Data, tint: Color) {
    val d = obdData()
    VoltTempStatus(d.voltage, d.coolantTemp, tint)
}

/** \u0412\u043E\u043B\u044C\u0442\u0430\u0436 + \u0442\u0435\u043C\u043F\u0435\u0440\u0430\u0442\u0443\u0440\u0430 \u0434\u0432\u0438\u0433\u0430\u0442\u0435\u043B\u044F \u0432 \u043F\u0440\u0430\u0432\u043E\u043C \u043D\u0438\u0437\u0443 (OBD \u0438\u043B\u0438 StarLine). */
@Composable
private fun VoltTempStatus(voltage: Float?, temp: Int?, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.BatteryChargingFull, null, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(2.dp))
        Text(voltage?.let { "%.1fV".format(it) } ?: "\u2014", fontSize = 12.sp, color = tint, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(10.dp))
        Icon(Icons.Rounded.Thermostat, null, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(2.dp))
        Text(temp?.let { "$it\u00B0" } ?: "\u2014", fontSize = 12.sp, color = tint, fontWeight = FontWeight.Medium)
    }
}
