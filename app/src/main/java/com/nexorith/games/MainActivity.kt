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
import rikka.shizuku.Shizuku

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

        title("Akses")
        val access = text("Memeriksa...")
        button("Izinkan Shizuku") {
            if (!runCatching { Shizuku.pingBinder() }.getOrDefault(false)) toast("Shizuku belum berjalan")
            else if (Sys.shizuku()) toast("Sudah diizinkan")
            else Shizuku.requestPermission(7)
        }
        Shizuku.addRequestPermissionResultListener(listener)
        title("Dashboard"); stats = text("Memuat...")
        val thermal = text("")

        thread {
            val root = Sys.root
            val gov = Sys.governors()
            runOnUiThread {
                access.text = if (root) "Mode: Root" else if (Sys.shizuku()) "Mode: Shizuku" else "Mode: Tanpa root"
                title("Mode Performa")
                if (root && gov.isNotEmpty()) modes.forEachIndexed { i, n -> button(n) { bg { Sys.setMode(i) } } }
                else text("Butuh root dan dukungan governor")
                if (Sys.priv) refreshRates()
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

    private val listener = Shizuku.OnRequestPermissionResultListener { _, r ->
        if (r == android.content.pm.PackageManager.PERMISSION_GRANTED) recreate()
    }
    override fun onDestroy() { Shizuku.removeRequestPermissionResultListener(listener); super.onDestroy() }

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

    private fun guard(mode: String, width: Int = 16) {
        if (!Settings.canDrawOverlays(this)) return open(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        startForegroundService(Intent(this, TouchGuard::class.java).setAction(mode).putExtra("width", width))
    }

    private fun touch() {
        title("Mistouch Prevention")
        listOf(12, 20, 32).forEach { w -> button("Blokir tepi layar $w dp") { guard("edge", w) } }
        button("Touch Lock (kunci seluruh layar)") { guard("lock") }
        button("Matikan Touch Guard") { stopService(Intent(this, TouchGuard::class.java)) }

        title("Profil Sentuh")
        text("Mengatur jeda tekan-lama dan durasi animasi. Tidak mengubah sensitivitas panel.")
        listOf(Triple("Normal", 400, 1f), Triple("Responsif", 300, 0.5f), Triple("Gaming", 250, 0f)).forEach { (n, lp, an) ->
            button("$n ($lp ms, animasi ${an}x)") { bg { TouchProfile.apply(this, lp, an) } }
        }
        val input = EditText(this).apply { hint = "Custom: tekan-lama ms (200-1500)"; inputType = 2; setTextColor(-1); setHintTextColor(0xFF8899AA.toInt()) }
        input.setText(prefs.getString("lp", ""))
        box.addView(input)
        button("Simpan dan terapkan custom") {
            val lp = input.text.toString().toIntOrNull()
            if (lp == null || lp !in 200..1500) toast("Isi 200-1500")
            else { prefs.edit().putString("lp", "$lp").apply(); bg { TouchProfile.apply(this, lp, 0.5f) } }
        }
        button("Kembalikan pengaturan asli") { bg { TouchProfile.restore(this) } }

        title("Multi-touch dan Sampling Rate")
        text("Geser jari terus-menerus di area ini").apply {
            minHeight = 500; setBackgroundColor(0xFF172033.toInt())
            var max = 0; var count = 0; var start = 0L; var hz = 0L
            setOnTouchListener { v, e ->
                v.parent.requestDisallowInterceptTouchEvent(true)
                if (e.actionMasked == MotionEvent.ACTION_DOWN) { v.requestUnbufferedDispatch(e); count = 0; start = e.eventTime }
                max = maxOf(max, e.pointerCount)
                if (e.actionMasked == MotionEvent.ACTION_MOVE) count += e.historySize + 1
                val dur = e.eventTime - start
                if (dur >= 500) { hz = count * 1000L / dur; count = 0; start = e.eventTime }
                text = "Jari: ${e.pointerCount} (maks $max)\nPerkiraan sampling: $hz Hz"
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
