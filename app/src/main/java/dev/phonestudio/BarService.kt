package dev.phonestudio

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    private var barShown = true
    private var inApp = false

    private var power: View? = null
    private var battery = 0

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
        ready = true
        rebuild()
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

    override fun onInterrupt() {}

    private fun shutdown() {
        if (!ready) return
        ready = false
        ui.removeCallbacksAndMessages(null)
        try { prefs.unregisterOnSharedPreferenceChangeListener(prefListener) } catch (e: Exception) {}
        try { unregisterReceiver(batteryReceiver) } catch (e: Exception) {}
        hidePower()
        removeIsland()
        removeBar()
    }

    // ---------- foreground app tracking ----------

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (!ready || e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "com.android.systemui" || pkg == "android") return
        if (pkg in imePackages()) return
        inApp = pkg !in homePackages()
        setBarShown(!inApp)
    }

    private fun homePackages(): Set<String> =
        packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0
        ).map { it.activityInfo.packageName }.toSet()

    private fun imePackages(): Set<String> =
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .enabledInputMethodList.map { it.packageName }.toSet()

    // ---------- island ----------

    private fun buildIsland() {
        val w = prefs.getInt(Prefs.W, 190)
        val h = prefs.getInt(Prefs.H, 36)
        val top = prefs.getInt(Prefs.TOP, 10)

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
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(top)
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
        if (prefs.getBoolean(Prefs.BAR_MINIMIZED, false)) {
            buildMinimizedBar()
            return
        }

        val pm = packageManager
        val maxApps = ((resources.displayMetrics.heightPixels / resources.displayMetrics.density - 190) / 50)
            .toInt().coerceIn(1, 8)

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

        for (pkg in Prefs.pinned(this).take(maxApps)) {
            val icon = try { pm.getApplicationIcon(pkg) } catch (e: PackageManager.NameNotFoundException) { continue }
            val iv = ImageView(this).apply {
                setImageDrawable(icon)
                setPadding(dp(4), dp(4), dp(4), dp(4))
                setOnClickListener { launch(pkg) }
            }
            box.addView(iv, LinearLayout.LayoutParams(dp(46), dp(46)))
        }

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
        barShown = true
        if (inApp) { box.visibility = View.GONE; box.alpha = 0f; barShown = false }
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
        barShown = true
        if (inApp) { handle.visibility = View.GONE; handle.alpha = 0f; barShown = false }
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

    private fun setBarShown(show: Boolean) {
        val v = bar ?: return
        if (show == barShown) return
        barShown = show
        v.animate().cancel()
        if (show) {
            v.visibility = View.VISIBLE
            v.animate().translationX(0f).alpha(1f).setDuration(180).start()
        } else {
            v.animate().translationX(-v.width.toFloat()).alpha(0f).setDuration(160)
                .withEndAction { if (!barShown) v.visibility = View.GONE }.start()
        }
    }

    private fun removeBar() {
        bar?.let { try { wm.removeView(it) } catch (e: Exception) {} }
        bar = null; barClock = null; barDate = null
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
        buildIsland(); buildBar()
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
        val (m, s) = when (prefs.getString(Prefs.MODE, "time_date")) {
            "time" -> t to d
            "date" -> d to t
            "text" -> (prefs.getString(Prefs.TEXT, "") ?: "") to "$t · $d"
            "battery" -> "$battery%" to "$t · $d"
            else -> "$t · $d" to "Battery $battery%"
        }
        islandMain?.text = m
        islandSub?.text = s
    }
}
