/*
 * Measures how fast a Windows program can create and find files on the game's drive, for
 * tools/measure_files.py. It takes the place of the game's starter, and does the same things in each
 * folder that is there: G:\plain and G:\marked.
 *
 * i686-w64-mingw32-gcc -O2 -mwindows -static -o lotrbfme2ep1.exe many_files.c
 */
#include <windows.h>
#include <stdio.h>

#define FILES 12000
#define STEP 2000
#define LOOKUPS 500

static FILE *out;

static double seconds_since(LARGE_INTEGER start) {
    LARGE_INTEGER now, frequency;
    QueryPerformanceCounter(&now);
    QueryPerformanceFrequency(&frequency);
    return (double)(now.QuadPart - start.QuadPart) / frequency.QuadPart;
}

/* The same steps as the mod's installer, which Inno Setup makes: a file gets a temporary name first. */
static BOOL install_file(const char *folder, int number) {
    static char data[2048];
    char name[MAX_PATH], temporary[MAX_PATH];
    FILETIME time = {0xd53e8000, 0x01d9b000};
    DWORD written;
    HANDLE file;
    sprintf(name, "%s\\Sound_%05d.wav", folder, number);
    sprintf(temporary, "%s\\is-%05d.tmp", folder, number);
    if (GetFileAttributesA(name) != INVALID_FILE_ATTRIBUTES) return FALSE;
    if (GetFileAttributesA(temporary) != INVALID_FILE_ATTRIBUTES) return FALSE;
    file = CreateFileA(temporary, GENERIC_READ | GENERIC_WRITE, 0, NULL, CREATE_ALWAYS, FILE_ATTRIBUTE_NORMAL, NULL);
    if (file == INVALID_HANDLE_VALUE) return FALSE;
    WriteFile(file, data, sizeof(data), &written, NULL);
    SetFileTime(file, NULL, NULL, &time);
    CloseHandle(file);
    return MoveFileA(temporary, name);
}

static void look_up(const char *folder, const char *title, const char *pattern, BOOL expected) {
    char name[MAX_PATH];
    LARGE_INTEGER start;
    int i, right = 0;
    double seconds;
    QueryPerformanceCounter(&start);
    for (i = 0; i < LOOKUPS; i++) {
        sprintf(name, pattern, folder, i * 7);
        right += (GetFileAttributesA(name) != INVALID_FILE_ATTRIBUTES) == expected;
    }
    seconds = seconds_since(start);
    fprintf(out, "%s: %s, %.2f ms each, %d of %d right\n", folder, title, seconds * 1000 / LOOKUPS, right, LOOKUPS);
    fflush(out);
}

static void measure(const char *folder) {
    LARGE_INTEGER start;
    int i, failed = 0;
    if (GetFileAttributesA(folder) == INVALID_FILE_ATTRIBUTES) return;
    QueryPerformanceCounter(&start);
    for (i = 0; i < FILES; i++) {
        failed += !install_file(folder, i);
        if ((i + 1) % STEP) continue;
        fprintf(out, "%s: files %d to %d, %.2f ms each, %d failed\n", folder, i + 1 - STEP, i, seconds_since(start) * 1000 / STEP, failed);
        fflush(out);
        QueryPerformanceCounter(&start);
    }
    look_up(folder, "files that aren't there", "%s\\Missing_%05d.wav", FALSE);
    look_up(folder, "files with the same capitals", "%s\\Sound_%05d.wav", TRUE);
    look_up(folder, "files with other capitals", "%s\\SOUND_%05d.WAV", TRUE);
    look_up(folder, "files in a folder that isn't there", "%s\\Art\\Missing_%05d.wav", FALSE);
}

int WINAPI WinMain(HINSTANCE instance, HINSTANCE previous, LPSTR arguments, int show) {
    out = fopen("G:\\measured.txt", "w");
    if (!out) return 1;
    CreateWindowExA(0, "STATIC", "Measuring", WS_POPUP | WS_VISIBLE, 440, 260, 400, 200, NULL, NULL, instance, NULL);
    measure("G:\\plain");
    measure("G:\\marked");
    fprintf(out, "Done\n");
    fclose(out);
    return 0;
}
