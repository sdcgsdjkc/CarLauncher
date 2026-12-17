package com.vladislav.carlauncher.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vladislav.carlauncher.ui.theme.*
import kotlinx.coroutines.delay
import java.util.*

private data class TimeState(
    val hours: String,
    val minutes: String,
    val seconds: String,
    val secondsEven: Boolean,
    val amPm: String,
    val dateLine: String
)

private fun snap(): TimeState {
    val c = Calendar.getInstance()
    val h = c.get(Calendar.HOUR_OF_DAY)
    val dow = arrayOf("ВС", "ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ")[c.get(Calendar.DAY_OF_WEEK) - 1]
    val months = arrayOf("ЯНВ", "ФЕВ", "МАР", "АПР", "МАЙ", "ИЮН",
                         "ИЮЛ", "АВГ", "СЕН", "ОКТ", "НОЯ", "ДЕК")
    return TimeState(
        hours       = String.format("%02d", h),
        minutes     = String.format("%02d", c.get(Calendar.MINUTE)),
        seconds     = String.format("%02d", c.get(Calendar.SECOND)),
        secondsEven = c.get(Calendar.SECOND) % 2 == 0,
        amPm        = if (h < 12) "AM" else "PM",
        dateLine    = "$dow  ${c.get(Calendar.DAY_OF_MONTH)} ${months[c.get(Calendar.MONTH)]} ${c.get(Calendar.YEAR)}"
    )
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun ClockWidget(modifier: Modifier = Modifier) {
    var s by remember { mutableStateOf(snap()) }
    LaunchedEffect(Unit) { while (true) { s = snap(); delay(1000) } }

    // Direct colon alpha — no animation object overhead
    val colonAlpha = if (s.secondsEven) 0.9f else 0.25f

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start
    ) {

        // ── Time ──────────────────────────────────────────────
        Row(verticalAlignment = Alignment.Bottom) {

            // Hours
            AnimatedContent(
                targetState = s.hours,
                transitionSpec = {
                    (slideInVertically(tween(200)) { -it } + fadeIn(tween(160))) togetherWith
                    (slideOutVertically(tween(160)) { it } + fadeOut(tween(120)))
                },
                label = "h"
            ) { h ->
                Text(
                    text = h,
                    fontSize = 96.sp,
                    fontWeight = FontWeight.Thin,
                    color = White,
                    letterSpacing = (-4).sp,
                    lineHeight = 96.sp
                )
            }

            // Colon — blinks every second, no animation object
            Text(
                text = ":",
                fontSize = 96.sp,
                fontWeight = FontWeight.Thin,
                color = White.copy(alpha = colonAlpha),
                letterSpacing = (-4).sp,
                lineHeight = 96.sp,
                modifier = Modifier.padding(horizontal = 2.dp)
            )

            // Minutes
            AnimatedContent(
                targetState = s.minutes,
                transitionSpec = {
                    (slideInVertically(tween(200)) { -it } + fadeIn(tween(160))) togetherWith
                    (slideOutVertically(tween(160)) { it } + fadeOut(tween(120)))
                },
                label = "m"
            ) { m ->
                Text(
                    text = m,
                    fontSize = 96.sp,
                    fontWeight = FontWeight.Thin,
                    color = White,
                    letterSpacing = (-4).sp,
                    lineHeight = 96.sp
                )
            }

            // Seconds + AM/PM — vertical stack, bottom-aligned
            Column(
                modifier = Modifier.padding(start = 10.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.Start
            ) {
                AnimatedContent(
                    targetState = s.seconds,
                    transitionSpec = {
                        (slideInVertically(tween(160)) { -it } + fadeIn(tween(120))) togetherWith
                        (slideOutVertically(tween(120)) { it } + fadeOut(tween(100)))
                    },
                    label = "s"
                ) { sec ->
                    Text(
                        text = sec,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraLight,
                        color = Accent,
                        lineHeight = 22.sp
                    )
                }
                Text(
                    text = s.amPm,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Light,
                    color = Gray60,
                    letterSpacing = 1.5.sp
                )
            }
        }

        Spacer(Modifier.height(2.dp))

        // ── Date ──────────────────────────────────────────────
        Text(
            text = s.dateLine,
            fontSize = 13.sp,
            fontWeight = FontWeight.Light,
            color = Gray60,
            letterSpacing = 1.sp
        )
    }
}
