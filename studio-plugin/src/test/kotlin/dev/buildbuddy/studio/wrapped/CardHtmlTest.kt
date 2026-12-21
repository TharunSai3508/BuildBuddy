package dev.buildbuddy.studio.wrapped

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Base64

class CardHtmlTest {

    private val card = "<!doctype html><html><head><title>x</title></head><body>card</body></html>"

    @Test
    fun `the preview fits the card to the panel without touching the card itself`() {
        val preview = CardHtml.fitToPanel(card)
        assertTrue(preview.contains("zoom"), preview)
        assertTrue(preview.indexOf("<script>") < preview.indexOf("</head>"))
        assertTrue(preview.endsWith("<body>card</body></html>"))
    }

    @Test
    fun `a card without a head still gets the script`() {
        assertTrue(CardHtml.fitToPanel("<body>card</body>").contains("<script>"))
    }

    @Test
    fun `the screenshot reply is decoded from DevTools JSON`() {
        val png = byteArrayOf(-119, 80, 78, 71)
        val reply = """{"data":"${Base64.getEncoder().encodeToString(png)}"}"""
        assertEquals(png.toList(), CardHtml.screenshotBytes(reply)!!.toList())
    }

    @Test
    fun `a reply without data is no image`() {
        assertNull(CardHtml.screenshotBytes("""{"error":"nope"}"""))
    }
}
