#!/usr/bin/env python3
"""Writes a C file with thousands of different functions, for the test "new_code" in speed.c: how long it
takes to translate code that hasn't run before.
"""
import random

COUNT = 6000
random.seed(1)
print("#include <math.h>\n")
for number in range(COUNT):
    lines = []
    for _ in range(random.randint(8, 24)):
        a, b, c = random.sample(range(16), 3)
        k = random.randint(1, 1 << 20)
        lines.append(random.choice((
            f"n = n * {k | 1} + (n >> {k % 13 + 1});",
            f"if (n & {1 << k % 16}) n ^= {k}; else n += {k};",
            f"v[{a}] = v[{b}] * {k % 100}.5f + v[{c}];",
            f"if (v[{a}] > v[{b}]) v[{c}] = v[{a}] - {k % 50}.25f;",
            f"n += (int)v[{a}] & {k % 255 + 1};",
            f"switch (n & 3) {{ case 0: n += {k}; break; case 1: n -= {k % 77}; break; case 2: n ^= {k % 999}; break; }}",
            f"v[{a}] = (float)(n & 1023) / {k % 30 + 2}.0f;",
        )))
    print(f"static int f{number}(int n, float *v)\n{{\n    " + "\n    ".join(lines) + "\n    return n;\n}\n")
print(f"const int function_count = {COUNT};")
print(f"int (*const functions[{COUNT}])(int, float *) = {{")
for start in range(0, COUNT, 12):
    print("    " + ", ".join(f"f{number}" for number in range(start, min(start + 12, COUNT))) + ",")
print("};")
