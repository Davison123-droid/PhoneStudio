package dev.phonestudio

import android.app.Activity
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var notificationStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = Prefs.of(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(28))
            setBackgroundColor(Color.parseColor("#101317"))
        }

        col.addView(text("Phone Studio", 26f, true))
        status = text("", 14f, false)
        col.addView(status)
        col.addView(button("Open accessibility settings") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        col.addView(text(
            "If the switch is greyed out: open this app's info screen, tap the three dots " +
                "and choose Allow restricted settings, then try again.", 12f, false, "#9AA3AD"))

        col.addView(section("Island centre"))
        val modes = listOf(
            "time_date" to "Time and date", "time" to "Time only", "date" to "Date only",
            "text" to "Your own text", "battery" to "Battery level"
        )
        val cur = p.getString(Prefs.MODE, "time_date")
        val rg = RadioGroup(this)
        modes.forEachIndexed { i, (_, label) ->
            rg.addView(RadioButton(this).apply { id = 100 + i; text = label; setTextColor(Color.WHITE) })
        }
        rg.check(100 + modes.indexOfFirst { it.first == cur }.coerceAtLeast(0))
        rg.setOnCheckedChangeListener { _, id ->
            p.edit().putString(Prefs.MODE, modes[id - 100].first).apply()
        }
        col.addView(rg)
        col.addView(EditText(this).apply {
            hint = "Your own text"; setText(p.getString(Prefs.TEXT, "Phone Studio"))
            setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    p.edit().putString(Prefs.TEXT, s?.toString() ?: "").apply()
                }
            })
        })

        col.addView(section("Island size and position"))
        slider(col, "Width (dp)", Prefs.W, 100, 280, 190)
        slider(col, "Height (dp)", Prefs.H, 24, 64, 36)
        slider(col, "Top offset without camera cutout (dp)", Prefs.TOP, 0, 80, 10)
        col.addView(text("Tap the island to expand it. Long-press it to open this screen.", 12f, false, "#9AA3AD"))
        col.addView(Switch(this).apply {
            text = "Show dynamic island"; setTextColor(Color.WHITE)
            isChecked = p.getBoolean(Prefs.ISLAND_ENABLED, true)
            setOnCheckedChangeListener { _, on -> p.edit().putBoolean(Prefs.ISLAND_ENABLED, on).apply() }
        })
        val customTimeSwitch = Switch(this).apply {
            text = "Use a custom island time"; setTextColor(Color.WHITE)
            isChecked = p.getBoolean(Prefs.CUSTOM_TIME_ENABLED, false)
            setOnCheckedChangeListener { _, on ->
                p.edit().putBoolean(Prefs.CUSTOM_TIME_ENABLED, on).apply()
            }
        }
        col.addView(customTimeSwitch)
        col.addView(button("Set custom island time") {
            TimePickerDialog(
                this,
                { _, hour, minute ->
                    p.edit()
                        .putInt(Prefs.CUSTOM_TIME_HOUR, hour)
                        .putInt(Prefs.CUSTOM_TIME_MINUTE, minute)
                        .putBoolean(Prefs.CUSTOM_TIME_ENABLED, true)
                        .apply()
                    customTimeSwitch.isChecked = true
                },
                p.getInt(Prefs.CUSTOM_TIME_HOUR, 12),
                p.getInt(Prefs.CUSTOM_TIME_MINUTE, 0),
                DateFormat.is24HourFormat(this)
            ).show()
        })
        col.addView(text("Custom time changes only the island display, not your phone's clock.", 12f, false, "#9AA3AD"))

        col.addView(section("Taskbar"))
        col.addView(Switch(this).apply {
            text = "Show taskbar"; setTextColor(Color.WHITE)
            isChecked = p.getBoolean(Prefs.BAR_ENABLED, true)
            setOnCheckedChangeListener { _, on -> p.edit().putBoolean(Prefs.BAR_ENABLED, on).apply() }
        })
        col.addView(button("Choose taskbar apps") { startActivity(Intent(this, AppsActivity::class.java)) })
        col.addView(text("Tap - to minimize the taskbar, then tap + on the left edge to restore it.", 12f, false, "#9AA3AD"))
        col.addView(section("Notifications"))
        notificationStatus = text("", 12f, false, "#9AA3AD")
        col.addView(notificationStatus)
        col.addView(button("Enable notification access") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        col.addView(text(
            "Allow Phone Studio in Android's notification access settings to view notifications in the taskbar.",
            12f, false, "#9AA3AD"
        ))

        col.addView(section("Power button"))
        col.addView(Switch(this).apply {
            text = "Use root for Restart and Shut down"; setTextColor(Color.WHITE)
            isChecked = p.getBoolean(Prefs.ROOT, false)
            setOnCheckedChangeListener { _, on -> p.edit().putBoolean(Prefs.ROOT, on).apply() }
        })
        col.addView(text(
            "Off: the power button opens your phone's own power menu. " +
                "On: Restart and Shut down act directly, which needs a rooted phone.", 12f, false, "#9AA3AD"))

        setContentView(ScrollView(this).apply { addView(col) })
    }

    override fun onResume() {
        super.onResume()
        status.text = if (serviceOn()) "Service is running." else "Service is off. Turn on Phone Studio in accessibility settings."
        notificationStatus.text = if (NotificationAccessService.hasAccess(this)) {
            "Notification access is enabled."
        } else {
            "Notification access is off."
        }
    }

    private fun serviceOn(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.contains("$packageName/.BarService", true) ||
            s.contains("$packageName/${BarService::class.java.name}", true)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun text(t: String, size: Float, bold: Boolean, color: String = "#FFFFFF") = TextView(this).apply {
        text = t; textSize = size; setTextColor(Color.parseColor(color))
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(0, dp(6), 0, dp(6))
    }

    private fun section(t: String) = text(t, 16f, true, "#3DDC97").apply { setPadding(0, dp(22), 0, dp(6)) }

    private fun button(t: String, onTap: () -> Unit) = Button(this).apply {
        text = t; setOnClickListener { onTap() }
    }

    private fun slider(parent: LinearLayout, label: String, key: String, lo: Int, hi: Int, def: Int) {
        val p = Prefs.of(this)
        val cur = p.getInt(key, def)
        val t = text("$label: $cur", 14f, false)
        val s = SeekBar(this)
        s.max = hi - lo
        s.progress = cur - lo
        s.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, v: Int, user: Boolean) { t.text = "$label: ${v + lo}" }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) { p.edit().putInt(key, sb.progress + lo).apply() }
        })
        parent.addView(t)
        parent.addView(s)
    }
}
