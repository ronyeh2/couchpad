// CouchPad's helper. Runs with the adb shell user's rights, started and controlled by the app.
//   libcouchpad.so pads      lists the gamepads
//   libcouchpad.so session   reads a profile from standard input up to a line "end", then maps the gamepads while
//                            that game is on screen. Ends at any further input, when its input closes, or when the
//                            game has been left.
#include "gamepad.h"
#include "mapper.h"
#include "virtual.h"
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <pthread.h>
#include <signal.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <time.h>
#include <unistd.h>

#define APP "io.github.ronyeh2.couchpad"
#define AWAY_MS 20000  // long enough for an ad or a sign-in window
#define START_MS 60000
#define LOOK_MS 1500  // between looks at a game that is only told by its colours
#define GRAB_MS 3000  // a helper that is just ending may still have the gamepads

static long now(void) {
  struct timespec t;
  clock_gettime(CLOCK_MONOTONIC, &t);
  return t.tv_sec * 1000L + t.tv_nsec / 1000000;
}
static volatile sig_atomic_t quit;
static void on_signal(int s) {
  (void)s;
  quit = 1;
}
static void tell(const char *f, ...) {
  va_list a;
  va_start(a, f);
  vprintf(f, a);
  va_end(a);
  putchar('\n');
  if (fflush(stdout))
    clearerr(stdout);  // nobody listens any more, which the input tells too
}

static Profile P;
static Mapper M;
static int by_color;  // the log doesn't tell menus from play, but colours do
static int active, playing, round_on, ready_to_tap, game;
static long pointer_used;

// ---------- things to do later ----------
typedef void (*Job)(int, int, int);
static struct {
  long at;
  Job f;
  int a, b, c;
} jobs[64];
static void after(int ms, Job f, int a, int b, int c) {
  for (int i = 0; i < 64; i++)
    if (!jobs[i].f) {
      jobs[i].at = now() + ms;
      jobs[i].f = f;
      jobs[i].a = a;
      jobs[i].b = b;
      jobs[i].c = c;
      return;
    }
}
static void cancel(Job f) {
  for (int i = 0; i < 64; i++)
    if (jobs[i].f == f)
      jobs[i].f = NULL;
}

static void key_up(int code, int b, int c) {
  (void)b;
  (void)c;
  virtual_key(code, 0);
}
static void tap_key(int code) {
  virtual_key(code, 1);
  after(80, key_up, code, 0, 0);
}  // a few frames, or games miss it
static void finger_up(int f, int b, int c) {
  (void)b;
  (void)c;
  virtual_finger(f, 0, 0, 0);
}
static void finger_move(int f, int x, int y) {
  if (virtual_finger_down(f))
    virtual_finger(f, 1, x, y);
}
static void tap(int x, int y) {
  virtual_finger(FINGER_TAP, 1, x, y);
  after(80, finger_up, FINGER_TAP, 0, 0);
}
static void scroll(int dx, int dy) {
  if (virtual_finger_down(FINGER_SCROLL))
    return;
  int x = SCREEN_W / 2 + dx * SCREEN_W / 5, y = SCREEN_H * 55 / 100 + dy * SCREEN_H * 22 / 100;
  virtual_finger(FINGER_SCROLL, 1, x, y);
  for (int i = 1; i <= 12; i++)
    after(i * 16, finger_move, FINGER_SCROLL, x - dx * SCREEN_W * 2 / 5 * i / 12,
          y - dy * SCREEN_H * 44 / 100 * i / 12);
  after(260, finger_up, FINGER_SCROLL, 0, 0);
}
static void sink_finger(void *c, int f, int down, int x, int y) {
  (void)c;
  virtual_finger(f, down, x, y);
}
static void look(void);
static void sink_key(void *c, int code) {
  (void)c;
  tap_key(code);
  look();
}

// ---------- pointer ----------
static int jump_x = -1, jump_y, tap_x, tap_y;
static long settle;  // until then, steering left over from a round doesn't move the pointer
static void jump_to(int a, int b, int c) {
  (void)a;
  (void)b;
  (void)c;
  if (!playing && jump_x >= 0)
    virtual_mouse(jump_x, jump_y);
  jump_x = -1;
}
static void jump_home(int a, int b, int c) {
  (void)a;
  (void)b;
  (void)c;
  if (playing || jump_x < 0)
    return;
  virtual_mouse(-4000, -4000);
  after(560, jump_to, 0, 0, 0);
}
static void point_at(int x, int y) {
  cancel(jump_home);
  cancel(jump_to);
  jump_x = x;
  jump_y = y;
  if (x >= 0) {
    settle = now() + 1250;
    after(560, jump_home, 0, 0, 0);
  }
}  // the pauses keep pointer acceleration out of it
static int move_pointer(void) {
  static float left_x, left_y;
  static long last;
  float x = 0, y = 0;
  for (int i = 0; i < MAX_PADS; i++) {
    if (gamepads[i].fd < 0 || !gamepads[i].grabbed)
      continue;
    float lx, ly, rx, ry, hx, hy;
    gamepad_stick(i, &lx, &ly, &rx, &ry, &hx, &hy);
    if (playing) {
      int pad_too = mapper_action(&M, i, IN_LEFT).type == ACT_UNSET && mapper_action(&M, i, IN_UP).type == ACT_UNSET;
      mapper_stick(&M, i, 0, lx || !pad_too ? lx : hx, ly || !pad_too ? ly : hy);
      if (mapper_stick(&M, i, 1, rx, ry))
        rx = ry = 0;
    }
    if (rx || ry || (!playing && (lx || ly)))
      pointer_used = now();
    x += rx;
    y += ry;
    if (!playing) {
      x += lx * .8f + (P.remote ? 0 : hx * .45f);
      y += ly * .8f + (P.remote ? 0 : hy * .45f);
    }
  }
  if (!x && !y) {
    left_x = left_y = 0;
    return 0;
  }
  long t = now();
  if (!playing && t < settle)
    return 1;
  if (t - last < 14)
    return 1;
  float dt = t - last > 50 ? .016f : (t - last) / 1000.f;
  last = t;
  jump_x = -1;
  left_x += x * P.speed * dt;
  left_y += y * P.speed * dt;
  int dx = (int)left_x, dy = (int)left_y;
  left_x -= dx;
  left_y -= dy;
  virtual_mouse(dx, dy);
  return 1;
}

// ---------- menus or play ----------
static int remote_key(int b) {  // what a TV remote would send
  return b == IN_UP      ? KEY_UP
         : b == IN_DOWN  ? KEY_DOWN
         : b == IN_LEFT  ? KEY_LEFT
         : b == IN_RIGHT ? KEY_RIGHT
         : b == IN_A     ? KEY_SELECT
                         : 0;
}
static void mode(int play, int x, int y, int back_taps) {
  ready_to_tap = back_taps;
  tap_x = x;
  tap_y = y;
  if (play != playing) {
    playing = play;
    for (int i = 0; i < MAX_PADS; i++)
      mapper_release(&M, i);
    for (int b = IN_A; b < INPUTS; b++)
      if (remote_key(b) && virtual_key_down(remote_key(b)))
        virtual_key(remote_key(b), 0);
    tell("mode %s", play ? "play" : "menu");
  } else if (x < 0)
    return;
  point_at(play ? -1 : x, y);
}
typedef struct {
  int ok, rule, solo, play;
} Picture;
static int picture_pipe[2], taking, again, unknown;  // unknown: the log didn't say which screen is up
static void *take(void *u) {  // pausing and some results don't reach the game's log, so look at the screen itself
  (void)u;
  Picture r = {0, -1, 0, 0};
  FILE *f = popen("screencap 2>/dev/null", "re");
  unsigned h[4] = {0};
  if (f && fread(h, 4, 4, f) == 4 && h[0] && h[0] <= 8192 && h[1] && h[1] <= 8192) {
    size_t n = (size_t)h[0] * h[1] * 4;
    unsigned char *b = malloc(n);
    if (b && fread(b, 1, n, f) == n) {
      r.ok = 1;
      long c[3];
#define COLOR(X, Y)                                                                                                    \
  do {                                                                                                                 \
    c[0] = c[1] = c[2] = 0;                                                                                            \
    int k = 0;                                                                                                         \
    for (int j = -6; j <= 6; j += 2)                                                                                   \
      for (int i = -6; i <= 6; i += 2) {                                                                               \
        long px = (long)(X) * h[0] / SCREEN_W + i, py = (long)(Y) * h[1] / SCREEN_H + j;                               \
        if (px < 0 || py < 0 || px >= (long)h[0] || py >= (long)h[1])                                                  \
          continue;                                                                                                    \
        unsigned char *q = b + (py * h[0] + px) * 4;                                                                   \
        k++;                                                                                                           \
        for (int z = 0; z < 3; z++)                                                                                    \
          c[z] += q[z];                                                                                                \
      }                                                                                                                \
    for (int z = 0; z < 3; z++)                                                                                        \
      c[z] /= k ? k : 1;                                                                                               \
  } while (0)
      for (int i = 0; i < P.colors && r.rule < 0; i++) {
        ColorRule *q = &P.color[i];
        COLOR(q->x, q->y);
        if (labs(c[0] - q->r) + labs(c[1] - q->g) + labs(c[2] - q->b) < 70)
          r.rule = i;
      }
      for (int i = 0; i < P.plays; i++) {
        ColorRule *q = &P.play[i];
        COLOR(q->x, q->y);
        if (labs(c[0] - q->r) + labs(c[1] - q->g) + labs(c[2] - q->b) < 90)
          r.play = 1;
      }
      if (P.solo_x) {
        COLOR(P.solo_x, P.solo_y);
        r.solo = c[2] > c[0] * 2 && c[2] > 50;
      }
    }
    free(b);
  }
  if (f)
    pclose(f);
  (void)!write(picture_pipe[1], &r, sizeof r);
  return NULL;
}
static void look_now(int a, int b, int c) {
  (void)a;
  (void)b;
  (void)c;
  if (!active || !(round_on || unknown || by_color) || (!P.colors && !P.solo_x && !P.plays))
    return;
  if (taking) {
    again = 1;
    return;
  }
  pthread_t t;
  taking = !pthread_create(&t, NULL, take, NULL);
  if (taking)
    pthread_detach(t);
}
static void look(void) {
  static const int ms[] = {200, 700, 1500, 2800, 4200};
  cancel(look_now);
  for (int i = 0; i < 5; i++)
    after(ms[i], look_now, 0, 0, 0);
}
static int last_menu = -1;  // the menu the pointer was already moved for
static void looked(void) {
  static int misses;
  Picture r;
  if (read(picture_pipe[0], &r, sizeof r) != sizeof r)
    return;
  taking = 0;
  if (again) {
    again = 0;
    after(10, look_now, 0, 0, 0);
  }
  if (r.ok && active && unknown && (r.play || r.rule >= 0)) {
    unknown = 0;
    round_on = 1;
  }
  if (!r.ok || !active)
    return;
  if (by_color) {
    int play = mapper_screen(r.rule, r.play, playing, &misses);
    if (play < 0)
      return;
    round_on = play || r.rule >= 0;
    if (!round_on) {
      last_menu = -1;
      mode(0, -1, -1, 0);
    }
  }
  if (!round_on)
    return;
  if (by_color && r.play)
    r.rule = -1;
  if (r.rule < 0 || !by_color)
    mapper_solo(&M, r.solo);
  if (r.rule < 0) {
    last_menu = -1;
    mode(1, -1, -1, 0);
    return;
  }
  int same = last_menu == r.rule;
  last_menu = r.rule;
  mode(0, same ? -1 : P.color[r.rule].px, P.color[r.rule].py, 0);
}

// ---------- the game's log ----------
static int log_fd = -1, log_of, last_rule = -1;
static long catching_up;
static void follow_rule(int i, int b, int c) {
  (void)b;
  (void)c;
  if (i < 0)
    i = last_rule;
  if (i < 0) {
    unknown = 1;
    look();
    return;
  }
  unknown = 0;
  LogRule *r = &P.log[i];
  round_on = r->type == RULE_PLAY;
  mode(round_on, r->x, r->y, r->back_clicks);
  look();
}
static void log_line(const char *s) {
  for (int i = 0; i < P.logs; i++)
    if (strstr(s, P.log[i].text)) {
      if (P.log[i].type == RULE_LOOK) {
        if (now() > catching_up)
          look();
        return;
      }
      last_rule = i;
      if (now() > catching_up)
        follow_rule(i, 0, 0);
      return;
    }
}
static void log_open(void) {  // straight from logd: the logcat command holds lines back when it writes to a pipe
  if (log_fd >= 0)
    close(log_fd);
  log_fd = -1;
  if (!P.tag[0] || !P.logs)
    return;
  struct sockaddr_un a = {.sun_family = AF_UNIX, .sun_path = "/dev/socket/logdr"};
  char q[80];
  int fd = socket(AF_UNIX, SOCK_SEQPACKET | SOCK_CLOEXEC, 0);
  if (fd < 0)
    return;
  snprintf(q, sizeof q, "stream lids=0 tail=50000 pid=%d", game);
  if (connect(fd, (struct sockaddr *)&a, sizeof a) < 0 || write(fd, q, strlen(q)) < 0) {
    tell("error log");
    close(fd);
    return;
  }
  log_fd = fd;
  last_rule = -1;
  catching_up = now() + 600;
  after(620, follow_rule, -1, 0, 0);  // older lines only tell which screen is up now
}
static void log_read(void) {
  static char b[8192];
  ssize_t n = read(log_fd, b, sizeof b - 1);
  if (n <= 0) {
    if (n == 0 || (errno != EAGAIN && errno != EINTR)) {
      close(log_fd);
      log_fd = -1;
    }
    return;
  }
  b[n] = 0;
  int head = (unsigned char)b[2] | (unsigned char)b[3] << 8;
  if (head < 20 || head + 1 >= n)
    return;
  char *tag = b + head + 1, *text = tag + strlen(tag) + 1;
  if (text < b + n && !strcmp(tag, P.tag))
    log_line(text);
}

// ---------- buttons ----------
#define HOLD_MS 1000
#define PICTURE_MS 6000  // taking one and opening the editor; until then, more would pile up
static void picture(int pad, int b, int c) {
  (void)b;
  (void)c;
  static long last;
  const unsigned char *p = gamepads[pad].pressed;
  if (!active || !p[IN_SELECT] || !p[IN_START] || (last && now() - last < PICTURE_MS))
    return;
  last = now();
  tell("picture");
}
static void button(int pad, int b, int down) {
  Gamepad *g = &gamepads[pad];
  if (!active || !g->grabbed)  // until it is taken over, the game gets its buttons
    return;
  int known = mapper_player(&M, pad);
  if (b >= BTN_PASSED) {
    virtual_key(forwarded[b - BTN_PASSED].code, down);
    return;
  }
  if (down && b <= IN_SELECT)
    mapper_join(&M, pad);
  if (down && !P.no_picture && ((b == IN_START && g->pressed[IN_SELECT]) || (b == IN_SELECT && g->pressed[IN_START]))) {
    mapper_release(&M, pad);
    cancel(picture);
    after(HOLD_MS, picture, pad, 0, 0);
    return;
  }
  if (down && ((b == IN_L3 && g->pressed[IN_R3]) || (b == IN_R3 && g->pressed[IN_L3]))) {
    unknown = 0;
    round_on = !playing;
    mode(!playing, -1, -1, 0);
    return;
  }
  static int clicker;  // the button that holds the pointer's button down
  int self = pad * INPUTS + b + 1;
  if (b < INPUTS && (down ? playing && mapper_action(&M, pad, b).type == ACT_CLICK : clicker == self)) {
    clicker = down ? self : 0;
    pointer_used = now();
    virtual_click(down);
    if (!down)
      look();
    return;
  }
  int key = P.remote ? remote_key(b) : 0;
  if (key && (down ? !playing && (b != IN_A || now() - pointer_used > 3000) : virtual_key_down(key))) {
    virtual_key(key, down);
    if (!down)
      look();
    return;
  }
  int clicks = b == IN_A && (!playing || now() - pointer_used < 3000),
      steering = playing && !clicks && b != BTN_GO_BACK;
  if (steering || (!down && b < INPUTS && M.pad[pad].held >> b & 1))
    mapper_input(&M, pad, b, down);
  if (known < 0 && mapper_player(&M, pad) >= 0)
    tell("player %d %s", mapper_player(&M, pad) + 1, g->id);
  if (steering)
    return;
  if (clicks || (b == IN_A && !down)) {
    virtual_click(down);
    if (!down)
      look();
    return;
  }
  if (!down)
    return;
  if (b == IN_B || b == BTN_GO_BACK) {
    if (ready_to_tap && tap_x >= 0) {
      tap(tap_x, tap_y);
      ready_to_tap = 0;
    } else
      tap_key(P.back);
    look();
    return;
  }
  if (b == IN_L1 || b == IN_R1)
    scroll(b == IN_L1 ? -1 : 1, 0);
  else if (b == IN_L2 || b == IN_R2)
    scroll(0, b == IN_L2 ? -1 : 1);
  else if ((b == IN_X || b == IN_START) && round_on) {
    Action a = mapper_action(&M, pad, b);
    if (a.type == ACT_KEY)
      sink_key(NULL, a.arg);
  }  // paused: the pause button resumes
}
static void take_over(void) {
  static long since;
  static int told;
  int missing = -1;
  for (int i = 0; i < MAX_PADS; i++)
    if (gamepads[i].fd >= 0 && !gamepad_grab(i, 1))
      missing = i;
  if (missing < 0) {
    since = told = 0;
    return;
  }
  if (!since)
    since = now();
  if (!told && now() - since > GRAB_MS) {
    told = 1;
    tell("error busy %s", gamepads[missing].name);
  }
}
static void found(int pad) {
  mapper_attach(&M, pad, gamepads[pad].id);
  tell("pad %s %s", gamepads[pad].id, gamepads[pad].name);
  if (active)
    take_over();
}
static void unplugged(int pad) {
  tell("unpad %s", gamepads[pad].id);
  mapper_detach(&M, pad);
  gamepad_close(pad);
}

// ---------- is the game on screen ----------
static int read_proc(int pid, const char *file, char *b, size_t n) {
  char p[64];
  snprintf(p, sizeof p, "/proc/%d/%s", pid, file);
  int fd = open(p, O_RDONLY | O_CLOEXEC);
  if (fd < 0)
    return 0;
  ssize_t k = read(fd, b, n - 1);
  close(fd);
  b[k > 0 ? k : 0] = 0;
  return k > 0;
}
static int on_top(int pid) {
  char b[128];
  return pid > 0 && read_proc(pid, "cpuset", b, sizeof b) && strstr(b, "top-app");
}
static int still_open(int pid) {
  char b[16];
  return pid > 0 && read_proc(pid, "oom_score_adj", b, sizeof b) && atoi(b) == 0;
}  // stays 0 while the TV sleeps with the game open
static int is_game(int pid) {
  char b[PROCESS_LEN];
  return pid > 0 && read_proc(pid, "cmdline", b, sizeof b) && profile_runs(&P, b);
}
static int left;               // a screen outside the game is up
static void find_game(void) {  // the process that shows the game, which may be one of several
  left = 0;
  if (is_game(game) && on_top(game))
    return;
  DIR *d = opendir("/proc");
  struct dirent *e;
  int top = 0, open = 0, any = 0;
  while (d && (e = readdir(d))) {
    char b[PROCESS_LEN];
    int pid = atoi(e->d_name);
    if (pid <= 0 || !read_proc(pid, "cmdline", b, sizeof b))
      continue;
    if (profile_runs(&P, b)) {
      any = pid;
      if (on_top(pid))
        top = pid;
      else if (still_open(pid))
        open = pid;
    } else if (profile_away(&P, b) && on_top(pid))
      left = 1;
  }
  if (d)
    closedir(d);
  game = top ? top : open ? open : is_game(game) ? game : any;
}

static void enter(void) {
  if (!virtual_open()) {
    tell("error touchscreen %s", strerror(errno));
    quit = 1;
    return;
  }
  active = 1;
  pointer_used = 0;
  last_menu = -1;
  memset(jobs, 0, sizeof jobs);
  for (int i = 0; i < MAX_PADS; i++)
    memset(gamepads[i].pressed, 0, sizeof gamepads[i].pressed);
  take_over();
  tell("on");
  if (log_of != game) {
    log_of = game;
    playing = round_on = 0;
    tell("mode menu");
    log_open();
    if (P.start_play && !P.logs) {
      round_on = 1;
      mode(1, -1, -1, 0);
    }
  } else
    look();
}
static void leave(void) {
  for (int i = 0; i < MAX_PADS; i++) {
    mapper_release(&M, i);
    gamepad_grab(i, 0);
  }
  active = 0;
  memset(jobs, 0, sizeof jobs);
  jump_x = -1;
  virtual_lift();
  tell("off");
}

// ---------- without the app ----------
static void *still_wanted(void *u) {  // forced to stop or removed, it takes the mapping with it
  (void)u;
  for (int tries = 0; tries < 3; tries++) {
    sleep(1);  // while it's being updated, Android doesn't know it
    char l[400];
    int known = 0;
    FILE *f = popen("dumpsys package " APP " 2>/dev/null", "re");
    while (f && fgets(l, sizeof l, f)) {
      if (!strstr(l, "User 0:"))
        continue;
      known |= !!strstr(l, " stopped=false");
      if (strstr(l, " stopped=true"))
        quit = 1;
    }
    if (f)
      pclose(f);
    if (known || quit)
      return NULL;
  }
  quit = 1;
  return NULL;
}
static void go_on_alone(void) {  // Android ends the app when memory runs out, but the game goes on
  pthread_t t;
  if (pthread_create(&t, NULL, still_wanted, NULL)) {
    quit = 1;
    return;
  }
  pthread_detach(t);
  int nowhere = open("/dev/null", O_RDWR | O_CLOEXEC);
  for (int i = 0; i < 3 && nowhere >= 0; i++)
    dup2(nowhere, i);
}
static int others(const char *name, int sig) {  // helpers that went on alone
  DIR *d = opendir("/proc");
  struct dirent *e;
  int n = 0;
  while (d && (e = readdir(d))) {
    char b[PROCESS_LEN] = "";
    int pid = atoi(e->d_name);
    if (pid <= 0 || pid == getpid() || !read_proc(pid, "cmdline", b, sizeof b - 1))
      continue;
    const char *end = strrchr(b, '/');
    if (!strcmp(end ? end + 1 : b, name) && !strcmp(b + strlen(b) + 1, "session")) {
      n++;
      kill(pid, sig);
    }
  }
  if (d)
    closedir(d);
  return n;
}

static int read_profile(void) {
  size_t n = 0, size = 65536;
  char *b = malloc(size), err[200];
  if (!b)
    return 0;
  while (n < size - 1) {
    ssize_t k = read(0, b + n, 1);
    if (k <= 0) {
      free(b);
      return 0;
    }
    n++;
    b[n] = 0;
    if (n >= 4 && !strcmp(b + n - 4, "end\n") && (n == 4 || b[n - 5] == '\n')) {
      b[n - 4] = 0;
      break;
    }
  }
  int ok = profile_parse(&P, b, err, sizeof err);
  if (!ok)
    tell("error %s", err);
  free(b);
  return ok;
}
static void list(int pad) { printf("pad %s %s\n", gamepads[pad].id, gamepads[pad].name); }

int main(int argc, char **argv) {
  gamepads_init();
  if (argc == 2 && !strcmp(argv[1], "pads")) {
    gamepads_scan(list);
    return 0;
  }
  if (argc != 2 || strcmp(argv[1], "session")) {
    fprintf(stderr, "usage: %s pads|session\n", argv[0]);
    return 2;
  }
  signal(SIGPIPE, SIG_IGN);
  signal(SIGINT, on_signal);
  signal(SIGTERM, on_signal);
  signal(SIGHUP, SIG_IGN);
  if (!read_profile() || pipe2(picture_pipe, O_CLOEXEC))
    return 1;
  const char *name = strrchr(argv[0], '/');
  for (int i = 0; i < 25 && others(name ? name + 1 : argv[0], i ? 0 : SIGTERM); i++)
    usleep(100000);
  mapper_init(&M, &P, (Sink){NULL, sink_finger, sink_key});
  gamepad_dead = P.dead;
  by_color = P.plays && !P.logs;
  gamepads_scan(found);
  if (!virtual_open()) {  // before the game opens: a new touchscreen makes some apps start over
    tell("error touchscreen %s", strerror(errno));
    return 1;
  }
  tell("ready");
  long next_check = 0, next_scan = now() + 2000, next_look = 0, away = now();
  int seen = 0, alone = 0;
  while (!quit) {
    long t = now();
    if (t >= next_check) {
      next_check = t + 500;
      find_game();
      int front = on_top(game);
      if (front && active && log_of != game)
        leave();
      if (front && !active)
        enter();
      else if (!front && active)
        leave();
      if (active)
        take_over();
      if (active && by_color && t >= next_look) {
        next_look = t + LOOK_MS;
        look_now(0, 0, 0);
      }
      if (left && seen)
        virtual_close();
      if (front)
        seen = 1;
      if (front || still_open(game))
        away = t;
      if (t - away > (seen ? AWAY_MS : START_MS)) {
        tell("gone");
        break;
      }
    }
    if (t >= next_scan) {
      next_scan = t + 2000;
      gamepads_scan(found);
    }
    for (int i = 0; i < 64; i++)
      if (jobs[i].f && jobs[i].at <= t) {
        Job f = jobs[i].f;
        jobs[i].f = NULL;
        f(jobs[i].a, jobs[i].b, jobs[i].c);
      }
    int moving = active && move_pointer();
    long next = next_check < next_scan ? next_check : next_scan;
    for (int i = 0; i < 64; i++)
      if (jobs[i].f && jobs[i].at < next)
        next = jobs[i].at;
    long wait = next - now();
    if (moving && wait > 8)
      wait = 8;
    if (wait < 0)
      wait = 0;
    struct pollfd f[MAX_PADS + 3];
    int n = 0;
    f[n++] = (struct pollfd){alone ? -1 : 0, POLLIN, 0};
    f[n++] = (struct pollfd){picture_pipe[0], POLLIN, 0};
    f[n++] = (struct pollfd){log_fd, POLLIN, 0};
    for (int i = 0; i < MAX_PADS; i++)
      f[n++] = (struct pollfd){gamepads[i].fd, POLLIN, 0};
    if (poll(f, n, (int)wait) <= 0)
      continue;
    if (f[0].revents) {
      char b[16];
      if (read(0, b, sizeof b) > 0 || !seen)  // told to stop
        break;
      alone = 1;
      go_on_alone();
    }
    if (f[1].revents)
      looked();
    if (f[2].revents)
      log_read();
    for (int i = 0; i < MAX_PADS; i++)
      if (f[3 + i].revents && !gamepad_read(i, button))
        unplugged(i);
  }
  if (active)
    leave();
  return 0;
}
