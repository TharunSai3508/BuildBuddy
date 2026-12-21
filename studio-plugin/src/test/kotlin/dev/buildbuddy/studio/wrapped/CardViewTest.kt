package dev.buildbuddy.studio.wrapped

import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CardViewTest {

    @Test
    fun `without a usable built-in browser the panel gets no view instead of an error`() {
        // Headless and without an IDE, JCEF cannot run: this is the fallback path.
        assertNull(CardView.create())
    }
}
