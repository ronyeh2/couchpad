#!/bin/bash
# Tests the parser and the mapper on this computer, and checks the presets that ship with the app.
set -euo pipefail; cd "$(dirname "$0")"; T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
${CC:-cc} -std=c11 -Wall -Wextra -Werror -fsanitize=address,undefined -g -o "$T/test" test_core.c ../profile.c ../mapper.c
shopt -s nullglob; "$T/test" ../../app/src/main/assets/presets/*.conf
