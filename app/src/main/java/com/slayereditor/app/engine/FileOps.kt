package com.slayereditor.app.engine

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

object FileOps {
    /**
     * Deletes [root] and everything under it WITHOUT following symbolic links: a link is
     * removed, never what it points to. (Kotlin's deleteRecursively follows links to
     * folders, so a project holding a link to /usr would wipe Debian's /usr.)
     * Returns true when nothing is left.
     */
    fun deleteTreeNoFollow(root: File): Boolean {
        val start = root.toPath()
        if (!Files.exists(start, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return true
        Files.walkFileTree(start, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                try { Files.deleteIfExists(file) } catch (_: IOException) {}
                return FileVisitResult.CONTINUE
            }

            override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                try { Files.deleteIfExists(file) } catch (_: IOException) {}
                return FileVisitResult.CONTINUE
            }

            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                try { Files.deleteIfExists(dir) } catch (_: IOException) {}
                return FileVisitResult.CONTINUE
            }
        })
        return !Files.exists(start, java.nio.file.LinkOption.NOFOLLOW_LINKS)
    }

    /**
     * A name for a single file or folder: not empty, no path separator, not "." or "..".
     * Rejecting these keeps a rename from moving the file to another folder (or out of
     * the Debian root).
     */
    fun isValidName(name: String): Boolean =
        name.isNotEmpty() && name != "." && name != ".." && '/' !in name && '\u0000' !in name

    /** Debian's own top-level folders: never a project folder, never "kept" across a reinstall. */
    val SYSTEM_DIRS = setOf(
        "bin", "boot", "dev", "etc", "lib", "lib32", "lib64", "libx32", "proc", "run",
        "sbin", "sdcard", "sys", "tmp", "usr", "var",
    )

    /**
     * An absolute proot path with "." and ".." resolved ("/root/a/../b" -> "/root/b"), or
     * null when it is relative or climbs above "/".
     */
    fun normalizeProotPath(path: String): String? {
        val trimmed = path.trim()
        if (!trimmed.startsWith("/") || '\u0000' in trimmed) return null
        val segments = ArrayList<String>()
        for (part in trimmed.split('/')) {
            when (part) {
                "", "." -> {}
                ".." -> if (segments.isEmpty()) return null else segments.removeAt(segments.size - 1)
                else -> segments.add(part)
            }
        }
        return "/" + segments.joinToString("/")
    }

    /**
     * [path] as a project folder, normalized, or null when it is not one: relative, the
     * root itself, climbing above it, or inside one of Debian's system folders.
     */
    fun projectDirOrNull(path: String): String? {
        val normalized = normalizeProotPath(path) ?: return null
        val first = normalized.removePrefix("/").substringBefore('/')
        if (first.isEmpty() || first in SYSTEM_DIRS) return null
        return normalized
    }

    /**
     * [name], or the first "<base>-2.<ext>", "<base>-3.<ext>"... that does not exist in
     * [dir] (a dangling link counts as taken). Dotfiles and names without an extension
     * get the number at the end.
     */
    fun freeName(dir: File, name: String): String {
        if (!present(File(dir, name))) return name
        val dot = name.lastIndexOf('.')
        val (base, ext) = if (dot > 0) name.substring(0, dot) to name.substring(dot) else name to ""
        var n = 2
        while (present(File(dir, "$base-$n$ext"))) n++
        return "$base-$n$ext"
    }

    /**
     * Copies [src] to [dst] like `cp -a` would for links: a symbolic link is copied as a
     * link, never followed (so a link to /usr does not copy all of /usr). False when
     * something could not be copied; what was copied stays.
     */
    fun copyTreeNoFollow(src: File, dst: File): Boolean {
        val from = src.toPath()
        val to = dst.toPath()
        var ok = true
        Files.walkFileTree(from, object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                try { Files.createDirectories(to.resolve(from.relativize(dir).toString())) } catch (_: IOException) { ok = false }
                return FileVisitResult.CONTINUE
            }

            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                val target = to.resolve(from.relativize(file).toString())
                try {
                    if (attrs.isSymbolicLink) Files.createSymbolicLink(target, Files.readSymbolicLink(file))
                    else Files.copy(file, target, java.nio.file.StandardCopyOption.COPY_ATTRIBUTES)
                } catch (_: IOException) { ok = false }
                return FileVisitResult.CONTINUE
            }

            override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                ok = false
                return FileVisitResult.CONTINUE
            }
        })
        return ok
    }

    private fun present(f: File) = Files.exists(f.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)
    private fun realDir(f: File) = f.isDirectory && !Files.isSymbolicLink(f.toPath())

    /**
     * Moves [src] to [dst] without ever losing data. Two folders are merged entry by
     * entry. When both sides hold a file of the same name, what is in [dst] stays and
     * the one from [src] is kept beside it as "<name>.before-reset". Returns true when
     * [src] was fully moved (it no longer exists).
     */
    fun moveMerging(src: File, dst: File): Boolean {
        if (!present(src)) return true
        if (!present(dst)) {
            dst.parentFile?.mkdirs()
            return src.renameTo(dst)
        }
        if (realDir(src) && realDir(dst)) {
            var all = true
            src.listFiles()?.forEach { if (!moveMerging(it, File(dst, it.name))) all = false }
            return all && src.delete()
        }
        var keep = File(dst.parentFile, dst.name + ".before-reset")
        var n = 2
        while (present(keep)) keep = File(dst.parentFile, dst.name + ".before-reset-" + n++)
        return src.renameTo(keep)
    }
}
