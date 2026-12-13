package dev.phonestudio

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class BarService : AccessibilityService() {

    private lateinit var wm: WindowManager
    private lateinit var prefs: SharedPreferences
    private val ui = Handler(Looper.getMainLooper())
    private var ready = false

    private var island: LinearLayout? = null
    private var islandMain: TextView? = null
    private var islandSub: TextView? = null
    private var islandLp: WindowManager.LayoutParams? = null
    private var expanded = false

    private var bar: LinearLayout? = null
    private var barClock: TextView? = null
    private var barDate: TextView? = null
    private var notificationCountView: TextView? = null
    private var notificationPanel: View? = null
    private var notificationRows: LinearLayout? = null
    private var quickAccess: View? = null
    private var quickSettingsPanel: View? = null

    private var power: View? = null
    private var battery = 0

    private var islandCenterX = 0
    private var islandCenterY = 0

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        ui.post { rebuild() }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (level >= 0 && scale > 0) battery = level * 100 / scale
            refreshTexts()
        }
    }

    private val notificationReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            updateNotificationCount()
            refreshNotificationRows()
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            refreshTexts()
            ui.postDelayed(this, 5000)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()

    // ---------- lifecycle ----------

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = Prefs.of(this)
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(batteryReceiver, filter)
        }
        val notificationFilter = IntentFilter(NotificationStore.ACTION_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(notificationReceiver, notificationFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(notificationReceiver, notificationFilter)
        }
        ready = true
        rebuild()
        updateNotificationCount()
        ui.post(tick)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        shutdown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (ready) rebuild()
    }

    override fun onInterrupt() {}

    private fun shutdown() {
        if (!ready) return
        ready = false
        ui.removeCallbacksAndMessages(null)
        try { prefs.unregisterOnSharedPreferenceChangeListener(prefListener) } catch (e: Exception) {}
        try { unregisterReceiver(batteryReceiver) } catch (e: Exception) {}
        try { unregisterReceiver(notificationReceiver) } catch (e: Exception) {}
        hideNotifications()
        hideQuickSettings()
        hidePower()
        removeIsland()
        removeBar()
        removeQuickAccess()
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {}

    // ---------- island ----------

    private fun buildIsland() {
        val w = prefs.getInt(Prefs.W, 190)
        val h = prefs.getInt(Prefs.H, 36)
        val top = prefs.getInt(Prefs.TOP, 10)
        val screenWidth = resources.displayMetrics.widthPixels
        val cameraCutout = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            wm.defaultDisplay.cutout?.boundingRects
                ?.minByOrNull { abs(it.centerX() - screenWidth / 2) + it.top * 2 }
        } else {
            null
        }
        islandCenterX = cameraCutout?.centerX() ?: screenWidth / 2
        islandCenterY = cameraCutout?.centerY()?.coerceAtLeast(dp(h) / 2)
            ?: (dp(top) + dp(h) / 2)

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(14), 0, dp(14), 0)
            background = GradientDrawable().apply {
                setColor(Color.BLACK)
                cornerRadius = dp(h) / 2f
            }
        }
        val main = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            maxLines = 1
        }
        val sub = TextView(this).apply {
            setTextColor(Color.parseColor("#9AA3AD"))
            textSize = 11f
            gravity = Gravity.CENTER
            maxLines = 1
            visibility = View.GONE
        }
        box.addView(main)
        box.addView(sub)
        box.setOnClickListener { toggleIsland() }
        box.setOnLongClickListener {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }

        val lp = WindowManager.LayoutParams(
            dp(w), dp(h),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = islandCenterX - dp(w) / 2
            y = (islandCenterY - dp(h) / 2).coerceAtLeast(0)
        }
        expanded = false
        island = box; islandMain = main; islandSub = sub; islandLp = lp
        wm.addView(box, lp)
    }

    private fun toggleIsland() {
        val box = island ?: return
        val lp = islandLp ?: return
        expanded = !expanded
        val w = prefs.getInt(Prefs.W, 190)
        val h = prefs.getInt(Prefs.H, 36)
        val toW = dp(if (expanded) w + 70 else w)
        val toH = dp(if (expanded) h + 34 else h)
        val fromW = lp.width
        val fromH = lp.height
        islandSub?.visibility = if (expanded) View.VISIBLE else View.GONE
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220
            addUpdateListener { a ->
                val f = a.animatedValue as Float
                lp.width = (fromW + (toW - fromW) * f).toInt()
                lp.height = (fromH + (toH - fromH) * f).toInt()
                lp.x = islandCenterX - lp.width / 2
                lp.y = (islandCenterY - lp.height / 2).coerceAtLeast(0)
                (box.background as GradientDrawable).cornerRadius = lp.height / 2.4f
                try { wm.updateViewLayout(box, lp) } catch (e: Exception) {}
            }
            start()
        }
    }

    private fun removeIsland() {
        island?.let { try { wm.removeView(it) } catch (e: Exception) {} }
        island = null; islandMain = null; islandSub = null; islandLp = null
    }

    // ---------- taskbar ----------

    private fun buildBar() {
        if (!prefs.getBoolean(Prefs.BAR_ENABLED, true)) return
        if (prefs.getBoolean(Prefs.BAR_MINIMIZED, false)) {
            buildMinimizedBar()
            return
        }

        val pm = packageManager
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(6), dp(14), dp(6), dp(14))
            val r = dp(22).toFloat()
            background = GradientDrawable().apply {
                setColor(Color.argb(217, 17, 20, 24))
                cornerRadii = floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
            }
        }
        val minimize = TextView(this).apply {
            text = "-"
            setTextColor(Color.WHITE)
            textSize = 22f
            gravity = Gravity.CENTER
            setOnClickListener {
                prefs.edit().putBoolean(Prefs.BAR_MINIMIZED, true).apply()
            }
        }
        val clock = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 15f
            typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        }
        val date = TextView(this).apply {
            setTextColor(Color.parseColor("#9AA3AD")); textSize = 10f; gravity = Gravity.CENTER
        }
        box.addView(minimize, LinearLayout.LayoutParams(dp(46), dp(30)))
        box.addView(clock)
        box.addView(date)
        box.addView(divider())
        box.addView(notificationButton(), LinearLayout.LayoutParams(dp(46), dp(46)))

        val appList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        for (pkg in Prefs.pinned(this)) {
            val icon = try { pm.getApplicationIcon(pkg) } catch (e: PackageManager.NameNotFoundException) { continue }
            val iv = ImageView(this).apply {
                setImageDrawable(icon)
                setPadding(dp(4), dp(4), dp(4), dp(4))
                setOnClickListener { launch(pkg) }
            }
            appList.addView(iv, LinearLayout.LayoutParams(dp(46), dp(46)))
        }
        val appScroll = ScrollView(this).apply {
            isFillViewport = false
            addView(appList)
        }
        val scrollHeight = (resources.displayMetrics.heightPixels - dp(240)).coerceAtLeast(dp(46))
        box.addView(appScroll, LinearLayout.LayoutParams(dp(46), scrollHeight))

        box.addView(divider())
        val pw = ImageView(this).apply {
            setImageResource(R.drawable.ic_power)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setOnClickListener { showPower() }
        }
        box.addView(pw, LinearLayout.LayoutParams(dp(46), dp(46)))

        val lp = WindowManager.LayoutParams(
            dp(62), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL }

        bar = box; barClock = clock; barDate = date
        wm.addView(box, lp)
        updateNotificationCount()
    }

    private fun notificationButton(): View {
        val button = FrameLayout(this).apply {
            isClickable = true
            isFocusable = true
            setOnClickListener { showNotifications() }
        }
        button.addView(TextView(this).apply {
            text = "N"
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
        }, FrameLayout.LayoutParams(dp(46), dp(46)))
        notificationCountView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E53935"))
                shape = GradientDrawable.OVAL
            }
            visibility = View.GONE
        }
        button.addView(notificationCountView, FrameLayout.LayoutParams(dp(18), dp(18), Gravity.TOP or Gravity.END))
        return button
    }

    private fun buildMinimizedBar() {
        val handle = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.argb(217, 17, 20, 24))
                cornerRadii = floatArrayOf(0f, 0f, dp(18).toFloat(), dp(18).toFloat(),
                    dp(18).toFloat(), dp(18).toFloat(), 0f, 0f)
            }
            addView(TextView(this@BarService).apply {
                text = "+"
                setTextColor(Color.WHITE)
                textSize = 24f
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(dp(30), dp(52)))
            setOnClickListener {
                prefs.edit().putBoolean(Prefs.BAR_MINIMIZED, false).apply()
            }
        }
        val lp = WindowManager.LayoutParams(
            dp(30), dp(52),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL }

        bar = handle
        barClock = null
        barDate = null
        wm.addView(handle, lp)
    }

    private fun divider(): View = View(this).apply {
        setBackgroundColor(Color.parseColor("#33FFFFFF"))
        layoutParams = LinearLayout.LayoutParams(dp(30), dp(1)).apply { setMargins(0, dp(8), 0, dp(8)) }
    }

    private fun launch(pkg: String) {
        packageManager.getLaunchIntentForPackage(pkg)?.let {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(it)
        }
    }

    private fun removeBar() {
        bar?.let { try { wm.removeView(it) } catch (e: Exception) {} }
        bar = null; barClock = null; barDate = null
        notificationCountView = null
    }

    private fun buildQuickAccess() {
        val button = TextView(this).apply {
            text = "⚙"
            textSize = 21f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.argb(217, 17, 20, 24))
                shape = GradientDrawable.OVAL
            }
            setOnClickListener { showQuickSettings() }
        }
        val lp = WindowManager.LayoutParams(
            dp(44), dp(44),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(8)
            y = dp(42)
        }
        quickAccess = button
        wm.addView(button, lp)
    }

    private fun showQuickSettings() {
        if (quickSettingsPanel != null) {
            hideQuickSettings()
            return
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(150, 0, 0, 0))
            setOnClickListener { hideQuickSettings() }
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(16))
            isClickable = true
            setOnClickListener {}
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1B1F24"))
                cornerRadius = dp(22).toFloat()
            }
        }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(label("Quick settings", 18f, Color.WHITE, true),
            LinearLayout.LayoutParams(0, WindowManager.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(action("Close") { hideQuickSettings() })
        card.addView(header)
        val firstRow = LinearLayout(this).apply { gravity = Gravity.CENTER }
        firstRow.addView(quickTile("Wi-Fi") {
            openSystemSettings("android.settings.panel.action.WIFI", Settings.ACTION_WIFI_SETTINGS)
        }, tileLayoutParams())
        firstRow.addView(quickTile("Bluetooth") {
            openSystemSettings("android.settings.panel.action.BLUETOOTH", Settings.ACTION_BLUETOOTH_SETTINGS)
        }, tileLayoutParams())
        card.addView(firstRow)
        val secondRow = LinearLayout(this).apply { gravity = Gravity.CENTER }
        secondRow.addView(quickTile("NFC") {
            openSystemSettings("android.settings.panel.action.NFC", Settings.ACTION_NFC_SETTINGS)
        }, tileLayoutParams())
        secondRow.addView(quickTile("Internet") {
            openSystemSettings(
                "android.settings.panel.action.INTERNET_CONNECTIVITY",
                Settings.ACTION_WIRELESS_SETTINGS
            )
        }, tileLayoutParams())
        card.addView(secondRow)
        card.addView(quickTile("Open Android Settings") {
            openSystemSettings(Settings.ACTION_SETTINGS)
        }, LinearLayout.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, dp(48)).apply {
            topMargin = dp(6)
        })
        root.addView(card, FrameLayout.LayoutParams(
            dp(300), WindowManager.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END
        ).apply {
            setMargins(dp(8), dp(94), dp(8), 0)
        })
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        quickSettingsPanel = root
        wm.addView(root, lp)
    }

    private fun tileLayoutParams() =
        LinearLayout.LayoutParams(0, dp(58), 1f).apply {
            setMargins(dp(4), dp(4), dp(4), dp(4))
        }

    private fun quickTile(title: String, onTap: () -> Unit) = TextView(this).apply {
        text = title
        textSize = 14f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        isClickable = true
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#30363D"))
            cornerRadius = dp(14).toFloat()
        }
        setOnClickListener { onTap() }
    }

    private fun openSystemSettings(action: String, fallback: String? = null) {
        hideQuickSettings()
        try {
            startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: android.content.ActivityNotFoundException) {
            if (fallback == null) {
                android.widget.Toast.makeText(this, "This setting isn't available on this device.", android.widget.Toast.LENGTH_SHORT).show()
                return
            }
            try {
                startActivity(Intent(fallback).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: android.content.ActivityNotFoundException) {
                android.widget.Toast.makeText(this, "This setting isn't available on this device.", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun hideQuickSettings() {
        quickSettingsPanel?.let { try { wm.removeView(it) } catch (e: Exception) {} }
        quickSettingsPanel = null
    }

    private fun removeQuickAccess() {
        quickAccess?.let { try { wm.removeView(it) } catch (e: Exception) {} }
        quickAccess = null
    }

    private fun updateNotificationCount() {
        val countView = notificationCountView ?: return
        val count = NotificationStore.snapshot().size
        countView.text = if (count > 99) "99+" else count.toString()
        countView.visibility = if (count > 0) View.VISIBLE else View.GONE
    }

    private fun showNotifications() {
        if (notificationPanel != null) {
            hideNotifications()
            return
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(150, 0, 0, 0))
            setOnClickListener { hideNotifications() }
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            isClickable = true
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1B1F24"))
                cornerRadius = dp(22).toFloat()
            }
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(label("Notifications", 18f, Color.WHITE, true),
            LinearLayout.LayoutParams(0, WindowManager.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(action("Close") { hideNotifications() })
        card.addView(header)
        notificationRows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            addView(notificationRows)
        }
        card.addView(scroll, LinearLayout.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        root.addView(card, FrameLayout.LayoutParams(
            dp(340), resources.displayMetrics.heightPixels - dp(100), Gravity.CENTER
        ))
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        notificationPanel = root
        wm.addView(root, lp)
        refreshNotificationRows()
    }

    private fun refreshNotificationRows() {
        val rows = notificationRows ?: return
        rows.removeAllViews()
        if (!NotificationAccessService.hasAccess(this)) {
            rows.addView(label(
                "Grant notification access to view your notifications here.",
                14f, Color.parseColor("#9AA3AD"), false
            ))
            rows.addView(action("Open notification access settings") {
                startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            })
            return
        }
        val notifications = NotificationStore.snapshot()
        if (notifications.isEmpty()) {
            rows.addView(label("No active notifications.", 14f, Color.parseColor("#9AA3AD"), false))
            return
        }
        notifications.forEachIndexed { index, entry ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                isClickable = entry.contentIntent != null
                setPadding(0, dp(10), 0, dp(10))
            }
            row.addView(label(entry.appName, 12f, Color.parseColor("#3DDC97"), true))
            if (entry.title.isNotBlank()) row.addView(label(entry.title, 15f, Color.WHITE, true))
            if (entry.text.isNotBlank()) row.addView(label(entry.text, 14f, Color.parseColor("#D7DCE2"), false))
            row.setOnClickListener {
                val pendingIntent = entry.contentIntent ?: return@setOnClickListener
                hideNotifications()
                try {
                    pendingIntent.send()
                } catch (_: android.app.PendingIntent.CanceledException) {
                    android.widget.Toast.makeText(this, "This notification can no longer be opened.", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            rows.addView(row)
            if (index < notifications.lastIndex) rows.addView(divider())
        }
    }

    private fun hideNotifications() {
        notificationPanel?.let { try { wm.removeView(it) } catch (e: Exception) {} }
        notificationPanel = null
        notificationRows = null
    }

    // ---------- power ----------

    private fun showPower() {
        if (power != null) return
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(150, 0, 0, 0))
            setOnClickListener { hidePower() }
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(10))
            isClickable = true
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1B1F24")); cornerRadius = dp(22).toFloat()
            }
        }
        card.addView(label("Power", 18f, Color.WHITE, true))
        val root0 = prefs.getBoolean(Prefs.ROOT, false)
        if (root0) {
            card.addView(action("Restart") { powerAction(true) })
            card.addView(action("Shut down") { powerAction(false) })
        } else {
            card.addView(label("Opens the system power menu.", 12f, Color.parseColor("#9AA3AD"), false))
            card.addView(action("Open power menu") { powerAction(true) })
        }
        card.addView(action("Cancel") { hidePower() })
        root.addView(card, FrameLayout.LayoutParams(dp(270), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        power = root
        wm.addView(root, lp)
    }

    private fun label(t: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(4), 0, dp(10))
    }

    private fun action(t: String, onTap: () -> Unit) = TextView(this).apply {
        text = t; textSize = 16f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        setPadding(0, dp(14), 0, dp(14))
        setOnClickListener { onTap() }
    }

    private fun hidePower() {
        power?.let { try { wm.removeView(it) } catch (e: Exception) {} }
        power = null
    }

    private fun powerAction(restart: Boolean) {
        hidePower()
        if (!prefs.getBoolean(Prefs.ROOT, false)) {
            performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
            return
        }
        Thread {
            val cmd = if (restart) "reboot" else "reboot -p"
            val ok = try {
                Runtime.getRuntime().exec(arrayOf("su", "-c", cmd)).waitFor() == 0
            } catch (e: Exception) { false }
            if (!ok) ui.post { performGlobalAction(GLOBAL_ACTION_POWER_DIALOG) }
        }.start()
    }

    // ---------- shared ----------

    private fun rebuild() {
        if (!ready) return
        removeIsland(); removeBar()
        removeQuickAccess()
        hideQuickSettings()
        if (prefs.getBoolean(Prefs.ISLAND_ENABLED, true)) buildIsland()
        buildBar()
        buildQuickAccess()
        refreshTexts()
    }

    private fun refreshTexts() {
        if (!ready) return
        val now = Date()
        val loc = Locale.getDefault()
        val t = SimpleDateFormat("HH:mm", loc).format(now)
        val d = SimpleDateFormat("EEE d MMM", loc).format(now)
        barClock?.text = t
        barDate?.text = d
        val islandTime = if (prefs.getBoolean(Prefs.CUSTOM_TIME_ENABLED, false)) {
            String.format(
                loc,
                "%02d:%02d",
                prefs.getInt(Prefs.CUSTOM_TIME_HOUR, 12),
                prefs.getInt(Prefs.CUSTOM_TIME_MINUTE, 0)
            )
        } else {
            t
        }
        val (m, s) = when (prefs.getString(Prefs.MODE, "time_date")) {
            "time" -> islandTime to d
            "date" -> d to islandTime
            "text" -> (prefs.getString(Prefs.TEXT, "") ?: "") to "$islandTime · $d"
            "battery" -> "$battery%" to "$islandTime · $d"
            else -> "$islandTime · $d" to "Battery $battery%"
        }
        islandMain?.text = m
        islandSub?.text = s
    }
}
