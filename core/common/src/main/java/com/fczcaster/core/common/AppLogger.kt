package com.fczcaster.core.common

import android.util.Log
import com.fczcaster.core.model.LogEntry
import com.fczcaster.core.model.LogLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

// Keep this in sync with the build variant — injected at build time.
private val IS_DEBUG = try {
    Class.forName("com.fczcaster.BuildConfig").getField("DEBUG").getBoolean(null)
} catch (_: Exception) { false }

object AppLogger {
    private const val MAX_ENTRIES = 500
    private val idGenerator = AtomicLong(0)
    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    private val dateFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    }

    fun d(tag: String, message: String) = log(LogLevel.DEBUG, tag, message)
    fun i(tag: String, message: String) = log(LogLevel.INFO, tag, message)
    fun w(tag: String, message: String) = log(LogLevel.WARN, tag, message)
    fun e(tag: String, message: String, throwable: Throwable? = null) {
        val fullMessage = if (throwable != null) {
            "$message\n${Log.getStackTraceString(throwable)}"
        } else {
            message
        }
        log(LogLevel.ERROR, tag, fullMessage)
    }

    private fun log(level: LogLevel, tag: String, message: String) {
        when (level) {
            LogLevel.DEBUG -> if (IS_DEBUG) Log.d(tag, message)
            LogLevel.INFO -> if (IS_DEBUG) Log.i(tag, message)
            LogLevel.WARN -> Log.w(tag, message)
            LogLevel.ERROR -> Log.e(tag, message)
        }
        // Release: keep WARN/ERROR only in the in-app ring buffer (less RAM churn).
        if (!IS_DEBUG && (level == LogLevel.DEBUG || level == LogLevel.INFO)) return
        val entry = LogEntry(
            id = idGenerator.incrementAndGet(),
            timestamp = System.currentTimeMillis(),
            level = level,
            tag = tag,
            message = message
        )
        _logs.update { current ->
            (current + entry).takeLast(MAX_ENTRIES)
        }
    }

    fun formatTimestamp(timestamp: Long): String = dateFormat.get()!!.format(Date(timestamp))

    fun clear() {
        _logs.value = emptyList()
    }
}
