#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
source scripts/android.sh

case "${1:-local}" in
    local)
        local_key
        apk=build/Rill-local.apk ;;
    release)
        keydir="${RILL_KEYS:?Set RILL_KEYS to the directory containing rill.p12 and password}"
        [[ -s "$keydir/rill.p12" && -s "$keydir/password" ]] || {
            echo 'Release signing files missing.' >&2
            exit 1
        }
        version=$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml)
        [[ "$version" =~ ^[0-9]+(\.[0-9]+)*$ ]]
        apk="build/Rill-$version.apk" ;;
    *) echo 'Usage: ./build.sh [local|release]' >&2; exit 2 ;;
esac

out="$PWD/build/pack"
rm -rf "$out"
mkdir -p "$out"/{generated,classes,dex}
aapt2 compile --dir res -o "$out/resources.zip"
aapt2 link -o "$out/rill-unsigned.apk" --manifest AndroidManifest.xml \
    -I "$android" --java "$out/generated" "$out/resources.zip"
find src "$out/generated" -name '*.java' -print0 | xargs -0 javac \
    -encoding UTF-8 -source 8 -target 8 -Xlint:-options \
    -bootclasspath "$tools/core-lambda-stubs.jar:$android" -d "$out/classes"
jar cf "$out/code.jar" -C "$out/classes" .
d8 --min-api 26 --release --lib "$android" --output "$out/dex" "$out/code.jar"
jar uf "$out/rill-unsigned.apk" -C "$out/dex" classes.dex
zipalign -f -p 4 "$out/rill-unsigned.apk" "$out/aligned.apk"
apksigner sign --ks "$keydir/rill.p12" --ks-key-alias rill \
    --ks-pass "file:$keydir/password" --v4-signing-enabled false \
    --out "$out/signed.apk" "$out/aligned.apk"
tests/verify.sh "$out/signed.apk"
install -m 644 "$out/signed.apk" "$apk"
sha256sum "$apk"
