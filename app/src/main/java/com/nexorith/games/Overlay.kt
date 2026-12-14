package com.nexorith.games

import android.app.*
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.*
import android.view.*
import android.widget.TextView

class Overlay : Service() {
    private var view: TextView? = null
    @Volatile private var alive = false
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (view != null) return START_NOT_STICKY
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("o", "Overlay", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "o").setSmallIcon(R.drawable.icon).setContentTitle("Overlay aktif").build())
        val wm = getSystemService(WindowManager::class.java)
        val v = TextView(this).apply { setTextColor(Color.CYAN); setBackgroundColor(0xAA000000.toInt()); textSize = 11f; setPadding(16, 8, 16, 8) }
        val p = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; y = 80 }
        var x = 0f; var y = 0f
        v.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_MOVE) {
                p.x += (e.rawX - x).toInt(); p.y += (e.rawY - y).toInt(); wm.updateViewLayout(v, p)
            }
            x = e.rawX; y = e.rawY; true
        }
        wm.addView(v, p)
        view = v
        alive = true
        Thread {
            while (alive) {
                val s = Sys.fps() + "\n" + Sys.stats(this)
                v.post { v.text = s }
                Thread.sleep(1500)
            }
        }.start()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        alive = false
        view?.let { getSystemService(WindowManager::class.java).removeView(it) }
        view = null
    }
}
