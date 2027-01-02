package eu.clearsound.app.search

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearsound.app.R
import eu.clearsound.app.player.LocalPlayer
import eu.clearsound.app.player.PlayFrom
import eu.clearsound.app.player.currentTrack
import eu.clearsound.app.player.playRequest
import eu.clearsound.app.ui.AlbumListRow
import eu.clearsound.app.ui.ArtistListRow
import eu.clearsound.app.ui.BackButton
import eu.clearsound.app.ui.EmptyState
import eu.clearsound.app.ui.SectionTitle
import eu.clearsound.app.ui.TrackListRow
import eu.clearsound.app.ui.AppMenu
import eu.clearsound.app.ui.artistsAndAlbum
import eu.clearsound.app.ui.library
import eu.clearsound.core.design.LocalClearColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(onArtist: (Long) -> Unit, onAlbum: (Long) -> Unit, onBack: () -> Unit) {
    val c = LocalClearColors.current
    val library = library()
    val model = viewModel { SearchViewModel(library, createSavedStateHandle()) }
    val state by model.state.collectAsStateWithLifecycle()
    val player = LocalPlayer.current
    val current by currentTrack()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Only when the search is opened, not when coming back to the results.
    var focused by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!focused) focus.requestFocus()
        focused = true
    }
    Scaffold(
        containerColor = c.page,
        topBar = {
            TopAppBar(
                navigationIcon = { BackButton(onBack) },
                title = {
                    TextField(
                        model.query, model::onQuery,
                        Modifier.fillMaxWidth().focusRequester(focus),
                        placeholder = { Text(stringResource(R.string.search_hint), maxLines = 1) },
                        singleLine = true,
                        trailingIcon = {
                            if (model.query.isNotEmpty()) {
                                IconButton({
                                    model.onQuery("")
                                    focus.requestFocus()
                                }) { Icon(Icons.Outlined.Close, stringResource(R.string.search_clear)) }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                            focusedTextColor = c.heading, unfocusedTextColor = c.heading, cursorColor = c.mark,
                            focusedPlaceholderColor = c.body, unfocusedPlaceholderColor = c.body,
                            focusedIndicatorColor = c.mark, unfocusedIndicatorColor = c.mark,
                            focusedTrailingIconColor = c.mark, unfocusedTrailingIconColor = c.mark,
                        ),
                    )
                },
                actions = { AppMenu() },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.page, scrolledContainerColor = c.page, navigationIconContentColor = c.mark),
            )
        },
    ) { padding ->
        when (val s = state) {
            SearchState.Start -> Unit
            is SearchState.NoResults ->
                EmptyState(stringResource(R.string.search_none, s.query), modifier = Modifier.padding(padding).imePadding())
            is SearchState.Found -> LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = padding) {
                val found = s.result
                if (found.artists.isNotEmpty()) {
                    item { SectionTitle(stringResource(R.string.tab_artists)) }
                    items(found.artists, key = { "r${it.id}" }) { ArtistListRow(it) { onArtist(it.id) } }
                }
                if (found.albums.isNotEmpty()) {
                    item { SectionTitle(stringResource(R.string.tab_albums)) }
                    items(found.albums, key = { "a${it.id}" }) { AlbumListRow(it, showArtist = true) { onAlbum(it.id) } }
                }
                if (found.tracks.isNotEmpty()) {
                    item { SectionTitle(stringResource(R.string.tracks)) }
                    items(found.tracks, key = { "t${it.id}" }) { 
                        TrackListRow(it, it.artistsAndAlbum(), it.id == current) {
                            keyboard?.hide()
                            player.play(playRequest(PlayFrom.SINGLE, found.tracks, it.id))
                        }
                    }
                }
            }
        }
    }
}
