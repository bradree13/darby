package com.skullcreak.darby.ui.common

import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object TimeFormatters {

    private val dateOnlyFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.getDefault())

    fun formatRelative(isoString: String?): String {
        val instant = parseInstant(isoString) ?: return ""
        val now = Instant.now()
        val duration = Duration.between(instant, now)
        val seconds = duration.seconds
        return when {
            seconds < 0 -> dateTimeFormatter.format(instant.atZone(ZoneId.systemDefault()))
            seconds < 45 -> "Just now"
            seconds < 3600 -> "${seconds / 60}m ago"
            seconds < 86_400 -> "${seconds / 3600}h ago"
            seconds < 7 * 86_400 -> "${seconds / 86_400}d ago"
            else -> dateOnlyFormatter.format(instant.atZone(ZoneId.systemDefault()))
        }
    }

    fun formatFull(isoString: String?): String {
        val instant = parseInstant(isoString) ?: return isoString.orEmpty()
        return dateTimeFormatter.format(instant.atZone(ZoneId.systemDefault()))
    }

    private fun parseInstant(raw: String?): Instant? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        runCatching { return Instant.parse(trimmed) }
        runCatching { return OffsetDateTime.parse(trimmed).toInstant() }
        // SQLite / Rust chrono naive timestamps like "2026-12-16 18:30:00"
        val normalized = trimmed.replace(' ', 'T')
        runCatching { return Instant.parse("${normalized}Z") }
        runCatching {
            return LocalDateTime.parse(normalized).atZone(ZoneId.systemDefault()).toInstant()
        }
        return null
    }
}
