/*
 * Starts the made-up battle like the game's own starter, and loads an add-on into it. It does that like the loader
 * of the BFME2 Accelerator: it waits until game.dat runs, and then has a new thread in there load the library.
 *
 * It looks up what to do in battle.cfg on drive G. The first line is for battle.c, and the second one, if there is
 * one, is the add-on's library:
 *
 *   600 8000 10 addon
 *   G:\addon\bfme2_accel.dll
 */
#include <stdio.h>
#include <string.h>
#include <windows.h>

static const char *load_into(HANDLE program, const char *library)
{
    HANDLE thread;
    DWORD result = 0;
    SIZE_T size = strlen(library) + 1;
    void *name = VirtualAllocEx(program, NULL, size, MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE);
    if (!name || !WriteProcessMemory(program, name, library, size, NULL)) return "its name can't be written";
    /* kernel32.dll is in the same place in all programs */
    thread = CreateRemoteThread(program, NULL, 0, (LPTHREAD_START_ROUTINE)(void *)GetProcAddress(GetModuleHandleA("kernel32.dll"), "LoadLibraryA"), name, 0, NULL);
    if (!thread) return "there can't be a new thread";
    WaitForSingleObject(thread, 20000);
    GetExitCodeThread(thread, &result);
    return result ? NULL : "it can't be loaded";
}

static int fails(const char *what, const char *why)
{
    FILE *out = fopen("G:\\battle.txt", "w");
    if (out) {
        fprintf(out, "%s: %s (%lu)\n", what, why, GetLastError());
        fclose(out);
    }
    return 1;
}

int WINAPI WinMain(HINSTANCE instance, HINSTANCE previous, LPSTR command, int show)
{
    STARTUPINFOA startup = {sizeof startup};
    PROCESS_INFORMATION process;
    char folder[MAX_PATH], program[MAX_PATH], line[256], arguments[600], library[MAX_PATH] = "";
    const char *problem;
    FILE *file = fopen("G:\\battle.cfg", "r");
    if (!file || !fgets(line, sizeof line, file)) return fails("Starter", "battle.cfg is missing");
    if (fgets(library, sizeof library, file)) library[strcspn(library, "\r\n")] = 0;
    fclose(file);
    line[strcspn(line, "\r\n")] = 0;

    GetModuleFileNameA(NULL, folder, sizeof folder);
    *strrchr(folder, '\\') = 0;
    snprintf(program, sizeof program, "%s\\game.dat", folder);
    snprintf(arguments, sizeof arguments, "\"%s\" -mod G:\\aotr %s", program, line);
    if (!CreateProcessA(program, arguments, NULL, NULL, FALSE, 0, NULL, folder, &startup, &process)) return fails("Starter", "game.dat can't be started");
    if (library[0]) {
        /* By then, the program has its own libraries */
        Sleep(800);
        problem = load_into(process.hProcess, library);
        if (problem) return fails("Add-on", problem);
    }
    WaitForSingleObject(process.hProcess, INFINITE);
    return 0;
}
