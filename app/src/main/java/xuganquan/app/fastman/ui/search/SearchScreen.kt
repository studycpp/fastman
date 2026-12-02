package xuganquan.app.fastman.ui.search

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import xuganquan.app.fastman.data.db.FavoriteEntity
import xuganquan.app.fastman.data.db.SiteEntity
import xuganquan.app.fastman.data.db.SubscriptionEntity
import xuganquan.app.fastman.ui.AppViewModel
import xuganquan.app.fastman.ui.SearchUiState
import xuganquan.app.fastman.ui.common.EmptyState
import xuganquan.app.fastman.ui.common.ErrorState
import xuganquan.app.fastman.ui.common.VideoRow
import xuganquan.app.fastman.ui.i18n.LocalStrings

@Composable
fun SearchScreen(
    vm: AppViewModel,
    state: SearchUiState,
    selectedSite: SiteEntity?,
    favorites: List<FavoriteEntity>,
    subscriptions: List<SubscriptionEntity>,
) {
    val strings = LocalStrings.current
    val favoriteKeys = favorites.map { it.videoKey }.toSet()
    val subscribedKeys = subscriptions.map { it.channelKey }.toSet()

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = vm::clearSearch) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = strings.clearSearch,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = strings.searchResultsFor(state.query),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = selectedSite?.name.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.loading) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(20.dp)
                        .padding(end = 8.dp),
                    strokeWidth = 2.dp,
                )
            }
        }

        when {
            state.loading && state.videos.isEmpty() -> {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = strings.loading,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }

            state.error != null && state.videos.isEmpty() -> {
                ErrorState(
                    message = state.error,
                    retryLabel = strings.retry,
                    onRetry = vm::submitSearch,
                )
            }

            state.videos.isEmpty() -> {
                EmptyState(title = strings.noSearchResults)
            }

            else -> {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(state.videos, key = { it.videoKey }) { video ->
                        val channelKey = video.channelKey
                        VideoRow(
                            video = video,
                            strings = strings,
                            isFavorite = video.videoKey in favoriteKeys,
                            onPlay = { vm.playNow(video) },
                            onToggleFavorite = { vm.toggleFavorite(video) },
                            onAddToQueue = { vm.addToQueue(video) },
                            siteLogo = selectedSite?.logo,
                            channelSubscribed = if (channelKey.isBlank()) {
                                null
                            } else {
                                channelKey in subscribedKeys
                            },
                            onToggleChannelSubscription = if (channelKey.isBlank()) {
                                null
                            } else {
                                ({ vm.toggleChannelSubscription(video) })
                            },
                        )
                    }
                    item { Spacer(Modifier.height(88.dp)) }
                }
            }
        }
    }
}
