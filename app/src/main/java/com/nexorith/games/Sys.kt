package com.nexorith.games

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import java.io.File
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

object Sys {
    fun run(vararg cmd: String): String = try {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        var out = ""
        val t = Thread { out = runCatching { p.inputStream.bufferedReader().readText() }.getOrDefault("") }
        t.start()
        if (!p.waitFor(15, TimeUnit.SECONDS)) p.destroy()
        t.join(1000)
        out.trim()
    } catch (e: Exception) { "" }

    val root by lazy { run("su", "-c", "id").contains("uid=0") }
    fun shizuku() = runCatching {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)
    val priv get() = root || shizuku()

    // newProcess bersifat private di API 13, diakses lewat reflection
    private fun shz(c: String): String = try {
        val m = Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
        m.isAccessible = true
        val p = m.invoke(null, arrayOf("sh", "-c", "($c) 2>&1"), null, null) as Process
        val out = p.inputStream.bufferedReader().readText().trim()
        p.waitFor()
        out
    } catch (e: Exception) { "" }

    fun su(c: String) = if (root) run("su", "-c", c) else if (shizuku()) shz(c) else ""
    private fun read(path: String): String? =
        runCatching { File(path).readText().trim() }.getOrNull()
            ?: su("cat $path 2>/dev/null").ifEmpty { null }

    private var last: Pair<Long, Long>? = null
    private fun cpuLoad(): String {
        val v = read("/proc/stat")?.lineSequence()?.first()?.split(Regex("\\s+"))?.drop(1)?.take(8)?.map { it.toLong() } ?: return "N/A"
        val now = v.sum() to (v[3] + v[4])
        val old = last
        last = now
        if (old == null || now.first == old.first) return "..."
        return "${100 - 100 * (now.second - old.second) / (now.first - old.first)}%"
    }

    private fun cpuFreq(): String {
        val f = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull {
            read("/sys/devices/system/cpu/cpu$it/cpufreq/scaling_cur_freq")?.toLongOrNull()?.div(1000)
        }
        return if (f.isEmpty()) "N/A" else "${f.min()}-${f.max()} MHz"
    }

    private fun first(vararg paths: String) = paths.firstNotNullOfOrNull { read(it) } ?: "N/A"

    fun stats(c: Context): String {
        val m = ActivityManager.MemoryInfo()
        (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(m)
        val bat = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val temp = (bat?.getIntExtra("temperature", 0) ?: 0) / 10f
        return "CPU: ${cpuLoad()}  ${cpuFreq()}\n" +
            "GPU load: ${first("/sys/kernel/ged/hal/gpu_utilization", "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage")}\n" +
            "GPU freq: ${first("/sys/kernel/ged/hal/current_freqency", "/sys/class/kgsl/kgsl-3d0/gpuclk")}\n" +
            "RAM: ${(m.totalMem - m.availMem) / 1048576}/${m.totalMem / 1048576} MB\n" +
            "Suhu baterai: $temp°C" + if (temp >= 43) "  ⚠ PANAS" else ""
    }

    fun thermals() = su("for z in /sys/class/thermal/thermal_zone*; do echo \"\$(cat \$z/type) \$(cat \$z/temp)\"; done 2>/dev/null | grep -iE 'cpu|gpu|soc'")

    fun governors() = read("/sys/devices/system/cpu/cpu0/cpufreq/scaling_available_governors")?.split(" ") ?: emptyList()

    fun setMode(mode: Int): String {
        if (!root) return "Butuh root"
        val want = listOf(listOf("powersave"), listOf("schedutil", "sugov_ext", "walt", "interactive"), listOf("performance"))[mode]
        val g = want.firstOrNull { it in governors() } ?: return "Governor tidak didukung"
        su("for f in /sys/devices/system/cpu/cpufreq/policy*/scaling_governor; do echo $g > \$f; done")
        val now = read("/sys/devices/system/cpu/cpu0/cpufreq/scaling_governor")
        return if (now == g) "Governor: $g" else "Gagal menerapkan $g"
    }

    // FPS layer game via SurfaceFlinger (root, eksperimental)
    fun fps(): String {
        if (!priv) return "FPS: butuh root/Shizuku"
        val layers = Regex("SurfaceView\\[[^\\n]*?\\(BLAST\\)#\\d+").findAll(su("dumpsys SurfaceFlinger --list")).map { it.value }
        for (l in layers) {
            val t = su("dumpsys SurfaceFlinger --latency '${l.replace("'", "")}'").lines().drop(1)
                .mapNotNull { it.split("\t").getOrNull(1)?.toLongOrNull() }
                .filter { it > 0 && it < Long.MAX_VALUE }
            val d = t.zipWithNext { a, b -> b - a }.filter { it > 0 }.sorted()
            if (d.size > 10) return "FPS: %.0f | low: %.0f".format(1e9 / d.average(), 1e9 / d[(d.size - 1) * 99 / 100])
        }
        return "FPS: N/A"
    }

    fun ping(): String {
        val o = run("ping", "-c", "10", "-i", "0.3", "-W", "2", "1.1.1.1")
        val t = Regex("time=([\\d.]+)").findAll(o).map { it.groupValues[1].toDouble() }.toList()
        val loss = Regex("([\\d.]+)% packet loss").find(o)?.groupValues?.get(1) ?: "?"
        if (t.isEmpty()) return "Tidak ada balasan (loss $loss%)"
        val jitter = t.zipWithNext { a, b -> Math.abs(a - b) }.average().takeIf { !it.isNaN() } ?: 0.0
        return "Ping %.0f ms | Jitter %.1f ms | Loss %s%%".format(t.average(), jitter, loss)
    }
}
