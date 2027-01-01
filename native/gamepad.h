#pragma once
#include "mapper.h"
#include <linux/input.h>
// Finds gamepads and reads them the way Android would, using Android's own key layout files.

enum { AX_X, AX_Y, AX_Z, AX_RZ, AX_RX, AX_RY, AX_HAT_X, AX_HAT_Y, AX_LT, AX_RT, AXES };
#define FORWARDED 13  // keys that always reach Android, such as volume
extern const struct forwarded {
  const char *name;
  int code;
} forwarded[FORWARDED];
enum { BTN_GO_BACK = INPUTS, BTN_PASSED, PAD_BUTTONS = BTN_PASSED + FORWARDED };  // besides the mappable ones

typedef struct {
  int fd, grabbed;
  char node[40], name[80], id[ID_LEN];
  short button[KEY_MAX + 1];
  signed char axis[ABS_MAX + 1];
  struct input_absinfo range[ABS_MAX + 1];
  float value[AXES];
  unsigned char pressed[PAD_BUTTONS];
} Gamepad;

extern Gamepad gamepads[MAX_PADS];
extern float gamepad_dead;  // how far a stick moves before it counts
void gamepads_init(void);
void gamepads_scan(void (*found)(int pad));
int gamepad_grab(int pad, int on);  // 1 when it worked
void gamepad_close(int pad);
int gamepad_read(int pad, void (*button)(int pad, int button, int down));  // 0 when it was unplugged
void gamepad_stick(int pad, float *lx, float *ly, float *rx, float *ry, float *hx, float *hy);
