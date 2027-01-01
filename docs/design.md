# CouchPad design

CouchPad is an Android TV app for playing touch-only games with gamepads. It holds a list of your games.
Starting a game from CouchPad maps the gamepads to that game's on-screen buttons, and only while that game is open.

## Why

Many Android games have no gamepad support, and a TV has no touchscreen. The mappers that exist are made for phones.
Of the ones checked in January 2027, none gave two gamepads separate players on Android 11, which is what the NVIDIA Shield runs.

## Goals

- Register any installed game, each with its own mapping.
- Several gamepads at once, one player each. The first pad to press a button is player 1.
- Any gamepad can have its own mapping for a game, which overrides the game's standard one.
- Mapping works only for a game started from CouchPad, and ends when you leave it. Every other app gets the gamepads untouched.
- Any app can be opened from CouchPad, also without mapping.
- No computer needed after the first setup, including after a restart.
- Drive Ahead! works out of the box.

## Non-goals

- Macros, turbo, aim help or anything else that plays for you.
- Changing, patching or bundling games.
- Swipes as buttons, and gyro. Possible later.

## Constraints

- Android 11 or newer, no root.
- Reading gamepads and creating a virtual touchscreen needs the rights of the adb shell user. An app does not have them.
- It must be usable with a gamepad or a TV remote, at 1920 x 1080.

## Approaches

How the helper gets its rights:

1. **The app connects to the device's own network debugging (chosen).** One approval on the TV, then it works by itself.
   Needs network debugging to stay on.
2. Shizuku. Well known, but it is a second app to install, and it has to be started again after each restart.
3. A script on a computer. Works today, but needs the computer after every restart.

An accessibility service was ruled out: it can hold only one touch at a time, so a second player would cut off the first.

## Parts

**Helper** (`native/`, C). Takes over the gamepads while the game is on screen and drives a virtual touchscreen, pointer and
keyboard. It reads its instructions from standard input and reports what happens on standard output. It exits when it is told to
or when the connection closes, so nothing is left running. Parsing and mapping are separate from device access, so they can be tested on a computer.

**Connection** (`adb/`, Kotlin). A small adb client that talks to `127.0.0.1:5555` and keeps its key in the app's private storage.

**Session** (`session/`, Kotlin). A foreground service that starts the helper, starts the game, and ends when the game closes or has
been off screen for 20 seconds. The pause covers ads and sign-in windows. A new session waits for the previous helper to end, because
two would compete for the gamepads.

**Profiles** (`profile/`, Kotlin). One file per game: where each player's buttons are, which pad button does what, and per-pad overrides.
Drive Ahead! and Drive Ahead! Sports ship with the app. The first follows the game's own log to tell menus from play. The second has
no dependable log, so the helper looks at the screen every second and a half for the pause button.

**Screens** (`ui/`, Kotlin, plain Android views):

- Games: a tile per game, and Add game.
- Game: Play, Edit buttons, Pads, Remove.
- Edit buttons: a picture of the game. Pick a player and a button name, move a marker onto the on-screen button, then press the pad button for it.
- Pads: connected and remembered pads. Each uses the standard mapping or its own.
- Setup: shown until the connection is approved.
- Options for a game, and Settings for CouchPad.

**Journal** (`Journal.kt`). A short record of starts, sessions, failures and crashes, for finding out later what went wrong.

## Behaviour

- Play mode: pad buttons press the mapped spots and keys. Left and right, and up and down, are pairs where the latest press wins.
- Pointer mode, for menus: D-pad and sticks move the pointer, A clicks, B goes back, the shoulder buttons scroll.
- Games with rules switch by themselves. For other games L3+R3 switches.
- Select+Start, held for a second, takes the picture used for editing. Games with a ready mapping have it off.
- Home, volume and media keys on a gamepad always reach Android.
- A game is recognised by its processes: the ones named after the app, and the ones its screens are declared to run in.
- The virtual touchscreen exists before the game opens, and goes away once the home screen or CouchPad is up. On devices with a
  touchscreen feature its coming and going is a configuration change, which makes some apps start over.
- Without network debugging, or with the mapping turned off, CouchPad only opens the game.
- Opened apps are independent: each has its own task, Android's zygote is its parent, and it stays when CouchPad ends. Back from an
  app leads to CouchPad's page for it, because that is where it was opened. Only the helper belongs to CouchPad.
- Android shows one approval window at a time. When CouchPad's screen is still uncovered 4 seconds after asking, the window isn't
  coming, and CouchPad says so.
- A mapped joystick puts a finger down in its centre and moves it with the stick. The D-pad moves it too, unless it is mapped.

## Safety

- Network debugging lets approved devices control the TV. CouchPad only connects to the TV itself. The setup screen says what turning it on means.
- The key never leaves the app's private storage. Backups are off. It signs login tokens only, and isn't replaced while it can't be read.
- No other app can open CouchPad's screens, apart from the first one, or read its files. The button editor opens over a game through
  a name that needs `android.permission.DUMP`, which the adb shell user has.
- The journal stays in private storage, is at most 128 KB, goes after two weeks without use, and leaves out gamepad addresses.
- CouchPad has internet permission only because Android requires it for the local connection. It contacts nothing else.

## Left to the builder

Look of the screens, file format details, and names inside the code.
