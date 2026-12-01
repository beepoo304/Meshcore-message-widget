package pl.beepoo.messagewidget

import android.content.Context
import android.os.Build

/** Wersja aplikacji (versionName = 0.3.<numer buildu z GitHub Actions>). */
object AppVersion {
    private fun info(context: Context) = context.packageManager.getPackageInfo(context.packageName, 0)

    fun name(context: Context): String = runCatching { info(context).versionName }.getOrNull() ?: "?"

    fun code(context: Context): Long = runCatching {
        val i = info(context)
        if (Build.VERSION.SDK_INT >= 28) i.longVersionCode else @Suppress("DEPRECATION") i.versionCode.toLong()
    }.getOrDefault(0L)
}
