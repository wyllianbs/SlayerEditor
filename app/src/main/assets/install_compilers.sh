#!/bin/bash
# First-run compiler install for Slayer Editor. Safe to run again: it waits for
# an apt left running by a previous app session and repairs an install that was
# interrupted (the app was closed mid-install).
#
# The banners (figlet/cowsay) are only decoration: if those tiny packages cannot
# be installed, the same messages are printed as plain colored text.

# Messages in the app's language (written by the app); English defaults.
MSG_WAIT="Waiting for another installation to finish..."
MSG_UPDATE="Updating the package list..."
MSG_WELCOME="Hi! I will set up your programming environment."
MSG_COMPILERS="Installing the selected packages. This may take a few minutes."
MSG_DONE="Installation complete! Happy coding!"
MSG_FAILED="Something went wrong. Open the app again to retry."
[ -f /etc/slayer/install_messages ] && . /etc/slayer/install_messages

# The packages to install are chosen by the user in the app and written here, one
# space-separated line. Empty means "nothing selected": we still print the markers
# so the app knows apt finished. MANUAL holds packages the user typed by hand; they
# install in a second step that may fail without failing the whole install.
PACKAGES=$(cat /etc/slayer/install_packages 2>/dev/null)
MANUAL=$(cat /etc/slayer/install_packages_manual 2>/dev/null)

export DEBIAN_FRONTEND=noninteractive
export PATH="$PATH:/usr/games"

blue=$(tput setaf 4 2>/dev/null); yellow=$(tput setaf 3 2>/dev/null)
green=$(tput setaf 2 2>/dev/null); red=$(tput setaf 1 2>/dev/null)
reset=$(tput sgr0 2>/dev/null)
cols=$(tput cols 2>/dev/null); [ -n "$cols" ] || cols=40

# Single-line balloons use ( ) instead of < >, which reads nicer.
round() { sed 's/^< /( /; s/ >$/ )/'; }

# say COLOR COMMAND OPTIONS... MESSAGE: cowsay/cowthink sized to the screen,
# or the message as plain text when cowsay is not available.
say() {
    local color=$1 cmd=$2; shift 2
    local msg="${!#}"
    echo
    if command -v "$cmd" >/dev/null 2>&1; then
        local width=$(( cols - 6 )); [ "$width" -gt 40 ] && width=40
        printf '%s' "$color"; "$cmd" -W "$width" "$@" | round; printf '%s' "$reset"
    else
        echo "${color}==> ${msg}${reset}"
    fi
}

# Markers for the app, wrapped in an OSC escape sequence: the terminal swallows
# it (nothing is shown) while the app still reads the raw text to know the result.
marker() { printf '\033]6973;::%s::\007' "$1"; }

# Another apt or dpkg is running. Under proot every program's process name is the loader's,
# so the command line (the real argv) is what is looked at.
busy() {
    for c in /proc/[0-9]*/cmdline; do
        prog=$(tr '\0' '\n' < "$c" 2>/dev/null | head -n 1)
        case "${prog##*/}" in apt|apt-get|dpkg|unattended-upgrade) return 0 ;; esac
    done
    return 1
}

if busy; then
    echo "${yellow}${MSG_WAIT}${reset}"
    for _ in $(seq 300); do busy || break; sleep 2; done
fi

dpkg --configure -a

echo "${blue}==> ${MSG_UPDATE}${reset}"
# Drop any cached package lists first. The Debian image ships lists of its build
# date, and extraction stamps them with today's date, so `apt update` sends
# If-Modified-Since: today, gets 304 and keeps the old lists. Once Debian publishes a
# point release, those lists name .deb files already deleted (404) and the security
# and updates ones show up as "expired". Fresh lists avoid both.
find /var/lib/apt/lists -maxdepth 1 -type f ! -name lock -delete 2>/dev/null
apt -o DPkg::Lock::Timeout=600 update
# Not checked: when only a secondary repository (security/updates) fails, apt skips
# it and the main lists are still usable, so the install below goes ahead.

# The Debian image is a snapshot: by the time it is installed, Debian has newer
# packages (security fixes, point releases), which `apt update` then lists as
# upgradable. Bring the system up to date before adding anything. Config files the
# user may have edited are kept (confold); a package that fails to configure under
# proot does not stop the install below.
apt -o DPkg::Lock::Timeout=600 -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold \
    full-upgrade -y || dpkg --configure -a || true

# The decoration, installed quietly; failing here changes nothing else.
apt -o DPkg::Lock::Timeout=600 install -y -qq cowsay figlet >/dev/null 2>&1

# Title in figlet only when it fits the screen; otherwise a plain line.
title() {
    local art
    art=$(figlet -f small -w 200 "Slayer Editor" 2>/dev/null)
    echo
    if [ -n "$art" ] && [ "$(echo "$art" | awk '{ if (length > m) m = length } END { print m + 0 }')" -le "$cols" ]; then
        echo "${blue}${art}${reset}"
    else
        echo "${blue}== Slayer Editor ==${reset}"
    fi
}

title
say "$blue" cowsay -f tux "$MSG_WELCOME"

say "$yellow" cowthink -e "oO" "$MSG_COMPILERS"

# --no-install-recommends keeps it lean; the package sets chosen by the app already
# include the hard dependencies each language needs (e.g. gcc+libc6-dev for C).
install_packages() {
    [ -z "$PACKAGES" ] || apt -o DPkg::Lock::Timeout=600 install -y --no-install-recommends $PACKAGES
}

# One retry with fresh lists: a mirror mid-sync can 404 a file its lists still name.
if install_packages || { apt -o DPkg::Lock::Timeout=600 update; install_packages; }; then
    # Manually-typed extras: a second step, allowed to fail (a typo or a package that
    # does not exist only loses this step; apt prints "Unable to locate package ...").
    [ -n "$MANUAL" ] && apt -o DPkg::Lock::Timeout=600 install -y --no-install-recommends $MANUAL
    # The .deb files apt downloaded are of no use once installed (about 90 MB after C and
    # Python). Not on failure: the next try reuses what was already downloaded.
    apt -o DPkg::Lock::Timeout=600 clean
    title
    say "$green" cowsay -f tux "$MSG_DONE"
    marker PACKAGES_INSTALLED
else
    say "$red" cowthink -d "$MSG_FAILED"
fi
# Always printed, success or not, so the app knows apt has finished.
marker PACKAGES_DONE
