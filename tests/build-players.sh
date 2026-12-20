#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/android.sh
local_key
for app in fixture second; do
  out="$PWD/build/$app"
  rm -rf "$out"; mkdir -p "$out"/{gen,cls,dex}
  sed "s/dev.ink.fixture/dev.ink.$app/g" tests/player/AndroidManifest.xml > "$out/AndroidManifest.xml"
  sed "s/dev.ink.fixture/dev.ink.$app/g" tests/player/src/Sample.java > "$out/Sample.java"
  sed "s/dev.ink.fixture/dev.ink.$app/g" tests/player/src/Backdrop.java > "$out/Backdrop.java"
  if [[ $app == second ]]; then
    sed -i '/<service /,/<\/service>/d; s/Studio/Radio/g' "$out/AndroidManifest.xml"
    sed -i 's/Night Drive/Blue Hour/g;s/Glass Harbor/FM 96/g' "$out/Sample.java"
  fi
  aapt2 compile --dir tests/player/res -o "$out/res.zip"
  aapt2 link --manifest "$out/AndroidManifest.xml" -I "$android" --java "$out/gen" -o "$out/sample.apk" "$out/res.zip"
  javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$android" -d "$out/cls" "$out/Sample.java" "$out/Backdrop.java" "$out/gen/dev/ink/$app/R.java"
  jar cf "$out/classes.jar" -C "$out/cls" .
  d8 --lib "$android" --min-api 26 --output "$out/dex" "$out/classes.jar"
  jar uf "$out/sample.apk" -C "$out/dex" classes.dex
  zipalign -f 4 "$out/sample.apk" "$out/aligned.apk"
  apksigner sign --ks "$keydir/rill.p12" --ks-pass "file:$keydir/password" --out "$out/test.apk" "$out/aligned.apk"
  apksigner verify "$out/test.apk"
  echo "Test player ready: $app"
done
