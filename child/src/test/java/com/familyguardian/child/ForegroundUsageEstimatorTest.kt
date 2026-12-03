package com.familyguardian.child

import org.junit.Assert.assertEquals
import org.junit.Test

class ForegroundUsageEstimatorTest {
    @Test fun overlappingAppsAreCountedAsUnion() {
        val e = ForegroundUsageEstimator(0, 120)
        e.accept(ForegroundUsageEvent(0,true,"a","Main"))
        e.accept(ForegroundUsageEvent(30,true,"b","Main"))
        e.accept(ForegroundUsageEvent(60,false,"a","Main"))
        e.accept(ForegroundUsageEvent(90,false,"b","Main"))
        assertEquals(90L,e.finish())
    }
    @Test fun overlappingActivitiesInSameAppAreCountedOnce() {
        val e = ForegroundUsageEstimator(0,100)
        e.accept(ForegroundUsageEvent(0,true,"a","Main"))
        e.accept(ForegroundUsageEvent(20,true,"a","Details"))
        e.accept(ForegroundUsageEvent(40,false,"a","Main"))
        e.accept(ForegroundUsageEvent(70,false,"a","Details"))
        assertEquals(70L,e.finish())
    }
    @Test fun duplicateResumeAndPauseAreIdempotent() {
        val e = ForegroundUsageEstimator(0,100)
        e.accept(ForegroundUsageEvent(10,true,"a","Main"))
        e.accept(ForegroundUsageEvent(15,true,"a","Main"))
        e.accept(ForegroundUsageEvent(40,false,"a","Main"))
        e.accept(ForegroundUsageEvent(45,false,"a","Main"))
        assertEquals(30L,e.finish())
    }
    @Test fun activityBeforeMidnightIsCountedFromDayStart() {
        val e = ForegroundUsageEstimator(100,200)
        e.accept(ForegroundUsageEvent(50,true,"a","Main"))
        e.accept(ForegroundUsageEvent(130,false,"a","Main"))
        assertEquals(30L,e.finish())
    }
    @Test fun openIntervalEndsAtNow() {
        val e = ForegroundUsageEstimator(100,200)
        e.accept(ForegroundUsageEvent(120,true,"a","Main"))
        assertEquals(80L,e.finish())
    }
    @Test fun eventsAfterNowAndBlankPackagesAreIgnored() {
        val e = ForegroundUsageEstimator(0,100)
        e.accept(ForegroundUsageEvent(10,true,"a","Main"))
        e.accept(ForegroundUsageEvent(110,false,"a","Main"))
        e.accept(ForegroundUsageEvent(120,true,"","Other"))
        assertEquals(90L,e.finish())
    }
}
