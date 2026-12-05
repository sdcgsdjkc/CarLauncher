package com.vladislav.carlauncher.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build

class AppRepository(private val context: Context) {

    fun getInstalledApps(): List<AppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PackageManager.MATCH_ALL.toLong()
        } else {
            0L
        }

        val resolveInfoList: List<ResolveInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val launcherApps = resolveInfoList
            .filter { it.activityInfo.packageName != context.packageName }
            .map { info ->
                AppInfo(
                    name = info.loadLabel(pm).toString(),
                    packageName = info.activityInfo.packageName,
                    icon = info.loadIcon(pm)
                )
            }

        val knownPackages = launcherApps.map { it.packageName }.toSet()
        val hiddenApps = findHiddenApps(pm, knownPackages)

        return (launcherApps + hiddenApps)
            .distinctBy { it.packageName }
            .sortedBy { it.name.lowercase() }
    }

    @Suppress("QueryPermissionsNeeded")
    private fun findHiddenApps(pm: PackageManager, knownPackages: Set<String>): List<AppInfo> {
        val result = mutableListOf<AppInfo>()
        val patterns = listOf("bluetooth", "蓝牙", "btphone", "btmusic", "bt phone", "bt music")
        try {
            for (app in pm.getInstalledApplications(0)) {
                if (app.packageName in knownPackages) continue
                if (app.packageName == context.packageName) continue
                if (app.packageName == "com.android.bluetooth") continue

                val label = try { pm.getApplicationLabel(app).toString() } catch (_: Exception) { continue }
                val labelLc = label.lowercase()

                if (patterns.any { labelLc.contains(it) }) {
                    val mainIntent = Intent(Intent.ACTION_MAIN).apply { setPackage(app.packageName) }
                    @Suppress("DEPRECATION")
                    val activities = pm.queryIntentActivities(mainIntent, 0)
                    if (activities.isNotEmpty()) {
                        result.add(AppInfo(
                            name = label,
                            packageName = app.packageName,
                            icon = app.loadIcon(pm)
                        ))
                    }
                }
            }
        } catch (_: Exception) {}
        return result
    }

    fun launchApp(packageName: String) {
        val pm = context.packageManager
        val intent = pm.getLaunchIntentForPackage(packageName)
            ?: run {
                // Fallback for apps without LAUNCHER category (e.g. FYT Bluetooth)
                val mainIntent = Intent(Intent.ACTION_MAIN).apply { setPackage(packageName) }
                @Suppress("DEPRECATION")
                val activities = pm.queryIntentActivities(mainIntent, 0)
                activities.firstOrNull()?.let { ri ->
                    Intent(Intent.ACTION_MAIN).apply {
                        setClassName(ri.activityInfo.packageName, ri.activityInfo.name)
                    }
                }
            }
        intent?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }?.let {
            try { context.startActivity(it) } catch (_: Exception) {}
        }
    }

}
