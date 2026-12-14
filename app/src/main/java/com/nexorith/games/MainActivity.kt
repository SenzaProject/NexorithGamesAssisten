package com.nexorith.games

import android.app.*
import android.content.*
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.MotionEvent
import android.widget.*
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var box: LinearLayout
    private lateinit var stats: TextView
    @Volatile private var visible = false
    private val prefs by lazy { getSharedPreferences("games", MODE_PRIVATE) }
    private val modes = listOf("Power Saving", "Balanced", "Pro Gamer")

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 40, 40, 40) }
        setContentView(ScrollView(this).apply { setBackgroundColor(0xFF0B0F1A.toInt()); fitsSystemWindows = true; addView(box) })
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)

        title("Dashboard"); stats = text("Memuat...")
        val thermal = text("")

        thread {
            val root = Sys.root
            val gov = Sys.governors()
            runOnUiThread {
                title("Mode Performa")
                if (root && gov.isNotEmpty()) modes.forEachIndexed { i, n -> button(n) { bg { Sys.setMode(i) } } }
                else text("Butuh root dan dukungan governor")
                if (root) refreshRates()
                tools()
                touch()
                library()
            }
        }
        thread {
            while (!isDestroyed) {
                if (visible) {
                    val s = Sys.stats(this)
                    val t = Sys.thermals()
                    runOnUiThread { stats.text = s; thermal.text = t }
                }
                Thread.sleep(2000)
            }
        }
    }

    override fun onResume() { super.onResume(); visible = true }
    override fun onPause() { visible = false; super.onPause() }

    private fun refreshRates() {
        val rates = windowManager.defaultDisplay.supportedModes.map { Math.round(it.refreshRate) }.distinct().sorted()
        if (rates.size < 2) return
        title("Refresh Rate")
        rates.forEach { r -> button("$r Hz") { bg { Sys.su("settings put system min_refresh_rate $r; settings put system peak_refresh_rate $r"); "Diminta $r Hz (tergantung ROM)" } } }
    }

    private fun tools() {
        title("Network")
        button("Tes ping / jitter / loss") { toast("Menguji..."); bg { Sys.ping() } }
        title("Floating Tools")
        button("Tampilkan overlay") {
            if (Settings.canDrawOverlays(this)) startForegroundService(Intent(this, Overlay::class.java))
            else open(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        }
        button("Tutup overlay") { stopService(Intent(this, Overlay::class.java)) }
        button("Do Not Disturb on/off") {
            val nm = getSystemService(NotificationManager::class.java)
            if (!nm.isNotificationPolicyAccessGranted) startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            else {
                val off = nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
                nm.setInterruptionFilter(if (off) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
                toast(if (off) "DND aktif" else "DND mati")
            }
        }
        button("Kunci brightness (auto off/on)") { toggle(Settings.System.SCREEN_BRIGHTNESS_MODE, "Auto brightness") }
        button("Kunci rotasi (auto rotate off/on)") { toggle(Settings.System.ACCELEROMETER_ROTATION, "Auto rotate") }
    }

    private fun toggle(key: String, label: String) {
        if (!Settings.System.canWrite(this)) return open(Settings.ACTION_MANAGE_WRITE_SETTINGS)
        val v = if (Settings.System.getInt(contentResolver, key, 0) == 1) 0 else 1
        Settings.System.putInt(contentResolver, key, v)
        toast("$label: ${if (v == 1) "ON" else "OFF"}")
    }

    private fun touch() {
        title("Multi-touch Test")
        text("Sentuh area di bawah dengan beberapa jari").apply {
            minHeight = 400; setBackgroundColor(0xFF172033.toInt())
            var max = 0
            setOnTouchListener { v, e ->
                v.parent.requestDisallowInterceptTouchEvent(true)
                max = maxOf(max, e.pointerCount)
                text = if (e.actionMasked == MotionEvent.ACTION_UP) "Maksimum terdeteksi: $max jari" else "Jari aktif: ${e.pointerCount}"
                true
            }
        }
    }

    private fun library() {
        title("Game Library")
        text("Ketuk: main. Tahan: ganti profil.")
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val games = packageManager.queryIntentActivities(main, 0)
            .filter { it.activityInfo.applicationInfo.category == ApplicationInfo.CATEGORY_GAME }
        if (games.isEmpty()) text("Tidak ada aplikasi berkategori game")
        games.forEach { g ->
            val pkg = g.activityInfo.packageName
            val name = g.loadLabel(packageManager)
            fun label() = "$name • ${modes[prefs.getInt(pkg, 1)]}"
            val btn = button(label()) {
                val m = prefs.getInt(pkg, 1)
                thread {
                    if (Sys.root) Sys.setMode(m)
                    runOnUiThread { packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) } }
                }
            }
            btn.setOnLongClickListener { prefs.edit().putInt(pkg, (prefs.getInt(pkg, 1) + 1) % 3).apply(); btn.text = label(); true }
        }
    }

    private fun open(action: String) = startActivity(Intent(action, Uri.parse("package:$packageName")))
    private fun bg(f: () -> String) { thread { val r = f(); runOnUiThread { toast(r) } } }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private fun text(s: String) = TextView(this).also { it.text = s; it.textSize = 14f; it.setTextColor(-1); box.addView(it) }
    private fun title(s: String) = text(s).apply { textSize = 20f; setTextColor(0xFF00E5FF.toInt()); setPadding(0, 40, 0, 12) }
    private fun button(s: String, f: () -> Unit) = Button(this).also { it.text = s; it.isAllCaps = false; it.setOnClickListener { f() }; box.addView(it) }
}
