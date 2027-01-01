package com.slayereditor.app.ui.about

import androidx.annotation.StringRes
import com.slayereditor.app.R

/** Where the source code of PRoot, talloc and libandroid-shmem is offered, as their licenses require. */
internal const val PROOT_SOURCE_URL = "https://github.com/wyllianbs/slayer-editor-proot"

/**
 * A third-party component the app ships. [covers] names what it accounts for: a file of
 * jniLibs or assets, or a Gradle group ("androidx." = every group below it). LicensesTest
 * fails when something shipped is in no component.
 */
internal data class LicensedComponent(
    val name: String,
    val license: String,
    val copyright: String,
    /** Files of assets/licenses, shown one after the other. */
    val texts: List<String>,
    val url: String,
    val covers: List<String>,
    @param:StringRes val note: Int? = null,
    /** False for Google's own libraries, whose link goes to their terms. */
    val openSource: Boolean = true,
)

internal val licensedComponents = listOf(
    LicensedComponent(
        "PRoot 5.1.107.106-8-g38186ea", "GPL-2.0-or-later", "Copyright (C) 2015 STMicroelectronics",
        listOf("GPL-2.0-proot.txt"), PROOT_SOURCE_URL,
        listOf("libproot.so", "libproot_loader.so"), R.string.licenses_proot,
    ),
    LicensedComponent(
        "talloc 2.4.3", "LGPL-3.0-or-later", "Copyright (C) Andrew Tridgell 2004-2005, Stefan Metzmacher 2006",
        listOf("LGPL-3.0.txt", "GPL-3.0.txt"), PROOT_SOURCE_URL,
        listOf("libtalloc.so"), R.string.licenses_proot_library,
    ),
    LicensedComponent(
        "libandroid-shmem 0.7", "BSD-3-Clause", "Copyright (c) 2013 Sergii Pylypenko, 2017 Fredrik Fornwall",
        listOf("BSD-3-Clause-libandroid-shmem.txt"), PROOT_SOURCE_URL,
        listOf("libandroid-shmem.so"), R.string.licenses_proot_library,
    ),
    LicensedComponent(
        "xterm.js 5.5.0", "MIT", "Copyright (c) The xterm.js authors, SourceLair, Christopher Jeffrey",
        listOf("MIT-xterm.txt"), "https://github.com/xtermjs/xterm.js",
        listOf("xterm", "addon-fit", "addon-web-links", "addon-webgl"), R.string.licenses_xterm,
    ),
    LicensedComponent(
        "AndroidX, Jetpack Compose, Material Icons", "Apache-2.0", "Copyright The Android Open Source Project",
        listOf("Apache-2.0.txt"), "https://github.com/androidx/androidx",
        listOf("androidx."),
    ),
    LicensedComponent(
        "Protocol Buffers (AndroidX DataStore)", "BSD-3-Clause", "Copyright 2008 Google Inc.",
        listOf("BSD-3-Clause-protobuf.txt"), "https://github.com/protocolbuffers/protobuf",
        listOf("androidx.datastore"),
    ),
    LicensedComponent(
        "Kotlin, kotlinx.coroutines, kotlinx.serialization", "Apache-2.0", "Copyright JetBrains s.r.o. and contributors",
        listOf("Apache-2.0.txt"), "https://github.com/JetBrains/kotlin",
        listOf("org.jetbrains", "org.jetbrains.kotlin", "org.jetbrains.kotlinx"),
    ),
    LicensedComponent(
        "Apache Commons Compress, Codec, IO, Lang", "Apache-2.0", "Copyright The Apache Software Foundation",
        listOf("NOTICE-apache-commons.txt", "Apache-2.0.txt"), "https://commons.apache.org/",
        listOf("org.apache.commons", "commons-codec", "commons-io"),
    ),
    LicensedComponent(
        "XZ for Java", "0BSD", "Copyright (C) The XZ for Java authors and contributors",
        listOf("0BSD-xz.txt"), "https://github.com/tukaani-project/xz-java",
        listOf("org.tukaani"),
    ),
    LicensedComponent(
        "Okio", "Apache-2.0", "Copyright Square, Inc.",
        listOf("Apache-2.0.txt"), "https://github.com/square/okio",
        listOf("com.squareup.okio"),
    ),
    LicensedComponent(
        "Guava ListenableFuture", "Apache-2.0", "Copyright The Guava Authors",
        listOf("Apache-2.0.txt"), "https://github.com/google/guava",
        listOf("com.google.guava"),
    ),
    LicensedComponent(
        "JSpecify", "Apache-2.0", "Copyright The JSpecify Authors",
        listOf("Apache-2.0.txt"), "https://github.com/jspecify/jspecify",
        listOf("org.jspecify"),
    ),
    LicensedComponent(
        "Google Play In-App Review, Play services", "Play Core SDK Terms, Android SDK License", "Copyright Google LLC",
        listOf("google-play-notices.txt"), "https://developer.android.com/guide/playcore/license",
        listOf("com.google.android.play", "com.google.android.gms"), R.string.licenses_google, openSource = false,
    ),
)

/**
 * [text] as paragraphs that fit any width: license files are wrapped at about 75 columns,
 * which a phone would wrap again in the middle of every line. A line break is dropped only
 * after a full line, so titles, addresses and copyright lines stay on their own.
 */
internal fun licenseParagraphs(text: String): List<String> =
    text.replace("\r", "").replace('\u000C', '\n').split(Regex("""\n[ \t]*\n""")).mapNotNull { block ->
        val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
        buildString {
            lines.forEachIndexed { i, line ->
                if (i > 0) append(if (lines[i - 1].length >= FULL_LINE && !line.startsWith("Copyright")) ' ' else '\n')
                append(line)
            }
        }.ifEmpty { null }
    }

private const val FULL_LINE = 50
