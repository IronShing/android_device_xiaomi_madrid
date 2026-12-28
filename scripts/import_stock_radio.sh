#!/bin/bash
# Copy the stock telephony/IMS files listed in proprietary-files-radio.txt into radio/blobs
# (git-ignored) and check them against radio/blobs.sha256. Qualcomm's and Xiaomi's files are
# not kept in this repository. Take them from Global OS4.0.5.0.XEOMIXM.
# usage: import_stock_radio.sh <unpacked stock system_ext dir> <unpacked stock system dir>
#        (the system dir is the one that contains system/lib64)
set -euo pipefail
SYSEXT=${1:?usage: import_stock_radio.sh <stock system_ext dir> <stock system dir>}
SYS=${2:?usage: import_stock_radio.sh <stock system_ext dir> <stock system dir>}
HERE=$(cd "$(dirname "$0")/.." && pwd)
DEST=$HERE/radio/blobs
rm -rf "$DEST"; mkdir -p "$DEST"
grep -vE '^\s*(#|$)' "$HERE/proprietary-files-radio.txt" | while IFS=: read -r src dst; do
    case $src in
        system_ext/*) from=$SYSEXT/${src#system_ext/} ;;
        system/*)     from=$SYS/${src#system/} ;;
        *) echo "bad line: $src" >&2; exit 1 ;;
    esac
    [ -f "$from" ] || { echo "missing in stock: $src" >&2; exit 1; }
    install -D -m644 "$from" "$DEST/$dst"
done
chmod 755 "$DEST/bin/imsvtdaemon"
(cd "$DEST" && sha256sum --quiet -c "$HERE/radio/blobs.sha256") && echo "radio blobs imported and verified"
