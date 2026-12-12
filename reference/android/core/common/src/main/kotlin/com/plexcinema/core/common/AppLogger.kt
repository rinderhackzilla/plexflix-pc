package com.plexcinema.core.common

import java.util.ArrayDeque

enum class LogLevel { DEBUG, INFO, WARN, ERROR }

data class LogEntry(
    val timestampMs: Long,
    val level: LogLevel,
    val tag: String,
    val message: String
)

/**
 * Schlanker Logger mit In-Memory-Ringpuffer und automatischer Secret-Redaction (ADR-010).
 */
class AppLogger(private val capacity: Int = 200) {
    private val buffer = ArrayDeque<LogEntry>(capacity)

    @Synchronized
    fun log(level: LogLevel, tag: String, message: String, nowMs: Long = System.currentTimeMillis()) {
        if (buffer.size >= capacity) {
            buffer.removeFirst()
        }
        buffer.addLast(
            LogEntry(
                timestampMs = nowMs,
                level = level,
                tag = tag,
                message = SecretRedactor.redactUrlOrText(message)
            )
        )
    }

    fun d(tag: String, message: String) = log(LogLevel.DEBUG, tag, message)
    fun i(tag: String, message: String) = log(LogLevel.INFO, tag, message)
    fun w(tag: String, message: String) = log(LogLevel.WARN, tag, message)
    fun e(tag: String, message: String) = log(LogLevel.ERROR, tag, message)

    @Synchronized
    fun snapshot(): List<LogEntry> = buffer.toList()

    @Synchronized
    fun clear() = buffer.clear()
}
