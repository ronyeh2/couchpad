#pragma once
#include "profile.h"
// Turns gamepad buttons into fingers and keys while a round is being played. Knows nothing about devices.

#define MAX_PADS 4
#define MAX_FINGERS 8

typedef struct {
  void *ctx;
  void (*finger)(void *ctx, int finger, int down, int x, int y);
  void (*key)(void *ctx, int code);
} Sink;
typedef struct {
  int player;
  char id[ID_LEN];
  unsigned held;
} MapperPad;
typedef struct {
  const Profile *p;
  Sink sink;
  int solo;
  long tick;
  MapperPad pad[MAX_PADS];
  struct {
    unsigned by[MAX_PADS];
    long when;
    int finger;
  } name[MAX_PLAYERS][MAX_NAMES];  // who holds each spot, and since when
  unsigned fingers;
} Mapper;

void mapper_init(Mapper *m, const Profile *p, Sink sink);
void mapper_attach(Mapper *m, int pad, const char *id);
void mapper_input(Mapper *m, int pad, int input, int on);
void mapper_release(Mapper *m, int pad);  // lifts everything the gamepad holds
void mapper_detach(Mapper *m, int pad);   // also frees its player number
void mapper_solo(Mapper *m, int on);
int mapper_join(Mapper *m, int pad);          // the player number from 0, taking a free one if needed
int mapper_player(const Mapper *m, int pad);  // -1 until it has pressed something
Action mapper_action(const Mapper *m, int pad, int input);
