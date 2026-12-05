package com.vladislav.carlauncher.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.accompanist.drawablepainter.rememberDrawablePainter
import com.vladislav.carlauncher.data.AppInfo
import com.vladislav.carlauncher.ui.theme.*

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppIconCard(
    app: AppInfo,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    isDark: Boolean = true,
    modifier: Modifier = Modifier,
    iconSize: Dp = 44.dp,
    cardWidth: Dp = 90.dp,
    containerSize: Dp = 64.dp,
    showLabel: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val lite = LocalLiteMode.current
    val scale by animateFloatAsState(
        targetValue = if (isPressed && lite < 2) 0.88f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "scale"
    )

    // Нейтральная «стеклянная» плашка: иконки сами по себе цветные, пёстрый фон не нужен
    val bgColor = if (isDark) androidx.compose.ui.graphics.Color(0xFF1C1F3C) else androidx.compose.ui.graphics.Color(0xFFE9E9F1)

    Column(
        modifier = modifier
            .scale(scale)
            .width(cardWidth)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(containerSize)
                .clip(RoundedCornerShape(containerSize * 0.28f))
                .background(bgColor.copy(alpha = if (isPressed) 0.70f else 1f)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = rememberDrawablePainter(drawable = app.icon),
                contentDescription = app.name,
                modifier = Modifier.size(iconSize)
            )
        }

        if (showLabel) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = app.name,
                fontSize = 13.sp,
                color = if (isDark) Gray80 else LightText,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                letterSpacing = 0.1.sp
            )
        }
    }
}
