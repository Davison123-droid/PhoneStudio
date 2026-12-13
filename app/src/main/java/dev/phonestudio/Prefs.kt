package dev.phonestudio

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    const val MODE = "island_mode"
    const val TEXT = "island_text"
    const val W = "island_w"
    const val H = "island_h"
    const val TOP = "island_top"
    const val APPS = "pinned_apps"
    const val ROOT = "use_root"
    const val BAR_MINIMIZED = "taskbar_minimized"
    const val ISLAND_ENABLED = "island_enabled"
    const val BAR_ENABLED = "taskbar_enabled"
    const val CUSTOM_TIME_ENABLED = "custom_island_time_enabled"
    const val CUSTOM_TIME_HOUR = "custom_island_time_hour"
    const val CUSTOM_TIME_MINUTE = "custom_island_time_minute"

    fun of(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences("phone_studio", Context.MODE_PRIVATE)

    fun pinned(c: Context): List<String> =
        (of(c).getString(APPS, "") ?: "").split(",").filter { it.isNotBlank() }
}
