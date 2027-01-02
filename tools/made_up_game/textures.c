/*
 * Times how long d3dx9_27.dll, the library that the game prepares its textures with, needs for that: most of
 * the mod's textures come without their smaller versions, so the game has them made while it loads. See "What
 * makes the game faster" in docs/DEVELOPMENT.md. It needs no graphics chip: the textures are made up.
 *
 *   i686-w64-mingw32-gcc -O2 -static -o textures.exe tools/made_up_game/textures.c
 *   textures.exe microsoft d3dx9_27.dll
 *
 * The first word goes in front of each line that it writes: the name of the test, and milliseconds.
 */
#define COBJMACROS
#define INITGUID
#include <d3d9.h>
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <windows.h>

#define ROUNDS 5
#define SIZE 512
#define FILTER_NONE 1
#define FILTER_BOX 5

typedef HRESULT (WINAPI *LoadFromSurface)(IDirect3DSurface9 *, const PALETTEENTRY *, const RECT *, IDirect3DSurface9 *, const PALETTEENTRY *, const RECT *, DWORD, D3DCOLOR);

typedef struct {
    IDirect3DSurface9Vtbl *table;
    D3DFORMAT format;
    UINT width, height, pitch;
    BYTE *bits;
} Surface;

static const char *missing;

/* A device that can't do any of it by itself, so that the library has to */
static ULONG WINAPI device_ref(IDirect3DDevice9 *device) { return 1; }
static HRESULT WINAPI stretch(IDirect3DDevice9 *device, IDirect3DSurface9 *from, const RECT *from_rect, IDirect3DSurface9 *to, const RECT *to_rect, D3DTEXTUREFILTERTYPE filter) { return D3DERR_INVALIDCALL; }
static IDirect3DDevice9Vtbl device_table = {.AddRef = device_ref, .Release = device_ref, .StretchRect = stretch};
static struct { IDirect3DDevice9Vtbl *table; } device = {&device_table};

static HRESULT WINAPI query(IDirect3DSurface9 *surface, REFIID id, void **object) { *object = surface; return D3D_OK; }
static ULONG WINAPI add_ref(IDirect3DSurface9 *surface) { return 2; }
static ULONG WINAPI release(IDirect3DSurface9 *surface) { return 1; }
static HRESULT WINAPI get_device(IDirect3DSurface9 *surface, IDirect3DDevice9 **result) { *result = (IDirect3DDevice9 *)&device; return D3D_OK; }
static HRESULT WINAPI set_data(IDirect3DSurface9 *surface, REFGUID id, const void *data, DWORD size, DWORD flags) { missing = "SetPrivateData"; return D3DERR_INVALIDCALL; }
static HRESULT WINAPI get_data(IDirect3DSurface9 *surface, REFGUID id, void *data, DWORD *size) { missing = "GetPrivateData"; return D3DERR_NOTFOUND; }
static HRESULT WINAPI free_data(IDirect3DSurface9 *surface, REFGUID id) { return D3D_OK; }
static DWORD WINAPI priority(IDirect3DSurface9 *surface, DWORD value) { return 0; }
static DWORD WINAPI get_priority(IDirect3DSurface9 *surface) { return 0; }
static void WINAPI preload(IDirect3DSurface9 *surface) {}
static D3DRESOURCETYPE WINAPI type(IDirect3DSurface9 *surface) { return D3DRTYPE_SURFACE; }
static HRESULT WINAPI container(IDirect3DSurface9 *surface, REFIID id, void **object) { missing = "GetContainer"; return E_NOINTERFACE; }

static HRESULT WINAPI describe(IDirect3DSurface9 *surface, D3DSURFACE_DESC *desc)
{
    Surface *s = (Surface *)surface;
    memset(desc, 0, sizeof *desc);
    desc->Format = s->format;
    desc->Type = D3DRTYPE_SURFACE;
    desc->Pool = D3DPOOL_MANAGED;
    desc->Width = s->width;
    desc->Height = s->height;
    return D3D_OK;
}

static int is_packed(const Surface *s) { return s->format == D3DFMT_DXT5; }

static HRESULT WINAPI lock(IDirect3DSurface9 *surface, D3DLOCKED_RECT *locked, const RECT *rect, DWORD flags)
{
    Surface *s = (Surface *)surface;
    locked->Pitch = s->pitch;
    locked->pBits = s->bits;
    if (rect) locked->pBits = s->bits + (is_packed(s) ? rect->top / 4 * s->pitch + rect->left / 4 * 16 : rect->top * s->pitch + rect->left * 4);
    return D3D_OK;
}

static HRESULT WINAPI unlock(IDirect3DSurface9 *surface) { return D3D_OK; }
static HRESULT WINAPI get_dc(IDirect3DSurface9 *surface, HDC *dc) { return D3DERR_INVALIDCALL; }
static HRESULT WINAPI release_dc(IDirect3DSurface9 *surface, HDC dc) { return D3DERR_INVALIDCALL; }

static IDirect3DSurface9Vtbl table = {
    query, add_ref, release, get_device, set_data, get_data, free_data, priority, get_priority, preload, type,
    container, describe, lock, unlock, get_dc, release_dc
};

static Surface make(D3DFORMAT format, UINT size)
{
    Surface s = {&table, format, size, size};
    s.pitch = format == D3DFMT_DXT5 ? (size + 3) / 4 * 16 : size * 4;
    s.bits = calloc(1, format == D3DFMT_DXT5 ? s.pitch * ((size + 3) / 4) : s.pitch * size);
    return s;
}

static double now(void)
{
    LARGE_INTEGER frequency, counter;
    QueryPerformanceFrequency(&frequency);
    QueryPerformanceCounter(&counter);
    return counter.QuadPart * 1000.0 / frequency.QuadPart;
}

static int count(UINT size)
{
    int levels = 0;
    for (; size >= 4; size /= 2) levels++;
    return levels;
}

static void try_library(const char *title, const char *path)
{
    HMODULE library = LoadLibraryA(path);
    LoadFromSurface load = library ? (LoadFromSurface)(void *)GetProcAddress(library, "D3DXLoadSurfaceFromSurface") : NULL;
    Surface picture = make(D3DFMT_A8R8G8B8, SIZE), levels[2][12];
    int kind, round, i, x, y, last = count(SIZE);
    char from[MAX_PATH] = "";
    GetModuleFileNameA(library, from, sizeof from);
    if (!load) {
        printf("%s: no library\n", title);
        return;
    }
    for (y = 0; y < SIZE; y++) {
        for (x = 0; x < SIZE; x++) {
            BYTE *pixel = picture.bits + y * picture.pitch + x * 4;
            pixel[0] = (BYTE)(128 + 100 * sin(x / 9.0) * cos(y / 17.0));
            pixel[1] = (BYTE)(x * y / 300);
            pixel[2] = (BYTE)(rand() & 63) + (x + y) / 8;
            pixel[3] = (x / 16 + y / 16) & 1 ? 255 : (BYTE)(x / 2);
        }
    }
    for (kind = 0; kind < 2; kind++) for (i = 0; i < last; i++) levels[kind][i] = make(kind ? D3DFMT_A8R8G8B8 : D3DFMT_DXT5, SIZE >> i);
    /* Make the texture from a picture; then its smaller versions, when it is packed and when it isn't */
    for (kind = 0; kind < 3; kind++) {
        static const char *const names[] = {"pack", "smaller_packed", "smaller_plain"};
        HRESULT result = D3D_OK;
        unsigned sum = 0;
        missing = NULL;
        printf("%s_%s", title, names[kind]);
        for (round = 0; round < ROUNDS; round++) {
            double start = now();
            if (kind == 0) result |= load((IDirect3DSurface9 *)&levels[0][0], NULL, NULL, (IDirect3DSurface9 *)&picture, NULL, NULL, FILTER_NONE, 0);
            else {
                Surface *chain = levels[kind - 1];
                if (kind == 2) memcpy(chain[0].bits, picture.bits, SIZE * SIZE * 4);
                for (i = 1; i < last; i++) result |= load((IDirect3DSurface9 *)&chain[i], NULL, NULL, (IDirect3DSurface9 *)&chain[i - 1], NULL, NULL, FILTER_BOX, 0);
            }
            printf(" %.1f", now() - start);
            fflush(stdout);
        }
        for (i = 0; i < 64; i++) sum = sum * 31 + levels[kind == 2][kind ? 3 : 0].bits[i];
        printf("  (%s: result %lx, %08x%s%s)\n", from, result, sum, missing ? ", asked for " : "", missing ? missing : "");
    }
}

int main(int argc, char **argv)
{
    if (argc == 3) try_library(argv[1], argv[2]);
    return 0;
}
