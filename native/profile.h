#pragma once
// A game's profile: where its on-screen buttons are and what each gamepad button does.

#define MAX_PLAYERS 4
#define MAX_SPOTS 200
#define MAX_NAMES 64
#define MAX_STICKS 16
#define MAX_PADMAPS 32
#define MAX_PROCESSES 16
#define PROCESS_LEN 256
#define MAX_RULES 32
#define ID_LEN 96

enum input {
  IN_A,
  IN_B,
  IN_X,
  IN_Y,
  IN_L1,
  IN_R1,
  IN_L2,
  IN_R2,
  IN_L3,
  IN_R3,
  IN_START,
  IN_SELECT,
  IN_UP,
  IN_DOWN,
  IN_LEFT,
  IN_RIGHT,
  IN_STICK_UP,
  IN_STICK_DOWN,
  IN_STICK_LEFT,
  IN_STICK_RIGHT,
  INPUTS
};
enum action_type { ACT_UNSET, ACT_NONE, ACT_SPOT, ACT_KEY, ACT_CLICK };
typedef struct {
  enum action_type type;
  int arg, toggle;
} Action;  // arg: spot name index, or Linux key code
typedef struct {
  int player, name, solo, x, y;
} Spot;
typedef struct {
  int player, side, solo, x, y, radius;  // side: 0 left, 1 right
} Stick;
typedef struct {
  char id[ID_LEN];
  Action act[INPUTS];
} PadMap;
enum rule_type { RULE_PLAY, RULE_MENU, RULE_LOOK };
typedef struct {
  enum rule_type type;
  char text[96];
  int x, y, back_clicks;
} LogRule;
typedef struct {
  int x, y, r, g, b, px, py;
} ColorRule;
typedef struct {
  char app[PROCESS_LEN], tag[32];
  char process[MAX_PROCESSES][PROCESS_LEN];  // the game's processes that aren't named after it
  int processes;
  char away[MAX_PROCESSES][PROCESS_LEN];
  int aways;
  float speed;
  int back;
  int solo_x, solo_y;  // where the screen is blue in a one-player layout; 0 when unused
  char name[MAX_NAMES][16];
  int names;
  Spot spot[MAX_SPOTS];
  int spots;
  Stick stick[MAX_STICKS];
  int sticks;
  int start_play, remote, together;  // options: start with the buttons, D-pad as a remote in menus, one player
  int no_picture;                    // Select and Start together do nothing special
  float dead;                        // how far a stick moves before it counts
  Action act[INPUTS];
  PadMap pad[MAX_PADMAPS];
  int pads;
  LogRule log[MAX_RULES];
  int logs;
  ColorRule color[MAX_RULES];
  int colors;  // these mean a menu
  ColorRule play[MAX_RULES];
  int plays;  // these mean a round, for when the log no longer tells
} Profile;

int profile_parse(Profile *p, const char *text, char *err, int errlen);  // 1 when it is usable
int profile_runs(const Profile *p, const char *process);                 // is this one of the game's processes
int profile_away(const Profile *p, const char *process);                 // a screen that means the game has been left
int profile_input(const char *name);                                     // -1 when unknown
const char *profile_input_name(int input);
