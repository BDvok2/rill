#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/android.sh

# Android lint expects a legacy project layout for sources built without Gradle.
project="$PWD/build/lint-standard"
rm -rf "$project"
mkdir -p "$project/bin"
cp -r src res AndroidManifest.xml "$project/"
cp -r build/pack/classes "$project/bin/"
echo 'target=android-35' > "$project/project.properties"

checks=NewApi,InlinedApi,MissingPermission,WrongConstant,ResourceType,UnusedResources
checks+=,Recycle,SetTextI18n,TypographyEllipsis,HardcodedText,UnsafeImplicitIntentLaunch
checks+=,MutableImplicitPendingIntent,MissingSuperCall,Range,UnspecifiedImmutableFlag
checks+=,StaticFieldLeak,WrongThread,InvalidWakeLockTag
lint --quiet --exitcode --sdk-home "$sdk" --classpath "$project/bin/classes" \
    --check "$checks" --text stdout "$project"
