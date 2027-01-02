/*
 * Turns many numbers into whole numbers with the old x87 unit, in each of its ways to round, and writes check
 * numbers of the results to a file. A translator for Arm processors has to give exactly what a PC gives: the
 * game's rules depend on it, and players who get different numbers can't play together. See "What makes the
 * game faster" in docs/DEVELOPMENT.md.
 *
 *   gcc -O2 -o numbers tools/made_up_game/numbers.c                                 # for Linux
 *   i686-w64-mingw32-gcc -O2 -static -o numbers.exe tools/made_up_game/numbers.c    # for Windows, 32 bits
 *   ./numbers tools/made_up_game/numbers.txt       # on a PC, when the tests change: what it has to be
 *   ./numbers results.txt fistp32                  # writes down each number of this test instead
 */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define RANDOM 20000

typedef unsigned long long Bits;

/* Everything that isn't tested is done with whole numbers only, so that the tests are the same everywhere */
static Bits seed = 88172645463325252ULL;

static Bits next_random(void)
{
    seed ^= seed << 13;
    seed ^= seed >> 7;
    seed ^= seed << 17;
    return seed;
}

/* A number with this many bits before the point, in the form that the processor keeps it in */
static Bits make(int size, int negative, Bits digits, int half_way)
{
    Bits result;
    digits &= 0xFFFFFFFFFFFFFULL;
    /* Exactly in the middle between two whole numbers */
    if (half_way && size >= 1 && size <= 52) digits = (digits & ~((1ULL << (53 - size)) - 1)) | 1ULL << (52 - size);
    result = (Bits)(1022 + size) << 52 | digits;
    return negative ? result | 1ULL << 63 : result;
}

static unsigned to_float(Bits number)
{
    int size = (int)(number >> 52 & 0x7FF) - 1023 + 127;
    unsigned sign = (unsigned)(number >> 32) & 0x80000000u;
    if (size >= 255) return sign | 0x7F800000u | ((number & 0xFFFFFFFFFFFFFULL) ? 0x400000u : 0);
    return size <= 0 ? sign | 1 : sign | (unsigned)size << 23 | (unsigned)(number >> 29 & 0x7FFFFF);
}

/* Around each limit, and everything that isn't an ordinary number */
static Bits special[2000];
static int specials;

static void add(Bits number)
{
    special[specials++] = number;
    special[specials++] = number | 1ULL << 63;
}

static void prepare(void)
{
    static const Bits odd[] = {0, 1, 0x000FFFFFFFFFFFFFULL, 0x0010000000000000ULL, 0x7FEFFFFFFFFFFFFFULL, 0x7FF0000000000000ULL,
                               0x7FF0000000000001ULL, 0x7FF8000000000000ULL, 0x7FFFFFFFFFFFFFFFULL, 0x3FDFFFFFFFFFFFFFULL, 0x3FE0000000000001ULL};
    int i, j;
    for (i = 0; i < 11; i++) add(odd[i]);
    for (i = -1; i <= 66; i++) {
        /* A power of two and its neighbors, as a double and as a float, and one half more and less than it */
        for (j = -2; j <= 2; j++) add(make(i, 0, 0, 0) + j), add(make(i, 0, 0, 0) + j * (1LL << 29));
        add(make(i, 0, 0, 1)), add(make(i, 0, ~0ULL, 1));
    }
}

/* What "fld" and "fistp" and their relatives do with one number, rounding as the processor's setting says */
typedef void Convert(const void *value, void *to, const unsigned short *way);

#define MAKE(name, type, load, store, after)                                                                        \
    static void __attribute__((noinline)) name(const void *value, void *to, const unsigned short *way)             \
    {                                                                                                               \
        unsigned short before;                                                                                      \
        __asm__ volatile("fnstcw %0; fldcw %1; " load " %2; " store " %3; " after "fldcw %0"                        \
                         : "=m"(before) : "m"(*way), "m"(*(const type *)value), "m"(*(char *)to) : "memory");       \
    }
#define DROP "fstp %%st(0); "
#define BOTH(name, store, after)                                                                                    \
    MAKE(name##_float, float, "flds", store, after)                                                                 \
    MAKE(name##_double, double, "fldl", store, after)                                                               \
    MAKE(name##_calculated, float, "flds", "fadd %%st(0), %%st(0); " store, after)                                  \
    MAKE(name##_integer, int, "fildl", store, after)

BOTH(fist16, "fists", DROP)
BOTH(fistp16, "fistps", "")
BOTH(fisttp16, "fisttps", "")
BOTH(fist32, "fistl", DROP)
BOTH(fistp32, "fistpl", "")
BOTH(fisttp32, "fisttpl", "")
BOTH(fistp64, "fistpll", "")
BOTH(fisttp64, "fisttpll", "")
BOTH(frndint, "frndint; fstpl", "")
MAKE(copy64, long long, "fildll", "fistpll", "")
MAKE(copy64_truncated, long long, "fildll", "fisttpll", "")

static const struct { const char *name; Convert *from_float, *from_double, *calculated, *from_integer; } tests[] = {
#define LINE(name) {#name, name##_float, name##_double, name##_calculated, name##_integer}
    LINE(fist16), LINE(fistp16), LINE(fisttp16), LINE(fist32), LINE(fistp32), LINE(fisttp32), LINE(fistp64), LINE(fisttp64), LINE(frndint),
};

static const char *const ways[] = {"nearest", "down", "up", "to_zero"};
static const int precisions[] = {0, 2, 3}; /* 24, 53 and 64 bits */

static FILE *out;
static const char *details;

static unsigned run(Convert *convert, const void *value, int way, int precision, const char *title, Bits shown)
{
    unsigned short setting = 0x7F | precision << 8 | way << 10;
    unsigned parts[2] = {0x55555555, 0x55555555};
    convert(value, parts, &setting);
    if (details && !strcmp(details, title)) fprintf(out, "%s %s %d %08x%08x: %08x%08x\n", title, ways[way], precision, (unsigned)(shown >> 32), (unsigned)shown, parts[1], parts[0]);
    return (parts[0] ^ parts[1] * 16777619u) * 2654435761u;
}

int main(int count, char **arguments)
{
    int test, way, i, j;
    if (count < 2 || !(out = fopen(arguments[1], "wb"))) return 1;
    if (count > 2) details = arguments[2];
    prepare();
    for (test = 0; test < (int)(sizeof tests / sizeof *tests); test++) {
        for (way = 0; way < 4; way++) {
            unsigned results[4] = {0}, copied[2] = {0};
            for (i = 0; i < specials + RANDOM; i++) {
                Bits random = next_random(), value = i < specials ? special[i] : make((int)(random % 70) - 2, random >> 8 & 1, next_random(), i % 5 == 0);
                unsigned small = to_float(value);
                int whole = (int)next_random() >> (i % 32);
                long long large = (long long)next_random() >> (i % 64);
                for (j = 0; j < 3; j++) {
                    results[0] = results[0] * 31 + run(tests[test].from_float, &small, way, precisions[j], tests[test].name, small);
                    results[1] = results[1] * 31 + run(tests[test].from_double, &value, way, precisions[j], tests[test].name, value);
                    results[2] = results[2] * 31 + run(tests[test].calculated, &small, way, precisions[j], tests[test].name, small);
                    results[3] = results[3] * 31 + run(tests[test].from_integer, &whole, way, precisions[j], tests[test].name, whole);
                    copied[0] = copied[0] * 31 + run(copy64, &large, way, precisions[j], "copy64", large);
                    copied[1] = copied[1] * 31 + run(copy64_truncated, &large, way, precisions[j], "copy64_truncated", large);
                }
            }
            if (details) continue;
            fprintf(out, "%s %s %08x %08x %08x %08x\n", tests[test].name, ways[way], results[0], results[1], results[2], results[3]);
            if (!test) fprintf(out, "copy64 %s %08x %08x\n", ways[way], copied[0], copied[1]);
        }
    }
    fprintf(out, "Done\n");
    return fclose(out);
}
