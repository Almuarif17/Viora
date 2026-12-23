package com.snapvault.app

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

class PlayerActivity : ComponentActivity() {
    private var player: ExoPlayer? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.data ?: run { finish(); return }
        player = ExoPlayer.Builder(this).build().also { p ->
            setContentView(PlayerView(this).apply { player = p })
            p.setMediaItem(androidx.media3.common.MediaItem.fromUri(uri)); p.prepare(); p.playWhenReady = true
        }
    }
    override fun onDestroy() { player?.release(); player = null; super.onDestroy() }
}
