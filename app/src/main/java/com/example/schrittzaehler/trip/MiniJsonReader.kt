package com.example.schrittzaehler.trip

import java.io.IOException
import java.io.Reader

/**
 * Minimaler Streaming-JSON-Parser (Pull-Parser). Router-Antworten über lange Strecken sind mehrere
 * Megabyte groß; ein vollständiger Baum im Speicher wäre auf Handys unnötig teuer.
 * Nicht validierend: Kommas und Doppelpunkte werden als Trennzeichen übersprungen.
 */
class MiniJsonReader(private val reader: Reader) {

    enum class Token { BEGIN_OBJECT, END_OBJECT, BEGIN_ARRAY, END_ARRAY, NAME, STRING, NUMBER, BOOLEAN, NULL, END_DOCUMENT }

    private var peeked = -2 // -2 = nichts vorgelesen
    private val inObject = ArrayList<Boolean>()
    private var expectName = false
    private val buf = StringBuilder()

    private fun readChar(): Int {
        if (peeked != -2) { val c = peeked; peeked = -2; return c }
        return reader.read()
    }

    private fun peekChar(): Int {
        if (peeked == -2) peeked = reader.read()
        return peeked
    }

    private fun skipSeparators(): Int {
        while (true) {
            val c = peekChar()
            if (c == -1) return -1
            if (c == ' '.code || c == '\n'.code || c == '\r'.code || c == '\t'.code || c == ','.code || c == ':'.code) {
                readChar()
            } else {
                return c
            }
        }
    }

    fun peek(): Token {
        val c = skipSeparators()
        return when {
            c == -1 -> Token.END_DOCUMENT
            c == '{'.code -> Token.BEGIN_OBJECT
            c == '}'.code -> Token.END_OBJECT
            c == '['.code -> Token.BEGIN_ARRAY
            c == ']'.code -> Token.END_ARRAY
            c == '"'.code -> if (inObject.isNotEmpty() && inObject.last() && expectName) Token.NAME else Token.STRING
            c == 't'.code || c == 'f'.code -> Token.BOOLEAN
            c == 'n'.code -> Token.NULL
            else -> Token.NUMBER
        }
    }

    fun hasNext(): Boolean {
        val t = peek()
        return t != Token.END_OBJECT && t != Token.END_ARRAY && t != Token.END_DOCUMENT
    }

    fun beginObject() {
        expect(Token.BEGIN_OBJECT)
        readChar()
        inObject.add(true)
        expectName = true
    }

    fun endObject() {
        expect(Token.END_OBJECT)
        readChar()
        inObject.removeAt(inObject.size - 1)
        valueDone()
    }

    fun beginArray() {
        expect(Token.BEGIN_ARRAY)
        readChar()
        inObject.add(false)
    }

    fun endArray() {
        expect(Token.END_ARRAY)
        readChar()
        inObject.removeAt(inObject.size - 1)
        valueDone()
    }

    fun nextName(): String {
        expect(Token.NAME)
        val s = readString()
        expectName = false
        return s
    }

    fun nextString(): String {
        expect(Token.STRING)
        val s = readString()
        valueDone()
        return s
    }

    fun nextDouble(): Double {
        expect(Token.NUMBER)
        buf.setLength(0)
        while (true) {
            val c = peekChar()
            if (c == -1 || c == ','.code || c == '}'.code || c == ']'.code || c == ' '.code ||
                c == '\n'.code || c == '\r'.code || c == '\t'.code || c == ':'.code
            ) break
            buf.append(readChar().toChar())
        }
        valueDone()
        return buf.toString().toDoubleOrNull() ?: throw IOException("Ungültige Zahl: $buf")
    }

    fun nextBoolean(): Boolean {
        expect(Token.BOOLEAN)
        val first = readChar()
        val word = if (first == 't'.code) "rue" else "alse"
        for (ch in word) if (readChar() != ch.code) throw IOException("Ungültiges Literal")
        valueDone()
        return first == 't'.code
    }

    fun nextNull() {
        expect(Token.NULL)
        readChar()
        for (ch in "ull") if (readChar() != ch.code) throw IOException("Ungültiges Literal")
        valueDone()
    }

    /** Überspringt den nächsten Wert samt aller verschachtelten Inhalte. */
    fun skipValue() {
        when (peek()) {
            Token.BEGIN_OBJECT -> {
                beginObject()
                while (hasNext()) { nextName(); skipValue() }
                endObject()
            }
            Token.BEGIN_ARRAY -> {
                beginArray()
                while (hasNext()) skipValue()
                endArray()
            }
            Token.STRING -> nextString()
            Token.NUMBER -> nextDouble()
            Token.BOOLEAN -> nextBoolean()
            Token.NULL -> nextNull()
            else -> throw IOException("Unerwartetes Token beim Überspringen")
        }
    }

    private fun valueDone() {
        if (inObject.isNotEmpty() && inObject.last()) expectName = true
    }

    private fun expect(t: Token) {
        val actual = peek()
        if (actual != t) throw IOException("JSON: erwartet $t, gefunden $actual")
    }

    private fun readString(): String {
        readChar() // öffnendes "
        buf.setLength(0)
        while (true) {
            val c = readChar()
            when (c) {
                -1 -> throw IOException("JSON: String nicht beendet")
                '"'.code -> return buf.toString()
                '\\'.code -> {
                    when (val e = readChar()) {
                        '"'.code -> buf.append('"')
                        '\\'.code -> buf.append('\\')
                        '/'.code -> buf.append('/')
                        'b'.code -> buf.append('\b')
                        'f'.code -> buf.append('\u000C')
                        'n'.code -> buf.append('\n')
                        'r'.code -> buf.append('\r')
                        't'.code -> buf.append('\t')
                        'u'.code -> {
                            var v = 0
                            repeat(4) {
                                val h = Character.digit(readChar(), 16)
                                if (h < 0) throw IOException("JSON: ungültiges \\u")
                                v = v * 16 + h
                            }
                            buf.append(v.toChar())
                        }
                        else -> throw IOException("JSON: ungültige Escape-Sequenz $e")
                    }
                }
                else -> buf.append(c.toChar())
            }
        }
    }
}
