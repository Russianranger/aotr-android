#!/usr/bin/env python3
"""Shows the steps of the small program inside an installer made with Inno Setup 6.1 (its [Code] section).

  python3 tools/installers/show_code.py installer.exe [part of a name ...]

The mod's installer writes most of its registry values from there, and not from its lists. Our app has to know them:
see GameRegistry. So look at this again when a new version of the mod comes out. Anything that looks like a serial
number is left out. Don't publish the result: it belongs to the mod team.
"""
import lzma
import re
import struct
import sys
import zlib

KINDS = {0: "return", 1: "U8", 2: "S8", 3: "U16", 4: "S16", 5: "U32", 6: "S32", 7: "Single", 8: "Double", 9: "Extended", 10: "String",
         11: "Record", 12: "Array", 13: "Pointer", 14: "PChar", 15: "Resource", 16: "Variant", 17: "S64", 18: "Char", 19: "WideString",
         20: "WideChar", 21: "ProcPtr", 22: "StaticArray", 23: "Set", 24: "Currency", 25: "Class", 26: "Interface",
         27: "NotificationVariant", 28: "UnicodeString"}
NUMBERS = {"U16": "<H", "S16": "<h", "U32": "<I", "S32": "<i", "Class": "<i", "Interface": "<i", "S64": "<q", "Double": "<d",
           "Currency": "<d", "Single": "<f"}
CALCULATIONS = ["+", "-", "*", "/", "mod", "shl", "shr", "and", "or", "xor"]
COMPARISONS = [">=", "<=", ">", "<", "<>", "=", "in", "is"]


def read_code(program):
    """The compiled program, from the first of the installer's packed lists."""
    at = -1
    while True:
        at = program.index(b"rDlPtS\xcd\xe6\xd7\x7b\x0b\x2a", at + 1)
        if zlib.crc32(program[at:at + 40]) == struct.unpack_from("<I", program, at + 40)[0]:
            break
    start = struct.unpack_from("<I", program, at + 32)[0]
    size = struct.unpack_from("<I", program, start + 68)[0]
    # In pieces of 4,096 bytes, each after its own checksum
    position = start + 73
    packed = b"".join(program[position + i + 4:position + min(i + 4100, size)] for i in range(0, size, 4100))
    settings, dictionary = struct.unpack_from("<BI", packed)
    lists = lzma.LZMADecompressor(lzma.FORMAT_RAW, filters=[
        {"id": lzma.FILTER_LZMA1, "dict_size": dictionary, "lc": settings % 9, "lp": settings // 9 % 5, "pb": settings // 45}]).decompress(packed[5:])
    # It comes after 30 texts about the installer and three longer ones, such as the license
    position = 0
    for _ in range(33):
        position += 4 + struct.unpack_from("<I", lists, position)[0]
    length = struct.unpack_from("<I", lists, position)[0]
    return lists[position + 4:position + 4 + length]


class Code:
    """Reads the format of RemObjects Pascal Script, which Inno Setup uses: https://github.com/remobjects/pascalscript"""

    def __init__(self, data):
        self.data, self.position, self.types, self.procedures = data, 0, [], []
        if self.take(4) != b"IFPS":
            raise ValueError("This isn't a compiled program")
        build, types, procedures, *_ = [self.number() for _ in range(6)]
        for _ in range(types):
            code = self.byte()
            kind, size = KINDS.get(code & 127, code & 127), None
            if kind in ("Class", "ProcPtr"):
                self.take(self.number())
            elif kind == "Interface":
                self.take(16)
            elif kind == "Set":
                size = self.number()
            elif kind == "StaticArray":
                self.take(12 if build > 22 else 8)
            elif kind == "Array":
                self.number()
            elif kind == "Record":
                self.take(4 * self.number())
            if code & 128:
                self.take(self.number())
            self.types.append((kind, size))
            if build >= 21:
                self.skip_attributes()
        for _ in range(procedures):
            flags = self.byte()
            if flags & 1:
                name = self.take(self.byte()).decode("latin-1")
                if flags & 3 == 3:
                    self.take(self.number())
                self.procedures.append((name, None, None))
            else:
                place = self.number(), self.number()
                name = ""
                if flags & 2:
                    name = self.take(self.number()).decode("latin-1")
                    self.take(self.number())
                self.procedures.append((name, *place))
            if flags & 4:
                self.skip_attributes()

    def take(self, count):
        self.position += count
        return self.data[self.position - count:self.position]

    def byte(self):
        return self.take(1)[0]

    def number(self):
        return struct.unpack("<I", self.take(4))[0]

    def skip_attributes(self):
        for _ in range(self.number()):
            self.take(self.number())
            for _ in range(self.number()):
                self.value(self.number())

    def value(self, number):
        kind, size = self.types[number]
        if kind in ("U8", "S8"):
            return self.byte()
        if kind in NUMBERS:
            return struct.unpack(NUMBERS[kind], self.take(struct.calcsize(NUMBERS[kind])))[0]
        if kind == "Char":
            return repr(chr(self.byte()))
        if kind == "WideChar":
            return repr(self.take(2).decode("utf-16le"))
        if kind == "ProcPtr":
            return f"procedure {self.number()}"
        if kind == "Extended":
            return self.take(10).hex()
        if kind in ("String", "PChar"):
            return repr(self.take(self.number()).decode("latin-1"))
        if kind in ("WideString", "UnicodeString"):
            return repr(self.take(2 * self.number()).decode("utf-16le"))
        if kind == "Set":
            return self.take((size + 7) // 8).hex()
        raise ValueError(f"A value of the type {kind}")

    def operand(self):
        kind = self.byte()
        if kind == 0:
            number = self.number()
            if number < 0x40000000:
                return f"global{number}"
            number -= 0x60000000
            return f"argument{-number}" if number < 0 else f"local{number}"
        if kind == 1:
            return self.value(self.number())
        return f"[{self.number():x}.{self.number()}]"

    def steps(self, start, length):
        """The instructions of one procedure, as text with their positions."""
        self.position = start
        while self.position < start + length:
            at, code = self.position - start, self.byte()

            def target():
                return (self.position - start + jump) & 0xffffffff
            if code == 0:
                text = f"{self.operand()} := {self.operand()}"
            elif code == 1:
                sign = CALCULATIONS[self.byte()]
                text = f"{self.operand()} {sign}= {self.operand()}"
            elif code in (2, 3):
                text = f"push {'variable ' if code == 3 else ''}{self.operand()}"
            elif code == 5:
                number = self.number()
                text = f"call {self.procedures[number][0] or number}"
            elif code == 6:
                jump = self.number()
                text = f"go to {target()}"
            elif code in (7, 8):
                jump = self.number()
                text = f"if {'' if code == 7 else 'not '}{self.operand()} go to {target()}"
            elif code == 10:
                text = f"set type {self.number()} {self.number()}"
            elif code == 11:
                text = f"push {self.types[self.number()][0]}"
            elif code == 12:
                sign = COMPARISONS[self.byte()]
                text = f"{self.operand()} := {self.operand()} {sign} {self.operand()}"
            elif code in (13, 15, 16, 23, 24):
                text = f"{ {13: 'call', 15: 'not', 16: 'minus', 23: 'increase', 24: 'decrease'}[code]} {self.operand()}"
            elif code in (14, 22):
                text = f"pointer {self.operand()} := {self.operand()}"
            elif code == 17:
                operand = self.operand()
                text = f"flag := {'not ' if self.byte() else ''}{operand}"
            elif code == 18:
                jump = self.number()
                text = f"if flag go to {target()}"
            elif code == 19:
                text = f"try {self.number()} {self.number()} {self.number()} {self.number()}"
            elif code == 20:
                text = f"end try {self.byte()}"
            elif code in (4, 9, 21, 255):
                text = {4: "pop", 9: "return", 21: "pop type", 255: "nothing"}[code]
            else:
                yield f"{at:5} unknown instruction {code}"
                return
            yield f"{at:5} {text}"


def hide(text):
    return re.sub(r"[0-9A-Za-z]{10,}", lambda word: word[0] if word[0].isalpha() or word[0].isdigit() else f"({len(word[0])} letters and digits)", text)


def show(program, *wanted):
    code = Code(read_code(program))
    lines = []
    for number, (name, start, length) in enumerate(code.procedures):
        if start is not None and (not wanted or any(part.lower() in name.lower() for part in wanted)):
            lines += ["", f"== {number} {name}", *map(hide, code.steps(start, length))]
    return "\n".join(lines) + "\n"


if __name__ == "__main__":
    with open(sys.argv[1], "rb") as file:
        print(show(file.read(), *sys.argv[2:]))
