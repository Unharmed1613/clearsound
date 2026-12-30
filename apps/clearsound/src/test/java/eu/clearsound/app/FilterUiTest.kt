package eu.clearsound.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.GenreRow
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.LibraryFilter
import eu.clearsound.core.library.Matching
import eu.clearsound.core.library.YearFilter
import eu.clearsound.core.library.YearRow
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.scan.ScanProgress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w400dp-h800dp")
class FilterUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val allGenres = MutableStateFlow(listOf(GenreRow(1, "Rock", 1), GenreRow(2, "Jazz", 1), GenreRow(0, null, 1)))

    /** Album and artist: 1 is rock of 1991, 2 is jazz of 1995, 3 has neither. */
    private val library = object : FakeLibrary() {
        override val folders = flowOf(listOf(MusicFolder(1, "content://x/1", "p:M", "M", lastScanAt = 1)))
        override val scan = flowOf(ScanProgress(false, 0, 0))
        override val artists = flowOf(listOf(ArtistRow(1, "Anna", 1, 0), ArtistRow(2, "Bernd", 1, 0), ArtistRow(3, "Carl", 1, 0)))
        override val albums = flowOf(listOf(album(1, "Loud", 1991), album(2, "Smooth", 1995), album(3, "Plain", null)))
        override val genres = allGenres
        override val years = flowOf(listOf(YearRow(1995, 1), YearRow(1991, 1), YearRow(null, 1)))
    }

    private fun album(id: Long, title: String, year: Int?) = AlbumRow(id, title, "X", false, year, CoverRef(id, 1))

    private fun match(filter: LibraryFilter): Matching {
        val byGenre = when (filter.genreId) { null -> setOf(1L, 2L, 3L); 1L -> setOf(1L); 2L -> setOf(2L); else -> setOf(3L) }
        val byYear = when (filter.years) {
            null, YearFilter(1990..1999) -> if (filter.years == null) setOf(1L, 2L, 3L) else setOf(1L, 2L)
            YearFilter(1991..1991) -> setOf(1L)
            YearFilter(1995..1995) -> setOf(2L)
            else -> setOf(3L)
        }
        return (byGenre intersect byYear).let { Matching(it, it) }
    }

    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    @Before fun open() {
        library.matching = ::match
        setLibrary(library)
        rule.setContent { ClearTheme { AppNavigation(FakePlayer(), FakeSettings()) } }
        rule.openTab("Albums")
    }
    @After fun close() = setLibrary(null)

    private fun choose(vararg names: String) {
        rule.onNodeWithContentDescription("Filter").performClick()
        rule.waitForIdle()
        for (name in names) {
            rule.onNode(hasText(name) and hasClickAction()).performScrollTo().performClick()
            rule.waitForIdle()
        }
        rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        rule.waitForIdle()
    }
    private fun remove(name: String) {
        rule.onNodeWithContentDescription("Remove filter: $name").performClick()
        rule.waitForIdle()
    }
    private fun shows(vararg names: String) {
        for (name in listOf("Loud", "Smooth", "Plain", "Anna", "Bernd", "Carl")) {
            val node = rule.onNodeWithText(name)
            if (name in names) node.assertExists() else node.assertDoesNotExist()
        }
    }

    @Test fun genreAndYearWorkTogetherAndGoOneByOne() {
        shows("Loud", "Smooth", "Plain")
        choose("1990s")
        shows("Loud", "Smooth")
        choose("Jazz")
        shows("Smooth")
        remove("1990s")
        shows("Smooth")
        remove("Jazz")
        shows("Loud", "Smooth", "Plain")
    }

    @Test fun aYearIsChosenBelowItsDecade() {
        choose("1990s", "1991")
        shows("Loud")
        rule.onNodeWithContentDescription("Remove filter: 1991").assertExists()
    }

    @Test fun whatHasNoYearCanBeChosen() {
        choose("No year")
        shows("Plain")
    }

    @Test fun artistsAndAlbumsFilterOnTheirOwn() {
        choose("Rock")
        rule.openTab("Artists")
        shows("Anna", "Bernd", "Carl")
        choose("Jazz")
        shows("Bernd")
        rule.openTab("Albums")
        shows("Loud")
    }

    @Test fun nothingFoundKeepsTheLine() {
        choose("1990s", "1991", "Jazz")
        shows()
        rule.onNodeWithText("Nothing matches this filter.").assertExists()
        remove("Jazz")
        shows("Loud")
    }

    @Test fun aGenreThatIsGoneLeavesTheFilter() {
        choose("Rock")
        allGenres.value = allGenres.value.drop(1)
        rule.waitForIdle()
        shows("Loud", "Smooth", "Plain")
    }

    @Test fun hundredsOfGenresComeInParts() {
        allGenres.value = (1L..500).map { GenreRow(it, "Genre $it", 1) }
        rule.onNodeWithContentDescription("Filter").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Genre 1").assertExists()
        rule.onNodeWithText("Genre 500").assertDoesNotExist()
        var last = 0
        while (last < 500) {
            val next = (last + 1..500).lastOrNull { rule.onAllNodesWithText("Genre $it").fetchSemanticsNodes().isNotEmpty() }
            last = checkNotNull(next) { "Nothing comes after $last" }
            rule.onNodeWithText("Genre $last").performScrollTo()
            rule.waitForIdle()
        }
    }

    @Test fun sortingStaysWithAFilter() {
        choose("1990s")
        rule.onNodeWithContentDescription("Sort").performClick()
        rule.onNodeWithText("Year").performClick()
        rule.waitForIdle()
        shows("Loud", "Smooth")
    }
}
