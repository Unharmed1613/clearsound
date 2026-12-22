package eu.clearsound.app

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import eu.clearsound.app.albums.AlbumScreen
import eu.clearsound.app.albums.AlbumsTab
import eu.clearsound.app.artists.ArtistScreen
import eu.clearsound.app.artists.ArtistsTab
import eu.clearsound.app.folders.FolderContent
import eu.clearsound.app.folders.rememberAddFolder
import eu.clearsound.app.search.SearchScreen
import eu.clearsound.app.settings.InfoScreen
import eu.clearsound.app.settings.LicenseScreen
import eu.clearsound.app.settings.SettingsScreen
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.EmptyState
import eu.clearsound.app.ui.ScanLine
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.rules.folderName

private enum class Tab(val route: String, val start: String, val label: Int, val icon: ImageVector) {
    ARTISTS("artists", "artists", R.string.tab_artists, Icons.Outlined.Person),
    ALBUMS("albums", "albums", R.string.tab_albums, Icons.Outlined.Album),
    FOLDERS("folders?path={path}", "folders", R.string.tab_folders, Icons.Outlined.Folder),
}

@Composable
fun AppNavigation() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val tab = Tab.entries.firstOrNull { it.route == entry?.destination?.route }
    Column {
        NavHost(
            nav,
            startDestination = Tab.ARTISTS.route,
            // The bar below already keeps clear of the system's.
            modifier = Modifier.weight(1f).then(if (tab != null) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier),
        ) {
            val id = listOf(navArgument("id") { type = NavType.LongType })
            fun NavBackStackEntry.id() = requireNotNull(arguments).getLong("id")
            // Only the current screen navigates: a second quick tap still reaches the one that is leaving.
            fun NavBackStackEntry.ifCurrent(navigate: () -> Unit) {
                if (nav.currentBackStackEntry?.id == this.id) navigate()
            }
            fun NavBackStackEntry.onArtist() = { artist: Long -> ifCurrent { nav.navigate("artist/$artist") } }
            fun NavBackStackEntry.onAlbum() = { album: Long -> ifCurrent { nav.navigate("album/$album") } }
            fun NavBackStackEntry.onBack(): () -> Unit = { ifCurrent { nav.popBackStack() } }

            composable(Tab.ARTISTS.route) { TabScreen(nav) { ArtistsTab(it.onArtist()) } }
            composable(Tab.ALBUMS.route) { TabScreen(nav) { AlbumsTab(it.onAlbum()) } }
            composable(Tab.FOLDERS.route, listOf(navArgument("path") { nullable = true; defaultValue = null })) {
                val path = it.arguments?.getString("path")
                TabScreen(nav, path?.let(::folderName), if (path != null) it.onBack() else null) {
                    FolderContent(path) { inner -> it.ifCurrent { nav.navigate("folders?path=${Uri.encode(inner)}") } }
                }
            }
            composable("artist/{id}", id) { ArtistScreen(it.id(), it.onAlbum(), it.onBack()) }
            composable("album/{id}", id) { AlbumScreen(it.id(), it.onBack()) }
            composable("search") { SearchScreen(it.onArtist(), it.onAlbum(), it.onBack()) }
            composable("settings") { SettingsScreen({ it.ifCurrent { nav.navigate("info") } }, it.onBack()) }
            composable("info") { InfoScreen({ file -> it.ifCurrent { nav.navigate("license/$file") } }, it.onBack()) }
            composable("license/{file}") { LicenseScreen(requireNotNull(it.arguments?.getString("file")), it.onBack()) }
        }
        if (tab != null) TabBar(tab) { nav.openTab(it) }
    }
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
    NavigationBar(containerColor = c.raised) {
        for (tab in Tab.entries) {
            NavigationBarItem(
                selected = tab == current,
                onClick = { if (tab != current) onTab(tab) },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(stringResource(tab.label), maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = c.heading, selectedTextColor = c.heading, indicatorColor = c.tint,
                    unselectedIconColor = c.mark, unselectedTextColor = c.body,
                ),
            )
        }
    }
}

/** Frame of the three tabs: search, settings, scan progress. Without a music folder it asks for one. */
@Composable
private fun TabScreen(nav: NavController, title: String? = null, onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalClearColors.current
    val folders by libraryState("folders") { folders }
    val scan by libraryState("scan") { scan }
    Scaffold(
        containerColor = c.page,
        topBar = {
            ClearTopBar(title ?: stringResource(R.string.app_name), onBack) {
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
