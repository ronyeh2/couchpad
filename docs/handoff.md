# Working on CouchPad

Everything needed to change, test, release and debug CouchPad. Read [design.md](design.md) for how it works and why.

## Where things are

| Path | What |
|---|---|
| `native/` | The helper, in C. `profile.c` and `mapper.c` are plain logic with tests; `gamepad.c`, `virtual.c` and `main.c` touch devices |
| `app/src/main/java/.../adb` | The small adb client |
| `.../session` | A game's session: starts the helper, opens the game, ends with it |
| `.../profile` | Mappings as text files |
| `.../ui` | Screens, in plain Android views. `Screen.kt` is the base of all of them |
| `.../Settings.kt`, `Games.kt`, `Journal.kt` | Settings, installed apps, the log |
| `app/src/main/assets/presets/` | Mappings that ship with the app, one file per package name |
| `app/src/main/res/values`, `values-iw` | English and Hebrew |
| `tools/emulator.py` | Tests on an Android TV emulator with simulated gamepads |

## Build and test

JDK 17 and the Android SDK, with NDK 27.2.12479018. Set `JAVA_HOME` and `ANDROID_HOME`.

    ./check.sh                      # everything that needs no device: app logic, translations, the helper's core
    tools/emulator.py start         # an Android TV 14 emulator of its own
    tools/emulator.py setup         # builds and installs CouchPad and the test apps, and approves CouchPad
    tools/emulator.py test          # all tests, about 6 minutes
    tools/emulator.py test options  # only some
    tools/emulator.py stop

GitHub runs `check.sh` and a debug build on every push. The emulator tests run only on your computer.

What the emulator tests cover:

| Test | What goes wrong without it |
|---|---|
| launch | an app starts over when the virtual touchscreen appears; media keys are swallowed |
| again | gamepads stay unmapped when a game is started again quickly |
| processes | apps with screens in another process are never mapped |
| refused, removed | CouchPad crashes, or says nothing, when an app can't be opened |
| killed, independent, home | opened apps suffer when CouchPad or its helper ends; something is left running |
| options | joysticks, toggles, remote-style menus, one player, mapping off |
| private | another app reads the log, the mappings or the key, or opens a screen |
| memory | screens stay in memory |
| approval, unanswered | pressing Play leads to nothing, because Android's approval window was refused or never came |

Not covered, so try them by hand on a TV: a real controller, Android 11 (the NVIDIA Shield), and a real game. For the included
Drive Ahead! mapping: start it from CouchPad, accept its terms by moving the pointer, drive with the D-pad, the stick, L1/R1 and
L2/R2, pause with B, and play Local Two Player with two gamepads. For Drive Ahead! Sports: Versus with two gamepads and against the
computer, a goal in between, and the end of a match. For Stickman Dismounting: both lists, a pause, and a run to its end. For PinOut:
both flippers and a pause; its end screen and later stages haven't been seen with a gamepad yet.

## When something goes wrong

CouchPad keeps a short log by itself. It is private, so it takes adb to read it, with CouchPad open:

    adb shell dumpsys activity io.github.ronyeh2.couchpad | sed -n '/CouchPad log:/,$p'

It has every start, `opening <app>`, what the helper said (`ready`, `on`, `mode menu`, `mode play`, `off`, `gone`), `failed: <reason>`, where
the reason is the name of the text shown, and crashes.

| In the log | Meaning |
|---|---|
| `login with a new key` | No key was saved, or it was unusable. After the first start it should say `login with the key` |
| `failed: failed_off` | Network debugging is off |
| `failed: failed_refused` | The approval window was closed without Allow |
| `failed: failed_unseen` | Android never showed the window. Another device's request is waiting; turn Network debugging off and on |
| `failed: failed_helper` | The helper didn't start, with what it said |
| `error busy <gamepad>` | Another program holds the gamepad |

Look at what the helper does without the app: `adb shell <folder of base.apk>/lib/arm64/libcouchpad.so pads` lists the gamepads.

## Things that cost time to find out

- adbd keeps a closed service alive for about a second. Two helpers then compete for the gamepads, so the app tells the old one to
  stop and waits for it.
- Android 11 reads a saved RSA key back as a plain `RSAPrivateKey`, without its public exponent. Expecting the full type made a new key
  at every start there, so the approval never lasted. The log says which key a login used.
- CouchPad draws without the graphics chip: on a Shield, its driver keeps about 50 MB in every app that uses it. An emulator doesn't
  show that, so measure memory on a real TV: `adb shell dumpsys meminfo io.github.ronyeh2.couchpad`.
- A large ad can use up the Shield's 3 GB. Android then ends CouchPad's app, although it has a notification. The helper goes on alone
  until the game is left, and ends earlier only if the app was forced to stop or removed. `tools/emulator.py test lowmemory` covers it.
- Android shows one debugging approval at a time and silently skips the next (`adbd_auth: prompt currently pending, skipping`).
- A new touchscreen is a configuration change only on devices with the touchscreen feature. The emulator has it, the Shield doesn't.
- The Shield's switch for network debugging is its own setting, and survives restarts. `adb_enabled` reads 0 there.
- The Shield's menus don't translate "Network debugging", so the Hebrew texts keep it in English.
- In Hebrew, a line that starts with a Latin word needs a right-to-left mark, and names need isolates. `TranslationTest` checks both.
- `logcat` holds lines back when its output is a pipe, so the helper reads from logd itself.
- Unity games hang in the emulator with Vulkan. `tools/emulator.py` turns it off. Drive Ahead! Sports and PinOut stay blank with the computer's
  graphics; they need the emulator started with `-gpu swiftshader_indirect`.
- The approval window is mirrored in Hebrew: Allow is on the right.

## Adding a text

Put it into `values/strings.xml` and `values-iw/strings.xml`. `check.sh` fails when one is missing. Texts that are the same in
every language get `translatable="false"` and stay out of the Hebrew file.

## Adding an included mapping

Map the game on a TV, or write the file by hand with [profiles.md](profiles.md), and save it as
`app/src/main/assets/presets/<package>.conf`. `check.sh` reads it with the helper's own parser. Never add a game's files.

## Releasing

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Run `./check.sh` and all emulator tests.
3. `./gradlew assembleRelease`, then `zipalign -P 16 4` and `apksigner sign` with the release key. The key and its password are kept
   outside the repository by the owner. With another key, people would have to uninstall first and would lose their mappings.
4. Install over the previous version with `adb install -r`, and check that the games and the approval are still there.

## Ideas for later

- Swipes, and a second layout for a game.
- Saving mappings to a file, and sharing them.
- More included mappings.
- Running the emulator tests on GitHub.
