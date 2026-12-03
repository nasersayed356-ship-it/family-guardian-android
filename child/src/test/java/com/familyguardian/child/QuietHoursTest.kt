package com.familyguardian.child

import java.time.LocalTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuietHoursTest {
    @Test fun supportsOrdinaryQuietInterval() {
        assertTrue(isWithinQuietHours(LocalTime.of(22, 30), "22:00", "23:30"))
        assertFalse(isWithinQuietHours(LocalTime.of(21, 59), "22:00", "23:30"))
        assertFalse(isWithinQuietHours(LocalTime.of(23, 30), "22:00", "23:30"))
    }

    @Test fun supportsQuietIntervalAcrossMidnight() {
        assertTrue(isWithinQuietHours(LocalTime.of(23, 0), "22:00:00", "07:00:00"))
        assertTrue(isWithinQuietHours(LocalTime.of(6, 59), "22:00:00", "07:00:00"))
        assertFalse(isWithinQuietHours(LocalTime.of(7, 0), "22:00:00", "07:00:00"))
        assertFalse(isWithinQuietHours(LocalTime.of(12, 0), "22:00:00", "07:00:00"))
    }

    @Test fun quietIntervalUsesInclusiveStartAndExclusiveEnd() {
        assertTrue(isWithinQuietHours(LocalTime.of(22, 0), "22:00", "23:00"))
        assertFalse(isWithinQuietHours(LocalTime.of(23, 0), "22:00", "23:00"))
    }

    @Test fun missingInvalidAndIdenticalTimesDoNotSuppressAlerts() {
        assertFalse(isWithinQuietHours(LocalTime.NOON, null, "13:00"))
        assertFalse(isWithinQuietHours(LocalTime.NOON, "bad", "13:00"))
        assertFalse(isWithinQuietHours(LocalTime.NOON, "12:00", "12:00"))
    }
}
