package eu.kanade.tachiyomi

import com.rungo.manhwa.BuildConfig

@Suppress("UNUSED")
object AppInfo {
    fun getVersionCode(): Int = BuildConfig.VERSION_CODE
    fun getVersionName(): String = BuildConfig.VERSION_NAME
}
