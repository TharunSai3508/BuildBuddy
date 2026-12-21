package dev.buildbuddy.store

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JsonParserTest {

    @Test
    fun `parses the shapes we actually write`() {
        val json = JsonParser.parse(
            """{"a":1,"b":"two","c":true,"d":null,"e":[1,2,3],"f":{"g":-2.5}}"""
        )
        assertEquals(1, json.int("a"))
        assertEquals("two", json.str("b"))
        assertEquals(true, json.bool("c", false))
        assertNull(json["d"])
        assertEquals(3, json.array("e").size)
        assertEquals(-2.5, json.obj("f")?.get("g")?.double())
    }

    @Test
    fun `unescapes strings`() {
        val json = JsonParser.parse("""{"s":"line\nbreak \"quoted\" \\ é"}""")
        assertEquals("line\nbreak \"quoted\" \\ é", json.str("s"))
    }

    @Test
    fun `round trips every escape we produce`() {
        val nasty = "tab\there \"quotes\" back\\slash \u0007 newline\n carriage\r"
        val encoded = JsonWriter().obj { put("s", nasty) }
        assertEquals(nasty, JsonParser.parse(encoded).str("s"))
    }

    @Test
    fun `corrupt input returns null instead of throwing`() {
        assertNull(JsonParser.parseOrNull("{not json"))
        assertNull(JsonParser.parseOrNull(""))
        assertNull(JsonParser.parseOrNull("""{"a":1}trailing"""))
        assertNull(JsonParser.parseOrNull("""{"a":}"""))
    }

    @Test
    fun `missing and wrongly typed fields fall back`() {
        val json = JsonParser.parse("""{"n":"not a number"}""")
        assertEquals(7L, json.num("n", 7))
        assertEquals(7L, json.num("absent", 7))
        assertEquals("x", json.str("absent", "x"))
        assertTrue(json.array("absent").isEmpty())
    }

    @Test
    fun `writer omits nulls and trims whole doubles`() {
        val text = JsonWriter().obj {
            put("kept", "yes")
            put("dropped", null as String?)
            put("whole", 2.0)
            put("fraction", 2.5)
        }
        assertEquals("""{"kept":"yes","whole":2,"fraction":2.5}""", text)
    }
}
