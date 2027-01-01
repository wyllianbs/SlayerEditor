package com.slayereditor.app.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import com.slayereditor.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.tukaani.xz.XZInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

class LinuxEnvironmentManager(private val context: Context, private val strings: AppStrings) {

    private val linuxDir = File(context.filesDir, "linux")
    val rootfsDir = File(linuxDir, "debian-rootfs")
    private val binDir = File(linuxDir, "bin")
    private val installFlag = File(linuxDir, ".debian_installed_v4")
    private val packagesFlag = File(linuxDir, ".packages_installed_v1")

    /**
     * Debian is set up for this device. The flag holds the image architecture it was
     * installed for (empty in installs older than 4.0); a rootfs of another architecture
     * cannot run under this app's proot, so it counts as not installed and is redone.
     */
    fun isInstalled(): Boolean {
        if (!installFlag.exists() || !rootfsDir.exists()) return false
        val installedArch = (try { installFlag.readText().trim() } catch (_: Exception) { "" })
            .ifEmpty { elfArch(File(rootfsDir, "usr/bin/bash")) }
        return installedArch == null || installedArch == lxcArch
    }

    /** The image architecture an ELF binary was built for ("arm64"/"amd64"), or null if unknown. */
    private fun elfArch(file: File): String? {
        val header = ByteArray(20)
        val read = try { FileInputStream(file).use { it.read(header) } } catch (_: Exception) { return null }
        if (read < 20 || header[0] != 0x7F.toByte() || header[1] != 'E'.code.toByte()) return null
        // e_machine, little endian, at offset 18.
        return when ((header[18].toInt() and 0xFF) or ((header[19].toInt() and 0xFF) shl 8)) {
            183 -> "arm64"  // EM_AARCH64
            62 -> "amd64"   // EM_X86_64
            else -> null
        }
    }

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun isPackagesInstalled(): Boolean {
        if (!packagesFlag.exists()) return false
        // The flag is stale if the Debian environment was reset or reinstalled (a new
        // rootfs has none of the chosen packages). Don't check a specific tool like gcc:
        // C is optional now, so the user may have installed only Python, only Perl, etc.
        if (!isInstalled()) {
            packagesFlag.delete()
            return false
        }
        return true
    }

    /** Not written (a full disk): the next start offers the packages again. */
    fun markPackagesInstalled() { touch(packagesFlag) }

    /** Creates an empty flag file; the callers run where nothing would catch an I/O error. */
    private fun touch(flag: File) {
        try {
            flag.parentFile?.mkdirs()
            flag.createNewFile()
        } catch (e: java.io.IOException) {
            Log.w(TAG, "Could not create $flag", e)
        }
    }

    /**
     * The Debian image architecture for this device, or null when it has none. It must
     * match the proot the system installed for the app (its primary ABI): an x86_64
     * device with ARM translation (emulators, Chromebooks) also lists arm64-v8a, and an
     * ARM image there dies at once with SIGILL. proot exists only for these two ABIs.
     */
    private val lxcArch: String? by lazy {
        val libDir = context.applicationInfo.nativeLibraryDir.orEmpty().trimEnd('/')
        when {
            libDir.endsWith("/arm64") -> "arm64"
            libDir.endsWith("/x86_64") -> "amd64"
            // Otherwise the first supported ABI we ship, in the system's order of preference.
            else -> Build.SUPPORTED_ABIS.firstNotNullOfOrNull { abi ->
                when (abi) {
                    "arm64-v8a" -> "arm64"
                    "x86_64" -> "amd64"
                    else -> null
                }
            }
        }
    }


    fun setupProot(): Boolean {
        try {
            binDir.mkdirs()
            val nativeLibDir = File(context.applicationInfo.nativeLibraryDir)

            val prootSrc = File(nativeLibDir, "libproot.so")
            val tallocSrc = File(nativeLibDir, "libtalloc.so")
            val shmemSrc = File(nativeLibDir, "libandroid-shmem.so")
            val loaderSrc = File(nativeLibDir, "libproot_loader.so")

            if (!prootSrc.exists()) {
                Log.e(TAG, "libproot.so not found in $nativeLibDir")
                return false
            }

            // proot and its loader run from the native library folder (Android forbids
            // running files from the app's data). Only talloc needs a copy here, under the
            // versioned name proot links against (LD_LIBRARY_PATH includes this folder).
            if (!loaderSrc.exists()) {
                Log.e(TAG, "libproot_loader.so not found in $nativeLibDir")
                return false
            }
            if (tallocSrc.exists()) tallocSrc.copyTo(File(binDir, "libtalloc.so.2"), overwrite = true)
            if (shmemSrc.exists()) shmemSrc.copyTo(File(binDir, "libandroid-shmem.so"), overwrite = true)
            // Copies made by versions before 4.0.4, never used.
            listOf("proot", "loader", "libtalloc.so").forEach { File(binDir, it).delete() }
            FileOps.deleteTreeNoFollow(File(binDir, "libexec"))
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to setup proot", e)
            return false
        }
    }

    suspend fun setupEnvironment(keep: List<String>, onProgress: (String) -> Unit): Boolean = withContext(Dispatchers.IO) {
        try {
            Log.d(TAG, "setupEnvironment started, isInstalled=${isInstalled()}")
            if (isInstalled()) return@withContext true
            val (tarball, arch) = downloadImage(onProgress) ?: return@withContext false
            // A rootfs left over (e.g. one of another architecture): keep the user's
            // projects before replacing it; restorePreserved() puts them back.
            installImage(tarball, arch, keep, onProgress)
        } catch (e: Exception) {
            Log.e(TAG, "Debian setup failed", e)
            onProgress(strings.get(R.string.term_error_generic, e.message ?: e.javaClass.simpleName))
            false
        }
    }

    /**
     * Prepares proot and downloads (and verifies) the Debian image, touching nothing
     * installed: the tarball and its architecture, or null after reporting why not.
     */
    private fun downloadImage(onProgress: (String) -> Unit): Pair<File, String>? {
        if (!isNetworkAvailable()) {
            onProgress(strings.get(R.string.term_error_no_internet))
            return null
        }
        onProgress(strings.get(R.string.term_preparing_proot))
        if (!setupProot()) {
            onProgress(strings.get(R.string.term_error_proot_unavailable))
            return null
        }
        val arch = lxcArch
        if (arch == null) {
            onProgress(strings.get(R.string.term_error_proot_unavailable))
            return null
        }
        Log.d(TAG, "Arch: $arch, starting rootfs download")
        // The image (~100 MB) and the unpacked system (~400 MB) must both fit: a full disk in
        // the middle of the unpacking would leave neither the old system nor the new one.
        linuxDir.mkdirs()
        val freeMb = linuxDir.usableSpace / (1024 * 1024)
        if (freeMb < NEEDED_SPACE_MB) {
            onProgress(strings.get(R.string.term_error_no_space, NEEDED_SPACE_MB, freeMb))
            return null
        }
        onProgress(strings.get(R.string.term_downloading_rootfs))
        val tarball = File(linuxDir, "rootfs.tar.xz")
        val result = downloadRootfs(arch, tarball) { progress -> onProgress(progress) }
        if (result != ImageResult.OK) {
            tarball.delete()
            onProgress(strings.get(if (result == ImageResult.NO_CHECKSUM) R.string.term_error_no_checksum else R.string.term_error_download_failed))
            return null
        }
        Log.d(TAG, "Download complete, tarball size: ${tarball.length()}")
        return tarball to arch
    }

    /**
     * Replaces the rootfs with the downloaded [tarball]: the folders [keep] (proot
     * paths) are moved aside first and put back into the new system.
     */
    private fun installImage(tarball: File, arch: String, keep: List<String>, onProgress: (String) -> Unit): Boolean {
        onProgress(strings.get(R.string.term_extracting_debian))
        installFlag.delete()
        packagesFlag.delete()
        if (rootfsDir.exists()) {
            preserve(keep)
            FileOps.deleteTreeNoFollow(rootfsDir)
        }
        rootfsDir.mkdirs()
        val extracted = extractTarXzJava(tarball, rootfsDir) { progress -> onProgress(progress) }
        tarball.delete()
        if (!extracted) {
            onProgress(strings.get(R.string.term_error_extract))
            return false
        }
        onProgress(strings.get(R.string.term_configuring_system))
        configureRootfs()
        clearAptLists()
        restorePreserved()
        installFlag.writeText(arch)
        onProgress(strings.get(R.string.term_debian_installed))
        return true
    }

    private data class Mirror(val baseUrl: String, val region: String)

    private fun getMirrors(arch: String): List<Mirror> {
        val path = "images/debian/trixie/$arch/default/"
        val all = listOf(
            Mirror("$officialImages$path", "global"),
            Mirror("$asianMirror$path", "AS"),
        )
        val country = java.util.Locale.getDefault().country.uppercase()
        val deviceRegion = when (country) {
            in setOf("CN", "JP", "KR", "TW", "HK", "SG", "IN", "TH", "VN", "MY", "ID", "PH", "MO") -> "AS"
            in setOf("BR", "US", "CA", "MX", "AR", "CL", "CO", "PE", "UY", "PY", "VE", "EC", "BO", "CR") -> "AM"
            in setOf("DE", "FR", "GB", "IT", "ES", "PT", "NL", "BE", "CH", "AT", "SE", "NO", "DK", "FI", "PL", "CZ", "RO", "IE", "RU", "UA") -> "EU"
            else -> "global"
        }
        val sorted = all.sortedBy { m ->
            when {
                m.region == deviceRegion -> 0
                m.region == "global" -> 1
                else -> 2
            }
        }
        return sorted
    }

    private enum class ImageResult { OK, FAILED, NO_CHECKSUM }

    /** What a server says about the hash of one image. */
    private sealed interface Checksum {
        data class Found(val sha256: String) : Checksum
        /** The server answered: it does not have that image. */
        data object Absent : Checksum
        /** No answer, or a server error, after every try. */
        data object Unavailable : Checksum
    }

    // Changed only by the tests, which run servers of their own.
    internal var officialImages = PRIMARY_IMAGES
    internal var asianMirror = "https://mirrors.tuna.tsinghua.edu.cn/lxc-images/"
    internal var checksumRetryMs = 2000L

    private fun downloadRootfs(arch: String, dest: File, onProgress: (String) -> Unit): ImageResult {
        val mirrors = getMirrors(arch)
        // Servers that gave no answer in this download: they are not waited for again.
        val down = mutableSetOf<String>()
        var noChecksum = false
        for ((idx, mirror) in mirrors.withIndex()) {
            val host = URL(mirror.baseUrl).host.removePrefix("www.")
            Log.d(TAG, "Trying mirror ${idx + 1}/${mirrors.size}: $host")
            onProgress(strings.get(R.string.term_mirror_trying, idx + 1, mirrors.size, host))
            // Only the newest: a mirror announcing thousands of made-up dates could otherwise
            // make the official server refuse our questions, which counts as no answer.
            val dates = fetchAvailableDates(mirror.baseUrl).take(MAX_DATES)
            Log.d(TAG, "Mirror $host returned ${dates.size} dates: $dates")
            if (dates.isNotEmpty()) onProgress(strings.get(R.string.term_mirror_downloading, host))
            val sdf = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
            val cal = java.util.Calendar.getInstance()
            val recent = List(MAX_DATES) { "${sdf.format(cal.time)}_05:24".also { cal.add(java.util.Calendar.DAY_OF_YEAR, -1) } }
            for (date in (dates + recent).distinct()) {
                when (downloadVerified(mirror.baseUrl, "$date/", dest, down, onProgress)) {
                    ImageResult.OK -> return ImageResult.OK
                    ImageResult.NO_CHECKSUM -> noChecksum = true
                    ImageResult.FAILED -> {}
                }
            }
            onProgress(strings.get(R.string.term_mirror_unavailable, host))
            Log.w(TAG, "Mirror failed: $host")
        }
        return if (noChecksum) ImageResult.NO_CHECKSUM else ImageResult.FAILED
    }

    /** The rootfs.tar.xz hash in the SHA256SUMS of the folder [dirUrl], asked for up to [CHECKSUM_TRIES] times. */
    private fun imageChecksum(dirUrl: String, onProgress: (String) -> Unit): Checksum {
        repeat(CHECKSUM_TRIES) { attempt ->
            if (attempt > 0) {
                onProgress(strings.get(R.string.term_server_retry, URL(dirUrl).host, attempt + 1, CHECKSUM_TRIES))
                Thread.sleep(checksumRetryMs * attempt)
            }
            try {
                val conn = URL("${dirUrl}SHA256SUMS").openConnection() as HttpURLConnection
                // For each address: with IPv6 and IPv4 a silent server takes twice as long.
                conn.connectTimeout = 8000
                conn.readTimeout = 15000
                conn.instanceFollowRedirects = true
                conn.setRequestProperty("User-Agent", "SlayerEditor/1.0")
                try {
                    when (val code = conn.responseCode) {
                        200 -> {
                            val hash = conn.inputStream.bufferedReader().use { it.readText() }.lineSequence()
                                .map { it.trim().split(Regex("\\s+")) }
                                .firstOrNull { it.size == 2 && it[1].removePrefix("*") == "rootfs.tar.xz" }
                                ?.get(0)?.lowercase()
                            return if (hash != null && hash.matches(Regex("[0-9a-f]{64}"))) Checksum.Found(hash) else Checksum.Absent
                        }
                        404, 410 -> return Checksum.Absent
                        else -> Log.w(TAG, "HTTP $code for ${dirUrl}SHA256SUMS")
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (e: java.io.IOException) {
                Log.w(TAG, "Could not fetch ${dirUrl}SHA256SUMS: ${e.message}")
            }
        }
        return Checksum.Unavailable
    }

    /**
     * The hash an image of [baseUrl][build] must have. The project's own server decides
     * whenever it answers: a build it does not have is refused, so a mirror can ship neither
     * a changed image nor one it made up. Only when that server gives no answer is the
     * mirror's own list used. [down] remembers the servers that did not answer.
     */
    private fun trustedChecksum(baseUrl: String, build: String, down: MutableSet<String>, onProgress: (String) -> Unit): Checksum {
        fun ask(server: String, dirUrl: String): Checksum {
            if (server in down) return Checksum.Unavailable
            return imageChecksum(dirUrl, onProgress).also { if (it == Checksum.Unavailable) down += server }
        }
        val official = ask(officialImages, "${officialImages}images/${baseUrl.substringAfter("/images/")}$build")
        if (official != Checksum.Unavailable || baseUrl.startsWith(officialImages)) return official
        return ask(baseUrl, baseUrl + build)
    }

    /**
     * Downloads [baseUrl][build]rootfs.tar.xz and checks it against its hash, which is
     * fetched first: without one nothing is downloaded. A corrupt, truncated or changed
     * file is deleted and the next candidate is tried.
     */
    private fun downloadVerified(baseUrl: String, build: String, dest: File, down: MutableSet<String>, onProgress: (String) -> Unit): ImageResult {
        val dirUrl = baseUrl + build
        val expected = when (val c = trustedChecksum(baseUrl, build, down, onProgress)) {
            is Checksum.Found -> c.sha256
            Checksum.Absent -> {
                Log.w(TAG, "$dirUrl is not in the official list; skipped")
                return ImageResult.FAILED
            }
            Checksum.Unavailable -> {
                Log.w(TAG, "No checksum for $dirUrl; not downloaded")
                return ImageResult.NO_CHECKSUM
            }
        }
        if (!downloadFile("${dirUrl}rootfs.tar.xz", dest, onProgress)) return ImageResult.FAILED
        val actual = sha256(dest)
        if (actual == expected) return ImageResult.OK
        Log.e(TAG, "Checksum mismatch for $dirUrl: expected $expected, got $actual")
        onProgress(strings.get(R.string.term_checksum_mismatch))
        dest.delete()
        return ImageResult.FAILED
    }

    private fun sha256(file: File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(65536)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun fetchAvailableDates(baseUrl: String): List<String> {
        return try {
            val conn = URL(baseUrl).openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 30000
            conn.setRequestProperty("User-Agent", "SlayerEditor/1.0")
            val html = try {
                if (conn.responseCode != 200) return emptyList()
                conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
            val pattern = java.util.regex.Pattern.compile("(\\d{8}_\\d{2})(?::|%3A)(\\d{2})")
            val matcher = pattern.matcher(html)
            val dates = mutableSetOf<String>()
            while (matcher.find()) {
                val prefix = matcher.group(1)
                val suffix = matcher.group(2)
                if (prefix != null && suffix != null) {
                    dates.add("$prefix:$suffix")
                }
            }
            dates.sortedDescending()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch available dates from $baseUrl: ${e.message}")
            emptyList()
        }
    }

    private fun downloadFile(urlStr: String, dest: File, onProgress: (String) -> Unit): Boolean {
        try {
            Log.d(TAG, "Downloading: $urlStr")
            val url = URL(urlStr)
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 30000
            conn.readTimeout = 60000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "SlayerEditor/1.0")

            val responseCode = conn.responseCode
            Log.d(TAG, "Response code: $responseCode for $urlStr")
            if (responseCode != 200) {
                Log.w(TAG, "Download failed: HTTP $responseCode for $urlStr")
                conn.disconnect()
                return false
            }

            val totalBytes = conn.contentLengthLong
            var downloaded = 0L

            conn.inputStream.use { input ->
                FileOutputStream(dest).use { output ->
                    val buffer = ByteArray(65536)
                    var lastReportPercent = -1
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        downloaded += n
                        if (totalBytes > 0) {
                            val percent = (downloaded * 100 / totalBytes).toInt()
                            if (percent != lastReportPercent && percent % 5 == 0) {
                                lastReportPercent = percent
                                onProgress(strings.get(R.string.term_download_progress, percent, (downloaded / 1024 / 1024).toInt()))
                            }
                        }
                    }
                }
            }
            conn.disconnect()
            return dest.length() > 1000
        } catch (e: Exception) {
            Log.e(TAG, "Download failed: $urlStr - ${e.javaClass.simpleName}: ${e.message}", e)
            return false
        }
    }

    private fun extractTarXzJava(tarball: File, destDir: File, onProgress: (String) -> Unit): Boolean {
        var entryCount = 0
        val destCanon = destDir.canonicalPath
        try {
            FileInputStream(tarball).use { fis ->
                BufferedInputStream(fis, 65536).use { bis ->
                    XZInputStream(bis).use { xzis ->
                        TarArchiveInputStream(xzis).use { tar ->
                            var entry = tar.nextEntry
                            while (entry != null) {
                                val outFile = File(destDir, entry.name)

                                val canon = outFile.canonicalPath
                                if (canon != destCanon && !canon.startsWith(destCanon + File.separator)) {
                                    entry = tar.nextEntry
                                    continue
                                }

                                if (entry.isDirectory) {
                                    outFile.mkdirs()
                                } else {
                                    outFile.parentFile?.mkdirs()
                                    if (entry.isSymbolicLink) {
                                        try {
                                            val linkTarget = entry.linkName
                                            val linkPath = outFile.toPath()
                                            java.nio.file.Files.deleteIfExists(linkPath)
                                            java.nio.file.Files.createSymbolicLink(linkPath, java.nio.file.Paths.get(linkTarget))
                                        } catch (_: Exception) {
                                        }
                                    } else if (entry.isLink) {
                                        // A hard link (Android has none for us): a copy of a file
                                        // already unpacked, never of one outside the rootfs, with
                                        // its permissions (the second name of a program runs too).
                                        try {
                                            val linkTarget = File(destDir, entry.linkName)
                                            val targetCanon = linkTarget.canonicalPath
                                            if (targetCanon.startsWith(destCanon + File.separator) && linkTarget.isFile) {
                                                java.nio.file.Files.copy(
                                                    linkTarget.toPath(), outFile.toPath(),
                                                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                                                    java.nio.file.StandardCopyOption.COPY_ATTRIBUTES,
                                                )
                                            }
                                        } catch (_: Exception) {
                                        }
                                    } else {
                                        FileOutputStream(outFile).use { fos ->
                                            tar.copyTo(fos, 65536)
                                        }
                                        if (entry.mode and 0b001_001_001 != 0) {
                                            outFile.setExecutable(true)
                                        }
                                    }
                                }

                                entryCount++
                                if (entryCount % 500 == 0) {
                                    onProgress(strings.plural(R.plurals.term_extract_progress, entryCount, entryCount))
                                }

                                entry = tar.nextEntry
                            }
                        }
                    }
                }
            }
            onProgress(strings.plural(R.plurals.term_extract_done, entryCount, entryCount))
            return entryCount > 100
        } catch (e: Exception) {
            Log.e(TAG, "Extract failed at $entryCount entries", e)
            onProgress(strings.get(R.string.term_extract_error, e.message ?: e.javaClass.simpleName))
            return false
        }
    }

    private fun configureRootfs() {
        val etc = File(rootfsDir, "etc")
        etc.mkdirs()

        writeResolvConf()

        File(etc, "hostname").writeText("SlayerEditor\n")

        val hosts = File(etc, "hosts")
        java.nio.file.Files.deleteIfExists(hosts.toPath())
        hosts.writeText("127.0.0.1       localhost\n127.0.1.1       SlayerEditor\n\n::1 localhost\n")

        val sourcesList = File(etc, "apt/sources.list")
        if (sourcesList.exists()) sourcesList.writeText("")
        val sourcesDir = File(etc, "apt/sources.list.d")
        sourcesDir.mkdirs()
        File(sourcesDir, "debian.sources").writeText(
            "Types: deb\n" +
            "URIs: http://deb.debian.org/debian/\n" +
            "Suites: trixie\n" +
            "Components: main contrib non-free non-free-firmware\n" +
            "Signed-By: /usr/share/keyrings/debian-archive-keyring.gpg\n" +
            "\n" +
            "Types: deb\n" +
            "URIs: http://deb.debian.org/debian-security/\n" +
            "Suites: trixie-security\n" +
            "Components: main contrib non-free non-free-firmware\n" +
            "Signed-By: /usr/share/keyrings/debian-archive-keyring.gpg\n" +
            "\n" +
            "Types: deb\n" +
            "URIs: http://deb.debian.org/debian/\n" +
            "Suites: trixie-updates\n" +
            "Components: main contrib non-free non-free-firmware\n" +
            "Signed-By: /usr/share/keyrings/debian-archive-keyring.gpg\n"
        )

        File(rootfsDir, "root").mkdirs()
        File(rootfsDir, "root/SlayerEditor").mkdirs()
        File(rootfsDir, "tmp").mkdirs()

        val bashrc = File(rootfsDir, "root/.bashrc")
        bashrc.writeText(
            "# ~/.bashrc: executed by bash(1) for non-login shells.\n" +
            "case \$- in\n" +
            "    *i*) ;;\n" +
            "      *) return;;\n" +
            "esac\n\n" +
            "HISTCONTROL=ignoreboth\n" +
            "shopt -s histappend\n" +
            "HISTSIZE=1000\n" +
            "HISTFILESIZE=2000\n" +
            "shopt -s checkwinsize\n\n" +
            "export LANG=C.UTF-8\n" +
            "export TERM=xterm-256color\n\n" +
            "color_prompt=yes\n" +
            "if [ \"\$color_prompt\" = yes ]; then\n" +
            "    PS1='\\[\\033[01;32m\\]\\u@SlayerEditor\\[\\033[00m\\]:\\[\\033[01;34m\\]\\w\\[\\033[00m\\]\\$ '\n" +
            "else\n" +
            "    PS1='\\u@SlayerEditor:\\w\\$ '\n" +
            "fi\n" +
            "unset color_prompt\n\n" +
            "if [ -x /usr/bin/dircolors ]; then\n" +
            "    test -r ~/.dircolors && eval \"\$(dircolors -b ~/.dircolors)\" || eval \"\$(dircolors -b)\"\n" +
            "    alias ls='ls --color=auto'\n" +
            "    alias grep='grep --color=auto'\n" +
            "fi\n\n" +
            "alias ll='ls -la'\n" +
            "alias la='ls -A'\n" +
            "alias l='ls -CF'\n\n" +
            "export GCC_COLORS='error=01;31:warning=01;35:note=01;36:caret=01;32:locus=01:quote=01'\n\n" +
            "if [ -f ~/.bash_aliases ]; then\n" +
            "    . ~/.bash_aliases\n" +
            "fi\n\n" +
            "if ! shopt -oq posix; then\n" +
            "  if [ -f /usr/share/bash-completion/bash_completion ]; then\n" +
            "    . /usr/share/bash-completion/bash_completion\n" +
            "  elif [ -f /etc/bash_completion ]; then\n" +
            "    . /etc/bash_completion\n" +
            "  fi\n" +
            "fi\n"
        )
    }

    /**
     * The image ships apt lists from its build date, and extraction stamps them with
     * today's date, so apt's If-Modified-Since gets 304 and keeps them: after a Debian
     * point release they name deleted .deb files (404). A fresh install starts with no
     * lists instead. Only then: "Reset configs" keeps the lists, so apt install still works.
     */
    private fun clearAptLists() {
        File(rootfsDir, "var/lib/apt/lists").listFiles()
            ?.filter { it.isFile && it.name != "lock" }
            ?.forEach { it.delete() }
    }

    /**
     * Writes Debian's resolv.conf with the DNS servers Android is using now (so networks
     * that block outside DNS, like schools and companies, still work), then public ones
     * as a fallback. Called on every start, since the network changes.
     */
    fun writeResolvConf() {
        try {
            val etc = File(rootfsDir, "etc").also { it.mkdirs() }
            val resolv = File(etc, "resolv.conf")
            java.nio.file.Files.deleteIfExists(resolv.toPath())
            val system = try {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                cm.getLinkProperties(cm.activeNetwork)?.dnsServers.orEmpty()
                    .filterNot { it.isLinkLocalAddress } // fe80::%iface is not usable from resolv.conf
                    .mapNotNull { it.hostAddress?.substringBefore('%') }
            } catch (_: Exception) { emptyList() }
            // glibc reads at most 3 nameservers: up to 2 from the network, then a public
            // one, so a stale or unreachable network DNS still has a fallback.
            val servers = (system.take(2) + listOf("8.8.8.8", "1.1.1.1")).distinct().take(3)
            resolv.writeText(servers.joinToString("") { "nameserver $it\n" })
        } catch (e: Exception) {
            Log.w(TAG, "Could not write resolv.conf", e)
        }
    }

    /** Rewrites the app's config files; each one the user had is kept beside it as "<name>.bak". */
    fun resetConfigs() {
        for (path in listOf("root/.bashrc", "etc/hosts", "etc/hostname", "etc/apt/sources.list", "etc/apt/sources.list.d/debian.sources")) {
            val f = File(rootfsDir, path)
            if (f.isFile && !java.nio.file.Files.isSymbolicLink(f.toPath())) {
                try { f.copyTo(File(f.parentFile, f.name + ".bak"), overwrite = true) } catch (_: Exception) {}
            }
        }
        configureRootfs()
        ensureGuardHook()
        ensureGamesPath()
    }

    /**
     * Installs the bash DEBUG-trap guard that blocks destructive commands at the
     * prompt (covers typed, pasted and history-recalled commands alike) and
     * syncs its on/off flag. Safe to call on every start.
     */
    fun installShellGuard(enabled: Boolean, blockedMessage: String) {
        if (!isInstalled()) return
        try {
            val guardDir = File(rootfsDir, "etc/slayer").also { it.mkdirs() }
            val script = context.assets.open("slayer_guard.sh").bufferedReader().use { it.readText() }
            File(guardDir, "guard.sh").writeText(script)
            File(guardDir, "blocked_message").writeText(blockedMessage)
            setShellGuardEnabled(enabled)
            ensureGuardHook()
            ensureGamesPath()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to install shell guard", e)
        }
    }

    fun setShellGuardEnabled(enabled: Boolean) {
        if (!isInstalled()) return
        val flag = File(rootfsDir, "etc/slayer/guard_enabled")
        if (enabled) touch(flag) else flag.delete()
    }

    private fun ensureGuardHook() {
        val bashrc = File(rootfsDir, "root/.bashrc")
        val hook = "[ -f /etc/slayer/guard.sh ] && . /etc/slayer/guard.sh"
        val current = if (bashrc.exists()) bashrc.readText() else ""
        if (!current.contains(hook)) {
            bashrc.appendText("\n# Slayer Editor: destructive command guard\n$hook\n")
        }
    }

    /**
     * The shell is a login shell, and Debian's /etc/profile gives root a PATH
     * without the games dirs, so sl, cowsay or fortune were "command not found".
     * Added once to .bashrc (read after /etc/profile), without duplicating PATH.
     */
    private fun ensureGamesPath() {
        val bashrc = File(rootfsDir, "root/.bashrc")
        val line = "case \":${'$'}PATH:\" in *:/usr/games:*) ;; *) export PATH=\"${'$'}PATH:/usr/local/games:/usr/games\" ;; esac"
        val current = if (bashrc.exists()) bashrc.readText() else ""
        if (!current.contains(line)) {
            bashrc.appendText("\n# Slayer Editor: games dirs (sl, cowsay, fortune...)\n$line\n")
        }
    }

    private val preservedDir = File(linuxDir, "preserved")

    /**
     * Reinstalls Debian. The new image is downloaded and verified first: without a
     * connection, or when no mirror delivers it, the old environment stays untouched.
     * The user's project folders [keep] (proot paths) are moved out of the rootfs before
     * it is deleted and put back into the new one.
     */
    suspend fun resetEnvironment(keep: List<String>, onProgress: (String) -> Unit): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val (tarball, arch) = downloadImage(onProgress) ?: return@withContext false
                onProgress(strings.get(R.string.term_removing_environment))
                onProgress(strings.get(R.string.term_reinstalling))
                installImage(tarball, arch, keep, onProgress)
            } catch (e: Exception) {
                Log.e(TAG, "Reset failed", e)
                onProgress(strings.get(R.string.term_error_generic, e.message ?: e.javaClass.simpleName))
                false
            }
        }
    }

    /**
     * Moves the folders [keep] (proot paths) out of the rootfs, into linux/preserved,
     * where [restorePreserved] picks them up after the next successful install. Paths
     * that are the root, outside the rootfs or nested in another kept one are skipped.
     */
    private fun preserve(keep: List<String>) {
        val root = rootfsDir.canonicalFile
        // Only project folders: never the root, Debian's own folders, or "..".
        val dirs = keep.mapNotNull { FileOps.projectDirOrNull(it) }.distinct().sortedBy { it.length }
        val chosen = mutableListOf<String>()
        for (d in dirs) if (chosen.none { d == it || d.startsWith("$it/") }) chosen.add(d)
        for (path in chosen) {
            val src = File(rootfsDir, path.removePrefix("/"))
            val canon = try { src.canonicalFile } catch (_: Exception) { continue }
            if (!canon.path.startsWith(root.path + File.separator) || !src.isDirectory) continue
            val dst = File(preservedDir, path.removePrefix("/"))
            if (!FileOps.moveMerging(src, dst)) Log.w(TAG, "Could not fully preserve $path")
        }
    }

    /** Puts the folders kept by [preserve] back into the (new) rootfs. */
    private fun restorePreserved() {
        if (!preservedDir.exists()) return
        // Each top entry mirrors the rootfs layout ("root/SlayerEditor/..."): merge it back.
        preservedDir.listFiles()?.forEach { FileOps.moveMerging(it, File(rootfsDir, it.name)) }
        if (preservedDir.listFiles().isNullOrEmpty()) preservedDir.delete()
    }

    fun getShellCommand(): Array<String> = prootCommand("/bin/bash", "--login")

    /**
     * Starts `bash -lc <script>` inside Debian with plain pipes (no PTY), for
     * programs that speak a byte protocol on stdio, like language servers.
     */
    fun startProotProcess(
        script: String,
        extraEnv: Map<String, String> = emptyMap(),
        mergeStderr: Boolean = false,
    ): Process {
        val envArgs = extraEnv.map { (k, v) -> "$k=$v" }.toTypedArray()
        val pb = ProcessBuilder(*prootCommand("/usr/bin/env", *envArgs, "/bin/bash", "-lc", script))
        pb.environment().putAll(getEnvironment())
        pb.redirectErrorStream(mergeStderr)
        return pb.start()
    }

    /** Whether [binary] is on Debian's PATH (checked on the rootfs, without starting proot). */
    fun isToolInstalled(binary: String): Boolean {
        if (binary.isBlank()) return false
        if (binary.startsWith("/")) return File(rootfsDir, binary.removePrefix("/")).let { isUsable(it) || java.nio.file.Files.isSymbolicLink(it.toPath()) }
        return listOf("usr/local/sbin", "usr/local/bin", "usr/sbin", "usr/bin", "sbin", "bin", "usr/local/games", "usr/games")
            .any { dir -> File(rootfsDir, "$dir/$binary").let { isUsable(it) || java.nio.file.Files.isSymbolicLink(it.toPath()) } }
    }

    /**
     * Like [isToolInstalled], also where installers other than apt leave a program for the
     * user's shell to find: ~/bin, ~/.cargo/bin (rustup), /usr/local/go/bin, /opt/<swift>/usr/bin,
     * ~/.rbenv/shims, ~/.sdkman/candidates/<kotlin>/current/bin.
     */
    fun isToolAnywhere(binary: String): Boolean = isToolInstalled(binary) ||
        listOf("root", "opt", "usr/local", "root/.sdkman/candidates").any { base ->
            File(rootfsDir, base).list()?.any { dir ->
                listOf("", "bin/", "usr/bin/", "shims/", "current/bin/").any { isToolInstalled("/$base/$dir/$it$binary") }
            } == true
        }

    /** An empty folder (recreated if the system cleared the cache) to hide a path with. */
    private fun emptyMaskDir(): File = File(context.cacheDir, "proot-empty").apply {
        mkdirs()
        listFiles()?.forEach { FileOps.deleteTreeNoFollow(it) }
    }

    private fun shmDir(): File = File(context.cacheDir, "proot-shm").apply { mkdirs() }

    /**
     * Android forbids apps to read some of /proc (stat, loadavg, uptime, version, vmstat):
     * top, free, uptime, ps or Node's os.cpus() then fail. Those that cannot be read get a
     * plausible stand-in, as proot-distro does.
     */
    private val fakeProc: List<Pair<String, String>> by lazy {
        val cores = Runtime.getRuntime().availableProcessors()
        val stand = mapOf(
            "loadavg" to "0.12 0.08 0.05 1/128 1000\n",
            "uptime" to "1000.00 1800.00\n",
            "version" to "Linux version 6.1.0 (slayer@editor) #1 SMP PREEMPT\n",
            "stat" to buildString {
                append("cpu  0 0 0 0 0 0 0 0 0 0\n")
                repeat(cores) { append("cpu$it 0 0 0 0 0 0 0 0 0 0\n") }
                append("intr 0\nctxt 0\nbtime 0\nprocesses 1\nprocs_running 1\nprocs_blocked 0\n")
            },
            "vmstat" to "nr_free_pages 100000\npgpgin 0\npgpgout 0\npswpin 0\npswpout 0\n",
        )
        val dir = File(context.cacheDir, "proot-proc").apply { mkdirs() }
        stand.mapNotNull { (name, text) ->
            val readable = try { File("/proc/$name").readText().isNotEmpty() } catch (_: Exception) { false }
            if (readable) null else {
                val f = File(dir, name)
                try { f.writeText(text); f.absolutePath to "/proc/$name" } catch (_: Exception) { null }
            }
        }
    }

    private fun fakeProcBinds(): Array<String> = fakeProc.flatMap { (host, guest) -> listOf("-b", "$host:$guest") }.toTypedArray()

    /** A folder, or a file with something in it: an empty file left by a failed download is no program. */
    private fun isUsable(f: File): Boolean = f.isDirectory || (f.isFile && f.length() > 0)

    private fun prootCommand(vararg command: String): Array<String> {
        val nativeLibDir = context.applicationInfo.nativeLibraryDir
        val prootBin = File(nativeLibDir, "libproot.so").absolutePath

        val mask = emptyMaskDir().absolutePath
        return arrayOf(
            prootBin,
            "--link2symlink",
            // When the shell (or a server) ends, what it left running in the background ends
            // too, instead of keeping the session and the terminal alive.
            "--kill-on-exit",
            "-0",
            "-r", rootfsDir.absolutePath,
            "-b", "/dev",
            "-b", "/proc",
            "-b", "/sys",
            // Android has no /dev/shm: Python's multiprocessing (sem_open) needs one.
            "-b", "${shmDir().absolutePath}:/dev/shm",
            *fakeProcBinds(),
            "-b", "${context.filesDir.absolutePath}:/sdcard",
            // /sdcard is the app's own storage, which also holds the Debian system itself
            // (`rm -rf /sdcard/*` used to delete the running Linux), the unsaved tabs and
            // the crash reports. Empty folders are laid over those parts.
            "-b", "$mask:/sdcard/linux",
            "-b", "$mask:/sdcard/session",
            "-b", "$mask:/sdcard/diagnostics",
            "-w", "/root",
            "/usr/bin/env",
            "HOME=/root",
            "LANG=C.UTF-8",
            "TERM=xterm-256color",
            // getEnvironment() sets TMPDIR to the app's Android cache dir for proot
            // itself; inside Debian that path does not exist (clangd could not write
            // its header cache, mktemp failed in the shell).
            "TMPDIR=/tmp",
            // Includes the games dirs, like Debian's default user PATH: packages such as
            // sl, cowsay and fortune install there and were "command not found".
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:/usr/local/games:/usr/games",
            *command,
        )
    }

    // The marker is split in the command ("::PACKAGES_""INSTALLED::") so the
    // terminal echo of the typed command never contains it — only real output does.
    /**
     * Runs the bundled install script (assets/install_compilers.sh) inside Debian.
     * The script, not the typed command, prints the markers, so the command echoed
     * in the terminal cannot match them. [messages] (MSG_* shell variables) are the
     * banner texts in the app's language, read by the script.
     */
    fun getInstallPackagesCommand(messages: Map<String, String>, packages: List<String>, manual: List<String> = emptyList()): String {
        val dir = File(rootfsDir, "etc/slayer").also { it.mkdirs() }
        val script = context.assets.open("install_compilers.sh").bufferedReader().use { it.readText() }
        File(dir, "install_compilers.sh").writeText(script)
        // Single-quoted for bash: a ' inside a message becomes '\''.
        File(dir, "install_messages").writeText(
            messages.entries.joinToString("\n", postfix = "\n") { (k, v) -> "$k='${v.replace("'", "'\\''")}'" }
        )
        // The curated packages (must succeed) and the manually-typed extras (may fail
        // without failing the install). Both are simple package names only.
        File(dir, "install_packages").writeText(packages.joinToString(" ") + "\n")
        File(dir, "install_packages_manual").writeText(manual.joinToString(" ") + "\n")
        return "bash /etc/slayer/install_compilers.sh"
    }

    fun getEnvironment(): Map<String, String> {
        val nativeLibDir = context.applicationInfo.nativeLibraryDir
        return mapOf(
            "LD_LIBRARY_PATH" to "$nativeLibDir:${binDir.absolutePath}",
            "PROOT_LOADER" to File(nativeLibDir, "libproot_loader.so").absolutePath,
            "PROOT_TMP_DIR" to context.cacheDir.absolutePath,
            "HOME" to context.filesDir.absolutePath,
            "TMPDIR" to context.cacheDir.absolutePath,
        )
    }

    companion object {
        private const val TAG = "LinuxEnv"
        // Free space the Debian setup needs: the download plus the unpacked system.
        const val NEEDED_SPACE_MB = 700L
        private const val MAX_DATES = 6
        private const val CHECKSUM_TRIES = 3
        private const val PRIMARY_IMAGES = "https://images.linuxcontainers.org/"
        const val PACKAGES_MARKER = "::PACKAGES_INSTALLED::"
        const val PACKAGES_DONE_MARKER = "::PACKAGES_DONE::"
    }
}
