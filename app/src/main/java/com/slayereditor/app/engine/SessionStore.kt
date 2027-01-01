package com.slayereditor.app.engine

import java.io.File
import java.io.FileOutputStream

/**
 * The text of the open editor tabs, one file per tab in [dir] (the app's private
 * storage, outside Auto Backup). The rest of the session (settings, tab list) stays in
 * SharedPreferences, which is small this way: the whole XML used to be rewritten with
 * every tab's text after each pause in typing, and loaded into memory at start.
 *
 * Only tabs whose text changed since the last [save] are written, each through a
 * temporary file and a rename, so a crash mid-write never leaves half a tab behind.
 * Not thread-safe: callers serialize [save] (the view model does, under its lock).
 */
class SessionStore(private val dir: File) {
    private val written = HashMap<String, String>()

    private fun fileFor(id: String): File? =
        if (id.isNotEmpty() && id.all { it.isLetterOrDigit() || it == '-' || it == '_' }) File(dir, "$id.txt") else null

    /** The saved text of tab [id], or null when there is none. */
    fun load(id: String): String? {
        val f = fileFor(id) ?: return null
        return try {
            if (f.isFile) f.readText().also { written[id] = it } else null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Writes the tabs whose text changed and deletes the files of tabs no longer open.
     * Returns the ids whose text could not be written (a full disk, an I/O error): the
     * caller keeps them some other way, and the next save tries them again.
     */
    fun save(texts: Map<String, String>): Set<String> {
        dir.mkdirs()
        val failed = HashSet<String>()
        for ((id, text) in texts) {
            if (written[id] == text) continue
            val f = fileFor(id) ?: continue
            try {
                val tmp = File(dir, "${f.name}.tmp")
                FileOutputStream(tmp).use { out -> out.write(text.toByteArray()); out.fd.sync() }
                val moved = tmp.renameTo(f) || (f.delete() && tmp.renameTo(f))
                if (moved) written[id] = text else { written.remove(id); failed += id }
            } catch (_: Exception) {
                written.remove(id)
                failed += id
            }
        }
        dir.listFiles()?.forEach { f ->
            val id = f.name.removeSuffix(".tmp").removeSuffix(".txt")
            if (id !in texts) { f.delete(); written.remove(id) }
        }
        return failed
    }
}
