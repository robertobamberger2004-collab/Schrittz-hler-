package com.example.schrittzaehler.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.StringReader

class MiniJsonReaderTest {
    private fun reader(s: String) = MiniJsonReader(StringReader(s))

    @Test
    fun readsNestedStructure() {
        val r = reader("""{"a": 1.5, "b": [true, false, null, "x"], "c": {"d": -2e3}}""")
        r.beginObject()
        assertEquals("a", r.nextName()); assertEquals(1.5, r.nextDouble(), 0.0)
        assertEquals("b", r.nextName())
        r.beginArray()
        assertTrue(r.nextBoolean()); assertFalse(r.nextBoolean()); r.nextNull(); assertEquals("x", r.nextString())
        assertFalse(r.hasNext()); r.endArray()
        assertEquals("c", r.nextName())
        r.beginObject(); assertEquals("d", r.nextName()); assertEquals(-2000.0, r.nextDouble(), 0.0); r.endObject()
        assertFalse(r.hasNext()); r.endObject()
    }

    @Test
    fun decodesEscapesAndUnicode() {
        val r = reader("""["a\"b\\c\näß", "Fähre → Straße"]""")
        r.beginArray()
        assertEquals("a\"b\\c\näß", r.nextString())
        assertEquals("Fähre → Straße", r.nextString())
        r.endArray()
    }

    @Test
    fun stringsInArraysAreValuesNotNames() {
        val r = reader("""{"k": ["v1", "v2"], "k2": "v3"}""")
        r.beginObject()
        assertEquals("k", r.nextName())
        r.beginArray(); assertEquals("v1", r.nextString()); assertEquals("v2", r.nextString()); r.endArray()
        assertEquals("k2", r.nextName()); assertEquals("v3", r.nextString())
        r.endObject()
    }

    @Test
    fun skipValueSkipsDeepStructures() {
        val r = reader("""{"skip": {"x": [1, 2, {"y": "z"}], "w": null}, "keep": 7}""")
        r.beginObject()
        assertEquals("skip", r.nextName()); r.skipValue()
        assertEquals("keep", r.nextName()); assertEquals(7.0, r.nextDouble(), 0.0)
        r.endObject()
    }

    @Test
    fun handlesLargeArraysQuickly() {
        val sb = StringBuilder("[")
        for (i in 0 until 200_000) { if (i > 0) sb.append(','); sb.append(i * 0.5) }
        sb.append("]")
        val r = reader(sb.toString())
        r.beginArray()
        var n = 0; var sum = 0.0
        while (r.hasNext()) { sum += r.nextDouble(); n++ }
        r.endArray()
        assertEquals(200_000, n)
        assertEquals(0.5 * 199_999.0 * 200_000.0 / 2, sum, 1.0)
    }

    @Test(expected = IOException::class)
    fun wrongTokenFails() {
        reader("[1]").beginObject()
    }

    @Test(expected = IOException::class)
    fun unterminatedStringFails() {
        val r = reader("[\"abc")
        r.beginArray(); r.nextString()
    }
}
