#pragma once
// Key codes from linux/input-event-codes.h, so the core also builds where that header doesn't exist.
#ifdef __linux__
#include <linux/input-event-codes.h>
#else
#define KEY_ESC 1
#define KEY_TAB 15
#define KEY_ENTER 28
#define KEY_SPACE 57
#define KEY_BACK 158
#endif
