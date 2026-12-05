package com.vladislav.carlauncher.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.*

/**
 * In-memory ring buffer for debug logs.
 * Accessible from anywhere via DebugLog.d() / DebugLog.w() / DebugLog.e()
 */
object DebugLog {
    private const val MAX_ENTRIES = 500
    private val buffer = ArrayDeque<String>(MAX_ENTRIES + 10)
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()
    private val sdf = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    fun d(tag: String, msg: String) = add("D", tag, msg)
    fun w(tag: String, msg: String) = add("W", tag, msg)
    fun e(tag: String, msg: String) = add("E", tag, msg)

    /** Call from UI when debug screen becomes visible to snapshot the buffer */
    fun refreshLines() {
        synchronized(buffer) { _lines.value = buffer.toList() }
    }

    fun clear() {
        synchronized(buffer) {
            buffer.clear()
            _lines.value = emptyList()
        }
    }

    private fun add(level: String, tag: String, msg: String) {
        synchronized(buffer) {
            val time = sdf.format(Date())
            val line = "$time $level/$tag: $msg"
            buffer.addLast(line)
            while (buffer.size > MAX_ENTRIES) buffer.removeFirst()
        }
        when (level) {
            "W" -> android.util.Log.w(tag, msg)
            "E" -> android.util.Log.e(tag, msg)
            else -> android.util.Log.d(tag, msg)
        }
    }
}
