#pragma once
// The touchscreen, mouse and keyboard the helper plays on.
#define SCREEN_W 1920
#define SCREEN_H 1080
#define FINGER_TAP 8
#define FINGER_SCROLL 9

int virtual_open(void);  // 1 when all three exist, which they may already
void virtual_close(void);
void virtual_lift(void);  // lets go of everything
void virtual_finger(int finger, int down, int x, int y);
int virtual_finger_down(int finger);
void virtual_key(int code, int down);
int virtual_key_down(int code);
void virtual_mouse(int dx, int dy);
void virtual_click(int down);
