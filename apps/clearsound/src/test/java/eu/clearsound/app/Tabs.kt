package eu.clearsound.app

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performClick

/** In the bar at the bottom. The start page has buttons with the same names. */
fun ComposeTestRule.tab(name: String): SemanticsNodeInteraction = onNode(hasText(name) and isSelectable())

fun ComposeTestRule.openTab(name: String) {
    tab(name).performClick()
    waitForIdle()
}
