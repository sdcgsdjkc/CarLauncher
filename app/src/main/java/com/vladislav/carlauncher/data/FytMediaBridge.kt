package com.vladislav.carlauncher.data

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder

/**
 * Keeps FYT/SYU BT Audio alive so it continues broadcasting metadata.
 *
 * Method 1: Bind the native BT Audio widget invisibly (AppWidgetHost).
 *   The system thinks the BT UI is on screen and keeps sending broadcasts.
 *
 * Method 2: Bind to the BT service with BIND_AUTO_CREATE.
 *   Android won't kill the service while our launcher is alive.
 */
class FytMediaBridge(private val context: Context) {

    private var appWidgetHost: AppWidgetHost? = null
    private var widgetView: AppWidgetHostView? = null
    private var widgetId: Int = -1
    private var serviceConnection: ServiceConnection? = null
    private var serviceBound = false

    /** The invisible widget view to embed in the layout (may be null if binding failed) */
    val hostView: AppWidgetHostView? get() = widgetView

    fun start() {
        tryBindWidget()
        tryBindService()
    }

    // ── Method 1: Invisible AppWidget ────────────────────────────────────

    private fun tryBindWidget() {
        try {
            val host = AppWidgetHost(context, HOST_ID)
            appWidgetHost = host
            host.startListening()

            val awm = AppWidgetManager.getInstance(context)
            val providers = awm.installedProviders

            // Log all available widget providers for diagnostics
            val syuProviders = providers.filter {
                it.provider.packageName.startsWith("com.syu.") ||
                it.provider.packageName.startsWith("com.fyt.")
            }
            DebugLog.d(TAG, "FYT/SYU widget providers: ${syuProviders.size}")
            syuProviders.forEach { p ->
                DebugLog.d(TAG, "  -> ${p.provider.flattenToShortString()} label=${p.label}")
            }

            // Find BT Audio widget — try BT first, then music
            val btProvider = syuProviders.firstOrNull { p ->
                val pkg = p.provider.packageName
                pkg.contains("bt", true) || pkg.contains("bluetooth", true)
            } ?: syuProviders.firstOrNull { p ->
                val pkg = p.provider.packageName
                pkg.contains("music", true) || pkg.contains("media", true)
            } ?: syuProviders.firstOrNull()

            if (btProvider == null) {
                DebugLog.w(TAG, "No FYT/SYU widget provider found")
                host.stopListening()
                appWidgetHost = null
                return
            }

            val id = host.allocateAppWidgetId()
            val bound = awm.bindAppWidgetIdIfAllowed(id, btProvider.provider)
            if (bound) {
                widgetId = id
                widgetView = host.createView(context, id, btProvider)
                DebugLog.d(TAG, "Widget bound OK: ${btProvider.provider.flattenToShortString()}")
            } else {
                host.deleteAppWidgetId(id)
                DebugLog.w(TAG, "Widget bind not allowed (need BIND_APPWIDGET): ${btProvider.provider}")
                host.stopListening()
                appWidgetHost = null
            }
        } catch (e: Exception) {
            DebugLog.e(TAG, "Widget error: ${e.message}")
        }
    }

    // ── Method 2: Bind to BT service ─────────────────────────────────────

    private val knownServices = listOf(
        ComponentName("com.syu.bt", "com.syu.bt.BTService"),
        ComponentName("com.syu.bt", "com.syu.bt.service.BTService"),
        ComponentName("com.syu.bt", "com.syu.bt.BtMusicService"),
        ComponentName("com.syu.bt", "com.syu.bt.service.BtMusicService"),
        ComponentName("com.syu.music", "com.syu.music.MusicService"),
        ComponentName("com.syu.music", "com.syu.music.service.MusicService"),
        ComponentName("com.fyt.bt", "com.fyt.bt.BTService"),
        ComponentName("com.fyt.music", "com.fyt.music.MusicService"),
    )

    private fun tryBindService() {
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                DebugLog.d(TAG, "Service connected: $name")
            }
            override fun onServiceDisconnected(name: ComponentName?) {
                DebugLog.w(TAG, "Service disconnected: $name")
            }
        }

        for (cn in knownServices) {
            try {
                val intent = Intent().setComponent(cn)
                val ok = context.bindService(intent, conn, Context.BIND_AUTO_CREATE)
                if (ok) {
                    serviceConnection = conn
                    serviceBound = true
                    DebugLog.d(TAG, "Bound to service: ${cn.flattenToShortString()}")
                    return
                }
            } catch (_: Exception) {}
        }

        // Fallback: try to find service by scanning packages
        try {
            val pm = context.packageManager
            for (pkgPrefix in listOf("com.syu.bt", "com.syu.music", "com.fyt.bt")) {
                try {
                    val pkgInfo = pm.getPackageInfo(pkgPrefix, android.content.pm.PackageManager.GET_SERVICES)
                    pkgInfo.services?.forEach { si ->
                        DebugLog.d(TAG, "Found service: ${si.packageName}/${si.name}")
                        try {
                            val intent = Intent().setComponent(ComponentName(si.packageName, si.name))
                            val ok = context.bindService(intent, conn, Context.BIND_AUTO_CREATE)
                            if (ok) {
                                serviceConnection = conn
                                serviceBound = true
                                DebugLog.d(TAG, "Bound to discovered service: ${si.name}")
                                return
                            }
                        } catch (_: Exception) {}
                    }
                } catch (_: Exception) {}
            }
        } catch (_: Exception) {}

        DebugLog.w(TAG, "No FYT/SYU BT service found to bind")
    }

    fun release() {
        try {
            if (serviceBound) {
                serviceConnection?.let { context.unbindService(it) }
            }
        } catch (_: Exception) {}
        try {
            if (widgetId >= 0) appWidgetHost?.deleteAppWidgetId(widgetId)
            appWidgetHost?.stopListening()
        } catch (_: Exception) {}
        serviceConnection = null
        serviceBound = false
        appWidgetHost = null
        widgetView = null
        widgetId = -1
    }

    companion object {
        private const val TAG = "FytBridge"
        private const val HOST_ID = 0x4259
    }
}
