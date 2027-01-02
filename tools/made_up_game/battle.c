/*
 * A made-up battle, to find out what an add-on for the game does: does it still draw the same, and how long does
 * each picture take? It draws with Direct3D 9 and effects, in the same order as the game, and from the thread that
 * also has to do the game's own work. It also does what the game does while it loads. See "The BFME2 Accelerator"
 * in docs/RESEARCH.md.
 *
 *   tools/made_up_game/build_battle.sh <folder>
 *   game.dat [-mod <folder>] <groups of three units> <rounds of calculations> <seconds> <seconds of hard tests> [addon]
 *
 * It writes what it finds out to battle.txt on drive G. With "addon", it waits until our app has loaded that.
 */
#define COBJMACROS
#define INITGUID
#include <d3dx9.h>
#include <fcntl.h>
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <windows.h>

#define WIDTH 320
#define HEIGHT 240
#define MATERIALS 24
#define GROUP 3
#define SIDE 3
#define JOINTS 20
#define POSES 32
#define CHECKED 8
#define TEXTURES 24
#define TEXTURE_SIZE 512
#define FX(method, ...) effect->lpVtbl->method(effect, ##__VA_ARGS__)
#define GAME(type) __declspec(dllimport) type __cdecl

/* The C library that the game uses. Add-ons replace some of it in the list of what the game takes from there. */
GAME(void *) game_malloc(size_t size);
GAME(void *) game_calloc(size_t count, size_t size);
GAME(void *) game_realloc(void *block, size_t size);
GAME(void) game_free(void *block);
GAME(void *) game_memcpy(void *to, const void *from, size_t size);
GAME(void *) game_memset(void *to, int value, size_t size);
GAME(int) game_memcmp(const void *a, const void *b, size_t size);
GAME(size_t) game_strlen(const char *text);
GAME(int) game_strcmp(const char *a, const char *b);
GAME(int) game_strcmpi(const char *a, const char *b);
GAME(char *) game_strchr(const char *text, int letter);
GAME(double) game_floor(double value);
GAME(double) game_fabs(double value);
GAME(int) game_open(const char *name, int how, ...);
GAME(int) game_read(int file, void *to, unsigned size);
GAME(long) game_lseek(int file, long to, int from);
GAME(int) game_write(int file, const void *from, unsigned size);
GAME(int) game_close(int file);

typedef struct { float x, y, z, nx, ny, nz, u, v, joint; } Vertex;
typedef struct { float rotation[4], translation[4]; } Joint;

static const char effect_source[] =
    "struct JointData { float4 Rotation; float4 Translation; };\n"
    "JointData Joints[40];\n"
    "float4x4 World, View, Projection;\n"
    "struct Light { float3 Color; float3 Direction; };\n"
    "Light Lights[3]; int JointsPerVertex;\n"
    "float3 Ambient; float4 Fog; float4 Tint; float Time; float3 Eye;\n"
    "texture Skin; sampler SkinSampler = sampler_state { Texture = <Skin>; MinFilter = Linear; MagFilter = Linear; MipFilter = Linear; };\n"
    "struct Out { float4 Position : POSITION; float4 Color : COLOR0; float2 Uv : TEXCOORD0; float FogAmount : TEXCOORD1; };\n"
    "Out Vertices(float3 position : POSITION, float3 normal : NORMAL, float2 uv : TEXCOORD0, float joint : TEXCOORD1, uniform bool skinned) {\n"
    "  Out o; float3 p = position, n = normal;\n"
    "  if (skinned) {\n"
    "    JointData j = Joints[(int)joint];\n"
    "    p = position + 2 * cross(j.Rotation.xyz, cross(j.Rotation.xyz, position) + j.Rotation.w * position) + j.Translation.xyz;\n"
    "    n = normal + 2 * cross(j.Rotation.xyz, cross(j.Rotation.xyz, normal) + j.Rotation.w * normal);\n"
    "  }\n"
    "  float4 world = mul(float4(p, 1), World);\n"
    "  o.Position = mul(world, mul(View, Projection));\n"
    "  float3 worldNormal = normalize(mul(n, (float3x3)World)); float3 color = Ambient * Tint.rgb;\n"
    "  for (int i = 0; i < 3; i++) color += Lights[i].Color * Tint.rgb * max(0, dot(worldNormal, -normalize(Lights[i].Direction)));\n"
    "  o.Color = float4(color, Tint.a); o.Uv = uv + float2(Time * 0.1, 0);\n"
    "  o.FogAmount = saturate((distance(world.xyz, Eye) - Fog.x) / (Fog.y - Fog.x));\n"
    "  return o; }\n"
    "float4 Pixels(Out i) : COLOR { float4 c = tex2D(SkinSampler, i.Uv) * i.Color; c.rgb = lerp(c.rgb, Fog.zzz, i.FogAmount); return c; }\n"
    "VertexShader Choices[2] = { compile vs_2_0 Vertices(false), compile vs_2_0 Vertices(true) };\n"
    "technique Default { pass P0 { VertexShader = (Choices[min(JointsPerVertex, 1)]); PixelShader = compile ps_2_0 Pixels();\n"
    "  ZEnable = true; ZFunc = LessEqual; AlphaBlendEnable = false; CullMode = None; } }\n";

static FILE *out;
static IDirect3DDevice9 *device;
static IDirect3DVertexBuffer9 *vertices, *shared_vertices;
static IDirect3DIndexBuffer9 *indices;
static IDirect3DVertexDeclaration9 *layout;
static IDirect3DTexture9 *skins[MATERIALS], *loaded[TEXTURES];
static ID3DXEffect *effect;
static Joint poses[POSES][JOINTS];
static D3DXHANDLE technique, world, view, projection, lights, ambient, fog, tint, time_of_picture, eye, joints, joints_per_vertex, skin, materials[MATERIALS];
static volatile float sink = 1;

static void say(const char *name, const char *format, ...)
{
    va_list values;
    fprintf(out, "%s: ", name);
    va_start(values, format);
    vfprintf(out, format, values);
    va_end(values);
    fprintf(out, "\n");
    fflush(out);
}

static int failed(const char *name, HRESULT result)
{
    if (FAILED(result)) say(name, "fails with %08lx", result);
    return FAILED(result);
}

static double now(void)
{
    static LARGE_INTEGER frequency;
    LARGE_INTEGER counter;
    if (!frequency.QuadPart) QueryPerformanceFrequency(&frequency);
    QueryPerformanceCounter(&counter);
    return counter.QuadPart * 1000.0 / frequency.QuadPart;
}

static double milliseconds(FILETIME kernel, FILETIME user)
{
    return ((double)kernel.dwLowDateTime + user.dwLowDateTime) / 10000 + ((double)kernel.dwHighDateTime + user.dwHighDateTime) * 429496.7296;
}

/* How long the processor has worked for this thread, and for all threads of this program */
static double busy(void)
{
    FILETIME start, end, kernel, user;
    GetThreadTimes(GetCurrentThread(), &start, &end, &kernel, &user);
    return milliseconds(kernel, user);
}

static double all_busy(void)
{
    FILETIME start, end, kernel, user;
    GetProcessTimes(GetCurrentProcess(), &start, &end, &kernel, &user);
    return milliseconds(kernel, user);
}

static unsigned check_number(unsigned sum, const void *data, size_t size)
{
    const unsigned *word = data, *end = word + size / 4;
    while (word < end) sum = (sum ^ *word++) * 16777619u;
    return sum;
}

static int make_things(void)
{
    static const D3DVERTEXELEMENT9 elements[] = {
        {0, 0, D3DDECLTYPE_FLOAT3, 0, D3DDECLUSAGE_POSITION, 0}, {0, 12, D3DDECLTYPE_FLOAT3, 0, D3DDECLUSAGE_NORMAL, 0},
        {0, 24, D3DDECLTYPE_FLOAT2, 0, D3DDECLUSAGE_TEXCOORD, 0}, {0, 32, D3DDECLTYPE_FLOAT1, 0, D3DDECLUSAGE_TEXCOORD, 1}, D3DDECL_END()
    };
    ID3DXBuffer *errors = NULL;
    HRESULT result;
    Vertex *vertex;
    WORD *index;
    int x, y, i;
    if (failed("Vertex buffer", IDirect3DDevice9_CreateVertexBuffer(device, SIDE * SIDE * sizeof(Vertex), 0, 0, D3DPOOL_MANAGED, &vertices, NULL))) return 1;
    if (failed("Shared vertex buffer", IDirect3DDevice9_CreateVertexBuffer(device, 20000 * 24, D3DUSAGE_DYNAMIC | D3DUSAGE_WRITEONLY, 0, D3DPOOL_DEFAULT, &shared_vertices, NULL))) return 1;
    if (failed("Index buffer", IDirect3DDevice9_CreateIndexBuffer(device, (SIDE - 1) * (SIDE - 1) * 12, 0, D3DFMT_INDEX16, D3DPOOL_MANAGED, &indices, NULL))) return 1;
    IDirect3DVertexBuffer9_Lock(vertices, 0, 0, (void **)&vertex, 0);
    for (y = 0; y < SIDE; y++) for (x = 0; x < SIDE; x++, vertex++) {
        Vertex v = {(x - SIDE / 2) * 0.5f, (y - SIDE / 2) * 0.5f, 0, 0, 0, -1, (float)x / (SIDE - 1), (float)y / (SIDE - 1), (float)((x * y * 7) % JOINTS)};
        *vertex = v;
    }
    IDirect3DVertexBuffer9_Unlock(vertices);
    IDirect3DIndexBuffer9_Lock(indices, 0, 0, (void **)&index, 0);
    for (y = 0; y < SIDE - 1; y++) for (x = 0; x < SIDE - 1; x++, index += 6) {
        WORD corner = (WORD)(y * SIDE + x), quad[6] = {corner, corner + 1, corner + SIDE, corner + 1, corner + SIDE + 1, corner + SIDE};
        memcpy(index, quad, sizeof quad);
    }
    IDirect3DIndexBuffer9_Unlock(indices);
    if (failed("Vertex layout", IDirect3DDevice9_CreateVertexDeclaration(device, elements, &layout))) return 1;
    result = D3DXCreateEffect(device, effect_source, sizeof effect_source - 1, NULL, NULL, 0, NULL, &effect, &errors);
    if (FAILED(result) && errors) say("Effect", "%s", (char *)ID3DXBuffer_GetBufferPointer(errors));
    if (failed("Effect", result)) return 1;
    technique = FX(GetTechniqueByName, "Default");
    world = FX(GetParameterByName, NULL, "World");
    view = FX(GetParameterByName, NULL, "View");
    projection = FX(GetParameterByName, NULL, "Projection");
    lights = FX(GetParameterByName, NULL, "Lights");
    ambient = FX(GetParameterByName, NULL, "Ambient");
    fog = FX(GetParameterByName, NULL, "Fog");
    tint = FX(GetParameterByName, NULL, "Tint");
    time_of_picture = FX(GetParameterByName, NULL, "Time");
    eye = FX(GetParameterByName, NULL, "Eye");
    joints = FX(GetParameterByName, NULL, "Joints");
    joints_per_vertex = FX(GetParameterByName, NULL, "JointsPerVertex");
    skin = FX(GetParameterByName, NULL, "Skin");
    for (i = 0; i < MATERIALS; i++) {
        D3DXVECTOR4 color = {1, (i % 10) / 10.0f, 1, 1};
        D3DLOCKED_RECT picture;
        if (failed("Texture", IDirect3DDevice9_CreateTexture(device, 16, 16, 1, 0, D3DFMT_A8R8G8B8, D3DPOOL_MANAGED, &skins[i], NULL))) return 1;
        IDirect3DTexture9_LockRect(skins[i], 0, &picture, NULL, 0);
        for (y = 0; y < 16; y++) for (x = 0; x < 16; x++) ((DWORD *)((BYTE *)picture.pBits + y * picture.Pitch))[x] = 0xff000000 | (x * 15) << 16 | (y * 15) << 8 | i * 10;
        IDirect3DTexture9_UnlockRect(skins[i], 0);
        FX(BeginParameterBlock);
        FX(SetTexture, skin, (IDirect3DBaseTexture9 *)skins[i]);
        FX(SetVector, tint, &color);
        materials[i] = FX(EndParameterBlock);
        if (!materials[i]) return failed("Material", E_FAIL);
    }
    for (x = 0; x < POSES; x++) for (i = 0; i < JOINTS; i++) {
        float turn = (float)((x + i * 3) % POSES - POSES / 2) * 0.01f;
        poses[x][i].rotation[2] = turn;
        poses[x][i].rotation[3] = 1 - turn * turn * 0.5f;
        poses[x][i].translation[0] = turn;
    }
    return 0;
}

/* What the game does apart from drawing: moving, fighting, looking for the way */
static void calculate(int rounds)
{
    float value = sink;
    int i;
    for (i = 0; i < rounds * 1000; i++) value = value * 1.0001f - 0.0001f;
    sink = value;
}

static void draw_small_thing(int group)
{
    /* Such as an arrow: its corners go into a buffer that all of them share */
    static int offset;
    struct { float x, y, z, w; DWORD color; float u; } *corner;
    int i;
    if (offset + 3 > 20000) offset = 0;
    IDirect3DVertexBuffer9_Lock(shared_vertices, offset * 24, 3 * 24, (void **)&corner, offset ? D3DLOCK_NOOVERWRITE : D3DLOCK_DISCARD);
    for (i = 0; i < 3; i++) {
        corner[i].x = 20.0f + group % 280 + i * 4;
        corner[i].y = 20.0f + (i == 1) * 6;
        corner[i].z = 0.5f;
        corner[i].w = 1;
        corner[i].color = 0xffffc040;
        corner[i].u = 0;
    }
    IDirect3DVertexBuffer9_Unlock(shared_vertices);
    IDirect3DDevice9_SetVertexShader(device, NULL);
    IDirect3DDevice9_SetPixelShader(device, NULL);
    IDirect3DDevice9_SetTexture(device, 0, NULL);
    IDirect3DDevice9_SetFVF(device, D3DFVF_XYZRHW | D3DFVF_DIFFUSE | D3DFVF_TEX1 | D3DFVF_TEXCOORDSIZE1(0));
    IDirect3DDevice9_SetStreamSource(device, 0, shared_vertices, 0, 24);
    IDirect3DDevice9_DrawPrimitive(device, D3DPT_TRIANGLELIST, offset, 1);
    offset += 3;
}

/* One picture of the battle, with the calls in the order that the game uses */
static void draw_picture(int groups, int picture)
{
    D3DXMATRIX place = {{{0.3f, 0, 0, 0, 0, 0.3f, 0, 0, 0, 0, 0.3f, 0, 0, 0, 0, 1}}}, camera = {{{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1}}};
    D3DXMATRIX lens = {{{0.1f, 0, 0, 0, 0, 0.13f, 0, 0, 0, 0, 0.01f, 0, 0, 0, 0.1f, 1}}};
    float time = picture * 0.05f;
    int group, unit;
    UINT passes, pass;
    camera._41 = (picture % 40) * 0.02f;
    IDirect3DDevice9_Clear(device, 0, NULL, D3DCLEAR_TARGET | D3DCLEAR_ZBUFFER, 0xff203040, 1, 0);
    IDirect3DDevice9_BeginScene(device);
    for (group = 0; group < groups; group++) {
        float light[18] = {0.5f, 0.5f, 0.5f, 0, 0, 1, 0.2f, 0.2f, 0.1f, 1, 0, 0, 0.1f, 0.1f, 0.2f, 0, 1, 0};
        D3DXVECTOR4 fog_range = {5, 200, 0.5f, 0}, shade = {0.3f, 0.3f, 0.3f, 0}, from = {0, 0, -10, 1};
        IDirect3DDevice9_SetVertexDeclaration(device, layout);
        FX(ApplyParameterBlock, materials[group % MATERIALS]);
        FX(SetTechnique, technique);
        FX(SetMatrix, view, &camera);
        FX(SetMatrix, projection, &lens);
        FX(SetValue, lights, light, sizeof light);
        FX(SetVector, ambient, &shade);
        FX(SetVector, fog, &fog_range);
        FX(SetVector, eye, &from);
        FX(SetFloat, time_of_picture, time);
        FX(SetInt, joints_per_vertex, 1);
        FX(Begin, &passes, D3DXFX_DONOTSAVESHADERSTATE | D3DXFX_DONOTSAVESAMPLERSTATE);
        for (pass = 0; pass < passes; pass++) {
            FX(BeginPass, pass);
            for (unit = 0; unit < GROUP; unit++) {
                place._14 = (float)(group % 40) * 0.5f - 10;
                place._24 = (float)(group / 40 % 28) * 0.5f - 7;
                place._34 = (float)unit;
                FX(SetInt, joints_per_vertex, 1);
                FX(SetRawValue, joints, poses[(picture + unit * 5 + group) % POSES], 0, sizeof poses[0]);
                FX(SetMatrixTranspose, world, &place);
                FX(CommitChanges);
                IDirect3DDevice9_SetStreamSource(device, 0, vertices, 0, sizeof(Vertex));
                IDirect3DDevice9_SetIndices(device, indices);
                IDirect3DDevice9_DrawIndexedPrimitive(device, D3DPT_TRIANGLELIST, 0, 0, SIDE * SIDE, 0, (SIDE - 1) * (SIDE - 1) * 2);
            }
            FX(EndPass);
        }
        FX(End);
        if (group % 8 == 0) draw_small_thing(group);
    }
    IDirect3DDevice9_EndScene(device);
}

static unsigned look_at_picture(void)
{
    static IDirect3DSurface9 *copy;
    IDirect3DSurface9 *screen = NULL;
    D3DLOCKED_RECT locked;
    unsigned sum = 0;
    int x, y;
    if (!copy) IDirect3DDevice9_CreateOffscreenPlainSurface(device, WIDTH, HEIGHT, D3DFMT_X8R8G8B8, D3DPOOL_SYSTEMMEM, &copy, NULL);
    IDirect3DDevice9_GetRenderTarget(device, 0, &screen);
    if (!screen || !copy || FAILED(IDirect3DDevice9_GetRenderTargetData(device, screen, copy)) || FAILED(IDirect3DSurface9_LockRect(copy, &locked, NULL, D3DLOCK_READONLY))) return 0;
    for (y = 0; y < HEIGHT; y++) for (x = 0; x < WIDTH; x++) sum = sum * 31 + (((DWORD *)((BYTE *)locked.pBits + y * locked.Pitch))[x] & 0xffffff);
    IDirect3DSurface9_UnlockRect(copy);
    IDirect3DSurface9_Release(screen);
    return sum;
}

/* The same pictures each time, to compare them */
static void look_at_pictures(const char *when, int groups, int rounds)
{
    int i;
    fprintf(out, "%s:", when);
    for (i = 0; i < CHECKED * 5; i++) {
        calculate(rounds);
        draw_picture(groups, i);
        if (i % 5 == 4) fprintf(out, " %08x", look_at_picture());
        fflush(out);
        IDirect3DDevice9_Present(device, NULL, NULL, NULL, NULL);
    }
    fprintf(out, "\n");
    fflush(out);
}

/*
 * Two hard tests for what threads hand to each other. A processor may show one thread what another one has written in
 * another order, and then a program goes wrong that doesn't expect it. In a battle, that would only happen now and then.
 */
#define SHARERS 4
#define SHELF 1024
#define LOCKS 64
static CRITICAL_SECTION shelf_locks[LOCKS];
static unsigned *shelf[SHELF];
static volatile LONG shared, mistakes;
static volatile int sharing = 1;

/* Puts a new block of memory on the shelf, and takes, checks and frees the one that was there, probably from another thread */
static DWORD WINAPI share_memory(void *number)
{
    unsigned seed = (unsigned)(ULONG_PTR)number * 7919 + 1, count = 0, size, place, i, *block, *other;
    while (sharing) {
        seed = seed * 1103515245 + 12345;
        size = 4 + (seed >> 16) % (count % 16 ? 60 : 8000);
        place = (seed >> 8) % SHELF;
        if (!(block = game_malloc(size * 4))) break;
        for (block[0] = size, i = 1; i < size; i++) block[i] = size * 31 + i;
        EnterCriticalSection(&shelf_locks[place % LOCKS]);
        other = shelf[place], shelf[place] = block;
        LeaveCriticalSection(&shelf_locks[place % LOCKS]);
        if (other) {
            for (size = other[0], i = 1; i < size && i < 8004 && other[i] == size * 31 + i; i++);
            if (i != size) InterlockedIncrement(&mistakes);
            game_free(other);
        }
        count++;
    }
    InterlockedExchangeAdd(&shared, count);
    return 0;
}

/* The add-on keeps calls in 32 MB, and starts over at the front when those are full. Large calls fill them quickly.
   Each time, its other thread has nothing to do and waits for just this call, so the order matters most. */
static void make_large_calls(double seconds)
{
    static float numbers[1 << 18], back[320];
    double end = now() + seconds * 1000;
    int count, number = 0, wrong = 0, i;
    for (count = 0; now() < end; count++) {
        for (i = 0; i < 320; i++) numbers[i] = (float)(count + i);
        /* The effect takes the front part, which is as large as the value */
        FX(SetValue, joints, numbers, sizeof numbers - 16 * (count * 2654435761u >> 22));
        FX(SetInt, joints_per_vertex, count);
        if (FAILED(FX(GetInt, joints_per_vertex, &number)) || number != count) wrong++;
        if (FAILED(FX(GetValue, joints, back, sizeof back)) || memcmp(back, numbers, sizeof back)) wrong++;
    }
    say("Large calls", "%d, %d mistakes", count, wrong);
}

static void test_hard(double seconds)
{
    HANDLE threads[SHARERS];
    int i;
    for (i = 0; i < LOCKS; i++) InitializeCriticalSection(&shelf_locks[i]);
    for (i = 0; i < SHARERS; i++) threads[i] = CreateThread(NULL, 0, share_memory, (void *)(ULONG_PTR)i, 0, NULL);
    Sleep((DWORD)(seconds * 1000));
    sharing = 0;
    WaitForMultipleObjects(SHARERS, threads, TRUE, INFINITE);
    say("Shared memory", "%ld blocks, %ld mistakes", shared, mistakes);
    make_large_calls(seconds);
}

static int by_size(const void *a, const void *b) { return *(const float *)a < *(const float *)b ? -1 : 1; }

static void fight(int groups, int rounds, double seconds)
{
    static float times[100000];
    double start = now(), start_busy = busy(), start_all = all_busy(), last = start, drawing = 0;
    int pictures, i;
    for (pictures = 0; now() - start < seconds * 1000 && pictures < 100000; pictures++) {
        MSG message;
        double time;
        calculate(rounds);
        time = now();
        draw_picture(groups, pictures);
        IDirect3DDevice9_Present(device, NULL, NULL, NULL, NULL);
        drawing += now() - time;
        while (PeekMessageA(&message, NULL, 0, 0, PM_REMOVE)) DispatchMessageA(&message);
        time = now();
        times[pictures] = (float)(time - last);
        last = time;
    }
    start_busy = busy() - start_busy, start_all = all_busy() - start_all, last -= start;
    qsort(times, pictures, sizeof *times, by_size);
    say("Battle", "%d units per picture, %d pictures", groups * GROUP, pictures);
    say("One picture takes", "%.2f ms on average, %.2f usually, %.2f for the slowest of 100", last / pictures, times[pictures / 2], times[pictures * 99 / 100]);
    say("Drawing takes the game's thread", "%.2f ms per picture", drawing / pictures);
    say("The game's thread works", "%.2f ms per picture", start_busy / pictures);
    say("All threads work", "%.2f ms per picture", start_all / pictures);
    start = now();
    for (i = 0; i < 50; i++) calculate(rounds);
    say("The game's own calculations take", "%.2f ms per picture", (now() - start) / 50);
}

/* Memory, as the game uses it: many small blocks, and each is given back after a while */
static void use_memory(void)
{
    static void *blocks[4096];
    unsigned number = 1, sum = 0;
    double start = now();
    int i;
    for (i = 0; i < 200000; i++) {
        unsigned place, size;
        number = number * 1103515245 + 12345;
        place = number >> 20;
        size = 8 + (number >> 8 & 127);
        game_free(blocks[place]);
        blocks[place] = i % 16 ? game_malloc(size) : game_calloc(size, 1);
        if (i % 32 == 0) blocks[place] = game_realloc(blocks[place], size * 2);
        *(unsigned *)blocks[place] = number;
        sum += *(unsigned *)blocks[place];
    }
    for (i = 0; i < 4096; i++) {
        game_free(blocks[i]);
        blocks[i] = NULL;
    }
    say("Memory", "%.1f ms for 200,000 blocks (%08x)", now() - start, sum);
}

/* Short copies and comparisons of names, and a few functions for numbers */
static void use_library(void)
{
    static const char *const names[] = {"GondorFighter", "GondorArcher", "MordorFighter", "RohanRohirrim", "ElvenWarrior", "DwarvenGuardian", "WildGoblinFighter", "IsengardUrukHai"};
    static char copies[8][64];
    static float matrices[2][16];
    double start = now(), value = 0;
    unsigned sum = 0;
    int i;
    for (i = 0; i < 100000; i++) {
        const char *name = names[i & 7], *other = names[(i * 5 + 3) & 7];
        size_t length = game_strlen(name);
        game_memcpy(copies[i & 7], name, length + 1);
        sum += (unsigned)length + (game_strcmp(copies[i & 7], other) == 0) + (game_strcmpi(copies[i & 7], other) == 0) * 2 + (game_strchr(name, 'F') != NULL);
        matrices[0][i & 15] = (float)i;
        game_memcpy(matrices[1], matrices[0], sizeof matrices[0]);
        sum += game_memcmp(matrices[1], matrices[0], sizeof matrices[0]) == 0;
        game_memset(matrices[1], 0, sizeof matrices[1]);
        value += game_floor(i * 0.37) + game_fabs(50000.0 - i);
    }
    say("Names and copies", "%.1f ms for 100,000 rounds (%08x, %.0f)", now() - start, sum, value);
}

/* The game reads its models in pieces of a few bytes */
static void read_small_pieces(void)
{
    static const char name[] = "G:\\battle.bin";
    unsigned piece[2], sum = 0;
    double start;
    int file, i;
    file = game_open(name, O_WRONLY | O_CREAT | O_TRUNC | O_BINARY, 0666);
    for (i = 0; i < 4096; i++) {
        unsigned data[128];
        int k;
        for (k = 0; k < 128; k++) data[k] = (unsigned)(i * 128 + k) * 2654435761u;
        game_write(file, data, sizeof data);
    }
    game_close(file);
    file = game_open(name, O_RDONLY | O_BINARY);
    start = now();
    for (i = 0; i < 100000; i++) {
        game_read(file, piece, sizeof piece);
        sum = (sum ^ piece[0] ^ piece[1]) * 16777619u;
        if (i % 4 == 3) game_lseek(file, 16, SEEK_CUR);
        if (i % 20000 == 19999) game_lseek(file, 0, SEEK_SET);
    }
    say("Small pieces of a file", "%.1f ms for 100,000 (%08x)", now() - start, sum);
    game_close(file);
}

/*
 * Textures that arrive during the battle, like those of a unit that comes into view for the first time. As with
 * most of the mod's, their smaller versions are missing, so they have to be made.
 */
static void load_textures(int groups, int rounds)
{
    const DWORD size = 128 + TEXTURE_SIZE * TEXTURE_SIZE;
    BYTE *file = calloc(1, size);
    DWORD *header = (DWORD *)file, *block = (DWORD *)(file + 128);
    double start = now(), slowest = 0, loading = 0;
    unsigned sum = 0;
    int i, level;
    header[0] = 0x20534444;    /* "DDS " */
    header[1] = 124;
    header[2] = 0x1007;
    header[3] = header[4] = TEXTURE_SIZE;
    header[19] = 32;
    header[20] = 4;
    header[21] = 0x35545844;    /* "DXT5" */
    header[27] = 0x1000;
    for (i = 0; i < TEXTURES; i++) {
        double before, after;
        DWORD place;
        HRESULT result;
        for (place = 0; place < (size - 128) / 16; place++) {
            DWORD number = (place + i * 7919) * 2654435761u;
            block[place * 4] = 0x00ff | number << 16;
            block[place * 4 + 1] = number;
            block[place * 4 + 2] = (0x5000 + (number >> 20)) | (0x2000 + (number >> 21)) << 16;
            block[place * 4 + 3] = number ^ number >> 7;
        }
        before = now();
        result = D3DXCreateTextureFromFileInMemoryEx(device, file, size, 0, 0, 0, 0, D3DFMT_UNKNOWN, D3DPOOL_MANAGED, D3DX_DEFAULT, D3DX_FILTER_BOX, 0, NULL, NULL, &loaded[i]);
        loading += now() - before;
        if (failed("Loaded texture", result)) return;
        FX(BeginParameterBlock);
        FX(SetTexture, skin, (IDirect3DBaseTexture9 *)loaded[i]);
        materials[i % MATERIALS] = FX(EndParameterBlock);
        calculate(rounds);
        draw_picture(groups, i);
        IDirect3DDevice9_Present(device, NULL, NULL, NULL, NULL);
        after = now();
        if (after - before > slowest) slowest = after - before;
    }
    say("New textures", "%.1f ms each for the game's thread, %.1f ms for the slowest picture, %.0f ms for %d pictures with one each", loading / TEXTURES, slowest, now() - start, TEXTURES);
    for (i = 0; i < TEXTURES; i++) for (level = 0; level < (int)IDirect3DTexture9_GetLevelCount(loaded[i]); level++) {
        D3DSURFACE_DESC desc;
        D3DLOCKED_RECT locked;
        IDirect3DTexture9_GetLevelDesc(loaded[i], level, &desc);
        if (FAILED(IDirect3DTexture9_LockRect(loaded[i], level, &locked, NULL, D3DLOCK_READONLY))) break;
        sum = check_number(sum, locked.pBits, (size_t)locked.Pitch * ((desc.Height + 3) / 4));
        IDirect3DTexture9_UnlockRect(loaded[i], level);
    }
    say("The textures look like", "%08x, %lu versions", sum, IDirect3DTexture9_GetLevelCount(loaded[0]));
    free(file);
}

static int battle(int argc, char **argv)
{
    int first = argc > 1 && argv[1][0] == '-' ? 3 : 1;    /* After "-mod" and a folder */
    int groups = argc > first ? atoi(argv[first]) : 500, rounds = argc > first + 1 ? atoi(argv[first + 1]) : 0, i;
    double seconds = argc > first + 2 ? atof(argv[first + 2]) : 5, hard = argc > first + 3 ? atof(argv[first + 3]) : 0;
    D3DPRESENT_PARAMETERS settings = {0};
    D3DADAPTER_IDENTIFIER9 chip;
    IDirect3D9 *direct3d;
    HWND window;
    char name[MAX_PATH];

    /* The add-on recognizes the game by these two, too */
    say("Like the game", "msvcr71 %s, mss32 %s", GetModuleHandleA("msvcr71.dll") ? "yes" : "no", LoadLibraryA("mss32.dll") ? "yes" : "no");
    if (argc > first + 4 && !strcmp(argv[first + 4], "addon")) {
        for (i = 0; i < 400 && !GetModuleHandleA("bfme2_accel.dll"); i++) Sleep(50);
        Sleep(1000);
        say("Add-on", GetModuleHandleA("bfme2_accel.dll") ? "loaded" : "missing");
    }
    for (i = 0; i < 3; i++) use_memory();
    for (i = 0; i < 3; i++) use_library();
    for (i = 0; i < 2; i++) read_small_pieces();
    direct3d = Direct3DCreate9(D3D_SDK_VERSION);
    GetModuleFileNameA(GetModuleHandleA("d3d9.dll"), name, sizeof name);
    say("Direct3D", "%s", name);
    if (!direct3d) return failed("Direct3D", E_FAIL);
    if (SUCCEEDED(IDirect3D9_GetAdapterIdentifier(direct3d, 0, 0, &chip))) say("Graphics chip", "%s", chip.Description);
    window = CreateWindowExA(0, "STATIC", "Battle", WS_POPUP | WS_VISIBLE, 100, 100, WIDTH, HEIGHT, NULL, NULL, NULL, NULL);
    settings.Windowed = TRUE;
    settings.SwapEffect = D3DSWAPEFFECT_DISCARD;
    settings.BackBufferFormat = D3DFMT_X8R8G8B8;
    settings.BackBufferWidth = WIDTH;
    settings.BackBufferHeight = HEIGHT;
    settings.EnableAutoDepthStencil = TRUE;
    settings.AutoDepthStencilFormat = D3DFMT_D24S8;
    settings.PresentationInterval = D3DPRESENT_INTERVAL_IMMEDIATE;
    if (failed("Device", IDirect3D9_CreateDevice(direct3d, 0, D3DDEVTYPE_HAL, window, D3DCREATE_HARDWARE_VERTEXPROCESSING, &settings, &device)) || make_things()) return 1;
    say("Ready", "%d materials, %d joints", MATERIALS, JOINTS);

    look_at_pictures("Pictures look like", groups, 0);
    fight(groups, rounds, seconds);
    load_textures(groups, rounds);
    if (hard > 0) test_hard(hard);
    look_at_pictures("At the end", groups, 0);
    say("End", "reached");
    return 0;
}

int main(int argc, char **argv)
{
    int result;
    out = fopen("G:\\battle.new", "w");
    if (!out) return 1;
    result = battle(argc, argv);
    fclose(out);
    MoveFileExA("G:\\battle.new", "G:\\battle.txt", MOVEFILE_REPLACE_EXISTING);
    return result;
}
