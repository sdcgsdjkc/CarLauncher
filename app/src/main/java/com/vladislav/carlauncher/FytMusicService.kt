package com.vladislav.carlauncher

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.vladislav.carlauncher.data.DebugLog

/**
 * Receives music metadata from FYT MCU via startService intents.
 *
 * Two separate actions (from reverse-engineered FYT launcher):
 * 1. "com.fyt.launcher.music"      — local music (com.syu.music)
 *    extras: title, play_artist, play_album, play_state, play_path, play_total, play_cur
 * 2. "com.syu.widget.BtavService"  — Bluetooth A2DP audio
 *    extras: btav (track name), btav_art (artist name)
 */
class FytMusicService : Service() {

    companion object {
        private const val TAG = "FytMusic"
        const val ACTION_MUSIC = "com.fyt.launcher.music"
        const val ACTION_BTAV = "com.syu.widget.BtavService"

        var onMusicInfo: ((title: String?, artist: String?, album: String?, playing: Boolean, path: String?) -> Unit)? = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent ?: return START_NOT_STICKY
        val extras = intent.extras

        // Log everything for diagnostics
        DebugLog.d(TAG, "Intent: action=${intent.action}")
        extras?.let { b ->
            val keys = b.keySet().joinToString()
            DebugLog.d(TAG, "  keys=[$keys]")
            b.keySet().forEach { key ->
                DebugLog.d(TAG, "  $key = ${b.get(key)}")
            }
        }

        when (intent.action) {
            ACTION_BTAV -> handleBtav(extras)
            ACTION_MUSIC -> handleLocalMusic(extras)
            else -> {
                // Unknown action — try both parsers
                DebugLog.d(TAG, "Unknown action: ${intent.action}")
                if (extras != null) {
                    if (extras.containsKey("btav")) handleBtav(extras)
                    else handleLocalMusic(extras)
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Bluetooth A2DP audio — extras: btav (track), btav_art (artist) */
    private fun handleBtav(extras: android.os.Bundle?) {
        if (extras == null) return
        val track = extras.getString("btav")
        val artist = extras.getString("btav_art")

        if (track.isNullOrBlank() && artist.isNullOrBlank()) {
            DebugLog.d(TAG, "BTAV: empty metadata")
            return
        }

        val isUnknown = track?.contains("Unknown", ignoreCase = true) == true
            && artist?.contains("Unknown", ignoreCase = true) == true
        if (isUnknown) {
            DebugLog.d(TAG, "BTAV: skipped Unknown")
            return
        }

        DebugLog.d(TAG, "BTAV: track=$track artist=$artist")
        onMusicInfo?.invoke(track, artist, null, true, null)
    }

    /** Local music (com.syu.music) — extras: title, play_artist, play_album, play_state, etc. */
    private fun handleLocalMusic(extras: android.os.Bundle?) {
        if (extras == null) return

        // Keys are lowercase (from decompiled FYT launcher source)
        val title = extras.getString("title")
        val artist = extras.getString("play_artist")
        val album = extras.getString("play_album")
        val path = extras.getString("play_path")
        val playing = extras.getBoolean("play_state", false)

        val isUnknown = title?.contains("Unknown", ignoreCase = true) == true
            && artist?.contains("Unknown", ignoreCase = true) == true

        if (!isUnknown && (title != null || artist != null)) {
            DebugLog.d(TAG, "Music: title=$title artist=$artist album=$album playing=$playing")
            onMusicInfo?.invoke(title, artist, album, playing, path)
        } else {
            // Still report play state
            onMusicInfo?.invoke(null, null, null, playing, null)
        }
    }
}
