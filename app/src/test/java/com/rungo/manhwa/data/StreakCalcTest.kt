package com.rungo.manhwa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StreakCalcTest {

    // 2026-12-07 é segunda-feira
    private val mon = LocalDate.of(2026, 12, 7)
    private fun d(offset: Int) = mon.plusDays(offset.toLong())
    private fun days(vararg o: Int) = o.map { d(it) }.toSet()

    @Test fun empty() {
        val s = StreakCalc.compute(emptySet(), mon)
        assertEquals(0, s.current); assertEquals(0, s.best); assertFalse(s.readToday)
    }

    @Test fun consecutiveDaysIncludingToday() {
        val s = StreakCalc.compute(days(0, 1, 2), d(2))
        assertEquals(3, s.current); assertEquals(3, s.best); assertTrue(s.readToday)
    }

    @Test fun todayNotReadYetKeepsStreak() {
        val s = StreakCalc.compute(days(0, 1, 2), d(3))
        assertEquals(3, s.current); assertFalse(s.readToday); assertTrue(s.freezeAvailable)
    }

    @Test fun oneMissedDayIsForgiven() {
        // seg, ter, (qua perdida), qui, sex
        val s = StreakCalc.compute(days(0, 1, 3, 4), d(4))
        assertEquals(4, s.current)
        assertEquals(setOf(d(2)), s.freezes)
        assertFalse(s.freezeAvailable)
    }

    @Test fun twoMissesSameWeekBreak() {
        // seg, (ter), qua, (qui), sex
        val s = StreakCalc.compute(days(0, 2, 4), d(4))
        assertEquals(1, s.current); assertEquals(2, s.best)
    }

    @Test fun twoConsecutiveMissesBreak() {
        val s = StreakCalc.compute(days(0, 1, 4), d(4))
        assertEquals(1, s.current); assertEquals(2, s.best); assertTrue(s.freezes.isEmpty())
    }

    @Test fun freezeRenewsNextWeek() {
        // semana 1: perde qua; semana 2: perde qua de novo -> as duas perdoadas
        val read = (0..13).filter { it != 2 && it != 9 }.map { d(it) }.toSet()
        val s = StreakCalc.compute(read, d(13))
        assertEquals(12, s.current); assertEquals(2, s.freezes.size)
    }

    @Test fun yesterdayMissedAndTodayPendingStillAlive() {
        val s = StreakCalc.compute(days(0, 1, 2), d(4))
        assertEquals(3, s.current); assertEquals(setOf(d(3)), s.freezes)
    }

    @Test fun brokenStreakShowsZero() {
        val s = StreakCalc.compute(days(0, 1, 2), d(6))
        assertEquals(0, s.current); assertEquals(3, s.best); assertTrue(s.freezes.isEmpty())
    }
}
