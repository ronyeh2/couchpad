#!/bin/bash
# Runs all tests that don't need a device.
set -euo pipefail; cd "$(dirname "$0")"; ./gradlew -q testDebugUnitTest "$@"; echo "app tests passed"; ./native/test/run.sh app/src/main/assets/presets/*.conf app/build/profiles/*.conf
