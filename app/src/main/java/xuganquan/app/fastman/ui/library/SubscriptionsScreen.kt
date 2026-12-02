package xuganquan.app.fastman.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.Add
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import xuganquan.app.fastman.data.backup.BackupKind
import xuganquan.app.fastman.data.db.SiteEntity
import xuganquan.app.fastman.data.db.SubscriptionEntity
import xuganquan.app.fastman.ui.AppViewModel
import xuganquan.app.fastman.ui.common.BackupActions
import xuganquan.app.fastman.ui.common.EmptyState
import xuganquan.app.fastman.ui.common.SiteLogo
import xuganquan.app.fastman.ui.i18n.LocalStrings

@Composable
fun SubscriptionsScreen(
    vm: AppViewModel,
    subscriptions: List<SubscriptionEntity>,
    selectedSite: SiteEntity?,
) {
    val strings = LocalStrings.current
    var pendingDelete by remember { mutableStateOf<SubscriptionEntity?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = strings.subscriptions,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "${selectedSite?.name.orEmpty()} · ${strings.channelCountFor(subscriptions.size)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = vm::openAddSubscription) {
                Icon(Icons.Rounded.Add, contentDescription = strings.addSubscription)
            }
        }

        BackupActions(
            exportFileName = "fastman-subscriptions.json",
            onExport = { vm.exportBackup(BackupKind.SUBSCRIPTIONS, it) },
            onImport = { vm.importBackup(BackupKind.SUBSCRIPTIONS, it) },
            modifier = Modifier.padding(horizontal = 8.dp),
        )

        if (subscriptions.isEmpty()) {
            EmptyState(
                title = strings.emptySubscriptions,
                hint = strings.addSubscriptionDesc,
                actionLabel = strings.addSubscription,
                onAction = vm::openAddSubscription,
            )
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(subscriptions, key = { "${it.siteId}:${it.channelKey}" }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { vm.openChannel(item.channelKey, item.name) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (item.avatarUrl.isNotBlank()) {
                                AsyncImage(
                                    model = item.avatarUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                SiteLogo(logo = selectedSite?.logo.orEmpty(), size = 24)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = item.channelKey,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { pendingDelete = item }) {
                            Icon(
                                Icons.Outlined.Delete,
                                contentDescription = strings.deleteSubscription,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(88.dp)) }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(strings.deleteSubscription) },
            text = { Text(strings.deleteConfirm.format(target.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteSubscription(target)
                        pendingDelete = null
                    },
                ) { Text(strings.delete) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(strings.cancel) }
            },
        )
    }
}
