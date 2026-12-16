package dev.touchlink.pad

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import java.util.Locale

internal object Language {
    private val tags = listOf("", "ru", "en")
    @Volatile var choice = 0
        private set

    fun load(context: Context) {
        val tag = if (Build.VERSION.SDK_INT >= 33) {
            context.getSystemService(LocaleManager::class.java).applicationLocales[0]?.language
        } else {
            context.getSharedPreferences("language", 0).getString("locale", "")
        }
        choice = tags.indexOf(tag).coerceAtLeast(0)
    }

    fun set(context: Context, index: Int) {
        val tag = tags[index]
        if (Build.VERSION.SDK_INT >= 33) {
            context.getSystemService(LocaleManager::class.java).applicationLocales =
                LocaleList.forLanguageTags(tag)
        } else {
            context.getSharedPreferences("language", 0).edit().putString("locale", tag).apply()
        }
        choice = index
    }

    fun russian() = when (choice) {
        1 -> true
        2 -> false
        else -> Locale.getDefault().language == "ru"
    }
}

internal fun tr(ru: String, en: String): String = if (Language.russian()) ru else en
