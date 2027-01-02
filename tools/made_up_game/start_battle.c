/*
 * Starts the made-up battle like the game's own starter. What to do is in battle.cfg on drive G. Its first line is
 * for battle.c. The others change the BFME2 Accelerator, which our app loads into the battle a moment later: "library"
 * puts another build of it in place, and the rest are its settings.
 *
 *   600 8000 10 0 addon
 *   library=G:/other.dll
 *   TextureCache=0
 */
#include <stdio.h>
#include <string.h>
#include <windows.h>

int WINAPI WinMain(HINSTANCE instance, HINSTANCE previous, LPSTR command, int show)
{
    STARTUPINFOA startup = {sizeof startup};
    PROCESS_INFORMATION process;
    char folder[MAX_PATH], program[MAX_PATH], battle[256], line[256], arguments[600], *value;
    FILE *file = fopen("G:\\battle.cfg", "r");
    if (!file || !fgets(battle, sizeof battle, file)) return 1;
    battle[strcspn(battle, "\r\n")] = 0;
    while (fgets(line, sizeof line, file)) {
        line[strcspn(line, "\r\n")] = 0;
        if (!(value = strchr(line, '='))) continue;
        *value++ = 0;
        if (!strcmp(line, "library")) CopyFileA(value, "C:\\aotr-helper\\bfme2_accel.dll", FALSE);
        else WritePrivateProfileStringA("Engine", line, value, "C:\\aotr-helper\\bfme2_accel.ini");
    }
    fclose(file);

    GetModuleFileNameA(NULL, folder, sizeof folder);
    *strrchr(folder, '\\') = 0;
    snprintf(program, sizeof program, "%s\\game.dat", folder);
    snprintf(arguments, sizeof arguments, "\"%s\" -mod G:\\aotr %s", program, battle);
    if (!CreateProcessA(program, arguments, NULL, NULL, FALSE, 0, NULL, folder, &startup, &process)) return 1;
    WaitForSingleObject(process.hProcess, INFINITE);
    return 0;
}
