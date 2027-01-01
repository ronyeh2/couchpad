# CouchPad

Play touch-only Android games on your TV with gamepads, one for each player.

![The games in CouchPad](docs/images/games.png)

CouchPad holds a list of your games. Start a game from it, and your gamepads press that game's on-screen buttons. When you leave
the game, the gamepads go back to normal. Games are never changed, and every other app is left alone.

- **Several gamepads.** The first one to press a button is player 1, the next is player 2, up to four.
- **Each game has its own mapping**, and each gamepad can have its own buttons for a game.
- **Map a game from the couch.** Take a picture of the game, move the marker onto a button, press the gamepad button for it.
- **On-screen joysticks** for either stick, and buttons that stay pressed until you press them again.
- **Menus too.** Outside play, the sticks move a pointer and A clicks.
- **Any app.** Apps with their own gamepad support can be opened from CouchPad too, with the mapping off.
- **English and Hebrew**, following the TV or your own choice.
- **No root**, and no computer.

Drive Ahead!, Drive Ahead! Sports, PinOut and Stickman Dismounting come ready to play. They switch between their menus and play by
themselves. So does Stickman Party: the left stick walks, the right stick shows the pointer, and with L2 held it drags the board.

## What you need

- An Android TV device with Android 11 or newer. CouchPad was made for the NVIDIA Shield.
- Network debugging turned on, in Developer options. CouchPad explains this the first time you open it.

Network debugging lets computers on your network ask to control the TV. Each one has to be allowed on the TV's screen, so only
allow the ones you know. CouchPad connects to the TV it runs on and to nothing else.

## Map a game

1. Choose **Add game** and pick the game.
2. Choose **Play**. Go to where the game's buttons are on the screen, then hold **Select** and **Start** for a second.
3. The picture opens. Move the marker onto a button, press **A**, then press the gamepad button for it. For an on-screen
   joystick, move the stick instead. **L1** and **R1** change the player.
4. Press **B**, and play. In games you mapped yourself, press both sticks in to switch between the pointer and your buttons.

![Placing buttons on a picture](docs/images/editor.png)

## Controls

| | While playing | In menus |
|---|---|---|
| D-pad, left stick | your mapping | move the pointer |
| Right stick | shows the pointer | move the pointer |
| A | your mapping, or click while the pointer shows | click, hold to drag |
| B | your mapping | back |
| L1 R1, L2 R2 | your mapping | scroll sideways, scroll up and down |
| Both sticks pressed in | switch to the pointer | switch to your mapping |
| Select + Start, held for a second | take a picture for editing; off for ready-made games | the same |
| Home, volume, media keys | as usual | as usual |

## Options

**Options** on a game's page:

| Option | Choices |
|---|---|
| When the game opens, start with | the pointer, or your buttons |
| Pointer speed | slow, normal, fast, very fast |
| The D-pad in menus | moves the pointer, or works like a TV remote |
| B in menus | Back, or the Esc key |
| How far a stick moves before it counts | a little, normal, a lot for worn sticks |
| Gamepads | each is another player, or all are player 1 |

You can also copy the buttons of another game there, or start over. In **What each button does**, a button can stay pressed until
it is pressed again.

**Settings** on the first screen: whether choosing a game opens its page or starts it at once (then hold the button for its page),
the order and size of the games, the colour, the language, and whether the shortcuts are shown when a game opens.

## When mapping isn't possible

Mapping needs network debugging. When it is off or not allowed, CouchPad says so and offers to open the game without mapping.

If CouchPad says that Android isn't showing its approval window, another device's request is still waiting for an answer, and
Android asks about one at a time. Turn Network debugging off and on again in Developer options, or restart the TV.

**Gamepad mapping** on a game's page turns the mapping off for that game, and the game gets the gamepads itself. Apps that tell
Android they support gamepads start with it off.

## Limits

- Swipes can't be mapped yet.
- Some games have rules against tools that change how they are controlled. Check before you play online.

## Build

You need JDK 17 and the Android SDK.

    ./check.sh                   # all tests that don't need a device
    ./gradlew installDebug       # build and install on a connected device

[docs/handoff.md](docs/handoff.md) is the place to start for working on CouchPad: how to test, release and debug it.
How it works is in [docs/design.md](docs/design.md), and the profile format is in [docs/profiles.md](docs/profiles.md).

## License

[MIT](LICENSE)
