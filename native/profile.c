#include "profile.h"
#include "keys.h"
#include <ctype.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static const char *INPUT[INPUTS] = {"A",    "B",     "X",        "Y",          "L1",         "R1",         "L2",
                                    "R2",   "L3",    "R3",       "START",      "SELECT",     "UP",         "DOWN",
                                    "LEFT", "RIGHT", "STICK_UP", "STICK_DOWN", "STICK_LEFT", "STICK_RIGHT"};
static const struct {
  const char *name;
  int code;
} KEY[] = {{"ESC", KEY_ESC}, {"SPACE", KEY_SPACE}, {"ENTER", KEY_ENTER}, {"BACK", KEY_BACK}, {"TAB", KEY_TAB}};

int profile_input(const char *n) {
  for (int i = 0; i < INPUTS; i++)
    if (!strcmp(n, INPUT[i]))
      return i;
  return -1;
}
const char *profile_input_name(int i) { return i >= 0 && i < INPUTS ? INPUT[i] : "?"; }
static int key_code(const char *n) {
  for (unsigned i = 0; i < sizeof KEY / sizeof *KEY; i++)
    if (!strcmp(n, KEY[i].name))
      return KEY[i].code;
  return 0;
}

static int listed(const char (*names)[PROCESS_LEN], int n, const char *process) {
  for (int i = 0; i < n; i++)
    if (!strcmp(names[i], process))
      return 1;
  return 0;
}
int profile_runs(const Profile *p, const char *process) {
  size_t n = strlen(p->app);
  if (!strncmp(process, p->app, n) && (!process[n] || process[n] == ':'))
    return 1;
  return listed(p->process, p->processes, process);
}
int profile_away(const Profile *p, const char *process) { return listed(p->away, p->aways, process); }

static int name_index(Profile *p, const char *n) {
  for (int i = 0; i < p->names; i++)
    if (!strcmp(p->name[i], n))
      return i;
  if (!*n || strlen(n) >= sizeof p->name[0] || p->names == MAX_NAMES)
    return -1;
  strcpy(p->name[p->names], n);
  return p->names++;
}

// Splits a line into words. A word in double quotes may contain spaces; # starts a comment outside quotes.
static int words(char *s, char *w[], int max) {
  int n = 0;
  while (*s) {
    while (isspace((unsigned char)*s))
      s++;
    if (!*s || *s == '#')
      break;
    if (n == max)
      return -1;
    if (*s == '"') {
      w[n++] = ++s;
      while (*s && *s != '"')
        s++;
      if (!*s)
        return -1;
      *s++ = 0;
    } else {
      w[n++] = s;
      while (*s && !isspace((unsigned char)*s))
        s++;
      if (*s)
        *s++ = 0;
    }
  }
  return n;
}
static int number(const char *s, int *v) {
  char *e;
  long x = strtol(s, &e, 10);
  if (e == s || *e || x < 0 || x > 9999)
    return 0;
  *v = (int)x;
  return 1;
}
static int numbers(char *w[], int n, int *v[]) {
  for (int i = 0; i < n; i++)
    if (!number(w[i], v[i]))
      return 0;
  return 1;
}
static int either(const char *s, const char *no, const char *yes, int *v) {
  *v = !strcmp(s, yes);
  return *v || !strcmp(s, no);
}
static int copy(char *to, size_t size, const char *from) {
  if (!*from || strlen(from) >= size)
    return 0;
  strcpy(to, from);
  return 1;
}

static int line(Profile *p, char *w[], int n, PadMap **pad) {
  const char *c = w[0];
  if (!strcmp(c, "app"))
    return n == 2 && copy(p->app, sizeof p->app, w[1]);
  if (!strcmp(c, "process"))
    return n == 2 && p->processes < MAX_PROCESSES && copy(p->process[p->processes++], PROCESS_LEN, w[1]);
  if (!strcmp(c, "away"))
    return n == 2 && p->aways < MAX_PROCESSES && copy(p->away[p->aways++], PROCESS_LEN, w[1]);
  if (!strcmp(c, "mapping"))  // for the app, which then doesn't start the helper
    return n == 2 && (!strcmp(w[1], "on") || !strcmp(w[1], "off"));
  if (!strcmp(c, "log-tag"))
    return n == 2 && copy(p->tag, sizeof p->tag, w[1]);
  if (!strcmp(c, "pointer-speed")) {
    int v;
    if (n != 2 || !number(w[1], &v) || !v)
      return 0;
    p->speed = v;
    return 1;
  }
  if (!strcmp(c, "back"))
    return n == 2 && (p->back = key_code(w[1])) != 0;
  if (!strcmp(c, "solo-when-blue"))
    return n == 3 && numbers(w + 1, 2, (int *[]){&p->solo_x, &p->solo_y});
  if (!strcmp(c, "spot")) {
    if ((n != 5 && n != 6) || p->spots == MAX_SPOTS || (n == 6 && strcmp(w[5], "solo")))
      return 0;
    Spot s = {.solo = n == 6};
    if (!number(w[1], &s.player) || s.player < 1 || s.player > MAX_PLAYERS || !numbers(w + 3, 2, (int *[]){&s.x, &s.y}))
      return 0;
    s.player--;
    s.name = name_index(p, w[2]);
    if (s.name < 0)
      return 0;
    p->spot[p->spots++] = s;
    return 1;
  }
  if (!strcmp(c, "pad")) {
    if (n < 2 || p->pads == MAX_PADMAPS)
      return 0;
    *pad = &p->pad[p->pads];
    if (!copy((*pad)->id, ID_LEN, w[1]))
      return 0;
    p->pads++;
    return 1;
  }
  if (!strcmp(c, "bind")) {
    int i = n > 2 ? profile_input(w[1]) : -1;
    if (i < 0)
      return 0;
    Action a = {.type = ACT_UNSET};
    if (n == 3 && !strcmp(w[2], "none"))
      a.type = ACT_NONE;
    else if (n == 3 && !strcmp(w[2], "click"))
      a.type = ACT_CLICK;
    else if ((n == 4 || (n == 5 && !strcmp(w[4], "toggle"))) && !strcmp(w[2], "spot") &&
             (a.arg = name_index(p, w[3])) >= 0) {
      a.type = ACT_SPOT;
      a.toggle = n == 5;
    } else if (n == 4 && !strcmp(w[2], "key") && (a.arg = key_code(w[3])))
      a.type = ACT_KEY;
    else
      return 0;
    (*pad ? (*pad)->act : p->act)[i] = a;
    return 1;
  }
  if (!strcmp(c, "stick")) {
    if ((n != 6 && n != 7) || p->sticks == MAX_STICKS || (n == 7 && strcmp(w[6], "solo")))
      return 0;
    Stick s = {.solo = n == 7, .side = !strcmp(w[2], "right")};
    if ((!s.side && strcmp(w[2], "left")) || !number(w[1], &s.player) || s.player < 1 || s.player > MAX_PLAYERS ||
        !numbers(w + 3, 3, (int *[]){&s.x, &s.y, &s.radius}) || !s.radius)
      return 0;
    s.player--;
    p->stick[p->sticks++] = s;
    return 1;
  }
  if (!strcmp(c, "start"))
    return n == 2 && either(w[1], "menu", "play", &p->start_play);
  if (!strcmp(c, "menu"))
    return n == 2 && either(w[1], "pointer", "remote", &p->remote);
  if (!strcmp(c, "picture"))
    return n == 2 && either(w[1], "hold", "off", &p->no_picture);
  if (!strcmp(c, "players"))
    return n == 2 && either(w[1], "each", "one", &p->together);
  if (!strcmp(c, "dead-zone")) {
    int v;
    if (n != 2 || !number(w[1], &v) || v < 1 || v > 60)
      return 0;
    p->dead = v / 100.f;
    return 1;
  }
  int t = !strcmp(c, "play-when")   ? RULE_PLAY
          : !strcmp(c, "menu-when") ? RULE_MENU
          : !strcmp(c, "look-when") ? RULE_LOOK
                                    : -1;
  if (t >= 0) {
    if (n < 2 || p->logs == MAX_RULES)
      return 0;
    LogRule r = {.type = t, .x = -1, .y = -1};
    if (!copy(r.text, sizeof r.text, w[1]))
      return 0;
    if (n > 2 && !strcmp(w[n - 1], "back-clicks")) {
      r.back_clicks = 1;
      n--;
    }
    if (n != 2 && (n != 4 || !numbers(w + 2, 2, (int *[]){&r.x, &r.y})))
      return 0;
    p->log[p->logs++] = r;
    return 1;
  }
  if (!strcmp(c, "play-when-color")) {
    if (n != 6 || p->plays == MAX_RULES)
      return 0;
    ColorRule r = {.px = -1, .py = -1};
    if (!numbers(w + 1, 5, (int *[]){&r.x, &r.y, &r.r, &r.g, &r.b}))
      return 0;
    p->play[p->plays++] = r;
    return 1;
  }
  if (!strcmp(c, "menu-when-color")) {
    if ((n != 6 && n != 8) || p->colors == MAX_RULES)
      return 0;
    ColorRule r = {.px = -1, .py = -1};
    if (!numbers(w + 1, n - 1, (int *[]){&r.x, &r.y, &r.r, &r.g, &r.b, &r.px, &r.py}))
      return 0;
    p->color[p->colors++] = r;
    return 1;
  }
  return 0;
}

int profile_parse(Profile *p, const char *text, char *err, int errlen) {
  memset(p, 0, sizeof *p);
  p->speed = 900;
  p->dead = .18f;
  p->back = KEY_BACK;
  PadMap *pad = NULL;
  int no = 0;
  while (*text) {
    char l[512], show[80], *w[32];
    size_t len = strcspn(text, "\n");
    no++;
    if (len >= sizeof l) {
      snprintf(err, errlen, "line %d is too long", no);
      return 0;
    }
    memcpy(l, text, len);
    l[len] = 0;
    if (len && l[len - 1] == '\r')
      l[len - 1] = 0;
    text += len + (text[len] == '\n');
    snprintf(show, sizeof show, "%.79s", l);
    int n = words(l, w, 32);
    if (n == 0)
      continue;
    if (n < 0 || !line(p, w, n, &pad)) {
      snprintf(err, errlen, "line %d not understood: %s", no, show);
      return 0;
    }
  }
  if (!p->app[0]) {
    snprintf(err, errlen, "no app line");
    return 0;
  }
  return 1;
}
