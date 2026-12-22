package eu.clearsound.core.library.rules

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderRulesTest {
    private fun check(id: String, vararg existing: String) = checkFolder(LOCAL_AUTHORITY, id, existing.toList())

    @Test fun onlyDeviceStorageIsAccepted() = assertEquals(
        FolderCheck.NotLocal,
        checkFolder("com.android.providers.downloads.documents", "raw:/x", emptyList()),
    )

    @Test fun innerFolderIsCovered() {
        assertEquals(FolderCheck.CoveredBy("primary:Music"), check("primary:Music/Rock", "primary:Music"))
        assertEquals(FolderCheck.CoveredBy("1A2B-3C4D:"), check("1A2B-3C4D:Rock", "1A2B-3C4D:"))
    }

    @Test fun similarNameIsNew() = assertEquals(FolderCheck.New, check("primary:Music2", "primary:Music"))

    @Test fun otherVolumeIsNew() = assertEquals(FolderCheck.New, check("1A2B-3C4D:Music", "primary:Music"))

    @Test fun outerFolderReplaces() = assertEquals(
        FolderCheck.Replaces(listOf("primary:Music/Rock", "primary:Music/Pop")),
        check("primary:Music", "primary:Music/Rock", "primary:Music/Pop", "primary:Other"),
    )

    @Test fun sameFolder() = assertEquals(FolderCheck.Same("primary:Music"), check("primary:Music", "primary:Music"))
}
