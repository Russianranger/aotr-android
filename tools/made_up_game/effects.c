/*
 * Times the drawing library that the game sets up each unit with, d3dx9_27.dll, without a graphics chip: the
 * device is made up and does nothing. See "What makes the game faster" in docs/DEVELOPMENT.md.
 *
 *   i686-w64-mingw32-gcc -O2 -static -o effects.exe tools/made_up_game/effects.c
 *   effects.exe microsoft d3dx9_27.dll
 */
#define COBJMACROS
#define INITGUID
#include <d3dx9.h>
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <windows.h>

#define BONES 40
#define GROUPS 50
#define UNITS_IN_GROUP 3
#define ROUNDS 7
#define FX(method, ...) effect->lpVtbl->method(effect, ##__VA_ARGS__)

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


static int calls;
static float sum;

typedef struct { const void *table; DWORD *code; UINT size; } Shader;
static HRESULT WINAPI shader_query(Shader *s, REFIID id, void **object) { *object = s; return D3D_OK; }
static ULONG WINAPI shader_ref(Shader *s) { return 2; }
static HRESULT WINAPI shader_device(Shader *s, IDirect3DDevice9 **device);
static HRESULT WINAPI shader_code(Shader *s, void *data, UINT *size)
{
    if (data) memcpy(data, s->code, s->size);
    *size = s->size;
    return D3D_OK;
}
static const void *const shader_table[] = {shader_query, shader_ref, shader_ref, shader_device, shader_code};

#define DEVICE IDirect3DDevice9 *device
static HRESULT WINAPI query(DEVICE, REFIID id, void **object) { *object = device; return D3D_OK; }
static ULONG WINAPI ref(DEVICE) { return 2; }
static HRESULT WINAPI caps(DEVICE, D3DCAPS9 *caps)
{
    memset(caps, 0, sizeof *caps);
    caps->VertexShaderVersion = D3DVS_VERSION(3, 0);
    caps->PixelShaderVersion = D3DPS_VERSION(3, 0);
    caps->MaxVertexShaderConst = 256;
    caps->MaxTextureBlendStages = 8;
    caps->MaxSimultaneousTextures = 8;
    caps->MaxActiveLights = 8;
    return D3D_OK;
}
static HRESULT WINAPI parameters(DEVICE, D3DDEVICE_CREATION_PARAMETERS *p) { memset(p, 0, sizeof *p); p->DeviceType = D3DDEVTYPE_HAL; p->BehaviorFlags = D3DCREATE_HARDWARE_VERTEXPROCESSING; return D3D_OK; }
static HRESULT WINAPI make_shader(DEVICE, const DWORD *code, Shader **shader)
{
    const DWORD *end = code + 1;
    /* Comments and instructions say how long they are */
    while (*end != 0xFFFF) end += 1 + ((*end & 0xFFFF) == 0xFFFE ? *end >> 16 & 0x7FFF : *end >> 24 & 15);
    *shader = calloc(1, sizeof **shader);
    (*shader)->table = shader_table;
    (*shader)->size = (UINT)(end + 1 - code) * 4;
    (*shader)->code = memcpy(malloc((*shader)->size), code, (*shader)->size);
    return D3D_OK;
}
static HRESULT WINAPI set_shader(DEVICE, void *shader) { calls++; return D3D_OK; }
static HRESULT WINAPI set_floats(DEVICE, UINT start, const float *values, UINT count) { calls++; sum += values[0]; return D3D_OK; }
static HRESULT WINAPI set_numbers(DEVICE, UINT start, const int *values, UINT count) { calls++; return D3D_OK; }
static HRESULT WINAPI set_texture(DEVICE, DWORD stage, IDirect3DBaseTexture9 *texture) { calls++; return D3D_OK; }
static HRESULT WINAPI set_sampler(DEVICE, DWORD stage, D3DSAMPLERSTATETYPE type, DWORD value) { calls++; return D3D_OK; }
static HRESULT WINAPI set_state(DEVICE, D3DRENDERSTATETYPE type, DWORD value) { calls++; return D3D_OK; }
static HRESULT WINAPI set_stage(DEVICE, DWORD stage, D3DTEXTURESTAGESTATETYPE type, DWORD value) { calls++; return D3D_OK; }

static IDirect3DDevice9Vtbl table = {
    .QueryInterface = query, .AddRef = ref, .Release = ref, .GetDeviceCaps = caps, .GetCreationParameters = parameters,
    .CreateVertexShader = (void *)make_shader, .CreatePixelShader = (void *)make_shader, .SetVertexShader = (void *)set_shader,
    .SetPixelShader = (void *)set_shader, .SetVertexShaderConstantF = set_floats, .SetPixelShaderConstantF = set_floats,
    .SetVertexShaderConstantI = set_numbers, .SetPixelShaderConstantI = set_numbers, .SetVertexShaderConstantB = (void *)set_numbers,
    .SetPixelShaderConstantB = (void *)set_numbers, .SetTexture = set_texture, .SetSamplerState = set_sampler, .SetRenderState = set_state,
    .SetTextureStageState = set_stage,
};
static struct { IDirect3DDevice9Vtbl *table; } made_up = {&table};
static HRESULT WINAPI shader_device(Shader *s, IDirect3DDevice9 **device) { *device = (IDirect3DDevice9 *)&made_up; return D3D_OK; }

static double now(void)
{
    LARGE_INTEGER frequency, counter;
    QueryPerformanceFrequency(&frequency);
    QueryPerformanceCounter(&counter);
    return counter.QuadPart * 1000.0 / frequency.QuadPart;
}

static void draw(ID3DXEffect *effect, float time)
{
    static Bone bones[BONES];
    D3DXMATRIX world = {{{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1}}}, view = world;
    D3DXMATRIX projection = {{{0.1f, 0, 0, 0, 0, 0.13f, 0, 0, 0, 0, 0.01f, 0, 0, 0, 0.1f, 1}}};
    int group, unit;
    UINT passes, pass;
    for (group = 0; group < GROUPS; group++) {
        float light[18] = {0.5f, 0.5f, 0.5f, 0, 0, 1, 0.2f, 0.2f, 0.1f, 1, 0, 0, 0.1f, 0.1f, 0.2f, 0, 1, 0};
        D3DXVECTOR4 fog = {5, 200, 0.5f, 0}, tint = {1, (group % 10) / 10.0f, 1, 1}, ambient = {0.3f, 0.3f, 0.3f, 0}, eye = {0, 0, -10, 1};
        view._41 = time;
        FX(SetTechnique, "Default");
        FX(SetMatrix, "View", &view);
        FX(SetMatrix, "Projection", &projection);
        FX(SetValue, "Lights", light, sizeof light);
        FX(SetVector, "Ambient", &ambient);
        FX(SetVector, "Fog", &fog);
        FX(SetVector, "Tint", &tint);
        FX(SetVector, "Eye", &eye);
        FX(SetFloat, "Time", time);
        FX(Begin, &passes, D3DXFX_DONOTSAVESTATE | D3DXFX_DONOTSAVESHADERSTATE | D3DXFX_DONOTSAVESAMPLERSTATE);
        for (pass = 0; pass < passes; pass++) {
            FX(BeginPass, pass);
            for (unit = 0; unit < UNITS_IN_GROUP; unit++) {
                world._41 = (float)(group % 20) - 10;
                world._42 = (float)(group / 20 % 15) - 7;
                world._43 = (float)unit;
                FX(SetMatrix, "World", &world);
                FX(SetRawValue, "Bones", bones, 0, sizeof bones);
                FX(CommitChanges);
            }
            FX(EndPass);
        }
        FX(End);
    }
}

int main(int argc, char **argv)
{
    HMODULE library = LoadLibraryA(argc > 2 ? argv[2] : "d3dx9_27.dll");
    CreateEffect create = library ? (CreateEffect)(void *)GetProcAddress(library, "D3DXCreateEffect") : NULL;
    ID3DXEffect *effect = NULL;
    ID3DXBuffer *errors = NULL;
    HRESULT result;
    int round, i;
    char from[MAX_PATH] = "";
    GetModuleFileNameA(library, from, sizeof from);
    if (!create) return 1;
    result = create((IDirect3DDevice9 *)&made_up, effect_source, sizeof effect_source - 1, NULL, NULL, 0, NULL, &effect, &errors);
    if (FAILED(result)) {
        printf("%s_effects 0  (%s: %lx %s)\n", argc > 1 ? argv[1] : "", from, result, errors ? (char *)ID3DXBuffer_GetBufferPointer(errors) : "");
        return 1;
    }
    printf("%s_effects", argc > 1 ? argv[1] : "");
    for (round = 0; round < ROUNDS; round++) {
        double start = now();
        calls = 0;
        for (i = 0; i < 10; i++) draw(effect, round + i * 0.1f);
        printf(" %.2f", now() - start);
    }
    printf("  (%s: %d calls, %g)\n", from, calls, sum);
    return 0;
}
