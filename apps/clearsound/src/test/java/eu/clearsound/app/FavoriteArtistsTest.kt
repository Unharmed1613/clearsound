package eu.clearsound.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.ArtistDetail
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.UNKNOWN_ARTIST_ID
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.scan.ScanProgress
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w400dp-h800dp")
class FavoriteArtistsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val library = object : FakeLibrary() {
        override val folders = flowOf(listOf(MusicFolder(1, "content://x/1", "p:M", "M", lastScanAt = 1)))
        override val scan = flowOf(ScanProgress(false, 0, 0))
        override val artists = flowOf(listOf(ArtistRow(1, "Björk", 1, 0), ArtistRow(UNKNOWN_ARTIST_ID, null, 1, 0)))
        override val playlists = flowOf(emptyList<eu.clearsound.core.library.PlaylistRow>())
        override fun artist(id: Long) =
            flowOf(ArtistDetail(ArtistRow(id, "Page of $id".takeIf { id != UNKNOWN_ARTIST_ID }, 1, 0), emptyList(), emptyList()))
    }

    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    @Before fun open() {
        setLibrary(library)
        rule.setContent { ClearTheme { AppNavigation(FakePlayer(), FakeSettings()) } }
        rule.openTab("Artists")
    }
    @After fun close() = setLibrary(null)

    private fun tap(text: String) = rule.onNodeWithText(text).performClick()
    private fun heart() = rule.onNodeWithContentDescription("Favorite: Page of 1")

    @Test fun heartOnThePageSetsAndRemoves() {
        tap("Björk")
        heart().assertIsOff().performClick()
        heart().assertIsOn()
        assertEquals(listOf(1L), library.favoriteArtists.value.map { it.id })
        heart().performClick()
        heart().assertIsOff()
        assertEquals(emptyList<ArtistRow>(), library.favoriteArtists.value)
    }

    @Test fun unknownArtistHasNoHeart() {
        tap("Unknown artist")
        rule.waitForIdle()
        rule.onAllNodesWithContentDescription("Favorite", substring = true).assertCountEquals(0)
    }

    @Test fun listsTabLeadsToFavoriteArtists() {
        library.favoriteArtists.value = listOf(ArtistRow(5, "Travis", 1, 0))
        rule.openTab("Lists")
        tap("Favorite artists")
        tap("Travis")
        rule.onNodeWithText("Page of 5").assertIsDisplayed()
    }

    @Test fun theLatestComesFirst() {
        library.favoriteArtists.value = listOf(ArtistRow(5, "Travis", 1, 0), ArtistRow(6, "Anna", 1, 0))
        rule.openTab("Lists")
        tap("Favorite artists")
        fun left(name: String) = rule.onNodeWithText(name).fetchSemanticsNode().boundsInRoot.left
        assertTrue(left("Travis") < left("Anna"))
    }

    @Test fun emptyListExplainsTheHeart() {
        rule.openTab("Lists")
        tap("Favorite artists")
        rule.onNodeWithText("No favorite artists yet").assertIsDisplayed()
        rule.onNodeWithText("Tap the heart on the page of an artist.").assertIsDisplayed()
    }
}
