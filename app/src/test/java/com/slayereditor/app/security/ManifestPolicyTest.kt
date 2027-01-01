package com.slayereditor.app.security

import com.slayereditor.app.testing.Sources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * What the app exposes to the rest of the device, and what leaves it in backups. A new
 * exported component, permission or backup domain fails here until it is reviewed and
 * added to the expected lists.
 */
class ManifestPolicyTest {
    private val androidNs = "http://schemas.android.com/apk/res/android"

    private fun xml(path: String): Document = DocumentBuilderFactory.newInstance()
        .apply { isNamespaceAware = true }.newDocumentBuilder().parse(Sources.file(path))

    private fun Document.elements(tag: String): List<Element> =
        getElementsByTagName(tag).let { nodes -> (0 until nodes.length).map { nodes.item(it) as Element } }

    private fun Element.elements(tag: String): List<Element> =
        getElementsByTagName(tag).let { nodes -> (0 until nodes.length).map { nodes.item(it) as Element } }

    private fun Element.android(name: String): String = getAttributeNS(androidNs, name)

    private val manifest = xml("src/main/AndroidManifest.xml")

    @Test
    fun onlyTheLauncherActivityIsExported() {
        val components = listOf("activity", "service", "receiver", "provider").flatMap { manifest.elements(it) }
        val exported = components.filter { it.android("exported") == "true" }.map { it.android("name") }
        assertEquals(listOf(".MainActivity"), exported)
        val launcher = manifest.elements("activity").single { it.android("name") == ".MainActivity" }
        val actions = launcher.getElementsByTagName("action").let { a -> (0 until a.length).map { (a.item(it) as Element).android("name") } }
        assertEquals(listOf("android.intent.action.MAIN"), actions)
    }

    @Test
    fun permissionsAreExactlyTheReviewedOnes() {
        val permissions = manifest.elements("uses-permission").map { it.android("name") }.toSet()
        assertEquals(
            setOf(
                "android.permission.INTERNET",
                "android.permission.ACCESS_NETWORK_STATE",
                "android.permission.FOREGROUND_SERVICE",
                "android.permission.FOREGROUND_SERVICE_DATA_SYNC",
                "android.permission.POST_NOTIFICATIONS",
            ),
            permissions,
        )
    }

    @Test
    fun noCleartextTrafficIsAllowed() {
        val app = manifest.elements("application").single()
        assertFalse(app.android("usesCleartextTraffic") == "true")
        assertEquals("", app.android("networkSecurityConfig"))
    }

    @Test
    fun theInstallServiceIsPrivateAndDeclaresItsType() {
        val service = manifest.elements("service").single { it.android("name") == ".InstallService" }
        assertEquals("false", service.android("exported"))
        assertEquals("dataSync", service.android("foregroundServiceType"))
    }

    @Test
    fun filesAreSharedOnlyThroughAPrivateProviderOverTheProjectArea() {
        val provider = manifest.elements("provider").single()
        assertEquals("androidx.core.content.FileProvider", provider.android("name"))
        assertEquals("false", provider.android("exported"))
        assertEquals("true", provider.android("grantUriPermissions"))
        val paths = xml("src/main/res/xml/file_paths.xml").documentElement
        val entries = (0 until paths.childNodes.length).map { paths.childNodes.item(it) }.filterIsInstance<Element>()
            .map { it.tagName to it.getAttribute("path") }
        assertEquals(listOf("files-path" to "linux/debian-rootfs/", "cache-path" to "shared/"), entries)
    }

    @Test
    fun backupsHoldOnlyTheSettings() {
        val full = xml("src/main/res/xml/backup_rules.xml")
        val extraction = xml("src/main/res/xml/data_extraction_rules.xml")
        for (rules in listOf(full.documentElement) + extraction.elements("cloud-backup") + extraction.elements("device-transfer")) {
            fun paths(tag: String) = rules.elements(tag).map { it.getAttribute("domain") to it.getAttribute("path") }
            assertEquals("never the Debian system, the open tabs or the reports", listOf("sharedpref" to "."), paths("include"))
            // The crash/freeze flags, and whether the notification permission was asked for.
            assertEquals("what is per install stays: ${rules.tagName}", listOf("sharedpref" to "slayer_health.xml"), paths("exclude"))
        }
        val app = manifest.elements("application").single()
        assertEquals("@xml/backup_rules", app.android("fullBackupContent"))
        assertEquals("@xml/data_extraction_rules", app.android("dataExtractionRules"))
    }

    @Test
    fun theDebugFaultReceiverOnlyExistsInDebugAndOnlyAdbCanCallIt() {
        val debug = xml("src/debug/AndroidManifest.xml")
        val receiver = debug.elements("receiver").single()
        assertEquals("android.permission.DUMP", receiver.android("permission"))
        assertTrue(manifest.elements("receiver").isEmpty())
        assertFalse(File(Sources.main, "java/com/slayereditor/app/DebugFaultReceiver.kt").exists())
    }

    @Test
    fun pendingIntentsAreImmutable() {
        val creations = Sources.grep(Regex("PendingIntent\\.get(Activity|Service|Broadcast|ForegroundService)\\("))
        assertTrue(creations.isNotEmpty())
        for (hit in creations) {
            val file = Sources.kotlin.single { it.first == hit.path }.second.lines()
            val call = file.subList(hit.line - 1, minOf(file.size, hit.line + 5)).joinToString("\n")
            assertTrue("$hit must use FLAG_IMMUTABLE", "FLAG_IMMUTABLE" in call)
        }
    }

    @Test
    fun pluggingInAKeyboardDoesNotRecreateTheScreen() {
        val activity = manifest.elements("activity").single { it.android("name") == ".MainActivity" }
        val changes = activity.android("configChanges").split('|').toSet()
        for (needed in listOf("keyboard", "keyboardHidden", "navigation", "orientation", "screenSize", "screenLayout", "smallestScreenSize")) {
            assertTrue("configChanges lacks $needed", needed in changes)
        }
    }
}
