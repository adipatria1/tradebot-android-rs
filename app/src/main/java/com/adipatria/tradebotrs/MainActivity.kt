package com.adipatria.tradebotrs

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : AppCompatActivity() {
    companion object {
        private const val PREFS_NAME = "tradebot_rs_prefs"
        private const val KEY_CONN_MODE = "conn_mode"
        private const val KEY_REMOTE_URL = "remote_url"
        private const val LOCAL_URL = "http://127.0.0.1:5000/"
    }

    private lateinit var webView: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestNotifPermissionIfNeeded()

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                    return false
                }
            }
            addJavascriptInterface(AndroidJsBridge(), "AndroidBridge")
        }
        setContentView(webView)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        val svcIntent = Intent(this, RustBotService::class.java)
        ContextCompat.startForegroundService(this, svcIntent)

        loadActiveServer()
    }

    private fun requestNotifPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }
    }

    private fun getConnMode(): String {
        return getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CONN_MODE, "local") ?: "local"
    }

    private fun getRemoteUrl(): String {
        return getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_REMOTE_URL, "") ?: ""
    }

    private fun loadActiveServer() {
        val mode = getConnMode()
        val remote = getRemoteUrl().trim()
        if (mode == "remote" && remote.isNotEmpty()) {
            val target = if (remote.endsWith("/")) remote else "$remote/"
            webView.loadUrl(target)
            return
        }
        Thread {
            for (i in 0 until 40) {
                try {
                    val conn = (URL("${LOCAL_URL}api/status").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 500
                        readTimeout = 500
                    }
                    if (conn.responseCode == 200) {
                        conn.disconnect()
                        runOnUiThread { webView.loadUrl(LOCAL_URL) }
                        return@Thread
                    }
                    conn.disconnect()
                } catch (_: Exception) {}
                try {
                    Thread.sleep(200)
                } catch (_: InterruptedException) {
                    return@Thread
                }
            }
            runOnUiThread { webView.loadUrl(LOCAL_URL) }
        }.start()
    }

    private fun showServerConfigDialog() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val curMode = prefs.getString(KEY_CONN_MODE, "local") ?: "local"
        val curUrl = prefs.getString(KEY_REMOTE_URL, "") ?: ""

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        val rg = RadioGroup(this)
        val rbLocal = RadioButton(this).apply { text = "Server Lokal HP (Rust Engine)"; id = 1001 }
        val rbRemote = RadioButton(this).apply { text = "Remote Server (PC / VPS)"; id = 1002 }
        rg.addView(rbLocal)
        rg.addView(rbRemote)
        rg.check(if (curMode == "remote") rbRemote.id else rbLocal.id)

        val urlInput = EditText(this).apply {
            hint = "http://192.168.1.10:5000 atau https://..."
            setText(curUrl)
        }
        root.addView(rg)
        root.addView(urlInput)

        AlertDialog.Builder(this)
            .setTitle("Mode Koneksi Server")
            .setView(root)
            .setPositiveButton("Simpan") { _, _ ->
                val isRemote = rg.checkedRadioButtonId == rbRemote.id
                val rawUrl = urlInput.text.toString().trim()
                if (isRemote && !(rawUrl.startsWith("http://") || rawUrl.startsWith("https://"))) {
                    Toast.makeText(this, "URL Remote harus diawali http:// atau https://", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                prefs.edit()
                    .putString(KEY_CONN_MODE, if (isRemote) "remote" else "local")
                    .putString(KEY_REMOTE_URL, rawUrl)
                    .apply()
                loadActiveServer()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun saveLogToDownloads(text: String) {
        val fileName = "tradebot_rs_log_${System.currentTimeMillis()}.txt"
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri: Uri? = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                }
            } else {
                val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                dl.mkdirs()
                File(dl, fileName).writeText(text)
            }
            runOnUiThread {
                Toast.makeText(this, "Log tersimpan di Downloads/$fileName", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            runOnUiThread {
                Toast.makeText(this, "Gagal simpan log: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    inner class AndroidJsBridge {
        @JavascriptInterface
        fun getConnectionMode(): String = getConnMode()

        @JavascriptInterface
        fun getRemoteServerUrl(): String = getRemoteUrl()

        @JavascriptInterface
        fun openServerConfigDialog() {
            runOnUiThread { showServerConfigDialog() }
        }

        @JavascriptInterface
        fun onThemeChanged(theme: String) {
            // Reserved for status/nav bar sync
        }

        @JavascriptInterface
        fun saveLogFile(text: String) {
            saveLogToDownloads(text)
        }

        @JavascriptInterface
        fun updateStatus(jsonStr: String) {
            try {
                val obj = JSONObject(jsonStr)
                val st = obj.optString("status", "STOPPED")
                val env = obj.optString("trading_env", "demo").uppercase()
                val acc = obj.optJSONObject("account")
                val pnlStr = acc?.optString("session_pnl_str", "$0.00") ?: "$0.00"
                val upnlStr = acc?.optString("upnl_str", "$0.00") ?: "$0.00"
                val intent = Intent(this@MainActivity, RustBotService::class.java).apply {
                    action = RustBotService.ACTION_UPDATE_STATUS
                    putExtra(RustBotService.EXTRA_TITLE, "TradeBot Rust [$env · $st]")
                    putExtra(RustBotService.EXTRA_TEXT, "Sesi: $pnlStr | uPnL: $upnlStr")
                }
                startService(intent)
            } catch (_: Exception) {}
        }
    }
}
