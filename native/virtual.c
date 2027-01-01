#include "virtual.h"
#include "gamepad.h"
#include <errno.h>
#include <fcntl.h>
#include <linux/input.h>
#include <linux/uinput.h>
#include <stdio.h>
#include <string.h>
#include <sys/ioctl.h>
#include <unistd.h>

#define FINGERS 10
static int touch = -1, mouse = -1, keyboard = -1, down[FINGERS], fingers, tracking;
static unsigned char pressed[KEY_MAX + 1];

static void emit(int fd, int type, int code, int value) {
  struct input_event e = {.type = type, .code = code, .value = value};
  if (fd >= 0)
    (void)!write(fd, &e, sizeof e);
}
static void sync_(int fd) { emit(fd, EV_SYN, SYN_REPORT, 0); }

static int create(const char *name, int product, int (*setup)(int)) {
  int fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK | O_CLOEXEC);
  if (fd < 0)
    return -1;
  struct uinput_setup s = {.id = {.bustype = BUS_VIRTUAL, .vendor = 0x6370, .product = product}};
  snprintf(s.name, sizeof s.name, "CouchPad %s", name);
  if (ioctl(fd, UI_SET_EVBIT, EV_KEY) < 0 || !setup(fd) || ioctl(fd, UI_DEV_SETUP, &s) < 0 ||
      ioctl(fd, UI_DEV_CREATE) < 0) {
    close(fd);
    return -1;
  }
  return fd;
}
static int setup_touch(int fd) {
  const int axis[][2] = {{ABS_MT_SLOT, FINGERS - 1},
                         {ABS_MT_TRACKING_ID, 65535},
                         {ABS_MT_POSITION_X, SCREEN_W - 1},
                         {ABS_MT_POSITION_Y, SCREEN_H - 1}};
  int ok = ioctl(fd, UI_SET_EVBIT, EV_ABS) >= 0 && ioctl(fd, UI_SET_KEYBIT, BTN_TOUCH) >= 0 &&
           ioctl(fd, UI_SET_PROPBIT, INPUT_PROP_DIRECT) >= 0;
  for (int i = 0; i < 4 && ok; i++) {
    struct uinput_abs_setup a = {.code = axis[i][0], .absinfo = {.maximum = axis[i][1]}};
    ok = ioctl(fd, UI_SET_ABSBIT, axis[i][0]) >= 0 && ioctl(fd, UI_ABS_SETUP, &a) >= 0;
  }
  return ok;
}
static int setup_mouse(int fd) {
  return ioctl(fd, UI_SET_EVBIT, EV_REL) >= 0 && ioctl(fd, UI_SET_RELBIT, REL_X) >= 0 &&
         ioctl(fd, UI_SET_RELBIT, REL_Y) >= 0 && ioctl(fd, UI_SET_KEYBIT, BTN_LEFT) >= 0 &&
         ioctl(fd, UI_SET_KEYBIT, BTN_RIGHT) >= 0;
}
static int setup_keyboard(int fd) {
  const int k[] = {KEY_ESC, KEY_SPACE, KEY_ENTER, KEY_BACK, KEY_TAB, KEY_UP, KEY_DOWN, KEY_LEFT, KEY_RIGHT, KEY_SELECT};
  for (int i = 0; i < FORWARDED; i++)
    if (ioctl(fd, UI_SET_KEYBIT, forwarded[i].code) < 0)
      return 0;
  for (unsigned i = 0; i < sizeof k / sizeof *k; i++)
    if (ioctl(fd, UI_SET_KEYBIT, k[i]) < 0)
      return 0;
  return 1;
}

static void destroy(int *fd) {
  if (*fd >= 0) {
    ioctl(*fd, UI_DEV_DESTROY);
    close(*fd);
  }
  *fd = -1;
}
int virtual_open(void) {
  if (touch >= 0)
    return 1;
  memset(down, 0, sizeof down);
  memset(pressed, 0, sizeof pressed);
  fingers = 0;
  touch = create("touchscreen", 1, setup_touch);
  mouse = create("pointer", 2, setup_mouse);
  keyboard = create("keyboard", 3, setup_keyboard);
  if (touch >= 0 && mouse >= 0 && keyboard >= 0)
    return 1;
  int e = errno;
  virtual_close();
  errno = e;
  return 0;
}
void virtual_close(void) {
  destroy(&touch);
  destroy(&mouse);
  destroy(&keyboard);
}

int virtual_finger_down(int f) { return down[f]; }
void virtual_finger(int f, int on, int x, int y) {
  if (!on && !down[f])
    return;
  x = x < 0 ? 0 : x >= SCREEN_W ? SCREEN_W - 1 : x;  // a joystick near the edge can reach past it
  y = y < 0 ? 0 : y >= SCREEN_H ? SCREEN_H - 1 : y;
  emit(touch, EV_ABS, ABS_MT_SLOT, f);
  if (on) {
    if (!down[f]) {
      emit(touch, EV_ABS, ABS_MT_TRACKING_ID, tracking = (tracking + 1) & 0xffff);
      down[f] = 1;
      if (!fingers++)
        emit(touch, EV_KEY, BTN_TOUCH, 1);
    }
    emit(touch, EV_ABS, ABS_MT_POSITION_X, x);
    emit(touch, EV_ABS, ABS_MT_POSITION_Y, y);
  } else {
    emit(touch, EV_ABS, ABS_MT_TRACKING_ID, -1);
    down[f] = 0;
    if (!--fingers)
      emit(touch, EV_KEY, BTN_TOUCH, 0);
  }
  sync_(touch);
}
int virtual_key_down(int code) { return pressed[code]; }
void virtual_key(int code, int on) {
  pressed[code] = on;
  emit(keyboard, EV_KEY, code, on);
  sync_(keyboard);
}
void virtual_mouse(int dx, int dy) {
  if (dx)
    emit(mouse, EV_REL, REL_X, dx);
  if (dy)
    emit(mouse, EV_REL, REL_Y, dy);
  if (dx || dy)
    sync_(mouse);
}
void virtual_click(int on) {
  pressed[BTN_LEFT] = on;
  emit(mouse, EV_KEY, BTN_LEFT, on);
  sync_(mouse);
}
void virtual_lift(void) {
  for (int f = 0; f < FINGERS; f++)
    virtual_finger(f, 0, 0, 0);
  if (pressed[BTN_LEFT])
    virtual_click(0);
  for (int k = 0; k <= KEY_MAX; k++)
    if (pressed[k])
      virtual_key(k, 0);
}
