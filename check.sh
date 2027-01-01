#!/bin/bash
# Runs all tests that don't need a device.
set -euo pipefail; cd "$(dirname "$0")"; ./native/test/run.sh; ./gradlew -q testDebugUnitTest "$@"; echo "app tests passed"
