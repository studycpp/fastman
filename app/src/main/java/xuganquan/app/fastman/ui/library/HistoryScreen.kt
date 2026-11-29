package xuganquan.app.fastman.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import xuganquan.app.fastman.data.db.HistoryEntity
import xuganquan.app.fastman.data.model.SiteKind
import xuganquan.app.fastman.data.model.toVideo
import xuganquan.app.fastman.ui.AppViewModel
import xuganquan.app.fastman.ui.common.BackupActions
import xuganquan.app.fastman.ui.common.EmptyState
import xuganquan.app.fastman.ui.common.VideoRow
import xuganquan.app.fastman.ui.i18n.LocalStrings

@Composable
fun HistoryScreen(
    vm: AppViewModel,
    history: List<HistoryEntity>,
    allFavorites: List<FavoriteEntity>,
) {
    val strings = LocalStrings.current
    val favoriteKeys = allFavorites.map { it.videoKey }.toSet()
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
                    text = strings.history,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = history.size.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (history.isNotEmpty()) {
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
            exportFileName = "fastman-history.json",
            onExport = { vm.exportBackup(BackupKind.HISTORY, it) },
            onImport = { vm.importBackup(BackupKind.HISTORY, it) },
            modifier = Modifier.padding(horizontal = 8.dp),
        )

        if (history.isEmpty()) {
            EmptyState(title = strings.emptyHistory)
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(history, key = { it.videoKey }) { item ->
                    val video = item.toVideo()
                    VideoRow(
                        video = video,
                        strings = strings,
                        isFavorite = item.videoKey in favoriteKeys,
                        onPlay = { vm.playNow(video) },
                        onToggleFavorite = { vm.toggleFavorite(video) },
                        onAddToQueue = { vm.addToQueue(video) },
                        siteLogo = SiteKind.fromId(item.siteId)?.logo,
                        extraActions = {
                            IconButton(
                                onClick = { vm.removeHistory(item) },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.Close,
                                    contentDescription = strings.delete,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                    )
                }
                item { Spacer(Modifier.height(88.dp)) }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(strings.clearHistory) },
            text = { Text(strings.clearConfirm) },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.clearHistory()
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
