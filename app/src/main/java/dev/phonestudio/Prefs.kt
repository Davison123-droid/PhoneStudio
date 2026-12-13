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

    fun of(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences("phone_studio", Context.MODE_PRIVATE)

    fun pinned(c: Context): List<String> =
        (of(c).getString(APPS, "") ?: "").split(",").filter { it.isNotBlank() }
}
