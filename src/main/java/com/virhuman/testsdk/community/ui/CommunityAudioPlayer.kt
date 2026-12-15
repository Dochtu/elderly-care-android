package com.virhuman.testsdk.community.ui

import android.media.MediaPlayer
import android.util.Log

/**
 * 社区语音动态播放器：
 * 实例级生命周期绑定控制器（取代原 FeaturesFragment 中的 static MediaPlayer + static ImageButton），
 * 彻底消除静态持有 View 引发的 Fragment / Activity 内存泄漏。
 */
class CommunityAudioPlayer(
    private val onPlayingPostChanged: (Int?) -> Unit
) {
    private var mediaPlayer: MediaPlayer? = null
    private var activePostId: Int? = null

    fun toggle(postId: Int, audioUrl: String) {
        if (activePostId == postId && mediaPlayer != null) {
            stop()
            return
        }
        stop()
        val player = MediaPlayer()
        mediaPlayer = player
        activePostId = postId
        try {
            player.setDataSource(audioUrl)
            player.setOnPreparedListener { mp ->
                mp.start()
                onPlayingPostChanged(postId)
            }
            player.setOnCompletionListener {
                stop()
            }
            player.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "Audio playback error: what=$what, extra=$extra")
                stop()
                true
            }
            player.prepareAsync()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start audio playback", e)
            stop()
        }
    }

    fun stop() {
        val hadActive = activePostId != null
        activePostId = null
        mediaPlayer?.let { player ->
            runCatching {
                if (player.isPlaying) {
                    player.stop()
                }
            }
            runCatching { player.release() }
        }
        mediaPlayer = null
        if (hadActive) {
            onPlayingPostChanged(null)
        }
    }

    companion object {
        private const val TAG = "CommunityAudioPlayer"
    }
}
