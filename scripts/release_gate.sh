#!/bin/bash
#
# Copyright (C) 2026 The LineageOS Project
#
# SPDX-License-Identifier: Apache-2.0
#
# Release gate for madrid. Run on the build output BEFORE packing an image meant for other
# people; it exits non-zero, and names every reason, if the output still carries anything that
# only a private test build may have.
#
# usage: release_gate.sh <out/target/product/madrid> [file with private terms, one per line]
#
# The private terms file lists strings that must not appear anywhere in the images (the
# builder's name, e-mail, host name, home directory, adb key comments). It is personal data in
# itself: keep it outside every repository. The builder's login, host name and home directory
# are always checked, with or without the file.
#
# Needs in PATH: the build's host tools (apksigner or the prebuilt apksigner.jar is found from
# ANDROID_BUILD_TOP), unzip, sha256sum, grep.

set -u
OUT=${1:?usage: release_gate.sh <product out dir> [private terms file]}
TERMS=${2:-}
TOP=${ANDROID_BUILD_TOP:-$(cd "$(dirname "$0")/../../../.." && pwd)}
fail=0
bad() { echo "GATE FAIL: $*"; fail=1; }
ok() { echo "ok: $*"; }

[ -d "$OUT/system" ] && [ -d "$OUT/system_ext" ] && [ -d "$OUT/product" ] || {
    echo "GATE FAIL: $OUT has no system/system_ext/product directories"; exit 2; }

props() { cat "$OUT"/system/build.prop "$OUT"/system_ext/etc/build.prop "$OUT"/product/etc/build.prop 2>/dev/null; }
prop() { props | grep -m1 "^$1=" | cut -d= -f2-; }

# 1. Signing: no public test keys anywhere.
tags=$(prop ro.build.tags)
case "$tags" in *test-keys*) bad "ro.build.tags=$tags (signed with the public test keys)";; *) ok "build tags: $tags";; esac
testkey="$TOP/build/make/target/product/security/testkey.x509.pem"
ota="$OUT/system/etc/security/otacerts.zip"
if [ -f "$ota" ]; then
    tmp=$(mktemp -d)
    unzip -qo "$ota" -d "$tmp"
    n=0
    for c in "$tmp"/*; do
        [ -f "$c" ] || continue
        n=$((n + 1))
        if [ -f "$testkey" ] && cmp -s "$c" "$testkey"; then bad "otacerts.zip holds the public AOSP test key ($(basename "$c"))"; fi
        case "$(basename "$c")" in testkey*) bad "otacerts.zip entry is named $(basename "$c")";; esac
    done
    [ "$n" -gt 0 ] || bad "otacerts.zip is empty"
    rm -rf "${tmp:?}"
else
    bad "no otacerts.zip in the output"
fi
# Platform certificate of framework-res.apk against the four public AOSP keys.
jar="$TOP/prebuilts/sdk/tools/linux/lib/apksigner.jar"
[ -f "$jar" ] || jar=$(ls "$TOP"/prebuilts/sdk/tools/*/lib/apksigner.jar 2>/dev/null | head -1)
java="$TOP/prebuilts/jdk/jdk21/linux-x86/bin/java"
fr="$OUT/system/framework/framework-res.apk"
if [ -f "$fr" ] && [ -f "$jar" ] && [ -x "$java" ]; then
    digest=$("$java" -jar "$jar" verify --print-certs "$fr" 2>/dev/null | grep -m1 "certificate SHA-256" | awk '{print $NF}')
    [ -n "$digest" ] || bad "could not read the platform certificate of framework-res.apk"
    for k in platform testkey shared media networkstack; do
        pem="$TOP/build/make/target/product/security/$k.x509.pem"
        [ -f "$pem" ] || continue
        d=$(openssl x509 -in "$pem" -outform DER 2>/dev/null | sha256sum | cut -d' ' -f1)
        [ "$d" = "$digest" ] && bad "framework-res.apk is signed with the public AOSP '$k' key"
    done
    ok "platform certificate: $digest"
else
    bad "cannot check the platform certificate (framework-res.apk, apksigner.jar or java missing)"
fi

# 2. No pre-authorised adb.
for f in "$OUT"/product/etc/security/adb_keys "$OUT"/system/etc/security/adb_keys "$OUT"/root/adb_keys; do
    [ -s "$f" ] && bad "adb keys baked in: ${f#$OUT/}"
done
[ -e "$OUT/product/etc/init/init.madrid.testadb.rc" ] && bad "test-only init file present: product/etc/init/init.madrid.testadb.rc"

# 3. No init service of ours in the su domain, and none at all outside AOSP's own debug files.
while IFS= read -r hit; do
    bad "su-domain init service: ${hit#$OUT/}"
done < <(grep -rl "seclabel[[:space:]]*u:r:su:s0" "$OUT"/system/etc/init "$OUT"/system_ext/etc/init "$OUT"/product/etc/init 2>/dev/null)

# 4. Debug properties.
[ "$(prop ro.debuggable)" = "1" ] && bad "ro.debuggable=1"
[ "$(prop ro.adb.secure)" = "0" ] && bad "ro.adb.secure=0"
[ "$(prop ro.secure)" = "0" ] && bad "ro.secure=0"
props | grep -q "^service.adb.tcp.port=\|^persist.adb.tcp.port=" && bad "adb over TCP is configured"
props | grep -q "^persist.sys.usb.config=.*adb" && bad "persist.sys.usb.config enables adb by default"
grep -rqs "madrid_rear_shell\|RearShellMain" "$OUT"/*/etc/init "$OUT"/system/system_ext/etc/init 2>/dev/null && bad "the old shell-user rear helper is still started by init"
type=$(prop ro.build.type)
case "$type" in user) ok "build type: user";; *) echo "NOTE: build type is '$type', not user: document why if this is released";; esac

# 5. Personal data.
# The builder's login and host name are often ordinary words that also occur in unrelated
# files, so those two are looked for in the build properties only (set BUILD_USERNAME,
# BUILD_HOSTNAME and BUILD_NUMBER for a release build). The home directory and every line of
# the private terms file are fixed strings searched in every file of the three partitions.
for t in "$(id -un)" "$(hostname)" "$(hostname -s 2>/dev/null)"; do
    [ "${#t}" -ge 3 ] || continue
    if props | grep -q -w -F -- "$t"; then
        bad "the builder's login or host name is in the build properties (ro.build.user/host, fingerprint or description)"
        break
    fi
done
terms=$(mktemp)
{ echo "$HOME"; [ -n "$TERMS" ] && [ -f "$TERMS" ] && cat "$TERMS"; } | awk 'length($0) >= 4' | sort -u > "$terms"
if [ -n "$TERMS" ] && [ ! -f "$TERMS" ]; then bad "private terms file not found: $TERMS"; fi
[ -n "$TERMS" ] || bad "no private terms file given (second argument): the personal-data check would be only the home directory"
hits=$(grep -r -a -l -F -f "$terms" "$OUT"/system "$OUT"/system_ext "$OUT"/product 2>/dev/null | head -40)
if [ -n "$hits" ]; then
    # Say which files, never which term: this output may be pasted elsewhere.
    echo "$hits" | while IFS= read -r h; do echo "GATE FAIL: personal data in ${h#$OUT/}"; done
    fail=1
else
    ok "no personal terms found in files ($(wc -l < "$terms") checked)"
fi
rm -f "${terms:?}"

# Privileged apps: every signature|privileged permission an app asks for must be in a privapp
# allowlist on its own partition (or inside its APEX). A missing one is a boot loop
# (2026-12-27, Mi Control). Covers every priv-app of the image, and apps inside product APEXes.
FWK_MANIFEST="${ANDROID_BUILD_TOP:-.}/frameworks/base/core/res/AndroidManifest.xml"
roots=("$OUT/system" "$OUT/system_ext" "$OUT/product")
apextmp=$(mktemp -d)
for apex in "$OUT"/product/apex/*.apex; do
    [ -f "$apex" ] || continue
    d="$apextmp/$(basename "$apex")"
    if deapexer --debugfs_path "$(command -v debugfs)" --fsckerofs_path "$(command -v fsck.erofs)" \
            extract "$apex" "$d" >/dev/null 2>&1; then roots+=("$d")
    else bad "could not unpack $(basename "$apex") to check its privileged apps"; fi
done
if res=$(python3 "$(dirname "$0")/privapp_allowlist_check.py" "$FWK_MANIFEST" "${roots[@]}") \
        && ! grep -q '^MISSING' <<<"$res" && grep -q '^apps [1-9]' <<<"$res"; then
    ok "privileged permissions: $(tail -1 <<<"$res")"
else
    grep '^MISSING' <<<"$res" | cut -c1-300; bad "privileged permissions missing from an allowlist"
fi
rm -rf "${apextmp:?}"

# APEX modules: none may be left on a key from the source tree (the private halves are public).
KEYDIR="${ANDROID_BUILD_TOP:-.}/vendor/lineage-priv/keys"
# Evolution X keeps the private keys under vendor/evolution-priv instead.
[ -d "$KEYDIR" ] || KEYDIR="${ANDROID_BUILD_TOP:-.}/vendor/evolution-priv/keys"
APKSIGNER="${ANDROID_BUILD_TOP:-.}/prebuilts/sdk/tools/linux/lib/apksigner.jar"
JAVA="${ANDROID_BUILD_TOP:-.}/prebuilts/jdk/jdk21/linux-x86/bin/java"
if res=$(python3 "$(dirname "$0")/apex_key_check.py" "$KEYDIR" "$APKSIGNER" "$JAVA" \
        "$OUT/system/apex" "$OUT/system_ext/apex" "$OUT/product/apex") \
        && ! grep -q '^TESTKEY' <<<"$res" && grep -q '^apexes [1-9]' <<<"$res"; then
    ok "APEX keys: $(tail -1 <<<"$res")"
else
    grep '^TESTKEY' <<<"$res" | head -50; bad "APEX modules signed with keys from the source tree"
fi

if [ "$fail" -ne 0 ]; then echo "RELEASE GATE: FAILED"; exit 1; fi
echo "RELEASE GATE: PASSED"
