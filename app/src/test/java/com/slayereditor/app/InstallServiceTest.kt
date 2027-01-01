package com.slayereditor.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.slayereditor.app.testing.Privates
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito

/**
 * startForegroundService() closed the app on its first start on slow devices: the service
 * could not answer within Android's ~10 s while the main thread was loading the WebView.
 */
class InstallServiceTest {
    private val context = Mockito.mock(Context::class.java)
    private val me = Any()
    private val shown = mutableListOf<String?>()
    private val post = InstallService.post

    @Before
    fun setUp() {
        Mockito.`when`(context.startService(Mockito.any())).thenReturn(Mockito.mock(ComponentName::class.java))
        InstallService.post = { _, text -> shown += text }
    }

    @After
    fun tearDown() {
        Privates.set(InstallService(), "owner", null)
        InstallService.stop(context, me) // the state is the process's: leave none to the next test
        InstallService.post = post
    }

    /** What onStartCommand does once Android has taken the notification. */
    private fun serviceIsUp() = Privates.set(InstallService(), "running", true)

    @Test
    fun theInstallServiceStartsWithoutADeadline() {
        assertTrue(InstallService.start(context, me))
        Mockito.verify(context, Mockito.never()).startForegroundService(Mockito.any())
    }

    @Test
    fun aStartAndroidRefusesIsReportedNotThrown() {
        val refusing = Mockito.mock(Context::class.java) { call ->
            if (call.method.name.startsWith("start")) throw IllegalStateException("app is in background") else null
        }
        assertFalse(InstallService.start(refusing, me))
        assertFalse(InstallService.start(Mockito.mock(Context::class.java), me)) // no such service: null
    }

    @Test
    fun theNotificationSaysWhatTheInstallIsDoing() {
        InstallService.start(context, me)
        InstallService.update(context, "Downloading: 5%")
        assertTrue("nothing to update before the service is up", shown.isEmpty())
        serviceIsUp()
        InstallService.update(context, "Downloading: 10%")
        InstallService.update(context, "Downloading: 10%")
        InstallService.update(context, null)
        assertEquals("each new text once", listOf("Downloading: 10%", null), shown)
        InstallService.update(context, "Installing gcc-14…")
        InstallService.repost(context) // the user allowed notifications just now
        assertEquals(listOf("Installing gcc-14…", "Installing gcc-14…"), shown.drop(2))
    }

    @Test
    fun nothingIsShownOnceTheServiceStops() {
        // A text posted after the stop would be a notification that nothing removes.
        InstallService.start(context, me)
        serviceIsUp()
        InstallService.stop(context, me)
        InstallService.update(context, "Installing gcc-14…")
        InstallService.repost(context)
        assertTrue(shown.toString(), shown.isEmpty())
        Mockito.verify(context).stopService(Mockito.any())
    }

    @Test
    fun aNotificationTheUserSwipedAwayStaysAway() {
        // Android 14 and later let the user dismiss it: the next text, a second later, would bring it back.
        InstallService.start(context, me)
        serviceIsUp()
        val swiped = Mockito.mock(Intent::class.java)
        Mockito.`when`(swiped.action).thenReturn("dismissed")
        InstallService().onStartCommand(swiped, 0, 1)
        InstallService.update(context, "Installing gcc-14…")
        assertTrue(shown.toString(), shown.isEmpty())
        InstallService.start(context, me) // the next install
        InstallService.update(context, "Installing clang…")
        assertEquals(listOf<String?>("Installing clang…"), shown)
    }

    @Test
    fun anAppOpenedAgainKeepsTheServiceItStarted() {
        // The closed app waits for its apt to end before it stops the service; by then the
        // app may be open again and installing something else.
        val reopened = Any()
        InstallService.start(context, me)
        InstallService.start(context, reopened)
        serviceIsUp()
        InstallService.stop(context, me)
        Mockito.verify(context, Mockito.never()).stopService(Mockito.any())
        InstallService.update(context, "Installing gcc-14…")
        assertEquals(listOf<String?>("Installing gcc-14…"), shown)
        InstallService.stop(context, reopened)
        Mockito.verify(context).stopService(Mockito.any())
    }
}
