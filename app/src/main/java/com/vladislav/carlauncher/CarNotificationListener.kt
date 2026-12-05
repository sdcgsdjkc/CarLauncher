package com.vladislav.carlauncher

import android.app.Notification
import android.content.ComponentName
import android.media.session.MediaSessionManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.vladislav.carlauncher.data.DebugLog

class CarNotificationListener : NotificationListenerService() {

    companion object {
        private const val TAG = "NLS"
        var isConnected = false
            private set
        var onSessionsChanged: (() -> Unit)? = null
        var onNotificationMedia: ((title: String?, artist: String?, pkg: String) -> Unit)? = null
    }

    private var sessionListener: MediaSessionManager.OnActiveSessionsChangedListener? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
        DebugLog.d(TAG, "NLS connected")
        registerSessionListener()
        onSessionsChanged?.invoke()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        isConnected = false
        DebugLog.w(TAG, "NLS disconnected — requesting rebind")
        unregisterSessionListener()
        // Android 10 сам не всегда переподключает слушатель уведомлений → медиасессии «пропадают»
        try { requestRebind(ComponentName(this, CarNotificationListener::class.java)) } catch (_: Exception) {}
    }

    // Packages that are definitely NOT media — skip their notifications
    private val ignoredPackages = setOf(
        "com.google.android.apps.wellbeing",
        "com.android.vending",
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.android.systemui",
        "com.android.providers.downloads",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
    )

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val notification = sbn.notification ?: return
        val extras = notification.extras ?: return
        val pkg = sbn.packageName

        if (pkg in ignoredPackages) return

        val hasMediaSession = extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
        val isTransport = notification.category == Notification.CATEGORY_TRANSPORT
        val isMediaPkg = pkg.contains("bluetooth", true) || pkg.contains("music", true)
            || pkg.contains("media", true) || pkg.contains("bt", true)
            || pkg.contains("audio", true) || pkg.contains("player", true)
            || pkg.startsWith("com.syu.") || pkg.startsWith("com.fyt.")

        val isMaybeMedia = hasMediaSession || isTransport || isMediaPkg

        if (isMaybeMedia) {
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
            val category = notification.category

            DebugLog.d(TAG, "Notif: pkg=$pkg cat=$category mediaSession=$hasMediaSession title=$title text=$text sub=$subText")

            if (hasMediaSession) {
                onSessionsChanged?.invoke()
                return
            }

            // Fallback: extract from notification text (only for media-related packages)
            // Только «постоянные» уведомления или категория TRANSPORT: обычные уведомления
            // (сканер медиа, системные сообщения FYT) не должны подменять текущий трек
            val ongoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
            if (isMediaPkg && (isTransport || ongoing) && !title.isNullOrBlank()) {
                onNotificationMedia?.invoke(title, text, pkg)
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName
        if (pkg.contains("bluetooth", true) || pkg.contains("music", true)
            || pkg.contains("media", true) || pkg.contains("bt", true)
            || pkg.contains("audio", true)
            || pkg.startsWith("com.syu.") || pkg.startsWith("com.fyt.")) {
            DebugLog.d(TAG, "Notif removed: pkg=$pkg")
        }
    }

    private fun registerSessionListener() {
        try {
            val msm = getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager
            val cn = ComponentName(this, CarNotificationListener::class.java)
            val listener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
                val count = controllers?.size ?: 0
                DebugLog.d(TAG, "Sessions changed: $count sessions")
                controllers?.forEach { c ->
                    val state = c.playbackState?.state ?: -1
                    val title = c.metadata?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE)
                    DebugLog.d(TAG, "  -> ${c.packageName} state=$state title=$title")
                }
                onSessionsChanged?.invoke()
            }
            msm.addOnActiveSessionsChangedListener(listener, cn)
            sessionListener = listener
            val sessions = msm.getActiveSessions(cn)
            DebugLog.d(TAG, "Initial sessions: ${sessions.size}")
            sessions.forEach { c ->
                val title = c.metadata?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE)
                DebugLog.d(TAG, "  -> ${c.packageName} title=$title")
            }
        } catch (e: Exception) {
            DebugLog.e(TAG, "Failed to register: ${e.message}")
        }
    }

    private fun unregisterSessionListener() {
        try {
            sessionListener?.let {
                val msm = getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager
                msm.removeOnActiveSessionsChangedListener(it)
            }
        } catch (_: Exception) {}
        sessionListener = null
    }
}
