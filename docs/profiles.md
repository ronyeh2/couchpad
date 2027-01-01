# Profiles

A profile is a text file with one instruction per line. CouchPad writes one for every game you add. Profiles that ship with
the app are in `app/src/main/assets/presets/`, named after the game's package. To add one, put a file there and run `./check.sh`.

Positions are on a 1920 x 1080 screen, whatever the real size is. `#` starts a comment.

    app <package>                      log-tag <tag>            pointer-speed <n>     back <KEY>
    mapping off                        CouchPad opens the game and leaves the gamepads to it
    spot <player> <name> <x> <y> [solo]
    stick <player> left|right <x> <y> <radius> [solo]
    bind <INPUT> spot <name> [toggle] | key <KEY> | click | none
    pad <id> <name...>                 following bind lines apply to this gamepad only
    start menu|play                    menu pointer|remote      dead-zone <1-60>      players each|one
    picture hold|off
    solo-when-blue <x> <y>
    play-when|menu-when|look-when "<text>" [x y] [back-clicks]
    menu-when-color <x> <y> <r> <g> <b> [x y]
    play-when-color <x> <y> <r> <g> <b>   for when the log no longer tells which screen is up

## Buttons

`INPUT` is one of A B X Y L1 R1 L2 R2 L3 R3 START SELECT UP DOWN LEFT RIGHT STICK_UP STICK_DOWN STICK_LEFT STICK_RIGHT.
`KEY` is one of ESC SPACE ENTER BACK TAB.

- `spot` says where a player's on-screen button is. Players are 1 to 4. Names are up to 15 characters.
- `bind` says what a gamepad button does: hold a spot, send a key, click at the pointer, or nothing. Held, `click` drags. With `toggle`, the spot stays pressed until the
  button is pressed again.
- `stick` is an on-screen joystick for one of the gamepad's sticks: its centre, and how far it moves.
- `left` and `right` are a pair, and so are `up` and `down`: the latest press wins.
- `bind` lines after a `pad` line are for that gamepad only. Everything else stays as in the standard mapping.
- `back` is the key B sends in menus. It is BACK unless you change it.

A profile holds up to 200 spots, 16 joysticks and 32 gamepads. When CouchPad starts the helper, it adds `process` lines, for the game's processes
that aren't named after it, and `away` lines, for the screens that mean the game has been left.

## Options

The first value is used when the line isn't there.

- `start menu` or `play`: whether the game opens with the pointer or the buttons. Only for games without `play-when` lines.
- `menu pointer` or `remote`: whether the D-pad moves the pointer in menus, or sends arrows, with A as OK.
- `dead-zone 18`: how far a stick moves before it counts, in percent.
- `players each` or `one`: whether every gamepad is another player.
- `pointer-speed 900`: in pixels a second.
- `picture hold` or `off`: whether Select and Start, held for a second, take a picture for editing. Off is the first value for games
  whose mapping comes with CouchPad.

## Telling menus from play

Without these lines, pressing both sticks in switches between the pointer and the mapped buttons.

- `log-tag` names the tag the game writes its log with. Unity games use `Unity`.
- `play-when` and `menu-when` react to a text in the game's log. The first line that matches wins. Numbers say where the pointer
  starts. With `back-clicks`, B clicks there instead of sending a key.
- `menu-when-color` and `play-when-color` react to a colour on the screen. They are checked right after a button or a log line
  that could have changed the screen.
- With `play-when-color` and no lines for the log, the colours are checked all the time, about every second and a half. Choose
  something that is on the screen during the whole round, such as the pause button.
- `look-when` only checks the colours.
- `solo-when-blue` is for games with another layout for one player: where that place is blue, spots marked `solo` are used.
