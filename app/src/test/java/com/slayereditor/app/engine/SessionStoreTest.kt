package com.slayereditor.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SessionStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun savesLoadsAndForgetsClosedTabs() {
        val dir = tmp.newFolder("session")
        val store = SessionStore(dir)
        store.save(mapOf("a-1" to "hello", "b-2" to "world"))
        assertEquals("hello", SessionStore(dir).load("a-1"))
        store.save(mapOf("b-2" to "world!"))
        val fresh = SessionStore(dir)
        assertNull(fresh.load("a-1"))
        assertEquals("world!", fresh.load("b-2"))
        assertFalse(File(dir, "a-1.txt").exists())
    }

    @Test fun unchangedTextIsNotRewritten() {
        val dir = tmp.newFolder("session")
        val store = SessionStore(dir)
        store.save(mapOf("t" to "same"))
        val f = File(dir, "t.txt")
        f.setLastModified(1_000L)
        store.save(mapOf("t" to "same"))
        assertEquals(1_000L, f.lastModified())
    }

    @Test fun idsThatAreNotPlainNamesAreIgnored() {
        val dir = tmp.newFolder("session")
        val store = SessionStore(dir)
        store.save(mapOf("../evil" to "x"))
        assertNull(store.load("../evil"))
        assertTrue(dir.listFiles().isNullOrEmpty())
    }
}
