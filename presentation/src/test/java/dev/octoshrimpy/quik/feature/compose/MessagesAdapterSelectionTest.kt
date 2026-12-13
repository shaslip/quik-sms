package dev.octoshrimpy.quik.feature.compose

import dev.octoshrimpy.quik.feature.compose.MessagesAdapter.Companion.BubbleTapAction
import org.junit.Assert.assertEquals
import org.junit.Test

class MessagesAdapterSelectionTest {

    @Test
    fun resolveBubbleTapAction_whenMultiSelectActive_alwaysTogglesSelectionEvenOnLinks() {
        assertEquals(
            BubbleTapAction.TOGGLE_SELECTION,
            MessagesAdapter.resolveBubbleTapAction(hasSelection = true, hasClickedSpan = false)
        )
        assertEquals(
            BubbleTapAction.TOGGLE_SELECTION,
            MessagesAdapter.resolveBubbleTapAction(hasSelection = true, hasClickedSpan = true)
        )
    }

    @Test
    fun resolveBubbleTapAction_whenNoActiveSelection_opensLinkOrTogglesStatus() {
        assertEquals(
            BubbleTapAction.OPEN_LINK,
            MessagesAdapter.resolveBubbleTapAction(hasSelection = false, hasClickedSpan = true)
        )
        assertEquals(
            BubbleTapAction.TOGGLE_STATUS,
            MessagesAdapter.resolveBubbleTapAction(hasSelection = false, hasClickedSpan = false)
        )
    }
}
