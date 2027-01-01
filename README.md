# Slayer Editor

**Code. Compile. Execute.** A code editor for Android with a complete Debian Linux inside.

Slayer Editor turns a phone or tablet into a programming workstation. You write, compile and run code on the device itself, with no remote server and no account. It was created by a university professor for Engineering and Computer Science students who have little access to computer labs.

The app is free on [Google Play](https://play.google.com/store/apps/details?id=com.slayereditor.app), with no ads, no subscription and no locked features.

| | |
|---|---|
| Current version | 5.0.3 (version code 64) |
| Android | 8.0 (API 26) or later; target API 36 |
| Processors | 64-bit only: `arm64-v8a` and `x86_64` |
| Free space | about 700 MB for Debian and the default languages |
| Internet | needed only to install Debian, languages and packages |
| Interface | English, Portuguese (Brazil), Spanish, French, German, Japanese and Simplified Chinese |

## Contents

- [Features](#features)
- [Languages](#languages)
- [Keyboard shortcuts](#keyboard-shortcuts)
- [How it works](#how-it-works)
- [Building](#building)
- [Tests](#tests)
- [Known limitations](#known-limitations)
- [Third-party software](#third-party-software)
- [License](#license)

## Features

**Editor**

- File tabs, project tree, recent files, and sharing of files or of whole folders as `.zip`
- Syntax highlighting, code folding, matching brackets, auto-closing pairs and code completion
- Language servers (LSP): errors and warnings while you type, and better completion
- Find and replace, undo and redo per file, document formatting, and optional formatting on save
- Indentation with tabs, spaces or both, with automatic detection
- A template for each language, which you can replace with your own
- Files changed outside the editor are noticed: a tab with unsaved edits asks before replacing anything

**Terminal**

- A real Debian shell on a native pseudo-terminal, with up to 8 tabs
- Docks at the top, bottom, left or right of the screen
- On-screen arrows, Esc, Tab, Copy, Paste, Stop and Clear
- A guard that blocks commands that would wipe the Debian environment (on by default)

**Running code**

- One tap compiles and runs the current file, along with the other files of the same type in its folder
- Build groups choose exactly which files go into a program
- Interactive mode opens the prompt (REPL) of interpreted languages
- The compiler or interpreter and its flags can be changed for each language

**Interface**

- 20 color themes, each in light and dark
- Keyboard lock: the on-screen keyboard never opens, which suits a physical keyboard and a mouse
- Reorderable toolbars, adjustable sizes, pinch to zoom, and settings profiles
- Searchable help in every interface language
- Safe start, which opens the app without the editor tabs after a crash or freeze

## Languages

On first launch, a picker offers the languages below. C, C++ and Python are preselected.

| Language | Debian packages | Default flags |
|---|---|---|
| C | `gcc`, `libc6-dev`, `clang-format` | `-std=c23 -Wall -Wextra -Wl,--no-as-needed -lm` |
| C++ | `g++`, `libc6-dev`, `clang-format` | `-std=c++23 -Wall -Wextra -Wl,--no-as-needed -lm` |
| Python | `python3`, `python3-autopep8` | |
| JavaScript | `gjs` or `nodejs` | |
| Clang | `clang` | |
| Go | `golang` | |
| Kotlin | `kotlin`, `default-jdk` | |
| LLVM | `llvm` | |
| R | `r-base` | |
| Rust | `rustc` or `rust-all` | `--edition 2024` |

The app also recognizes these languages once their tools are installed in Debian: Dart, Groovy, Haskell, Java, Julia, LLVM IR, Lua, Perl, PHP, Ruby, Swift and Tcl. Any other tool can be added in the settings, with its own file extension and flags.

Language servers that the app can install:

| Language | Servers |
|---|---|
| C, C++ | clangd |
| Python | pylsp, Pyright, Ruff, or pylsp with Pyright |
| JavaScript | TypeScript Language Server |
| Go | gopls |
| Rust | rust-analyzer |

A custom server command can be set for any language.

## Keyboard shortcuts

| Shortcut | Action |
|---|---|
| Ctrl+N, Ctrl+O, Ctrl+Shift+O | New file, open file, open folder |
| Ctrl+E | Open recent |
| Ctrl+S, Ctrl+Shift+S | Save, save as |
| Ctrl+W | Close tab |
| Ctrl+R, Ctrl+Shift+R | Run, interactive mode |
| Ctrl+Z, Ctrl+Y or Ctrl+Shift+Z | Undo, redo |
| Ctrl+F, Ctrl+H | Find, find and replace |
| Ctrl+Shift+F | Format document |
| Ctrl+Shift+L | Turn the language server on or off |
| Ctrl+←, Ctrl+→ | Jump by word |
| Tab, Shift+Tab | Indent or outdent the selected lines |
| Ctrl+K | Keyboard lock |
| Ctrl+T | Light or dark theme |
| Ctrl+, | Settings |
| Ctrl+=, Ctrl+−, Ctrl+0 | Larger, smaller or default text size |

## How it works

The interface is written in Kotlin with Jetpack Compose. Programs run in Debian Trixie through [PRoot](https://github.com/termux/proot), which needs no root access on the device.

**Installing Debian.** The app downloads a Debian Trixie image from `images.linuxcontainers.org`, or from a mirror at Tsinghua University. It asks for the SHA-256 checksum before the image. Whenever the official server answers, only its checksum counts; the mirror's own list is used only when the official server cannot be reached. Without a checksum, nothing is installed.

**Running Debian.** PRoot makes the image look like the root of the system and the user look like root, all inside the app's private storage. The app's own files appear at `/sdcard`, and new projects go to `/root/SlayerEditor`. DNS comes from the current Android network, with a public server as a fallback.

**Long installs.** A foreground service keeps an install going while you use other apps, and its notification shows the progress.

**Android permissions.** Internet, network state, foreground service and notifications. The app does not ask for access to your photos, contacts or shared storage.

## Building

You need:

- JDK 17 or later; the one bundled with Android Studio works
- Android SDK Platform 37
- Android NDK and CMake 3.22.1

The Gradle wrapper downloads Gradle 9.6.0. The project uses Android Gradle Plugin 9.5.3 and Kotlin 2.2.10.

```bash
git clone https://github.com/wyllianbs/SlayerEditor.git
cd SlayerEditor
./gradlew assembleDebug
```

Set `ANDROID_HOME`, or `sdk.dir` in `local.properties`, to the location of your Android SDK. If Gradle reports that no Java compiler was found, point `JAVA_HOME` to a full JDK.

To install the debug build on a connected device:

```bash
./gradlew installDebug
```

### Release builds

`./gradlew bundleRelease` runs the unit tests first and stops if any of them fails. The bundle is left unsigned unless a `keystore.properties` file exists at the root of the project:

```properties
storeFile=/path/to/your.jks
keyAlias=your-alias
storePassword=
keyPassword=
```

The passwords can come from the environment variables `SLAYER_STORE_PASSWORD` and `SLAYER_KEY_PASSWORD` instead. Never commit this file or the keystore.

### PRoot

The PRoot binaries in `app/src/main/jniLibs` are prebuilt. Their source code, the build script and the checksums are in [slayer-editor-proot](https://github.com/wyllianbs/slayer-editor-proot). The `x86_64` build carries one patch, needed by Android 8.

## Tests

```bash
./gradlew testDebugUnitTest lintDebug
```

The unit tests cover editing, files, language servers, security, translations, performance and native code. Some of them use tools of the host, such as `bash` and `git`, and a few skip themselves when a tool is missing.

## Known limitations

- 32-bit devices are not supported.
- Messages from Linux programs such as `apt` and `gcc` appear in English, whatever the language of the app.
- The command guard is a safety net against accidents, not a security boundary. It does not cover scripts run with `sh`.
- Uninstalling the app deletes Debian and every project stored in it. Share or copy your files first.

## Third-party software

Slayer Editor uses the components below, the same list the app shows in About › Open source licenses. Each one belongs to its authors and comes with no warranty. The license links open the texts shipped with the app.

| Component | License | Copyright |
|---|---|---|
| [PRoot 5.1.107.106-8-g38186ea](https://github.com/wyllianbs/slayer-editor-proot) | [GPL-2.0-or-later](app/src/main/assets/licenses/GPL-2.0-proot.txt) | Copyright © 2015 STMicroelectronics |
| [talloc 2.4.3](https://github.com/wyllianbs/slayer-editor-proot) | [LGPL-3.0-or-later](app/src/main/assets/licenses/LGPL-3.0.txt) | Copyright © Andrew Tridgell 2004-2005, Stefan Metzmacher 2006 |
| [libandroid-shmem 0.7](https://github.com/wyllianbs/slayer-editor-proot) | [BSD-3-Clause](app/src/main/assets/licenses/BSD-3-Clause-libandroid-shmem.txt) | Copyright © 2013 Sergii Pylypenko, 2017 Fredrik Fornwall |
| [xterm.js 5.5.0](https://github.com/xtermjs/xterm.js) | [MIT](app/src/main/assets/licenses/MIT-xterm.txt) | Copyright © The xterm.js authors, SourceLair, Christopher Jeffrey |
| [AndroidX, Jetpack Compose, Material Icons](https://github.com/androidx/androidx) | [Apache-2.0](app/src/main/assets/licenses/Apache-2.0.txt) | Copyright The Android Open Source Project |
| [Protocol Buffers (AndroidX DataStore)](https://github.com/protocolbuffers/protobuf) | [BSD-3-Clause](app/src/main/assets/licenses/BSD-3-Clause-protobuf.txt) | Copyright 2008 Google Inc. |
| [Kotlin, kotlinx.coroutines, kotlinx.serialization](https://github.com/JetBrains/kotlin) | [Apache-2.0](app/src/main/assets/licenses/Apache-2.0.txt) | Copyright JetBrains s.r.o. and contributors |
| [Apache Commons Compress, Codec, IO, Lang](https://commons.apache.org/) | [Apache-2.0](app/src/main/assets/licenses/Apache-2.0.txt) | Copyright The Apache Software Foundation |
| [XZ for Java](https://github.com/tukaani-project/xz-java) | [0BSD](app/src/main/assets/licenses/0BSD-xz.txt) | Copyright © The XZ for Java authors and contributors |
| [Okio](https://github.com/square/okio) | [Apache-2.0](app/src/main/assets/licenses/Apache-2.0.txt) | Copyright Square, Inc. |
| [Guava ListenableFuture](https://github.com/google/guava) | [Apache-2.0](app/src/main/assets/licenses/Apache-2.0.txt) | Copyright The Guava Authors |
| [JSpecify](https://github.com/jspecify/jspecify) | [Apache-2.0](app/src/main/assets/licenses/Apache-2.0.txt) | Copyright The JSpecify Authors |
| [Google Play In-App Review, Play services](https://developer.android.com/guide/playcore/license) | [Play Core SDK Terms, Android SDK License](app/src/main/assets/licenses/google-play-notices.txt) | Copyright Google LLC |

- **PRoot** is a separate program that runs Debian without root. The `x86_64` version was modified on December 30, 2026 to install Debian on Android 8.
- **talloc** and **libandroid-shmem** are libraries used by PRoot, unmodified.
- **xterm.js** shows the terminal. The app includes a copy converted for old WebViews.
- **Google's libraries**, used for the review request, are not open source: Google's terms apply. The linked file has the notices of the open source parts inside them.

The complete source code of PRoot, talloc and libandroid-shmem, with the changes and the build script, is in [slayer-editor-proot](https://github.com/wyllianbs/slayer-editor-proot). The programs you install in Debian have their own licenses, in `/usr/share/doc`.

## License

Copyright © 2026 Wyllian Bezerra da Silva.

The source code is available under the [PolyForm Noncommercial License 1.0.0](LICENSE.md). You may use, study, change and share it for any noncommercial purpose, including personal projects, teaching and research. Commercial use is not allowed.

If you share the code, changed or not, include the license and the `Required Notice` line at the top of it.

Third-party components keep their own licenses, listed above.

## Author

Wyllian Bezerra da Silva · [wyllian.pro.br](https://wyllian.pro.br)

If the app is useful to you, you can [support the project](https://buymeacoffee.com/wyllian).
