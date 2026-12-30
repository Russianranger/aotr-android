/*
 * A stand-in for the game, for tools/try_launcher.py. Like the real one it has two parts, which are
 * copies of this program: lotrbfme2ep1.exe only starts game.dat and closes. It opens a small window
 * first, because the first program to open one is the one that used to fail: see "Starts that failed"
 * in docs/DEVELOPMENT.md.
 *
 * game.dat writes down what a Windows program sees when the launcher starts it, then shows a window
 * and writes down the input it gets. It closes when a file named close.txt appears in the game
 * folder, or after four minutes. With a file named crash.txt, it crashes.
 *
 * Two copies with other names do something else: AotR_Launcher.exe stands in for the mod's own
 * launcher, which updates the game, and look.exe describes all windows, for try_starts.py. With a
 * file named restart.txt, the first one starts itself again, like after an update of its own. It also
 * puts engine.new in place as game.dat, which the real one downloads.
 *
 * i686-w64-mingw32-gcc -O2 -mwindows -static -o lotrbfme2ep1.exe made_up_game.c -liphlpapi -lws2_32
 */
#include <winsock2.h>
#include <windows.h>
#include <iphlpapi.h>
#include <shlobj.h>
#include <stdio.h>
#include <string.h>

#define SECONDS_OPEN 240

static FILE *out;

static void say(const char *name, const char *value) {
    fprintf(out, "%s: %s\n", name, value);
    fflush(out);
}

static void say_number(const char *name, long value) {
    fprintf(out, "%s: %ld\n", name, value);
    fflush(out);
}

static void read_registry(const char *title, const char *key, const char *name) {
    char data[512] = "";
    DWORD size = sizeof(data) - 1, type = 0;
    HKEY opened;
    LONG result = RegOpenKeyExA(HKEY_LOCAL_MACHINE, key, 0, KEY_READ, &opened);
    if (result == ERROR_SUCCESS) {
        result = RegQueryValueExA(opened, name, NULL, &type, (BYTE *)data, &size);
        RegCloseKey(opened);
    }
    if (result != ERROR_SUCCESS) say(title, "missing");
    else if (type == REG_DWORD) say_number(title, *(DWORD *)data);
    else say(title, data);
}

/* The serial number is made up, but it stays out of the log anyway. */
static void read_serial(const char *title, const char *key) {
    char first[64] = "", second[64] = "", name[256];
    DWORD size = sizeof(first) - 1;
    snprintf(name, sizeof(name), "SOFTWARE\\AotR\\Standalone\\%s\\ergc", key);
    RegGetValueA(HKEY_LOCAL_MACHINE, name, NULL, RRF_RT_REG_SZ, NULL, first, &size);
    size = sizeof(second) - 1;
    snprintf(name, sizeof(name), "SOFTWARE\\Electronic Arts\\Electronic Arts\\%s\\ergc", key);
    RegGetValueA(HKEY_LOCAL_MACHINE, name, NULL, RRF_RT_REG_SZ, NULL, second, &size);
    say(title, strlen(first) == 20 && strcmp(first, second) == 0 ? "20 letters, the same in both places" : "wrong");
}

static void read_settings(void) {
    char path[MAX_PATH], line[256], found[256] = "missing";
    FILE *file;
    if (SHGetFolderPathA(NULL, CSIDL_APPDATA, NULL, 0, path) != S_OK) return;
    say("Application data", path);
    strcat(path, "\\Age of the Ring\\Options.ini");
    file = fopen(path, "r");
    if (file) {
        strcpy(found, "no resolution in it");
        while (fgets(line, sizeof(line), file)) {
            if (strncmp(line, "Resolution", 10) == 0) strcpy(found, strtok(line, "\r\n"));
        }
        fclose(file);
    }
    say("Settings file", found);
}

/* How long it takes to find out that a file isn't there, in a folder that has thousands of others. */
static void miss_files(const char *title, const char *pattern, BOOL list) {
    LARGE_INTEGER start, end, frequency;
    WIN32_FIND_DATAA data;
    char name[MAX_PATH];
    int i, found = 0;
    QueryPerformanceFrequency(&frequency);
    QueryPerformanceCounter(&start);
    for (i = 0; i < 20; i++) {
        snprintf(name, sizeof(name), pattern, i);
        if (list) found += FindClose(FindFirstFileA(name, &data));
        else found += GetFileAttributesA(name) != INVALID_FILE_ATTRIBUTES;
    }
    QueryPerformanceCounter(&end);
    say_number(title, found ? -1 : (long)((end.QuadPart - start.QuadPart) * 1000000 / 20 / frequency.QuadPart));
}

static void read_network(void) {
    IP_ADAPTER_INFO adapters[16], *adapter;
    ULONG size = sizeof(adapters);
    DWORD start, result = GetAdaptersInfo(adapters, &size);
    WSADATA wsa;
    char text[512] = "";
    if (result == ERROR_SUCCESS) {
        for (adapter = adapters; adapter; adapter = adapter->Next) {
            strcat(text, adapter->IpAddressList.IpAddress.String);
            strcat(text, " ");
        }
    }
    else strcpy(text, "none");
    say("Network adapters", text);

    WSAStartup(MAKEWORD(2, 2), &wsa);
    start = GetTickCount();
    say("Finding a server", gethostbyname("example.com") ? "works" : "fails");
    say_number("Milliseconds to find it", GetTickCount() - start);
}

static LRESULT CALLBACK on_message(HWND window, UINT message, WPARAM w, LPARAM l) {
    static int moves, seconds, drawings;
    switch (message) {
        case WM_KEYDOWN:
            if (!(l & 0x40000000)) say_number("Key down", (long)w);
            return 0;
        case WM_KEYUP:
            say_number("Key up", (long)w);
            return 0;
        case WM_LBUTTONDOWN:
            say("Mouse", "left button");
            return 0;
        case WM_RBUTTONDOWN:
            say("Mouse", "right button");
            return 0;
        case WM_MOUSEMOVE:
            if (moves++ % 10 == 0) {
                fprintf(out, "Pointer: %d %d\n", (short)LOWORD(l), (short)HIWORD(l));
                fflush(out);
            }
            return 0;
        case WM_PAINT: {
            PAINTSTRUCT paint;
            RECT area;
            HDC dc = BeginPaint(window, &paint);
            const char *text = "This is the stand-in for the game";
            GetClientRect(window, &area);
            SetBkMode(dc, TRANSPARENT);
            SetTextColor(dc, RGB(217, 180, 91));
            DrawTextA(dc, text, -1, &area, DT_CENTER | DT_VCENTER | DT_SINGLELINE);
            EndPaint(window, &paint);
            if (!drawings++) say("Drawn", "yes");
            return 0;
        }
        case WM_TIMER:
            if (!seconds) say("Timer", "works");
            if (GetFileAttributesA("G:\\crash.txt") != INVALID_FILE_ATTRIBUTES) *(volatile int *)0x1234 = 1;
            if (++seconds < SECONDS_OPEN && GetFileAttributesA("G:\\close.txt") == INVALID_FILE_ATTRIBUTES) return 0;
            DestroyWindow(window);
            return 0;
        case WM_CLOSE:
            DestroyWindow(window);
            return 0;
        case WM_DESTROY:
            PostQuitMessage(0);
            return 0;
    }
    return DefWindowProcA(window, message, w, l);
}

static LRESULT CALLBACK on_updater_message(HWND window, UINT message, WPARAM w, LPARAM l) {
    switch (message) {
        case WM_LBUTTONDOWN:
            say("Mouse", "left button");
            DestroyWindow(window);
            return 0;
        case WM_DESTROY:
            PostQuitMessage(0);
            return 0;
    }
    return DefWindowProcA(window, message, w, l);
}

static int start_again(void) {
    STARTUPINFOA start = {sizeof(start)};
    PROCESS_INFORMATION process;
    char program[MAX_PATH], command[MAX_PATH + 16];
    GetModuleFileNameA(NULL, program, sizeof(program));
    snprintf(command, sizeof(command), "\"%s\" again", program);
    return CreateProcessA(program, command, NULL, NULL, FALSE, 0, NULL, NULL, &start, &process) ? 0 : 1;
}

/*
 * Like a program made with Python and Qt: it says why, but without a console only if it is told to.
 * The reason can stand in crash.txt.
 */
static void crash(void) {
    char reason[200] = "KeyError: 'made_up'", text[400];
    EXCEPTION_RECORD error = {0xc0000409, EXCEPTION_NONCONTINUABLE};
    FILE *file = fopen("G:\\crash.txt", "r");
    DWORD written;
    if (file) fgets(reason, sizeof(reason), file);
    snprintf(text, sizeof(text), "Traceback (most recent call last):\r\n  File \"made_up.py\", line 1, in update\r\n%s\r\n", reason);
    if (getenv("QT_FORCE_STDERR_LOGGING")) WriteFile(GetStdHandle(STD_ERROR_HANDLE), text, strlen(text), &written, NULL);
    RaiseFailFastException(&error, NULL, 0);
}

/* Writes down whether it finds the game and could download something. It closes when it is clicked. */
static int open_updater(HINSTANCE instance, const char *arguments) {
    char folder[MAX_PATH];
    WNDCLASSA type = {0};
    HWND window;
    MSG message;

    if (GetFileAttributesA("G:\\crash.txt") != INVALID_FILE_ATTRIBUTES) crash();
    if (GetFileAttributesA("G:\\restart.txt") != INVALID_FILE_ATTRIBUTES && !strstr(arguments, "again")) return start_again();
    out = fopen("G:\\updater.txt", "w");
    if (!out) return 1;
    say("Arguments", arguments);
    say("Engine", MoveFileA("G:\\engine.new", "G:\\rotwk\\game.dat") ? "installed" : "unchanged");
    GetCurrentDirectoryA(sizeof(folder), folder);
    say("Folder", folder);
    read_registry("StandalonePath", "SOFTWARE\\AotR", "StandalonePath");
    read_network();
    type.lpfnWndProc = on_updater_message;
    type.hInstance = instance;
    type.lpszClassName = "MadeUpUpdater";
    type.hCursor = LoadCursor(NULL, IDC_ARROW);
    type.hbrBackground = CreateSolidBrush(RGB(60, 40, 18));
    RegisterClassA(&type);
    say_number("Screen width", GetSystemMetrics(SM_CXSCREEN));
    window = CreateWindowExA(0, "MadeUpUpdater", "Age of the Ring Launcher", WS_OVERLAPPEDWINDOW | WS_VISIBLE, 100, 60, 1080, 600,
                             NULL, NULL, instance, NULL);
    say("Window", window ? "open" : "failed");
    while (GetMessageA(&message, NULL, 0, 0) > 0) DispatchMessageA(&message);
    say("End", "closed normally");
    fclose(out);
    return 0;
}

/* Writes down a window, and whether its program still answers. */
static BOOL CALLBACK describe_window(HWND window, LPARAM unused) {
    char type[40] = "", title[40] = "";
    RECT area = {0};
    DWORD process = 0, thread = GetWindowThreadProcessId(window, &process);
    GUITHREADINFO state = {sizeof(state)};
    DWORD_PTR answer;
    LRESULT answers;
    GetClassNameA(window, type, sizeof(type));
    GetWindowTextA(window, title, sizeof(title));
    GetWindowRect(window, &area);
    GetGUIThreadInfo(thread, &state);
    answers = SendMessageTimeoutA(window, WM_NULL, 0, 0, SMTO_BLOCK, 1500, &answer);
    if (!title[0] && !IsWindowVisible(window)) return TRUE;
    fprintf(out, "%x: %s '%s' process %lx style %lx/%lx visible %d at %ld %ld %ld %ld, answers %d, needs drawing %d, active %x focus %x\n",
            (unsigned)(UINT_PTR)window, type, title, process, GetWindowLongA(window, GWL_STYLE), GetWindowLongA(window, GWL_EXSTYLE),
            IsWindowVisible(window), area.left, area.top, area.right, area.bottom, answers != 0,
            GetUpdateRect(window, NULL, FALSE), (unsigned)(UINT_PTR)state.hwndActive, (unsigned)(UINT_PTR)state.hwndFocus);
    fflush(out);
    return TRUE;
}

static int describe_windows(void) {
    out = fopen("G:\\look.txt", "w");
    if (!out) return 1;
    fprintf(out, "Foreground %x\n", (unsigned)(UINT_PTR)GetForegroundWindow());
    describe_window(GetDesktopWindow(), 0);
    EnumWindows(describe_window, 0);
    fprintf(out, "Done\n");
    fclose(out);
    return 0;
}

static int start_game(HINSTANCE instance, const char *arguments) {
    STARTUPINFOA start = {sizeof(start)};
    PROCESS_INFORMATION process;
    char command[1024];
    HWND window = CreateWindowExA(0, "STATIC", "Starting", WS_POPUP | WS_VISIBLE, 440, 260, 400, 200, NULL, NULL, instance, NULL);
    out = fopen("G:\\starter.txt", "w");
    if (!out) return 1;
    say("Window", window ? "open" : "failed");
    fclose(out);
    Sleep(500);
    snprintf(command, sizeof(command), "\"G:\\rotwk\\game.dat\" %s", arguments);
    return CreateProcessA("G:\\rotwk\\game.dat", command, NULL, NULL, FALSE, 0, NULL, NULL, &start, &process) ? 0 : 1;
}

int WINAPI WinMain(HINSTANCE instance, HINSTANCE previous, LPSTR arguments, int show) {
    const char *engine = "SOFTWARE\\AotR\\Standalone\\The Lord of the Rings, The Rise of the Witch-king";
    const char *original = "SOFTWARE\\Electronic Arts\\Electronic Arts\\The Lord of the Rings, The Rise of the Witch-king";
    char folder[MAX_PATH];
    WNDCLASSA type = {0};
    HWND window;
    MSG message;

    GetModuleFileNameA(NULL, folder, sizeof(folder));
    if (strstr(folder, "look.exe")) return describe_windows();
    if (strstr(folder, "AotR_Launcher.exe")) return open_updater(instance, arguments);
    if (!strstr(folder, "game.dat")) return start_game(instance, arguments);

    out = fopen("G:\\seen.txt", "w");
    if (!out) return 1;
    say("Command", GetCommandLineA());
    GetCurrentDirectoryA(sizeof(folder), folder);
    say("Folder", folder);
    say("Mod folder", GetFileAttributesA("G:\\aotr\\mod.big") != INVALID_FILE_ATTRIBUTES ? "found" : "missing");
    miss_files("Microseconds to miss a file", "G:\\aotr\\data\\Missing_file_%d.wav", FALSE);
    miss_files("Microseconds to miss a short name", "G:\\aotr\\data\\Miss%d.wav", FALSE);
    miss_files("Microseconds to miss a listed file", "G:\\aotr\\data\\Missing_file_%d.wav", TRUE);
    say("Name with other capitals", GetFileAttributesA("G:\\AOTR\\DATA\\SOUND7.WAV") != INVALID_FILE_ATTRIBUTES ? "found" : "missing");
    read_registry("StandalonePath", "SOFTWARE\\AotR", "StandalonePath");
    read_registry("InstallPath", "SOFTWARE\\AotR", "InstallPath");
    read_registry("AppDataPath", "SOFTWARE\\AotR", "AppDataPath");
    read_registry("UserDataLeafName", engine, "UserDataLeafName");
    read_registry("Engine InstallPath", engine, "InstallPath");
    read_registry("Engine Version", engine, "Version");
    read_registry("Original InstallPath", original, "InstallPath");
    read_registry("Second game", "SOFTWARE\\AotR\\Standalone\\The Battle for Middle-earth II\\lotrbfme2.exe", "Path");
    read_serial("Serial number", "The Lord of the Rings, The Rise of the Witch-king");
    read_serial("Second serial number", "The Battle for Middle-earth II");
    read_settings();
    say_number("Screen width", GetSystemMetrics(SM_CXSCREEN));
    say_number("Screen height", GetSystemMetrics(SM_CYSCREEN));
    read_network();

    type.lpfnWndProc = on_message;
    type.hInstance = instance;
    type.lpszClassName = "MadeUpGame";
    type.hCursor = LoadCursor(NULL, IDC_ARROW);
    type.hbrBackground = CreateSolidBrush(RGB(18, 40, 60));
    RegisterClassA(&type);
    window = CreateWindowExA(0, "MadeUpGame", "Age of the Ring", WS_POPUP | WS_VISIBLE, 0, 0,
                             GetSystemMetrics(SM_CXSCREEN), GetSystemMetrics(SM_CYSCREEN), NULL, NULL, instance, NULL);
    if (!window) {
        say_number("Window error", GetLastError());
        say("Screen driver", GetModuleHandleA("winex11.drv") ? "loaded" : "missing");
    }
    SetForegroundWindow(window);
    SetFocus(window);
    SetTimer(window, 1, 1000, NULL);
    say("Window", window ? "open" : "failed");
    while (GetMessageA(&message, NULL, 0, 0) > 0) {
        TranslateMessage(&message);
        DispatchMessageA(&message);
    }
    say("End", "closed normally");
    fclose(out);
    return 0;
}
