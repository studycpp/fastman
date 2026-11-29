package xuganquan.app.fastman.ui.home

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import xuganquan.app.fastman.data.db.FavoriteEntity
import xuganquan.app.fastman.data.db.SiteEntity
import xuganquan.app.fastman.data.db.SubscriptionEntity
import xuganquan.app.fastman.ui.AppViewModel
import xuganquan.app.fastman.ui.HomeUiState
import xuganquan.app.fastman.ui.MainTab
import xuganquan.app.fastman.ui.PreviewState
import xuganquan.app.fastman.ui.common.EmptyState
import xuganquan.app.fastman.ui.common.ErrorState
import xuganquan.app.fastman.ui.common.LoadingState
import xuganquan.app.fastman.ui.common.SiteLogo
import xuganquan.app.fastman.ui.common.VideoRow
import xuganquan.app.fastman.ui.i18n.LocalStrings

@Composable
fun HomeScreen(
    vm: AppViewModel,
    home: HomeUiState,
    selectedSite: SiteEntity?,
    subscriptions: List<SubscriptionEntity>,
    favorites: List<FavoriteEntity>,
    preview: PreviewState,
    previewEnabled: Boolean,
) {
    val strings = LocalStrings.current
    val favoriteKeys = favorites.map { it.videoKey }.toSet()
    val firstVideo = home.feeds.firstOrNull { it.videos.isNotEmpty() }?.videos?.firstOrNull()

    LaunchedEffect(home.siteId) { vm.ensureHomeLoaded() }
    LaunchedEffect(firstVideo?.videoKey, previewEnabled) {
        if (previewEnabled) vm.requestPreview(firstVideo) else vm.stopPreview()
    }
    DisposableEffect(Unit) {
        onDispose { vm.stopPreview() }
    }

    when {
        home.loading && home.feeds.isEmpty() -> {
            LoadingState(strings.loading)
        }

        subscriptions.isEmpty() -> {
            EmptyState(
                title = strings.emptyHome,
                hint = strings.addSubscriptionDesc,
                actionLabel = strings.goSubscribe,
                onAction = { vm.selectTab(MainTab.SUBSCRIPTIONS) },
            )
        }

        home.feeds.isEmpty() && home.error != null -> {
            ErrorState(
                message = home.error,
                retryLabel = strings.retry,
                onRetry = { vm.refreshHome(force = true) },
            )
        }

        else -> {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                item(key = "home-header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        selectedSite?.let {
                            SiteLogo(logo = it.logo, size = 22)
                            Spacer(Modifier.width(6.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = strings.home,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = strings.channelCountFor(subscriptions.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { vm.refreshHome(force = true) }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = strings.refresh)
                        }
                    }
                    if (home.loading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }

                home.feeds.forEach { feed ->
                    item(key = "channel-${feed.channelKey}") {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = feed.channelName.ifBlank { feed.channelKey },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (feed.videos.isEmpty()) {
                        item(key = "empty-${feed.channelKey}") {
                            Text(
                                text = feed.error ?: strings.emptyHome,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            )
                        }
                    } else {
                        items(feed.videos, key = { it.videoKey }) { video ->
                            val previewPlayer = preview.player.takeIf {
                                preview.videoKey == video.videoKey && previewEnabled
                            }
                            VideoRow(
                                video = video,
                                strings = strings,
                                isFavorite = video.videoKey in favoriteKeys,
                                onPlay = { vm.playNow(video) },
                                onToggleFavorite = { vm.toggleFavorite(video) },
                                onAddToQueue = { vm.addToQueue(video) },
                                previewPlayer = previewPlayer,
                                siteLogo = selectedSite?.logo,
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            )
                        }
                    }
                }

                item(key = "home-bottom") { Spacer(Modifier.height(88.dp)) }
            }
        }
    }
}
