/*
 * Stays beside the game and helps it: see "Our Windows program" in docs/DEVELOPMENT.md. It starts the game with the
 * rest of its command line. The first word says what else to do:
 *
 *   helper.exe accelerate,measure G:\rotwk\lotrbfme2ep1.exe -mod G:\aotr
 *
 * "accelerate" loads the BFME2 Accelerator into the game, see accelerate.c, and "measure" notes what keeps the game
 * busy, see measure.c. What happened is in helper.txt, in its own folder. tools/build_helper.sh compiles it.
 */
#include <stdarg.h>
#include "helper.h"

DWORD game_id;
HANDLE game;
static FILE *notes;

const char *own_file(const char *name)
{
    static char path[MAX_PATH];
    GetModuleFileNameA(NULL, path, sizeof path - 32);
    strcpy(strrchr(path, '\\') + 1, name);
    return path;
}

void note(const char *format, ...)
{
    SYSTEMTIME time;
    va_list values;
    if (!notes) return;
    GetSystemTime(&time);
    fprintf(notes, "%02d:%02d:%02d UTC: ", time.wHour, time.wMinute, time.wSecond);
    va_start(values, format);
    vfprintf(notes, format, values);
    va_end(values);
    fputc('\n', notes);
    /* The session can end at any moment */
    fflush(notes);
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

int WINAPI WinMain(HINSTANCE instance, HINSTANCE previous, LPSTR command, int show)
{
    STARTUPINFOA startup = {sizeof startup};
    PROCESS_INFORMATION process;
    char what[64], folder[MAX_PATH], program[MAX_PATH], *end;
    DWORD result = 1;
    int i;
    notes = fopen(own_file("helper.txt"), "w");
    if (sscanf(command, "%63s", what) != 1) return 1;
    command += strlen(what);
    command += strspn(command, " ");
    if (sscanf(command, *command == '"' ? "\"%259[^\"]" : "%259s", program) != 1) return 1;
    strcpy(folder, program);
    if ((end = strrchr(folder, '\\'))) *end = 0;
    if (!CreateProcessA(program, command, NULL, NULL, FALSE, 0, NULL, end ? folder : NULL, &startup, &process)) {
        note("%s doesn't start: %lu", program, GetLastError());
        return 1;
    }
    /* The program that was started only opens the real one */
    while (!(game_id = find_game()) && WaitForSingleObject(process.hProcess, 200) == WAIT_TIMEOUT);
    for (i = 0; i < 50 && !game_id; i++) Sleep(200), game_id = find_game();
    game = game_id ? OpenProcess(PROCESS_ALL_ACCESS, FALSE, game_id) : NULL;
    if (game) {
        note("The game runs as %lx", game_id);
        if (strstr(what, "accelerate")) accelerate();
        if (strstr(what, "measure")) measure();
        WaitForSingleObject(game, INFINITE);
        GetExitCodeProcess(game, &result);
        note("The game ended with %lx", result);
    }
    else note(GAME " isn't there: %lu", GetLastError());
    WaitForSingleObject(process.hProcess, INFINITE);
    GetExitCodeProcess(process.hProcess, &result);
    return result;
}
