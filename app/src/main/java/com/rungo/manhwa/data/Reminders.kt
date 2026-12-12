package com.rungo.manhwa.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.rungo.manhwa.R
import com.rungo.manhwa.data.ReminderPlanner.Kind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Lembretes de leitura feitos no próprio celular (sem Firebase). O WorkManager acorda a cada
 * hora e o [ReminderPlanner] decide se vale mandar algo (no máximo 1 por dia).
 */
object Reminders {

    const val CHANNEL = "lembretes"
    private const val WORK = "reading-reminders"
    private const val NOTIF_ID = 4242
    const val ACTION_STATS = "com.rungo.manhwa.REMINDER_STATS"

    private lateinit var prefs: android.content.SharedPreferences
    private val _settings = MutableStateFlow(ReminderPlanner.Prefs())
    val settings: StateFlow<ReminderPlanner.Prefs> = _settings.asStateFlow()

    /** Pedido de abrir as Estatísticas (toque no resumo da semana). */
    val openStats = MutableStateFlow(false)

    /** App na frente agora (a Activity avisa): não manda lembrete com a pessoa usando o app. */
    @Volatile var foreground = false

    fun init(context: Context) {
        prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        _settings.value = ReminderPlanner.Prefs(
            enabled = prefs.getBoolean("enabled", true),
            streak = prefs.getBoolean("streak", true),
            comeback = prefs.getBoolean("comeback", true),
            weekly = prefs.getBoolean("weekly", true),
        )
        createChannel(context)
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.HOURS, 20, TimeUnit.MINUTES).build(),
        )
    }

    fun update(p: ReminderPlanner.Prefs) {
        _settings.value = p
        prefs.edit()
            .putBoolean("enabled", p.enabled).putBoolean("streak", p.streak)
            .putBoolean("comeback", p.comeback).putBoolean("weekly", p.weekly)
            .apply()
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Lembretes de leitura", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Sequência em risco, voltar a ler e resumo da semana (no máximo 1 por dia)"
                },
            )
        }
    }

    private fun sent(): ReminderPlanner.Sent = ReminderPlanner.Sent(
        lastDay = prefs.getString("sentDay", null),
        comebackStage = prefs.getInt("comebackStage", 0),
        comebackAfter = prefs.getLong("comebackAfter", 0),
        lastWeek = prefs.getString("sentWeek", null),
    )

    /** Roda a decisão e manda, se for o caso. Devolve o tipo mandado (ou null). */
    fun check(context: Context, now: LocalDateTime = LocalDateTime.now()): Kind? {
        if (!::prefs.isInitialized) init(context)
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return null
        val data = Stats.data.value
        val plan = ReminderPlanner.plan(now, data, _settings.value, sent(), foreground) ?: return null
        val n = build(context, plan, data, now.toLocalDate()) ?: return null
        runCatching { NotificationManagerCompat.from(context).notify(NOTIF_ID, n) }.onFailure { return null }
        val e = prefs.edit().putString("sentDay", now.toLocalDate().toString())
        when (plan.kind) {
            Kind.COMEBACK -> e.putInt("comebackStage", plan.stage)
                .putLong("comebackAfter", data.mangas.values.maxOfOrNull { it.lastRead } ?: 0)
            Kind.WEEKLY -> e.putString("sentWeek", ReminderPlanner.weekKey(now.toLocalDate()))
            Kind.STREAK -> Unit
        }
        e.apply()
        return plan.kind
    }

    /** Obra lida por último (para "continuar") e onde parou. */
    private fun lastManga(): Pair<MangaRef, ReadState>? {
        val lib = com.rungo.manhwa.App.instance.library
        val m = lib.history.value.firstOrNull() ?: return null
        return m to lib.readState(m)
    }

    private fun build(context: Context, plan: ReminderPlanner.Plan, data: Stats.Data, today: LocalDate): android.app.Notification? {
        val last = lastManga()
        val continueIntent = last?.let { (m, r) -> com.rungo.manhwa.widget.Widgets.openManga(context, m, r.lastChapterUrl, 900) }
        val (title, body, tap) = when (plan.kind) {
            Kind.STREAK -> {
                val s = StreakCalc.compute(Stats.readDays(data), today)
                Triple(
                    "🔥 Sua sequência de ${s.current} dias termina hoje",
                    last?.let { "Um capítulo de ${it.first.title} já mantém ela viva." } ?: "Um capítulo hoje já mantém ela viva.",
                    continueIntent,
                )
            }
            Kind.COMEBACK -> {
                val (m, r) = last ?: return null
                val chapter = r.lastChapterName?.let { " Você parou no $it." }.orEmpty()
                when (plan.stage) {
                    1 -> Triple("Continue ${m.title}", "Que tal mais um capítulo?$chapter", continueIntent)
                    2 -> Triple("${m.title} está esperando por você", "Faz uma semana desde a última leitura.$chapter", continueIntent)
                    else -> Triple("Sentimos sua falta no Komi", "Seu histórico e sua Biblioteca continuam aqui, é só voltar.", continueIntent)
                }
            }
            Kind.WEEKLY -> {
                val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val week = (0..6).map { monday.plusDays(it.toLong()) }
                val ch = week.sumOf { data.days[it.toString()]?.chapters ?: 0 }
                val sec = week.sumOf { data.days[it.toString()]?.seconds ?: 0 }
                val best = week.maxBy { data.days[it.toString()]?.chapters ?: 0 }
                val pt = Locale.forLanguageTag("pt-BR")
                val bestName = best.dayOfWeek.getDisplayName(TextStyle.FULL, pt)
                val s = StreakCalc.compute(Stats.readDays(data), today)
                val time = if (sec >= 60) " · " + com.rungo.manhwa.ui.formatReadTime(sec) else ""
                Triple(
                    "📊 Sua semana: $ch capítulos$time",
                    "Seu dia mais forte foi $bestName." + if (s.current >= 2) " Sequência atual: ${s.current} dias." else "",
                    PendingIntent.getActivity(
                        context, 901,
                        Intent(context, com.rungo.manhwa.ui.AppActivity::class.java).apply {
                            action = ACTION_STATS
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        },
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
            }
        }
        val open = tap ?: context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, 902, it, PendingIntent.FLAG_IMMUTABLE)
        }
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.widget_accent))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
    }

    /** Manda um exemplo agora (botão nos ajustes), ignorando as regras de horário. */
    fun preview(context: Context): Boolean {
        if (!::prefs.isInitialized) init(context)
        val n = build(context, ReminderPlanner.Plan(Kind.COMEBACK, 1), Stats.data.value, LocalDate.now()) ?: return false
        return runCatching { NotificationManagerCompat.from(context).notify(NOTIF_ID, n) }.isSuccess
    }

    /** Toque no resumo da semana: abre as Estatísticas. */
    fun handleTap(intent: Intent?): Boolean {
        if (intent?.action != ACTION_STATS) return false
        openStats.value = true
        return true
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { Reminders.check(applicationContext) }
        return Result.success()
    }
}
