#include "gamepad.h"
#include <ctype.h>
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <unistd.h>

Gamepad gamepads[MAX_PADS];
float gamepad_dead = .18f;
const struct forwarded forwarded[FORWARDED] = {
    {"HOME", KEY_HOMEPAGE},
    {"BUTTON_MODE", KEY_HOMEPAGE},
    {"VOLUME_UP", KEY_VOLUMEUP},
    {"VOLUME_DOWN", KEY_VOLUMEDOWN},
    {"VOLUME_MUTE", KEY_MUTE},
    {"MEDIA_PLAY_PAUSE", KEY_PLAYPAUSE},
    {"MEDIA_NEXT", KEY_NEXTSONG},
    {"MEDIA_PREVIOUS", KEY_PREVIOUSSONG},
    {"MEDIA_STOP", KEY_STOPCD},
    {"MEDIA_REWIND", KEY_REWIND},
    {"MEDIA_FAST_FORWARD", KEY_FASTFORWARD},
    {"MENU", KEY_MENU},
    {"POWER", KEY_POWER},
};
void gamepads_init(void) {
  for (int i = 0; i < MAX_PADS; i++)
    gamepads[i].fd = -1;
}
static int has(const unsigned char *bits, int n) { return bits[n / 8] >> (n % 8) & 1; }

static FILE *layout_file(const Gamepad *g, const struct input_id *id) {
  static const char *DIR_[] = {"/odm/usr/keylayout/", "/vendor/usr/keylayout/", "/system/usr/keylayout/"};
  char file[4][120], path[200], name[80];
  strcpy(name, g->name);
  for (char *c = name; *c; c++)
    if (!isalnum((unsigned char)*c) && *c != '-' && *c != '_')
      *c = '_';
  snprintf(file[0], sizeof file[0], "Vendor_%04x_Product_%04x_Version_%04x.kl", id->vendor, id->product, id->version);
  snprintf(file[1], sizeof file[1], "Vendor_%04x_Product_%04x.kl", id->vendor, id->product);
  snprintf(file[2], sizeof file[2], "%s.kl", name);
  strcpy(file[3], "Generic.kl");
  for (int i = 0; i < 4; i++)
    for (int d = 0; d < 3; d++) {
      snprintf(path, sizeof path, "%s%s", DIR_[d], file[i]);
      FILE *f = fopen(path, "re");
      if (f)
        return f;
    }
  return NULL;
}
static void read_layout(Gamepad *g, const struct input_id *id) {
  static const struct {
    const char *name;
    int button;
  } B[] = {{"BUTTON_A", IN_A},       {"BUTTON_B", IN_B},       {"BUTTON_X", IN_X},         {"BUTTON_Y", IN_Y},
           {"BUTTON_L1", IN_L1},     {"BUTTON_R1", IN_R1},     {"BUTTON_L2", IN_L2},       {"BUTTON_R2", IN_R2},
           {"BUTTON_THUMBL", IN_L3}, {"BUTTON_THUMBR", IN_R3}, {"BUTTON_START", IN_START}, {"BUTTON_SELECT", IN_SELECT},
           {"DPAD_UP", IN_UP},       {"DPAD_DOWN", IN_DOWN},   {"DPAD_LEFT", IN_LEFT},     {"DPAD_RIGHT", IN_RIGHT},
           {"BACK", BTN_GO_BACK}};
  static const struct {
    const char *name;
    int axis;
  } A[] = {{"X", AX_X},         {"Y", AX_Y},      {"Z", AX_Z},         {"RZ", AX_RZ},
           {"RX", AX_RX},       {"RY", AX_RY},    {"HAT_X", AX_HAT_X}, {"HAT_Y", AX_HAT_Y},
           {"LTRIGGER", AX_LT}, {"BRAKE", AX_LT}, {"RTRIGGER", AX_RT}, {"GAS", AX_RT}};
  memset(g->button, -1, sizeof g->button);
  memset(g->axis, -1, sizeof g->axis);
  FILE *f = layout_file(g, id);
  if (!f)
    return;
  char l[256], from[64], to[64];
  while (fgets(l, sizeof l, f)) {
    if (sscanf(l, " key %63s %63s", from, to) == 2 && isdigit((unsigned char)*from)) {
      long s = strtol(from, NULL, 0);
      for (unsigned i = 0; i < sizeof B / sizeof *B; i++)
        if (s <= KEY_MAX && !strcmp(to, B[i].name))
          g->button[s] = B[i].button;
      for (int i = 0; i < FORWARDED; i++)
        if (s <= KEY_MAX && !strcmp(to, forwarded[i].name))
          g->button[s] = BTN_PASSED + i;
    } else if (sscanf(l, " axis %63s %63s", from, to) == 2) {
      long s = strtol(from, NULL, 0);
      for (unsigned i = 0; i < sizeof A / sizeof *A; i++)
        if (s >= 0 && s <= ABS_MAX && !strcmp(to, A[i].name))
          g->axis[s] = A[i].axis;
    }
  }
  fclose(f);
}
static void
identify(Gamepad *g,
         const struct input_id *id) {  // the same pad gets the same id every time; equal pads differ by address or port
  char where[64] = "";
  if (ioctl(g->fd, EVIOCGUNIQ(sizeof where - 1), where) < 0 || !*where)
    if (ioctl(g->fd, EVIOCGPHYS(sizeof where - 1), where) < 0 || !*where)
      snprintf(where, sizeof where, "%.60s", g->name);
  snprintf(g->id, sizeof g->id, "%04x:%04x:%s", id->vendor, id->product, where);
  for (char *c = g->id; *c; c++)
    if (isspace((unsigned char)*c) || *c == '#' || *c == '"')
      *c = '_';
}
void gamepads_scan(void (*found)(int)) {
  DIR *d = opendir("/dev/input");
  if (!d)
    return;
  struct dirent *e;
  while ((e = readdir(d))) {
    if (strncmp(e->d_name, "event", 5))
      continue;
    char node[40];
    snprintf(node, sizeof node, "/dev/input/%.20s", e->d_name);
    int known = 0, slot = -1;
    for (int i = 0; i < MAX_PADS; i++) {
      if (gamepads[i].fd >= 0 && !strcmp(gamepads[i].node, node))
        known = 1;
      if (gamepads[i].fd < 0 && slot < 0)
        slot = i;
    }
    if (known || slot < 0)
      continue;
    int fd = open(node, O_RDONLY | O_NONBLOCK | O_CLOEXEC);
    if (fd < 0)
      continue;
    unsigned char keys[KEY_MAX / 8 + 1] = {0}, axes[ABS_MAX / 8 + 1] = {0};
    struct input_id id = {0};
    Gamepad *g = &gamepads[slot];
    ioctl(fd, EVIOCGBIT(EV_KEY, sizeof keys), keys);
    ioctl(fd, EVIOCGBIT(EV_ABS, sizeof axes), axes);
    ioctl(fd, EVIOCGID, &id);
    if (!has(keys, BTN_GAMEPAD) || !(has(axes, ABS_X) || has(axes, ABS_HAT0X))) {
      close(fd);
      continue;
    }
    memset(g, 0, sizeof *g);
    g->fd = fd;
    strcpy(g->node, node);
    ioctl(fd, EVIOCGNAME(sizeof g->name - 1), g->name);
    read_layout(g, &id);
    identify(g, &id);
    for (int a = 0; a <= ABS_MAX; a++)
      if (has(axes, a))
        ioctl(fd, EVIOCGABS(a), &g->range[a]);
      else
        g->axis[a] = -1;
    found(slot);
  }
  closedir(d);
}
int gamepad_grab(int pad, int on) {
  Gamepad *g = &gamepads[pad];
  if (g->fd < 0 || g->grabbed == on)
    return 1;
  if (ioctl(g->fd, EVIOCGRAB, on) < 0)
    return 0;
  g->grabbed = on;
  return 1;
}
void gamepad_close(int pad) {
  if (gamepads[pad].fd >= 0)
    close(gamepads[pad].fd);
  gamepads[pad].fd = -1;
}

static void set(int pad, int b, int down, void (*button)(int, int, int)) {
  if (b < 0 || gamepads[pad].pressed[b] == down)
    return;
  gamepads[pad].pressed[b] = down;
  button(pad, b, down);
}
int gamepad_read(int pad, void (*button)(int, int, int)) {
  Gamepad *g = &gamepads[pad];
  struct input_event e[32];
  ssize_t n = read(g->fd, e, sizeof e);
  if (n < 0 && (errno == EAGAIN || errno == EINTR))
    return 1;
  if (n <= 0)
    return 0;
  for (size_t i = 0; i < n / sizeof *e; i++) {
    if (e[i].type == EV_KEY && e[i].code <= KEY_MAX && e[i].value < 2)
      set(pad, g->button[e[i].code], e[i].value, button);
    if (e[i].type != EV_ABS || e[i].code > ABS_MAX || g->axis[e[i].code] < 0)
      continue;
    const struct input_absinfo *r = &g->range[e[i].code];
    int a = g->axis[e[i].code];
    float size = r->maximum - r->minimum;
    if (size <= 0)
      continue;
    float v = (e[i].value - r->minimum) / size;
    g->value[a] = v = a == AX_LT || a == AX_RT ? v : v * 2 - 1;
#define STICK(b, on) set(pad, b, v *(on) > (g->pressed[b] ? .3f : .45f), button)
    if (a == AX_X) {
      STICK(IN_STICK_LEFT, -1);
      STICK(IN_STICK_RIGHT, 1);
    } else if (a == AX_Y) {
      STICK(IN_STICK_UP, -1);
      STICK(IN_STICK_DOWN, 1);
    } else if (a == AX_HAT_X) {
      set(pad, IN_LEFT, v < -.5f, button);
      set(pad, IN_RIGHT, v > .5f, button);
    } else if (a == AX_HAT_Y) {
      set(pad, IN_UP, v < -.5f, button);
      set(pad, IN_DOWN, v > .5f, button);
    } else if (a == AX_LT)
      set(pad, IN_L2, v > .4f, button);
    else if (a == AX_RT)
      set(pad, IN_R2, v > .4f, button);
  }
  return 1;
}
static float dead(float v) { return v > -gamepad_dead && v < gamepad_dead ? 0 : v; }
void gamepad_stick(int pad, float *lx, float *ly, float *rx, float *ry, float *hx, float *hy) {
  Gamepad *g = &gamepads[pad];
  int z = 0;
  for (int a = 0; a <= ABS_MAX; a++)
    z |= g->axis[a] == AX_Z;  // most pads report the right stick as Z and RZ
  *lx = dead(g->value[AX_X]);
  *ly = dead(g->value[AX_Y]);
  *rx = dead(g->value[z ? AX_Z : AX_RX]);
  *ry = dead(g->value[z ? AX_RZ : AX_RY]);
  *hx = g->pressed[IN_RIGHT] - g->pressed[IN_LEFT];
  *hy = g->pressed[IN_DOWN] - g->pressed[IN_UP];
}
