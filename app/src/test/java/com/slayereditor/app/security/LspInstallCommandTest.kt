package com.slayereditor.app.security

import com.slayereditor.app.engine.lsp.LspPreset
import com.slayereditor.app.engine.lsp.RUST_ANALYZER_SHA256_AARCH64
import com.slayereditor.app.engine.lsp.RUST_ANALYZER_SHA256_X86_64
import com.slayereditor.app.testing.Shell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout
import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream

/**
 * The language server installs that download a program run its real command in bash,
 * with apt-get, curl and uname replaced by stubs and /usr/local/bin by a temporary folder.
 */
class LspInstallCommandTest {
    @get:Rule val timeout: Timeout = Timeout.seconds(120)

    @get:Rule val tmp = TemporaryFolder()

    private fun gz(text: String): ByteArray =
        java.io.ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(text.toByteArray()) } }.toByteArray()

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun rustAnalyzerFromGitHubIsInstalledOnlyWithTheRecordedChecksum() {
        assumeTrue("needs bash", Shell.bash != null)
        for (tool in listOf("sha256sum", "gunzip", "mktemp")) assumeTrue("needs $tool", Shell.which(tool) != null)
        assertTrue("both recorded sums are SHA-256", listOf(RUST_ANALYZER_SHA256_X86_64, RUST_ANALYZER_SHA256_AARCH64).all { Regex("[0-9a-f]{64}").matches(it) })

        val stubs = tmp.newFolder("stubs")
        fun stub(name: String, body: String) = File(stubs, name).apply { writeText("#!/bin/bash\n$body\n"); setExecutable(true) }
        stub("apt-get", """case "$*" in *rust-analyzer*) exit 100 ;; esac; exit 0""") // Debian has no package
        stub("uname", "echo x86_64")
        stub("curl", """while [ $# -gt 0 ]; do [ "$1" = -o ] && { out=$2; shift; }; shift; done; cp "${'$'}FAKE_DOWNLOAD" "${'$'}out"""")
        val local = tmp.newFolder("usr-local-bin")
        val genuine = tmp.newFile("genuine.gz").apply { writeBytes(gz("#!/bin/sh\necho rust-analyzer\n")) }
        // The real command; only the folder and the expected sum (of our stand-in) differ.
        val command = LspPreset.RUST_ANALYZER.installCommand
            .replace("/usr/local/bin", local.path)
            .replace(RUST_ANALYZER_SHA256_X86_64, sha256(genuine.readBytes()))
        val env = mapOf("PATH" to "${stubs.path}:${System.getenv("PATH")}")

        val ok = Shell.bash(command, env + ("FAKE_DOWNLOAD" to genuine.path))
        assertEquals(ok.out, 0, ok.exit)
        assertEquals("#!/bin/sh\necho rust-analyzer\n", File(local, "rust-analyzer").readText())

        File(local, "rust-analyzer").delete()
        val tampered = tmp.newFile("tampered.gz").apply { writeBytes(gz("#!/bin/sh\necho evil\n")) }
        val refused = Shell.bash(command, env + ("FAKE_DOWNLOAD" to tampered.path))
        assertTrue("a download that does not match the sum must fail", refused.exit != 0)
        assertFalse("nothing may be installed from it", File(local, "rust-analyzer").exists())
        assertTrue("no partial file left behind", local.listFiles()!!.isEmpty())
    }
}
