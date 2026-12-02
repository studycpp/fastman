package xuganquan.app.fastman.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import xuganquan.app.fastman.data.db.FavoriteEntity
import xuganquan.app.fastman.data.db.SiteEntity
import xuganquan.app.fastman.ui.AppViewModel
import xuganquan.app.fastman.ui.ChannelViewState
import xuganquan.app.fastman.ui.common.EmptyState
import xuganquan.app.fastman.ui.common.LoadingState
import xuganquan.app.fastman.ui.common.SiteLogo
import xuganquan.app.fastman.ui.common.VideoRow
import xuganquan.app.fastman.ui.i18n.LocalStrings

/** 从订阅页进入的单频道页面，滚动到底部时分批加载更多视频。 */
@Composable
fun ChannelScreen(
    vm: AppViewModel,
    state: ChannelViewState,
    favorites: List<FavoriteEntity>,
    selectedSite: SiteEntity?,
) {
    val strings = LocalStrings.current
    val favoriteKeys = favorites.map { it.videoKey }.toSet()
    val listState = rememberLazyListState()

    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { lastVisible ->
                val current = vm.channelView.value
                if (current.active && current.hasMore && lastVisible >= current.visibleCount - 3) {
                    vm.loadMoreChannelVideos()
                }
            }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = vm::closeChannelView) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = strings.back,
                )
            }
            selectedSite?.let {
                SiteLogo(logo = it.logo, size = 20)
                Spacer(Modifier.width(6.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = state.channelName.ifBlank { state.channelKey },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${state.visibleVideos.size}/${state.videos.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = { vm.openChannel(state.channelKey, state.channelName) },
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = strings.refresh)
            }
        }

        when {
            state.loading && state.videos.isEmpty() -> LoadingState(strings.loading)

            state.videos.isEmpty() -> EmptyState(
                title = state.error ?: strings.emptyChannel,
                actionLabel = strings.retry,
                onAction = { vm.openChannel(state.channelKey, state.channelName) },
            )

            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
            ) {
                items(state.visibleVideos, key = { it.videoKey }) { video ->
                    VideoRow(
                        video = video,
                        strings = strings,
                        isFavorite = video.videoKey in favoriteKeys,
                        onPlay = { vm.playNow(video) },
                        onToggleFavorite = { vm.toggleFavorite(video) },
                        onAddToQueue = { vm.addToQueue(video) },
                        siteLogo = selectedSite?.logo,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    )
                }
                item(key = "channel-bottom") { Spacer(Modifier.height(88.dp)) }
            }
        }
    }
}
