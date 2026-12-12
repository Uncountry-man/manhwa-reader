package com.rungo.manhwa.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.rungo.manhwa.R
import com.rungo.manhwa.ui.AppActivity

/**
 * Avisos para todos os usuários pelo Firebase Cloud Messaging.
 * Todo aparelho entra no tópico [TOPIC]; no console do Firebase: Messaging → nova campanha →
 * Segmentação "Tópico" = "todos". Em "Opções adicionais → Dados personalizados", a chave
 * [EXTRA_URL] faz o toque na notificação abrir esse link (ex.: página da atualização).
 * Tudo que chega também fica na tela "Notificações" (Mais), com lidas e não lidas ([Inbox]).
 * Sem Google Play Services (alguns emuladores/celulares) nada disso funciona, e o app segue normal.
 */
object Push {
    const val TOPIC = "todos"
    const val CHANNEL = "avisos"
    const val EXTRA_URL = "url"
    const val EXTRA_NOTICE_ID = "notice_id"

    private const val PREFS = "push"
    private const val KEY_ASKED = "permissionAsked"

    fun init(context: Context) {
        Inbox.init(context)
        createChannel(context)
        runCatching { FirebaseMessaging.getInstance().subscribeToTopic(TOPIC) }
    }

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Avisos do Komi", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Novidades, atualizações e avisos importantes"
                },
            )
        }
    }

    /** A permissão de notificação (Android 13+) é pedida uma vez só, depois das boas-vindas. */
    fun shouldAskPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 33 &&
            !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ASKED, false) &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED

    fun markPermissionAsked(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ASKED, true).apply()
    }

    /** Pedido para abrir a tela "Notificações" (toque numa notificação sem link). */
    val openInbox = kotlinx.coroutines.flow.MutableStateFlow(false)

    /**
     * Toque numa notificação: marca como lida e, se veio um link, abre no navegador; senão, pede
     * para abrir a tela "Notificações". Com o app fechado o sistema entrega os dados da mensagem
     * como extras (o id vem em "google.message_id"). Devolve true se a intent era de notificação.
     */
    fun handleTap(context: Context, intent: Intent?): Boolean {
        if (intent == null) return false
        val id = intent.getStringExtra(EXTRA_NOTICE_ID) ?: intent.getStringExtra("google.message_id") ?: return false
        Inbox.init(context)
        Inbox.markRead(id)
        val url = intent.getStringExtra(EXTRA_URL)?.takeIf { it.startsWith("http") }
        intent.removeExtra(EXTRA_NOTICE_ID)
        intent.removeExtra("google.message_id")
        intent.removeExtra(EXTRA_URL)
        val opened = url != null && runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (!opened) openInbox.value = true
        return true
    }

    /** Mostra a notificação quando o app está aberto (com o app fechado, o próprio sistema mostra). */
    fun show(context: Context, id: String, title: String?, body: String?, url: String?) {
        if (title.isNullOrBlank() && body.isNullOrBlank()) return
        createChannel(context)
        // abre o app, que marca como lida e abre o link (se houver) ou a tela "Notificações"
        val open = Intent(context, AppActivity::class.java).apply {
            action = "com.rungo.manhwa.NOTICE"
            data = Uri.parse("komi://notice/${Uri.encode(id)}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_NOTICE_ID, id)
            putExtra(EXTRA_URL, url)
        }
        val pi = PendingIntent.getActivity(
            context, id.hashCode(), open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF6750A4.toInt())
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching {
            context.getSystemService(NotificationManager::class.java)
                .notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), n)
        }
    }
}

class PushService : FirebaseMessagingService() {
    /**
     * Chamado para TODA mensagem, inclusive com o app em segundo plano (quando o sistema mostra a
     * notificação sozinho e onMessageReceived não roda): é aqui que ela entra na caixa do app.
     */
    override fun handleIntent(intent: Intent) {
        runCatching {
            val e = intent.extras
            if (e != null && intent.action == "com.google.android.c2dm.intent.RECEIVE") {
                fun s(vararg keys: String) = keys.firstNotNullOfOrNull { e.getString(it)?.takeIf { v -> v.isNotBlank() } }
                val id = s("google.message_id", "message_id") ?: "local-${System.currentTimeMillis()}"
                Inbox.add(
                    applicationContext, id,
                    title = s("gcm.n.title", "gcm.notification.title", "title").orEmpty(),
                    body = s("gcm.n.body", "gcm.notification.body", "body").orEmpty(),
                    url = s(Push.EXTRA_URL),
                )
            }
        }
        super.handleIntent(intent)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        // app aberto: o sistema não mostra sozinho, então mostramos (já está na caixa pelo handleIntent)
        val n = message.notification
        Push.show(
            applicationContext,
            id = message.messageId ?: "local-${System.currentTimeMillis()}",
            title = n?.title ?: message.data["title"],
            body = n?.body ?: message.data["body"],
            url = message.data[Push.EXTRA_URL],
        )
    }

    override fun onNewToken(token: String) {
        // token novo (reinstalação, limpeza de dados): garante a inscrição no tópico
        runCatching { FirebaseMessaging.getInstance().subscribeToTopic(Push.TOPIC) }
    }
}
