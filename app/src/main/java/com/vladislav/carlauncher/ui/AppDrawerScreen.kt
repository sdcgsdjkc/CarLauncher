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
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PushPin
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
import kotlinx.coroutines.launch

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
    onDismiss: () -> Unit,
    /** Долгое нажатие → «На главный экран»; возвращает текст подтверждения (аудит 2, #31) */
    onAddToHome: (String) -> String = { "" },
    /** Долгое нажатие → «В быстрый доступ»; возвращает текст подтверждения */
    onAddToQuick: (String) -> String = { "" },
) {
    var query by remember { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<AppInfo?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(notice) { if (notice != null) { kotlinx.coroutines.delay(3_000); notice = null } }
    androidx.activity.compose.BackHandler(enabled = menuFor != null) { menuFor = null }
    val context = androidx.compose.ui.platform.LocalContext.current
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
    val labelCol = if (isDark) Gray60 else LightTextSub   // было Gray40 — 2.3:1 (аудит #11)
    val pageScope = rememberCoroutineScope()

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
                        onAppClick = { pkg -> onAppClick(pkg); onDismiss() },
                        onAppLongClick = { menuFor = it }
                    )
                }
            }

            // ── Page indicators ──────────────────────────────────────
            if (pages.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Точки страниц нажимаются (48 dp зона) — листать можно не только свайпом (аудит #11)
                    repeat(pages.size) { i ->
                        val isActive = pagerState.currentPage == i
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(onClickLabel = "Страница ${i + 1}") {
                                    pageScope.launch { pagerState.animateScrollToPage(i) }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier
                                    .size(if (isActive) 12.dp else 10.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isActive) Accent
                                        else (if (isDark) Gray60 else LightTextSub).copy(alpha = 0.6f)
                                    )
                            )
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(14.dp))
            }
        }

        // Меню по долгому нажатию (аудит 2, #31) — статичная карточка по центру, без анимаций
        menuFor?.let { app ->
            val cardBg = if (isDark) Color(0xFF15172E) else Color.White
            val textCol = if (isDark) White else LightText
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
                .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null) { menuFor = null },
                contentAlignment = Alignment.Center) {
                Column(Modifier.width(420.dp).clip(RoundedCornerShape(RadiusCard)).background(cardBg)
                    .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null) {}
                    .padding(20.dp)) {
                    Text(app.name, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = textCol, maxLines = 1)
                    Spacer(Modifier.height(14.dp))
                    MenuAction("На главный экран", Icons.Rounded.AddToHomeScreen, isDark) {
                        notice = onAddToHome(app.packageName); menuFor = null
                    }
                    MenuAction("В быстрый доступ", Icons.Rounded.PushPin, isDark) {
                        notice = onAddToQuick(app.packageName); menuFor = null
                    }
                    MenuAction("О приложении", Icons.Rounded.Info, isDark) {
                        menuFor = null
                        try {
                            context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.parse("package:${app.packageName}")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (_: Exception) {}
                    }
                }
            }
        }

        notice?.takeIf { it.isNotBlank() }?.let { msg ->
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)
                .clip(RoundedCornerShape(RadiusInner)).background(if (isDark) Color(0xF2232646) else Color(0xF214142B))
                .padding(horizontal = 20.dp, vertical = 14.dp)) {
                Text(msg, fontSize = 15.sp, color = White)
            }
        }
    }
}

@Composable
private fun AppGridPage(
    apps: List<AppInfo>,
    isDark: Boolean,
    onAppClick: (String) -> Unit,
    onAppLongClick: (AppInfo) -> Unit = {}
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
                            onLongClick = { onAppLongClick(app) },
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
private fun MenuAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, isDark: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = TouchPrimary).clip(RoundedCornerShape(RadiusInner))
        .clickable(onClick = onClick).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = accentText(isDark), modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, fontSize = 16.sp, color = if (isDark) White else LightText)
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
    val iconCol = if (isDark) Gray60 else LightTextSub
    val hintCol = if (isDark) Gray60 else LightTextSub   // было 1.96:1 (аудит #11)
    val textCol = if (isDark) White else LightText

    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(RadiusInner))
            .background(bg)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Search, null, tint = iconCol, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text("Поиск…", color = hintCol, fontSize = 15.sp, fontWeight = FontWeight.Light)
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
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { onQueryChange("") },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, "Очистить поиск", tint = iconCol, modifier = Modifier.size(22.dp))
            }
        }
    }
}
