package com.example.pocket

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.Rational
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var toolbar: LinearLayout
    private lateinit var address: EditText
    private val worker = Executors.newSingleThreadExecutor()
    private var busy = false
    private var customVideo: View? = null
    private var customCallback: WebChromeClient.CustomViewCallback? = null
    private lateinit var videoLayer: FrameLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.WHITE) }
        toolbar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(Color.rgb(22,22,22)) }
        address = EditText(this).apply {
            setSingleLine(true); setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY)
            hint = "Tìm kiếm hoặc nhập địa chỉ"; setText("youtube.com")
            setPadding(dp(8), 0, dp(8), 0)
            setOnEditorActionListener { _, _, _ -> openAddress(); true }
        }
        toolbar.addView(icon("‹", "Quay lại") { if (web.canGoBack()) web.goBack() })
        toolbar.addView(address, LinearLayout.LayoutParams(0, dp(48), 1f))
        toolbar.addView(icon("↗", "Đi tới") { openAddress() })
        toolbar.addView(icon("▣", "Cửa sổ nổi") { enterFloating() })
        toolbar.addView(icon("♫", "Chỉ nghe tiếng") { startAudio() })
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = true
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) { address.setText(url) }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                    customVideo = view; customCallback = callback
                    videoLayer.addView(view, FrameLayout.LayoutParams(-1, -1))
                    videoLayer.visibility = View.VISIBLE
                    web.visibility = View.GONE
                    toolbar.visibility = View.GONE
                }
                override fun onHideCustomView() { hideCustomVideo() }
            }
        }
        videoLayer = FrameLayout(this).apply { setBackgroundColor(Color.BLACK); visibility = View.GONE }
        root.addView(toolbar)
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(videoLayer, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        web.loadUrl("https://m.youtube.com/")
    }
    private fun icon(glyph: String, label: String, action: () -> Unit): View = TextView(this).apply {
        text = glyph; textSize = 23f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        contentDescription = label; setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
    }
    private fun openAddress() {
        val raw = address.text.toString().trim()
        val url = when {
            raw.startsWith("https://") || raw.startsWith("http://") -> raw
            raw.contains(".") && !raw.contains(" ") -> "https://$raw"
            else -> "https://www.google.com/search?q=" + android.net.Uri.encode(raw)
        }
        web.loadUrl(url)
    }
    private fun enterFloating() {
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
        }
    }
    private fun startAudio() {
        if (busy) return
        // YouTube is a single-page site; ask the page for its current URL instead of WebView.url.
        web.evaluateJavascript("location.href") { json ->
            val current = try { org.json.JSONTokener(json).nextValue() as String } catch (_: Exception) { "" }
            if (!current.startsWith("https://www.youtube.com/watch") &&
                !current.startsWith("https://m.youtube.com/watch") &&
                !current.startsWith("https://youtube.com/watch") &&
                !current.contains("youtube.com/shorts/")) {
                Toast.makeText(this, "Hãy mở một video trước", Toast.LENGTH_SHORT).show(); return@evaluateJavascript
            }
            busy = true
            Toast.makeText(this, "Đang mở âm thanh…", Toast.LENGTH_SHORT).show()
            worker.execute {
                try {
                    val (stream, title) = StreamResolver.resolve(current)
                    runOnUiThread {
                        val intent = Intent(this, AudioService::class.java).apply {
                            action = AudioService.ACTION_PLAY
                            putExtra(AudioService.EXTRA_STREAM, stream)
                            putExtra(AudioService.EXTRA_TITLE, title)
                        }
                        startForegroundService(intent)
                        web.evaluateJavascript("document.querySelector('video')?.pause()", null)
                        busy = false
                        moveTaskToBack(true)
                    }
                } catch (_: Exception) {
                    runOnUiThread { busy = false; Toast.makeText(this, "Không mở được âm thanh của video này", Toast.LENGTH_LONG).show() }
                }
            }
        }
    }
    private fun hideCustomVideo() {
        customVideo?.let { (it.parent as? ViewGroup)?.removeView(it) }
        customVideo = null; customCallback?.onCustomViewHidden(); customCallback = null
        videoLayer.visibility = View.GONE; web.visibility = View.VISIBLE; toolbar.visibility = View.VISIBLE
    }
    override fun onPictureInPictureModeChanged(inPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(inPictureInPictureMode, newConfig)
        toolbar.visibility = if (inPictureInPictureMode) View.GONE else if (customVideo == null) View.VISIBLE else View.GONE
    }
    @Deprecated("Back compatibility")
    override fun onBackPressed() {
        when { customVideo != null -> hideCustomVideo(); web.canGoBack() -> web.goBack(); else -> super.onBackPressed() }
    }
    override fun onDestroy() { web.destroy(); worker.shutdownNow(); super.onDestroy() }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
}
