package xuganquan.app.fastman.ui.player

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import xuganquan.app.fastman.data.model.SiteKind
import xuganquan.app.fastman.ui.AppViewModel
import xuganquan.app.fastman.ui.PlayerUiState
import xuganquan.app.fastman.ui.common.Thumbnail
import xuganquan.app.fastman.ui.common.formatDuration
import xuganquan.app.fastman.ui.i18n.LocalStrings

@Composable
fun PlayerScreen(
    vm: AppViewModel,
    state: PlayerUiState,
    fullscreen: Boolean,
) {
    if (fullscreen) {
        FullscreenPlayer(vm, state)
    } else {
        InlinePlayer(vm, state)
    }
}

@Composable
private fun InlinePlayer(vm: AppViewModel, state: PlayerUiState) {
    val strings = LocalStrings.current
    val video = state.video ?: return
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = vm::closePlayer) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = strings.back,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(
                        SiteKind.fromId(video.siteId)?.displayName,
                        video.channelName.takeIf { it.isNotBlank() },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            PlayerSurface(vm, state, Modifier.fillMaxSize())
            if (state.streamLoading || state.buffering) {
                CircularProgressIndicator(color = Color.White)
            }
        }

        if (state.streamLoading) {
            Text(
                text = strings.streamLoading,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
            )
        }

        SeekBar(vm, state)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = vm::seekBackward) {
                Icon(
                    Icons.Rounded.Replay10,
                    contentDescription = strings.seekStep,
                )
            }
            Spacer(Modifier.width(28.dp))
            IconButton(onClick = vm::seekForward) {
                Icon(
                    Icons.Rounded.Forward10,
                    contentDescription = strings.seekStep,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { vm.toggleFavorite(video) }) {
                Icon(
                    imageVector = if (state.isFavorite) Icons.Filled.Favorite
                    else Icons.Outlined.FavoriteBorder,
                    contentDescription = if (state.isFavorite) strings.unfavorite else strings.favorite,
                    tint = if (state.isFavorite) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = vm::stopPlayback) {
                Icon(Icons.Rounded.Stop, contentDescription = strings.stop)
            }
            FilledIconButton(
                onClick = vm::togglePlayPause,
                modifier = Modifier.size(58.dp),
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = strings.play,
                    modifier = Modifier.size(30.dp),
                )
            }
            IconButton(onClick = vm::next) {
                Icon(Icons.Rounded.SkipNext, contentDescription = strings.next)
            }
            IconButton(onClick = vm::toggleFullscreen) {
                Icon(Icons.Rounded.Fullscreen, contentDescription = strings.fullscreen)
            }
        }

        if (state.error != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        text = state.error,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(video.pageUrl)),
                                )
                            }
                        },
                    ) {
                        Text(strings.openInBrowser)
                    }
                }
            }
        }

        Spacer(Modifier.height(80.dp))
    }
}

@Composable
private fun SeekBar(vm: AppViewModel, state: PlayerUiState) {
    val durationMs = maxOf(
        state.durationMs,
        (state.video?.durationSeconds ?: 0L) * 1000L,
        1L,
    )
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(state.video?.videoKey) {
        dragging = false
        dragValue = 0f
    }

    val position = if (dragging) {
        dragValue
    } else {
        state.positionMs.coerceIn(0L, durationMs).toFloat()
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = formatDuration((position / 1000L).toLong()),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = position,
            onValueChange = {
                dragging = true
                dragValue = it
            },
            onValueChangeFinished = {
                vm.seekTo(dragValue.toLong())
                dragging = false
            },
            valueRange = 0f..durationMs.toFloat(),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
        )
        Text(
            text = formatDuration(durationMs / 1000L),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PlayerSurface(
    vm: AppViewModel,
    state: PlayerUiState,
    modifier: Modifier = Modifier,
) {
    val player = vm.exoPlayer
    if (player != null) {
        AndroidView(
            factory = { context ->
                PlayerView(context).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    this.player = player
                }
            },
            update = { view -> view.player = player },
            onRelease = { view -> view.player = null },
            modifier = modifier,
        )
    } else {
        Thumbnail(
            url = state.video?.thumbnailUrl.orEmpty(),
            durationSeconds = 0L,
            modifier = modifier,
        )
    }
}

@Composable
private fun FullscreenPlayer(vm: AppViewModel, state: PlayerUiState) {
    val strings = LocalStrings.current
    val video = state.video ?: return
    val activity = LocalContext.current as? Activity
    val context = LocalContext.current

    DisposableEffect(Unit) {
        val previous = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        onDispose {
            activity?.requestedOrientation =
                previous ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    BackHandler { vm.exitFullscreen() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        PlayerSurface(vm, state, Modifier.fillMaxSize())
        if (state.streamLoading || state.buffering) {
            CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = vm::exitFullscreen) {
                Icon(
                    Icons.Rounded.FullscreenExit,
                    contentDescription = strings.exitFullscreen,
                    tint = Color.White,
                )
            }
            Text(
                text = video.title,
                color = Color.White,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = formatDuration(
                    maxOf(state.durationMs, video.durationSeconds * 1000L) / 1000L,
                ),
                color = Color.White.copy(alpha = 0.8f),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(bottom = 8.dp),
        ) {
            FullscreenSeekBar(vm, state)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { vm.toggleFavorite(video) }) {
                    Icon(
                        imageVector = if (state.isFavorite) Icons.Filled.Favorite
                        else Icons.Outlined.FavoriteBorder,
                        contentDescription = if (state.isFavorite) strings.unfavorite else strings.favorite,
                        tint = if (state.isFavorite) MaterialTheme.colorScheme.primary
                        else Color.White,
                    )
                }
                IconButton(onClick = vm::stopPlayback) {
                    Icon(Icons.Rounded.Stop, contentDescription = strings.stop, tint = Color.White)
                }
                FilledIconButton(onClick = vm::togglePlayPause, modifier = Modifier.size(54.dp)) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = strings.play,
                        modifier = Modifier.size(28.dp),
                    )
                }
                IconButton(onClick = vm::next) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = strings.next, tint = Color.White)
                }
                IconButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(video.pageUrl)),
                            )
                        }
                    },
                ) {
                    Text(
                        text = strings.openInBrowser,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }

            if (state.error != null) {
                Text(
                    text = state.error,
                    color = Color(0xFFFFB4AB),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun FullscreenSeekBar(vm: AppViewModel, state: PlayerUiState) {
    val durationMs = maxOf(
        state.durationMs,
        (state.video?.durationSeconds ?: 0L) * 1000L,
        1L,
    )
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }

    val position = if (dragging) {
        dragValue
    } else {
        state.positionMs.coerceIn(0L, durationMs).toFloat()
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = formatDuration((position / 1000L).toLong()),
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
        )
        Spacer(Modifier.width(8.dp))
        Slider(
            value = position,
            onValueChange = {
                dragging = true
                dragValue = it
            },
            onValueChangeFinished = {
                vm.seekTo(dragValue.toLong())
                dragging = false
            },
            valueRange = 0f..durationMs.toFloat(),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = formatDuration(durationMs / 1000L),
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}
