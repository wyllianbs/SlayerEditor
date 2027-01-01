#!/bin/bash
# Smoke test of the debug app on a matrix of emulators (checks S-*).
#
#   tools/smoke/run-matrix.sh [AVD ...]
#
# Default matrix: Android 8, 12, 16 (phone and tablet) and 17. For each AVD: boot it (or
# use it if it is already running), install the debug APK over the app (data kept), wait
# for Debian and its first package install, then check on the device:
#   S-START    the app starts and stays up, no crash in logcat
#   S-KBD-*    with the screen keyboard locked, tapping the terminal, the editor and a
#              Settings field never shows the keyboard
#   S-TERM     the terminal runs tools/smoke/probe.sh (apt, gcc, python, alarm, and on
#              x86_64 the syscalls Android 8 blocks)
#   S-NOTIFY   an install typed in the terminal shows a notification that names the package
#   S-RUN      Run compiles and runs a C file opened from Project Files
#   S-FOLD     tapping a fold marker folds the block and a second tap unfolds it
#   S-BIG      a 20 000-line file opens from Project Files and takes a tap, keyboard locked
#   S-SIGCHAIN starting a shell logs no libsigchain backtrace
# Writes build/smoke/<time>/report.md (and screenshots); exits 1 if any check failed.
#
# Needs the Android SDK (ANDROID_HOME or ~/Android/Sdk) and a debug build
# (./gradlew assembleDebug): run-as reads the app's files. A device whose app was
# installed with another signature (e.g. from Play) is skipped: replacing it would delete
# its Debian and files, unless ALLOW_UNINSTALL=1. WINDOW=1 shows the emulator windows;
# without them it draws on the graphics card (GPU=swiftshader_indirect on a machine without one).
# No pipefail: a `grep -q` that matches early would make its pipeline fail (SIGPIPE upstream).
set -u

ROOT=$(cd "$(dirname "$0")/../.." && pwd)
SDK=${ANDROID_HOME:-$HOME/Android/Sdk}
ADB="$SDK/platform-tools/adb"
EMULATOR="$SDK/emulator/emulator"
APK=${APK:-$ROOT/app/build/outputs/apk/debug/app-debug.apk}
PKG=com.slayereditor.app
OUT=${OUT:-$ROOT/build/smoke/$(date +%Y%m%d-%H%M%S)}
SETUP_TIMEOUT=${SETUP_TIMEOUT:-1500} # seconds for Debian + the first package install
MATRIX=("$@")
# Android 8 (x86_64), 12, 16 phone and tablet, 17 (names as `emulator -list-avds` shows them).
# [ ${#MATRIX[@]} -gt 0 ] || MATRIX=(SP_08 SP_09 SP_10 SP_11 SP_12 SP_13 SP_14 SP_15 SP_16 17_Pixel_10a MD_14 ST_16 TV_1080p)
[ ${#MATRIX[@]} -gt 0 ] || MATRIX=(SP_08 17_Pixel_10a)

mkdir -p "$OUT"
REPORT=$OUT/report.md
FAILED=0
[ -f "$APK" ] || { echo "No APK at $APK (./gradlew assembleDebug)" >&2; exit 2; }
{
    echo "# Smoke test — $(date '+%Y-%m-%d %H:%M')"
    echo
    echo "APK: \`$(basename "$APK")\` ($(sha256sum "$APK" | cut -c1-12))"
    echo
    echo "| Device | Check | Result | Detail |"
    echo "|---|---|---|---|"
} > "$REPORT"

S=""      # serial of the device under test
NAME=""   # its AVD name
log() { echo "[$(date +%H:%M:%S)] ${NAME:-matrix}: $*"; }
result() { # CHECK PASS|FAIL|SKIP DETAIL
    echo "| $NAME | $1 | $2 | ${3:-} |" >> "$REPORT"
    log "$2 $1 ${3:-}"
    [ "$2" = FAIL ] && FAILED=1
    return 0
}
sh_() { "$ADB" -s "$S" shell "$@" 2>/dev/null | tr -d '\r'; }
runas() { sh_ run-as "$PKG" "$@"; }
# In the app's data: the exit code of `runas` is tr's, so ask for a word instead.
has_file() { [ "$(sh_ "run-as $PKG sh -c 'test $1 $2 && echo yes'")" = yes ]; } # -e|-x FILE
foreground() { sh_ dumpsys activity activities | grep -qE "(topResumedActivity|mResumedActivity).*$PKG/"; }

avd_of() { "$ADB" -s "$1" emu avd name 2>/dev/null | tr -d '\r' | head -1; }
serial_of_avd() {
    local d
    for d in $("$ADB" devices | awk 'NR>1 && $2=="device" && $1 ~ /^emulator-/ {print $1}'); do
        [ "$(avd_of "$d")" = "$1" ] && { echo "$d"; return 0; }
    done
    return 1
}

STARTED=""
boot() {
    S=$(serial_of_avd "$NAME") && { log "already running as $S"; STARTED=""; return 0; }
    local before
    before=$("$ADB" devices | awk 'NR>1 {print $1}' | sort)
    log "booting"
    # Without a window the emulator would draw in software, on every core of the computer.
    local view=(-no-window -gpu "${GPU:-host}")
    [ "${WINDOW:-0}" = 1 ] && view=()
    "$EMULATOR" -avd "$NAME" "${view[@]}" -no-audio -no-boot-anim -no-snapshot-save > "$OUT/$NAME-emulator.log" 2>&1 &
    local i
    for i in $(seq 120); do
        sleep 2
        S=$(serial_of_avd "$NAME") && break
    done
    [ -n "$S" ] || return 1
    STARTED=$S
    for i in $(seq 150); do
        [ "$(sh_ getprop sys.boot_completed)" = 1 ] && return 0
        sleep 2
    done
    return 1
}

# UI Automator: one "text|desc|resource-id|x1 y1 x2 y2" line per node. It waits for a still
# screen, so the checks run with the app's cursor blinking off (see cursor_blink).
TERMINAL_XY=""
ui() {
    # A dump fails now and then (Android 12 above all): up to 4 tries before giving up.
    sh_ "for i in 1 2 3 4; do rm -f /sdcard/slayer-smoke.xml; uiautomator dump /sdcard/slayer-smoke.xml; [ -s /sdcard/slayer-smoke.xml ] && break; sleep 1; done" > /dev/null
    sh_ cat /sdcard/slayer-smoke.xml | python3 -c '
import re, sys
for m in re.finditer(r"<node [^>]*>", sys.stdin.read()):
    n = m.group(0)
    g = lambda k: (re.search(k + r"=\"([^\"]*)\"", n) or [None, ""])[1]
    b = re.findall(r"\d+", g("bounds"))
    # some WebViews (124, on the Android 15 image) do not give the id of the page element
    rid = g("resource-id") or {"android.webkit.WebView": "terminal", "android.widget.EditText": "text-field"}.get(g("class"), "")
    print("%s|%s|%s|%s" % (g("text"), g("content-desc"), rid, " ".join(b)))'
}
# Center of the first node whose text, description or id is exactly $1.
center() {
    ui | awk -F'|' -v k="$1" '$1==k || $2==k || $3==k { split($4, b, " "); print int((b[1]+b[3])/2), int((b[2]+b[4])/2); exit }'
}
bounds() { ui | awk -F'|' -v k="$1" '$1==k || $2==k || $3==k { print $4; exit }'; }
tap() { local xy; xy=$(center "$1") && [ -n "$xy" ] && sh_ input tap $xy > /dev/null && return 0; return 1; }
# The keyboard's window, not mIsInputViewShown: that flag of the keyboard app stays true on
# Android 8 and 9 after the window is hidden (or never shown).
ime_shown() { sh_ dumpsys input_method | grep -q "mInputShown=true"; }
tap_terminal() { sh_ input tap $TERMINAL_XY > /dev/null; }
prefs() { runas cat shared_prefs/slayer_editor.xml; }
kbd_locked() { prefs | grep -q 'isScreenKeyboardLocked&quot;:true'; }
probe_done() { runas cat files/linux/debian-rootfs/root/.slayer-smoke/result.txt | grep -q '^END'; }
out_stamp() { runas stat -c %Y files/linux/debian-rootfs/tmp/slayer_out 2>/dev/null; }
# The install notification is up and names the package $1.
notified() { sh_ dumpsys notification --noredact | sed -n "/pkg=$PKG /,/NotificationRecord/p" | grep -q "android.text=.*$1"; }
install_over() { ! sh_ dumpsys activity services "$PKG" | grep -q InstallService; }
RUN_BEFORE=""
built_again() { local now; now=$(out_stamp); [ -n "$now" ] && [ "$now" != "$RUN_BEFORE" ]; }

wait_for() { # SECONDS COMMAND...
    local t=$1; shift
    local end=$(( $(date +%s) + t ))
    while [ "$(date +%s)" -lt "$end" ]; do "$@" && return 0; sleep 3; done
    return 1
}
# The app in front again, if a dialog, a Back or another app took its place.
to_front() {
    foreground && return 0
    sh_ monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 > /dev/null; sleep 3
    foreground
}
start_app() { sh_ monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 > /dev/null; wait_for 60 foreground; }
# Sets the cursor blinking (NONE while testing) in the saved state; prints what it was.
cursor_blink() {
    local file=shared_prefs/slayer_editor.xml q='&quot;' was
    was=$(runas cat "$file" | grep -o "cursorBlinkMode$q:$q[A-Z_]*" | head -1 | sed 's/.*;//')
    [ -n "$was" ] || return 1
    sh_ am force-stop "$PKG"
    sh_ "run-as $PKG sed -i 's/\\(cursorBlinkMode$q:$q\\)$was/\\1$1/' $file"
    echo "$was"
}
PROJECT=files/linux/debian-rootfs/root/SlayerEditor
# A tab with that name, and the drawer (which lists the same name) closed.
tab_open() { local nodes; nodes=$(ui); grep -q "^$1|" <<< "$nodes" && ! grep -q "^Project Files|" <<< "$nodes"; }
# With many tabs the new one, the last, is outside the visible part of the tab row.
last_tab() {
    local xy w; xy=$(center Menu); w=$(ui | awk -F'|' '{ split($4, b, " "); if (b[3] > m) m = b[3] } END { print m }')
    [ -n "$xy" ] && [ -n "$w" ] || return 0
    set -- $xy; sh_ "input swipe $((w * 8 / 10)) $2 $((w * 2 / 10)) $2 150; input swipe $((w * 8 / 10)) $2 $((w * 2 / 10)) $2 150" > /dev/null; sleep 1
}
# On Android 8 the field opens with the focus, and then its hint is not on the screen.
tap_profile_name() { tap "Profile name" || { [ -n "$(center Profiles)" ] && tap text-field; }; }
open_file() { to_front && tap_terminal && sleep 1 && tap Menu && sleep 2 && tap "$1" && sleep 3 && last_tab; wait_for 30 tab_open "$1"; }
debian_ready() { has_file -e files/linux/.packages_installed_v1; }
package_dialog() { ui | grep -q "^Languages & packages|\|^Languages &amp; packages|"; }

install_app() {
    local out
    out=$("$ADB" -s "$S" install -r -t "$APK" 2>&1)
    if echo "$out" | grep -q "Success"; then return 0; fi
    if echo "$out" | grep -q "INSTALL_FAILED_UPDATE_INCOMPATIBLE" && [ "${ALLOW_UNINSTALL:-0}" = 1 ]; then
        "$ADB" -s "$S" uninstall "$PKG" > /dev/null 2>&1
        "$ADB" -s "$S" install -t "$APK" 2>&1 | grep -q Success && return 0
    fi
    echo "$out" | tail -1
    return 1
}

screenshot() { "$ADB" -s "$S" exec-out screencap -p > "$OUT/$NAME-$1.png" 2>/dev/null; }
# Hash of the pixels in the box "x1 y1 x2 y2" of a raw screenshot (header 12 or 16 bytes).
region_hash() {
    "$ADB" -s "$S" exec-out screencap 2>/dev/null | python3 -c '
import hashlib, struct, sys
d = sys.stdin.buffer.read(); w, h = struct.unpack("<II", d[:8]); head = len(d) - w * h * 4
x1, y1, x2, y2 = map(int, sys.argv[1:5]); m = hashlib.sha1()
for y in range(max(0, y1), min(h, y2)): m.update(d[head + (y * w + x1) * 4: head + (y * w + x2) * 4])
print(m.hexdigest())' $1
}

check_device() {
    log "installing $(basename "$APK")"
    local err i
    if ! err=$(install_app); then result S-INSTALL SKIP "install refused (${err:-?}); ALLOW_UNINSTALL=1 replaces it, deleting its data"; return; fi
    # Android 13+: its permission dialog would cover the package picker.
    sh_ pm grant "$PKG" android.permission.POST_NOTIFICATIONS > /dev/null
    "$ADB" -s "$S" logcat -c
    sh_ am force-stop "$PKG"
    # Left behind by a run stopped halfway, they would be compiled with the file of S-RUN.
    runas rm -f "$PROJECT/slayer-smoke-run.c" "$PROJECT/slayer-smoke-big.c"
    if ! start_app; then result S-START FAIL "the app did not come up"; screenshot start; return; fi

    # First start: Debian is downloaded and set up, then the package picker asks.
    if ! debian_ready; then
        log "setting up Debian (first start)"
        # Again until the dialog closes: a new Gboard's tip (Android 8) takes the first tap,
        # and the keyboard, open there for the text field, covers the button.
        wait_for "$SETUP_TIMEOUT" package_dialog && for i in 1 2 3 4 5; do
            sleep 2; ime_shown && { sh_ input keyevent KEYCODE_BACK; sleep 1; }
            tap "Install"; sleep 3; package_dialog || break
        done
        if ! wait_for "$SETUP_TIMEOUT" debian_ready; then
            result S-SETUP FAIL "Debian and its packages were not ready after ${SETUP_TIMEOUT}s"; screenshot setup; return
        fi
        result S-SETUP PASS "Debian and the first packages installed"
        sleep 5
    fi
    local blink
    blink=$(cursor_blink NONE) || log "cursor blinking not found in the saved state"
    start_app; sleep 4
    for i in $(seq 12); do TERMINAL_XY=$(center terminal); [ -n "$TERMINAL_XY" ] && break; sleep 3; done
    [ -n "$TERMINAL_XY" ] || { result S-TERM FAIL "no terminal on the screen"; screenshot terminal; return; }

    # Keyboard locked from the toolbar (Toggle Keyboard).
    for i in 1 2 3; do kbd_locked && break; tap "Toggle Keyboard"; sleep 3; done
    if wait_for 10 kbd_locked; then
        tap_terminal; sleep 2
        if ime_shown; then result S-KBD-TERMINAL FAIL "keyboard shown"; screenshot kbd-terminal; else result S-KBD-TERMINAL PASS; fi
        tap editor; sleep 2
        if ime_shown; then result S-KBD-EDITOR FAIL "keyboard shown"; screenshot kbd-editor; else result S-KBD-EDITOR PASS; fi
        # On a narrow screen Settings is in the More menu; Back only leaves a sheet that
        # did open, or it would leave the app and the next check would type elsewhere.
        tap_terminal; sleep 1
        if tap Settings && sleep 2 && wait_for 20 tap_profile_name; then
            sleep 2
            if ime_shown; then result S-KBD-SETTINGS FAIL "keyboard shown"; screenshot kbd-settings; else result S-KBD-SETTINGS PASS; fi
            sh_ input keyevent KEYCODE_BACK; sleep 2
        else
            result S-KBD-SETTINGS SKIP "no Profile name field found"; screenshot kbd-settings
            [ -z "$(center Menu)" ] && { sh_ input keyevent KEYCODE_BACK; sleep 1; }
        fi
    else
        result S-KBD SKIP "could not lock the screen keyboard"
    fi

    # The terminal: the probe, typed as a physical keyboard would (keyboard locked).
    "$ADB" -s "$S" push "$ROOT/tools/smoke/probe.sh" /data/local/tmp/slayer-probe.sh > /dev/null
    runas mkdir -p files/linux/debian-rootfs/root/.slayer-smoke
    runas rm -f files/linux/debian-rootfs/root/.slayer-smoke/result.txt
    sh_ "cat /data/local/tmp/slayer-probe.sh | run-as $PKG sh -c 'cat > files/linux/debian-rootfs/root/.slayer-smoke/probe.sh'"
    "$ADB" -s "$S" logcat -c
    to_front; tap_terminal; sleep 1
    sh_ input text 'bash%s/root/.slayer-smoke/probe.sh'; sh_ input keyevent KEYCODE_ENTER
    if wait_for "${PROBE_TIMEOUT:-240}" probe_done; then
        local line
        while read -r line; do
            case "$line" in
                PASS\ *) result "S-TERM ${line#PASS }" PASS ;;
                FAIL\ *) set -- $line; result "S-TERM $2" FAIL "${line#FAIL $2}" ;;
                SKIP\ *) set -- $line; result "S-TERM $2" SKIP "${line#SKIP $2 }" ;;
                INFO\ *) result "S-TERM info" PASS "${line#INFO }" ;;
            esac
        done < <(runas cat files/linux/debian-rootfs/root/.slayer-smoke/result.txt)
    else
        result S-TERM FAIL "the probe did not finish in the terminal"; screenshot terminal
    fi

    # An install typed in the terminal, long enough for the check every 2 s to see it.
    if has_file -e files/linux/debian-rootfs/usr/bin/gcc-14; then
        to_front; tap_terminal; sleep 1
        sh_ input text "'for%si%sin%s1%s2%s3;do%sapt%sinstall%s-y%s--reinstall%sgcc-14;done'"; sh_ input keyevent KEYCODE_ENTER
        if wait_for 120 notified gcc-14; then
            result S-NOTIFY PASS "the notification names the package"
        else
            result S-NOTIFY FAIL "no notification naming the package"; screenshot notify
        fi
        wait_for 120 install_over
    else
        result S-NOTIFY SKIP "gcc-14 not installed"
    fi
    tap_terminal; sh_ input text 'clear'; sh_ input keyevent KEYCODE_ENTER

    # Run: a C file of its own, so the check does not depend on the tabs left open.
    local src=slayer-smoke-run.c
    sh_ "run-as $PKG sh -c 'mkdir -p $PROJECT; printf \"#include <stdio.h>\\n\\nint main(void) {\\n    puts(\\\"smoke\\\");\\n    return 0;\\n}\\n\" > $PROJECT/$src'"
    if ! has_file -e files/linux/debian-rootfs/usr/bin/gcc; then
        result S-RUN SKIP "gcc not installed"; result S-FOLD SKIP "gcc not installed"
    elif open_file "$src"; then
        RUN_BEFORE=$(out_stamp)
        tap Run
        if wait_for 120 built_again; then
            result S-RUN PASS "built to /tmp/slayer_out"
        else
            result S-RUN FAIL "no new /tmp/slayer_out after Run"; screenshot run
        fi

        # Folding: the block of that file, through its marker in the gutter.
        local e header density font
        e=$(bounds editor)
        header=$(runas cat $PROJECT/$src | awk '/\{[[:space:]]*$/ { print NR - 1; exit }')
        density=$(sh_ wm density | awk '{print $NF}' | tail -1)
        font=$(prefs | grep -o 'fontSize&quot;:[0-9.]*' | head -1 | cut -d: -f2)
        if [ -n "$e" ] && [ -n "$header" ] && [ -n "$density" ]; then
            set -- $e
            local ex1=$1 ey1=$2 ey2=$4
            local px; px=$(python3 -c "print(${density}/160)")
            # The gutter column: 8 dp of padding, the numbers, the fold markers (~36 dp in all).
            local gx2 x y
            gx2=$(python3 -c "print(int($ex1 + 36 * $px))")
            x=$(python3 -c "print(int($ex1 + 22 * $px))")
            y=$(python3 -c "print(int($ey1 + 4 * $px + ($header + 0.5) * ${font:-14} * 1.5 * $px))")
            local h0 h0b h1 h2
            h0=$(region_hash "$ex1 $ey1 $gx2 $ey2"); sleep 1; h0b=$(region_hash "$ex1 $ey1 $gx2 $ey2")
            if [ "$h0" != "$h0b" ]; then
                result S-FOLD SKIP "the gutter keeps changing"
            else
                sh_ input tap "$x" "$y"; sleep 1; h1=$(region_hash "$ex1 $ey1 $gx2 $ey2"); screenshot folded
                sh_ input tap "$x" "$y"; sleep 1; h2=$(region_hash "$ex1 $ey1 $gx2 $ey2")
                if [ "$h1" != "$h0" ] && [ "$h2" = "$h0" ]; then result S-FOLD PASS "line $((header + 1)) folded and unfolded"
                else result S-FOLD FAIL "the gutter did not change on a marker tap (x=$x y=$y)"; fi
            fi
        else
            result S-FOLD SKIP "no editor, no block, or no density"
        fi
        tap Close; sleep 1
    else
        result S-RUN FAIL "the file did not open from Project Files"; screenshot run
        result S-FOLD SKIP "no file open"
    fi
    runas rm -f "$PROJECT/$src"

    # A file taller than a layout constraint can hold (20 000 short lines, 40 KB), opened
    # through the drawer with the keyboard locked: up to 4.0.7 this closed the app.
    local big=slayer-smoke-big.c
    sh_ "run-as $PKG sh -c 'yes 0 | head -20000 > $PROJECT/$big'"
    if open_file "$big"; then
        tap editor; sleep 2
        if foreground && wait_for 30 tab_open "$big"; then
            result S-BIG PASS "20 000 lines opened and tapped"
            tap Close; sleep 1
        else
            result S-BIG FAIL "the app closed on a tap"; screenshot big
        fi
    else
        result S-BIG FAIL "the file did not open"; screenshot big
    fi
    runas rm -f "$PROJECT/$big"

    # The shell's start went without libsigchain logging in the forked child.
    if "$ADB" -s "$S" logcat -d 2>/dev/null | grep -q "libsigchain.*Setting SIG.* to SIG_DFL"; then
        result S-SIGCHAIN FAIL "libsigchain logged in the forked child"
    else
        result S-SIGCHAIN PASS
    fi
    if "$ADB" -s "$S" logcat -d -b crash 2>/dev/null | grep -q "$PKG"; then
        result S-START FAIL "crash in logcat (see $NAME-crash.txt)"
        "$ADB" -s "$S" logcat -d -b crash > "$OUT/$NAME-crash.txt" 2>/dev/null
    elif foreground; then
        result S-START PASS "up, no crash"
    else
        result S-START FAIL "the app is no longer in front"
    fi
    screenshot end
    [ -n "$blink" ] && cursor_blink "$blink" > /dev/null
}

KNOWN_AVDS=$("$EMULATOR" -list-avds 2>/dev/null)
for NAME in "${MATRIX[@]}"; do
    S=""; TERMINAL_XY=""
    if ! grep -qx "$NAME" <<< "$KNOWN_AVDS"; then result S-BOOT SKIP "no AVD named $NAME (emulator -list-avds)"; continue; fi
    if ! boot; then result S-BOOT FAIL "the emulator did not boot"; continue; fi
    log "Android $(sh_ getprop ro.build.version.release), $(sh_ getprop ro.product.cpu.abi), $S"
    check_device
    if [ -n "$STARTED" ]; then log "shutting down"; "$ADB" -s "$S" emu kill > /dev/null 2>&1; sleep 5; fi
done

echo
echo "Report: $REPORT"
cat "$REPORT"
exit $FAILED
