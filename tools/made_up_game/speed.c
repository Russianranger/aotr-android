/*
 * Times the kinds of work that the game does, to compare settings of the Windows layer: see "What makes the
 * game faster" in docs/DEVELOPMENT.md. Like the game it is a 32-bit program that calculates with the old x87
 * unit, which has to be translated for an Arm processor.
 *
 *   python3 tools/made_up_game/many_functions.py > many_functions.c
 *   i686-w64-mingw32-gcc -O2 -march=i586 -mfpmath=387 -fno-tree-vectorize -mwindows -static \
 *       -o speed.exe tools/made_up_game/speed.c many_functions.c
 *
 * It writes a line for each test to measured.txt next to the game: its name, and the times of each round in
 * milliseconds. Less is better. At the end it starts textures.exe and effects.exe, for the lines of these programs.
 */
#include <math.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <windows.h>

#define ROUNDS 7
#define RESULT "G:\\measured.txt"

extern const int function_count;
extern int (*const functions[])(int, float *);

static FILE *out;
/* So that the compiler can't leave anything out */
static volatile int sink;
static volatile float float_sink;

static double now(void)
{
    static LARGE_INTEGER frequency;
    LARGE_INTEGER counter;
    if (!frequency.QuadPart) QueryPerformanceFrequency(&frequency);
    QueryPerformanceCounter(&counter);
    return counter.QuadPart * 1000.0 / frequency.QuadPart;
}

static void measure(const char *name, void (*test)(void))
{
    int i;
    fprintf(out, "%s", name);
    for (i = 0; i < ROUNDS; i++) {
        double start = now();
        test();
        fprintf(out, " %.2f", now() - start);
    }
    fprintf(out, "\n");
    fflush(out);
}

/* --- Animated models: matrices, rotations, and which objects are in view --- */

typedef struct { float m[3][4]; } Matrix;
typedef struct { float x, y, z, w; } Quaternion;

#define BONES 40
#define MODELS 120
static Matrix bones[MODELS][BONES];
static Quaternion from[BONES], to[BONES];

static void __attribute__((noinline)) multiply(Matrix *result, const Matrix *a, const Matrix *b)
{
    int row, column;
    for (row = 0; row < 3; row++) {
        for (column = 0; column < 4; column++) {
            float value = a->m[row][0] * b->m[0][column] + a->m[row][1] * b->m[1][column] + a->m[row][2] * b->m[2][column];
            if (column == 3) value += a->m[row][3];
            result->m[row][column] = value;
        }
    }
}

static void __attribute__((noinline)) interpolate(Quaternion *result, const Quaternion *a, const Quaternion *b, float t)
{
    float cosine = a->x * b->x + a->y * b->y + a->z * b->z + a->w * b->w;
    float sign = 1, first, second;
    if (cosine < 0) {
        cosine = -cosine;
        sign = -1;
    }
    if (cosine < 0.9999f) {
        float angle = (float)acos(cosine), sine = (float)sin(angle);
        first = (float)sin((1 - t) * angle) / sine;
        second = (float)sin(t * angle) / sine;
    }
    else {
        first = 1 - t;
        second = t;
    }
    second *= sign;
    result->x = first * a->x + second * b->x;
    result->y = first * a->y + second * b->y;
    result->z = first * a->z + second * b->z;
    result->w = first * a->w + second * b->w;
}

static void __attribute__((noinline)) rotate(Matrix *result, const Quaternion *q, float x, float y, float z)
{
    result->m[0][0] = 1 - 2 * (q->y * q->y + q->z * q->z);
    result->m[0][1] = 2 * (q->x * q->y - q->z * q->w);
    result->m[0][2] = 2 * (q->z * q->x + q->y * q->w);
    result->m[1][0] = 2 * (q->x * q->y + q->z * q->w);
    result->m[1][1] = 1 - 2 * (q->z * q->z + q->x * q->x);
    result->m[1][2] = 2 * (q->y * q->z - q->x * q->w);
    result->m[2][0] = 2 * (q->z * q->x - q->y * q->w);
    result->m[2][1] = 2 * (q->y * q->z + q->x * q->w);
    result->m[2][2] = 1 - 2 * (q->y * q->y + q->x * q->x);
    result->m[0][3] = x;
    result->m[1][3] = y;
    result->m[2][3] = z;
}

static int __attribute__((noinline)) in_view(const Matrix *m, float radius)
{
    static const float planes[6][4] = {{1, 0, 0, 300}, {-1, 0, 0, 300}, {0, 1, 0, 300}, {0, -1, 0, 300}, {0, 0, 1, 50}, {0, 0, -1, 500}};
    int i;
    for (i = 0; i < 6; i++) {
        float distance = planes[i][0] * m->m[0][3] + planes[i][1] * m->m[1][3] + planes[i][2] * m->m[2][3] + planes[i][3];
        if (distance < -radius) return 0;
    }
    return 1;
}

static void animate(void)
{
    int pass, model, bone, seen = 0;
    for (pass = 0; pass < 12; pass++) {
        for (model = 0; model < MODELS; model++) {
            float t = (float)((pass * 7 + model) % 100) / 100;
            for (bone = 0; bone < BONES; bone++) {
                Quaternion q;
                Matrix local;
                interpolate(&q, &from[bone], &to[bone], t);
                rotate(&local, &q, bone * 0.5f, model * 2.0f, t);
                if (bone == 0) bones[model][bone] = local;
                else multiply(&bones[model][bone], &bones[model][(bone - 1) / 2], &local);
            }
            seen += in_view(&bones[model][BONES - 1], 10);
        }
    }
    sink = seen;
}

static void prepare_animation(void)
{
    int i;
    for (i = 0; i < BONES; i++) {
        float a = i * 0.3f, b = i * 0.3f + 0.9f;
        from[i].x = (float)sin(a / 2), from[i].w = (float)cos(a / 2), from[i].y = from[i].z = 0;
        to[i].y = (float)sin(b / 2), to[i].w = (float)cos(b / 2), to[i].x = to[i].z = 0;
    }
}

/* --- Units that look for enemies: lists, calls through tables, comparing distances --- */

struct Unit;
typedef struct Module {
    const struct ModuleTable *table;
    struct Module *next;
    struct Unit *owner;
    int timer, value;
} Module;

typedef struct ModuleTable {
    int (*update)(Module *, int);
    int (*priority)(const Module *);
} ModuleTable;

typedef struct Unit {
    float x, y, z, range;
    int side, health, state, id;
    Module *modules;
    struct Unit *next_in_cell, *target;
} Unit;

#define UNITS 1200
#define CELLS 32
#define CELL_SIZE 40.0f
static Unit units[UNITS];
static Module modules[UNITS * 6];
static Unit *cells[CELLS][CELLS];

static int __attribute__((noinline)) to_cell(float value)
{
    int cell = (int)(value / CELL_SIZE);
    return cell < 0 ? 0 : cell >= CELLS ? CELLS - 1 : cell;
}

static Unit *__attribute__((noinline)) find_enemy(Unit *unit)
{
    int x = to_cell(unit->x), y = to_cell(unit->y), i, j;
    Unit *best = NULL;
    float best_distance = unit->range * unit->range;
    for (i = x - 1; i <= x + 1; i++) {
        for (j = y - 1; j <= y + 1; j++) {
            Unit *other;
            if (i < 0 || j < 0 || i >= CELLS || j >= CELLS) continue;
            for (other = cells[i][j]; other; other = other->next_in_cell) {
                float dx, dy, dz, distance;
                if (other->side == unit->side || other->health <= 0) continue;
                dx = other->x - unit->x;
                dy = other->y - unit->y;
                dz = other->z - unit->z;
                distance = dx * dx + dy * dy + dz * dz;
                if (distance < best_distance) {
                    best_distance = distance;
                    best = other;
                }
            }
        }
    }
    return best;
}

static int move_module(Module *module, int frame)
{
    Unit *unit = module->owner;
    float dx, dy, length;
    if (!unit->target) return 0;
    dx = unit->target->x - unit->x;
    dy = unit->target->y - unit->y;
    length = (float)sqrt(dx * dx + dy * dy);
    if (length > 1) {
        unit->x += dx / length * 0.5f;
        unit->y += dy / length * 0.5f;
    }
    return frame & 1;
}

static int weapon_module(Module *module, int frame)
{
    if (--module->timer > 0) return 0;
    module->timer = 10 + (module->value & 7);
    if (module->owner->target) module->owner->target->health -= 1;
    return 1;
}

static int state_module(Module *module, int frame)
{
    Unit *unit = module->owner;
    switch (unit->state) {
        case 0: unit->state = unit->target ? 1 : 2; break;
        case 1: unit->state = unit->health < 50 ? 3 : 1; break;
        case 2: unit->state = (frame + unit->id) % 5 ? 2 : 0; break;
        case 3: unit->health += 2; unit->state = unit->health > 80 ? 0 : 3; break;
        default: unit->state = 0; break;
    }
    return unit->state;
}

static int search_module(Module *module, int frame)
{
    if ((frame + module->owner->id) % 3) return 0;
    module->owner->target = find_enemy(module->owner);
    return module->owner->target != NULL;
}

static int low_priority(const Module *module) { return module->value & 3; }
static int high_priority(const Module *module) { return 4 + (module->value & 3); }

static const ModuleTable tables[4] = {
    {move_module, low_priority}, {weapon_module, high_priority}, {state_module, low_priority}, {search_module, high_priority}
};

static void prepare_units(void)
{
    int i, j;
    unsigned seed = 12345;
    for (i = 0; i < UNITS; i++) {
        Unit *unit = &units[i];
        seed = seed * 1103515245 + 12345;
        unit->x = (float)((seed >> 8) % 1000);
        seed = seed * 1103515245 + 12345;
        unit->y = (float)((seed >> 8) % 1000);
        unit->z = (float)(i % 7);
        unit->range = 60;
        unit->side = i & 1;
        unit->health = 100;
        unit->id = i;
        unit->modules = NULL;
        for (j = 0; j < 6; j++) {
            Module *module = &modules[(i * 7 % UNITS) * 6 + j];
            module->table = &tables[(i + j) % 4];
            module->owner = unit;
            module->value = i * j;
            module->next = unit->modules;
            unit->modules = module;
        }
    }
}

static void fight(void)
{
    int frame, i, total = 0;
    for (frame = 0; frame < 40; frame++) {
        memset(cells, 0, sizeof cells);
        for (i = 0; i < UNITS; i++) {
            Unit **cell = &cells[to_cell(units[i].x)][to_cell(units[i].y)];
            units[i].next_in_cell = *cell;
            *cell = &units[i];
            if (units[i].health <= 0) units[i].health = 100;
        }
        for (i = 0; i < UNITS; i++) {
            Module *module;
            for (module = units[i].modules; module; module = module->next) {
                if (module->table->priority(module) > 1) total += module->table->update(module, frame);
            }
        }
    }
    sink = total;
}

/* --- The mod's settings: text files of many megabytes, read word by word --- */

static char *text;
static const char *const words[] = {"Object", "End", "Behavior", "Armor", "Weapon", "DamageType", "ConditionState", "Model", "Animation",
                                    "Upgrade", "Trigger", "BuildCost", "VisionRange", "Side", "EditorSorting", "ThreatLevel"};

static void prepare_text(void)
{
    int i;
    char *end;
    text = malloc(1 << 20);
    for (i = 0, end = text; end - text < (1 << 20) - 200; i++) {
        end += sprintf(end, "  %s = %s%d %d.%d ; a note\r\n", words[i % 16], words[(i * 7 + 3) % 16], i % 50, i % 97, i % 10);
    }
    *end = 0;
}

static void read_text(void)
{
    const char *p = text;
    int found = 0;
    float sum = 0;
    while (*p) {
        char word[64];
        int length = 0, i;
        while (*p == ' ' || *p == '\r' || *p == '\n' || *p == '\t' || *p == '=') p++;
        if (*p == ';') {
            while (*p && *p != '\n') p++;
            continue;
        }
        while (*p && !strchr(" \r\n\t=", *p) && length < 63) word[length++] = *p++;
        word[length] = 0;
        if ((word[0] >= '0' && word[0] <= '9') || word[0] == '-') {
            sum += (float)atof(word);
            continue;
        }
        for (i = 0; i < 16; i++) {
            if (!_stricmp(word, words[i])) {
                found += i;
                break;
            }
        }
    }
    sink = found;
    float_sink = sum;
}

/* --- Copying, as old programs do it --- */

static char *copy_from, *copy_to;

static void __attribute__((noinline)) copy(void *to, const void *from, int size)
{
    int words_left = size >> 2, bytes_left = size & 3;
    __asm__ volatile("cld; rep movsl" : "+D"(to), "+S"(from), "+c"(words_left) : : "memory");
    __asm__ volatile("rep movsb" : "+D"(to), "+S"(from), "+c"(bytes_left) : : "memory");
}

static void __attribute__((noinline)) clear(void *to, int size)
{
    int words_left = size >> 2;
    __asm__ volatile("cld; rep stosl" : "+D"(to), "+c"(words_left) : "a"(0) : "memory");
}

static void copy_much(void)
{
    static const int sizes[] = {16, 64, 48, 256, 12, 1024, 90, 32, 4096, 128};
    int i, offset = 0;
    for (i = 0; i < 300000; i++) {
        int size = sizes[i % 10];
        copy(copy_to + offset, copy_from + offset, size);
        if (!(i % 3)) clear(copy_to + offset, size & ~3);
        offset = (offset + size + 64) & 0xFFFFF;
    }
    sink = copy_to[100];
}

/* --- Small functions that call each other --- */

typedef struct Node { struct Node *left, *right; int value; } Node;
static Node nodes[1 << 13];

static int __attribute__((noinline)) walk(const Node *node, int depth)
{
    int sum;
    if (!node) return depth;
    sum = walk(node->left, depth + 1);
    sum += walk(node->right, depth + 1);
    return sum + node->value;
}

static void call_much(void)
{
    int i, sum = 0;
    for (i = 0; i < 120; i++) sum += walk(&nodes[1], i);
    sink = sum;
}

/* --- What keeps threads apart, and the clock --- */

static CRITICAL_SECTION section;
static HANDLE mutex;
static LONG counter;

static void lock_much(void)
{
    int i;
    for (i = 0; i < 400000; i++) {
        EnterCriticalSection(&section);
        InterlockedIncrement(&counter);
        LeaveCriticalSection(&section);
        InterlockedDecrement(&counter);
    }
}

/* The game takes one around everything that it draws */
static void take_mutex(void)
{
    int i;
    for (i = 0; i < 10000; i++) {
        WaitForSingleObject(mutex, INFINITE);
        ReleaseMutex(mutex);
    }
}

static void ask_for_time(void)
{
    int i;
    LARGE_INTEGER value;
    for (i = 0; i < 20000; i++) {
        QueryPerformanceCounter(&value);
        sink = (int)value.QuadPart + GetTickCount();
    }
}

/* --- Reading a file a few bytes at a time --- */

static void read_file(void)
{
    char buffer[64];
    DWORD read, i;
    HANDLE file = CreateFileA("G:\\aotr\\small_reads.big", GENERIC_READ, FILE_SHARE_READ, NULL, OPEN_EXISTING, 0, NULL);
    for (i = 0; i < 20000; i++) if (!ReadFile(file, buffer, 4 + (i & 31), &read, NULL) || !read) break;
    sink = i;
    CloseHandle(file);
}

static void prepare_file(void)
{
    DWORD written;
    HANDLE file = CreateFileA("G:\\aotr\\small_reads.big", GENERIC_WRITE, 0, NULL, CREATE_ALWAYS, 0, NULL);
    WriteFile(file, text, 1 << 19, &written, NULL);
    CloseHandle(file);
}

/* --- Code that hasn't run before: it has to be translated first --- */

static void run_functions(void)
{
    static float values[16];
    int i, sum = 0;
    for (i = 0; i < function_count; i++) sum += functions[i](i, values);
    sink = sum;
}

/* Starts another program of ours, and has it write on where we are in the file */
static void run_another(const char *program, const char *name, const char *which)
{
    char command[100], path[200];
    HKEY key;
    SECURITY_ATTRIBUTES inherit = {sizeof inherit, NULL, TRUE};
    STARTUPINFOA startup = {sizeof startup};
    PROCESS_INFORMATION process;
    /* Wine takes the one from this setting, which goes by the name of the program */
    sprintf(command, "G:\\%s.exe", program);
    sprintf(path, "G:\\%s.exe", name);
    CopyFileA(command, path, FALSE);
    sprintf(path, "Software\\Wine\\AppDefaults\\%s.exe\\DllOverrides", name);
    if (!RegCreateKeyExA(HKEY_CURRENT_USER, path, 0, NULL, 0, KEY_ALL_ACCESS, NULL, &key, NULL)) {
        RegSetValueExA(key, "d3dx9_27", 0, REG_SZ, (const BYTE *)which, strlen(which) + 1);
        RegCloseKey(key);
    }
    sprintf(command, "G:\\%s.exe %s d3dx9_27.dll", name, name);
    startup.dwFlags = STARTF_USESTDHANDLES;
    startup.hStdOutput = startup.hStdError = CreateFileA(RESULT ".new", FILE_APPEND_DATA, FILE_SHARE_READ | FILE_SHARE_WRITE, &inherit, OPEN_ALWAYS, 0, NULL);
    if (CreateProcessA(NULL, command, NULL, NULL, TRUE, CREATE_NO_WINDOW, NULL, "G:\\", &startup, &process)) WaitForSingleObject(process.hProcess, 120000);
    CloseHandle(startup.hStdOutput);
}

int WINAPI WinMain(HINSTANCE instance, HINSTANCE previous, LPSTR arguments, int show)
{
    SYSTEMTIME time;
    int i;
    GetSystemTime(&time);
    /* The game starts a second program, and this is only the second one */
    if (!strstr(GetCommandLineA(), "game.dat")) {
        char path[] = "G:\\rotwk\\game.dat game.dat";
        STARTUPINFOA startup = {sizeof startup};
        PROCESS_INFORMATION process;
        if (CreateProcessA("G:\\rotwk\\game.dat", path, NULL, NULL, FALSE, 0, NULL, "G:\\rotwk", &startup, &process)) WaitForSingleObject(process.hProcess, INFINITE);
        return 0;
    }
    out = fopen(RESULT ".new", "w");
    fprintf(out, "started %02d:%02d:%02d.%03d\n", time.wHour, time.wMinute, time.wSecond, time.wMilliseconds);

    measure("new_code", run_functions);
    prepare_animation();
    measure("animation", animate);
    prepare_units();
    measure("units", fight);
    prepare_text();
    measure("text", read_text);
    copy_from = malloc(0x102000), copy_to = malloc(0x102000);
    measure("copying", copy_much);
    for (i = 1; i < 1 << 13; i++) {
        nodes[i].value = i;
        nodes[i].left = 2 * i < 1 << 13 ? &nodes[2 * i] : NULL;
        nodes[i].right = 2 * i + 1 < 1 << 13 ? &nodes[2 * i + 1] : NULL;
    }
    measure("calls", call_much);
    InitializeCriticalSection(&section);
    measure("locks", lock_much);
    mutex = CreateMutexA(NULL, FALSE, NULL);
    measure("mutexes", take_mutex);
    measure("clock", ask_for_time);
    prepare_file();
    measure("small_reads", read_file);
    fclose(out);
    run_another("textures", "microsoft", "native");
    run_another("textures", "wine", "builtin");
    /* Wine's own can't read the description of an effect yet */
    run_another("effects", "microsoft", "native");
    out = fopen(RESULT ".new", "a");
    fprintf(out, "Done\n");
    fclose(out);
    DeleteFileA(RESULT);
    MoveFileA(RESULT ".new", RESULT);
    return 0;
}
