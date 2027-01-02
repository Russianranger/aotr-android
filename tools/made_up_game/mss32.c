/*
 * A stand-in for the game's sound library, without any sound: the BFME2 Accelerator recognizes the game by it, too.
 * See battle.c.
 */
__declspec(dllexport) int __stdcall AIL_startup(void)
{
    return 1;
}
