package com.vladislav.carlauncher.ui.components

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.vladislav.carlauncher.ui.theme.*

/** Состояние разрешений лаунчера. Пересчитывается при возврате на экран (onResume). */
data class PermState(val notifications: Boolean, val writeSettings: Boolean, val location: Boolean, val defaultHome: Boolean)

fun readPermState(context: Context): PermState {
    val nls = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        ?.contains(context.packageName) == true
    val write = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Settings.System.canWrite(context) else true
    val loc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    return PermState(nls, write, loc, isDefaultHome(context))
}

fun isDefaultHome(context: Context): Boolean = try {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true
    } else {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName == context.packageName
    }
} catch (_: Exception) { false }

/** Перечитывает разрешения при каждом возврате в приложение. */
@Composable
fun rememberPermState(): PermState {
    val context = LocalContext.current
    var state by remember { mutableStateOf(readPermState(context)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) state = readPermState(context) }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return state
}

/**
 * Список разрешений с кнопками — общий для первой настройки и раздела «Система» (аудит 2, #29).
 * Геолокация запрашивается прямо отсюда, лаунчер по умолчанию — через RoleManager (API 29).
 */
@Composable
fun PermissionsList(isDark: Boolean, cardBg: Color, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val base = rememberPermState()
    var locGranted by remember { mutableStateOf<Boolean?>(null) }
    var homeHeld by remember { mutableStateOf<Boolean?>(null) }
    val perms = base.copy(location = locGranted ?: base.location, defaultHome = homeHeld ?: base.defaultHome)

    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        locGranted = ok
    }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        homeHeld = isDefaultHome(context)
    }
    fun open(intent: Intent) = try { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PermissionRow("Доступ к уведомлениям", "Показывать трек и управлять музыкой", perms.notifications,
            "Открыть", isDark, cardBg) { open(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) }
        PermissionRow("Изменение настроек", "Яркость экрана из лаунчера", perms.writeSettings,
            "Открыть", isDark, cardBg) {
            open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")))
        }
        PermissionRow("Геолокация", "Скорость по GPS и погода", perms.location,
            "Разрешить", isDark, cardBg) {
            try { locLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) } catch (_: Exception) {}
        }
        PermissionRow("Основной экран", "Кнопка «Домой» открывает этот лаунчер", perms.defaultHome,
            "Выбрать", isDark, cardBg) {
            var started = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    val rm = context.getSystemService(RoleManager::class.java)
                    if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
                        roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME)); started = true
                    }
                } catch (_: Exception) {}
            }
            if (!started) open(Intent(Settings.ACTION_HOME_SETTINGS))
        }
    }
}

@Composable
private fun PermissionRow(
    title: String, desc: String, granted: Boolean, action: String,
    isDark: Boolean, cardBg: Color, onRequest: () -> Unit
) {
    val textCol = if (isDark) White else LightText
    val subCol = if (isDark) Gray60 else LightTextSub
    Row(
        Modifier.fillMaxWidth().heightIn(min = TouchPrimary).clip(RoundedCornerShape(RadiusInner)).background(cardBg)
            .clickable(enabled = !granted, onClick = onRequest)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.Error, null,
            tint = if (granted) Color(0xFF34C759) else Accent, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = textCol)
            Text(desc, fontSize = 12.sp, color = subCol)
        }
        if (granted) {
            Text("Разрешено", fontSize = 13.sp, color = subCol)
        } else {
            Box(Modifier.heightIn(min = TouchMin).clip(RoundedCornerShape(RadiusChip))
                .background(Accent.copy(alpha = 0.15f)).padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center) {
                Text(action, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accentText(isDark))
            }
        }
    }
}
