package eu.clearsound.app

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import eu.clearsound.app.albums.AlbumScreen
import eu.clearsound.app.albums.AlbumViewButton
import eu.clearsound.app.albums.AlbumsTab
import eu.clearsound.app.artists.ArtistAlbumsScreen
import eu.clearsound.app.artists.ArtistScreen
import eu.clearsound.app.artists.ArtistsTab
import eu.clearsound.app.favorites.FavoriteAlbumsScreen
import eu.clearsound.app.favorites.FavoriteArtistsScreen
import eu.clearsound.app.favorites.FavoritesScreen
import eu.clearsound.app.favorites.LocalFavorites
import eu.clearsound.app.favorites.rememberFavorites
import eu.clearsound.app.folders.FolderContent
import eu.clearsound.app.folders.rememberAddFolder
import eu.clearsound.app.genres.GenreScreen
import eu.clearsound.app.genres.GenresContent
import eu.clearsound.app.genres.YearsContent
import eu.clearsound.app.genres.YearsScreen
import eu.clearsound.app.home.HomeLinks
import eu.clearsound.app.home.HomeTab
import eu.clearsound.app.home.HomeViewModel
import eu.clearsound.app.lists.AddToPlaylistSheet
import eu.clearsound.app.lists.HistoryKind
import eu.clearsound.app.lists.HistoryScreen
import eu.clearsound.app.lists.ImportResults
import eu.clearsound.app.lists.ListsTab
import eu.clearsound.app.lists.LocalAddToPlaylist
import eu.clearsound.app.lists.LocalImportFile
import eu.clearsound.app.lists.PlaylistScreen
import eu.clearsound.app.lists.importViewModel
import eu.clearsound.app.player.LocalPlayer
import eu.clearsound.app.player.MiniPlayer
import eu.clearsound.app.player.OpenedFileViewModel
import eu.clearsound.app.player.PlayerSheet
import eu.clearsound.app.player.QueueSheet
import eu.clearsound.app.player.decodeOrigin
import eu.clearsound.app.player.yearsRoute
import eu.clearsound.app.search.SearchScreen
import eu.clearsound.app.settings.EqualizerScreen
import eu.clearsound.app.settings.InfoScreen
import eu.clearsound.app.settings.LicenseScreen
import eu.clearsound.app.settings.SettingsScreen
import eu.clearsound.app.songs.SongsContent
import eu.clearsound.app.ui.AlbumSortButton
import eu.clearsound.app.ui.ArtistSortButton
import eu.clearsound.app.ui.FilterButton
import eu.clearsound.app.ui.FilterViewModel
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.EmptyState
import eu.clearsound.app.ui.LocalEditLibrary
import eu.clearsound.app.ui.LocalMessages
import eu.clearsound.app.ui.LocalOpenQueue
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.app.ui.MenuEntries
import eu.clearsound.app.ui.MenuEntry
import eu.clearsound.app.ui.Message
import eu.clearsound.app.ui.ScanLine
import eu.clearsound.app.ui.cornerInsets
import eu.clearsound.app.ui.library
import eu.clearsound.app.ui.libraryState
import eu.clearsound.app.ui.rememberEditLibrary
import eu.clearsound.app.ui.rememberShowMessage
import eu.clearsound.app.ui.viewSettings
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.rules.folderName
import eu.clearsound.core.player.PlayerControl
import java.time.ZoneId

private const val PAGE_FADE_MS = 120

private enum class Tab(val route: String, val label: Int, val icon: ImageVector) {
    HOME("home", R.string.tab_library, Icons.Outlined.LibraryMusic),
    ARTISTS("artists", R.string.tab_artists, Icons.Outlined.Person),
    ALBUMS("albums", R.string.tab_albums, Icons.Outlined.Album),
    LISTS("lists", R.string.tab_lists, Icons.AutoMirrored.Outlined.QueueMusic);

    /** The tab with everything that was opened in it. */
    val graph = "tab/$name"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppNavigation(player: PlayerControl, settings: DataStore<Preferences> = LocalContext.current.applicationContext.viewSettings) {
    val state by player.state.collectAsStateWithLifecycle()
    val hasList = state.current != null
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var listOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(hasList) {
        if (!hasList) {
            playerOpen = false
            listOpen = false
        }
    }
    val nav = rememberBarController(Tab.entries.map { it.graph })
    /** The tracks to put into playlists, and what they are called together. */
    var adding by rememberSaveable { mutableStateOf<Pair<LongArray, String>?>(null) }
    val messages = remember { SnackbarHostState() }
    val lifecycle = LocalLifecycleOwner.current
    val resources by rememberUpdatedState(LocalResources.current)
    val showMessage = rememberShowMessage(messages)
    val imports = importViewModel()
    val home = homeViewModel()
    val opened = viewModel<OpenedFileViewModel>()
    val waiting by opened.waiting.collectAsStateWithLifecycle()
    LaunchedEffect(waiting, state.openedRequest, hasList) {
        if (waiting == null || waiting != state.openedRequest || !hasList) return@LaunchedEffect
        opened.shown()
        // Everything that may be open here would cover the player.
        listOpen = false
        adding = null
        playerOpen = true
    }
    LaunchedEffect(player) {
        // Nobody needs to hear later what was skipped while the app was away.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            player.unplayable.collect { showMessage(Message(resources.getString(R.string.unplayable, it))) }
        }
    }
    CompositionLocalProvider(
        LocalPlayer provides player, LocalFavorites provides rememberFavorites(), LocalMessages provides showMessage,
        // Without a list, for example because the queued title is gone, there is nothing to open.
        LocalOpenQueue provides { if (player.state.value.current != null) listOpen = true },
        LocalEditLibrary provides rememberEditLibrary(), LocalViewSettings provides settings,
        LocalAddToPlaylist provides { ids, name -> adding = ids.distinct().toLongArray() to name },
        LocalImportFile provides imports::import,
    ) {
        val entry by nav.currentBackStackEntryAsState()
        var barHeight by remember { mutableIntStateOf(0) }
        Column {
            // The bar already keeps clear of the system's, and the keyboard covers it.
            val below = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom).union(WindowInsets(bottom = barHeight))
            Box(Modifier.weight(1f).consumeWindowInsets(below)) {
                // While the player covers the screens, TalkBack must not wander behind it.
                Column(if (playerOpen) Modifier.clearAndSetSemantics {} else Modifier) {
                    // The keyboard needs the room more.
                    Screens(nav, home, miniPlayer = hasList && !WindowInsets.isImeVisible) { playerOpen = true }
                }
                val openArtist = { artist: Long ->
                    playerOpen = false
                    nav.openPage("artist/$artist")
                }
                val openAlbum = { album: Long ->
                    playerOpen = false
                    nav.openPage("album/$album")
                }
                val openEqualizer = {
                    playerOpen = false
                    nav.openPage("equalizer")
                }
                PlayerSheet(open = playerOpen && hasList, openArtist, openAlbum, openEqualizer) { playerOpen = false }
                // Clear of the buttons: above the mini player, below those of the full player.
                val above = if (playerOpen && hasList) 16.dp else if (hasList) 88.dp else 8.dp
                SnackbarHost(messages, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = above))
            }
            TabBar(nav.currentTab(entry), Modifier.onSizeChanged { barHeight = it.height }) {
                playerOpen = false
                nav.openTab(it)
            }
        }
        if (listOpen && hasList) {
            val openOrigin = { route: String ->
                listOpen = false
                playerOpen = false
                nav.openPage(route)
            }
            QueueSheet(state.currentIndex, decodeOrigin(state.origin), openOrigin) { listOpen = false }
        }
        adding?.let { (ids, name) ->
            AddToPlaylistSheet(remember(ids) { ids.toList() }, name) { adding = null }
        }
        ImportResults(imports) { playlist ->
            // The file may come from another app while anything is open here.
            playerOpen = false
            listOpen = false
            adding = null
            nav.openPlaylists(playlist)
        }
    }
}

/**
 * Where one was is only restored in a bar with the same [tabs]. An update that takes one away would otherwise
 * crash at its first start for everybody who left the app in it: the saved place no longer exists.
 * The same goes for any page that is removed, so the key must then change as well.
 */
@Composable
internal fun rememberBarController(tabs: List<String>): NavHostController = key(tabs) { rememberNavController() }

/** Belongs to the activity, so that the suggestions stay whatever page is open. */
@Composable
private fun homeViewModel(): HomeViewModel {
    val library = library()
    val model = viewModel { HomeViewModel(library, System::currentTimeMillis, ZoneId::systemDefault) }
    LifecycleStartEffect(model) {
        model.onOpen()
        onStopOrDispose { }
    }
    return model
}

@Composable
private fun ColumnScope.Screens(nav: NavHostController, home: HomeViewModel, miniPlayer: Boolean, onOpenPlayer: () -> Unit) {
    val entry by nav.currentBackStackEntryAsState()
    // The other tabs are not below this one, so Back has to lead to the first.
    BackHandler(entry != null && nav.previousBackStackEntry == null && nav.currentTab(entry) != Tab.HOME) { nav.openTab(Tab.HOME) }
    val links = remember(nav) { Links(nav) }
    // Outside of the pages, so it belongs to the activity.
    val filters = viewModel { FilterViewModel() }
    NavHost(
        nav, startDestination = Tab.HOME.graph, modifier = Modifier.weight(1f),
        // The default takes 700 ms, which feels slow on every tap.
        enterTransition = { fadeIn(tween(PAGE_FADE_MS)) }, exitTransition = { fadeOut(tween(PAGE_FADE_MS)) },
    ) {
        with(links) {
            navigation(Tab.HOME.route, Tab.HOME.graph) {
                composable(Tab.HOME.route) { TabScreen(nav, isStart = true) { HomeTab(home, it.homeLinks()) } }
                pages(links)
            }
            navigation(Tab.ARTISTS.route, Tab.ARTISTS.graph) {
                composable(Tab.ARTISTS.route) { TabScreen(nav, sort = { FilterButton(filters.artists); ArtistSortButton() }) { ArtistsTab(filters.artists, it.onArtist()) } }
                pages(links)
            }
            navigation(Tab.ALBUMS.route, Tab.ALBUMS.graph) {
                composable(Tab.ALBUMS.route) { TabScreen(nav, sort = { FilterButton(filters.albums); AlbumViewButton(); AlbumSortButton() }) { AlbumsTab(filters.albums, it.onAlbum()) } }
                pages(links)
            }
            navigation(Tab.LISTS.route, Tab.LISTS.graph) {
                composable(Tab.LISTS.route) {
                    TabScreen(nav) {
                        ListsTab(
                            it.to("favorites"), it.to("favorite-albums"), it.to("favorite-artists"), it.to("recent"), it.to("often"),
                            it.onPlaylist(),
                        )
                    }
                }
                pages(links)
            }
        }
    }
    // In landscape the system's bar may stand at the side.
    if (miniPlayer) MiniPlayer(onOpenPlayer, Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)))
}

/** Where the pages lead to. */
private class Links(val nav: NavController) {
    fun NavBackStackEntry.id() = requireNotNull(arguments).getLong("id")

    // Only the current screen navigates: a second quick tap still reaches the one that is leaving.
    fun NavBackStackEntry.ifCurrent(navigate: () -> Unit) {
        if (nav.currentBackStackEntry?.id == this.id) navigate()
    }
    fun NavBackStackEntry.to(route: String): () -> Unit = { ifCurrent { nav.navigate(route) } }
    fun NavBackStackEntry.onArtist() = { artist: Long -> to("artist/$artist")() }
    fun NavBackStackEntry.onAlbum() = { album: Long -> to("album/$album")() }
    fun NavBackStackEntry.onPlaylist() = { list: Long -> to("playlist/$list")() }
    fun NavBackStackEntry.onBack(): () -> Unit = { ifCurrent { nav.popBackStack() } }
    fun NavBackStackEntry.homeLinks(): HomeLinks {
        fun start(tab: Tab): () -> Unit = { ifCurrent { nav.openStart(tab) } }
        return HomeLinks(
            to("search"), start(Tab.ARTISTS), start(Tab.ALBUMS), to("songs"), to("genres"), to("years"), to("folders"), start(Tab.LISTS),
            onAlbum(), onArtist(), onPlaylist(),
        )
    }
}

/** The pages that every tab can open. Each tab has them for itself, so that it keeps its place and stays marked. */
private fun NavGraphBuilder.pages(links: Links) = with(links) {
    val id = listOf(navArgument("id") { type = NavType.LongType })
    composable("favorites") { FavoritesScreen(it.onBack()) }
    composable("favorite-albums") { FavoriteAlbumsScreen(it.onAlbum(), it.onBack()) }
    composable("favorite-artists") { FavoriteArtistsScreen(it.onArtist(), it.onBack()) }
    composable("recent") { HistoryScreen(HistoryKind.RECENT, it.onBack()) }
    composable("often") { HistoryScreen(HistoryKind.OFTEN, it.onBack()) }
    composable("playlist/{id}", id) { PlaylistScreen(it.id(), it.onBack()) }
    composable("artist/{id}", id) {
        ArtistScreen(
            it.id(), it.onAlbum(), it.to("artist/${it.id()}/albums"), it.onArtist(), it.onPlaylist(), it.onBack(),
        )
    }
    composable("artist/{id}/albums", id) { ArtistAlbumsScreen(it.id(), it.onAlbum(), it.onBack()) }
    composable("album/{id}", id) { AlbumScreen(it.id(), it.onArtist(), it.onBack()) }
    composable("folders?path={path}", listOf(navArgument("path") { nullable = true; defaultValue = null })) {
        val path = it.arguments?.getString("path")
        TabScreen(nav, path?.let(::folderName) ?: stringResource(R.string.tab_folders), it.onBack()) {
            FolderContent(path) { inner -> it.to("folders?path=${Uri.encode(inner)}")() }
        }
    }
    composable("songs") { TabScreen(nav, stringResource(R.string.songs), it.onBack()) { SongsContent() } }
    composable("genres") {
        TabScreen(nav, stringResource(R.string.genres), it.onBack()) { GenresContent { genre -> it.to("genre/$genre")() } }
    }
    composable("genre/{id}", id) { GenreScreen(it.id(), it.onAlbum(), it.onBack()) }
    composable("years") {
        TabScreen(nav, stringResource(R.string.years), it.onBack()) { YearsContent { years -> it.to(yearsRoute(years))() } }
    }
    composable("years/{from}/{to}", listOf("from", "to").map { navArgument(it) { type = NavType.IntType } }) {
        val from = requireNotNull(it.arguments).getInt("from")
        val years = if (from == 0) null else from..requireNotNull(it.arguments).getInt("to")
        YearsScreen(years, it.onAlbum(), it.onBack())
    }
    composable("search") { SearchScreen(it.onArtist(), it.onAlbum(), it.onBack()) }
    composable("settings") { SettingsScreen(it.onBack()) }
    composable("equalizer") { EqualizerScreen(it.onBack()) }
    composable("info") { InfoScreen({ file -> it.to("license/$file")() }, it.onBack()) }
    composable("license/{file}") { LicenseScreen(requireNotNull(it.arguments?.getString("file")), it.onBack()) }
}

/** From the player or the current list, which may lie above that very page. */
private fun NavController.openPage(route: String) {
    val entry = currentBackStackEntry
    val top = entry?.destination?.route
        ?.replace("{id}", entry.arguments?.getLong("id").toString())
        ?.replace("{path}", Uri.encode(entry.arguments?.getString("path")).orEmpty())
    if (top != route) navigate(route)
}

/** The page of one playlist, or without [id] the list of all. */
private fun NavController.openPlaylists(id: Long?) {
    if (id == null) return openStart(Tab.LISTS)
    if (currentTab(currentBackStackEntry) != Tab.LISTS) openTab(Tab.LISTS)
    navigate("playlist/$id")
}

/** The first page of the tab, wherever one was in it. */
private fun NavController.openStart(tab: Tab) {
    if (currentTab(currentBackStackEntry) != tab) openTab(tab)
    // Once more: back to the first page.
    openTab(tab)
}

private fun NavController.currentTab(entry: NavBackStackEntry?): Tab =
    Tab.entries.firstOrNull { tab -> entry?.destination?.hierarchy?.any { it.route == tab.graph } == true } ?: Tab.HOME

/**
 * Each tab keeps its place, also deep in the folders. Only the pages of the current one are on the back stack.
 * The current tab goes back to its first page.
 */
private fun NavController.openTab(tab: Tab) {
    val current = currentTab(currentBackStackEntry)
    if (tab == current) {
        while (previousBackStackEntry != null) popBackStack()
        return
    }
    navigate(tab.graph) {
        popUpTo(current.graph) {
            inclusive = true
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun TabBar(current: Tab, modifier: Modifier, onTab: (Tab) -> Unit) {
    val c = LocalClearColors.current
    NavigationBar(modifier, containerColor = c.card, windowInsets = NavigationBarDefaults.windowInsets.union(cornerInsets())) {
        for (tab in Tab.entries) {
            NavigationBarItem(
                selected = tab == current,
                onClick = { onTab(tab) },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = {
                    // Four tabs: with a large font the longest names shrink instead of being cut off.
                    val size = LocalTextStyle.current.fontSize
                    // The margin keeps a shrunk name off the edge of the screen.
                    Text(stringResource(tab.label), Modifier.padding(horizontal = 4.dp), maxLines = 1, autoSize = TextAutoSize.StepBased(6.sp, size, 0.25.sp))
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = c.heading, selectedTextColor = c.heading, indicatorColor = c.tint,
                    unselectedIconColor = c.body, unselectedTextColor = c.body,
                ),
            )
        }
    }
}

/** Frame of the tabs: search, settings, scan progress. Without a music folder it asks for one. */
@Composable
private fun TabScreen(
    nav: NavController, title: String? = null, onBack: (() -> Unit)? = null, isStart: Boolean = false, sort: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = LocalClearColors.current
    val folders by libraryState("folders") { folders }
    val scan by libraryState("scan") { scan }
    Scaffold(
        containerColor = c.page,
        topBar = {
            ClearTopBar(title ?: stringResource(R.string.app_name), onBack) {
                if (!folders?.value.isNullOrEmpty()) sort()
                fun open(page: String) = nav.navigate(page) { launchSingleTop = true }
                // The start page has the search as a field of its own.
                if (isStart) {
                    AppMenu(::open)
                } else {
                    IconButton({ open("search") }) { Icon(Icons.Outlined.Search, stringResource(R.string.search)) }
                    IconButton({ open("settings") }) { Icon(Icons.Outlined.Settings, stringResource(R.string.settings)) }
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            val known = folders?.value ?: return@Column
            if (known.isEmpty()) {
                FirstStart()
            } else {
                // The check at every start stays quiet unless it finds something to read.
                val firstScan = known.any { it.lastScanAt == null }
                scan?.value?.takeIf { firstScan || it.done < it.total }?.let { ScanLine(it) }
                content()
            }
        }
    }
}

/** What belongs to the whole app. */
@Composable
private fun AppMenu(onOpen: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more_actions)) }
        DropdownMenu(open, { open = false }, containerColor = LocalClearColors.current.raised) {
            MenuEntries(
                listOf(
                    MenuEntry(stringResource(R.string.equalizer)) { onOpen("equalizer") },
                    MenuEntry(stringResource(R.string.settings)) { onOpen("settings") },
                    MenuEntry(stringResource(R.string.info)) { onOpen("info") },
                ),
            ) { open = false }
        }
    }
}

@Composable
private fun FirstStart() {
    val c = LocalClearColors.current
    val addFolder = rememberAddFolder()
    EmptyState(stringResource(R.string.empty_library), stringResource(R.string.empty_library_text)) {
        Button(addFolder, colors = ButtonDefaults.buttonColors(containerColor = c.action, contentColor = c.onAction)) {
            Text(stringResource(R.string.choose_folder))
        }
    }
}

/** There are music folders, but nothing in them. Silent while a scan may still find something. */
@Composable
fun NoMusic(scrolls: Boolean = true) {
    val scan by libraryState("scan") { scan }
    if (scan?.value?.running == false) EmptyState(stringResource(R.string.no_music), stringResource(R.string.no_music_text), scrolls = scrolls)
}
