package com.vladislav.carlauncher.ui

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vladislav.carlauncher.ui.theme.*

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FullscreenPlayerScreen(
    title: String,
    artist: String,
    artwork: Bitmap?,
    playing: Boolean,
    positionMs: () -> Long,
    durationMs: Long,
    isDark: Boolean,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrev: () -> Unit,
    onWakeBt: () -> Unit,
    onDismiss: () -> Unit
) {
    val bg = if (isDark) Color(0xFF060810) else Color(0xFFF0F1F6)
    val textCol = if (isDark) White else LightText
    // Фон окрашен обложкой — фиксированный серый давал 3.9–4.5:1; белый 72% читается на любом оттенке (аудит #14)
    val textSub = if (isDark) OnTintSub else Color(0xFF3F3F5A)   // светлая: на розоватом фоне LightTextSub давал ~3:1
    val albumBg = if (isDark) Color(0xFF12122A) else Color(0xFFECECF5)
    val controlBg = if (isDark) Color(0x1FFFFFFF) else Color(0x14000000)

    val hasTrack = title != "Воспроизведение"
    var lastArt by remember { mutableStateOf<Bitmap?>(null) }
    var blurredArt by remember { mutableStateOf<Bitmap?>(null) }
    val lite = LocalLiteMode.current
    LaunchedEffect(artwork, hasTrack, lite) {
        if (lite >= 1) { blurredArt = null; lastArt = null; return@LaunchedEffect }
        if (artwork != null) {
            if (artwork !== lastArt) {
                lastArt = artwork
                // Фоновый поток; старый bitmap не recycle(): он может ещё рисоваться в текущем кадре → crash.
                blurredArt = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    blurBitmap(artwork, radius = 12, downScale = 0.3f) }
            }
        } else if (!hasTrack) {
            lastArt = null
            blurredArt = null
        }
    }

    val artAlpha by animateFloatAsState(
        targetValue = if (artwork != null) 1f else 0f,
        animationSpec = tween(300), label = "artAlpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
    ) {
        // Background: tinted blur (single layer, low alpha for GPU efficiency)
        val bgBlur = blurredArt
        if (bgBlur != null) {
            Image(
                bitmap = bgBlur.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.25f }
            )
        }

        // Close button
        Box(
            modifier = Modifier
                .padding(16.dp)
                .size(56.dp)
                .clip(CircleShape)
                .background(controlBg)
                .clickable(onClick = onDismiss)
                .align(Alignment.TopStart),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.KeyboardArrowDown, "Свернуть плеер", tint = textCol, modifier = Modifier.size(34.dp))
        }
        Row(Modifier.align(Alignment.TopStart).padding(start = 86.dp, top = 32.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.MusicNote, null, tint = textSub, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Сейчас играет", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = textSub)
        }

        // Текущее время в углу — чтобы не дёргать шторку
        var nowStr by remember { mutableStateOf(fsClock()) }
        LaunchedEffect(Unit) { while (true) { nowStr = fsClock(); kotlinx.coroutines.delay(10_000) } }
        Text(nowStr, modifier = Modifier.align(Alignment.TopEnd).padding(end = 34.dp, top = 26.dp),
            fontSize = 46.sp, fontWeight = FontWeight.Normal, color = textCol, letterSpacing = (-1.5).sp)

        // Main content: landscape layout — artwork left, controls right
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 40.dp, vertical = 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Artwork
            Box(
                modifier = Modifier
                    .weight(1f)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(albumBg),
                contentAlignment = Alignment.Center
            ) {
                val artBlur = blurredArt
                if (artBlur != null) {
                    Image(
                        bitmap = artBlur.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)))
                } else {
                    Icon(
                        Icons.Rounded.MusicNote, null,
                        tint = if (isDark) Gray40 else LightDivider,
                        modifier = Modifier.size(80.dp)
                    )
                }
                if (artwork != null) {
                    Image(
                        bitmap = artwork.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        colorFilter = artworkFilter(isDark),
                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = artAlpha }
                    )
                }
            }

            Spacer(Modifier.width(40.dp))

            // Info + controls
            Column(
                modifier = Modifier.weight(1.2f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Title
                Crossfade(targetState = mediaTitleText(title), animationSpec = tween(200), label = "fsTitle") { t ->
                    Text(
                        t, fontSize = 28.sp, fontWeight = FontWeight.Bold,
                        color = textCol, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(6.dp))
                // Artist
                Crossfade(targetState = mediaArtistText(title, artist), animationSpec = tween(200), label = "fsArtist") { a ->
                    Text(
                        a, fontSize = 19.sp, color = textSub,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.height(24.dp))

                // Progress bar
                if (durationMs > 0) {
                    Column(Modifier.fillMaxWidth()) {
                        // Полоска читает позицию в фазе отрисовки (без перекомпоновки)
                        Box(
                            Modifier.fillMaxWidth().height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (isDark) Color(0xFF1A1A35) else Color(0xFFDDDDE8))
                                .drawBehind {
                                    val f = (positionMs().toFloat() / durationMs).coerceIn(0f, 1f)
                                    drawRect(Accent, size = androidx.compose.ui.geometry.Size(size.width * f, size.height))
                                }
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            PositionText(positionMs, textSub)
                            Text(formatTime(durationMs), fontSize = 14.sp, color = textSub)
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                } else {
                    Spacer(Modifier.height(16.dp))
                }

                // Controls
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(40.dp)
                ) {
                    // Prev
                    FsControlBtn(Icons.Rounded.SkipPrevious, "Предыдущий трек", 88.dp, controlBg, textCol) { onSkipPrev() }
                    // Play/Pause (bigger)
                    val playBg = if (playing) Accent else controlBg
                    val playTint = if (playing) White else textCol
                    Box(
                        Modifier
                            .size(112.dp)
                            .clip(CircleShape)
                            .background(playBg)
                            .combinedClickable(onClick = onPlayPause, onLongClick = onWakeBt)
                            .then(
                                if (!playing && isDark) Modifier.border(0.5.dp, Color(0xFF2A2A50), CircleShape)
                                else Modifier
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Пауза" else "Воспроизвести",
                            tint = playTint, modifier = Modifier.size(60.dp)
                        )
                    }
                    // Next
                    FsControlBtn(Icons.Rounded.SkipNext, "Следующий трек", 88.dp, controlBg, textCol) { onSkipNext() }
                }
            }
        }
    }
}

@Composable
private fun FsControlBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    size: androidx.compose.ui.unit.Dp,
    bg: Color,
    tint: Color,
    onClick: () -> Unit
) {
    Box(
        Modifier.size(size).clip(CircleShape).background(bg).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(size * 0.55f))
    }
}

private fun formatTime(ms: Long): String {
    val totalSec = ms / 1000
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%d:%02d".format(min, sec)
}

/** Только этот Text перекомпоновывается раз в секунду. */
@Composable
private fun PositionText(positionMs: () -> Long, color: Color) {
    Text(formatTime(positionMs()), fontSize = 14.sp, color = color)
}

private fun fsClock(): String {
    val c = java.util.Calendar.getInstance()
    return "%02d:%02d".format(c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE))
}
