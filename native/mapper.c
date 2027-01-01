#include "mapper.h"
#include <math.h>
#include <string.h>

void mapper_init(Mapper *m, const Profile *p, Sink sink) {
  memset(m, 0, sizeof *m);
  m->p = p;
  m->sink = sink;
  for (int i = 0; i < MAX_PADS; i++)
    m->pad[i].player = -1;
}
void mapper_attach(Mapper *m, int pad, const char *id) {
  m->pad[pad] = (MapperPad){.player = -1};
  strncpy(m->pad[pad].id, id, ID_LEN - 1);
}
int mapper_player(const Mapper *m, int pad) { return m->pad[pad].player; }

int mapper_join(Mapper *m, int pad) {
  if (m->pad[pad].player >= 0)
    return m->pad[pad].player;
  if (m->p->together)
    return m->pad[pad].player = 0;
  for (int n = 0; n < MAX_PLAYERS; n++) {
    int taken = 0;
    for (int i = 0; i < MAX_PADS; i++)
      taken |= m->pad[i].player == n;
    if (!taken)
      return m->pad[pad].player = n;
  }
  return -1;
}
Action mapper_action(const Mapper *m, int pad, int in) {
  for (int i = 0; i < m->p->pads; i++)
    if (!strcmp(m->p->pad[i].id, m->pad[pad].id) && m->p->pad[i].act[in].type != ACT_UNSET)
      return m->p->pad[i].act[in];
  return m->p->act[in];
}

static void let_go(Mapper *m, int pl, int side);
static int partner(const Mapper *m, int name) {
  static const char *PAIR[][2] = {{"left", "right"}, {"right", "left"}, {"up", "down"}, {"down", "up"}};
  const char *other = NULL;
  for (int i = 0; i < 4; i++)
    if (!strcmp(m->p->name[name], PAIR[i][0]))
      other = PAIR[i][1];
  for (int i = 0; other && i < m->p->names; i++)
    if (!strcmp(m->p->name[i], other))
      return i;
  return -1;
}
static int held(const Mapper *m, int pl, int n) {
  unsigned h = 0;
  for (int i = 0; i < MAX_PADS; i++)
    h |= m->name[pl][n].by[i];
  return h != 0;
}
static const Spot *place(const Mapper *m, int pl, int n) {
  const Spot *normal = NULL, *solo = NULL;
  for (int i = 0; i < m->p->spots; i++) {
    const Spot *s = &m->p->spot[i];
    if (s->player == pl && s->name == n)
      *(s->solo ? &solo : &normal) = s;
  }
  return m->solo && pl == 0 && solo ? solo : normal;
}
static void lift(Mapper *m, int pl, int n) {
  int f = m->name[pl][n].finger;
  if (!f)
    return;
  m->name[pl][n].finger = 0;
  m->fingers &= ~(1u << (f - 1));
  m->sink.finger(m->sink.ctx, f - 1, 0, 0, 0);
}
static void update(Mapper *m, int pl, int n) {
  int o = partner(m, n),
      want = held(m, pl, n) && !(o >= 0 && held(m, pl, o) && m->name[pl][o].when > m->name[pl][n].when);
  if (!want) {
    lift(m, pl, n);
    return;
  }
  if (m->name[pl][n].finger)
    return;
  const Spot *s = place(m, pl, n);
  if (!s)
    return;
  for (int f = 0; f < MAX_FINGERS; f++)
    if (!(m->fingers >> f & 1)) {
      m->fingers |= 1u << f;
      m->name[pl][n].finger = f + 1;
      m->sink.finger(m->sink.ctx, f, 1, s->x, s->y);
      return;
    }
}
static void both(Mapper *m, int pl, int n) {
  int o = partner(m, n);
  if (o >= 0 && !held(m, pl, n)) {
    update(m, pl, n);
    update(m, pl, o);
  } else {
    if (o >= 0)
      update(m, pl, o);
    update(m, pl, n);
  }
}

static void press(Mapper *m, int pad, int in, int on);
void mapper_input(Mapper *m, int pad, int in, int on) {
  MapperPad *p = &m->pad[pad];
  unsigned bit = 1u << in;
  if (!!(p->held & bit) == !!on)
    return;
  p->held = on ? p->held | bit : p->held & ~bit;
  int pl = on ? mapper_join(m, pad) : p->player;
  if (pl < 0)
    return;
  Action a = mapper_action(m, pad, in);
  if (a.type == ACT_KEY && on)
    m->sink.key(m->sink.ctx, a.arg);
  if (a.type != ACT_SPOT)
    return;
  if (a.toggle) {
    if (!on)
      return;
    p->kept ^= bit;
    on = !!(p->kept & bit);
  }
  press(m, pad, in, on);
}
static void press(Mapper *m, int pad, int in, int on) {
  int pl = m->pad[pad].player, name = mapper_action(m, pad, in).arg;
  unsigned *by = &m->name[pl][name].by[pad], bit = 1u << in;
  if (on) {
    *by |= bit;
    m->name[pl][name].when = ++m->tick;
  } else
    *by &= ~bit;
  both(m, pl, name);
}
void mapper_detach(Mapper *m, int pad) {
  mapper_release(m, pad);
  m->pad[pad] = (MapperPad){.player = -1};
}
void mapper_solo(Mapper *m, int on) {
  if (m->solo == on)
    return;
  for (int n = 0; n < m->p->names; n++)
    lift(m, 0, n);
  let_go(m, 0, 0);
  let_go(m, 0, 1);
  m->solo = on;
  for (int n = 0; n < m->p->names; n++)
    update(m, 0, n);
}
static const Stick *joystick(const Mapper *m, int pl, int side) {
  const Stick *normal = NULL, *solo = NULL;
  for (int i = 0; i < m->p->sticks; i++) {
    const Stick *s = &m->p->stick[i];
    if (s->player == pl && s->side == side)
      *(s->solo ? &solo : &normal) = s;
  }
  return m->solo && pl == 0 && solo ? solo : normal;
}
static void let_go(Mapper *m, int pl, int side) {
  int f = m->stick[pl][side].finger;
  if (!f)
    return;
  m->stick[pl][side].finger = 0;
  m->fingers &= ~(1u << (f - 1));
  m->sink.finger(m->sink.ctx, f - 1, 0, 0, 0);
}
int mapper_stick(Mapper *m, int pad, int side, float x, float y) {
  float size = sqrtf(x * x + y * y), dead = m->p->dead;
  int pl = m->pad[pad].player;
  if (!m->p->sticks || (pl < 0 && (size <= dead || (pl = mapper_join(m, pad)) < 0)))
    return 0;
  const Stick *s = joystick(m, pl, side);
  if (!s)
    return 0;
  int f = m->stick[pl][side].finger;
  if (f && m->stick[pl][side].pad != pad)
    return 1;
  if (size <= dead) {
    let_go(m, pl, side);
    return 1;
  }
  for (int i = 0; i < MAX_FINGERS && !f; i++)
    if (!(m->fingers >> i & 1)) {
      m->fingers |= 1u << i;
      f = i + 1;
      m->sink.finger(m->sink.ctx, i, 1, s->x, s->y);  // games take the first touch for the joystick's centre
    }
  if (!f)
    return 1;
  float far = (size > 1 ? 1 : (size - dead) / (1 - dead)) * s->radius / size;
  int tx = s->x + (int)lroundf(x * far), ty = s->y + (int)lroundf(y * far);
  if (!m->stick[pl][side].finger || tx != m->stick[pl][side].x || ty != m->stick[pl][side].y)
    m->sink.finger(m->sink.ctx, f - 1, 1, tx, ty);
  m->stick[pl][side].finger = f;
  m->stick[pl][side].pad = pad;
  m->stick[pl][side].x = tx;
  m->stick[pl][side].y = ty;
  return 1;
}

void mapper_release(Mapper *m, int pad) {
  MapperPad *p = &m->pad[pad];
  for (int i = 0; i < INPUTS; i++) {
    mapper_input(m, pad, i, 0);
    if (p->kept >> i & 1)
      press(m, pad, i, 0);
  }
  p->kept = 0;
  for (int pl = 0; pl < MAX_PLAYERS; pl++)
    for (int side = 0; side < 2; side++)
      if (m->stick[pl][side].pad == pad)
        let_go(m, pl, side);
}
int mapper_screen(int menu, int play, int playing, int *misses) {
  if (menu >= 0 || play) {
    *misses = 0;
    return play;
  }
  return playing && ++*misses < 4 ? -1 : 0;
}
