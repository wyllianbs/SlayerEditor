package com.slayereditor.app.engine

import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption

/**
 * Reads and writes source files without damaging their bytes. Most files are UTF-8;
 * one that is not is read in a single-byte charset, which maps every byte to one
 * character and back, so opening and saving it changes nothing but the edits. A file
 * using the Windows-1252 punctuation (curly quotes, dashes, €) is read as Windows-1252,
 * so those show as themselves; any other is read as ISO-8859-1.
 */
object TextCodec {
    const val LATIN1 = "ISO-8859-1"
    const val WINDOWS_1252 = "windows-1252"

    /** Bytes that Windows-1252 leaves undefined: a file holding one is not Windows-1252. */
    private val undefined1252 = setOf(0x81, 0x8D, 0x8F, 0x90, 0x9D)

    /** The text of [bytes] and the charset it was read with (null = UTF-8). */
    fun decode(bytes: ByteArray): Pair<String, String?> = try {
        val text = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
        text to null
    } catch (_: CharacterCodingException) {
        var c1 = false
        var latinOnly = false
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            if (v in 0x80..0x9F) {
                if (v in undefined1252) latinOnly = true else c1 = true
            }
        }
        if (c1 && !latinOnly) String(bytes, Charset.forName(WINDOWS_1252)) to WINDOWS_1252
        else String(bytes, Charsets.ISO_8859_1) to LATIN1
    }

    /**
     * The bytes for [text] in [charset] (null = UTF-8), and the charset really used:
     * UTF-8 when the text now holds characters [charset] cannot encode (an emoji typed
     * into a Latin-1 file), rather than writing them as "?".
     */
    fun encode(text: String, charset: String?): Pair<ByteArray, String?> {
        if (charset == null) return text.toByteArray(Charsets.UTF_8) to null
        val cs = try { Charset.forName(charset) } catch (_: Exception) { return text.toByteArray(Charsets.UTF_8) to null }
        return try {
            val buf = cs.newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .encode(CharBuffer.wrap(text))
            ByteArray(buf.remaining()).also { buf.get(it) } to charset
        } catch (_: CharacterCodingException) {
            text.toByteArray(Charsets.UTF_8) to null
        }
    }

    /**
     * Writes [text] to [file]; returns the charset used (see [encode]). The bytes go to a
     * temporary file next to it, flushed to the disk, which then replaces the file in one
     * step: a full disk or a kill in the middle leaves the old file as it was. The file's
     * permissions (an executable script stays executable) are kept. A symbolic link is
     * written through (the link stays a link).
     */
    fun write(file: File, text: String, charset: String?): String? {
        val (bytes, used) = encode(text, charset)
        val target = if (Files.isSymbolicLink(file.toPath())) file.canonicalFile else file
        // A read-only file stays read-only: replacing it through its folder would bypass that.
        if (target.exists() && !target.canWrite()) throw java.io.IOException("${target.name} is read-only")
        val dir = target.absoluteFile.parentFile
        val tmp = try {
            File.createTempFile(".${target.name}.", ".saving", dir)
        } catch (_: Exception) {
            null // a folder we may not create files in: write the file in place
        }
        if (tmp == null) {
            FileOutputStream(target).use { out -> out.write(bytes); out.fd.sync() }
            return used
        }
        try {
            FileOutputStream(tmp).use { out -> out.write(bytes); out.fd.sync() }
            if (Files.exists(target.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                try {
                    Files.setPosixFilePermissions(tmp.toPath(), Files.getPosixFilePermissions(target.toPath()))
                } catch (_: Exception) {
                    if (target.canExecute()) tmp.setExecutable(true)
                }
            }
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            tmp.delete() // only left when something failed
        }
        return used
    }
}
