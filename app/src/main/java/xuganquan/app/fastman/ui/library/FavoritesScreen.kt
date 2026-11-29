package xuganquan.app.fastman.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import xuganquan.app.fastman.data.backup.BackupKind
import xuganquan.app.fastman.data.db.FavoriteEntity
import xuganquan.app.fastman.data.db.SiteEntity
import xuganquan.app.fastman.data.model.toVideo
import xuganquan.app.fastman.ui.AppViewModel
import xuganquan.app.fastman.ui.common.BackupActions
import xuganquan.app.fastman.ui.common.EmptyState
import xuganquan.app.fastman.ui.common.VideoRow
import xuganquan.app.fastman.ui.i18n.LocalStrings

@Composable
fun FavoritesScreen(
    vm: AppViewModel,
    favorites: List<FavoriteEntity>,
    selectedSite: SiteEntity?,
) {
    val strings = LocalStrings.current
    var confirmClear by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = strings.favorites,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "${selectedSite?.name.orEmpty()} · ${favorites.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (favorites.isNotEmpty()) {
                TextButton(onClick = { confirmClear = true }) {
                    Icon(
                        Icons.Rounded.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 4.dp),
                    )
                    Text(strings.clear)
                }
            }
        }

        BackupActions(
            exportFileName = "fastman-favorites.json",
            onExport = { vm.exportBackup(BackupKind.FAVORITES, it) },
            onImport = { vm.importBackup(BackupKind.FAVORITES, it) },
            modifier = Modifier.padding(horizontal = 8.dp),
        )

        if (favorites.isEmpty()) {
            EmptyState(title = strings.emptyFavorites)
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(favorites, key = { it.videoKey }) { item ->
                    val video = item.toVideo()
                    VideoRow(
                        video = video,
                        strings = strings,
                        isFavorite = true,
                        onPlay = { vm.playNow(video) },
                        onToggleFavorite = { vm.toggleFavorite(video) },
                        onAddToQueue = { vm.addToQueue(video) },
                        siteLogo = selectedSite?.logo,
                    )
                }
                item { Spacer(Modifier.height(88.dp)) }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(strings.clearFavorites) },
            text = { Text(strings.clearConfirm) },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.clearFavorites()
                        confirmClear = false
                    },
                ) { Text(strings.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(strings.cancel) }
            },
        )
    }
}
