package com.hisaabkitaab.app.core.date

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NepaliDateTest {
    @Test
    fun `matches official Baisakh 1 anchors across 1975-2085 BS`() {
        val anchors = listOf(
            LocalDate.of(1918, 4, 13) to Triple(1975, 1, 1),
            LocalDate.of(1943, 4, 14) to Triple(2000, 1, 1),
            LocalDate.of(2023, 4, 14) to Triple(2080, 1, 1),
            LocalDate.of(2024, 4, 13) to Triple(2081, 1, 1),
            LocalDate.of(2025, 4, 14) to Triple(2082, 1, 1),
            LocalDate.of(2026, 4, 14) to Triple(2083, 1, 1),
            LocalDate.of(2027, 4, 14) to Triple(2084, 1, 1),
            LocalDate.of(2028, 4, 13) to Triple(2085, 1, 1),
        )
        for ((ad, bsExpected) in anchors) {
            val bs = NepaliDateConverter.adToBs(ad)
            assertNotNull(bs)
            assertEquals(bsExpected, Triple(bs!!.year, bs.month, bs.day))
            assertEquals("Baisakh", bs.monthName)
            assertEquals(ad, NepaliDateConverter.bsToAd(bsExpected.first, bsExpected.second, bsExpected.third))
        }
    }

    @Test
    fun `matches official 2081-2083 BS month boundaries and Nepal Time rollovers`() {
        assertEquals(LocalDate.of(2024, 6, 14), NepaliDateConverter.bsToAd(2081, 2, 32))
        assertEquals(LocalDate.of(2025, 4, 13), NepaliDateConverter.bsToAd(2081, 12, 31))
        assertEquals(LocalDate.of(2025, 10, 17), NepaliDateConverter.bsToAd(2082, 6, 31))
        assertEquals(LocalDate.of(2026, 10, 17), NepaliDateConverter.bsToAd(2083, 6, 31))
        assertEquals(LocalDate.of(2026, 12, 15), NepaliDateConverter.bsToAd(2083, 8, 29))
        assertEquals(LocalDate.of(2026, 12, 16), NepaliDateConverter.bsToAd(2083, 9, 1))
        assertEquals(LocalDate.of(2026, 12, 29), NepaliDateConverter.bsToAd(2083, 9, 14))
        assertEquals(LocalDate.of(2026, 12, 30), NepaliDateConverter.bsToAd(2083, 9, 15))
        assertEquals(LocalDate.of(2027, 1, 14), NepaliDateConverter.bsToAd(2083, 9, 30))

        assertEquals("Poush 14, 2083 BS", NepaliDateConverter.formatDate("2026-12-29", CalendarSystem.BS))
        assertEquals("Poush 15, 2083 BS", NepaliDateConverter.formatDate("2026-12-30", CalendarSystem.BS))
        // 2026-12-29T18:30:00Z == 2026-12-30 00:15 NPT => Poush 15, 2083 BS
        assertEquals("Poush 15, 2083 BS", NepaliDateConverter.formatDate("2026-12-29T18:30:00.000Z", CalendarSystem.BS))
        assertEquals("Poush 14, 2083 BS", NepaliDateConverter.formatDate("2026-12-29 12:30:00", CalendarSystem.BS))
    }

    @Test
    fun `round-trips every single day across 1975 BS to 2100 BS with zero drift`() {
        var checked = 0
        for (y in NepaliDateConverter.MIN_BS_YEAR..NepaliDateConverter.MAX_BS_YEAR) {
            for (m in 1..12) {
                for (d in 1..32) {
                    val ad = NepaliDateConverter.bsToAd(y, m, d) ?: break
                    val back = NepaliDateConverter.adToBs(ad)
                    assertNotNull(back)
                    assertEquals(y, back!!.year)
                    assertEquals(m, back.month)
                    assertEquals(d, back.day)
                    checked++
                }
            }
        }
        assertTrue(checked > 46000)
    }
}
