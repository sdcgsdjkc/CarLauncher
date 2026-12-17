package com.vladislav.carlauncher.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vladislav.carlauncher.data.AppInfo
import com.vladislav.carlauncher.ui.components.AppIconCard
import com.vladislav.carlauncher.ui.theme.*

@Composable
fun AppPickerOverlay(
    apps: List<AppInfo>,
    isDark: Boolean,
    slotIndex: Int,
    pinnedPackages: Set<String> = emptySet(),
    onSelect: (Int, String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, apps, pinnedPackages) {
        apps.filter { it.packageName !in pinnedPackages }
            .let { list ->
                if (query.isBlank()) list
                else list.filter { it.name.contains(query.trim(), ignoreCase = true) }
            }
    }

    val sheetBg  = if (isDark) Color(0xFF10101E) else LightSurface
    val handleBg = if (isDark) Gray20 else LightDivider
    val divColor = if (isDark) Divider else LightDivider
    val labelCol = if (isDark) Gray60 else LightTextSub

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.70f))
            .clickable(onClick = onDismiss)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.80f)
                .fillMaxHeight(0.88f)
                .align(Alignment.Center)
                .clip(RoundedCornerShape(20.dp))
                .background(sheetBg)
                .clickable(enabled = false) {}
        ) {
            Column(modifier = Modifier.fillMaxSize()) {

                // Handle
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .size(width = 36.dp, height = 3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(handleBg)
                        .align(Alignment.CenterHorizontally)
                )

                Spacer(Modifier.height(12.dp))

                // Header
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (slotIndex >= 0) "Приложение для слота ${slotIndex + 1}" else "Выберите приложение",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDark) androidx.compose.ui.graphics.Color.White else com.vladislav.carlauncher.ui.theme.LightText,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, "Закрыть", tint = labelCol, modifier = Modifier.size(24.dp))
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Search
                PickerSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    isDark = isDark,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
                )

                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(divColor))
                Spacer(Modifier.height(8.dp))

                if (filtered.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Ничего не найдено", color = labelCol, fontSize = 13.sp)
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 100.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.packageName }) { app ->
                            AppIconCard(
                                app = app,
                                isDark = isDark,
                                cardWidth = 100.dp,
                                containerSize = 58.dp,
                                iconSize = 38.dp,
                                onClick = {
                                    onSelect(slotIndex, app.packageName)
                                    onDismiss()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val bg      = if (isDark) Color(0xFF1A1A30) else Color(0xFFEEEEF5)
    val iconCol = if (isDark) Gray60 else LightTextSub
    val hintCol = if (isDark) Gray60 else LightTextSub
    val textCol = if (isDark) White else LightText

    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(RadiusInner))
            .background(bg)
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Search, null, tint = iconCol, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text("Поиск…", color = hintCol, fontSize = 15.sp)
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                textStyle = TextStyle(color = textCol, fontSize = 15.sp),
                cursorBrush = SolidColor(Accent),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            Box(Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable { onQueryChange("") },
                contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, "Очистить поиск", tint = iconCol, modifier = Modifier.size(20.dp))
            }
        }
    }
}
