#include "mapper.h"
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
  unsigned *by = &m->name[pl][a.arg].by[pad];
  if (on) {
    *by |= bit;
    m->name[pl][a.arg].when = ++m->tick;
  } else
    *by &= ~bit;
  both(m, pl, a.arg);
}
void mapper_release(Mapper *m, int pad) {
  for (int i = 0; i < INPUTS; i++)
    mapper_input(m, pad, i, 0);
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
  m->solo = on;
  for (int n = 0; n < m->p->names; n++)
    update(m, 0, n);
}
