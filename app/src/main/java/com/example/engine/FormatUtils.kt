package com.example.engine

import java.util.Locale
import kotlin.math.max

object FormatUtils {
    fun formatBytes(bytes: Long): String {
        val safe = max(0L, bytes)
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            safe >= gb -> String.format(Locale.US, "%.2f GB", safe / gb)
            safe >= mb -> String.format(Locale.US, "%.1f MB", safe / mb)
            safe >= kb -> String.format(Locale.US, "%.1f KB", safe / kb)
            else -> "$safe B"
        }
    }

    fun formatDurationMs(durationMs: Long): String {
        val seconds = max(0L, durationMs / 1000L)
        val mins = seconds / 60L
        val remSec = seconds % 60L
        return if (mins > 0) "${mins}m ${remSec}s" else "${remSec}s"
    }

    fun sanitizeFileName(raw: String): String {
        return raw.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .trim('_')
            .ifBlank { "project" }
            .take(64)
    }
}
