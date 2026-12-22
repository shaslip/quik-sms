package dev.octoshrimpy.quik.feature.compose

import android.text.Spanned
import android.text.style.ClickableSpan
import android.view.View
import dev.octoshrimpy.quik.feature.compose.MessagesAdapter.Companion.BubbleTapAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class MessagesAdapterSelectionTest {

    /**
     * Mirrors Android's [android.text.SpannedString] hierarchy: implements [Spanned] (NOT [android.text.Spannable]),
     * which is what [android.widget.TextView] stores when movementMethod is null.
     */
    private class NonSpannableSpannedText(
        private val content: String,
        private val entries: List<SpanEntry>
    ) : CharSequence by content, Spanned {
        data class SpanEntry(val span: Any, val start: Int, val end: Int, val flags: Int)

        @Suppress("UNCHECKED_CAST")
        override fun <T : Any?> getSpans(start: Int, end: Int, type: Class<T>?): Array<T> {
            val targetType = type ?: Any::class.java
            val matched = entries
                .filter { targetType.isInstance(it.span) && it.start <= end && it.end >= start }
                .map { it.span }
            val array = java.lang.reflect.Array.newInstance(targetType, matched.size) as Array<T>
            matched.forEachIndexed { index, item -> array[index] = item as T }
            return array
        }

        override fun getSpanStart(tag: Any?): Int = entries.firstOrNull { it.span === tag }?.start ?: -1
        override fun getSpanEnd(tag: Any?): Int = entries.firstOrNull { it.span === tag }?.end ?: -1
        override fun getSpanFlags(tag: Any?): Int = entries.firstOrNull { it.span === tag }?.flags ?: 0
        override fun nextSpanTransition(start: Int, limit: Int, type: Class<*>?): Int = limit
    }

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

    @Test
    fun findClickableSpanInText_resolvesClickableSpanOnNonSpannableSpannedString() {
        val linkSpan = object : ClickableSpan() {
            override fun onClick(widget: View) = Unit
        }
        val text = "Visit https://example.com/offer today"
        val linkStart = text.indexOf("https://")
        val linkEnd = linkStart + "https://example.com/offer".length
        val spannedOnly = NonSpannableSpannedText(
            content = text,
            entries = listOf(
                NonSpannableSpannedText.SpanEntry(
                    span = linkSpan,
                    start = linkStart,
                    end = linkEnd,
                    flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            )
        )

        assertSame(linkSpan, MessagesAdapter.findClickableSpanInText(spannedOnly, linkStart))
        assertSame(linkSpan, MessagesAdapter.findClickableSpanInText(spannedOnly, linkStart + 8))
        assertSame(linkSpan, MessagesAdapter.findClickableSpanInText(spannedOnly, linkEnd))
        assertNull(MessagesAdapter.findClickableSpanInText(spannedOnly, 1))
        assertNull(MessagesAdapter.findClickableSpanInText(spannedOnly, text.length - 1))
        assertNull(MessagesAdapter.findClickableSpanInText(spannedOnly, -1))
        assertNull(MessagesAdapter.findClickableSpanInText(spannedOnly, text.length + 1))
        assertNull(MessagesAdapter.findClickableSpanInText(text, linkStart + 2))
    }
}
