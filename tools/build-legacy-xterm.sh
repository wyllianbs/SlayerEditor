#!/usr/bin/env bash
# Builds the "legacy" copies of xterm.js and its addons for old Android WebViews.
#
# xterm.js 5.5 uses JavaScript syntax (?. and ??) that WebView/Chrome before 80
# cannot parse, which left the terminal black on Android 8 devices that never
# updated their WebView. terminal.html loads the original files when the WebView
# understands that syntax and these *.legacy.min.js copies otherwise, so up-to-date
# devices run exactly the original files.
#
# Run it again after updating xterm.js or an addon in app/src/main/assets.
# Needs esbuild (https://esbuild.github.io): set ESBUILD to its path, or have
# npx available (it fetches the pinned version below).
set -euo pipefail

ESBUILD_VERSION=0.24.0
ASSETS="$(cd "$(dirname "$0")/.." && pwd)/app/src/main/assets"
# Chrome 69 is the WebView of a stock Android 8.0 image; older ones get the
# "update the WebView" notice instead.
TARGET=chrome69

if [ -n "${ESBUILD:-}" ]; then
    run() { "$ESBUILD" "$@"; }
else
    run() { npx --yes "esbuild@$ESBUILD_VERSION" "$@"; }
fi

for name in xterm addon-fit addon-web-links addon-webgl; do
    src="$ASSETS/$name.min.js"
    out="$ASSETS/$name.legacy.min.js"
    run "$src" --target="$TARGET" --minify --legal-comments=inline --log-level=warning --outfile="$out"
    echo "$(basename "$out"): $(wc -c < "$out") bytes"
done
