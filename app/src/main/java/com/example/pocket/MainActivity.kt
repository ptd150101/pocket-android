package com.example.pocket

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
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
    private lateinit var nativeVideo: PlayerView
    private var videoPlayer: ExoPlayer? = null
    private var nativePlaying = false
    private var errorDialogVisible = false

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
        nativeVideo = PlayerView(this).apply { useController = false }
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
        if (busy) return
        currentVideo { url ->
            busy = true
            Toast.makeText(this, "Đang mở cửa sổ nổi…", Toast.LENGTH_SHORT).show()
            web.evaluateJavascript("document.querySelector('video')?.currentTime || 0") { seconds ->
                val position = (seconds.toDoubleOrNull() ?: 0.0).times(1000).toLong()
                worker.execute {
                    try {
                        val (stream, _) = StreamResolver.resolveVideo(url)
                        runOnUiThread { playFloating(stream, position) }
                    } catch (e: Exception) {
                        Log.e("Pocket", "PiP extraction failed for $url", e)
                        runOnUiThread { busy = false; showPlaybackError(e, "video", url) }
                    }
                }
            }
        }
    }
    private fun playFloating(stream: String, position: Long) {
        try {
            val player = ExoPlayer.Builder(this).build()
            player.addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    Log.e("Pocket", "PiP playback failed", error)
                    val details = PlaybackError.describe("video playback ${error.errorCodeName}", null, error)
                    PlaybackError.save(this@MainActivity, details)
                    if (!isInPictureInPictureMode) {
                        PlaybackError.take(this@MainActivity)
                        showPlaybackError(error, "video", null)
                    }
                    stopFloating()
                }
            })
            videoPlayer = player
            nativeVideo.player = player
            videoLayer.addView(nativeVideo, FrameLayout.LayoutParams(-1, -1))
            videoLayer.visibility = View.VISIBLE
            web.visibility = View.GONE
            toolbar.visibility = View.GONE
            nativePlaying = true
            player.setMediaItem(MediaItem.fromUri(stream))
            player.prepare()
            player.seekTo(position)
            player.play()
            if (!enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())) {
                stopFloating()
                Toast.makeText(this, "Thiết bị không hỗ trợ cửa sổ nổi", Toast.LENGTH_SHORT).show()
            } else {
                web.evaluateJavascript("document.querySelector('video')?.pause()", null)
            }
        } catch (e: Exception) {
            Log.e("Pocket", "PiP setup failed", e)
            stopFloating(); showPlaybackError(e, "video", null)
        } finally { busy = false }
    }
    private fun stopFloating() {
        nativePlaying = false
        nativeVideo.player = null
        videoPlayer?.release(); videoPlayer = null
        (nativeVideo.parent as? ViewGroup)?.removeView(nativeVideo)
        videoLayer.visibility = View.GONE
        web.visibility = View.VISIBLE
        toolbar.visibility = View.VISIBLE
    }
    private fun currentVideo(onFound: (String) -> Unit) {
        // YouTube changes pages without a WebView navigation; read the live page URL.
        web.evaluateJavascript("location.href") { json ->
            val current = try { org.json.JSONTokener(json).nextValue() as String } catch (_: Exception) { "" }
            val uri = android.net.Uri.parse(current)
            val host = uri.host?.lowercase()
            val isYoutube = host == "youtube.com" || host == "m.youtube.com" || host == "www.youtube.com"
            if (!isYoutube || !(uri.path == "/watch" && !uri.getQueryParameter("v").isNullOrEmpty()) &&
                !(uri.path?.startsWith("/shorts/") == true)) {
                Toast.makeText(this, "Hãy mở một video trước", Toast.LENGTH_SHORT).show()
            } else onFound(current)
        }
    }
    private fun showPlaybackError(error: Exception, mode: String, url: String?) {
        val reason = when {
            error.message?.contains("403") == true -> "Liên kết phát đã bị từ chối"
            error.message?.contains("429") == true -> "YouTube đang giới hạn truy cập"
            error is java.net.UnknownHostException -> "Kiểm tra kết nối Internet"
            else -> "Không mở được $mode của video này; hãy thử video khác"
        }
        showErrorDetails(reason, PlaybackError.describe(mode, url, error))
    }
    private fun showErrorDetails(reason: String, details: String) {
        if (errorDialogVisible || isFinishing || isDestroyed) return
        errorDialogVisible = true
        AlertDialog.Builder(this)
            .setMessage(reason)
            .setPositiveButton("Sao chép lỗi") { _, _ ->
                (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("Pocket error", details))
                Toast.makeText(this, "Đã sao chép", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Đóng", null)
            .setOnDismissListener { errorDialogVisible = false }
            .show()
    }
    override fun onResume() {
        super.onResume()
        PlaybackError.take(this)?.let { showErrorDetails("Không phát được âm thanh", it) }
    }
    private fun startAudio() {
        if (busy) return
        currentVideo { current ->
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
                } catch (e: Exception) {
                    Log.e("Pocket", "Audio extraction failed for $current", e)
                    runOnUiThread { busy = false; showPlaybackError(e, "âm thanh", current) }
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
        if (!inPictureInPictureMode && nativePlaying) {
            val position = videoPlayer?.currentPosition ?: 0L
            stopFloating()
            web.evaluateJavascript("(function(){var v=document.querySelector('video');if(v){v.currentTime=${position / 1000.0};v.play().catch(()=>{});}})()", null)
        } else if (!nativePlaying) {
            toolbar.visibility = if (inPictureInPictureMode) View.GONE else if (customVideo == null) View.VISIBLE else View.GONE
        }
    }
    @Deprecated("Back compatibility")
    override fun onBackPressed() {
        when { customVideo != null -> hideCustomVideo(); web.canGoBack() -> web.goBack(); else -> super.onBackPressed() }
    }
    override fun onDestroy() { if (nativePlaying) stopFloating(); web.destroy(); worker.shutdownNow(); super.onDestroy() }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
}
