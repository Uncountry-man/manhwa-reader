package com.rungo.manhwa.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields

/**
 * Decide se manda um lembrete agora e qual (puro, sem Android; testado em ReminderPlannerTest).
 *
 * Regras para não irritar:
 * - no máximo 1 lembrete por dia, e nunca entre 22h e 9h;
 * - nada com o app aberto;
 * - sequência: só se for de 3+ dias, ainda não leu hoje e ela REALMENTE zera se não ler hoje
 *   (a folga não cobre), e só à noite;
 * - voltar a ler: depois de 3, 7 e 21 dias sem ler (uma vez cada); depois disso, para de vez;
 * - resumo da semana: domingo à noite, só se leu pelo menos 3 capítulos na semana.
 */
object ReminderPlanner {

    enum class Kind { STREAK, COMEBACK, WEEKLY }

    data class Prefs(
        val enabled: Boolean = true,
        val streak: Boolean = true,
        val comeback: Boolean = true,
        val weekly: Boolean = true,
    )

    /** O que já foi mandado (para não repetir). */
    data class Sent(
        val lastDay: String? = null,
        /** 0 = nenhum; 1, 2, 3 = já mandou o de 3, 7, 21 dias desta parada. */
        val comebackStage: Int = 0,
        /** Leitura mais recente quando o último "voltar a ler" saiu (nova leitura zera o estágio). */
        val comebackAfter: Long = 0,
        val lastWeek: String? = null,
    )

    data class Plan(val kind: Kind, val stage: Int = 0)

    private val COMEBACK_DAYS = listOf(3, 7, 21)

    /** Hora preferida: a mais comum das leituras (entre 10h e 21h); sem dados, 19h. */
    fun preferredHour(byHour: List<Int>): Int {
        if (byHour.sum() < 5) return 19
        return byHour.indices.maxBy { byHour.getOrElse(it) { 0 } }.coerceIn(10, 21)
    }

    fun weekKey(d: LocalDate): String {
        val wf = WeekFields.ISO
        return "${d.get(wf.weekBasedYear())}-W${d.get(wf.weekOfWeekBasedYear())}"
    }

    fun plan(
        now: LocalDateTime,
        data: Stats.Data,
        prefs: Prefs,
        sent: Sent,
        appInForeground: Boolean,
    ): Plan? {
        if (!prefs.enabled || appInForeground) return null
        val hour = now.hour
        if (hour < 9 || hour >= 22) return null
        val today = now.toLocalDate()
        if (sent.lastDay == today.toString()) return null

        val days = Stats.readDays(data)
        val pref = preferredHour(data.byHour)

        // 1) sequência em risco
        if (prefs.streak && hour >= maxOf(19, minOf(pref, 21))) {
            val s = StreakCalc.compute(days, today)
            val ifSkipToday = StreakCalc.compute(days, today.plusDays(1))
            if (s.current >= 3 && !s.readToday && ifSkipToday.current == 0) return Plan(Kind.STREAK)
        }

        // 2) resumo da semana (domingo à noite)
        if (prefs.weekly && now.dayOfWeek == DayOfWeek.SUNDAY && hour >= maxOf(18, pref) && sent.lastWeek != weekKey(today)) {
            val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val chapters = (0..6).sumOf { data.days[monday.plusDays(it.toLong()).toString()]?.chapters ?: 0 }
            if (chapters >= 3) return Plan(Kind.WEEKLY)
        }

        // 3) voltar a ler
        if (prefs.comeback && hour >= pref) {
            val lastRead = data.mangas.values.maxOfOrNull { it.lastRead } ?: 0L
            if (lastRead > 0) {
                val stage = if (lastRead > sent.comebackAfter) 0 else sent.comebackStage
                val next = COMEBACK_DAYS.getOrNull(stage)
                if (next != null) {
                    val lastDay = java.time.Instant.ofEpochMilli(lastRead).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                    val idle = java.time.temporal.ChronoUnit.DAYS.between(lastDay, today)
                    if (idle >= next) return Plan(Kind.COMEBACK, stage + 1)
                }
            }
        }
        return null
    }
}
