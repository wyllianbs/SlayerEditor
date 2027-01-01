#!/bin/bash
# Rebuilds libproot.so and libproot_loader.so in app/src/main/jniLibs, for x86_64 and
# arm64-v8a: Termux's proot, pinned by commit (eight commits after v5.1.107.106), plus
#   slayer-android8-x86_64.patch  x86_64 only: Android 8. arm64 is Termux's code as it is.
#
# Why this commit: v5.1.107.94 to .105 abort on kernels before 4.8 (Android 8) as soon as a
# program forks, and .106 hangs on many 4.14 kernels of Android phones. Any other commit must
# contain c1cd48d (32-bit IDs): without it apt fails outside the device's main user.
#
# Why the patch: Android 8.0's app seccomp policy on x86_64 only allows the syscalls
# bionic uses. glibc still calls legacy ones there (readlink, alarm, epoll_create,
# inotify_init, creat, mknod, eventfd, signalfd, futimesat); they raised SIGSYS, which
# proot turned into ENOSYS, and apt failed with "realpath (38: Function not implemented)".
# The patch makes proot restart each one as its modern equivalent (alarm keeps its result:
# the seconds the previous alarm had left). arm64 has none of these syscalls.
#
# Left out on purpose: pause(2) and vfork(2). While a restarted syscall runs, proot holds
# back signals until it ends, so a pause() made of another blocking call would never
# wake; Android allows vfork() on x86_64, and proot itself runs a blocked fork() as clone().
# getdents(2) is never called by glibc (it uses getdents64).
#
# Termux's own package is built with PROOT_WITH_LIBANDROID_SHMEM. That only adds to the
# --sysvipc option, which the app does not use, so it is left out.
#
# The loader goes with its proot: proot is built with addresses read from the loader.
#
# Usage: tools/proot/build.sh <empty work dir>
# Needs: git, make, curl, readelf, the Android NDK (ANDROID_NDK or
# ~/Android/Sdk/ndk/30.0.16248370). Then update the sums in tools/proot/SHA256SUMS and
# tools/native-libs.sha256, after testing on Android 8.
# The GPL asks for the source of what the app ships: put the new source, patches and sums
# in the public repository slayer-editor-proot before publishing the app.
set -euo pipefail

# 2026-12-30, after v5.1.107.106: a tag can be moved, a commit cannot.
PROOT_COMMIT=38186ea7fbdd3b2dafdac8c60d441b4933694109
# Termux's "fake_id0: report 32-bit IDs from getresuid/getresgid", which must be in it.
UID32_COMMIT=c1cd48d5b93166ce79098bd38256dda994653b6c
# talloc.h of the libtalloc.so the app ships. Not the distribution's: a newer header asks
# for symbols this library does not have.
TALLOC=talloc-2.4.3
TALLOC_SHA256=dc46c40b9f46bb34dd97fe41f548b0e8b247b77a918576733c528e83abd854dd

WORK=${1:?usage: $0 <empty work dir>}
HERE=$(cd "$(dirname "$0")" && pwd)
APP=$(cd "$HERE/../.." && pwd)
NDK=${ANDROID_NDK:-$HOME/Android/Sdk/ndk/30.0.16248370}
BIN=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin

mkdir -p "$WORK" && WORK=$(cd "$WORK" && pwd) && cd "$WORK"
[ -z "$(ls -A)" ] || { echo "$WORK is not empty" >&2; exit 1; }
curl -fsSLO "https://www.samba.org/ftp/talloc/$TALLOC.tar.gz"
echo "$TALLOC_SHA256  $TALLOC.tar.gz" | sha256sum --quiet -c
tar xzf "$TALLOC.tar.gz" "$TALLOC/talloc.h"
git clone -q https://github.com/termux/proot.git

# build <ABI> <clang target>
build() {
    local abi=$1 target=$2
    local jni=$APP/app/src/main/jniLibs/$abi src=$WORK/$abi
    git clone -q proot "$src"
    git -C "$src" -c advice.detachedHead=false checkout -q "$PROOT_COMMIT"
    [ "$(git -C "$src" rev-parse HEAD)" = "$PROOT_COMMIT" ] || { echo "proot is not at $PROOT_COMMIT" >&2; exit 1; }
    git -C "$src" merge-base --is-ancestor "$UID32_COMMIT" HEAD || { echo "proot lacks the 32-bit IDs ($UID32_COMMIT)" >&2; exit 1; }
    [ "$abi" != x86_64 ] || git -C "$src" apply "$HERE/slayer-android8-x86_64.patch"
    mkdir "$WORK/libs-$abi"
    cp "$jni/libtalloc.so" "$jni/libandroid-shmem.so" "$WORK/libs-$abi/"
    # Hardened like a distribution build: buffer-overflow checks (FORTIFY), stack canaries,
    # read-only relocations bound at start. The loader is freestanding (no libc to provide
    # those checks), so it gets none of them.
    env CFLAGS="-O2 -D_FORTIFY_SOURCE=2 -fstack-protector-strong -I$WORK/$TALLOC -DARG_MAX=131072" \
        LDFLAGS="-L$WORK/libs-$abi -landroid-shmem -Wl,-z,max-page-size=16384 -Wl,-z,relro -Wl,-z,now" \
        LOADER_CFLAGS="-fno-stack-protector -U_FORTIFY_SOURCE" \
        LOADER_LDFLAGS="-Wl,-z,max-page-size=16384" \
        make -C "$src/src" -j"$(nproc)" CC="$BIN/$target-clang" STRIP="$BIN/llvm-strip" \
            OBJCOPY="$BIN/llvm-objcopy" OBJDUMP="$BIN/llvm-objdump" \
            PROOT_UNBUNDLE_LOADER=/data/data/com.termux/files/usr/libexec/proot proot
    "$BIN/llvm-strip" -o "$jni/libproot.so" "$src/src/proot"
    "$BIN/llvm-strip" -o "$jni/libproot_loader.so" "$src/src/loader/loader"
}

build x86_64 x86_64-linux-android26
build arm64-v8a aarch64-linux-android26

(cd "$APP/app/src/main/jniLibs" && sha256sum {arm64-v8a,x86_64}/{libproot,libproot_loader}.so)
echo "Test on Android 8 and on an arm64 device, then update tools/proot/SHA256SUMS and tools/native-libs.sha256."
