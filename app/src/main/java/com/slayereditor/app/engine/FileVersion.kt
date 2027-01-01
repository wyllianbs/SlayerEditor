package com.slayereditor.app.engine

import java.io.File
import java.security.MessageDigest

/**
 * Tells one content of a file from another, to notice that something else (a command in
 * the terminal) changed a file the editor has open. It is the content that counts, not
 * the time: a file touched, or changed and changed back, is still the same version.
 * A short text, so it is saved with the session and also covers changes made while the
 * app was closed.
 */
object FileVersion {
    /** Above this the time stands for the content: the editor opens nothing near this size. */
    private const val HASH_LIMIT = 16L * 1024 * 1024

    fun of(bytes: ByteArray): String =
        "${bytes.size}:" + MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun of(file: File): String {
        val size = file.length()
        return if (size > HASH_LIMIT) "$size:@${file.lastModified()}" else of(file.readBytes())
    }

    /** [file] still holds [version]. Another size answers without reading it. */
    fun matches(file: File, version: String): Boolean =
        file.length().toString() == version.substringBefore(':') && of(file) == version
}
