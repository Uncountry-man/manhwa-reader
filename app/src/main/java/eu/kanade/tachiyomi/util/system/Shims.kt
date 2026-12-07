package eu.kanade.tachiyomi.util.system

import android.content.Context
import android.os.Build
import android.widget.Toast

object DeviceUtil {
    val isMiui: Boolean by lazy {
        try {
            val c = Class.forName("android.os.SystemProperties")
            val v = c.getMethod("get", String::class.java).invoke(null, "ro.miui.ui.version.name") as? String
            v.isNullOrEmpty().not()
        } catch (_: Exception) { false }
    }
    val isSamsung: Boolean by lazy { Build.MANUFACTURER.equals("samsung", ignoreCase = true) }
}

fun Context.toast(text: String, duration: Int = Toast.LENGTH_SHORT) {
    Toast.makeText(applicationContext, text, duration).show()
}
