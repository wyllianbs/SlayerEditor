# Slayer Editor

An Android app with a code editor, a terminal and a complete Debian system. Programs are written, compiled and run on the device itself, without root and, after the setup, without a network connection.

It was created for undergraduate students who have a smartphone but no computer of their own. The app is free on [Google Play](https://play.google.com/store/apps/details?id=com.slayereditor.app), with no ads, no in-app purchases and no account.

This repository has the source code of version **5.0.3** (version code 64).

## Requirements

| | |
|---|---|
| Android | 8.0 (API 26) or later |
| Processor | 64-bit: `arm64-v8a` or `x86_64` |
| Storage | about 1.2 GB with Debian, C, C++ and Python |
| Network | only to install or update Debian, languages and packages |

C, C++ and Python are installed by default. Other languages, such as Go, Rust, JavaScript, Kotlin and R, can be added in the app or with `apt`.

## How it works

Debian 13 runs under [PRoot](https://github.com/termux/proot), which intercepts system calls in user space. The interface is written in Kotlin with Jetpack Compose, and the terminal uses [xterm.js](https://github.com/xtermjs/xterm.js).

The main parts are in `app/src/main`:

| Part | Where |
|---|---|
| State of the interface | `java/com/slayereditor/app/ui/EditorViewModel.kt` |
| Selection of the files to compile | `java/com/slayereditor/app/ui/editor/RunSources.kt` |
| Installation of Debian and start of PRoot | `java/com/slayereditor/app/engine/LinuxEnvironmentManager.kt` |
| Terminal sessions | `java/com/slayereditor/app/engine/TerminalHub.kt`, `TerminalManager.kt` |
| Language servers | `java/com/slayereditor/app/engine/lsp/` |
| Start of the shell on a pseudo-terminal | `cpp/slayer_terminal_bridge.c` |
| Languages and command guard | `assets/install_compilers.sh`, `assets/slayer_guard.sh` |
| PRoot and its libraries, prebuilt | `jniLibs/` |

The source code of PRoot, the patch for `x86_64` and the build script are in [slayer-editor-proot](https://github.com/wyllianbs/slayer-editor-proot/tree/app-5.0.3). The folder `tools/proot` has a copy of the patch and the script that builds the binaries in place.

## Building

You need JDK 17 or later, Android SDK Platform 37, the Android NDK and CMake 3.22.1. Set `ANDROID_HOME`, or `sdk.dir` in `local.properties`.

```bash
git clone https://github.com/wyllianbs/SlayerEditor.git
cd SlayerEditor
./gradlew assembleDebug        # builds the app
./gradlew testDebugUnitTest    # runs the unit tests
```

A few tests are skipped here, because they check internal development files that are not in this repository.

The test battery installs the debug build on Android emulators and checks it on each one, from the installation of Debian to the Run button:

```bash
tools/smoke/run-matrix.sh <AVD name> ...
```

## Limitations

- PRoot is not a security boundary: programs run with the same rights as the app.
- Uninstalling the app deletes Debian and every project stored in it.

## License

Copyright © 2026 Wyllian Bezerra da Silva. The source code is available under the [PolyForm Noncommercial License 1.0.0](LICENSE.md): you may use, study, change and share it for noncommercial purposes, including teaching and research. Commercial use is not allowed.

Third-party components keep their own licenses, whose texts are in [`app/src/main/assets/licenses`](app/src/main/assets/licenses). Those included in this repository are:

| Component | License |
|---|---|
| PRoot 5.1.107.107 (Termux, commit `38186ea`); the `x86_64` version was modified on December 30, 2026 | GPL-2.0-or-later |
| Patch for PRoot, in `tools/proot` | GPL-2.0-or-later |
| talloc 2.4.3 | LGPL-3.0-or-later |
| libandroid-shmem 0.7 | BSD-3-Clause |
| xterm.js 5.5.0 | MIT |
