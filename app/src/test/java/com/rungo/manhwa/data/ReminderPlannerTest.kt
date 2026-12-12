package com.rungo.manhwa.data

import com.rungo.manhwa.data.ReminderPlanner.Kind
import com.rungo.manhwa.data.ReminderPlanner.Plan
import com.rungo.manhwa.data.ReminderPlanner.Prefs
import com.rungo.manhwa.data.ReminderPlanner.Sent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class ReminderPlannerTest {

    // 2026-12-07 segunda ... 2026-12-13 domingo
    private val mon = LocalDate.of(2026, 12, 7)
    private fun at(day: LocalDate, h: Int) = LocalDateTime.of(day, java.time.LocalTime.of(h, 0))
    private fun millis(day: LocalDate, h: Int = 15) = at(day, h).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun data(readDays: List<LocalDate>, perDay: Int = 2, lastRead: Long = readDays.maxOrNull()?.let { millis(it) } ?: 0) = Stats.Data(
        days = readDays.associate { it.toString() to Stats.Day(chapters = perDay) },
        mangas = if (lastRead > 0) mapOf("1|/x" to Stats.MangaStat(title = "X", chapters = 1, lastRead = lastRead)) else emptyMap(),
    )

    private fun plan(now: LocalDateTime, d: Stats.Data, sent: Sent = Sent(), prefs: Prefs = Prefs(), fg: Boolean = false) =
        ReminderPlanner.plan(now, d, prefs, sent, fg)

    @Test fun quietHoursAndForeground() {
        val d = data(listOf(mon.minusDays(10)))
        assertNull(plan(at(mon, 23), d))
        assertNull(plan(at(mon, 8), d))
        assertNull(plan(at(mon, 20), d, fg = true))
        assertNull(plan(at(mon, 20), d, prefs = Prefs(enabled = false)))
    }

    @Test fun onlyOnePerDay() {
        val d = data(listOf(mon.minusDays(10)))
        assertNull(plan(at(mon, 20), d, sent = Sent(lastDay = mon.toString())))
    }

    @Test fun streakAtRiskOnlyWhenItWouldBreak() {
        // leu sex, sáb, dom; segunda sem ler, folga livre -> perder hoje não zera: sem lembrete
        val d = data(listOf(mon.minusDays(3), mon.minusDays(2), mon.minusDays(1)))
        assertNull(plan(at(mon, 20), d))
        // leu qua..dom mas perdeu a terça desta semana (folga usada) -> hoje sem ler zera
        val wed = mon.plusDays(2)
        val d2 = data(listOf(mon, wed.minusDays(0), wed.plusDays(1), wed.plusDays(2)), lastRead = millis(wed.plusDays(2)))
        assertEquals(Plan(Kind.STREAK), plan(at(wed.plusDays(3), 20), d2))
        // mesmo caso, mas cedo demais
        assertNull(plan(at(wed.plusDays(3), 15), d2))
    }

    @Test fun shortStreakNoReminder() {
        // 2 dias seguidos e ontem perdido antes: não vale para sequências curtas
        val d = data(listOf(mon.plusDays(1), mon.plusDays(3)))
        assertNull(plan(at(mon.plusDays(4), 20), d)?.takeIf { it.kind == Kind.STREAK })
    }

    @Test fun comebackStages() {
        val last = mon
        val d = data(listOf(last))
        assertNull(plan(at(last.plusDays(2), 19), d))
        assertEquals(Plan(Kind.COMEBACK, 1), plan(at(last.plusDays(3), 19), d))
        val sent1 = Sent(lastDay = last.plusDays(3).toString(), comebackStage = 1, comebackAfter = millis(last))
        assertNull(plan(at(last.plusDays(5), 19), d, sent1))
        assertEquals(Plan(Kind.COMEBACK, 2), plan(at(last.plusDays(7), 19), d, sent1))
        val sent3 = Sent(comebackStage = 3, comebackAfter = millis(last))
        assertNull(plan(at(last.plusDays(60), 19), d, sent3))
    }

    @Test fun readingAgainResetsComeback() {
        val d = data(listOf(mon.plusDays(10)))
        val sent = Sent(comebackStage = 3, comebackAfter = millis(mon))
        assertEquals(Plan(Kind.COMEBACK, 1), plan(at(mon.plusDays(13), 19), d, sent))
    }

    @Test fun weeklySundayEvening() {
        val sun = mon.plusDays(6)
        val d = data(listOf(mon, mon.plusDays(1), sun), perDay = 1, lastRead = millis(sun))
        assertEquals(Plan(Kind.WEEKLY), plan(at(sun, 19), d))
        assertNull(plan(at(sun, 19), d, sent = Sent(lastWeek = ReminderPlanner.weekKey(sun))))
        assertNull(plan(at(sun.minusDays(1), 19), d)?.takeIf { it.kind == Kind.WEEKLY })
        val few = data(listOf(sun), perDay = 2, lastRead = millis(sun))
        assertNull(plan(at(sun, 19), few))
    }
}
