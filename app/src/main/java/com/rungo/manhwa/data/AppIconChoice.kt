package com.rungo.manhwa.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.rungo.manhwa.R

/**
 * Ícones do app (Komi Ultra). Cada um é um activity-alias no manifesto; só um fica ligado.
 * [fg]/[bg] são as camadas do ícone adaptativo, usadas na prévia dentro do app.
 */
enum class AppIconChoice(val id: String, val label: String, val alias: String, val fg: Int, val bgColor: Long) {
    DEFAULT("default", "Clássico", ".ui.MainActivity", R.drawable.ic_launcher_fg, 0xFFEBDDFF),
    GOLD("gold", "Dourado", ".ui.IconGold", R.drawable.ic_launcher_fg_gold, 0xFFFFF0CC),
    NIGHT("night", "Noite", ".ui.IconNight", R.drawable.ic_launcher_fg_night, 0xFF1D192B);

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id } ?: DEFAULT

        /** Liga o alias escolhido e desliga os outros (o launcher atualiza em alguns segundos). */
        fun apply(context: Context, choice: AppIconChoice) {
            val pm = context.packageManager
            // liga primeiro o novo, para nunca ficar sem nenhum ícone no launcher
            fun set(c: AppIconChoice, on: Boolean) = pm.setComponentEnabledSetting(
                ComponentName(context.packageName, "com.rungo.manhwa" + c.alias),
                if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
            set(choice, true)
            entries.filter { it != choice }.forEach { set(it, false) }
        }
    }
}
