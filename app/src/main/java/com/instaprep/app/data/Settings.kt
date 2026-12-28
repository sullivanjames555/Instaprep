package com.instaprep.app.data

import android.content.Context
import org.json.JSONObject

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Small key-value settings. Kept outside the database so the theme applies before the DB opens. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("instaprep_settings", Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME, null) ?: "SYSTEM") }.getOrDefault(ThemeMode.SYSTEM)
        set(value) = prefs.edit().putString(KEY_THEME, value.name).apply()

    var seeded: Boolean
        get() = prefs.getBoolean(KEY_SEEDED, false)
        set(value) = prefs.edit().putBoolean(KEY_SEEDED, value).apply()

    var lastBackupAt: Long
        get() = prefs.getLong(KEY_LAST_BACKUP, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_BACKUP, value).apply()

    /** Recipe links whose sites offered no usable photo, so automatic photo fetching skips them. */
    var photoNotAvailable: Set<String>
        get() = prefs.getStringSet(KEY_NO_PHOTO, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_NO_PHOTO, value.toSet()).apply()

    fun toJson(): JSONObject = JSONObject().put(KEY_THEME, themeMode.name)

    fun applyJson(json: JSONObject) {
        json.optString(KEY_THEME).takeIf { it.isNotBlank() }?.let { name ->
            runCatching { themeMode = ThemeMode.valueOf(name) }
        }
    }

    private companion object {
        const val KEY_THEME = "theme"
        const val KEY_SEEDED = "seeded"
        const val KEY_LAST_BACKUP = "last_backup_at"
        const val KEY_NO_PHOTO = "photo_not_available"
    }
}
