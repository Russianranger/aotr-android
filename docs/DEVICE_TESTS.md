# Device tests

Results from real hardware. Add a row for every run, newest first, including the ones that fail.

| Date | Device | App and version | Game | Scene | Result |
| --- | --- | --- | --- | --- | --- |
| 26 Dec 2026 | Ayn Thor (model not recorded) | Winlator (version not recorded) | Age of the Ring | Normal play | 30 FPS or better |
| 26 Dec 2026 | Same | Same | Same | Dense battles | Lower than normal play; not measured |

## What to record

1. The Thor model, and the app name and version.
2. The container settings: screen size, graphics driver and its version, DX wrapper and its version, Box64 preset, environment variables, processor cores.
3. The game version, and how it was started: directly or through the official launcher.
4. Usual and lowest FPS.

## Worth comparing

Change one thing at a time, in Winlator settings under the container "Age of the Ring".

| Setting | Why |
| --- | --- |
| `WINEESYNC` 0 or 1, under Environment Variables | We turned it off because starts hung. It may cost a little speed |
| Processor cores: leave out the slow ones | The game does most of its work on one thread, which should stay on a fast core |
| Graphics driver: Turnip or Vortek | The launcher picks Turnip on Snapdragon devices |

## Dense-battle test

Use one save so that runs can be compared.

1. Save a skirmish in the middle of a dense battle.
2. Load that save, wait ten seconds, then watch the FPS counter for one minute without touching anything.
3. Write down the usual and lowest FPS.
4. Change one thing, restart the game, and repeat from step 2.
