/* What the parts of our Windows program share: see helper.c */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <windows.h>
#include <tlhelp32.h>

#define GAME "game.dat"

extern DWORD game_id;
extern HANDLE game;

/* The full name of a file beside this program */
const char *own_file(const char *name);
/* Adds a line to helper.txt */
void note(const char *format, ...) __attribute__((format(printf, 1, 2)));

void accelerate(void);
void measure(void);
