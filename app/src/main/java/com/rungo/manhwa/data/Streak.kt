package com.rungo.manhwa.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** Estado da sequência de dias lendo. */
data class Streak(
    /** Dias lidos na sequência atual (dias de folga não somam). */
    val current: Int = 0,
    /** Maior sequência já feita. */
    val best: Int = 0,
    /** Já leu hoje? Se não, a sequência ainda vale, mas precisa ler hoje para crescer. */
    val readToday: Boolean = false,
    /** Dias perdoados pela folga (para pintar no calendário). */
    val freezes: Set<LocalDate> = emptySet(),
    /** A folga desta semana ainda está livre? */
    val freezeAvailable: Boolean = true,
)

/**
 * Regras da sequência (puras, sem Android, testadas em StreakCalcTest):
 * - um dia conta quando tem pelo menos 1 capítulo lido;
 * - hoje sem leitura ainda não quebra nada (o dia não acabou);
 * - 1 dia de folga por semana (seg–dom): perder um dia não zera;
 * - dois dias seguidos sem ler, ou um segundo dia perdido na mesma semana, zeram.
 */
object StreakCalc {

    private fun weekOf(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun compute(days: Set<LocalDate>, today: LocalDate): Streak {
        val readToday = today in days
        val first = days.filter { !it.isAfter(today) }.minOrNull()
            ?: return Streak(readToday = false, freezeAvailable = true)

        var cur = 0
        var best = 0
        val usedWeeks = HashSet<LocalDate>()
        val freezes = HashSet<LocalDate>()
        var missedYesterday = false
        var d = first
        while (!d.isAfter(today)) {
            if (d in days) {
                cur++
                best = maxOf(best, cur)
                missedYesterday = false
            } else if (d != today) { // hoje sem leitura: ainda dá tempo
                val wk = weekOf(d)
                if (cur > 0 && !missedYesterday && wk !in usedWeeks) {
                    usedWeeks += wk
                    freezes += d
                    missedYesterday = true
                } else {
                    // quebrou: as folgas da sequência que acabou não protegem mais nada
                    cur = 0
                    usedWeeks.clear()
                    freezes.clear()
                    missedYesterday = false
                }
            }
            d = d.plusDays(1)
        }
        return Streak(
            current = cur,
            best = best,
            readToday = readToday,
            freezes = if (cur > 0) freezes else emptySet(),
            freezeAvailable = weekOf(today) !in usedWeeks,
        )
    }
}
