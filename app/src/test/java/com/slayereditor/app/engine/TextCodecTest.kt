package com.slayereditor.app.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextCodecTest {
    @Test fun utf8IsReadAsUtf8() {
        val (text, cs) = TextCodec.decode("ação 🙂".toByteArray(Charsets.UTF_8))
        assertEquals("ação 🙂", text)
        assertNull(cs)
    }

    @Test fun latin1FileRoundTripsByteForByte() {
        val bytes = byteArrayOf('o'.code.toByte(), 0xE7.toByte(), 0xE3.toByte(), 'o'.code.toByte()) // "oção" in Latin-1
        val (text, cs) = TextCodec.decode(bytes)
        assertEquals(TextCodec.LATIN1, cs)
        assertEquals("oção", text)
        val (back, used) = TextCodec.encode(text, cs)
        assertArrayEquals(bytes, back)
        assertEquals(TextCodec.LATIN1, used)
    }

    @Test fun textLatin1CannotHoldIsSavedAsUtf8() {
        val (bytes, used) = TextCodec.encode("€ 🙂", TextCodec.LATIN1)
        assertNull(used)
        assertEquals("€ 🙂", String(bytes, Charsets.UTF_8))
    }
}
