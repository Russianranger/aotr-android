/*
 * Draws with Direct3D 9 like the game does, to find out whether that works with the settings of the app, and
 * how much work it is for the processor. The game draws each unit with an effect, which is a shader with many
 * settings, and hands over the unit's bones each time. Most of a battle's drawing time goes into that.
 *
 *   i686-w64-mingw32-gcc -O2 -static -o draw.exe tools/made_up_game/draw.c
 *   draw.exe [groups] [seconds]
 *
 * It writes what it finds out to drawn.txt on drive G. tools/try_launcher.py also starts it in place of game.dat.
 * A test machine without a graphics chip may not get far. At the end it starts numbers.exe, if that is there, and
 * works for a while at a place that our program for measuring has to find.
 */
#define COBJMACROS
#define INITGUID
#include <d3dx9.h>
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <windows.h>

#define WIDTH 320
#define HEIGHT 240
#define BONES 40
#define UNITS_IN_GROUP 3
#define SIDE 9
#define FX(method, ...) effect->lpVtbl->method(effect, ##__VA_ARGS__)

typedef struct { float x, y, z, nx, ny, nz, u, v, bone; } Vertex;
typedef struct { float rotation[4], translation[4]; } Bone;
typedef HRESULT (WINAPI *CreateEffect)(IDirect3DDevice9 *, const void *, UINT, const D3DXMACRO *, ID3DXInclude *, DWORD, ID3DXEffectPool *, ID3DXEffect **, ID3DXBuffer **);

static const char effect_source[] =
    "struct BoneData { float4 Rotation; float4 Translation; };\n"
    "BoneData Bones[40];\n"
    "float4x4 World, View, Projection;\n"
    "struct Light { float3 Color; float3 Direction; };\n"
    "Light Lights[3];\n"
    "float3 Ambient; float4 Fog; float4 Tint; float Time; float3 Eye;\n"
    "texture Skin; sampler SkinSampler = sampler_state { Texture = <Skin>; MinFilter = Linear; MagFilter = Linear; MipFilter = Linear; };\n"
    "struct Out { float4 Position : POSITION; float4 Color : COLOR0; float2 Uv : TEXCOORD0; float FogAmount : TEXCOORD1; };\n"
    "Out Vertices(float3 position : POSITION, float3 normal : NORMAL, float2 uv : TEXCOORD0, float bone : TEXCOORD1) {\n"
    "  Out o; BoneData b = Bones[(int)bone];\n"
    "  float3 p = position + 2 * cross(b.Rotation.xyz, cross(b.Rotation.xyz, position) + b.Rotation.w * position) + b.Translation.xyz;\n"
    "  float3 n = normal + 2 * cross(b.Rotation.xyz, cross(b.Rotation.xyz, normal) + b.Rotation.w * normal);\n"
    "  float4 world = mul(float4(p, 1), World);\n"
    "  o.Position = mul(world, mul(View, Projection));\n"
    "  float3 worldNormal = normalize(mul(n, (float3x3)World)); float3 color = Ambient * Tint.rgb;\n"
    "  for (int i = 0; i < 3; i++) color += Lights[i].Color * Tint.rgb * max(0, dot(worldNormal, -normalize(Lights[i].Direction)));\n"
    "  o.Color = float4(color, Tint.a); o.Uv = uv + float2(Time * 0.1, 0);\n"
    "  o.FogAmount = saturate((distance(world.xyz, Eye) - Fog.x) / (Fog.y - Fog.x));\n"
    "  return o; }\n"
    "float4 Pixels(Out i) : COLOR { float4 c = tex2D(SkinSampler, i.Uv) * i.Color; c.rgb = lerp(c.rgb, Fog.zzz, i.FogAmount); return c; }\n"
    "technique Default { pass P0 { VertexShader = compile vs_2_0 Vertices(); PixelShader = compile ps_2_0 Pixels();\n"
    "  ZEnable = true; ZFunc = LessEqual; AlphaBlendEnable = false; CullMode = None; } }\n";

static FILE *out;

static void say(const char *name, const char *value)
{
    fprintf(out, "%s: %s\n", name, value);
    fflush(out);
}

static int failed(const char *name, HRESULT result)
{
    fprintf(out, "%s: %s", name, SUCCEEDED(result) ? "works\n" : "fails");
    if (FAILED(result)) fprintf(out, " with %08lx\n", result);
    fflush(out);
    return FAILED(result);
}

static double now(void)
{
    LARGE_INTEGER frequency, counter;
    QueryPerformanceFrequency(&frequency);
    QueryPerformanceCounter(&counter);
    return counter.QuadPart * 1000.0 / frequency.QuadPart;
}

/* What this thread alone has kept the processor busy, in milliseconds */
static double busy(void)
{
    FILETIME start, end, kernel, user;
    GetThreadTimes(GetCurrentThread(), &start, &end, &kernel, &user);
    return ((double)kernel.dwLowDateTime + user.dwLowDateTime) / 10000;
}

static IDirect3DDevice9 *device;
static IDirect3DVertexBuffer9 *vertices, *moving;
static IDirect3DIndexBuffer9 *indices;
static IDirect3DVertexDeclaration9 *layout;
static IDirect3DTexture9 *skin;
static ID3DXEffect *effect;

static int make_things(void)
{
    static const D3DVERTEXELEMENT9 elements[] = {
        {0, 0, D3DDECLTYPE_FLOAT3, 0, D3DDECLUSAGE_POSITION, 0}, {0, 12, D3DDECLTYPE_FLOAT3, 0, D3DDECLUSAGE_NORMAL, 0},
        {0, 24, D3DDECLTYPE_FLOAT2, 0, D3DDECLUSAGE_TEXCOORD, 0}, {0, 32, D3DDECLTYPE_FLOAT1, 0, D3DDECLUSAGE_TEXCOORD, 1}, D3DDECL_END()
    };
    Vertex *vertex;
    WORD *index;
    D3DLOCKED_RECT picture;
    int x, y;
    if (failed("Vertex buffer", IDirect3DDevice9_CreateVertexBuffer(device, SIDE * SIDE * sizeof(Vertex), 0, 0, D3DPOOL_MANAGED, &vertices, NULL))) return 1;
    if (failed("Moving vertex buffer", IDirect3DDevice9_CreateVertexBuffer(device, 5000 * 24, D3DUSAGE_DYNAMIC | D3DUSAGE_WRITEONLY, 0, D3DPOOL_DEFAULT, &moving, NULL))) return 1;
    if (failed("Index buffer", IDirect3DDevice9_CreateIndexBuffer(device, (SIDE - 1) * (SIDE - 1) * 12, 0, D3DFMT_INDEX16, D3DPOOL_MANAGED, &indices, NULL))) return 1;
    IDirect3DVertexBuffer9_Lock(vertices, 0, 0, (void **)&vertex, 0);
    for (y = 0; y < SIDE; y++) for (x = 0; x < SIDE; x++, vertex++) {
        Vertex v = {(x - 4) * 0.5f, (y - 4) * 0.5f, 0, 0, 0, -1, x / 8.0f, y / 8.0f, (float)((x * y) % BONES)};
        *vertex = v;
    }
    IDirect3DVertexBuffer9_Unlock(vertices);
    IDirect3DIndexBuffer9_Lock(indices, 0, 0, (void **)&index, 0);
    for (y = 0; y < SIDE - 1; y++) for (x = 0; x < SIDE - 1; x++) {
        WORD corner = (WORD)(y * SIDE + x), quad[6] = {corner, corner + 1, corner + SIDE, corner + 1, corner + SIDE + 1, corner + SIDE};
        memcpy(index, quad, sizeof quad);
        index += 6;
    }
    IDirect3DIndexBuffer9_Unlock(indices);
    if (failed("Vertex layout", IDirect3DDevice9_CreateVertexDeclaration(device, elements, &layout))) return 1;
    if (failed("Texture", IDirect3DDevice9_CreateTexture(device, 64, 64, 1, 0, D3DFMT_A8R8G8B8, D3DPOOL_MANAGED, &skin, NULL))) return 1;
    IDirect3DTexture9_LockRect(skin, 0, &picture, NULL, 0);
    for (y = 0; y < 64; y++) for (x = 0; x < 64; x++) ((DWORD *)((BYTE *)picture.pBits + y * picture.Pitch))[x] = 0xff000000 | (x * 4) << 16 | (y * 4) << 8 | 128;
    IDirect3DTexture9_UnlockRect(skin, 0);
    return 0;
}

static int make_effect(void)
{
    HMODULE library = LoadLibraryA("d3dx9_27.dll");
    CreateEffect create = library ? (CreateEffect)(void *)GetProcAddress(library, "D3DXCreateEffect") : NULL;
    ID3DXBuffer *errors = NULL;
    HRESULT result;
    if (!create) {
        say("Effect", "no library");
        return 1;
    }
    result = create(device, effect_source, sizeof effect_source - 1, NULL, NULL, 0, NULL, &effect, &errors);
    if (FAILED(result) && errors) say("Effect error", ID3DXBuffer_GetBufferPointer(errors));
    return failed("Effect", result);
}

/* One picture with many units, in the order of calls that the game uses */
static void draw_picture(int groups, float time)
{
    static Bone bones[BONES];
    static int offset;
    D3DXMATRIX world = {{{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1}}}, view = world;
    D3DXMATRIX projection = {{{0.1f, 0, 0, 0, 0, 0.13f, 0, 0, 0, 0, 0.01f, 0, 0, 0, 0.1f, 1}}};
    int group, unit, i;
    UINT passes, pass;
    IDirect3DDevice9_Clear(device, 0, NULL, D3DCLEAR_TARGET | D3DCLEAR_ZBUFFER, 0xff203040, 1, 0);
    IDirect3DDevice9_BeginScene(device);
    for (group = 0; group < groups; group++) {
        float light[18] = {0.5f, 0.5f, 0.5f, 0, 0, 1, 0.2f, 0.2f, 0.1f, 1, 0, 0, 0.1f, 0.1f, 0.2f, 0, 1, 0};
        D3DXVECTOR4 fog = {5, 200, 0.5f, 0}, tint = {1, (group % 10) / 10.0f, 1, 1}, ambient = {0.3f, 0.3f, 0.3f, 0}, eye = {0, 0, -10, 1};
        FX(SetTechnique, "Default");
        FX(SetMatrix, "View", &view);
        FX(SetMatrix, "Projection", &projection);
        FX(SetValue, "Lights", light, sizeof light);
        FX(SetVector, "Ambient", &ambient);
        FX(SetVector, "Fog", &fog);
        FX(SetVector, "Tint", &tint);
        FX(SetVector, "Eye", &eye);
        FX(SetFloat, "Time", time);
        FX(SetTexture, "Skin", (IDirect3DBaseTexture9 *)skin);
        IDirect3DDevice9_SetVertexDeclaration(device, layout);
        IDirect3DDevice9_SetStreamSource(device, 0, vertices, 0, sizeof(Vertex));
        IDirect3DDevice9_SetIndices(device, indices);
        FX(Begin, &passes, D3DXFX_DONOTSAVESHADERSTATE | D3DXFX_DONOTSAVESAMPLERSTATE);
        for (pass = 0; pass < passes; pass++) {
            FX(BeginPass, pass);
            for (unit = 0; unit < UNITS_IN_GROUP; unit++) {
                for (i = 0; i < BONES; i++) {
                    float angle = (float)sin(time + i + unit) * 0.2f;
                    Bone bone = {{0, 0, (float)sin(angle), (float)cos(angle)}, {0, 0, 0, 0}};
                    bones[i] = bone;
                }
                world._41 = (float)(group % 20) - 10;
                world._42 = (float)(group / 20 % 15) - 7;
                world._43 = (float)unit;
                FX(SetMatrix, "World", &world);
                FX(SetRawValue, "Bones", bones, 0, sizeof bones);
                FX(CommitChanges);
                IDirect3DDevice9_DrawIndexedPrimitive(device, D3DPT_TRIANGLELIST, 0, 0, SIDE * SIDE, 0, (SIDE - 1) * (SIDE - 1) * 2);
            }
            FX(EndPass);
        }
        FX(End);
        if (group % 4 == 0) {
            /* Something small that moves, such as an arrow: its corners go into a buffer that all of them share */
            struct { float x, y, z, w; DWORD color; float u; } *corner;
            if (offset + 3 > 5000) offset = 0;
            IDirect3DVertexBuffer9_Lock(moving, offset * 24, 3 * 24, (void **)&corner, offset ? D3DLOCK_NOOVERWRITE : D3DLOCK_DISCARD);
            for (i = 0; i < 3; i++) {
                corner[i].x = 20.0f + group % 280 + i * 4;
                corner[i].y = 20.0f + (i == 1) * 6;
                corner[i].z = 0.5f;
                corner[i].w = 1;
                corner[i].color = 0xffffc040;
            }
            IDirect3DVertexBuffer9_Unlock(moving);
            IDirect3DDevice9_SetVertexShader(device, NULL);
            IDirect3DDevice9_SetPixelShader(device, NULL);
            IDirect3DDevice9_SetTexture(device, 0, NULL);
            IDirect3DDevice9_SetFVF(device, D3DFVF_XYZRHW | D3DFVF_DIFFUSE | D3DFVF_TEX1 | D3DFVF_TEXCOORDSIZE1(0));
            IDirect3DDevice9_SetStreamSource(device, 0, moving, 0, 24);
            IDirect3DDevice9_DrawPrimitive(device, D3DPT_TRIANGLELIST, offset, 1);
            offset += 3;
        }
    }
    IDirect3DDevice9_EndScene(device);
}

/* The color in the middle of the picture, to see that something was drawn */
static void look_at_picture(void)
{
    IDirect3DSurface9 *screen = NULL, *copy = NULL;
    D3DLOCKED_RECT locked;
    unsigned sum = 0;
    int x, y;
    IDirect3DDevice9_GetRenderTarget(device, 0, &screen);
    IDirect3DDevice9_CreateOffscreenPlainSurface(device, WIDTH, HEIGHT, D3DFMT_X8R8G8B8, D3DPOOL_SYSTEMMEM, &copy, NULL);
    if (!screen || !copy || FAILED(IDirect3DDevice9_GetRenderTargetData(device, screen, copy)) || FAILED(IDirect3DSurface9_LockRect(copy, &locked, NULL, D3DLOCK_READONLY))) {
        say("Picture", "can't be read");
        return;
    }
    for (y = 0; y < HEIGHT; y++) for (x = 0; x < WIDTH; x++) sum = sum * 31 + (((DWORD *)((BYTE *)locked.pBits + y * locked.Pitch))[x] & 0xf0f0f0);
    fprintf(out, "Picture: %08x\n", sum);
    fprintf(out, "Middle: %06lx\n", ((DWORD *)((BYTE *)locked.pBits + HEIGHT / 2 * locked.Pitch))[WIDTH / 2] & 0xffffff);
    fflush(out);
    IDirect3DSurface9_UnlockRect(copy);
}

/* Lets the program from numbers.c calculate, and waits for it */
static void calculate(void)
{
    char command[] = "G:\\numbers.exe G:\\numbers.txt";
    STARTUPINFOA startup = {sizeof startup};
    PROCESS_INFORMATION process;
    if (!CreateProcessA(NULL, command, NULL, NULL, FALSE, CREATE_NO_WINDOW, NULL, "G:\\", &startup, &process)) return;
    say("Calculating", WaitForSingleObject(process.hProcess, 120000) ? "takes too long" : "done");
}

static volatile float sink;

static void __attribute__((noinline, aligned(256))) work(void)
{
    int i;
    for (i = 0; i < 200000; i++) sink = sink * 1.0001f - 0.0001f;
}

static void work_for(double milliseconds)
{
    double start = now();
    char place[20];
    sprintf(place, "%lx", (DWORD)(ULONG_PTR)work - (DWORD)(ULONG_PTR)GetModuleHandleA(NULL));
    say("Working at", place);
    while (now() - start < milliseconds) work();
}

int main(int argc, char **argv)
{
    /* As the game, it is started with "-mod" and a folder */
    int is_game = argc > 1 && argv[1][0] == '-', groups = argc > 1 && !is_game ? atoi(argv[1]) : 50, pictures = 0;
    double seconds = argc > 2 && !is_game ? atof(argv[2]) : 8, start, start_busy;
    HWND window;
    HMODULE library;
    IDirect3D9 *(WINAPI *create)(UINT);
    IDirect3D9 *direct3d;
    D3DADAPTER_IDENTIFIER9 chip;
    D3DPRESENT_PARAMETERS settings = {0};
    HRESULT result;

    out = fopen("G:\\drawn.txt", "w");
    if (!out) return 1;
    say("Settings for DXVK", getenv("DXVK_CONFIG") ? getenv("DXVK_CONFIG") : "none");
    library = LoadLibraryA("d3d9.dll");
    create = library ? (void *)GetProcAddress(library, "Direct3DCreate9") : NULL;
    direct3d = create ? create(D3D_SDK_VERSION) : NULL;
    say("Direct3D", !create ? "missing" : direct3d ? "works" : "finds no graphics chip");
    if (!direct3d) goto end;
    if (SUCCEEDED(IDirect3D9_GetAdapterIdentifier(direct3d, 0, 0, &chip))) say("Graphics chip", chip.Description);
    window = CreateWindowExA(0, "STATIC", "Direct3D", WS_POPUP | WS_VISIBLE, 100, 100, WIDTH, HEIGHT, NULL, NULL, NULL, NULL);
    settings.Windowed = TRUE;
    settings.SwapEffect = D3DSWAPEFFECT_DISCARD;
    settings.BackBufferFormat = D3DFMT_X8R8G8B8;
    settings.BackBufferWidth = WIDTH;
    settings.BackBufferHeight = HEIGHT;
    settings.EnableAutoDepthStencil = TRUE;
    settings.AutoDepthStencilFormat = D3DFMT_D24S8;
    settings.PresentationInterval = D3DPRESENT_INTERVAL_IMMEDIATE;
    result = IDirect3D9_CreateDevice(direct3d, 0, D3DDEVTYPE_HAL, window, D3DCREATE_HARDWARE_VERTEXPROCESSING, &settings, &device);
    if (failed("Device", result) || make_things() || make_effect()) goto end;

    /* The first pictures are slow, because everything is new */
    for (; pictures < 10; pictures++) {
        draw_picture(groups, pictures * 0.1f);
        if (pictures < 9) result = IDirect3DDevice9_Present(device, NULL, NULL, NULL, NULL);
    }
    look_at_picture();
    if (failed("Showing it", result)) goto end;
    start = now(), start_busy = busy();
    for (pictures = 0; now() - start < seconds * 1000; pictures++) {
        MSG message;
        draw_picture(groups, pictures * 0.1f);
        IDirect3DDevice9_Present(device, NULL, NULL, NULL, NULL);
        while (PeekMessageA(&message, NULL, 0, 0, PM_REMOVE)) DispatchMessageA(&message);
    }
    fprintf(out, "Pictures: %d\n", pictures);
    fprintf(out, "Milliseconds for each: %.2f\n", (now() - start) / pictures);
    fprintf(out, "Of these, this thread was busy for: %.2f\n", (busy() - start_busy) / pictures);
end:
    calculate();
    work_for(8000);
    say("End", "reached");
    fclose(out);
    return 0;
}
