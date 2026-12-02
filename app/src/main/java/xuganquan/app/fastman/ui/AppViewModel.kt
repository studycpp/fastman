package xuganquan.app.fastman.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import xuganquan.app.fastman.BuildConfig
import xuganquan.app.fastman.FastmanApp
import xuganquan.app.fastman.data.backup.BackupKind
import xuganquan.app.fastman.data.db.FavoriteEntity
import xuganquan.app.fastman.data.db.HistoryEntity
import xuganquan.app.fastman.data.db.QueueEntity
import xuganquan.app.fastman.data.db.SiteEntity
import xuganquan.app.fastman.data.db.SubscriptionEntity
import xuganquan.app.fastman.data.model.ChannelFeed
import xuganquan.app.fastman.data.model.SiteKind
import xuganquan.app.fastman.data.model.StreamInfo
import xuganquan.app.fastman.data.model.Video
import xuganquan.app.fastman.data.model.toFavoriteEntity
import xuganquan.app.fastman.data.model.toHistoryEntity
import xuganquan.app.fastman.data.model.toQueueEntity
import xuganquan.app.fastman.data.model.toVideo
import xuganquan.app.fastman.data.prefs.AppLanguage
import xuganquan.app.fastman.data.prefs.AppSettings
import xuganquan.app.fastman.data.remote.HttpClient
import xuganquan.app.fastman.playback.PlaybackController
import xuganquan.app.fastman.ui.i18n.UiStrings
import xuganquan.app.fastman.ui.i18n.resolveUiStrings
import xuganquan.app.fastman.update.UpdateInfo

enum class MainTab { HOME, SUBSCRIPTIONS, QUEUE, FAVORITES, HISTORY }

data class HomeUiState(
    val siteId: String = "",
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val feeds: List<ChannelFeed> = emptyList(),
    val error: String? = null,
)

/** 从订阅页进入的单频道视频列表，最多展示 50 条并分页懒加载。 */
data class ChannelViewState(
    val active: Boolean = false,
    val channelKey: String = "",
    val channelName: String = "",
    val loading: Boolean = false,
    val videos: List<Video> = emptyList(),
    val visibleCount: Int = 0,
    val error: String? = null,
) {
    val visibleVideos: List<Video> get() = videos.take(visibleCount)
    val hasMore: Boolean get() = visibleCount < videos.size
}

data class SearchUiState(
    val query: String = "",
    val active: Boolean = false,
    val loading: Boolean = false,
    val videos: List<Video> = emptyList(),
    val error: String? = null,
)

data class PlayerUiState(
    val video: Video? = null,
    val queueId: Long? = null,
    val streamLoading: Boolean = false,
    val isPlaying: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val fullscreen: Boolean = false,
    val isFavorite: Boolean = false,
    val error: String? = null,
)

data class AddSubscriptionUiState(
    val visible: Boolean = false,
    val input: String = "",
    val adding: Boolean = false,
    val error: String? = null,
)

data class UpdateUiState(
    val checking: Boolean = false,
    val available: UpdateInfo? = null,
    val dialogVisible: Boolean = false,
    val downloading: Boolean = false,
    val downloadId: Long? = null,
)

data class PreviewState(
    val videoKey: String? = null,
    val player: ExoPlayer? = null,
)

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as FastmanApp).container
    private val database = container.database
    private val settingsRepo = container.settings
    private val repository = container.videoRepository
    private val backupManager = container.backupManager
    private val updateManager = container.updateManager
    private val playback = PlaybackController(application)

    val settings: StateFlow<AppSettings> = settingsRepo.settings.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        AppSettings(),
    )

    val sites: StateFlow<List<SiteEntity>> = database.siteDao().observeAll()
        .map { list -> list.filter { SiteKind.fromId(it.id) != null } }
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            emptyList(),
        )

    val selectedSite: StateFlow<SiteEntity?> = combine(sites, settings) { list, config ->
        list.firstOrNull { it.id == config.selectedSiteId } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val allSubscriptions: StateFlow<List<SubscriptionEntity>> =
        database.subscriptionDao().observeAll().stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            emptyList(),
        )

    val subscriptions: StateFlow<List<SubscriptionEntity>> =
        combine(allSubscriptions, selectedSite) { all, site ->
            if (site == null) emptyList() else all.filter { it.siteId == site.id }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val allFavorites: StateFlow<List<FavoriteEntity>> =
        database.favoriteDao().observeAll().stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            emptyList(),
        )

    val favorites: StateFlow<List<FavoriteEntity>> =
        combine(allFavorites, selectedSite) { all, site ->
            if (site == null) emptyList() else all.filter { it.siteId == site.id }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val history: StateFlow<List<HistoryEntity>> = database.historyDao().observeAll()
        .map { rows -> rows.distinctBy { it.videoKey } }
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            emptyList(),
        )

    val queue: StateFlow<List<QueueEntity>> = database.queueDao().observeAll().stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        emptyList(),
    )

    private val _tab = MutableStateFlow(MainTab.HOME)
    val tab: StateFlow<MainTab> = _tab.asStateFlow()

    private val _searchInput = MutableStateFlow("")
    val searchInput: StateFlow<String> = _searchInput.asStateFlow()

    private val _search = MutableStateFlow(SearchUiState())
    val search: StateFlow<SearchUiState> = _search.asStateFlow()

    private val _home = MutableStateFlow(HomeUiState())
    val home: StateFlow<HomeUiState> = _home.asStateFlow()

    private val _channelView = MutableStateFlow(ChannelViewState())
    val channelView: StateFlow<ChannelViewState> = _channelView.asStateFlow()

    private val _player = MutableStateFlow(PlayerUiState())
    val player: StateFlow<PlayerUiState> = _player.asStateFlow()

    private val _showSettings = MutableStateFlow(false)
    val showSettings: StateFlow<Boolean> = _showSettings.asStateFlow()

    private val _addSubscription = MutableStateFlow(AddSubscriptionUiState())
    val addSubscription: StateFlow<AddSubscriptionUiState> = _addSubscription.asStateFlow()

    private val _update = MutableStateFlow(UpdateUiState())
    val update: StateFlow<UpdateUiState> = _update.asStateFlow()

    private val _preview = MutableStateFlow(PreviewState())
    val preview: StateFlow<PreviewState> = _preview.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var homeJob: Job? = null
    private var channelJob: Job? = null
    private var previewJob: Job? = null
    private var endedHandled = false

    private var cachedUiLanguage: AppLanguage? = null
    private var cachedUiStrings: UiStrings? = null

    private val ui: UiStrings
        get() {
            val language = settings.value.language
            val cached = cachedUiStrings
            if (cached != null && cachedUiLanguage == language) return cached
            val created = resolveUiStrings(getApplication(), language)
            cachedUiLanguage = language
            cachedUiStrings = created
            return created
        }

    val exoPlayer: ExoPlayer?
        get() = playback.currentPlayer

    init {
        viewModelScope.launch {
            runCatching { database.historyDao().deleteDuplicates() }
        }
        viewModelScope.launch {
            playback.snapshot.collect { snapshot ->
                _player.update { state ->
                    if (state.video == null) {
                        state
                    } else {
                        state.copy(
                            isPlaying = snapshot.isPlaying,
                            buffering = snapshot.buffering,
                            positionMs = snapshot.positionMs,
                            durationMs = snapshot.durationMs.takeIf { it > 0L } ?: state.durationMs,
                            error = snapshot.error ?: state.error,
                        )
                    }
                }
                if (snapshot.ended && !endedHandled && _player.value.video != null) {
                    endedHandled = true
                    next()
                } else if (!snapshot.ended) {
                    endedHandled = false
                }
            }
        }

        viewModelScope.launch {
            selectedSite.map { it?.id }.distinctUntilChanged().collect { siteId ->
                if (siteId == null) return@collect
                _search.value = SearchUiState()
                _searchInput.value = ""
                if (_home.value.siteId != siteId) {
                    _home.value = HomeUiState(siteId = siteId)
                    refreshHome()
                }
            }
        }

        viewModelScope.launch {
            allFavorites.collect { list ->
                val currentKey = _player.value.video?.videoKey ?: return@collect
                _player.update { it.copy(isFavorite = list.any { favorite -> favorite.videoKey == currentKey }) }
            }
        }

        viewModelScope.launch {
            settings.map { it.previewEnabled }.distinctUntilChanged().collect { enabled ->
                if (!enabled) stopPreview()
            }
        }

        viewModelScope.launch {
            updateManager.completed.collect { (id, success) ->
                if (id != _update.value.downloadId) return@collect
                val info = _update.value.available
                _update.update { it.copy(downloading = false) }
                if (!success) {
                    notifyMessage(ui.downloadFailed)
                    return@collect
                }
                if (info != null) {
                    updateManager.install(info.apkFileName).onFailure { error ->
                        notifyMessage(ui.installFailed.format(error.message.orEmpty()))
                    }
                }
            }
        }

        viewModelScope.launch {
            val config = settingsRepo.current()
            if (config.autoCheckUpdate) checkForUpdate(manual = false)
        }
    }

    // ---------------- 站点与标签 ----------------

    fun selectTab(value: MainTab) {
        _showSettings.value = false
        closeChannelView()
        _tab.value = value
        if (value == MainTab.HOME) ensureHomeLoaded()
    }

    fun selectSite(siteId: String) {
        if (settings.value.selectedSiteId == siteId) return
        closeChannelView()
        _search.value = SearchUiState()
        _searchInput.value = ""
        viewModelScope.launch {
            settingsRepo.save(settingsRepo.current().copy(selectedSiteId = siteId))
        }
    }

    fun openSettings() {
        _showSettings.value = true
    }

    fun closeSettings() {
        _showSettings.value = false
    }

    // ---------------- 首页 ----------------

    fun ensureHomeLoaded() {
        val site = selectedSite.value ?: return
        if (_home.value.siteId == site.id && _home.value.loaded) return
        refreshHome()
    }

    fun refreshHome(force: Boolean = false) {
        val site = selectedSite.value ?: return
        val current = _home.value
        if (!force && current.loading && current.siteId == site.id) return

        homeJob?.cancel()
        _home.value = HomeUiState(siteId = site.id, loading = true)
        homeJob = viewModelScope.launch {
            val subs = database.subscriptionDao().getBySite(site.id)
            if (subs.isEmpty()) {
                _home.value = HomeUiState(siteId = site.id, loaded = true)
                return@launch
            }

            val feeds = mutableListOf<ChannelFeed>()
            for (chunk in subs.chunked(3)) {
                val results = coroutineScope {
                    chunk.map { sub ->
                        async { repository.fetchChannel(site.id, sub.channelKey) }
                    }.awaitAll()
                }
                results.forEach { feed ->
                    feeds += feed
                    if (feed.videos.isNotEmpty()) {
                        database.subscriptionDao().updateName(site.id, feed.channelKey, feed.channelName)
                        database.subscriptionDao().markFetched(
                            site.id,
                            feed.channelKey,
                            System.currentTimeMillis(),
                        )
                    }
                }
                _home.value = HomeUiState(
                    siteId = site.id,
                    loading = true,
                    feeds = feeds.toList(),
                )
            }

            val hasVideos = feeds.any { it.videos.isNotEmpty() }
            _home.value = HomeUiState(
                siteId = site.id,
                loaded = true,
                feeds = feeds,
                error = if (hasVideos) null else feeds.firstNotNullOfOrNull { it.error },
            )
        }
    }

    // ---------------- 单频道浏览 ----------------

    /** 打开指定频道：切到首页并列出该频道视频（最多 50 条，分页懒加载）。 */
    fun openChannel(channelKey: String, channelName: String) {
        if (channelKey.isBlank()) return
        val siteId = selectedSite.value?.id ?: SiteKind.YOUTUBE.id
        _showSettings.value = false
        _tab.value = MainTab.HOME
        _search.value = SearchUiState()
        _searchInput.value = ""
        stopPreview()
        channelJob?.cancel()
        _channelView.value = ChannelViewState(
            active = true,
            channelKey = channelKey,
            channelName = channelName,
            loading = true,
        )
        channelJob = viewModelScope.launch {
            val feed = repository.fetchChannel(siteId, channelKey)
            val videos = feed.videos.take(CHANNEL_MAX_VIDEOS)
            _channelView.value = ChannelViewState(
                active = true,
                channelKey = channelKey,
                channelName = feed.channelName.ifBlank { channelName },
                loading = false,
                videos = videos,
                visibleCount = minOf(CHANNEL_PAGE_SIZE, videos.size),
                error = if (videos.isEmpty()) feed.error ?: ui.emptyChannel else null,
            )
        }
    }

    fun loadMoreChannelVideos() {
        val state = _channelView.value
        if (!state.active || !state.hasMore) return
        _channelView.value = state.copy(
            visibleCount = minOf(state.visibleCount + CHANNEL_PAGE_SIZE, state.videos.size),
        )
    }

    fun closeChannelView() {
        channelJob?.cancel()
        channelJob = null
        if (_channelView.value.active) {
            _channelView.value = ChannelViewState()
        }
    }

    // ---------------- 搜索 ----------------

    fun updateSearchInput(value: String) {
        _searchInput.value = value
    }

    fun submitSearch() {
        val site = selectedSite.value ?: return
        val query = _searchInput.value.trim()
        if (query.isBlank()) return
        _search.value = SearchUiState(query = query, active = true, loading = true)
        viewModelScope.launch {
            val result = repository.search(site.id, query)
            _search.value = SearchUiState(
                query = query,
                active = true,
                loading = false,
                videos = result.videos,
                error = result.error,
            )
        }
    }

    fun clearSearch() {
        _search.value = SearchUiState()
        _searchInput.value = ""
    }

    // ---------------- 播放 ----------------

    fun playNow(video: Video) {
        viewModelScope.launch {
            stopPreview()
            val minIndex = database.queueDao().minSortIndex() ?: 0
            val id = database.queueDao().insert(video.toQueueEntity(minIndex - 1))
            startPlayback(video, id)
        }
    }

    fun playQueueItem(item: QueueEntity) {
        updateHistoryPosition()
        startPlayback(item.toVideo(), item.id)
    }

    private fun startPlayback(video: Video, queueId: Long?) {
        stopPreview()
        playback.stop()
        _player.value = PlayerUiState(
            video = video,
            queueId = queueId,
            streamLoading = true,
            durationMs = video.durationSeconds * 1000L,
            isFavorite = allFavorites.value.any { it.videoKey == video.videoKey },
        )
        viewModelScope.launch {
            val config = settingsRepo.current()
            repository.resolveStream(video, config.maxQuality, config.preferredFormat)
                .onSuccess { stream ->
                    playback.play(stream)
                    _player.update { it.copy(streamLoading = false) }
                }
                .onFailure { error ->
                    _player.update {
                        it.copy(
                            streamLoading = false,
                            error = error.message ?: ui.videoError,
                        )
                    }
                }
            recordHistory(video)
        }
    }

    fun togglePlayPause() {
        val state = _player.value
        if (state.video == null || state.error != null) return
        playback.togglePlayPause()
    }

    fun stopPlayback() {
        updateHistoryPosition()
        playback.stop()
        _player.update { it.copy(isPlaying = false, positionMs = 0L) }
    }

    fun next() {
        val current = _player.value
        if (current.video == null) return
        viewModelScope.launch {
            val items = database.queueDao().getAll()
            val index = items.indexOfFirst { it.id == current.queueId }
            val nextItem = when {
                index >= 0 -> items.getOrNull(index + 1) ?: items.firstOrNull { it.id != current.queueId }
                else -> items.firstOrNull()
            }
            if (nextItem == null) {
                notifyMessage(ui.emptyQueue)
            } else {
                updateHistoryPosition()
                startPlayback(nextItem.toVideo(), nextItem.id)
            }
        }
    }

    fun closePlayer() {
        updateHistoryPosition()
        playback.release()
        _player.value = PlayerUiState()
    }

    fun seekTo(positionMs: Long) {
        playback.seekTo(positionMs)
        _player.update { it.copy(positionMs = positionMs) }
    }

    fun seekForward() {
        playback.seekBy(settings.value.seekStepSeconds * 1000L)
    }

    fun seekBackward() {
        playback.seekBy(-settings.value.seekStepSeconds * 1000L)
    }

    fun toggleFullscreen() {
        _player.update { it.copy(fullscreen = !it.fullscreen) }
    }

    fun exitFullscreen() {
        _player.update { it.copy(fullscreen = false) }
    }

    fun toggleFavorite(video: Video) {
        viewModelScope.launch {
            val key = video.videoKey
            if (database.favoriteDao().exists(key) > 0) {
                database.favoriteDao().delete(key)
            } else {
                database.favoriteDao().upsert(video.toFavoriteEntity())
            }
            val nowFavorite = database.favoriteDao().exists(key) > 0
            _player.update {
                if (it.video?.videoKey == key) it.copy(isFavorite = nowFavorite) else it
            }
        }
    }

    // ---------------- 队列 ----------------

    fun addToQueue(video: Video) {
        viewModelScope.launch {
            if (database.queueDao().findByVideoKey(video.videoKey) != null) {
                notifyMessage(ui.alreadyInQueue)
                return@launch
            }
            val maxIndex = database.queueDao().maxSortIndex() ?: -1
            database.queueDao().insert(video.toQueueEntity(maxIndex + 1))
            notifyMessage(ui.addedToQueue)
        }
    }

    fun removeQueueItem(item: QueueEntity) {
        viewModelScope.launch {
            database.queueDao().delete(item.id)
            if (_player.value.queueId == item.id) {
                _player.update { it.copy(queueId = null) }
            }
        }
    }

    fun clearQueue() {
        viewModelScope.launch {
            database.queueDao().clear()
            _player.update { it.copy(queueId = null) }
        }
    }

    // ---------------- 订阅 ----------------

    fun openAddSubscription() {
        _addSubscription.value = AddSubscriptionUiState(visible = true)
    }

    fun updateAddSubscriptionInput(value: String) {
        _addSubscription.update { it.copy(input = value, error = null) }
    }

    fun dismissAddSubscription() {
        _addSubscription.value = AddSubscriptionUiState()
    }

    fun confirmAddSubscription() {
        val site = selectedSite.value ?: return
        val state = _addSubscription.value
        if (state.input.isBlank()) {
            _addSubscription.update { it.copy(error = ui.channelHint) }
            return
        }
        _addSubscription.update { it.copy(adding = true, error = null) }
        viewModelScope.launch {
            repository.resolveChannel(site.id, state.input)
                .onSuccess { info ->
                    val rowId = database.subscriptionDao().insertIgnore(
                        SubscriptionEntity(
                            siteId = site.id,
                            channelKey = info.channelKey,
                            name = info.name,
                            avatarUrl = info.avatarUrl,
                        ),
                    )
                    if (rowId == -1L) {
                        notifyMessage(ui.subscriptionExists)
                        _addSubscription.update { it.copy(adding = false) }
                    } else {
                        _addSubscription.value = AddSubscriptionUiState()
                        notifyMessage(ui.subscriptionAdded)
                        refreshHome(force = true)
                    }
                }
                .onFailure { error ->
                    _addSubscription.update {
                        it.copy(adding = false, error = error.message ?: ui.searchFailed)
                    }
                }
        }
    }

    fun deleteSubscription(subscription: SubscriptionEntity) {
        viewModelScope.launch {
            database.subscriptionDao().delete(subscription.siteId, subscription.channelKey)
            refreshHome(force = true)
        }
    }

    /** 在搜索结果中订阅或取消订阅视频所属频道。 */
    fun toggleChannelSubscription(video: Video) {
        val channelKey = video.channelKey
        if (channelKey.isBlank()) return
        viewModelScope.launch {
            val exists = database.subscriptionDao()
                .getBySite(video.siteId)
                .any { it.channelKey == channelKey }
            if (exists) {
                database.subscriptionDao().delete(video.siteId, channelKey)
                notifyMessage(ui.unsubscribed)
            } else {
                database.subscriptionDao().insertIgnore(
                    SubscriptionEntity(
                        siteId = video.siteId,
                        channelKey = channelKey,
                        name = video.channelName.ifBlank { channelKey },
                    ),
                )
                notifyMessage(ui.subscriptionAdded)
                refreshHome(force = true)
            }
        }
    }

    // ---------------- 收藏与历史 ----------------

    fun removeFavorite(item: FavoriteEntity) {
        viewModelScope.launch {
            database.favoriteDao().delete(item.videoKey)
        }
    }

    fun clearFavorites() {
        viewModelScope.launch {
            database.favoriteDao().clear()
        }
    }

    fun removeHistory(item: HistoryEntity) {
        viewModelScope.launch {
            database.historyDao().delete(item.videoKey)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            database.historyDao().clear()
        }
    }

    // ---------------- 备份 ----------------

    fun exportBackup(kind: BackupKind, uri: Uri) {
        viewModelScope.launch {
            backupManager.export(kind, uri)
                .onSuccess { notifyMessage(ui.exportSuccess) }
                .onFailure { notifyMessage(ui.exportFailed.format(it.message.orEmpty())) }
        }
    }

    fun importBackup(kind: BackupKind, uri: Uri) {
        viewModelScope.launch {
            backupManager.import(kind, uri)
                .onSuccess { count ->
                    notifyMessage(ui.importSuccess.format(count))
                    if (kind == BackupKind.SUBSCRIPTIONS || kind == BackupKind.ALL) {
                        refreshHome(force = true)
                    }
                }
                .onFailure { notifyMessage(ui.importFailed.format(it.message.orEmpty())) }
        }
    }

    // ---------------- 设置 ----------------

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val old = settings.value
        val updated = transform(old)
        viewModelScope.launch { settingsRepo.save(updated) }
        if (old.previewEnabled && !updated.previewEnabled) stopPreview()
    }

    // ---------------- 更新 ----------------

    fun checkForUpdate(manual: Boolean) {
        if (_update.value.checking) return
        _update.update { it.copy(checking = true) }
        viewModelScope.launch {
            updateManager.check()
                .onSuccess { info ->
                    val newer = info.versionCode > BuildConfig.VERSION_CODE
                    _update.update {
                        it.copy(
                            checking = false,
                            available = info,
                            dialogVisible = newer,
                        )
                    }
                    if (!newer && manual) notifyMessage(ui.upToDate)
                }
                .onFailure { error ->
                    _update.update { it.copy(checking = false) }
                    if (manual) {
                        notifyMessage("${ui.checkUpdate}: ${error.message.orEmpty()}")
                    }
                }
        }
    }

    fun downloadUpdate() {
        val info = _update.value.available ?: return
        runCatching { updateManager.download(info) }
            .onSuccess { id ->
                _update.update {
                    it.copy(dialogVisible = false, downloading = true, downloadId = id)
                }
                notifyMessage(ui.downloading)
            }
            .onFailure { notifyMessage(ui.downloadFailed) }
    }

    fun dismissUpdateDialog() {
        _update.update { it.copy(dialogVisible = false) }
    }

    // ---------------- 预览 ----------------

    fun requestPreview(video: Video?) {
        val enabled = settings.value.previewEnabled
        val target = video?.takeIf { enabled && _player.value.video == null }
        if (target?.videoKey == _preview.value.videoKey) return

        previewJob?.cancel()
        releasePreview()
        if (target == null) return

        previewJob = viewModelScope.launch {
            val config = settingsRepo.current()
            repository.resolveStream(target, config.maxQuality, config.preferredFormat)
                .onSuccess { stream ->
                    if (!settings.value.previewEnabled || _player.value.video != null) return@onSuccess
                    runCatching { buildPreviewPlayer(stream) }
                        .onSuccess { player ->
                            _preview.value = PreviewState(target.videoKey, player)
                        }
                }
        }
    }

    fun stopPreview() {
        previewJob?.cancel()
        previewJob = null
        releasePreview()
    }

    private fun buildPreviewPlayer(stream: StreamInfo): ExoPlayer {
        val dataSource = DefaultHttpDataSource.Factory()
            .setUserAgent(HttpClient.MOBILE_UA)
            .setAllowCrossProtocolRedirects(true)
            .apply {
                if (stream.headers.isNotEmpty()) setDefaultRequestProperties(stream.headers)
            }
        val mediaSource = if (stream.isHls) {
            HlsMediaSource.Factory(dataSource).createMediaSource(MediaItem.fromUri(stream.url))
        } else {
            ProgressiveMediaSource.Factory(dataSource).createMediaSource(MediaItem.fromUri(stream.url))
        }
        return ExoPlayer.Builder(getApplication()).build().apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ONE
            setMediaSource(mediaSource)
            prepare()
            playWhenReady = true
        }
    }

    private fun releasePreview() {
        _preview.value.player?.release()
        _preview.value = PreviewState()
    }

    // ---------------- 工具 ----------------

    private fun updateHistoryPosition() {
        val state = _player.value
        val video = state.video ?: return
        val position = state.positionMs
        viewModelScope.launch {
            recordHistory(video, position)
        }
    }

    /** 同一视频只保留一条历史；重复观看只更新进度，不改变首次观看时间。 */
    private suspend fun recordHistory(video: Video, positionMs: Long = 0L) {
        val dao = database.historyDao()
        val existing = dao.findByKey(video.videoKey)
        val entry = video.toHistoryEntity(positionMs = positionMs)
        dao.upsert(if (existing == null) entry else entry.copy(watchedAt = existing.watchedAt))
    }

    private fun notifyMessage(message: String) {
        _messages.tryEmit(message)
    }

    override fun onCleared() {
        homeJob?.cancel()
        channelJob?.cancel()
        previewJob?.cancel()
        releasePreview()
        playback.release()
        super.onCleared()
    }
}

private const val CHANNEL_PAGE_SIZE = 20
private const val CHANNEL_MAX_VIDEOS = 50
