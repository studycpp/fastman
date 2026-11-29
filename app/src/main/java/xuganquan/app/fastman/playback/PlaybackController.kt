package xuganquan.app.fastman.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import xuganquan.app.fastman.data.model.StreamInfo
import xuganquan.app.fastman.data.remote.HttpClient

data class PlaybackSnapshot(
    val isPlaying: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val ended: Boolean = false,
    val error: String? = null,
)

/** 封装 ExoPlayer：支持 HLS / 渐进式 MP4、请求头与进度轮询。 */
class PlaybackController(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var player: ExoPlayer? = null
    private var ticker: Job? = null

    private val _snapshot = MutableStateFlow(PlaybackSnapshot())
    val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()

    val currentPlayer: ExoPlayer?
        get() = player

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            _snapshot.update {
                it.copy(
                    buffering = playbackState == Player.STATE_BUFFERING,
                    ended = playbackState == Player.STATE_ENDED,
                    isPlaying = playbackState == Player.STATE_READY && it.isPlaying,
                )
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _snapshot.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onPlayerError(error: PlaybackException) {
            _snapshot.update {
                it.copy(
                    isPlaying = false,
                    buffering = false,
                    error = error.cause?.message ?: error.message ?: "播放失败",
                )
            }
        }
    }

    fun play(stream: StreamInfo, startPositionMs: Long = 0L) {
        releasePlayer()

        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(HttpClient.MOBILE_UA)
            .setAllowCrossProtocolRedirects(true)
            .apply {
                if (stream.headers.isNotEmpty()) {
                    setDefaultRequestProperties(stream.headers)
                }
            }

        val mediaSource = if (stream.isHls) {
            HlsMediaSource.Factory(dataSourceFactory)
                .createMediaSource(MediaItem.fromUri(stream.url))
        } else {
            ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(MediaItem.fromUri(stream.url))
        }

        val exoPlayer = ExoPlayer.Builder(context).build().apply {
            setMediaSource(mediaSource)
            prepare()
            if (startPositionMs > 0L) seekTo(startPositionMs)
            playWhenReady = true
            addListener(listener)
        }
        player = exoPlayer
        _snapshot.value = PlaybackSnapshot(buffering = true)
        startTicker(exoPlayer)
    }

    fun togglePlayPause() {
        val exo = player ?: return
        if (exo.isPlaying) exo.pause() else exo.play()
    }

    fun pause() {
        player?.pause()
    }

    fun stop() {
        player?.pause()
        player?.seekTo(0L)
        _snapshot.update { it.copy(isPlaying = false, positionMs = 0L) }
    }

    fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs.coerceAtLeast(0L))
        _snapshot.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun seekBy(deltaMs: Long) {
        val exo = player ?: return
        val target = (exo.currentPosition + deltaMs).coerceIn(0L, exo.duration.coerceAtLeast(0L))
        exo.seekTo(target)
    }

    fun release() {
        releasePlayer()
        _snapshot.value = PlaybackSnapshot()
    }

    private fun startTicker(exoPlayer: ExoPlayer) {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                if (player === exoPlayer) {
                    val duration = exoPlayer.duration.takeIf { it > 0L }
                    _snapshot.update {
                        it.copy(
                            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                            durationMs = duration ?: it.durationMs,
                        )
                    }
                }
                delay(400L)
            }
        }
    }

    private fun releasePlayer() {
        ticker?.cancel()
        ticker = null
        player?.let { exo ->
            exo.removeListener(listener)
            exo.release()
        }
        player = null
    }
}
