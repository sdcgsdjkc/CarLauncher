package com.vladislav.carlauncher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.vladislav.carlauncher.ui.theme.*
import kotlinx.coroutines.delay

/** Одно обратимое действие: текст плашки и что сделать по «Отменить». */
class UndoAction(val text: String, val undo: () -> Unit) {
    /** Уникальный ключ показа — новая плашка перезапускает таймер. */
    val shownAt: Long = System.nanoTime()
}

/**
 * Плашка «… · Отменить» (~5 с) внизу по центру. Общая для главного экрана и настроек (аудит 2, #5).
 * Статичная, без анимаций.
 */
@Composable
fun UndoBar(action: UndoAction?, isDark: Boolean, onDone: () -> Unit, modifier: Modifier = Modifier) {
    if (action == null) return
    LaunchedEffect(action.shownAt) { delay(5_000); onDone() }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(RadiusInner))
            .background(if (isDark) Color(0xF2232646) else Color(0xF214142B))
            .padding(start = 20.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(action.text, fontSize = 15.sp, color = White)
        Spacer(Modifier.width(16.dp))
        Box(
            Modifier.heightIn(min = TouchMin).clip(RoundedCornerShape(RadiusChip))
                .clickable { action.undo(); onDone() }
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("Отменить", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF7DB2FF))
        }
    }
}
