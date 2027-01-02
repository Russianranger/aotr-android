/*
 * Loads the BFME2 Accelerator into the game: see "The BFME2 Accelerator" in docs/DEVELOPMENT.md. Like its maker's own
 * loader, it has a new thread in the game load the library, which does the rest.
 */
#include "helper.h"

/* The add-on recognizes the game by the first two of its libraries, and changes calls to the third one */
static const char *needed[] = {"msvcr71.dll", "mss32.dll", "d3dx9_27.dll"};
#define NEEDED (int)(sizeof needed / sizeof *needed)

static int count_needed(void)
{
    MODULEENTRY32 entry = {sizeof entry};
    BOOL more;
    int i, count = 0;
    HANDLE list = CreateToolhelp32Snapshot(TH32CS_SNAPMODULE | TH32CS_SNAPMODULE32, game_id);
    if (list == INVALID_HANDLE_VALUE) return 0;
    for (more = Module32First(list, &entry); more; more = Module32Next(list, &entry)) {
        for (i = 0; i < NEEDED; i++) if (!_stricmp(entry.szModule, needed[i])) count++;
    }
    CloseHandle(list);
    return count;
}

static void load(const char *library)
{
    HANDLE thread;
    DWORD result = 0;
    SIZE_T size = strlen(library) + 1;
    void *name = VirtualAllocEx(game, NULL, size, MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE);
    /* kernel32.dll is in the same place in all programs */
    void *function = (void *)GetProcAddress(GetModuleHandleA("kernel32.dll"), "LoadLibraryA");
    if (!name || !WriteProcessMemory(game, name, library, size, NULL)) note("The add-on's name can't be written: %lu", GetLastError());
    else if (!(thread = CreateRemoteThread(game, NULL, 0, (LPTHREAD_START_ROUTINE)function, name, 0, NULL))) note("The game gets no new thread: %lu", GetLastError());
    else if (WaitForSingleObject(thread, 30000) != WAIT_OBJECT_0) note("The add-on takes too long to load");
    else if (!GetExitCodeThread(thread, &result) || !result) note("The game can't load the add-on");
    else note("The add-on is in the game");
}

void accelerate(void)
{
    int i, found = 0;
    for (i = 0; i < 300 && (found = count_needed()) < NEEDED && WaitForSingleObject(game, 100) == WAIT_TIMEOUT; i++);
    note("The game has %d of %d libraries for the add-on", found, NEEDED);
    /* As long as its maker's loader waits, so that the game is through with its first steps */
    if (WaitForSingleObject(game, 800) == WAIT_TIMEOUT) load(own_file("bfme2_accel.dll"));
}
