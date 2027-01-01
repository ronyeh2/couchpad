#include "../keys.h"
#include "../mapper.h"
#include <stdio.h>
#include <string.h>

static int failed, checks;
#define CHECK(c)                                                                                                       \
  do {                                                                                                                 \
    checks++;                                                                                                          \
    if (!(c)) {                                                                                                        \
      failed++;                                                                                                        \
      printf("FAIL %s:%d %s\n", __func__, __LINE__, #c);                                                               \
    }                                                                                                                  \
  } while (0)

static struct {
  int down, x, y;
} F[MAX_FINGERS];
static int keys[16], nkeys, first_x, first_y;
static void finger(void *c, int f, int d, int x, int y) {
  (void)c;
  if (d && !F[f].down) {
    first_x = x;
    first_y = y;
  }
  F[f].down = d;
  if (d) {
    F[f].x = x;
    F[f].y = y;
  }
}
static void key(void *c, int k) {
  (void)c;
  keys[nkeys++ & 15] = k;
}
static int touching(int x, int y) {
  for (int i = 0; i < MAX_FINGERS; i++)
    if (F[i].down && F[i].x == x && F[i].y == y)
      return 1;
  return 0;
}
static int count(void) {
  int n = 0;
  for (int i = 0; i < MAX_FINGERS; i++)
    n += F[i].down;
  return n;
}

static Profile P;
static Mapper M;
static char err[200];
static const char *BASE =
    "app a.b\nspot 1 left 10 1\nspot 1 right 20 1\nspot 2 left 30 1\nspot 2 right 40 1\nspot 1 right 99 9 solo\nspot 1 "
    "hit 50 5\n"
    "bind LEFT spot left\nbind STICK_LEFT spot left\nbind RIGHT spot right\nbind A key SPACE\nbind Y spot hit\n"
    "pad 045e:028e:x1 Xbox pad\nbind A spot hit\nbind LEFT none\n";
static void start(const char *text) {
  memset(F, 0, sizeof F);
  nkeys = 0;
  int ok = profile_parse(&P, text, err, sizeof err);
  CHECK(ok);
  if (!ok)
    printf("  %s\n", err);
  mapper_init(&M, &P, (Sink){0, finger, key});
  mapper_attach(&M, 0, "one");
  mapper_attach(&M, 1, "two");
}

static void parses_everything(void) {
  start("# comment\napp com.x.y\nlog-tag Unity\npointer-speed 700\nback ESC\nspot 1 left 5 6 # note\nbind L1 spot "
        "left\nbind B none\nsolo-when-blue 7 8\n"
        "play-when \"a b: C\"\nmenu-when \"Quit # 1\" 1389 276 back-clicks\nlook-when \"over!\"\nmenu-when-color 1 2 3 "
        "4 5 6 7\nmenu-when-color 1 2 3 4 5\nplay-when-color 9 8 7 6 5\n");
  CHECK(!strcmp(P.app, "com.x.y"));
  CHECK(!strcmp(P.tag, "Unity"));
  CHECK(P.speed == 700);
  CHECK(P.back == KEY_ESC);
  CHECK(P.spots == 1 && P.spot[0].player == 0 && P.spot[0].x == 5 && P.spot[0].y == 6 && !P.spot[0].solo);
  CHECK(P.act[IN_L1].type == ACT_SPOT);
  CHECK(P.act[IN_B].type == ACT_NONE);
  CHECK(P.act[IN_X].type == ACT_UNSET);
  CHECK(P.solo_x == 7 && P.solo_y == 8);
  CHECK(P.logs == 3);
  CHECK(P.log[0].type == RULE_PLAY && P.log[0].x == -1);
  CHECK(!strcmp(P.log[1].text, "Quit # 1") && P.log[1].x == 1389 && P.log[1].back_clicks);
  CHECK(P.log[2].type == RULE_LOOK);
  CHECK(P.plays == 1 && P.play[0].b == 5);
  CHECK(P.colors == 2 && P.color[0].px == 6 && P.color[1].px == -1);
}
static void reports_bad_lines(void) {
  const char *bad[] = {"app x\nspot 1 left\n",
                       "app x\nspot 9 left 1 1\n",
                       "app x\nbind NOPE spot a\n",
                       "app x\nbind A key NOPE\n",
                       "app x\njump\n",
                       "app x\nspot 1 waytoolongspotname 1 1\n"};
  for (unsigned i = 0; i < sizeof bad / sizeof *bad; i++) {
    CHECK(!profile_parse(&P, bad[i], err, sizeof err));
    CHECK(strstr(err, "line 2"));
  }
  CHECK(!profile_parse(&P, "spot 1 left 1 1\n", err, sizeof err));
  CHECK(strstr(err, "app"));
}
static void first_pad_is_player_one(void) {
  start(BASE);
  mapper_input(&M, 1, IN_RIGHT, 1);
  mapper_input(&M, 0, IN_RIGHT, 1);
  CHECK(mapper_player(&M, 1) == 0);
  CHECK(mapper_player(&M, 0) == 1);
  CHECK(touching(20, 1));
  CHECK(touching(40, 1));
  CHECK(count() == 2);
  mapper_input(&M, 1, IN_RIGHT, 0);
  CHECK(!touching(20, 1));
  CHECK(touching(40, 1));
}
static void two_inputs_share_a_spot(void) {
  start(BASE);
  mapper_input(&M, 0, IN_LEFT, 1);
  mapper_input(&M, 0, IN_STICK_LEFT, 1);
  CHECK(count() == 1);
  mapper_input(&M, 0, IN_LEFT, 0);
  CHECK(touching(10, 1));
  mapper_input(&M, 0, IN_STICK_LEFT, 0);
  CHECK(count() == 0);
}
static void latest_direction_wins(void) {
  start(BASE);
  mapper_input(&M, 0, IN_LEFT, 1);
  mapper_input(&M, 0, IN_RIGHT, 1);
  CHECK(touching(20, 1) && count() == 1);
  mapper_input(&M, 0, IN_RIGHT, 0);
  CHECK(touching(10, 1) && count() == 1);
  mapper_input(&M, 0, IN_LEFT, 0);
  CHECK(count() == 0);
}
static void keys_are_sent_once(void) {
  start(BASE);
  mapper_input(&M, 0, IN_A, 1);
  mapper_input(&M, 0, IN_A, 1);
  mapper_input(&M, 0, IN_A, 0);
  CHECK(nkeys == 1 && keys[0] == KEY_SPACE);
}
static void pad_overrides_the_standard(void) {
  start(BASE);
  mapper_attach(&M, 0, "045e:028e:x1");
  mapper_input(&M, 0, IN_A, 1);
  CHECK(touching(50, 5));
  CHECK(nkeys == 0);
  mapper_input(&M, 0, IN_LEFT, 1);
  CHECK(count() == 1);
  mapper_input(&M, 0, IN_RIGHT, 1);
  CHECK(touching(20, 1));  // LEFT is off, RIGHT falls back
  mapper_input(&M, 1, IN_A, 1);
  CHECK(nkeys == 1);
}
static void unplugging_lifts_and_frees(void) {
  start(BASE);
  mapper_input(&M, 0, IN_LEFT, 1);
  mapper_input(&M, 1, IN_LEFT, 1);
  CHECK(count() == 2);
  mapper_detach(&M, 0);
  CHECK(count() == 1 && touching(30, 1));
  mapper_attach(&M, 2, "three");
  mapper_input(&M, 2, IN_LEFT, 1);
  CHECK(mapper_player(&M, 2) == 0);
  CHECK(touching(10, 1));
}
static void solo_layout(void) {
  start(BASE);
  mapper_solo(&M, 1);
  mapper_input(&M, 0, IN_RIGHT, 1);
  CHECK(touching(99, 9) && count() == 1);
  mapper_solo(&M, 0);
  CHECK(count() == 0 || touching(20, 1));
  mapper_input(&M, 0, IN_RIGHT, 0);
  CHECK(count() == 0);
  mapper_solo(&M, 1);
  mapper_input(&M, 0, IN_LEFT, 1);
  CHECK(touching(10, 1));
}
static void never_too_many_fingers(void) {
  char t[2000] = "app x\n";
  for (int i = 0; i < 12; i++) {
    char l[80];
    snprintf(l, sizeof l, "spot 1 s%d %d 7\nbind %s spot s%d\n", i, i, profile_input_name(i), i);
    strcat(t, l);
  }
  start(t);
  for (int i = 0; i < 12; i++)
    mapper_input(&M, 0, i, 1);
  CHECK(count() == MAX_FINGERS);
  mapper_release(&M, 0);
  CHECK(count() == 0);
  for (int i = 8; i < 12; i++)
    mapper_input(&M, 0, i, 1);
  CHECK(count() == 4);
}
static void reads_the_options(void) {
  start("app x\nstart play\nmenu remote\ndead-zone 30\nplayers one\npicture off\nbind L2 click\nstick 1 left 300 800 "
        "150\nstick 1 "
        "right 1600 800 "
        "120 solo\nspot 1 a 1 1\nbind A spot a toggle\nbind B spot a\n");
  CHECK(P.start_play && P.remote && P.together);
  CHECK(P.dead > .29f && P.dead < .31f);
  CHECK(P.sticks == 2 && P.stick[0].side == 0 && P.stick[0].radius == 150 && P.stick[1].side == 1 && P.stick[1].solo);
  CHECK(P.act[IN_A].toggle && !P.act[IN_B].toggle);
  start("app x\n");
  CHECK(!P.start_play && !P.remote && !P.together && P.dead > .17f && P.dead < .19f);
  const char *bad[] = {"app x\nstart now\n",          "app x\nmenu tv\n",          "app x\ndead-zone 90\n",
                       "app x\nplayers two\n",        "app x\nstick 1 up 1 1 1\n", "app x\nstick 1 left 1 1 0\n",
                       "app x\nbind A spot a twice\n"};
  for (unsigned i = 0; i < sizeof bad / sizeof *bad; i++)
    CHECK(!profile_parse(&P, bad[i], err, sizeof err));
}
static const char *STICKS = "app x\ndead-zone 20\nstick 1 left 300 800 100\nstick 2 left 1500 800 100\nstick 1 right "
                            "900 500 50\nspot 1 a 1 1\nbind A spot a\n";
static void joystick_follows_the_stick(void) {
  start(STICKS);
  CHECK(mapper_stick(&M, 0, 0, 1, 0));
  CHECK(touching(400, 800) && count() == 1);
  CHECK(mapper_stick(&M, 0, 0, 0, -.6f));  // half way between the dead zone and the edge
  CHECK(touching(300, 750) && count() == 1);
  CHECK(mapper_stick(&M, 0, 0, 1, 1));  // never past the edge
  CHECK(touching(371, 871) || touching(370, 870));
  CHECK(mapper_stick(&M, 0, 0, .1f, .1f));
  CHECK(count() == 0);
}
static void joystick_starts_in_its_centre(void) {
  start(STICKS);
  mapper_stick(&M, 0, 0, 1, 0);
  CHECK(first_x == 300 && first_y == 800);
}
static void each_player_has_a_joystick(void) {
  start(STICKS);
  mapper_stick(&M, 1, 0, 1, 0);
  mapper_stick(&M, 0, 0, -1, 0);
  CHECK(touching(400, 800) && touching(1400, 800) && count() == 2);
  mapper_input(&M, 1, IN_A, 1);
  mapper_stick(&M, 1, 1, 0, 1);
  CHECK(touching(900, 550) && count() == 4);
  mapper_release(&M, 1);
  CHECK(count() == 1 && touching(1400, 800));
  mapper_detach(&M, 0);
  CHECK(count() == 0);
}
static void a_stick_without_joystick_is_free(void) {
  start("app x\nstick 1 left 300 800 100\n");
  CHECK(!mapper_stick(&M, 0, 1, 1, 0));
  CHECK(count() == 0);
  start("app x\n");
  CHECK(!mapper_stick(&M, 0, 0, 1, 0));
  CHECK(mapper_player(&M, 0) == -1);
}
static void a_toggle_stays_until_pressed_again(void) {
  start("app x\nspot 1 a 5 5\nbind A spot a toggle\n");
  mapper_input(&M, 0, IN_A, 1);
  mapper_input(&M, 0, IN_A, 0);
  CHECK(touching(5, 5));
  mapper_input(&M, 0, IN_A, 1);
  CHECK(count() == 0);
  mapper_input(&M, 0, IN_A, 0);
  CHECK(count() == 0);
  mapper_input(&M, 0, IN_A, 1);
  mapper_input(&M, 0, IN_A, 0);
  mapper_release(&M, 0);
  CHECK(count() == 0);
  mapper_input(&M, 0, IN_A, 1);
  CHECK(touching(5, 5));
}
static void everyone_can_be_player_one(void) {
  start("app x\nplayers one\nspot 1 a 5 5\nspot 1 b 6 6\nspot 2 a 7 7\nbind A spot a\nbind B spot b\n");
  mapper_input(&M, 0, IN_A, 1);
  mapper_input(&M, 1, IN_B, 1);
  CHECK(touching(5, 5) && touching(6, 6) && count() == 2);
  mapper_input(&M, 1, IN_A, 1);
  mapper_input(&M, 0, IN_A, 0);
  CHECK(touching(5, 5));
}
static void tells_play_by_colour(void) {
  int misses = 0;
  CHECK(mapper_screen(-1, 1, 0, &misses) == 1);  // the colour of play
  for (int i = 0; i < 3; i++)
    CHECK(mapper_screen(-1, 0, 1, &misses) == -1);  // gone for a moment, as after a goal
  CHECK(mapper_screen(-1, 1, 1, &misses) == 1);
  for (int i = 0; i < 3; i++)
    CHECK(mapper_screen(-1, 0, 1, &misses) == -1);
  CHECK(mapper_screen(-1, 0, 1, &misses) == 0);  // gone for good
  CHECK(mapper_screen(-1, 0, 0, &misses) == 0);
  CHECK(mapper_screen(2, 0, 1, &misses) == 0);  // a menu that is known
  CHECK(mapper_screen(2, 1, 1, &misses) == 1);  // grass of a menu's colour, while the colour of play is there
}
static void knows_the_games_processes(void) {
  start("app a.b\nprocess other.name\naway com.home\naway my.app\n");
  CHECK(profile_runs(&P, "a.b"));
  CHECK(profile_runs(&P, "a.b:game"));
  CHECK(profile_runs(&P, "other.name"));
  CHECK(!profile_runs(&P, "a.bc"));
  CHECK(!profile_runs(&P, "com.home"));
  CHECK(!profile_runs(&P, ""));
}
static void knows_the_screens_outside_games(void) {
  start("app a.b\naway com.home\naway my.app\n");
  CHECK(profile_away(&P, "com.home"));
  CHECK(profile_away(&P, "my.app"));
  CHECK(!profile_away(&P, "a.b"));
  CHECK(!profile_away(&P, ""));
}
static void accepts_a_game_without_mapping(void) {
  start("app a.b\nmapping off\n");
  CHECK(!profile_parse(&P, "app a.b\nmapping maybe\n", err, sizeof err));
}
static void accepts_long_package_names(void) {
  char t[400], name[224];
  memset(name, 'a', 223);
  name[223] = 0;
  snprintf(t, sizeof t, "app %s\n", name);
  start(t);
  CHECK(profile_runs(&P, name));
}
static void missing_spots_are_ignored(void) {
  start("app x\nbind A spot ghost\nbind LEFT spot left\nspot 1 left 1 1\n");
  mapper_input(&M, 0, IN_A, 1);
  CHECK(count() == 0);
  mapper_input(&M, 1, IN_LEFT, 1);
  CHECK(count() == 0);
}

int main(int c, char **v) {
  parses_everything();
  reports_bad_lines();
  first_pad_is_player_one();
  two_inputs_share_a_spot();
  latest_direction_wins();
  keys_are_sent_once();
  pad_overrides_the_standard();
  unplugging_lifts_and_frees();
  solo_layout();
  never_too_many_fingers();
  missing_spots_are_ignored();
  reads_the_options();
  joystick_follows_the_stick();
  joystick_starts_in_its_centre();
  each_player_has_a_joystick();
  a_stick_without_joystick_is_free();
  a_toggle_stays_until_pressed_again();
  everyone_can_be_player_one();
  tells_play_by_colour();
  knows_the_games_processes();
  knows_the_screens_outside_games();
  accepts_a_game_without_mapping();
  accepts_long_package_names();
  for (int i = 1; i < c; i++) {  // the presets that ship with the app
    static char b[20000];
    FILE *f = fopen(v[i], "r");
    size_t n = f ? fread(b, 1, sizeof b - 1, f) : 0;
    b[n] = 0;
    if (f)
      fclose(f);
    int ok = n && profile_parse(&P, b, err, sizeof err);
    CHECK(ok);
    if (!ok)
      printf("  %s: %s\n", v[i], err);
  }
  printf("%d checks, %d failed\n", checks, failed);
  return failed != 0;
}
