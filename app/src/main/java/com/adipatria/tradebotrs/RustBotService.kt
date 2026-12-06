package com.adipatria.tradebotrs

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import java.io.File
import java.io.FileOutputStream

class RustBotService : Service() {
    companion object {
        const val CHANNEL_ID = "tradebot_rust_engine"
        const val NOTIF_ID = 1001
        const val ACTION_UPDATE_STATUS = "com.adipatria.tradebotrs.UPDATE_STATUS"
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"

        @Volatile
        var isEngineRunning: Boolean = false
            private set
    }

    private var rustProc: Process? = null
    private var watchThread: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val notif = buildNotification("TradeBot Rust", "Memulai engine Rust lokal di port 5000...")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        acquireWakeLock()
        startRustEngine()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_UPDATE_STATUS) {
            val title = intent.getStringExtra(EXTRA_TITLE) ?: "TradeBot Rust"
            val text = intent.getStringExtra(EXTRA_TEXT) ?: "Berjalan di port 5000"
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID, buildNotification(title, text))
        } else if (rustProc == null || !isProcessAlive(rustProc)) {
            startRustEngine()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isEngineRunning = false
        rustProc?.destroy()
        rustProc = null
        watchThread?.interrupt()
        watchThread = null
        try {
            wakeLock?.takeIf { it.isHeld }?.release()
        } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TradeBotRs::EngineWakeLock").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {}
    }

    private fun startRustEngine() {
        if (isProcessAlive(rustProc)) return
        isEngineRunning = true
        watchThread = Thread {
            try {
                val assetsDir = extractAssetsTree()
                val binPath = File(applicationInfo.nativeLibraryDir, "libvstep_rs.so")
                if (!binPath.exists()) {
                    updateNotif("TradeBot Error", "Binary libvstep_rs.so tidak ditemukan.")
                    isEngineRunning = false
                    return@Thread
                }

                while (!Thread.currentThread().isInterrupted && isEngineRunning) {
                    val pb = ProcessBuilder(binPath.absolutePath, "--port", "5000")
                    pb.directory(filesDir)
                    pb.redirectErrorStream(true)
                    val env = pb.environment()
                    env["TRADEBOT_DATA_DIR"] = filesDir.absolutePath
                    env["VSTEP_ASSETS_DIR"] = assetsDir.absolutePath
                    env["PORT"] = "5000"

                    val p = pb.start()
                    rustProc = p
                    // Drain stdout so child process never blocks on full pipe buffer
                    p.inputStream.bufferedReader().use { r ->
                        while (r.readLine() != null) { /* drain */ }
                    }
                    val code = p.waitFor()
                    if (!isEngineRunning || Thread.currentThread().isInterrupted) break
                    updateNotif("TradeBot Rust", "Engine restart otomatis (exit $code)...")
                    Thread.sleep(1500)
                }
            } catch (_: InterruptedException) {
            } catch (e: Exception) {
                updateNotif("TradeBot Error", e.message ?: "Gagal memulai engine Rust")
            }
        }.apply {
            name = "RustBotWatchdog"
            start()
        }
    }

    private fun extractAssetsTree(): File {
        val dstRoot = File(filesDir, "vstep_assets")
        val marker = File(dstRoot, ".app_version")
        val ver = try {
            val info = packageManager.getPackageInfo(packageName, 0)
            "${info.longVersionCode}_${info.lastUpdateTime}"
        } catch (_: Exception) {
            "1"
        }
        if (marker.exists() && marker.readText().trim() == ver && File(dstRoot, "templates/index.html").exists()) {
            return dstRoot
        }
        dstRoot.deleteRecursively()
        copyAssetFolder("vstep_assets", dstRoot)
        dstRoot.mkdirs()
        marker.writeText(ver)
        return dstRoot
    }

    private fun copyAssetFolder(assetPath: String, outDir: File) {
        val items = assets.list(assetPath) ?: return
        if (items.isEmpty()) {
            outDir.parentFile?.mkdirs()
            assets.open(assetPath).use { inp ->
                FileOutputStream(outDir).use { out -> inp.copyTo(out) }
            }
        } else {
            outDir.mkdirs()
            for (child in items) {
                copyAssetFolder("$assetPath/$child", File(outDir, child))
            }
        }
    }

    private fun isProcessAlive(p: Process?): Boolean {
        if (p == null) return false
        return try {
            p.exitValue()
            false
        } catch (_: IllegalThreadStateException) {
            true
        }
    }

    private fun updateNotif(title: String, text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification(title, text))
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "TradeBot Rust Engine", NotificationManager.IMPORTANCE_LOW)
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(title: String, text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pi = PendingIntent.getActivity(this, 0, openIntent, piFlags)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
    }
}
