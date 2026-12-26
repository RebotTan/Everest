package io.github.rebottan.everest.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.*
import androidx.navigation3.ui.NavDisplay
import io.github.rebottan.everest.R
import io.github.rebottan.everest.XmApplication
import io.github.rebottan.everest.account.AccountViewModel
import io.github.rebottan.everest.browse.AlbumViewModel
import io.github.rebottan.everest.browse.AllAlbumsViewModel
import io.github.rebottan.everest.browse.AnchorViewModel
import io.github.rebottan.everest.browse.CategoriesViewModel
import io.github.rebottan.everest.browse.CategoryAlbumsViewModel
import io.github.rebottan.everest.browse.DiscoverViewModel
import io.github.rebottan.everest.browse.RankingsViewModel
import io.github.rebottan.everest.browse.RouteStores
import io.github.rebottan.everest.browse.SearchViewModel
import io.github.rebottan.everest.core.account.AccountsState
import io.github.rebottan.everest.core.designsystem.*
import io.github.rebottan.everest.core.download.DownloadState
import io.github.rebottan.everest.core.media.PlaybackArbiter
import io.github.rebottan.everest.core.media.PlaybackController
import io.github.rebottan.everest.core.media.PlaybackPhase
import io.github.rebottan.everest.core.model.CategoryChannel
import io.github.rebottan.everest.core.model.CategoryGroup
import io.github.rebottan.everest.core.model.HotWord
import io.github.rebottan.everest.core.model.Playable
import io.github.rebottan.everest.core.protocol.XmlyTranscript
import io.github.rebottan.everest.core.speech.TranscriptManager
import io.github.rebottan.everest.download.DownloadActions
import io.github.rebottan.everest.download.DownloadsViewModel
import io.github.rebottan.everest.library.CommentActions
import io.github.rebottan.everest.library.LibraryActions
import io.github.rebottan.everest.library.LibraryViewModel
import io.github.rebottan.everest.settings.AppLanguage
import io.github.rebottan.everest.settings.ThemeColors
import io.github.rebottan.everest.settings.ThemeMode
import io.github.rebottan.everest.settings.setAppLanguage
import io.github.rebottan.everest.speech.AutoTranscriptCoordinator
import io.github.rebottan.everest.ui.components.LocalAppSnackbar
import io.github.rebottan.everest.ui.components.LocalAppSnackbarScope
import io.github.rebottan.everest.ui.components.LocalDockHeight
import io.github.rebottan.everest.ui.components.LocalHideBackNavigation
import io.github.rebottan.everest.ui.components.LocalOpenAiSettings
import io.github.rebottan.everest.ui.components.LocalPlaybackRunning
import io.github.rebottan.everest.ui.components.UpdateDialogs
import io.github.rebottan.everest.ui.screens.*
import io.github.rebottan.everest.update.UpdateService
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
fun XmApp(
    requestPlayer: Boolean = false,
    consumeRequest: () -> Unit = {},
) {
    val application = LocalContext.current.applicationContext as XmApplication
    val accounts: AccountViewModel = viewModel(
        factory = AccountViewModel.factory(application.accounts, application.login, application.playback, application.profile),
    )
    val discover: DiscoverViewModel = viewModel(factory = DiscoverViewModel.factory(application.home, application.browse, application.accounts))
    val search: SearchViewModel = viewModel(factory = SearchViewModel.factory(application.search, application.discovery, application.searchHistory))
    val allAlbums: AllAlbumsViewModel = viewModel(factory = AllAlbumsViewModel.factory(application.browse))
    val categories: CategoriesViewModel = viewModel(factory = CategoriesViewModel.factory(application.discovery))
    val categoryAlbums: CategoryAlbumsViewModel = viewModel(factory = CategoryAlbumsViewModel.factory(application.discovery))
    val rankings: RankingsViewModel = viewModel(factory = RankingsViewModel.factory(application.discovery))
    val library: LibraryViewModel = viewModel(
        factory = LibraryViewModel.factory(
            application.listens, application.bookmarks, application.accounts, application.history,
            application.library, application.anchor, application.libraryActions, application.bookmarkNames,
        ),
    )
    val downloads: DownloadsViewModel = viewModel(factory = DownloadsViewModel.factory(application.downloads))
    var selected by rememberSaveable { mutableStateOf(Destination.Discover) }
    // Album and anchor pages live as long as their route is on the stack.
    val routeStores: RouteStores = viewModel()
    val albumPage: @Composable (AppRoute.AlbumPage) -> AlbumViewModel = { route ->
        viewModel(
            viewModelStoreOwner = routeStores.owner(route.contentKey),
            factory = AlbumViewModel.factory(route.albumId, application.album, application.accounts, application.libraryActions, application.downloadActions, application.listens),
        )
    }
    val anchorPage: @Composable (AppRoute.AnchorPage) -> AnchorViewModel = { route ->
        viewModel(viewModelStoreOwner = routeStores.owner(route.contentKey), factory = AnchorViewModel.factory(route, application.anchor, application.accounts, application.libraryActions))
    }
    val running by remember(application) {
        application.arbiter.nowPlaying.map { it.phase == PlaybackPhase.Playing }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(false)
    val appSnackbar = remember { SnackbarHostState() }
    val appScope = rememberCoroutineScope()
    CompositionLocalProvider(
        LocalPlaybackRunning provides running,
        LocalAppSnackbar provides appSnackbar,
        LocalAppSnackbarScope provides appScope,
    ) {
        XmAppContent(
            selected = selected,
            onSelect = { selected = it },
            accounts = accounts,
            discover = discover,
            search = search,
            allAlbums = allAlbums,
            categories = categories,
            categoryAlbums = categoryAlbums,
            rankings = rankings,
            albumPage = albumPage,
            anchorPage = anchorPage,
            onRoutePopped = routeStores::remove,
            playback = application.playback,
            library = library,
            downloads = downloads,
            downloadActions = application.downloadActions,
            transcript = application.transcript,
            speech = application.speech,
            transcriptCoordinator = application.autoTranscript,
            libraryActions = application.libraryActions,
            comments = application.commentActions,
            arbiter = remember(application) { application.arbiter },
            requestPlayer = requestPlayer,
            consumeRequest = consumeRequest,
            updates = application.updates,
        )
    }
}

@Composable
internal fun XmAppContent(
    selected: Destination,
    onSelect: (Destination) -> Unit,
    accounts: AccountViewModel? = null,
    discover: DiscoverViewModel? = null,
    search: SearchViewModel? = null,
    allAlbums: AllAlbumsViewModel? = null,
    categories: CategoriesViewModel? = null,
    categoryAlbums: CategoryAlbumsViewModel? = null,
    rankings: RankingsViewModel? = null,
    albumPage: @Composable (AppRoute.AlbumPage) -> AlbumViewModel? = { null },
    anchorPage: @Composable (AppRoute.AnchorPage) -> AnchorViewModel? = { null },
    onRoutePopped: (Any) -> Unit = {},
    playback: PlaybackController? = null,
    library: LibraryViewModel? = null,
    transcript: XmlyTranscript? = null,
    speech: TranscriptManager? = null,
    transcriptCoordinator: AutoTranscriptCoordinator? = null,
    libraryActions: LibraryActions? = null,
    comments: CommentActions? = null,
    downloads: DownloadsViewModel? = null,
    downloadActions: DownloadActions? = null,
    updates: UpdateService? = null,
    arbiter: PlaybackArbiter? = null,
    requestPlayer: Boolean = false,
    consumeRequest: () -> Unit = {},
) {
    val stack = rememberNavBackStack(AppRoute.Home)
    val navigator = remember(stack, accounts) {
        AccountNavigator(stack) { removed ->
            when (removed) {
                is AppRoute.ImportLogin -> accounts?.closeImport()
                AppRoute.PhoneLogin -> accounts?.closePhone()
                AppRoute.Search, is AppRoute.AllAlbums, is AppRoute.CategoryAlbums, is AppRoute.HotRanking,
                is AppRoute.AlbumPage, is AppRoute.AnchorPage, AppRoute.Player,
                AppRoute.Recent, is AppRoute.LibraryPage, AppRoute.LibrarySearch,
                AppRoute.Downloads, AppRoute.AiSettings, AppRoute.Appearance, AppRoute.ListenSettings,
                AppRoute.SpeechGlossaries, AppRoute.Backup, AppRoute.About,
                is AppRoute.Licenses -> Unit
                else -> accounts?.clearError()
            }
        }
    }
    // Keep the underlying page, bottom bar and mini player untouched while the player overlays them.
    val pages = stack.filterNot { it == AppRoute.Player }
    val isHome = pages.lastOrNull() == AppRoute.Home
    val isPlayer = stack.lastOrNull() == AppRoute.Player
    val stateHolder = rememberSaveableStateHolder()
    val security = rememberSensitiveWindow()
    val accountState = accounts?.accounts?.collectAsStateWithLifecycle()?.value ?: AccountsState.Ready(emptyList())
    val hotWords = search?.state?.collectAsStateWithLifecycle()?.value?.hotWords.orEmpty()
    val holding = arbiter?.nowPlaying?.collectAsStateWithLifecycle()?.value
    val shownTrack = (holding?.item as? Playable.Episode)?.track?.id
    val trackFlow = remember(playback) { playback?.state?.map { it.selection?.track?.id }?.distinctUntilChanged() }
    val playingTrack = if (arbiter != null) shownTrack else trackFlow?.collectAsStateWithLifecycle(null)?.value
    val nowPlaying = NowPlaying(trackId = playingTrack)

    val tabOrder = Destination.entries
    val firstTab = Destination.Discover
    BackHandler(enabled = !isPlayer && isHome && selected != firstTab) { onSelect(firstTab) }
    LaunchedEffect(accounts?.importCompleted) {
        if (accounts?.importCompleted == true) {
            navigator.authenticated()
            accounts.consumeImport()
        }
    }
    fun openPhone() {
        if (!navigator.push(AppRoute.PhoneLogin)) return
        accounts?.clearError()
    }
    fun openSearch() {
        if (!navigator.push(AppRoute.Search)) return
        search?.clear()
    }
    fun openAllAlbums(categoryId: Int) {
        if (!navigator.push(AppRoute.AllAlbums(categoryId))) return
        allAlbums?.start(categoryId)
    }
    fun openCategory(group: CategoryGroup, channel: CategoryChannel?) {
        if (!navigator.push(AppRoute.CategoryAlbums(group.id, group.title, channel?.relationMetadataValueId, channel?.title))) return
        categoryAlbums?.start(group.id, channel?.relationMetadataValueId)
    }
    fun openAlbum(albumId: String) {
        navigator.push(AppRoute.AlbumPage(albumId))
    }
    fun openAnchor(uid: String) {
        navigator.push(AppRoute.AnchorPage(uid))
    }
    fun openAlbumAnchor(albumId: String, uid: String?) {
        if (uid != null) openAnchor(uid)
        else navigator.push(AppRoute.AnchorPage(albumId, resolveFromAlbum = true))
    }
    fun openPlayer() {
        if (stack.lastOrNull() == AppRoute.Player) return
        // An older saved stack may have left the player under an account page.
        stack.remove(AppRoute.Player)
        navigator.push(AppRoute.Player)
    }
    LaunchedEffect(requestPlayer) {
        if (requestPlayer) {
            if (holding?.active == true) openPlayer()
            consumeRequest()
        }
    }
    val links = DiscoverLinks(::openSearch, ::openAllAlbums, { navigator.push(AppRoute.HotRanking(it)) }, ::openCategory, ::openAlbum, ::openAnchor)
    fun playSaved(albumId: String, trackId: String, positionMs: Long) {
        playback?.playSaved(albumId, trackId, positionMs, seekIfLoaded = true)
    }
    fun playHistoryEpisode(albumId: String, trackId: String, positionMs: Long) {
        playback?.playSaved(albumId, trackId, positionMs, seekIfLoaded = false)
    }
    val libraryLinks = LibraryLinks(
        onOpenAlbum = ::openAlbum,
        onPlay = ::playHistoryEpisode,
        onOpenRecent = { navigator.push(AppRoute.Recent) },
        onOpenSection = { navigator.push(AppRoute.LibraryPage(it.name)) },
        onSearch = { navigator.push(AppRoute.LibrarySearch) },
        onLogin = ::openPhone,
    )
    val libraryTab: @Composable () -> Unit = {
        if (library != null) {
            LibraryScreen(library, accountState.hasAccounts, nowPlaying, libraryLinks)
        }
    }
    fun openImport(identity: String? = null) {
        val wasImport = stack.lastOrNull() is AppRoute.ImportLogin
        if (!navigator.push(AppRoute.ImportLogin(identity))) return
        if (!wasImport) accounts?.beginImport()
    }
    fun openAiSettingsFromAnywhere() {
        stack.remove(AppRoute.Player)
        navigator.push(AppRoute.AiSettings, bypassCooldown = true)
    }

    val spatial = rememberPageSlideSpec()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    var dockHeight by remember { mutableStateOf(0.dp) }
    var railExpandedOverride by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val routeDecorator = remember(onRoutePopped) {
        NavEntryDecorator<NavKey>(onPop = onRoutePopped) { entry ->
            CompositionLocalProvider(LocalDockHeight provides dockHeight) { entry.Content() }
        }
    }
    ProvideWindowAdaptiveSpec {
        val windowSpec = LocalWindowSpec.current
        val bottomBar = !windowSpec.useSideNav
        val railExpanded = railExpandedOverride ?: windowSpec.expandRailByDefault
        CompositionLocalProvider(
            LocalOpenAiSettings provides ::openAiSettingsFromAnywhere,
        ) {
            Box(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxSize()) {
                    if (windowSpec.useSideNav) {
                        TabletNavigationRail(
                            destinations = tabOrder,
                            selected = selected,
                            onSelect = { target ->
                                if (!isHome) stack.removeAll { it != AppRoute.Home }
                                onSelect(target)
                            },
                            expanded = railExpanded,
                            canExpand = windowSpec.canExpandRail,
                            onToggleExpanded = { railExpandedOverride = !railExpanded },
                        )
                    }
                    // Each route reserves space at the end of its scrollable content, never below the viewport.
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .then(
                                if (windowSpec.useSideNav) {
                                    Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
                                } else {
                                    Modifier
                                },
                            )
                            .imePadding(),
                    ) {
                        val density = LocalDensity.current
                        val bottomInset = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
                        NavDisplay(
                            backStack = pages,
                            onBack = { if (!isPlayer) navigator.pop() },
                            modifier = Modifier.fillMaxSize()
                                .consumeWindowInsets(bottomInset)
                                .clipToBounds(),
                            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), routeDecorator),
                            transitionSpec = { openTransform(direction, spatial, effects) },
                            // Back, by gesture from either edge or by button, is the opening slide in reverse (see BackMotion.kt).
                            popTransitionSpec = { backTransform(direction, spatial, effects) },
                            predictivePopTransitionSpec = { backTransform(direction, spatial, effects) },
                            entryProvider = entryProvider {
                                entry<AppRoute.Home> {
                                    Surface(Modifier.fillMaxSize()) {
                                        Crossfade(selected, animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(), label = "tab") { tab ->
                                            val meDetailPane: @Composable (MeSettingSection) -> Unit = { section ->
                                                val app = LocalContext.current.applicationContext as? XmApplication
                                                CompositionLocalProvider(LocalHideBackNavigation provides true) {
                                                    Crossfade(
                                                        targetState = section,
                                                        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                                                        label = "meDetail",
                                                    ) { activeSection ->
                                                        when (activeSection) {
                                                            MeSettingSection.Listen -> if (app != null) {
                                                                ListenSettingsPage(
                                                                    accounts = accountState,
                                                                    accountAvatars = accounts?.avatars.orEmpty(),
                                                                    accountBusy = accounts?.busy == true,
                                                                    accountErrorCode = accounts?.errorCode,
                                                                    onAccounts = { navigator.push(AppRoute.Accounts) },
                                                                    onLogin = ::openPhone,
                                                                    uploader = playback?.historyUpload,
                                                                    episodeCache = app.episodeCache,
                                                                    speech = app.speech,
                                                                    onOpenGlossaries = { navigator.push(AppRoute.SpeechGlossaries) },
                                                                    onBack = {},
                                                                )
                                                            }
                                                            MeSettingSection.Appearance -> if (app != null) {
                                                                AppearanceScreen(app.appearance) {}
                                                            }
                                                            MeSettingSection.Downloads -> if (downloads != null) {
                                                                DownloadsScreen(
                                                                    downloads, ::openAlbum, nowPlaying = nowPlaying,
                                                                    onPlay = { albumId, trackId -> playback?.playEpisode(albumId, trackId) },
                                                                    onBack = {},
                                                                )
                                                            }
                                                            MeSettingSection.Ai -> if (app != null) {
                                                                AiSettingsPage(
                                                                    store = app.aiSettings,
                                                                    client = app.aiClient,
                                                                    onBack = {},
                                                                )
                                                            }
                                                            MeSettingSection.Backup -> if (app != null) {
                                                                BackupPage(app.backup) {}
                                                            }
                                                            MeSettingSection.About -> if (app != null) {
                                                                AboutPage(app.updates, { navigator.push(AppRoute.Licenses()) }) {}
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            TabContent(
                                                destination = tab,
                                                holder = stateHolder,
                                                accounts = accounts,
                                                discover = discover,
                                                categories = categories,
                                                rankings = rankings,
                                                hotWords = hotWords,
                                                links = links,
                                                library = library,
                                                downloads = downloads,
                                                onDownloads = { navigator.push(AppRoute.Downloads) },
                                                onAiSettings = { navigator.push(AppRoute.AiSettings) },
                                                onAppearance = { navigator.push(AppRoute.Appearance) },
                                                onListenSettings = { navigator.push(AppRoute.ListenSettings) },
                                                onBackup = { navigator.push(AppRoute.Backup) },
                                                onAbout = { navigator.push(AppRoute.About) },
                                                meDetailPane = meDetailPane,
                                                libraryTab = libraryTab,
                                                updates = updates,
                                            )
                                        }
                                    }
                                }
                                entry<AppRoute.Search> {
                                    Surface(Modifier.fillMaxSize()) { if (search != null) SearchScreen(search, ::openAlbum, ::openAnchor) { navigator.pop() } }
                                }
                                entry<AppRoute.AllAlbums> { route ->
                                    Surface(Modifier.fillMaxSize()) { if (allAlbums != null) AllAlbumsScreen(allAlbums, route.categoryId, ::openAlbum) { navigator.pop() } }
                                }
                                entry<AppRoute.CategoryAlbums> { route ->
                                    Surface(Modifier.fillMaxSize()) {
                                        if (categoryAlbums != null) {
                                            CategoryAlbumsScreen(categoryAlbums, route.groupId, route.groupTitle, route.channelId, route.channelTitle, ::openAlbum) { navigator.pop() }
                                        }
                                    }
                                }
                                entry<AppRoute.HotRanking> { route ->
                                    Surface(Modifier.fillMaxSize()) { if (discover != null) HotRankingScreen(discover, route.pageId, ::openAlbum) { navigator.pop() } }
                                }
                                entry<AppRoute.AlbumPage>(clazzContentKey = { it.contentKey }) { route ->
                                    Surface(Modifier.fillMaxSize()) {
                                        albumPage(route)?.let { vm ->
                                            AlbumScreen(
                                                vm, { navigator.pop() }, ::openAlbum,
                                                onOpenAnchor = { uid -> openAlbumAnchor(route.albumId, uid) },
                                                onPlayEpisode = { album, track -> playback?.playAlbum(album, track) },
                                                onPlaySaved = ::playSaved,
                                                playingTrackId = playingTrack,
                                            )
                                        }
                                    }
                                }
                                entry<AppRoute.AnchorPage>(clazzContentKey = { it.contentKey }) { route ->
                                    Surface(Modifier.fillMaxSize()) {
                                        anchorPage(route)?.let { AnchorScreen(it, ::openAlbum) { navigator.pop() } }
                                    }
                                }
                                entry<AppRoute.LibrarySearch> {
                                    Surface(Modifier.fillMaxSize()) {
                                        if (library != null) {
                                            LibrarySearchScreen(
                                                viewModel = library,
                                                nowPlaying = nowPlaying,
                                                onBack = { navigator.pop() },
                                                onOpenAlbum = ::openAlbum,
                                                onPlayEpisode = ::playHistoryEpisode,
                                            )
                                        }
                                    }
                                }
                                entry<AppRoute.Recent> {
                                    Surface(Modifier.fillMaxSize()) {
                                        if (library != null) RecentScreen(library, nowPlaying, { navigator.pop() }, ::playHistoryEpisode)
                                    }
                                }
                                entry<AppRoute.LibraryPage> { route ->
                                    Surface(Modifier.fillMaxSize()) {
                                        val section = LibrarySection.entries.firstOrNull { it.name == route.section }
                                        if (library != null && section != null) {
                                            val onPlaySection = if (section == LibrarySection.Bookmarks) ::playSaved else ::playHistoryEpisode
                                            LibrarySectionScreen(library, section, { navigator.pop() }, ::openAlbum, ::openAnchor, onPlaySection)
                                        }
                                    }
                                }
                                entry<AppRoute.Downloads> {
                                    Surface(Modifier.fillMaxSize()) {
                                        if (downloads != null) DownloadsScreen(
                                            downloads, ::openAlbum, nowPlaying = nowPlaying,
                                            onPlay = { albumId, trackId -> playback?.playEpisode(albumId, trackId) },
                                            onBack = { navigator.pop() },
                                        )
                                    }
                                }
                                entry<AppRoute.AiSettings> {
                                    val app = LocalContext.current.applicationContext as XmApplication
                                    Surface(Modifier.fillMaxSize()) {
                                        AiSettingsPage(
                                            store = app.aiSettings,
                                            client = app.aiClient,
                                            onBack = { navigator.pop() },
                                        )
                                    }
                                }
                                entry<AppRoute.Appearance> {
                                    val app = LocalContext.current.applicationContext as XmApplication
                                    Surface(Modifier.fillMaxSize()) { AppearanceScreen(app.appearance) { navigator.pop() } }
                                }
                                entry<AppRoute.ListenSettings> {
                                    val app = LocalContext.current.applicationContext as XmApplication
                                    Surface(Modifier.fillMaxSize()) {
                                        ListenSettingsPage(
                                            accounts = accountState,
                                            accountAvatars = accounts?.avatars.orEmpty(),
                                            accountBusy = accounts?.busy == true,
                                            accountErrorCode = accounts?.errorCode,
                                            onAccounts = { navigator.push(AppRoute.Accounts) },
                                            onLogin = ::openPhone,
                                            uploader = playback?.historyUpload,
                                            episodeCache = app.episodeCache,
                                            speech = app.speech,
                                            onOpenGlossaries = { navigator.push(AppRoute.SpeechGlossaries) },
                                        ) { navigator.pop() }
                                    }
                                }
                                entry<AppRoute.SpeechGlossaries> {
                                    val app = LocalContext.current.applicationContext as XmApplication
                                    Surface(Modifier.fillMaxSize()) {
                                        SpeechGlossariesPage(app.speech) { navigator.pop() }
                                    }
                                }
                                entry<AppRoute.Backup> {
                                    val app = LocalContext.current.applicationContext as XmApplication
                                    Surface(Modifier.fillMaxSize()) {
                                        BackupPage(app.backup) { navigator.pop() }
                                    }
                                }
                                entry<AppRoute.About> {
                                    val app = LocalContext.current.applicationContext as XmApplication
                                    Surface(Modifier.fillMaxSize()) {
                                        AboutPage(app.updates, { navigator.push(AppRoute.Licenses()) }) { navigator.pop() }
                                    }
                                }
                                entry<AppRoute.Licenses> { route ->
                                    Surface(Modifier.fillMaxSize()) {
                                        val license = route.license?.let { name -> License.entries.firstOrNull { it.name == name } }
                                        if (license == null) {
                                            LicensesPage({ navigator.push(AppRoute.Licenses(it.name)) }) { navigator.pop() }
                                        } else {
                                            LicenseTextPage(license) { navigator.pop() }
                                        }
                                    }
                                }
                                entry<AppRoute.Accounts> {
                                    Surface(Modifier.fillMaxSize()) {
                                        AccountsContent(accountState, accounts?.busy == true, accounts?.errorCode,
                                            { navigator.pop() }, ::openPhone, { accounts?.setPrimary(it) }, { accounts?.remove(it) },
                                            { accounts?.refreshQuota(it) }, { accounts?.retryLoad() }, { openImport(it) },
                                            { accounts?.claim(it) }, { accounts?.resumeRewards(it) }, { accounts?.setAutoClaim(it) },
                                            avatars = accounts?.avatars.orEmpty())
                                    }
                                }
                                entry<AppRoute.PhoneLogin> {
                                    SensitiveEntry(security) {
                                        Surface(Modifier.fillMaxSize()) {
                                            PhoneLoginScreen(accounts, { navigator.pop() }, { openImport() })
                                        }
                                    }
                                }
                                entry<AppRoute.ImportLogin> { route ->
                                    SensitiveEntry(security) {
                                        Surface(Modifier.fillMaxSize()) {
                                            var primary by rememberSaveable { mutableStateOf(true) }
                                            ImportAccountContent(accounts?.draft.orEmpty(), primary, accounts?.busy == true,
                                                accounts?.errorCode, { accounts?.updateDraft(it) }, { primary = it },
                                                { accounts?.importCredentials(primary, route.recoveryIdentity) }, { navigator.pop() },
                                                recovery = route.recoveryIdentity != null, showPrimaryOption = accountState.hasAccounts,
                                                onPhoneLogin = ::openPhone)
                                        }
                                    }
                                }
                            },
                        )
                        // Messages show just above the mini player and the bottom bar, never over them.
                        LocalAppSnackbar.current?.let { host ->
                            SnackbarHost(host, Modifier.align(Alignment.BottomCenter).padding(bottom = dockHeight))
                        }
                        var miniQueueOpen by rememberSaveable { mutableStateOf(false) }
                        val hasItem = holding?.active == true
                        LaunchedEffect(hasItem) { if (!hasItem) miniQueueOpen = false }
                        Column(
                            Modifier.align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .onSizeChanged { dockHeight = with(density) { it.height.toDp() } }
                                .windowInsetsPadding(bottomInset),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (hasItem) {
                                MiniPlayer(arbiter, onOpen = ::openPlayer, onQueue = { miniQueueOpen = true })
                            }
                            if (bottomBar) {
                                BottomNavigation(tabOrder, selected, onSelect, visible = isHome, hasItem = hasItem)
                            }
                        }
                        if (miniQueueOpen && playback != null) {
                            val episodeQueue by playback.queue.collectAsStateWithLifecycle()
                            PlayerQueueSheet(
                                episodeQueue, onSelect = playback::playQueued, onCheckNew = playback::checkNewEpisodes,
                                onLoadMore = playback::loadMoreQueue, onDismiss = { miniQueueOpen = false },
                            )
                        }
                    }
                }
                // Remember which tab the player was left on so reopening returns to 文稿 / 评论 instead of resetting to 播放.
                var listenPlayerPage by rememberSaveable { mutableStateOf(PlayerPage.Playing) }
                // The player covers everything, so its messages show in the player itself.
                val playerSnackbar = remember { SnackbarHostState() }
                val activePlayback = holding?.active == true
                LaunchedEffect(isPlayer, activePlayback) {
                    if (isPlayer && !activePlayback) stack.remove(AppRoute.Player)
                }
                if (isPlayer && playback != null && activePlayback) {
                    CompositionLocalProvider(LocalAppSnackbar provides playerSnackbar) {
                        PlayerSheet(
                            playback,
                            onDismiss = { stack.remove(AppRoute.Player) },
                            onOpenAlbum = ::openAlbum,
                            onOpenAnchor = ::openAlbumAnchor,
                            onAccounts = { navigator.push(AppRoute.Accounts) },
                            transcript = transcript,
                            speech = speech,
                            transcriptCoordinator = transcriptCoordinator,
                            libraryActions = libraryActions,
                            comments = comments,
                            downloads = downloadActions,
                            initialPage = listenPlayerPage,
                            onPageChange = { listenPlayerPage = it },
                        )
                    }
                }
                // 应用更新 shows wherever the listener is: the automatic check may have found a release while 关于 was closed.
                if (updates != null) UpdateDialogs(updates)
            }
        }
    }
}

@Composable
private fun TabContent(
    destination: Destination,
    holder: SaveableStateHolder,
    accounts: AccountViewModel?,
    discover: DiscoverViewModel?,
    categories: CategoriesViewModel?,
    rankings: RankingsViewModel?,
    hotWords: List<HotWord>,
    links: DiscoverLinks,
    library: LibraryViewModel?,
    downloads: DownloadsViewModel?,
    onDownloads: () -> Unit = {},
    onAiSettings: () -> Unit = {},
    onAppearance: () -> Unit = {},
    onListenSettings: () -> Unit = {},
    onBackup: () -> Unit = {},
    onAbout: () -> Unit = {},
    meDetailPane: (@Composable (MeSettingSection) -> Unit)? = null,
    libraryTab: (@Composable () -> Unit)? = null,
    updates: UpdateService? = null,
) {
    holder.SaveableStateProvider(destination.name) {
        when (destination) {
            Destination.Discover -> if (discover != null && categories != null && rankings != null) {
                DiscoverScreen(discover, categories, rankings, hotWords, links)
            } else {
                EmptyTab(destination.label, destination.icon)
            }
            Destination.Library -> if (library != null && libraryTab != null) libraryTab() else EmptyTab(destination.label, destination.icon)
            Destination.Me -> {
                val app = LocalContext.current.applicationContext as? XmApplication
                val configuration = LocalConfiguration.current
                val language = remember(configuration) { AppLanguage.current() }
                var showLanguage by rememberSaveable { mutableStateOf(false) }
                val appearanceState = app?.appearance?.state?.collectAsStateWithLifecycle()?.value
                val appearanceSummary = appearanceState?.let { state ->
                    val modeLabel = stringResource(
                        when (state.themeMode) {
                            ThemeMode.System -> R.string.appearance_theme_system
                            ThemeMode.Light -> R.string.appearance_theme_light
                            ThemeMode.Dark -> R.string.appearance_theme_dark
                        },
                    )
                    val colorLabel = if (state.dynamicColor) {
                        stringResource(R.string.appearance_wallpaper)
                    } else {
                        val preset = ThemeColors.Presets.firstOrNull { it.color == state.seedColor }
                        stringResource(
                            when {
                                state.seedColor == null -> ThemeColors.Default.label
                                preset != null -> preset.label
                                else -> ThemeColors.Custom.label
                            },
                        )
                    }
                    stringResource(R.string.settings_appearance_mode_color, modeLabel, colorLabel)
                }
                val downloadsTasks = downloads?.tasks?.collectAsStateWithLifecycle()?.value
                val downloadsSummary = downloadsTasks?.takeIf { it.isNotEmpty() }?.let { tasks ->
                    val done = tasks.count { it.state == DownloadState.Completed }
                    val active = tasks.size - done
                    stringResource(R.string.downloads_storage_summary, done, active)
                }
                val aiConfig = app?.aiSettings?.config?.collectAsStateWithLifecycle()?.value
                val aiSummary = aiConfig?.let { aiSummaryText(it) }
                val windowSpec = LocalWindowSpec.current
                var activeMeSection by rememberSaveable { mutableStateOf(MeSettingSection.Listen) }
                if (windowSpec.isDualPane && meDetailPane != null) {
                    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
                    Row(Modifier.fillMaxSize()) {
                        Box(
                            Modifier
                                .width(windowSpec.listPaneWidth)
                                .fillMaxHeight()
                                .drawBehind {
                                    drawLine(
                                        color = dividerColor,
                                        start = Offset(size.width - 0.5.dp.toPx(), 0f),
                                        end = Offset(size.width - 0.5.dp.toPx(), size.height),
                                        strokeWidth = 1.dp.toPx(),
                                    )
                                },
                        ) {
                            MeScreen(
                                viewModel = accounts,
                                language = language,
                                onLanguage = { showLanguage = true },
                                onAppearance = { activeMeSection = MeSettingSection.Appearance },
                                onDownloads = { activeMeSection = MeSettingSection.Downloads },
                                onAiSettings = { activeMeSection = MeSettingSection.Ai },
                                onListen = { activeMeSection = MeSettingSection.Listen },
                                onBackup = { activeMeSection = MeSettingSection.Backup },
                                onAbout = { activeMeSection = MeSettingSection.About },
                                appearanceSummary = appearanceSummary,
                                downloadsSummary = downloadsSummary,
                                aiSummary = aiSummary,
                                versionLabel = updates?.versionLabel?.let { "v$it" },
                                selectedSection = activeMeSection,
                            )
                        }
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            meDetailPane(activeMeSection)
                        }
                    }
                } else {
                    MeScreen(
                        viewModel = accounts,
                        language = language,
                        onLanguage = { showLanguage = true },
                        onAppearance = onAppearance,
                        onDownloads = onDownloads,
                        onAiSettings = onAiSettings,
                        onListen = onListenSettings,
                        onBackup = onBackup,
                        onAbout = onAbout,
                        appearanceSummary = appearanceSummary,
                        downloadsSummary = downloadsSummary,
                        aiSummary = aiSummary,
                        versionLabel = updates?.versionLabel?.let { "v$it" },
                    )
                }
                if (showLanguage) LanguageDialog(language, { showLanguage = false; setAppLanguage(it) }, { showLanguage = false })
            }
        }
    }
}

@XmDevicePreviews
@Composable
private fun XmAppPreview() = XmPreview { XmAppContent(Destination.Discover, {}) }

@XmPreviews
@Composable
private fun XmAppMePreview() = XmPreview { XmAppContent(Destination.Me, {}) }
