package com.example.pocket

import android.content.Intent
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import android.util.Log
import android.widget.Toast

class AudioService : MediaSessionService() {
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this).build()
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                Log.e("Pocket", "Background audio playback failed", error)
                PlaybackError.save(this@AudioService,
                    PlaybackError.describe("audio playback ${error.errorCodeName}", null, error))
                Toast.makeText(this@AudioService, "Không phát được âm thanh; hãy thử video khác", Toast.LENGTH_LONG).show()
                stopSelf()
            }
        })
        session = MediaSession.Builder(this, player).build()
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = session
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_PLAY) {
            val stream = intent.getStringExtra(EXTRA_STREAM) ?: return START_NOT_STICKY
            val title = intent.getStringExtra(EXTRA_TITLE) ?: "Đang phát"
            player.setMediaItem(MediaItem.Builder().setUri(stream).setMediaMetadata(
                androidx.media3.common.MediaMetadata.Builder().setTitle(title).build()).build())
            player.prepare()
            player.play()
        }
        return super.onStartCommand(intent, flags, startId)
    }
    override fun onDestroy() { session.release(); player.release(); super.onDestroy() }
    companion object { const val ACTION_PLAY = "com.example.pocket.PLAY"; const val EXTRA_STREAM = "stream"; const val EXTRA_TITLE = "title" }
}
