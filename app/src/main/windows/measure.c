/*
 * Starts the game and notes what keeps it busy, for the log: see "What keeps the game busy" in
 * docs/DEVELOPMENT.md. Up to 50 times a second it looks where the game's busiest thread is in the program's code.
 * For that it stops the thread for a moment. It changes nothing in the game.
 *
 *   i686-w64-mingw32-gcc -O2 -mwindows -static -o measure.exe app/src/main/windows/measure.c
 *   measure.exe G:\rotwk\lotrbfme2ep1.exe -mod G:\aotr
 *
 * It writes to measured.txt in its own folder. Each half minute looks like this:
 *
 *   18:20:30 UTC, thread 178: 1343 looks, busy 97% of the time. Each look took 0.2 ms, the longest 1.1
 *   game.dat 902: 1a4770*31 163310*29 ...
 *   msvcr71.dll 40: 9f20(strncmp)*12 ... called from 5a1b2c*9 ...
 *
 * The numbers with a star are places in the code and how often the thread was there. They count from the start of
 * the file that the line names, in steps of 16 bytes. A name in brackets is the function that starts shortly before.
 * Places after "called from" are in game.dat, and exact.
 */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <windows.h>
#include <tlhelp32.h>

#define GAME "game.dat"
#define PART_MS 30000
/* For each millisecond that the game had to wait, leave it alone for at least this many */
#define PAUSE 25
#define MOST_LOOKS 4000
#define MOST_MODULES 200
#define MOST_THREADS 300
#define MOST_BYTES (400 << 10)

typedef struct { DWORD place, caller; } Look;
typedef struct { char name[64]; DWORD start, size; int looks; } Module;
typedef struct { DWORD id; HANDLE handle; ULONGLONG used; } Thread;
typedef struct { DWORD place; int times; } Count;
typedef struct { DWORD place; const char *name; } Function;
typedef struct { char name[64]; Function *functions; int count; } Library;

static FILE *out;
static DWORD game_id;
static HANDLE game;
static Look looks[MOST_LOOKS];
static Module modules[MOST_MODULES];
static Thread threads[MOST_THREADS];
static Library libraries[MOST_MODULES];
static int look_count, module_count, thread_count, library_count;
/* The game's own file as it is in memory, to recognize addresses that come after a call */
static BYTE *image;
static DWORD image_start, image_size;

static double now(void)
{
    LARGE_INTEGER frequency, counter;
    QueryPerformanceFrequency(&frequency);
    QueryPerformanceCounter(&counter);
    return counter.QuadPart * 1000.0 / frequency.QuadPart;
}

static DWORD find_game(void)
{
    PROCESSENTRY32 entry = {sizeof entry};
    DWORD id = 0;
    BOOL more;
    HANDLE list = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
    for (more = Process32First(list, &entry); more && !id; more = Process32Next(list, &entry)) {
        if (!_stricmp(entry.szExeFile, GAME)) id = entry.th32ProcessID;
    }
    CloseHandle(list);
    return id;
}

/* How long the thread has kept the processor busy, in milliseconds */
static ULONGLONG used(HANDLE thread)
{
    FILETIME start, end;
    ULARGE_INTEGER kernel, user;
    if (!GetThreadTimes(thread, &start, &end, (FILETIME *)&kernel, (FILETIME *)&user)) return 0;
    return (kernel.QuadPart + user.QuadPart) / 10000;
}

/* The one that did the most since the last time */
static Thread *find_busiest(void)
{
    THREADENTRY32 entry = {sizeof entry};
    Thread *best = NULL;
    ULONGLONG most = 0;
    BOOL more;
    int i;
    HANDLE list = CreateToolhelp32Snapshot(TH32CS_SNAPTHREAD, 0);
    for (more = Thread32First(list, &entry); more; more = Thread32Next(list, &entry)) {
        ULONGLONG total;
        if (entry.th32OwnerProcessID != game_id) continue;
        for (i = 0; i < thread_count && threads[i].id != entry.th32ThreadID; i++);
        if (i == MOST_THREADS) continue;
        if (i == thread_count) {
            threads[i].id = entry.th32ThreadID;
            threads[i].handle = OpenThread(THREAD_SUSPEND_RESUME | THREAD_GET_CONTEXT | THREAD_QUERY_INFORMATION, FALSE, entry.th32ThreadID);
            threads[i].used = 0;
            thread_count++;
        }
        total = used(threads[i].handle);
        if (threads[i].handle && (!best || total - threads[i].used > most)) {
            most = total - threads[i].used;
            best = &threads[i];
        }
        threads[i].used = total;
    }
    CloseHandle(list);
    return best;
}

static void read_image(const char *path)
{
    IMAGE_DOS_HEADER first;
    IMAGE_NT_HEADERS32 header;
    IMAGE_SECTION_HEADER section;
    FILE *file = fopen(path, "rb");
    int i;
    if (!file) return;
    if (fread(&first, sizeof first, 1, file) && !fseek(file, first.e_lfanew, SEEK_SET) && fread(&header, sizeof header, 1, file)
        && header.Signature == IMAGE_NT_SIGNATURE && header.OptionalHeader.SizeOfImage < 100 << 20) {
        image = calloc(1, header.OptionalHeader.SizeOfImage);
        for (i = 0; image && i < header.FileHeader.NumberOfSections; i++) {
            fseek(file, first.e_lfanew + 24 + header.FileHeader.SizeOfOptionalHeader + i * sizeof section, SEEK_SET);
            if (!fread(&section, sizeof section, 1, file)) break;
            if (section.VirtualAddress >= header.OptionalHeader.SizeOfImage || section.SizeOfRawData > header.OptionalHeader.SizeOfImage - section.VirtualAddress) continue;
            fseek(file, section.PointerToRawData, SEEK_SET);
            fread(image + section.VirtualAddress, 1, section.SizeOfRawData, file);
        }
        image_size = header.OptionalHeader.SizeOfImage;
    }
    fclose(file);
}

static void list_modules(void)
{
    MODULEENTRY32 entry = {sizeof entry};
    BOOL more;
    HANDLE list = CreateToolhelp32Snapshot(TH32CS_SNAPMODULE | TH32CS_SNAPMODULE32, game_id);
    int count = 0;
    if (list == INVALID_HANDLE_VALUE) return;
    for (more = Module32First(list, &entry); more && count < MOST_MODULES; more = Module32Next(list, &entry)) {
        Module *module = &modules[count++];
        snprintf(module->name, sizeof module->name, "%.60s", entry.szModule);
        module->start = (DWORD)(ULONG_PTR)entry.modBaseAddr;
        module->size = entry.modBaseSize;
        if (!image && !_stricmp(entry.szModule, GAME)) {
            image_start = module->start;
            read_image(entry.szExePath);
        }
    }
    CloseHandle(list);
    if (count) module_count = count;
}

static Module *find_module(DWORD place)
{
    int i;
    for (i = 0; i < module_count; i++) if (place - modules[i].start < modules[i].size) return &modules[i];
    return NULL;
}

static int by_address(const void *a, const void *b)
{
    DWORD first = ((const Function *)a)->place, second = ((const Function *)b)->place;
    return first < second ? -1 : first > second;
}

/* Reads which functions a library offers, and where they are */
static void read_functions(const Module *module, Library *library)
{
    BYTE header[4096], *table;
    const IMAGE_NT_HEADERS32 *found;
    const IMAGE_DATA_DIRECTORY *where;
    const IMAGE_EXPORT_DIRECTORY *list;
    const DWORD *names, *places;
    const WORD *numbers;
    SIZE_T done;
    DWORD i, start, size;
    if (!ReadProcessMemory(game, (void *)(ULONG_PTR)module->start, header, sizeof header, &done)) return;
    found = (const IMAGE_NT_HEADERS32 *)(header + (((const IMAGE_DOS_HEADER *)header)->e_lfanew & 0xFFF));
    if ((const BYTE *)(found + 1) > header + sizeof header || found->Signature != IMAGE_NT_SIGNATURE) return;
    where = &found->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_EXPORT];
    start = where->VirtualAddress, size = where->Size;
    if (size < sizeof *list || size > 4 << 20 || !(table = malloc(size + 1))) return;
    table[size] = 0;
    list = (const IMAGE_EXPORT_DIRECTORY *)table;
#define INSIDE(place, length) ((place) >= start && (place) - start < size && (ULONGLONG)(length) <= size - ((place) - start))
    if (ReadProcessMemory(game, (void *)(ULONG_PTR)(module->start + start), table, size, &done) && INSIDE(list->AddressOfNames, list->NumberOfNames * 4ULL)
        && INSIDE(list->AddressOfNameOrdinals, list->NumberOfNames * 2ULL) && INSIDE(list->AddressOfFunctions, list->NumberOfFunctions * 4ULL)
        && (library->functions = calloc(list->NumberOfNames + 1, sizeof(Function)))) {
        names = (const DWORD *)(table + (list->AddressOfNames - start));
        numbers = (const WORD *)(table + (list->AddressOfNameOrdinals - start));
        places = (const DWORD *)(table + (list->AddressOfFunctions - start));
        for (i = 0; i < list->NumberOfNames; i++) {
            if (!INSIDE(names[i], 1) || numbers[i] >= list->NumberOfFunctions) continue;
            library->functions[library->count].name = (const char *)table + (names[i] - start);
            library->functions[library->count++].place = places[numbers[i]];
        }
        qsort(library->functions, library->count, sizeof(Function), by_address);
        return;
    }
    free(table);
}

/* The name of the function around a place, if one starts shortly before it */
static const char *name_function(const Module *module, DWORD place)
{
    const Function *best = NULL;
    int i;
    for (i = 0; i < library_count && strcmp(libraries[i].name, module->name); i++);
    if (i == MOST_MODULES) return NULL;
    if (i == library_count) {
        strcpy(libraries[library_count++].name, module->name);
        read_functions(module, &libraries[i]);
    }
    for (int j = 0; j < libraries[i].count && libraries[i].functions[j].place <= (place | 15); j++) best = &libraries[i].functions[j];
    return best && place < best->place + 512 ? best->name : NULL;
}

static int comes_after_call(DWORD address)
{
    DWORD offset = address - image_start;
    const BYTE *code = image + offset;
    if (offset < 0x1000 || offset >= image_size) return 0;
    if (code[-5] == 0xE8 && offset + *(const LONG *)(code - 4) < image_size) return 1;
    return (code[-2] == 0xFF && (code[-1] & 0x38) == 0x10) || (code[-3] == 0xFF && (code[-2] & 0x38) == 0x10)
        || (code[-6] == 0xFF && (code[-5] & 0x38) == 0x10) || (code[-7] == 0xFF && (code[-6] & 0x38) == 0x10);
}

/* Where the game called the library that runs now: the first such address on the thread's stack */
static DWORD find_caller(DWORD stack)
{
    DWORD words[256];
    SIZE_T size, done = 0;
    unsigned i;
    if (!image) return 0;
    for (size = sizeof words; size >= 64 && !done; size /= 2) ReadProcessMemory(game, (void *)(ULONG_PTR)stack, words, size, &done);
    for (i = 0; i < done / 4; i++) if (comes_after_call(words[i])) return words[i];
    return 0;
}

static int by_times(const void *a, const void *b) { return ((const Count *)b)->times - ((const Count *)a)->times; }
static int by_place(const void *a, const void *b)
{
    DWORD first = ((const Count *)a)->place, second = ((const Count *)b)->place;
    return first < second ? -1 : first > second;
}

/* Puts the same places together and writes them, the most frequent ones first */
static void write_places(const Module *names, Count *counts, int count, int most)
{
    int i, different = 0;
    qsort(counts, count, sizeof *counts, by_place);
    for (i = 0; i < count; i++) {
        if (different && counts[different - 1].place == counts[i].place) counts[different - 1].times++;
        else counts[different++] = counts[i];
    }
    qsort(counts, different, sizeof *counts, by_times);
    for (i = 0; i < different && i < most; i++) {
        const char *name = names ? name_function(names, counts[i].place) : NULL;
        if (name) fprintf(out, " %lx(%.60s)*%d", counts[i].place, name, counts[i].times);
        else fprintf(out, " %lx*%d", counts[i].place, counts[i].times);
    }
    if (different > most) fprintf(out, " and %d other places", different - most);
}

static void write_part(const Thread *thread, double length, double stopped, double longest)
{
    static Count counts[MOST_LOOKS];
    int i, j, count, known = 0, most = ftell(out) > MOST_BYTES ? 0 : 1000;
    SYSTEMTIME time;
    if (!look_count) return;
    GetSystemTime(&time);
    fprintf(out, "%02d:%02d:%02d UTC, thread %lx: %d looks, busy %d%% of the time. Each look took %.2f ms, the longest %.1f\n", time.wHour, time.wMinute,
            time.wSecond, thread->id, look_count, (int)(100 * (used(thread->handle) - thread->used) / length), stopped / look_count, longest);
    for (i = 0; i < module_count; i++) modules[i].looks = 0;
    for (i = 0; i < look_count; i++) {
        Module *module = find_module(looks[i].place);
        if (module) module->looks++, known++;
    }
    for (;;) {
        Module *next = NULL;
        for (i = 0; i < module_count; i++) if (modules[i].looks > (next ? next->looks : 0)) next = &modules[i];
        if (!next) break;
        fprintf(out, "%s %d:", next->name, next->looks);
        for (i = count = 0; i < look_count; i++) if (find_module(looks[i].place) == next) {
            counts[count].place = (looks[i].place - next->start) & ~15;
            counts[count++].times = 1;
        }
        write_places(next->start == image_start ? NULL : next, counts, count, most);
        for (i = j = 0; i < look_count; i++) if (looks[i].caller && find_module(looks[i].place) == next) {
            counts[j].place = looks[i].caller - image_start;
            counts[j++].times = 1;
        }
        if (j) fprintf(out, " called from"), write_places(NULL, counts, j, most / 5);
        fprintf(out, "\n");
        next->looks = 0;
    }
    if (known < look_count) fprintf(out, "elsewhere %d\n", look_count - known);
    fflush(out);
    look_count = 0;
}

/* Looks at the game until it ends */
static void watch(void)
{
    double start, length = 2000, stopped = 0, longest = 0, took = 0;
    Thread *thread;
    /* While it starts, it has other things to do. After that comes a short part, to see which thread does the work */
    WaitForSingleObject(game, 3000);
    thread = find_busiest();
    list_modules();
    start = now();
    while (WaitForSingleObject(game, 10 + rand() % 21 + (DWORD)(PAUSE * took)) == WAIT_TIMEOUT) {
        CONTEXT context = {0};
        double before = now();
        context.ContextFlags = CONTEXT_CONTROL;
        if (thread && look_count < MOST_LOOKS && SuspendThread(thread->handle) != (DWORD)-1) {
            if (GetThreadContext(thread->handle, &context)) {
                Look *look = &looks[look_count++];
                look->place = context.Eip;
                look->caller = context.Eip - image_start < image_size ? 0 : find_caller(context.Esp);
            }
            ResumeThread(thread->handle);
            took = now() - before;
            stopped += took;
            if (took > longest) longest = took;
        }
        if (before - start > length) {
            list_modules();
            if (thread) write_part(thread, before - start, stopped, longest);
            thread = find_busiest();
            look_count = 0;
            start = now();
            length = PART_MS;
            stopped = longest = 0;
        }
    }
    if (thread) write_part(thread, now() - start, stopped, longest);
}

int WINAPI WinMain(HINSTANCE instance, HINSTANCE previous, LPSTR command, int show)
{
    STARTUPINFOA startup = {sizeof startup};
    PROCESS_INFORMATION process;
    char path[MAX_PATH], folder[MAX_PATH], program[MAX_PATH], *end;
    DWORD result = 1;
    int i;
    GetModuleFileNameA(NULL, path, sizeof path - 20);
    strcpy(strrchr(path, '\\') + 1, "measured.txt");
    out = fopen(path, "w");
    if (!out || sscanf(command, *command == '"' ? "\"%259[^\"]" : "%259s", program) != 1) return 1;
    strcpy(folder, program);
    if ((end = strrchr(folder, '\\'))) *end = 0;
    if (!CreateProcessA(program, command, NULL, NULL, FALSE, 0, NULL, end ? folder : NULL, &startup, &process)) {
        fprintf(out, "%s doesn't start: %lu\n", program, GetLastError());
        return 1;
    }
    /* The program that was started only opens the real one */
    while (!(game_id = find_game()) && WaitForSingleObject(process.hProcess, 200) == WAIT_TIMEOUT);
    for (i = 0; i < 50 && !game_id; i++) Sleep(200), game_id = find_game();
    game = game_id ? OpenProcess(SYNCHRONIZE | PROCESS_QUERY_INFORMATION | PROCESS_VM_READ, FALSE, game_id) : NULL;
    if (game) watch();
    fclose(out);
    WaitForSingleObject(process.hProcess, INFINITE);
    GetExitCodeProcess(process.hProcess, &result);
    return result;
}
