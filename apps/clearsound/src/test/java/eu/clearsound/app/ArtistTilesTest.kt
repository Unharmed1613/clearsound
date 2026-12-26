package eu.clearsound.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w360dp-h800dp")
class ArtistTilesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val names = listOf("Anna", "Bernd", "Clara", "Doris")
    private val library = object : FakeLibrary() {
        override val folders = flowOf(listOf(MusicFolder(1, "content://x/1", "p:M", "M", lastScanAt = 1)))
        override val scan = flowOf(ScanProgress(false, 0, 0))
        override val artists = flowOf(names.mapIndexed { i, name -> ArtistRow(i + 1L, name, 1, 0) } + ArtistRow(UNKNOWN_ARTIST_ID, null, 1, 0))
        override fun artist(id: Long) = flowOf(ArtistDetail(ArtistRow(id, "Page of $id", 1, 0), emptyList(), emptyList()))
    }

    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    @Before fun open() {
        setLibrary(library)
        rule.setContent { ClearTheme { AppNavigation(FakePlayer(), FakeSettings()) } }
        rule.openTab("Artists")
    }
    @After fun close() = setLibrary(null)

    private fun place(text: String) = rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot

    @Test fun threeStandSideBySideAndTheUnknownOneComesLast() {
        assertEquals(1, listOf("Anna", "Bernd", "Clara").map { place(it).top }.distinct().size)
        assertEquals(place("Doris").top, place("Unknown artist").top)
        assert(place("Doris").top > place("Clara").top)
        assert(place("Unknown artist").left > place("Doris").left)
    }

    @Test fun aTileIsOneElementWithTheName() {
        rule.onNodeWithText("Bernd").assertHasClickAction().assertTextEquals("Bernd")
    }

    @Test fun aTapOpensTheArtist() {
        rule.onNodeWithText("Bernd").performClick()
        rule.onNodeWithText("Page of 2").assertIsDisplayed()
    }
}
