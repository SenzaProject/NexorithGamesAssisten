package com.nexorith.games

import android.app.*
import android.content.*
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.*
import android.widget.Button
import android.widget.FrameLayout

class TouchGuard : Service() {
    private val views = mutableListOf<View>()
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val mode = i?.action
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("t", "Touch Guard", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0, Intent(this, TouchGuard::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
        startForeground(2, Notification.Builder(this, "t").setSmallIcon(R.drawable.icon)
            .setContentTitle("Touch Guard aktif (ketuk untuk matikan)").setContentIntent(stop).build())
        clear()
        val dp = resources.displayMetrics.density
        if (mode == "edge") {
            val w = (i.getIntExtra("width", 16) * dp).toInt()
            listOf(Gravity.LEFT, Gravity.RIGHT).forEach { add(View(this).apply { setBackgroundColor(0x2200E5FF) }, w, -1, it) }
        } else if (mode == "lock") {
            val root = FrameLayout(this)
            val b = Button(this).apply { text = "Tahan untuk buka kunci"; setOnLongClickListener { stopSelf(); true } }
            root.addView(b, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = (60 * dp).toInt() })
            root.setBackgroundColor(Color.TRANSPARENT)
            add(root, -1, -1, Gravity.TOP)
        } else stopSelf()
        return START_NOT_STICKY
    }

    private fun add(v: View, w: Int, h: Int, g: Int) {
        val p = WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT).apply { gravity = g }
        getSystemService(WindowManager::class.java).addView(v, p)
        views.add(v)
    }

    private fun clear() {
        views.forEach { getSystemService(WindowManager::class.java).removeView(it) }
        views.clear()
    }

    override fun onDestroy() = clear()
}

// Parameter sistem yang benar-benar ada di AOSP; butuh root atau Shizuku
object TouchProfile {
    private val keys = listOf("secure long_press_timeout", "global window_animation_scale",
        "global transition_animation_scale", "global animator_duration_scale")

    fun apply(c: Context, longPress: Int, anim: Float): String {
        if (!Sys.priv) return "Butuh root atau Shizuku"
        val p = c.getSharedPreferences("touch", Context.MODE_PRIVATE)
        if (!p.contains(keys[0])) p.edit().apply { keys.forEach { putString(it, Sys.su("settings get $it")) } }.apply()
        val values = listOf("$longPress", "$anim", "$anim", "$anim")
        keys.forEachIndexed { n, k -> Sys.su("settings put $k ${values[n]}") }
        return if (Sys.su("settings get ${keys[0]}") == "$longPress") "Profil diterapkan" else "Gagal (ROM menolak)"
    }

    fun restore(c: Context): String {
        if (!Sys.priv) return "Butuh root atau Shizuku"
        val p = c.getSharedPreferences("touch", Context.MODE_PRIVATE)
        if (!p.contains(keys[0])) return "Belum ada perubahan"
        keys.forEach {
            val v = p.getString(it, "null") ?: "null"
            Sys.su(if (v == "null" || v.isEmpty()) "settings delete $it" else "settings put $it $v")
        }
        p.edit().clear().apply()
        return "Pengaturan asli dikembalikan"
    }
}
