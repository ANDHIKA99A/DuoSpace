package com.duospace.filemanager.util

import java.text.DateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    private val UNITS = arrayOf("B", "KB", "MB", "GB", "TB")

    // Always Indonesian: "13 Des 2025 07.00" and "4,2 MB", whatever the phone language.
    private val INDONESIAN: Locale = Locale.forLanguageTag("id-ID")

    fun size(bytes: Long): String {
        if (bytes < 0) return "—"
        if (bytes < 1024) return "$bytes B"
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024 && unit < UNITS.lastIndex) {
            value /= 1024
            unit++
        }
        return if (value >= 100) String.format(INDONESIAN, "%.0f %s", value, UNITS[unit])
        else String.format(INDONESIAN, "%.1f %s", value, UNITS[unit])
    }

    /** "4,4 MB/s" */
    fun speed(bytesPerSecond: Long): String = size(bytesPerSecond) + "/s"

    fun date(millis: Long): String {
        if (millis <= 0) return ""
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, INDONESIAN).format(Date(millis))
    }

    fun duration(millis: Long): String {
        val seconds = millis / 1000
        return when {
            seconds < 1 -> "< 1 dtk"
            seconds < 60 -> "$seconds dtk"
            else -> "${seconds / 60} mnt ${seconds % 60} dtk"
        }
    }
}
