package eu.clearsound.app

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import eu.clearsound.app.albums.AlbumScreen
import eu.clearsound.app.albums.AlbumViewButton
import eu.clearsound.app.albums.AlbumsTab
import eu.clearsound.app.artists.ArtistAlbumsScreen
import eu.clearsound.app.artists.ArtistScreen
import eu.clearsound.app.artists.ArtistsTab
import eu.clearsound.app.favorites.FavoriteArtistsScreen
import eu.clearsound.app.favorites.FavoritesScreen
import eu.clearsound.app.favorites.LocalFavorites
import eu.clearsound.app.favorites.rememberFavorites
import eu.clearsound.app.folders.FolderContent
import eu.clearsound.app.folders.rememberAddFolder
import eu.clearsound.app.lists.AddToPlaylistSheet
import eu.clearsound.app.lists.ListsTab
import eu.clearsound.app.lists.LocalAddToPlaylist
import eu.clearsound.app.lists.PlaylistScreen
import eu.clearsound.app.player.LocalPlayer
import eu.clearsound.app.player.MiniPlayer
import eu.clearsound.app.player.PlayerSheet
import eu.clearsound.app.player.QueueSheet
import eu.clearsound.app.player.decodeOrigin
import eu.clearsound.app.search.SearchScreen
import eu.clearsound.app.settings.InfoScreen
import eu.clearsound.app.settings.LicenseScreen
import eu.clearsound.app.settings.SettingsScreen
import eu.clearsound.app.ui.AlbumSortButton
import eu.clearsound.app.ui.ArtistSortButton
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.EmptyState
import eu.clearsound.app.ui.LocalEditLibrary
import eu.clearsound.app.ui.LocalMessages
import eu.clearsound.app.ui.LocalOpenQueue
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.app.ui.Message
import eu.clearsound.app.ui.ScanLine
import eu.clearsound.app.ui.libraryState
import eu.clearsound.app.ui.rememberEditLibrary
import eu.clearsound.app.ui.rememberShowMessage
import eu.clearsound.app.ui.cornerInsets
import eu.clearsound.app.ui.viewSettings
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.rules.folderName
import eu.clearsound.core.player.PlayerControl

private const val ARTIST_ROUTE = "artist/{id}"

private enum class Tab(val route: String, val start: String, val label: Int, val icon: ImageVector) {
    ARTISTS("artists", "artists", R.string.tab_artists, Icons.Outlined.Person),
    ALBUMS("albums", "albums", R.string.tab_albums, Icons.Outlined.Album),
    FOLDERS("folders?path={path}", "folders", R.string.tab_folders, Icons.Outlined.Folder),
    LISTS("lists", "lists", R.string.tab_lists, Icons.AutoMirrored.Outlined.QueueMusic),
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
    val nav = rememberNavController()
    /** The tracks to put into playlists, and what they are called together. */
    var adding by rememberSaveable { mutableStateOf<Pair<LongArray, String>?>(null) }
    val messages = remember { SnackbarHostState() }
    val lifecycle = LocalLifecycleOwner.current
    val resources by rememberUpdatedState(LocalResources.current)
    val showMessage = rememberShowMessage(messages)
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
    ) {
        Box {
            // While the player covers the screens, TalkBack must not wander behind it.
            Column(if (playerOpen) Modifier.clearAndSetSemantics {} else Modifier) {
                // The keyboard needs the room more.
                Screens(nav, miniPlayer = hasList && !WindowInsets.isImeVisible) { playerOpen = true }
            }
            val openArtist = { artist: Long ->
                playerOpen = false
                nav.openArtist(artist)
            }
            PlayerSheet(open = playerOpen && hasList, openArtist) { playerOpen = false }
            // Clear of the buttons: above mini player and tabs, below those of the full player.
            val above = if (playerOpen && hasList) 16.dp else if (hasList) 168.dp else 88.dp
            SnackbarHost(messages, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.union(cornerInsets())).padding(bottom = above))
            if (listOpen && hasList) QueueSheet(state.currentIndex, decodeOrigin(state.origin)) { listOpen = false }
            adding?.let { (ids, name) ->
                AddToPlaylistSheet(remember(ids) { ids.toList() }, name) { adding = null }
            }
        }
    }
}

@Composable
private fun ColumnScope.Screens(nav: NavHostController, miniPlayer: Boolean, onOpenPlayer: () -> Unit) {
    val entry by nav.currentBackStackEntryAsState()
    val tab = Tab.entries.firstOrNull { it.route == entry?.destination?.route }
    NavHost(
        nav,
        startDestination = Tab.ARTISTS.route,
        // The bar below already keeps clear of the system's.
        modifier = Modifier.weight(1f).then(if (tab != null || miniPlayer) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier),
    ) {
        val id = listOf(navArgument("id") { type = NavType.LongType })
        fun NavBackStackEntry.id() = requireNotNull(arguments).getLong("id")
        // Only the current screen navigates: a second quick tap still reaches the one that is leaving.
        fun NavBackStackEntry.ifCurrent(navigate: () -> Unit) {
            if (nav.currentBackStackEntry?.id == this.id) navigate()
        }
        fun NavBackStackEntry.onArtist() = { artist: Long -> ifCurrent { nav.navigate("artist/$artist") } }
        fun NavBackStackEntry.onAlbum() = { album: Long -> ifCurrent { nav.navigate("album/$album") } }
        fun NavBackStackEntry.onPlaylist() = { list: Long -> ifCurrent { nav.navigate("playlist/$list") } }
        fun NavBackStackEntry.onBack(): () -> Unit = { ifCurrent { nav.popBackStack() } }

        composable(Tab.ARTISTS.route) { TabScreen(nav, sort = { ArtistSortButton() }) { ArtistsTab(it.onArtist()) } }
        composable(Tab.ALBUMS.route) { TabScreen(nav, sort = { AlbumViewButton(); AlbumSortButton() }) { AlbumsTab(it.onAlbum()) } }
        composable(Tab.FOLDERS.route, listOf(navArgument("path") { nullable = true; defaultValue = null })) {
            val path = it.arguments?.getString("path")
            TabScreen(nav, path?.let(::folderName), if (path != null) it.onBack() else null) {
                FolderContent(path) { inner -> it.ifCurrent { nav.navigate("folders?path=${Uri.encode(inner)}") } }
            }
        }
        composable(Tab.LISTS.route) {
            TabScreen(nav) {
                ListsTab({ it.ifCurrent { nav.navigate("favorites") } }, { it.ifCurrent { nav.navigate("favorite-artists") } }, it.onPlaylist())
            }
        }
        composable("favorites") { FavoritesScreen(it.onBack()) }
        composable("favorite-artists") { FavoriteArtistsScreen(it.onArtist(), it.onBack()) }
        composable("playlist/{id}", id) { PlaylistScreen(it.id(), it.onBack()) }
        composable(ARTIST_ROUTE, id) {
            ArtistScreen(
                it.id(), it.onAlbum(), { it.ifCurrent { nav.navigate("artist/${it.id()}/albums") } }, it.onArtist(), it.onPlaylist(), it.onBack(),
            )
        }
        composable("artist/{id}/albums", id) { ArtistAlbumsScreen(it.id(), it.onAlbum(), it.onBack()) }
        composable("album/{id}", id) { AlbumScreen(it.id(), it.onArtist(), it.onBack()) }
        composable("search") { SearchScreen(it.onArtist(), it.onAlbum(), it.onBack()) }
        composable("settings") { SettingsScreen({ it.ifCurrent { nav.navigate("info") } }, it.onBack()) }
        composable("info") { InfoScreen({ file -> it.ifCurrent { nav.navigate("license/$file") } }, it.onBack()) }
        composable("license/{file}") { LicenseScreen(requireNotNull(it.arguments?.getString("file")), it.onBack()) }
    }
    if (miniPlayer) MiniPlayer(onOpenPlayer, if (tab == null) Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(cornerInsets())) else Modifier)
    if (tab != null) TabBar(tab) { nav.openTab(it) }
}

/** From the player, which may lie above that very page. */
private fun NavController.openArtist(id: Long) {
    val entry = currentBackStackEntry
    if (entry?.destination?.route == ARTIST_ROUTE && entry.arguments?.getLong("id") == id) return
    navigate("artist/$id")
}

/** Each tab keeps its place, also deep in the folders. */
private fun NavController.openTab(tab: Tab) = navigate(tab.start) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
private fun TabBar(current: Tab, onTab: (Tab) -> Unit) {
    val c = LocalClearColors.current
    NavigationBar(containerColor = c.page, windowInsets = NavigationBarDefaults.windowInsets.union(cornerInsets())) {
        for (tab in Tab.entries) {
            NavigationBarItem(
                selected = tab == current,
                onClick = { if (tab != current) onTab(tab) },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = {
                    // Four tabs: with a large font the longest names shrink instead of being cut off.
                    val size = LocalTextStyle.current.fontSize
                    // The margin keeps a shrunk name off the edge of the screen.
                    Text(stringResource(tab.label), Modifier.padding(horizontal = 4.dp), maxLines = 1, autoSize = TextAutoSize.StepBased(6.sp, size, 0.25.sp))
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = c.heading, selectedTextColor = c.heading, indicatorColor = c.tint,
                    unselectedIconColor = c.mark, unselectedTextColor = c.body,
                ),
            )
        }
    }
}

/** Frame of the tabs: search, settings, scan progress. Without a music folder it asks for one. */
@Composable
private fun TabScreen(
    nav: NavController, title: String? = null, onBack: (() -> Unit)? = null, sort: @Composable () -> Unit = {},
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
                IconButton({ nav.navigate("search") { launchSingleTop = true } }) {
                    Icon(Icons.Outlined.Search, stringResource(R.string.search))
                }
                IconButton({ nav.navigate("settings") { launchSingleTop = true } }) {
                    Icon(Icons.Outlined.Settings, stringResource(R.string.settings))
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
fun NoMusic() {
    val scan by libraryState("scan") { scan }
    if (scan?.value?.running == false) EmptyState(stringResource(R.string.no_music), stringResource(R.string.no_music_text))
}
