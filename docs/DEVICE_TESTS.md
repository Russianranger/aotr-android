# Device tests

Results from real hardware. Add a row for every run, newest first, including the ones that fail.

| Date | Device | App and version | Game | Scene | Result |
| --- | --- | --- | --- | --- | --- |
| 1 Jan 2027 | Ayn Thor, 16 GB of memory, 1 TB of storage, Android 13 | AotR Android, test build 73 | Version 10.1.0 | Updating the game | Works. The mod's launcher installed its engine, went to 10.1.1 (8 files) in about 20 seconds, and then checked all files for 12 and a half minutes. After that it started the game |
| 1 Jan 2027 | Same | Same | Version 10.1.0 | Playing, 11 minutes in all | **30 FPS in most minutes:** 29, 30, 30, 30, 20, 30 and 28 on average. In the minute with 20, a map seems to load for about 20 seconds. Apart from that, 2 to 4 seconds of each minute are below 27, with stops of up to a second. About 70 seconds from Play to the first picture, then 24 FPS for two and a half minutes, which looks like a video. The fastest core didn't go above 2.5 of its 3.2 GHz, without any sign of heat. The player would like it faster |
| 1 Jan 2027 | Same | Same | Version 10.1.0, from the official ZIP | Installing | Works. 63,706 files and 27.7 GB in 10 minutes |
| 29 Dec 2026 | Same | AotR Android, test build 66 | Version 9.2.0 | Updating the game | The same crash, now with its reason: [this launcher is too old](DEVELOPMENT.md#launchers-that-are-too-old) for what the mod's server sends. Everything before that worked |
| 28 Dec 2026 | Same | AotR Android, test build 64 | Version 9.2.0 | Updating the game | The mod's launcher crashes about 15 seconds after the start. It reaches its server, which offers version 10.1.1, and stops while it compares the versions. Builds up to 64 can't say why |
| 28 Dec 2026 | Same | AotR Android, test build 60 | Version 9.2.0, from the mod's own installer | Installing, and the first start | Both work. 51,540 files and 22.1 GB in 14 minutes, 4 of them for deleting an unfinished installation. FPS not recorded |
| 28 Dec 2026 | Same | AotR Android, test build 47 or 48 | Installer of version 9.2.0, on the SD card, run in Windows | Installing | Too slow to use: after 5 hours it was about two thirds through, at the sounds. [Why](DEVELOPMENT.md#why-windows-is-slow-with-big-folders) |
| 27 Dec 2026 | Same | Same | Same | Same | It runs. About halfway done when reported, and much slower than on a PC |
| 26 Dec 2026 | Ayn Thor (model not recorded) | Winlator (version not recorded) | Age of the Ring | Normal play | 30 FPS or better |
| 26 Dec 2026 | Same | Same | Same | Dense battles | Lower than normal play; not measured |

## What to record

Press **Export logs** in the launcher after a test, and send that file along. It has the device, the settings, how long an installation took, and how fast the game ran in every second. The FPS are only in there if **Show FPS** is on. It holds no serial numbers, but look through it before you post it in public.

If a battle is slow, turn on **Measure the next game** before you play it. Then the log also says [what keeps the game busy](DEVELOPMENT.md#what-keeps-the-game-busy). It costs a little speed, so don't compare the FPS of such a game with others.

Add what the file can't know:

1. The Thor model.
2. What happened in the game at which time, such as "dense battle from 20:15 to 20:20".
3. The device's performance mode and fan setting.
4. Anything that looked, sounded or felt wrong.

## Worth comparing

Change one thing at a time, in Winlator settings under the container "Age of the Ring".

| Setting | Why |
| --- | --- |
| The Thor's performance mode, such as High Performance, with the fan on Smart or Sport | The game needs one fast core. This setting is in Android's quick settings, not in Winlator's |
| Box64 0.4.4-aotr or 0.4.4, in Winlator's own settings | [Our version](DEVELOPMENT.md#what-makes-the-game-faster) is faster in tests, but not proven with the game |
| **BFME2 Accelerator** on or off, in the launcher | [This add-on](DEVELOPMENT.md#the-bfme2-accelerator) gained a lot in our test battle. Nobody has tried it with the game on a device yet |
| Processor cores: leave out the slow ones | The game does most of its work on one thread, which should stay on a fast core |
| Graphics driver: Turnip or Vortek | The launcher picks Turnip on Snapdragon devices |

## Dense-battle test

Use one save so that runs can be compared.

1. Save a skirmish in the middle of a dense battle.
2. Load that save, wait ten seconds, then wait three more minutes without touching anything.
3. Leave the game and press **Export logs**. The file has the speed of every second.
4. Change one thing, restart the game, and repeat from step 2.
