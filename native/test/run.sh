#!/bin/bash
# Tests the parser and the mapper on this computer, and checks the profiles given, or the presets that ship with the app.
set -euo pipefail; D=$(cd "$(dirname "$0")" && pwd); T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
${CC:-cc} -std=c11 -Wall -Wextra -Werror -fsanitize=address,undefined -g -o "$T/test" "$D"/test_core.c "$D"/../profile.c "$D"/../mapper.c -lm
[ $# -gt 0 ] || set -- "$D"/../../app/src/main/assets/presets/*.conf
"$T/test" "$@"
