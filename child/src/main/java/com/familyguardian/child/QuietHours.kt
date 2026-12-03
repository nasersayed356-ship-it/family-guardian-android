package com.familyguardian.child

import java.time.LocalTime
import java.time.format.DateTimeParseException

/**
 * Returns true only while the configured local quiet interval is active.
 * The end boundary is exclusive; intervals crossing midnight are supported.
 * Invalid or incomplete values fail open so a malformed setting cannot suppress alerts indefinitely.
 */
internal fun isWithinQuietHours(
    current: LocalTime,
    startText: String?,
    endText: String?
): Boolean {
    if (startText.isNullOrBlank() || endText.isNullOrBlank()) return false
    return try {
        val start = LocalTime.parse(startText)
        val end = LocalTime.parse(endText)
        if (start == end) return false
        if (start < end) current >= start && current < end
        else current >= start || current < end
    } catch (_: DateTimeParseException) {
        false
    }
}
