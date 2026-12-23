package app.shift.player.ui

import app.shift.player.playback.isCiderSong
import app.shift.player.data.cider.CiderRemote
import app.shift.player.data.cider.CiderAnswer
import app.shift.player.data.cider.CiderProblem
import app.shift.player.playback.message
import app.shift.player.ui.player.PlayerPlatform
import app.shift.player.data.LocalArtwork
import app.shift.player.data.LocalLibraryIndex
import app.shift.player.data.LocalStorageVolumes
import app.shift.player.data.SearchTerm
import app.shift.player.data.picks.TopPicks
import app.shift.player.data.remote.RemoteListing
import app.shift.player.data.settings.LocalMusicScanMode
import app.shift.player.data.settings.LocalScanFolder
import app.shift.player.data.smb.SmbConfig
import app.shift.player.data.smb.SmbRepository
import app.shift.player.data.spotify.LocalPlaylistStore
import app.shift.player.data.webdav.WebDavConfig
import app.shift.player.data.webdav.WebDavRepository
import app.shift.player.ui.screens.LocalFolderTab
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.shift.player.R
import app.shift.player.data.AppUpdateChecker
import app.shift.player.data.LocalMediaRepository
import app.shift.player.data.stats.ListeningStats
import kotlinx.coroutines.withContext
import app.shift.player.data.lyrics.EmbeddedLyrics
import app.shift.player.data.lyrics.LyricLine
import app.shift.player.data.lyrics.LyricsRepository
import app.shift.player.data.lyrics.OwnLyrics
import app.shift.player.data.lyrics.LyricsSource
import app.shift.player.data.settings.AppSettings
import app.shift.player.ui.navigation.AppNavigator
import app.shift.player.data.model.BrowseType
import app.shift.player.data.model.DetailPage
import app.shift.player.data.model.Song
import app.shift.player.data.model.UiState
import app.shift.player.data.settings.SearchHistory
import app.shift.player.download.Downloads
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import app.shift.player.data.sources.BrowseNode
import app.shift.player.data.sources.SourceRegistry
import app.shift.player.data.sources.server.ServerPages
import app.shift.player.playback.AudioCache
import app.shift.player.ui.screens.CACHE_FOLDER_BROWSE_ID
import app.shift.player.data.LocalGroup
import app.shift.player.data.LocalGroups
import app.shift.player.data.OfflinePlaylists
import app.shift.player.data.matchesSearch
import java.util.concurrent.ConcurrentHashMap

/** What the Search tab searches: the Local Music library, or every enabled Jellyfin and Plex server. */
enum class SearchSource { LIBRARY, SERVERS }

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /** Increments when the Search list's contents are replaced, so the UI can return it to the top. */
    private val _searchScrollReset = MutableStateFlow(0)
    val searchScrollReset: StateFlow<Int> = _searchScrollReset.asStateFlow()

    /** Where the Search tab looks — see [setSearchSource]. The library until there is a server to ask. */
    private val _searchSource = MutableStateFlow(
        if (SourceRegistry.active().isNotEmpty()) SearchSource.SERVERS else SearchSource.LIBRARY,
    )
    val searchSource: StateFlow<SearchSource> = _searchSource.asStateFlow()

    /**
     * The Servers answer for the submitted query: every enabled server
     * searched at once and their rows interleaved. Null until something has
     * been submitted. These songs carry source track keys, so a tap plays the
     * server's own stream.
     */
    private val _serverResults = MutableStateFlow<UiState<List<Song>>?>(null)
    val serverResults: StateFlow<UiState<List<Song>>?> = _serverResults.asStateFlow()
    private var serverSearchJob: Job? = null

    /** The words searched for before, in either source, newest first. */
    val searchHistory: StateFlow<List<String>> = SearchHistory.queries

    fun removeSearch(query: String) = SearchHistory.removeQuery(query)

    fun clearSearchHistory() = SearchHistory.clearQueries()

    /** Every track in the Local Music folder, read when the Library source is picked. */
    private val _librarySongs = MutableStateFlow<UiState<List<Song>>>(UiState.Loading)

    /**
     * The Library source's answer for the current query: the Local Music
     * folder narrowed by the same match its own filter box uses, so the two
     * places never disagree about what is on the device. Null while the field
     * is empty — there is nothing asked yet.
     */
    val libraryResults: StateFlow<UiState<List<Song>>?> = combine(_librarySongs, _query) { state, query ->
        val term = query.trim()
        when {
            term.isEmpty() -> null
            state is UiState.Success -> {
                val searchTerm = SearchTerm(term)
                UiState.Success(state.data.filter { it.matchesSearch(searchTerm) })
            }
            else -> state
        }
    }.flowOn(Dispatchers.Default)
        // Kept going once Search has been open: only that page reads it, and stopped it would
        // come back with the last search's rows under an empty field.
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    /** Synced lyrics for whatever is playing; null while unknown or absent. */
    private val _lyrics = MutableStateFlow<List<LyricLine>?>(null)
    val lyrics: StateFlow<List<LyricLine>?> = _lyrics.asStateFlow()

    /** Which of the four databases [lyrics] came from, for the panel's credit. */
    private val _lyricsSource = MutableStateFlow<LyricsSource?>(null)
    val lyricsSource: StateFlow<LyricsSource?> = _lyricsSource.asStateFlow()

    /**
     * Whether the lookup for the current track has finished. [lyrics] alone
     * can't tell "still looking" apart from "looked, found nothing" — both
     * are null — and the player needs that distinction to show "Lyrics not
     * available" only once it actually means that.
     */
    private val _lyricsChecked = MutableStateFlow(false)
    val lyricsChecked: StateFlow<Boolean> = _lyricsChecked.asStateFlow()

    private var lyricsJob: Job? = null
    private val manualLyricsJobs = mutableMapOf<LyricsSource, Job>()

    private val _lyricsProviderStates = MutableStateFlow(
        LyricsSource.offered.associateWith { LyricsProviderState.NOT_FETCHED },
    )
    val lyricsProviderStates: StateFlow<Map<LyricsSource, LyricsProviderState>> =
        _lyricsProviderStates.asStateFlow()

    /** Completed hits are retained for the playing track so choosing one is instant. */
    private val lyricsProviderResults = ConcurrentHashMap<LyricsSource, LyricsRepository.Result>()

    private data class LyricsRequest(
        val videoId: String,
        val title: String,
        val artist: String,
        val durationMs: Long,
        val album: String?,
    )

    private var currentLyricsRequest: LyricsRequest? = null

    /** The loaded lyrics, if they are [videoId]'s: the player moves on a beat before the lookup does. */
    fun lyricsOf(videoId: String): List<LyricLine> =
        _lyrics.value.takeIf { currentLyricsRequest?.videoId == videoId }.orEmpty()

    private var lyricsGeneration = 0L
    private var selectedLyricsSource: LyricsSource? = null

    /**
     * What the loaded lyrics are for. Both the track *and* the settings that
     * chose them, so switching a source on or off re-runs the lookup rather
     * than leaving the last answer sitting on a player that would now find a
     * different one.
     */
    private var lyricsFor: List<Any>? = null

    /**
     * Called as the playing track changes; cheap no-op when already loaded.
     *
     * [localUri] is the file this track plays from when it is on the device,
     * and it is tried before the network: a downloaded track had its lyrics
     * fetched once already and written into its own file (see `LyricsTag`), so
     * asking the same servers again is a round trip to arrive at a string that
     * is on disk — and one that fails outright with the connection off, which
     * is what made a downloaded song show nothing offline.
     */
    fun loadLyrics(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
        localUri: String? = null,
    ) {
        val sources = if (AppSettings.syncedLyrics.value) {
            AppSettings.lyricsSources.value
        } else {
            emptySet()
        }
        val key = lyricsLookupKey(
            videoId, sources, AppSettings.lyricsSourceOrder.value,
        ) + listOf(title, artist, album.orEmpty())
        if (lyricsFor == key) return
        // The duration lands a beat after the track, and a database match needs
        // it. Turned away here rather than inside the job below: claiming the
        // lookup first and giving it up asynchronously means the very re-trigger
        // that carries the duration can arrive while the claim still stands, be
        // dropped as a duplicate, and leave the track marked as being looked up
        // by nobody — which is what left a paused track loading for ever, since
        // pausing is when the duration is most likely to arrive a frame late.
        if (localUri == null && durationMs <= 0L) return
        lyricsFor = key
        lyricsGeneration += 1
        val generation = lyricsGeneration
        currentLyricsRequest = LyricsRequest(videoId, title, artist, durationMs, album)
        selectedLyricsSource = null
        manualLyricsJobs.values.forEach(Job::cancel)
        manualLyricsJobs.clear()
        lyricsProviderResults.clear()
        // Cider can be asked about its own song alone, and so is only listed for one.
        val cider = isCiderSong(videoId) && AppSettings.ciderPc.value != null
        _lyricsProviderStates.value = LyricsSource.entries
            .filter { !it.hidden || (cider && it == LyricsSource.CIDER) }
            .associateWith { LyricsProviderState.NOT_FETCHED }
        _lyrics.value = null
        _lyricsSource.value = null
        lyricsJob?.cancel()
        if (sources.isEmpty()) {
            // Switched off, or every source unticked. Nothing to look up, and
            // nothing to say about it — the player drops the lyric strip
            // rather than reporting a track with no lyrics.
            _lyricsChecked.value = true
            return
        }
        _lyricsChecked.value = false
        lyricsJob = viewModelScope.launch {
            if (durationMs <= 0L) {
                // Duration arrives a beat after the track does; wait for it so
                // online providers (LyricsPlus, BetterLyrics, lrc.red, LRCLIB)
                // can always match and update provider states cleanly.
                lyricsFor = null
                return@launch
            }
            // Cider's own first, which is the song's very recording. It mostly has them at
            // hand, but may take most of a minute to find any, which is not waited for.
            val asked = if (cider) async { ciderLyrics(generation, title, artist) } else null
            val own = asked?.let { withTimeoutOrNull(CIDER_LYRICS_WAIT_MS) { it.await() } }
            if (own != null && selectedLyricsSource == null) {
                showLyricsResult(own)
                if (own.lines.any { it.isWordSynced }) return@launch
            }
            // Always query online providers first so word-to-word synced lyrics
            // beat embedded tags and the provider menu stays up to date.
            val found = LyricsRepository.lyrics(
                videoId, title, artist, durationMs, album, sources,
                AppSettings.lyricsSourceOrder.value,
                onSourceStarted = { source -> providerStarted(generation, source) },
                onSourceResult = { source, result ->
                    providerFinished(generation, source, result)
                },
                onSourceCancelled = { source -> providerCancelled(generation, source) },
                onSourceError = { source -> providerErrored(generation, source) },
            )
            val picked = selectedLyricsSource?.let(lyricsProviderResults::get)
            val online = picked ?: found
            val onlineIsWordSynced = online?.lines?.any { it.isWordSynced } == true
            val onlineIsSynced = online?.lines?.let(EmbeddedLyrics::isSynced) == true
            val embeddedFallback = if (picked == null && !onlineIsWordSynced && !onlineIsSynced) {
                OwnLyrics.forTrack(getApplication(), videoId, localUri)
            } else {
                null
            }
            when {
                picked != null -> showLyricsResult(picked)
                // Only better timing takes the place of the lyrics already up.
                own != null && !onlineIsWordSynced && (EmbeddedLyrics.isSynced(own.lines) || !onlineIsSynced) ->
                    showLyricsResult(own)
                online != null && (onlineIsWordSynced || embeddedFallback == null || !EmbeddedLyrics.isSynced(embeddedFallback)) ->
                    showLyricsResult(online)
                embeddedFallback != null -> {
                    _lyrics.value = embeddedFallback
                    _lyricsSource.value = null
                    _lyricsChecked.value = true
                }
                else -> {
                    _lyrics.value = online?.lines
                    _lyricsSource.value = online?.source
                    _lyricsChecked.value = true
                }
            }
        }
    }

    /**
     * Selects a provider from the player drawer. Completed hits are applied
     * from memory; an untouched provider or a previous miss can be fetched on demand.
     */
    fun selectLyricsProvider(source: LyricsSource) {
        val request = currentLyricsRequest ?: return
        when (_lyricsProviderStates.value[source]) {
            LyricsProviderState.FOUND -> {
                selectedLyricsSource = source
                lyricsProviderResults[source]?.let(::showLyricsResult)
            }
            LyricsProviderState.FETCHING -> {
                // Apply it as soon as the already-running automatic attempt completes.
                selectedLyricsSource = source
            }
            LyricsProviderState.NOT_FETCHED, LyricsProviderState.NOT_FOUND, LyricsProviderState.UNAVAILABLE, null -> {
                selectedLyricsSource = source
                fetchLyricsProvider(request, lyricsGeneration, source)
            }
        }
    }

    private fun fetchLyricsProvider(
        request: LyricsRequest,
        generation: Long,
        source: LyricsSource,
    ) {
        if (manualLyricsJobs[source]?.isActive == true) return
        if (source == LyricsSource.CIDER) {
            manualLyricsJobs[source] = viewModelScope.launch {
                // Picked by hand, so it is answered: "unavailable" alone does not say what would help.
                ciderLyrics(generation, request.title, request.artist) { problem ->
                    PlayerPlatform.host.showMessage(text(problem.message))
                }
            }
            return
        }
        manualLyricsJobs[source] = viewModelScope.launch {
            LyricsRepository.lyrics(
                videoId = request.videoId,
                title = request.title,
                artist = request.artist,
                durationMs = request.durationMs,
                album = request.album,
                sources = setOf(source),
                order = listOf(source),
                manualSelection = true,
                onSourceStarted = { provider -> providerStarted(generation, provider) },
                onSourceResult = { provider, result ->
                    providerFinished(generation, provider, result)
                },
                onSourceCancelled = { provider -> providerCancelled(generation, provider) },
                onSourceError = { provider -> providerErrored(generation, provider) },
            )
        }
    }

    /** Asks the paired Cider, with the same reports the repository's sources give. */
    private suspend fun ciderLyrics(
        generation: Long,
        title: String,
        artist: String,
        onFailed: (CiderProblem) -> Unit = {},
    ): LyricsRepository.Result? {
        providerStarted(generation, LyricsSource.CIDER)
        return when (val answer = CiderRemote.lyrics(title, artist)) {
            is CiderAnswer.Failed -> {
                providerErrored(generation, LyricsSource.CIDER)
                onFailed(answer.problem)
                null
            }
            is CiderAnswer.Ok -> answer.value.takeIf { it.isNotEmpty() }
                ?.let { LyricsRepository.Result(LyricsSource.CIDER, it) }
                .also { providerFinished(generation, LyricsSource.CIDER, it) }
        }
    }

    private fun providerStarted(generation: Long, source: LyricsSource) {
        if (generation != lyricsGeneration) return
        _lyricsProviderStates.update { it + (source to LyricsProviderState.FETCHING) }
    }

    private fun providerErrored(generation: Long, source: LyricsSource) {
        if (generation != lyricsGeneration) return
        if (lyricsProviderResults.containsKey(source)) return
        _lyricsProviderStates.update { it + (source to LyricsProviderState.UNAVAILABLE) }
    }

    private fun providerFinished(
        generation: Long,
        source: LyricsSource,
        result: LyricsRepository.Result?,
    ) {
        if (generation != lyricsGeneration) return
        if (result == null) {
            if (lyricsProviderResults.containsKey(source)) return
            _lyricsProviderStates.update { it + (source to LyricsProviderState.NOT_FOUND) }
            return
        }
        lyricsProviderResults[source] = result
        _lyricsProviderStates.update { it + (source to LyricsProviderState.FOUND) }
        val resultIsWordSynced = result.lines.any { it.isWordSynced }
        val currentIsWordSynced = _lyrics.value?.any { it.isWordSynced } == true
        when {
            selectedLyricsSource == source -> showLyricsResult(result)
            selectedLyricsSource == null && resultIsWordSynced && !currentIsWordSynced -> showLyricsResult(result)
        }
    }

    private fun providerCancelled(generation: Long, source: LyricsSource) {
        if (generation != lyricsGeneration) return
        _lyricsProviderStates.update { states ->
            if (states[source] == LyricsProviderState.FETCHING) {
                states + (source to LyricsProviderState.NOT_FETCHED)
            } else {
                states
            }
        }
        // A tap may have selected a provider while the priority race was still
        // using it. If that race then cancels the loser, honour the tap with a
        // dedicated request instead of leaving the row stuck at "Fetching".
        if (selectedLyricsSource == source) {
            currentLyricsRequest?.let { fetchLyricsProvider(it, generation, source) }
        }
    }

    private fun showLyricsResult(result: LyricsRepository.Result) {
        _lyrics.value = result.lines
        _lyricsSource.value = result.source
        _lyricsChecked.value = true
    }

    private val _history = MutableStateFlow<UiState<List<Song>>>(UiState.Loading)
    val history: StateFlow<UiState<List<Song>>> = _history.asStateFlow()

    /**
     * Album / artist / playlist pages, as a stack — opening an artist from an
     * album page and pressing back returns to the album, not to search.
     */
    private val _detailStack = MutableStateFlow<List<DetailPage>>(emptyList())
    val detailStack: StateFlow<List<DetailPage>> = _detailStack.asStateFlow()

    /**
     * Live root page backing the top-level Local Music bottom tab (`local:all`).
     * Updated whenever [app.shift.player.data.LocalLibraryIndex.songs] changes or is cleared.
     */
    private val _localRootPage = MutableStateFlow(
        DetailPage(
            browseId = "local:all",
            title = text(R.string.local_music),
            subtitle = text(R.string.audio_files_on_device),
            thumbnailUrl = null,
            songs = UiState.Success(LocalLibraryIndex.songs.value),
            type = BrowseType.PLAYLIST,
        ),
    )
    val localRootPage: StateFlow<DetailPage> = _localRootPage.asStateFlow()

    /**
     * The app's back stack: the routes pushed over the tabs, interleaved with
     * [detailStack]. Held here so it survives a configuration change along
     * with the release pages it is ordered against.
     */
    val navigator = AppNavigator(
        detailDepth = { _detailStack.value.size },
        popDetail = ::closeDetail,
        clearDetails = ::clearDetail,
    )

    /** Set once per launch if GitHub has a release newer than this build. */
    val updateAvailable: StateFlow<AppUpdateChecker.UpdateInfo?> = AppUpdateChecker.available

    fun updateOfflinePlaylistCoverInOpenPages(browseId: String, coverUrl: String?) {
        _detailStack.update { stack ->
            stack.map { page ->
                if (page.browseId == browseId) page.copy(thumbnailUrl = coverUrl) else page
            }
        }
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(500)
            if (AppSettings.localMusicScanMode.value != LocalMusicScanMode.NOT_CONFIGURED) {
                LocalLibraryIndex.get(getApplication())
            }
        }
        viewModelScope.launch {
            AppSettings.filterNonMusicAudio.drop(1).collect {
                if (AppSettings.localMusicScanMode.value != LocalMusicScanMode.NOT_CONFIGURED) {
                    refreshLocalLibraryIfConfigured()
                }
            }
        }
        viewModelScope.launch {
            LocalLibraryIndex.songs.collect { songs ->
                val scanMode = AppSettings.localMusicScanMode.value
                val rootSongsState = if (
                    songs.isEmpty() &&
                    scanMode != LocalMusicScanMode.NOT_CONFIGURED &&
                    !LocalLibraryIndex.progress.value.isActive &&
                    !LocalMediaRepository.hasStoragePermission(getApplication())
                ) {
                    UiState.Error(text(R.string.storage_required_read))
                } else {
                    UiState.Success(songs)
                }
                _localRootPage.value = _localRootPage.value.copy(songs = rootSongsState)
                if (scanMode != LocalMusicScanMode.NOT_CONFIGURED) {
                    if (songs.isNotEmpty() || _librarySongs.value is UiState.Success) {
                        _librarySongs.value = UiState.Success(songs)
                    }
                }
                val currentStack = _detailStack.value
                fun isLocalRootPage(id: String) =
                    id == "local:all" || LocalFolderTab.fromCategoryBrowseId(id) != null
                if (currentStack.any { isLocalRootPage(it.browseId) || LocalGroups.folderOf(it.browseId) == "local:all" }) {
                    val updatedStack = withContext(Dispatchers.Default) {
                        currentStack.map { page ->
                            when {
                                isLocalRootPage(page.browseId) -> page.copy(songs = UiState.Success(songs))
                                LocalGroups.folderOf(page.browseId) == "local:all" -> {
                                    val groupSongs = LocalGroups.songsOf(page.browseId, songs, useCachedGroup = false)
                                    val nextCover = if (LocalGroups.isAlbum(page.browseId)) {
                                        LocalArtwork.albumCover(groupSongs) ?: page.thumbnailUrl
                                    } else {
                                        page.thumbnailUrl
                                    }
                                    page.copy(
                                        songs = UiState.Success(groupSongs),
                                        thumbnailUrl = nextCover,
                                    )
                                }
                                else -> page
                            }
                        }
                    }
                    val localPages = updatedStack.filter {
                        isLocalRootPage(it.browseId) || LocalGroups.folderOf(it.browseId) == "local:all"
                    }.associateBy { it.browseId }
                    _detailStack.update { stack ->
                        stack.map { page ->
                            localPages[page.browseId]?.let {
                                page.copy(songs = it.songs, thumbnailUrl = it.thumbnailUrl ?: page.thumbnailUrl)
                            } ?: page
                        }
                    }
                }
            }
        }
        viewModelScope.launch {
            // An open mix or On repeat loses a file that was deleted or hidden, and
            // otherwise stays as it is. Only once a scan is over: half a scan's
            // library would take songs off it that are still there.
            combine(
                LocalLibraryIndex.songs,
                LocalLibraryIndex.progress.map { it.isActive }.distinctUntilChanged(),
            ) { songs, scanning -> songs.takeUnless { scanning || it.isEmpty() } }.collect { library ->
                if (library == null || _detailStack.value.none { TopPicks.isPick(it.browseId) }) return@collect
                _detailStack.update { stack ->
                    stack.map { page ->
                        val shown = (page.songs as? UiState.Success)?.data
                        if (shown == null || !TopPicks.isPick(page.browseId)) return@map page
                        page.copy(songs = UiState.Success(stillInLibrary(shown, library, Downloads.saved.value)))
                    }
                }
            }
        }
        viewModelScope.launch {
            // Emptied from Settings while the folder sits open underneath.
            AudioCache.contentsChanged.drop(1).collect {
                if (_detailStack.value.any { page -> page.browseId == CACHE_FOLDER_BROWSE_ID }) {
                    reloadLocalDetail(CACHE_FOLDER_BROWSE_ID)
                }
            }
        }
        viewModelScope.launch {
            AppSettings.webdavUrl.drop(1).collect {
                reloadRemoteDetail(WebDavConfig.BROWSE_ID)
            }
        }
        viewModelScope.launch {
            combine(
                AppSettings.smbHost,
                AppSettings.smbShare,
                AppSettings.smbBasePath,
                AppSettings.smbUsername,
                AppSettings.smbPassword,
            ) { fields -> fields.toList() }
                .drop(1)
                .debounce(300)
                .collect { reloadRemoteDetail(SmbConfig.BROWSE_ID) }
        }
        viewModelScope.launch {
            kotlinx.coroutines.delay(1000)
            // A leftover APK only means "Install Now" for the session that
            // downloaded it — see AppUpdateChecker.clearCache.
            AppUpdateChecker.clearCache(getApplication())
            AppUpdateChecker.check()
        }
    }

    /** Tapping a tab should leave any pushed page behind. */
    fun clearDetail() {
        if (_detailStack.value.isNotEmpty()) _detailStack.value = emptyList()
        navigator.onDetailStackShrunk(0)
    }

    /**
     * What was played on this device, most recently first. Read on each visit
     * rather than kept: it is a page whose whole subject is what happened last.
     */
    fun loadHistory() {
        viewModelScope.launch {
            ListeningStats.flushForSync()
            val songs = withContext(Dispatchers.IO) {
                listeningHistory(
                    ListeningStats.months().sortedDescending().asSequence()
                        .mapNotNull { ListeningStats.readOwnMonth(it.toString()) },
                    HISTORY_LIMIT,
                )
            }
            _history.value = if (songs.isEmpty()) UiState.Error(text(R.string.history_empty)) else UiState.Success(songs)
        }
    }

    fun onQueryChange(newValue: String) {
        _query.value = newValue
        // The library answers from the device on every keystroke (see
        // [libraryResults]); a server is asked when the query is submitted.
        if (newValue.isBlank()) {
            serverSearchJob?.cancel()
            _serverResults.value = null
            // The list is about to switch from search results to recent
            // searches (or the empty state) — without this it can keep
            // whatever scroll offset the results list was left at, landing
            // the new, much shorter list somewhere other than the top.
            _searchScrollReset.value += 1
        }
    }

    /** A fresh, empty search, as a tap on the Search tab opens it. */
    fun openSearch() {
        onQueryChange("")
        if (_searchSource.value == SearchSource.LIBRARY) loadLibrarySongs()
    }

    /** Commits the query: records it, and asks the servers when they are what is searched. */
    fun submitSearch() {
        val q = _query.value.trim()
        if (q.isEmpty()) return
        SearchHistory.recordQuery(q)
        if (_searchSource.value == SearchSource.SERVERS) runServerSearch(q)
    }

    /** Runs a term picked out of the recent searches. */
    fun searchFor(term: String) {
        _query.value = term
        if (_searchSource.value == SearchSource.LIBRARY) loadLibrarySongs()
        submitSearch()
    }

    /**
     * "Play X" from the assistant: the first song in the library that matches,
     * or null once the Search tab has been pointed at [term] instead.
     */
    suspend fun playableFor(term: String): Song? {
        val match = withContext(Dispatchers.Default) {
            val wanted = SearchTerm(term)
            // Read from disk if need be: on a cold start the list is not in memory yet.
            val songs = LocalLibraryIndex.get(getApplication())
            songs.firstOrNull { it.title.equals(term, ignoreCase = true) } ?: songs.firstOrNull { it.matchesSearch(wanted) }
        }
        if (match == null) searchFor(term)
        return match
    }

    /**
     * Asks every enabled server for [q] in parallel. A slow or failing server
     * only costs its own rows; the list is the rest of them, round-robin so
     * no single catalogue buries the others.
     */
    private fun runServerSearch(q: String) {
        serverSearchJob?.cancel()
        _searchScrollReset.value += 1
        // Every enabled Jellyfin and Plex server.
        val servers = SourceRegistry.active()
        if (servers.isEmpty()) {
            _serverResults.value = UiState.Error(text(R.string.search_servers_none))
            return
        }
        _serverResults.value = UiState.Loading
        serverSearchJob = viewModelScope.launch {
            val perServer = coroutineScope {
                servers.map { server ->
                    async {
                        withTimeoutOrNull(SERVER_SEARCH_TIMEOUT_MS) {
                            runCatching { server.search(q, limit = SERVER_SEARCH_LIMIT) }.getOrDefault(emptyList())
                        } ?: emptyList()
                    }
                }.map { it.await() }
            }
            val merged = buildList {
                val longest = perServer.maxOfOrNull { it.size } ?: 0
                for (i in 0 until longest) perServer.forEach { rows -> rows.getOrNull(i)?.let(::add) }
            }
            _serverResults.value = UiState.Success(merged)
        }
    }

    /**
     * Points the Search tab at the library or at the servers.
     *
     * The query carries over: whatever is in the field is answered again by
     * the source just picked, so flipping is a way to compare the two rather
     * than a reset.
     */
    fun setSearchSource(source: SearchSource) {
        if (_searchSource.value == source) return
        _searchSource.value = source
        _searchScrollReset.value += 1
        when (source) {
            SearchSource.LIBRARY -> loadLibrarySongs()
            SearchSource.SERVERS -> submitSearch()
        }
    }

    /**
     * Reads the Local Music folder for the Library source. Re-read on every
     * switch to it, so files added since — or a permission granted since —
     * are in the next answer; the last list stays up meanwhile.
     */
    fun loadLibrarySongs() {
        viewModelScope.launch {
            val context = getApplication<Application>()
            if (AppSettings.localMusicScanMode.value == LocalMusicScanMode.NOT_CONFIGURED) {
                _librarySongs.value = UiState.Error(text(R.string.local_not_scanned_yet))
                return@launch
            }
            val useLegacy = LocalStorageVolumes.shouldUseLegacyScan(
                context,
                AppSettings.localLegacyScanMode.value,
            )
            val hasSaf = AppSettings.localMusicScanMode.value == LocalMusicScanMode.SPECIFIC_FOLDERS &&
                AppSettings.localMusicFolders.value.any { it.isTreeUri }
            _librarySongs.value = if (!LocalMediaRepository.hasStoragePermission(context) && !hasSaf && !useLegacy) {
                UiState.Error(text(R.string.storage_required_read))
            } else {
                runCatching { LocalMediaRepository.getLocalMusic(context) }.fold(
                    onSuccess = { songs ->
                        if (songs.isEmpty()) UiState.Error(text(R.string.no_local_audio_found))
                        else UiState.Success(songs)
                    },
                    onFailure = { UiState.Error(text(R.string.no_local_audio_found)) },
                )
            }
        }
    }

    companion object {
        fun browseTypeOf(browseId: String, fallback: BrowseType = BrowseType.OTHER): BrowseType = when {
            // Built for playlists, but an album downloaded whole opens through
            // the same prefix, and its page should read as the album it is.
            ServerPages.isServerPage(browseId) -> ServerPages.typeOf(browseId)
            browseId.startsWith(Downloads.PLAYLIST_PREFIX) ->
                Downloads.recordIdOf(browseId)
                    ?.let { Downloads.collections.value[it] }
                    ?.takeIf { !it.playlist }
                    ?.let { BrowseType.ALBUM }
                    ?: BrowseType.PLAYLIST
            browseId.startsWith(LocalGroups.PREFIX) -> LocalGroups.typeOf(browseId) ?: fallback
            browseId.startsWith(OfflinePlaylists.PREFIX) -> BrowseType.PLAYLIST
            TopPicks.isPick(browseId) -> BrowseType.PLAYLIST
            else -> fallback
        }

        /** Enough to scroll back through a few weeks without reading years of months. */
        private const val HISTORY_LIMIT = 200

        private const val SERVER_SEARCH_TIMEOUT_MS = 12_000L
        private const val SERVER_SEARCH_LIMIT = 20
    }

    /**
     * A remote file library behind a `local:` page: how to list it and what
     * an empty listing says. One entry per library keeps the detail loader,
     * the refresher and the queue collector from each repeating the switch —
     * a third library adds one line here and nothing anywhere else.
     */
    private data class RemoteLibrary(
        val emptyRes: Int,
        val songs: suspend () -> List<Song>,
    )

    private fun remoteLibrary(browseId: String): RemoteLibrary? = when (browseId) {
        WebDavConfig.BROWSE_ID ->
            RemoteLibrary(
                R.string.webdav_empty,
                WebDavRepository::getSongs,
            )
        SmbConfig.BROWSE_ID ->
            RemoteLibrary(
                R.string.smb_empty,
                SmbRepository::getSongs,
            )
        else -> null
    }

    private suspend fun remoteSongsState(remote: RemoteLibrary): UiState<List<Song>> =
        RemoteListing.state(runCatching { remote.songs() }, text(remote.emptyRes))

    /**
     * Re-reads an open remote-library page after its server settings change.
     * A no-op when the page isn't open — the next visit lists fresh anyway.
     */
    private fun reloadRemoteDetail(browseId: String) {
        if (_detailStack.value.any { page -> page.browseId == browseId }) {
            reloadLocalDetail(browseId)
        }
    }

    /**
     * Opens the page [browseId] names. Everything the app can open lives on this
     * device or a file server; an id from an online catalogue an earlier version
     * had opens its downloaded copy, or says there is nothing there.
     */
    fun openDetail(
        browseId: String,
        title: String,
        subtitle: String = "",
        thumbnailUrl: String? = null,
        type: BrowseType = BrowseType.OTHER,
    ) {
        // A fast double tap used to push two identical loading pages. The page is
        // pushed synchronously, so this closes that window without suppressing a
        // deliberate revisit after the first page loads.
        if (_detailStack.value.lastOrNull()?.let {
                it.browseId == browseId && it.songs is UiState.Loading
            } == true
        ) return
        _detailStack.value += DetailPage(
            browseId = browseId,
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumbnailUrl,
            songs = UiState.Loading,
            type = browseTypeOf(browseId, type),
        )
        if (ServerPages.isServerPage(browseId)) {
            openServerPage(browseId)
            return
        }
        viewModelScope.launch {
            var artwork: String? = null
            var name: String? = null
            var credit: String? = null
            LocalPlaylistStore.getPlaylist(browseId)?.let { playlist ->
                name = playlist.title
                credit = getApplication<Application>().getString(R.string.local_playlist_subtitle, playlist.songs.size)
                artwork = playlist.songs.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl
            }
            // Named by the store rather than by whatever opened it, which
            // may be a "Playing from" label from before a rename.
            OfflinePlaylists.get(browseId)?.let { pl ->
                name = pl.title
                pl.customCoverUrl()?.let { artwork = it }
            }
            val state = localPageState(browseId)
                ?: downloadedCopyOf(browseId).takeIf { it.isNotEmpty() }?.let { UiState.Success(it) }
                ?: UiState.Error(text(R.string.no_tracks_here))
            // Reopened by id alone — the player's "Playing from" — a page off
            // the device arrives with only its title. It takes the cover and
            // credit its own card had instead.
            if (state is UiState.Success) {
                val record = Downloads.recordIdOf(browseId)?.let { Downloads.collections.value[it] }
                val group = LocalGroups.groupOf(
                    browseId, state.data,
                    if (LocalGroups.isDirectory(browseId)) {
                        LocalStorageVolumes.externalDisplayLabels(getApplication())
                    } else emptyMap(),
                    text(R.string.local_storage_external),
                )
                if (thumbnailUrl == null && artwork == null) artwork = record?.thumbnailUrl ?: group?.thumbnailUrl
                if (subtitle.isBlank() && credit == null) credit = (record?.subtitle ?: group?.subtitle)?.ifBlank { null }
            }
            // Update by id — the user may have pushed another page meanwhile.
            _detailStack.value = _detailStack.value.map {
                if (it.browseId == browseId && it.songs is UiState.Loading) {
                    it.copy(
                        songs = state,
                        thumbnailUrl = artwork ?: it.thumbnailUrl,
                        title = name ?: it.title,
                        subtitle = credit ?: it.subtitle,
                    )
                } else {
                    it
                }
            }
        }
    }

    /**
     * Fills a media server's page, already pushed as loading: the first page
     * of songs with the carousels above it, then the rest of the songs a page
     * at a time while the page stays open, up to [ServerPages.MAX_SONGS]. A
     * later page that fails just ends the list where it is.
     */
    private fun openServerPage(browseId: String) {
        serverPageJobs.remove(browseId)?.cancel()
        serverPageJobs[browseId] = viewModelScope.launch {
            loadServerPage(browseId)
        }.also { job -> job.invokeOnCompletion { if (serverPageJobs[browseId] === job) serverPageJobs.remove(browseId) } }
    }

    /** The loaders of open server pages, by page id, so reopening a page restarts its own rather than running two. Main thread only. */
    private val serverPageJobs = mutableMapOf<String, Job>()

    private suspend fun loadServerPage(browseId: String) {
        val result = ServerPages.first(browseId, ::serverSectionTitle)
        val listing = result?.getOrNull()
        val state: UiState<List<Song>> = when {
            result == null -> UiState.Error(text(R.string.no_tracks_here))
            listing == null -> UiState.Error(
                result.exceptionOrNull()?.message?.takeIf(String::isNotBlank) ?: text(R.string.server_empty),
            )
            listing.songs.isEmpty() && listing.sections.isEmpty() -> UiState.Error(text(R.string.server_empty))
            else -> UiState.Success(listing.songs)
        }
        val node = ServerPages.parse(browseId)?.second
        _detailStack.value = _detailStack.value.map { page ->
            if (page.browseId != browseId || page.songs !is UiState.Loading) return@map page
            page.copy(
                songs = state,
                sections = listing?.sections.orEmpty(),
                title = listing?.title ?: page.title,
                // An artist keeps "Artist" and the front page its server kind;
                // an album says who made it and a playlist how long it is.
                subtitle = when {
                    listing == null || node == BrowseNode.Root || node is BrowseNode.Artist -> page.subtitle
                    node is BrowseNode.Playlist -> (listing.total ?: listing.songs.size).let { count ->
                        getApplication<Application>().resources.getQuantityString(R.plurals.song_count_plural, count, count)
                    }
                    else -> listing.subtitle.orEmpty()
                },
                thumbnailUrl = page.thumbnailUrl ?: listing?.artwork,
            )
        }
        val total = listing?.total ?: return
        var loaded = listing.songs.size
        while (loaded in 1 until minOf(total, ServerPages.MAX_SONGS)) {
            if (_detailStack.value.none { it.browseId == browseId }) return
            val more = ServerPages.more(browseId, loaded).getOrNull().orEmpty()
            if (more.isEmpty()) return
            val before = loaded
            loaded += more.size
            // Only onto a copy of the page that holds exactly what was read so
            // far: the same page opened twice on the stack is filled by its own
            // loader, never twice by this one.
            _detailStack.value = _detailStack.value.map { page ->
                val shown = (page.songs as? UiState.Success)?.data
                if (page.browseId == browseId && shown?.size == before) page.copy(songs = UiState.Success(shown + more)) else page
            }
        }
    }

    private fun serverSectionTitle(node: BrowseNode): String = text(
        when (node) {
            BrowseNode.Artists -> R.string.artists
            BrowseNode.Playlists -> R.string.playlists
            else -> R.string.albums
        },
    )

    /**
     * Pushes one album, playlist or artist out of a device folder as a page of
     * its own, with the rows the folder already had in hand — so it opens on
     * its tracks rather than on a skeleton while the folder is read again.
     * [reloadLocalDetail] keeps it current from there, like any `local:` page.
     */
    fun openLocalGroup(group: LocalGroup) {
        if (_detailStack.value.lastOrNull()?.browseId == group.browseId) return
        _detailStack.value += DetailPage(
            browseId = group.browseId,
            title = group.title,
            subtitle = group.subtitle,
            thumbnailUrl = group.thumbnailUrl,
            songs = if (group.songs.isEmpty()) UiState.Error(text(R.string.no_tracks_here)) else UiState.Success(group.songs),
            type = group.type,
        )
    }

    /**
     * A Library category (`local:cat:<TAB>`) as the root of a tab of its own — Playlists or
     * Folders in the floating bar — built from Library's [root] so it follows the same
     * library. The same page object for as long as [root] is the same, so a tab's page is
     * not rebuilt on every recomposition.
     */
    fun categoryRoot(tab: LocalFolderTab, root: DetailPage): DetailPage {
        categoryRoots[tab]?.takeIf { it.first === root }?.let { return it.second }
        val title = when (tab) {
            LocalFolderTab.PLAYLISTS -> text(R.string.playlists)
            LocalFolderTab.FOLDERS -> text(R.string.folders)
            else -> root.title
        }
        val page = root.copy(browseId = tab.categoryBrowseId(), title = title, subtitle = "")
        categoryRoots[tab] = root to page
        return page
    }

    private val categoryRoots = mutableMapOf<LocalFolderTab, Pair<DetailPage, DetailPage>>()

    /** Opens a Walkman Hub category (`local:cat:<TAB>`) on the navigation stack. */
    fun openLocalCategory(tab: LocalFolderTab, title: String) {
        val id = tab.categoryBrowseId()
        val currentSongs = LocalLibraryIndex.songs.value
        val page = DetailPage(
            browseId = id,
            title = title,
            subtitle = "",
            thumbnailUrl = null,
            songs = UiState.Success(currentSongs),
            type = BrowseType.PLAYLIST,
        )
        _detailStack.update { stack ->
            val top = stack.lastOrNull()?.browseId
            when {
                top == id -> stack
                top?.startsWith(LocalFolderTab.CATEGORY_PREFIX) == true ->
                    stack.dropLast(1) + page
                else -> stack + page
            }
        }
    }

    /** Renames an open page in place — a device playlist, whose title is the store's. */
    fun retitleDetail(browseId: String, title: String) {
        if (title.isBlank()) return
        _detailStack.value = _detailStack.value.map { if (it.browseId == browseId) it.copy(title = title) else it }
    }

    fun refreshLocalLibrary() {
        val context = getApplication<Application>()
        if (AppSettings.localMusicScanMode.value == LocalMusicScanMode.NOT_CONFIGURED) return
        LocalLibraryIndex.startScan(context, forceFull = false)
    }

    fun refreshLocalLibraryIfConfigured() {
        LocalLibraryIndex.refreshIfConfigured(getApplication())
    }

    fun forceFullLocalRescan() {
        val context = getApplication<Application>()
        if (AppSettings.localMusicScanMode.value == LocalMusicScanMode.NOT_CONFIGURED) return
        LocalLibraryIndex.startScan(context, forceFull = true)
    }

    fun startLocalScanAll() {
        val context = getApplication<Application>()
        AppSettings.setLocalMusicScanMode(LocalMusicScanMode.ALL_FOLDERS)
        LocalLibraryIndex.startScan(context, forceFull = false, restart = true)
    }

    fun startLocalScanFolders(
        mode: LocalMusicScanMode,
        folders: List<LocalScanFolder>,
        excluded: List<LocalScanFolder>,
    ) {
        val context = getApplication<Application>()
        AppSettings.setLocalMusicFolders(folders)
        AppSettings.setLocalMusicExcludedFolders(excluded)
        AppSettings.setLocalMusicScanMode(mode)
        LocalLibraryIndex.startScan(context, forceFull = false, restart = true)
    }

    fun cancelLocalScan() {
        LocalLibraryIndex.cancelScan()
    }

    fun clearLocalLibrary() {
        viewModelScope.launch {
            LocalLibraryIndex.clearLibrary(getApplication())
            _librarySongs.value = UiState.Error(text(R.string.local_not_scanned_yet))
            _localRootPage.value = _localRootPage.value.copy(songs = UiState.Success(emptyList()))
            _detailStack.value = _detailStack.value.map { page ->
                if (page.browseId == "local:all") page.copy(songs = UiState.Success(emptyList())) else page
            }
        }
    }

    fun reloadLocalDetail(browseId: String) {
        viewModelScope.launch {
            val state = localPageState(browseId) ?: return@launch
            if (browseId == "local:all") {
                _localRootPage.value = _localRootPage.value.copy(songs = state)
            }
            _detailStack.value = _detailStack.value.map {
                if (it.browseId == browseId) {
                    it.copy(songs = state)
                } else it
            }
        }
    }

    /**
     * The listing behind a page whose tracks come from this device or a file
     * server — a device folder, a release downloaded whole,
     * a playlist in the app's own store, a remote library, or one album or
     * artist grouped out of a folder — or null for every other page.
     *
     * The one place each of those is read, so opening a page, refreshing it
     * and queueing it from a menu can't disagree about what is on it.
     */
    private suspend fun localPageState(browseId: String): UiState<List<Song>>? {
        val context = getApplication<Application>()
        fun nonEmpty(songs: List<Song>, empty: () -> String): UiState<List<Song>> =
            if (songs.isEmpty()) UiState.Error(empty()) else UiState.Success(songs)

        if (OfflinePlaylists.isOfflinePlaylist(browseId)) {
            // A playlist deleted while its page was still reachable — from
            // "Playing from", say — is an empty page.
            val playlist = OfflinePlaylists.get(browseId) ?: return UiState.Error(text(R.string.no_tracks_here))
            val indexed = LocalMediaRepository.getLocalMusic(context).associateBy { it.localUri }
            val present = LocalMediaRepository.present(context, playlist.songs)
            return nonEmpty(present.map { song ->
                indexed[song.localUri]?.let { row ->
                    song.copy(thumbnailUrl = row.thumbnailUrl, localAlbumArtist = row.localAlbumArtist,
                        localDiscNumber = row.localDiscNumber, localAlbumArtwork = row.localAlbumArtwork)
                } ?: song
            }) {
                text(if (playlist.isLiked) R.string.offline_liked_empty else R.string.offline_playlist_empty)
            }
        }
        LocalPlaylistStore.getPlaylist(browseId)?.let { playlist ->
            return nonEmpty(playlist.songs) { text(R.string.spotify_import_empty_playlist) }
        }
        if (TopPicks.isPick(browseId)) {
            return nonEmpty(TopPicksStore.songsOf(context, browseId)) { text(R.string.no_tracks_here) }
        }
        remoteLibrary(browseId)?.let { return remoteSongsState(it) }
        LocalGroups.folderOf(browseId)?.let { folderId ->
            // Read off a fresh listing of the folder it came from: a grouping
            // has nothing of its own to read, and whatever the folder says
            // when it can't be listed is what this page says too.
            return when (val folder = localPageState(folderId)) {
                is UiState.Success -> nonEmpty(withContext(Dispatchers.Default) { LocalGroups.songsOf(browseId, folder.data) }) { text(R.string.no_tracks_here) }
                null -> UiState.Error(text(R.string.no_tracks_here))
                else -> folder
            }
        }
        return when {
            Downloads.recordIdOf(browseId) != null ->
                nonEmpty(downloadedPlaylist(browseId)) { text(R.string.downloaded_playlist_empty) }
            browseId == "local:downloads" ->
                nonEmpty(Downloads.getDownloadedSongs(context)) { "No downloaded tracks" }
            browseId == CACHE_FOLDER_BROWSE_ID -> cachedSongsState()
            browseId == "local:all" || LocalFolderTab.fromCategoryBrowseId(browseId) != null -> {
                val mode = AppSettings.localMusicScanMode.value
                if (mode == LocalMusicScanMode.NOT_CONFIGURED) {
                    UiState.Success(emptyList())
                } else {
                    val current = LocalMediaRepository.getLocalMusic(context)
                    if (current.isNotEmpty() || LocalLibraryIndex.progress.value.isActive) {
                        UiState.Success(current)
                    } else {
                        val useLegacy = LocalStorageVolumes.shouldUseLegacyScan(
                            context,
                            AppSettings.localLegacyScanMode.value,
                        )
                        val hasSaf = mode == LocalMusicScanMode.SPECIFIC_FOLDERS &&
                            AppSettings.localMusicFolders.value.any { it.isTreeUri }
                        if (LocalMediaRepository.hasStoragePermission(context) || hasSaf || useLegacy) {
                            UiState.Success(emptyList())
                        } else {
                            UiState.Error(text(R.string.storage_required_read))
                        }
                    }
                }
            }
            else -> null
        }
    }

    /**
     * The tracks of the downloaded playlist [browseId] names that are still on
     * disk, in the order the playlist had.
     *
     * The download record already names those files, so opening this page must
     * not scan every unrelated download first. [Downloads.getCollectionSongs]
     * verifies only this collection and still collapses aliases that point to
     * the same saved file.
     *
     * Empty is the honest answer for a record whose files have all been deleted
     * from under it, and callers turn that into an empty-state message rather than
     * into a blank page.
     */
    private suspend fun downloadedPlaylist(browseId: String): List<Song> {
        val id = Downloads.recordIdOf(browseId) ?: return emptyList()
        return Downloads.getCollectionSongs(getApplication(), id)
    }

    /**
     * The downloaded copy of the release an online catalogue called [browseId],
     * if there is one. A playlist is filed under whichever id it was downloaded from,
     * which may or may not carry the `VL` its page id does.
     */
    private suspend fun downloadedCopyOf(browseId: String): List<Song> {
        val bare = browseId.removePrefix("VL")
        val id = Downloads.collections.value.keys.firstOrNull { it.removePrefix("VL") == bare } ?: return emptyList()
        return Downloads.getCollectionSongs(getApplication(), id)
    }

    /**
     * The Cached songs folder: the server tracks the song cache is holding, most recently played first. See [AudioCache.cachedSongs].
     */
    private suspend fun cachedSongsState(): UiState<List<Song>> {
        val songs = AudioCache.cachedSongs().map { it.song }
        return if (songs.isEmpty()) UiState.Error(text(R.string.cached_songs_empty)) else UiState.Success(songs)
    }

    /**
     * An album's track listing doesn't repeat the cover on every row — the
     * page carries it once — so rows can arrive with no artwork and stay blank
     * through to the queue and the notification. Fall back to the page's.
     */
    private fun List<Song>.withArtwork(fallback: String?): List<Song> {
        if (fallback == null) return this
        return map { if (it.thumbnailUrl == null) it.copy(thumbnailUrl = fallback) else it }
    }

    /** What kind of page a card opens, for the menus that ask before offering to queue it. */
    fun browseTypeOf(browseId: String, fallback: BrowseType = BrowseType.OTHER): BrowseType =
        Companion.browseTypeOf(browseId, fallback)

    /**
     * Every track behind an album or playlist, handed to [onResult] once it is
     * all in.
     *
     * What a long-press on a card is acting on. A card has nothing but a browse
     * id — its page was never opened, so there is no track list anywhere to
     * read.
     *
     * Runs in [viewModelScope], not the caller's: the sheet the tap came from
     * closes immediately, and the read must not be abandoned because of it.
     */
    fun collectSongs(
        browseId: String,
        artworkFallback: String? = null,
        onResult: (Result<List<Song>>) -> Unit,
    ) {
        viewModelScope.launch {
            // A server album, artist, playlist or front page: all its songs.
            ServerPages.all(browseId)?.let { songs ->
                onResult(songs.map { it.withArtwork(artworkFallback) })
                return@launch
            }
            val result = when (val state = localPageState(browseId)) {
                is UiState.Success -> Result.success(state.data)
                is UiState.Error -> Result.failure(IllegalStateException(state.message))
                UiState.Loading -> Result.failure(IllegalStateException(text(R.string.no_tracks_here)))
                null -> downloadedCopyOf(browseId).takeIf { it.isNotEmpty() }?.let { Result.success(it) }
                    ?: Result.failure(IllegalStateException(text(R.string.no_tracks_here)))
            }
            onResult(result.map { it.withArtwork(artworkFallback) })
        }
    }

    /** Pops one page; returns false when there was nothing to pop. */
    fun closeDetail(): Boolean {
        val stack = _detailStack.value
        if (stack.isEmpty()) return false
        _detailStack.value = stack.dropLast(1)
        navigator.onDetailStackShrunk(_detailStack.value.size)
        return true
    }

    private fun text(id: Int): String = getApplication<Application>().getString(id)
}

/** How long Cider's own lyrics are waited for before the others are asked as well. */
private const val CIDER_LYRICS_WAIT_MS = 6_000L

/**
 * What one lyrics lookup for the playing track was made under. The order picks
 * a different answer from the same providers, so a change in it is a new
 * lookup, as switching a source on or off is.
 */
internal fun lyricsLookupKey(
    videoId: String,
    sources: Set<LyricsSource>,
    order: List<LyricsSource>,
): List<Any> = listOf(videoId, sources, order)
