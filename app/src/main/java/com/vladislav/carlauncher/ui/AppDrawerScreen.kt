package com.vladislav.carlauncher.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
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

private const val COLUMNS = 5
private const val ROWS = 3
private const val ITEMS_PER_PAGE = COLUMNS * ROWS

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppDrawerScreen(
    apps: List<AppInfo>,
    isDark: Boolean,
    iconSizeMode: Int = 1,
    onAppClick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered by remember(apps) {
        derivedStateOf {
            if (query.isBlank()) apps
            else apps.filter { it.name.contains(query.trim(), ignoreCase = true) }
        }
    }

    val pages = remember(filtered) { filtered.chunked(ITEMS_PER_PAGE) }
    val pagerState = rememberPagerState(pageCount = { pages.size.coerceAtLeast(1) })

    val bg       = if (isDark) Color(0xFF060612) else Color(0xFFF2F2F8)
    val divColor = if (isDark) Divider else LightDivider
    val labelCol = if (isDark) Gray40 else LightTextSub

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {

            // ── Top bar ──────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Приложения",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isDark) White else LightText
                )
                Spacer(Modifier.width(16.dp))

                DrawerSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    isDark = isDark,
                    modifier = Modifier.weight(1f)
                )

                Spacer(Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Закрыть",
                        tint = labelCol,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Box(Modifier.fillMaxWidth().height(1.dp).background(divColor))

            // ── Pager with app grid ──────────────────────────────────
            if (filtered.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("Ничего не найдено", color = labelCol, fontSize = 15.sp)
                }
            } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) { pageIndex ->
                    val pageApps = pages.getOrElse(pageIndex) { emptyList() }
                    AppGridPage(
                        apps = pageApps,
                        isDark = isDark,
                        onAppClick = { pkg -> onAppClick(pkg); onDismiss() }
                    )
                }
            }

            // ── Page indicators ──────────────────────────────────────
            if (pages.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp, top = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(pages.size) { i ->
                        val isActive = pagerState.currentPage == i
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .size(if (isActive) 10.dp else 7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isActive) Accent
                                    else (if (isDark) Gray40 else LightDivider)
                                )
                        )
                    }
                }
            } else {
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun AppGridPage(
    apps: List<AppInfo>,
    isDark: Boolean,
    onAppClick: (String) -> Unit
) {
    // Fill grid: ROWS rows x COLUMNS columns
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        for (row in 0 until ROWS) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                for (col in 0 until COLUMNS) {
                    val idx = row * COLUMNS + col
                    if (idx < apps.size) {
                        val app = apps[idx]
                        AppIconCard(
                            app = app,
                            isDark = isDark,
                            onClick = { onAppClick(app.packageName) },
                            cardWidth = 120.dp,
                            containerSize = 72.dp,
                            iconSize = 52.dp,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val bg      = if (isDark) Color(0xFF101028) else Color(0xFFF0F0F8)
    val iconCol = if (isDark) Gray40 else LightTextSub
    val hintCol = if (isDark) Gray40 else LightDivider
    val textCol = if (isDark) White else LightText

    Row(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Search, null, tint = iconCol, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text("Поиск...", color = hintCol, fontSize = 15.sp, fontWeight = FontWeight.Light)
            }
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
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable { onQueryChange("") },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, null, tint = iconCol, modifier = Modifier.size(18.dp))
            }
        }
    }
}
