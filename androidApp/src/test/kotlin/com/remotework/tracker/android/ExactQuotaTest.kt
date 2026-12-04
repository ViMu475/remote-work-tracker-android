package com.remotework.tracker.android

import com.remotework.tracker.MonthData
import org.junit.Assert.assertEquals
import org.junit.Test

/** The remote quota on the dashboard is decided on two decimals like the statement (release 1.3.1). Invented values. */
class ExactQuotaTest {
    private fun month(remote: Double, max: Double = 70.4) = MonthData("Oktober", 2025, 40.0, 176.0, max, remote, remote)

    @Test
    fun aMonthExactlyAtTheLimitIsNotOverTheQuota() {
        // 22 days x 3.2 h remote as added up by older versions: 70.40000000000002
        val noisy = (1..22).fold(0.0) { acc, _ -> acc + 3.2 }
        assertEquals(RemainingLevel.LOW, quotaLevel(month(noisy)))
        assertEquals(0.0, remainingRemoteHours(month(noisy)), 0.0)
    }

    // "Like SAP: 2 decimals": the quota is decided on the shown values (0.01 h = 36 s), so a month 12 s above its
    // limit shows the limit and is not over it (formerly one second over counted as over)
    @Test
    fun overOnlyWhenTheShownValueIsOver() {
        fun plus(s: Long) = month(70.4 + s / 3600.0)
        assertEquals(RemainingLevel.LOW, quotaLevel(plus(1)))
        assertEquals(RemainingLevel.LOW, quotaLevel(plus(12)))
        assertEquals(RemainingLevel.LOW, quotaLevel(plus(17)))
        assertEquals(0.0, remainingRemoteHours(plus(17)), 0.0)
        assertEquals(RemainingLevel.OVER_QUOTA, quotaLevel(plus(18)))
        assertEquals(-0.01, remainingRemoteHours(plus(18)), 1e-12)
        assertEquals(RemainingLevel.OVER_QUOTA, quotaLevel(plus(36)))
        // a limit between two hundredths (69.375 h shows 69.38): +12 s shows 69.38 too, 69.39 is over
        assertEquals(RemainingLevel.LOW, quotaLevel(month(69.375 + 12 / 3600.0, max = 69.375)))
        assertEquals(RemainingLevel.OVER_QUOTA, quotaLevel(month(69.39, max = 69.375)))
    }

    @Test
    fun theTenHourWarningIsDecidedOnTwoDecimals() {
        // 70.4 h limit: 60.4 h used leaves 10.00 h (green); 12 s more still shows 10.00, 18 s more shows 9.99 (yellow)
        assertEquals(RemainingLevel.OK, quotaLevel(month(60.4)))
        assertEquals(RemainingLevel.OK, quotaLevel(month(60.4 + 12 / 3600.0)))
        assertEquals(10.0, remainingRemoteHours(month(60.4 + 12 / 3600.0)), 0.0)
        assertEquals(RemainingLevel.LOW, quotaLevel(month(60.4 + 18 / 3600.0)))
        assertEquals(9.99, remainingRemoteHours(month(60.4 + 18 / 3600.0)), 1e-12)
    }

    @Test
    fun remainingHoursAreTheDifferenceOfTheShownValues() {
        // 70.4 h limit, 8 x 7 h 50 min = 62 h 40 min (62.67 h shown) leaves 7.73 h
        val used = 8 * 28200 / 3600.0
        assertEquals(7.73, remainingRemoteHours(month(used)), 1e-12)
        assertEquals(RemainingLevel.LOW, quotaLevel(month(used)))
        assertEquals("7,73", fmtL(remainingRemoteHours(month(used)), 2, "de"))
    }
}
