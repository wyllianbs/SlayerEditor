package com.slayereditor.app.testing

import android.app.Application
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.res.AssetManager
import android.content.res.Resources
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito
import org.mockito.stubbing.Answer
import java.io.File
import java.io.FileInputStream

/**
 * A fake Android environment for running the engine and the view model on the JVM: an
 * Application whose storage is a temporary folder, whose assets are the app's real ones
 * and whose preferences live in memory. System services are absent (null), so nothing
 * can reach the network or the device.
 */
object Fakes {
    /** Strings come back empty and everything else as Mockito's default. */
    private val emptyStrings = Answer<Any?> { inv ->
        if (inv.method.returnType == String::class.java) "" else Mockito.RETURNS_DEFAULTS.answer(inv)
    }

    class Env(val base: File) {
        val files = File(base, "files").apply { mkdirs() }
        val cache = File(base, "cache").apply { mkdirs() }
        val nativeLibs = File(base, "lib/x86_64").apply { mkdirs() }
        val linux = File(files, "linux")
        val rootfs = File(linux, "debian-rootfs")
        private val prefs = HashMap<String, InMemoryPrefs>()

        fun prefs(name: String): InMemoryPrefs = synchronized(prefs) { prefs.getOrPut(name) { InMemoryPrefs() } }

        val app: Application = Mockito.mock(Application::class.java, emptyStrings).also { app ->
            Mockito.doReturn(files).`when`(app).filesDir
            Mockito.doReturn(cache).`when`(app).cacheDir
            Mockito.doReturn("com.slayereditor.app").`when`(app).packageName
            Mockito.doReturn(app).`when`(app).applicationContext
            val info = Mockito.mock(ApplicationInfo::class.java)
            info.nativeLibraryDir = nativeLibs.path
            Mockito.doReturn(info).`when`(app).applicationInfo
            val assets = Mockito.mock(AssetManager::class.java)
            Mockito.doAnswer { inv -> FileInputStream(File(Sources.assets, inv.getArgument<String>(0))) }
                .`when`(assets).open(anyString())
            Mockito.doReturn(assets).`when`(app).assets
            Mockito.doReturn(Mockito.mock(Resources::class.java, emptyStrings)).`when`(app).resources
            Mockito.doAnswer { inv -> prefs(inv.getArgument(0)) }.`when`(app).getSharedPreferences(anyString(), anyInt())
        }

        /** Debian counts as installed (with packages), so the app never tries to download it. */
        fun markDebianInstalled(): Env {
            // What configureRootfs() leaves in a real install.
            File(rootfs, "root/SlayerEditor").mkdirs()
            File(rootfs, "tmp").mkdirs()
            File(linux, ".debian_installed_v4").writeText("")
            File(linux, ".packages_installed_v1").createNewFile()
            return this
        }
    }
}

/** SharedPreferences kept in memory, shared by everything holding the same instance. */
class InMemoryPrefs : SharedPreferences {
    private val map = LinkedHashMap<String, Any?>()

    @Suppress("UNCHECKED_CAST")
    private fun <T> read(key: String?, def: T): T = synchronized(map) { if (map.containsKey(key)) map[key] as T else def }

    override fun getAll(): MutableMap<String, *> = synchronized(map) { HashMap(map) }
    override fun getString(key: String?, defValue: String?): String? = read(key, defValue)
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = read(key, defValues)
    override fun getInt(key: String?, defValue: Int): Int = read(key, defValue)
    override fun getLong(key: String?, defValue: Long): Long = read(key, defValue)
    override fun getFloat(key: String?, defValue: Float): Float = read(key, defValue)
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = read(key, defValue)
    override fun contains(key: String?): Boolean = synchronized(map) { map.containsKey(key) }
    override fun edit(): SharedPreferences.Editor = Editor()
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}

    private inner class Editor : SharedPreferences.Editor {
        private val changes = LinkedHashMap<String, Any?>()
        private var clearAll = false

        private fun put(key: String?, value: Any?) = apply { changes[key!!] = value }
        override fun putString(key: String?, value: String?) = put(key, value)
        override fun putStringSet(key: String?, values: MutableSet<String>?) = put(key, values?.toMutableSet())
        override fun putInt(key: String?, value: Int) = put(key, value)
        override fun putLong(key: String?, value: Long) = put(key, value)
        override fun putFloat(key: String?, value: Float) = put(key, value)
        override fun putBoolean(key: String?, value: Boolean) = put(key, value)
        override fun remove(key: String?) = put(key, null)
        override fun clear() = apply { clearAll = true }
        override fun commit(): Boolean { apply(); return true }
        override fun apply() {
            synchronized(map) {
                if (clearAll) map.clear()
                for ((k, v) in changes) if (v == null) map.remove(k) else map[k] = v
            }
        }
    }
}
