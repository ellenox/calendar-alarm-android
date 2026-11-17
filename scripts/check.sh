#!/bin/sh
set -eu
android_root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
python3 -m unittest discover -s "$android_root/scripts/tests"
cd "$android_root"
./gradlew check assembleDebugAndroidTest bundleRelease koverXmlReport "$@"
python3 "$android_root/scripts/verify-build-outputs.py"
