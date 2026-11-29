package xuganquan.app.fastman.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import xuganquan.app.fastman.data.db.SiteEntity
import xuganquan.app.fastman.ui.common.SiteLogo
import xuganquan.app.fastman.ui.i18n.LocalStrings
import xuganquan.app.fastman.ui.i18n.UiStrings
import xuganquan.app.fastman.ui.home.HomeScreen
import xuganquan.app.fastman.ui.library.FavoritesScreen
import xuganquan.app.fastman.ui.library.HistoryScreen
import xuganquan.app.fastman.ui.library.SubscriptionsScreen
import xuganquan.app.fastman.ui.player.PlayerScreen
import xuganquan.app.fastman.ui.queue.QueueScreen
import xuganquan.app.fastman.ui.search.SearchScreen
import xuganquan.app.fastman.ui.settings.SettingsScreen

@Composable
fun MainScreen(vm: AppViewModel) {
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }

    val sites by vm.sites.collectAsStateWithLifecycle()
    val selectedSite by vm.selectedSite.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val tab by vm.tab.collectAsStateWithLifecycle()
    val search by vm.search.collectAsStateWithLifecycle()
    val searchInput by vm.searchInput.collectAsStateWithLifecycle()
    val home by vm.home.collectAsStateWithLifecycle()
    val subscriptions by vm.subscriptions.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val allFavorites by vm.allFavorites.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val queue by vm.queue.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val showSettings by vm.showSettings.collectAsStateWithLifecycle()
    val addSubscription by vm.addSubscription.collectAsStateWithLifecycle()
    val updateState by vm.update.collectAsStateWithLifecycle()
    val preview by vm.preview.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        vm.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    BackHandler(enabled = drawerState.isOpen || showSettings || player.video != null) {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            showSettings -> vm.closeSettings()
            player.video != null -> vm.closePlayer()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Text(
                    text = strings.selectSite,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                )
                HorizontalDivider()
                sites.forEach { site ->
                    NavigationDrawerItem(
                        label = { Text(site.name) },
                        icon = { SiteLogo(logo = site.logo, size = 24) },
                        selected = site.id == selectedSite?.id,
                        onClick = {
                            vm.selectSite(site.id)
                            scope.launch { drawerState.close() }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = strings.anonymousNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        },
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                FastmanTopBar(
                    strings = strings,
                    selectedSite = selectedSite,
                    searchInput = searchInput,
                    onSearchInput = vm::updateSearchInput,
                    onSearch = vm::submitSearch,
                    onClearInput = {
                        vm.updateSearchInput("")
                        vm.clearSearch()
                    },
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onOpenSettings = vm::openSettings,
                )
            },
            bottomBar = {
                FastmanBottomBar(
                    strings = strings,
                    selected = tab,
                    onSelect = vm::selectTab,
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { padding ->
            Box(
                Modifier
                    .padding(padding)
                    .fillMaxSize(),
            ) {
                when {
                    showSettings -> SettingsScreen(vm, settings, updateState)

                    player.video != null -> PlayerScreen(vm, player, fullscreen = false)

                    search.active && tab == MainTab.HOME -> SearchScreen(
                        vm = vm,
                        state = search,
                        selectedSite = selectedSite,
                        favorites = favorites,
                    )

                    tab == MainTab.HOME -> HomeScreen(
                        vm = vm,
                        home = home,
                        selectedSite = selectedSite,
                        subscriptions = subscriptions,
                        favorites = favorites,
                        preview = preview,
                        previewEnabled = settings.previewEnabled,
                    )

                    tab == MainTab.SUBSCRIPTIONS -> SubscriptionsScreen(
                        vm = vm,
                        subscriptions = subscriptions,
                        selectedSite = selectedSite,
                    )

                    tab == MainTab.QUEUE -> QueueScreen(vm, queue, player)

                    tab == MainTab.FAVORITES -> FavoritesScreen(
                        vm = vm,
                        favorites = favorites,
                        selectedSite = selectedSite,
                    )

                    tab == MainTab.HISTORY -> HistoryScreen(
                        vm = vm,
                        history = history,
                        allFavorites = allFavorites,
                    )
                }
            }
        }
    }

    if (addSubscription.visible) {
        AddSubscriptionDialog(
            strings = strings,
            state = addSubscription,
            onInput = vm::updateAddSubscriptionInput,
            onConfirm = vm::confirmAddSubscription,
            onDismiss = vm::dismissAddSubscription,
        )
    }

    val info = updateState.available
    if (updateState.dialogVisible && info != null) {
        AlertDialog(
            onDismissRequest = vm::dismissUpdateDialog,
            title = { Text(strings.updateAvailable.format(info.versionName)) },
            text = {
                Column {
                    if (info.changelog.isNotBlank()) {
                        Text(
                            text = strings.changelog,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = info.changelog,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = vm::downloadUpdate) {
                    Text(strings.downloadAndInstall)
                }
            },
            dismissButton = {
                TextButton(onClick = vm::dismissUpdateDialog) {
                    Text(strings.cancel)
                }
            },
        )
    }
}

@Composable
private fun FastmanTopBar(
    strings: UiStrings,
    selectedSite: SiteEntity?,
    searchInput: String,
    onSearchInput: (String) -> Unit,
    onSearch: () -> Unit,
    onClearInput: () -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onOpenDrawer) {
                if (selectedSite != null) {
                    SiteLogo(logo = selectedSite.logo, size = 26)
                } else {
                    Icon(Icons.Rounded.Menu, contentDescription = strings.selectSite)
                }
            }

            TextField(
                value = searchInput,
                onValueChange = onSearchInput,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium,
                placeholder = {
                    Text(
                        text = strings.searchHintFor(selectedSite?.name.orEmpty()),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                trailingIcon = {
                    if (searchInput.isNotEmpty()) {
                        IconButton(onClick = onClearInput) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = strings.clearSearch,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                shape = RoundedCornerShape(24.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                ),
            )

            IconButton(onClick = onSearch) {
                Icon(Icons.Rounded.Search, contentDescription = strings.search)
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Rounded.Settings, contentDescription = strings.settings)
            }
        }
    }
}

@Composable
private fun FastmanBottomBar(
    strings: UiStrings,
    selected: MainTab,
    onSelect: (MainTab) -> Unit,
) {
    val items = listOf(
        Triple(MainTab.HOME, strings.home, Icons.Rounded.Home),
        Triple(MainTab.SUBSCRIPTIONS, strings.subscriptions, Icons.Rounded.Star),
        Triple(MainTab.QUEUE, strings.queue, Icons.Rounded.QueueMusic),
        Triple(MainTab.FAVORITES, strings.favorites, Icons.Rounded.Favorite),
        Triple(MainTab.HISTORY, strings.history, Icons.Rounded.History),
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 3.dp,
            shadowElevation = 10.dp,
        ) {
            NavigationBar(
                containerColor = Color.Transparent,
                tonalElevation = 0.dp,
                windowInsets = WindowInsets(0, 0, 0, 0),
                modifier = Modifier.height(66.dp),
            ) {
                items.forEach { (tab, label, icon: ImageVector) ->
                    NavigationBarItem(
                        selected = selected == tab,
                        onClick = { onSelect(tab) },
                        icon = {
                            Icon(
                                imageVector = icon,
                                contentDescription = label,
                                modifier = Modifier.size(22.dp),
                            )
                        },
                        label = {
                            Text(
                                text = label,
                                fontSize = 10.sp,
                                maxLines = 1,
                            )
                        },
                        alwaysShowLabel = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun AddSubscriptionDialog(
    strings: UiStrings,
    state: AddSubscriptionUiState,
    onInput: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!state.adding) onDismiss() },
        title = { Text(strings.addSubscription) },
        text = {
            Column {
                Text(
                    text = strings.addSubscriptionDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = state.input,
                    onValueChange = onInput,
                    placeholder = { Text(strings.channelHint) },
                    singleLine = true,
                    enabled = !state.adding,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!state.error.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = state.error,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (state.adding) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strings.resolving,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !state.adding) {
                Text(strings.add)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !state.adding) {
                Text(strings.cancel)
            }
        },
    )
}
