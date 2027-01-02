# Research

What we know about running Age of the Ring on Android, with sources. Last updated 2 January 2027.

## Where things stand

- **It runs.** In our app, the mod stays at 30 FPS for most of a match on an Ayn Thor, [measured on 1 January 2027](DEVICE_TESTS.md). Dense battles drop below that, and so do moments when something new shows up.
- **It gets its own app.** We are building a one-game Android app from Winlator. [WoW Forever for Android](https://github.com/jaredgei/wow-forever-android) shows the finished shape: a one-game launcher that its maker tested on the Thor.
- **Nobody has done this yet.** A search of the web and GitHub found no Android launcher for the mod.

| Goal | Outlook | Main catch |
| --- | --- | --- |
| Install from URL, ZIP or folder | Yes | The official download is a Windows installer in a ZIP. Running it took hours, so the app unpacks it |
| Controller play | Yes | The game has no controller support and its menus only take a mouse |
| 30 FPS minimum | Yes in normal play | Dense battles drop, as they do on gaming PCs |
| Offline switch | Yes | Covers the single-player modes; online play should wait |
| Ayn Thor | Yes | Aim for the Snapdragon 8 Gen 2 models, not the Lite |

## The mod

Age of the Ring is a whole game in one download. Since version 9 it [needs no original game](https://lutris.net/games/the-age-of-the-ring/). The latest version is [10.1.1, from 18 December 2026](https://ageofthering.net/changelog/).

| Part | What it is |
| --- | --- |
| Download | [ageofthering.net/download](https://ageofthering.net/download) forwards to the current ZIP. Version 10.1.0 was [20,464,834,546 bytes][aa116] |
| Installer | An [Inno Setup][aa61] program inside that ZIP, with numbered `.bin` files next to it. [What version 9.2.0 does](#what-the-installer-does). It [runs silently under Wine][lutrisscript], in 15 to 20 minutes on a PC. On a Thor it wasn't done [after five hours](DEVICE_TESTS.md) |
| Folders | `aotr` (the mod), `rotwk` and `bfme2` (the base games), side by side |
| Program | `rotwk\game.dat`, a 32-bit Direct3D 9 game with version resource [2.1.2614.37001][aa143] |
| Files | [More than 56,500 loose files][fps], mostly sounds, models and textures. Version 9.2.0 installs 51,538, and 25,841 of them are in one folder, `aotr\data\audio\sounds` |
| Settings and saves | `%APPDATA%\Age of the Ring` |

The start command, run from the `rotwk` folder ([source][fpsstart]):

```
lotrbfme2ep1.exe -mod "<install folder>\aotr"
```

The mod's own launcher [used the same command][aa142] from August 2025 to January 2026, so it holds for version 9 too. There is a second `lotrbfme2ep1.exe` in `aotr`, which [Lutris][lutrisscript] points to. The mod's launcher doesn't use it.

Things the launcher has to handle:

- **`Options.ini` must exist before the first start.** Without it the game runs a 2005 speed test that [can crash on modern processors][fps].
- **Registry keys** live under `HKLM\SOFTWARE\WOW6432Node\AotR`. [The full list](#what-the-installer-does).
- **The original games' keys** are under [`SOFTWARE\Electronic Arts\Electronic Arts`][vs49688]. Another launcher's author says that the mod's launcher [fills them in while it runs][beaconreg]. We write the same values to both places.
- **The official launcher** is a [64-bit PyQt6 app][aa62] that [may not work under Wine](https://lutris.net/games/the-age-of-the-ring/), so we start the game directly. [Beacon](https://github.com/Hearth-Organization/beacon), a launcher for Linux, says the same, and suggests the new installer instead. It uses [Qt 6.7.3][aa209] and [Python 3.12][aa210]. Both a test program made with the same two and the launcher from version 9.2.0 run in our app. That launcher [can't read the server's answers any more](DEVELOPMENT.md#launchers-that-are-too-old), though. The mod team offers no separate download for a newer one.
- **The engine has its own version** since [16 December 2026](https://ageofthering.net/changelog/engine/), the day of launcher 2.2.1 and version 10.1.0.
- **Since then, the installer doesn't put `rotwk\game.dat` into the game's folder**, which is that engine. It is in the folder of the mod's launcher, and that launcher [copies it into the game][aa1264] at its first start. [More about that below](#the-mods-launcher).
- **Tacitus** (`rotwk\dinput8.dll`) is the client for online matches. Version 10 comes with it. Wine ignores it, because it prefers its own `dinput8.dll`. Matches online would need an override for that.
- **Updates** come through the official launcher, also big ones: version 10.0 [came out there and on ModDB](https://www.moddb.com/mods/the-horse-lords-a-total-modification-for-bfme/news/age-of-the-ring-100-released). It [compares the files](https://www.moddb.com/news/age-of-the-ring-goes-standalone) of an installation with the newest version, then adds, replaces and deletes files to match. One player's copy went from [9.2.2][aa141] to [10.0.0][aa160], [10.0.2][aa1255] and [10.1.1][aa1262] in the same folder. The ZIP is still 10.1.0. We have no documented update feed.
- **Campaigns started on version 9** need a change to go on in version 10, which added a mission. The official launcher [offers to make it][aa259], but only for the game's own campaign autosaves, not for saves the player named.
- **Unsettled:** the [60 FPS pack][fpsstart] and a [submod's guide][realms] start the game directly, but [another project's notes][aa634] say it only started reliably with the official launcher open.

### What the installer does

We read this from the installer of version 9.2.0 itself, on 28 December 2026. [What is different in version 10.1.0](#the-installer-of-version-1010) comes below.

- It was made with Inno Setup 6.1 or 6.2. The program is 5.6 MB, and the ten `.bin` files hold 14.8 GB.
- Everything is packed with LZMA2 in one piece of 660 blocks. Each block can be unpacked without the others, but we don't use that yet. The game takes up 22.1 GB, in 3,593 folders.
- First it deletes `aotr`, `rotwk` and `bfme2`, if the folder it was given holds them.
- Two files go to `%APPDATA%\Age of the Ring`: `Options.ini` and `Launcher Files\config\aotr_settings.ini`.
- At the end, it is set up to open three web pages and the mod's launcher.

These registry values come from the installer's own program, not from its lists, so the app has to know them (`GameRegistry.defaults`). All are under `HKLM\SOFTWARE\WOW6432Node\AotR`, with `{app}` for the folder of the installation:

| Key | Values |
| --- | --- |
| The key itself | `InstallPath` = `{app}\aotr`, `StandalonePath` = `{app}`, `Version` = `9.2.0`, `AppDataPath` = `%APPDATA%\Age of the Ring` |
| `Standalone\The Battle for Middle-earth II` | `InstallPath` = `{app}\bfme2`, `Language` = `english`, `MapPackVersion` = 65536, `UseLocalUserMaps` = 0, `UserDataLeafName` = `My Battle for Middle-earth(tm) II Files`, `Version` = 65539 |
| The same, `\lotrbfme2.exe` | Default = `{app}\bfme2\lotrbfme2.exe`, `Path` = `{app}\bfme2` |
| `Standalone\The Lord of the Rings, The Rise of the Witch-king` | `InstallPath` = `{app}\rotwk`, `Language` = `English`, `MapPackVersion` = 65536, `UseLocalUserMaps` = 0, `UserDataLeafName` = `Age of the Ring`, `Version` = 65539 |
| `\ergc` in each of these two | Default = 20 random letters and digits, made up during the installation |

The installer of version 10.1.0 writes the same ones. It only adds `EngineVersion` = `1.1.0` next to the mod's own version. `tools/installers/show_code.py` shows what an installer's program does.

### The installer of version 10.1.0

On 29 December 2026, [our check](DEVELOPMENT.md#checking-a-new-installer) read 9.9 MB of the official download: the list of files in the ZIP, the installer's program, and the first 2 MB of its data. The app recognizes the ZIP and its parts, reads the lists, and unpacked the first file correctly. It is made in the same way as the one before: Inno Setup 6.1, LZMA2 in one piece, and nothing that the app can't do.

| | Version 9.2.0 | Version 10.1.0 |
| --- | --- | --- |
| Download | 14.8 GB in ten `.bin` files | 20.5 GB in fourteen, in a ZIP that doesn't compress them |
| Files | 51,538 | 63,706 |
| Space for the game | 22.1 GB | 27.7 GB |
| `rotwk\game.dat` | 11.3 MB | 11.4 MB, in the folder of the mod's launcher |
| New in `rotwk` | | Tacitus and `d3dx9_27.dll` |
| `AotR_Launcher.exe` | 69.6 MB, from 30 November 2025 | 51.0 MB, from 13 December 2026 |

The data is packed in blocks of about 1 MB that don't need each other. In version 9.2.0 they had 33 MB. So a file can be unpacked with little more than its own data, and several processor cores could work at the same time.

## The mod's launcher

On 30 December 2026, we [tried version 2.2.1](DEVELOPMENT.md#trying-the-mods-launcher) on our Android test machine. It is the one from the installer of version 10.1.0. **It works in our Windows layer:** it opened, reached its server, and put the engine in place four seconds after its start. It also contains its own source files, which answered some questions:

- **It starts the game with the same command as our app**, `rotwk\lotrbfme2ep1.exe -mod <folder>\aotr` in the folder `rotwk`, and changes nothing in the registry for that. So version 10 doesn't need it to be open.
- **The engine is in `%APPDATA%\Age of the Ring\Launcher Files\engine\<version>`.** A list, `engine_manifest.json`, has the checksums and says which file is what. In version 1.1.0 there are two: `gamedats\game.dat`, and `gamedats\delayfix.dat` for matches over the internet. Other versions can have files for `rotwk\mss` as well.
- **At its first start, it installs the version that the registry value `EngineVersion` names**, even without a network. After that it downloads the one that its server names. On that day this was 1.1.1.
- **It checks each file in `aotr`, `rotwk` and `bfme2`** against a list from its server, and offers to delete the ones it doesn't know. It ignores names with `.git` in them.
- **It converts campaigns from before version 10.** If it finds such saves when it opens, it asks three questions about the story and changes all of them. This can't be skipped.
- **Its window has 1200 x 760 pixels.** On a screen of 720 lines, the bar with the button to close it is cut off.
- **Without the folder `Launcher Files`, it crashes at the start**, because it can't write its log. The installer creates that folder. A copied game folder doesn't bring it along.

## Why Winlator

| Project | License | For | Against |
| --- | --- | --- | --- |
| [Winlator 11.3](https://github.com/brunodev85/winlator-app) | LGPL-2.1 | Proven with this mod on the Thor; 280 source files; gamepad mapping | No second-screen code; its app name is built into the Windows layer |
| [GameNative 1.4.2](https://github.com/utkarshdalal/GameNative) | GPL-3.0 | Folder import, bottom-screen touchpad | Not tried with this mod; some [closed-source files][gnnotices]; always-on usage analytics; 2,035 source files |
| [WoW Forever](https://github.com/jaredgei/wow-forever-android) | GPL-3.0 | A finished one-game app, tested on the Thor | [32-bit Windows support removed][wowtrim], which this game needs |
| [WinNative](https://github.com/WinNative-Emu/WinNative) | GPL-3.0 | Two code translators | Carries console emulators and store features to strip out |

- One tester saw [Dishonored run at 112 to 130 FPS in Winlator and 28 to 35 in GameNative](https://averagetechnerds.com/android-handheld-setup-lessons-fixes/) on an Odin 3.
- A separate helper app would not be enough: Winlator [doesn't let other apps start a game][wlmanifest].
- GameNative's second-screen code would make this app GPL-3.0. We write our own to stay with Winlator's LGPL-2.1.

## Performance

The game is capped at 30 FPS and [runs its rules and its drawing on one thread](https://github.com/OhadBaehr/bfme2-accelerator). When frames take longer than 33 ms, [the battle itself slows down](https://github.com/hansnery/sage-boost#performance-plugin-in-detail). Measurements of the same engine elsewhere:

| Machine and game | Scene | Before fixes | After fixes |
| --- | --- | --- | --- |
| [Core i7-11800H, RTX 3060](https://github.com/hengric/rotwk-turbo), Witch-king 2.02 with Ennorath | 2,400 soldiers fighting | 18.6 FPS | 29.2 FPS |
| [Apple M3 Max through Wine][macperf], Witch-king 2.02 | Own base, no fighting | 8 to 11 FPS | 30 FPS |
| Same Mac | Small battle | About 11 FPS | 22 to 30 FPS |

That Mac's GPU was only 11 to 16% busy, so lowering the resolution alone is unlikely to rescue a dense battle.

**In the app since 1 January 2027:** DXVK's setting for this game, and a Box64 that turns fractions into whole numbers faster. [What they do, and what didn't help](DEVELOPMENT.md#what-makes-the-game-faster). The launcher also starts the game with low shadows, water and effects.

Things to try next, in order:

1. **The Thor's own settings.** In the first match we have a log of, the fastest core never ran above 2.5 of its 3.2 GHz.
   - A higher performance mode, with the fan on Smart. [A guide for its sister device, the Odin 2](https://joeysretrohandhelds.com/guides/ayn-odin-2-setup-guide/), recommends that fan setting for High Performance. On a Thor, though, [one tester saw no difference](https://averagetechnerds.com/android-handheld-setup-lessons-fixes/) between the modes in two benchmarks.
   - Only one screen. [A reviewer measured](https://droix.net/blogs/en-gb/ayn-thor-handheld-review/) a noticeably slower processor with both of them on.
2. **The [BFME2 Accelerator](#the-bfme2-accelerator)** (MIT), an add-on by someone else. It is the largest gain that we have measured so far, though only with our own test program. Since test build 88, the app has a switch for it.
3. **[sage-boost](https://github.com/hansnery/sage-boost)** (MIT) is made for this mod's own program and can skip drawing a frame so the battle keeps full speed. It loads by itself from `rotwk\mss`, but has to be compiled or taken from another mod's launcher. Not confirmed on 10.1.1.
4. **What the log shows.** [Measure the next game](DEVELOPMENT.md#what-keeps-the-game-busy) tells us which parts of the game need the most time on the Thor. Some of them could get a faster replacement, like the ones that the accelerator has.
5. **Smaller default skirmishes** with fewer computer armies.

### The BFME2 Accelerator

[This add-on](https://github.com/OhadBaehr/bfme2-accelerator) changes the running game, and no files. Its main idea: the game's only busy thread hands its drawing over to a second one. The player can turn it on in our launcher. [How it is built in](DEVELOPMENT.md#the-bfme2-accelerator).

`tools/made_up_game/battle.c` is a made-up battle. It draws with the same libraries as the game and in the same order, and also does what the game does while it loads. To the add-on, it looks like an engine that it doesn't know. The mod's 1.1.1 should look the same to it, so the real game should get the same parts. The times are for the game's own thread, inside our app on GitHub's Arm machines. They have two kinds of processors: the N2 is related to the Thor's middle cores, and the V3 is newer than its fastest one.

| What | Neoverse N2 | Neoverse V3 |
| --- | --- | --- |
| Drawing 1,200 models | 1.9 → 0.6 ms (-71%) | 1.4 → 0.4 ms (-72%) |
| Getting a new texture ready | 35.6 → 1.5 ms (-96%) | 29.1 → 0.6 ms (-98%) |
| Reading 100,000 small pieces of a file | 132 → 8 ms (-94%) | 61 → 9 ms (-86%) |
| Taking 200,000 small blocks of memory, and giving them back | 21.5 → 10.1 ms (-53%) | 19.4 → 11.4 ms (-41%) |
| Copying and comparing names, 100,000 rounds | 12.7 → 9.5 ms (-25%) | 7.8 → 7.6 ms (-3%) |

- **Pictures and textures stay the same**, down to the last pixel. We compared 52 starts with it and others without it.
- **It ran without a mistake** for 60 to 90 seconds at a time, 17 times, as fast as the machine could draw. Some other starts froze, with and without the add-on. That was [a mistake in Box64](DEVELOPMENT.md#games-that-freeze). Since we fixed it, all starts have reached their end.
- **It passed our hard tests.** In those, four threads give each other blocks of memory, and large calls fill the add-on's queue 300 times a second. In 24 starts on a Neoverse N2, 2.5 billion blocks and 6 million calls arrived as they should.
- **Big battles** should gain the most. Its maker counted [about 7,000 models][accelmodels] in one picture of a battle. At the speeds above, that would be 6 to 8 ms less for each, of the 33 ms that there are at 30 FPS. He puts the share of this work at [about a fifth][accelshare].
- **Short stops** should get shorter. Without it, a single new texture takes about as long as a whole picture may. With it, other processor cores do that.
- **Loading** should get faster, because the game [reads its models in pieces of a few bytes][accelread].

What we don't know: how the real game does with it, on the Thor, with its graphics chip, or after an hour. Its maker has tried it on a single PC, and not with other players.

What else we found out on the way:

- **Its largest other parts only work with an engine that it knows**, such as 60 FPS and drawing equal units together. The mod's 1.1.1 differs from that one in 108 places. We leave those parts out.
- **Box64 can keep the order between the add-on's threads** ([why that matters](DEVELOPMENT.md#the-bfme2-accelerator)), but that is expensive. With `BOX64_DYNAREC_STRONGMEM=1` for the add-on, drawing gains 35 to 48% instead of about 71%, and with 4 it takes longer than without the add-on. Our change in its source costs nothing that we can measure.
- **Its maker's loader** starts the mod through [`AotR_Launcher.exe`][accelgames]. That is why our own program loads it.
- **Two of its settings don't suit a handheld.** It would open all 63,706 files of the mod once in the background, for the sake of Windows' virus scanner (`FileWarm`), and keep up to 6 GB of textures (`TextureCacheMB`).

To repeat this with other settings:

```
gh workflow run speed.yml --ref main -f run=<id of a build's run> -f tries='[]' -f box64='[]' -f starts=4 \
  -f battles='["groups=400; addon | addon addon.TextureCache=0", "groups=100 seconds=3 hard=25; addon | addon addon.library=G:/other.dll"]'
```

`hard=25` adds the hard tests, for 25 seconds each, and `addon.library=G:/other.dll` takes the add-on as its maker built it. `tools/measure_battle.py` explains the rest. That machine has no graphics chip. Mesa draws with the processor there, below the same DXVK as on the Thor.

## Controls

EA already solved controller play for Battle for Middle-earth II on Xbox 360. [There](https://github.com/ibuhs/BattleForMiddleEarth2iOS#controls-hud-and-settings), the left stick moves the view, the right stick turns and zooms, A selects and gives orders, and holding the right trigger opens a command wheel. The PC version's menus [respond only to the mouse][aa1313].

[AotR Access](https://github.com/blindadventurer/AgeOfTheRingAccess) (MIT), an add-on for blind players, already selects units, gives orders, uses command buttons and places buildings from the keyboard. It loads as `winmm.dll` in the `rotwk` folder. The same approach could remove the pointer from battles.

## Ayn Thor

[All models run Android 13](https://www.timeextension.com/news/2025/08/ayn-reveals-release-date-colours-and-specs-for-its-pocket-ds-rival). That avoids [stricter Android 15 rules][gnnotices] on running bundled programs.

| [Model](https://www.notebookcheck.net/AYN-Thor-dual-screen-handheld-begins-shipping-but-only-the-Snapdragon-8-Gen-2-version.1138344.0.html) | Chip | Memory and storage | Fit |
| --- | --- | --- | --- |
| Lite | Snapdragon 865 | 8 GB, 128 GB | Slower chip; test last |
| Base | Snapdragon 8 Gen 2 | 8 GB, 128 GB | Storage is tight |
| Pro | Snapdragon 8 Gen 2 | 12 GB, 256 GB | Good |
| Max | Snapdragon 8 Gen 2 | 16 GB, 1 TB | Best |

[External storage can cause slowdowns and crashes](https://retrohandhelds.gg/ayn-odin-2-portal-setup-guide/) with PC games on Android, so internal storage is the default.

## Legal and publishing limits

This is a summary of public information, not legal advice.

- **Game files.** The download contains EA's original game as well as the mod. The mod's [terms](https://ageofthering.net/terms-of-service) call it fan-made and non-commercial, and say EA, Warner Bros. and Middle-earth Enterprises don't endorse it. We never bundle or host game files.
- **Mod team.** Their terms don't mention third-party launchers or automated downloads, and send questions to their Discord. Ask before pointing an app at their server, which [couldn't keep up with demand](https://shazoo.ru/2026/11/02/193357/sostoialsia-reliz-masstabnogo-moda-age-of-the-ring-100-dlia-strategii-the-battle-for-middle-earth-2-s-novoi-kampaniei-dlia-ustanovki-ne-nuzna-originalnaia-igra) at the version 10 launch.
- **Microsoft's files.** Winlator includes DirectX helpers, Visual C++ runtimes and fonts from Microsoft, so our app does too. We haven't checked whether Microsoft's terms allow that. [The list](../THIRD_PARTY.md#microsofts-files).
- **Installing on Android.** Google plans to [require developer verification for all apps on certified devices in 2027](https://developer.android.com/developer-verification). Hobby accounts can share with up to 50 devices without an ID or a fee.

## The native alternative

[OpenBFME](https://github.com/Open-BFME/openbfme-godot) is rebuilding the engine to run without Windows. A [phone version](https://github.com/Sausagerolls/bfme2-mobile) already plays a skirmish on a Samsung phone. It [stops when given Age of the Ring][obmods], which is [last on its list of mods to support][obcompat]. Worth checking every few months.

[aa61]: https://github.com/blindadventurer/AgeOfTheRingAccess/blob/4c6231db8cbd9e232af563384539318b61c7a900/NOTEBOOK.md?plain=1#L61
[aa62]: https://github.com/blindadventurer/AgeOfTheRingAccess/blob/4c6231db8cbd9e232af563384539318b61c7a900/NOTEBOOK.md?plain=1#L62
[aa116]: https://github.com/blindadventurer/AgeOfTheRingAccess/blob/4c6231db8cbd9e232af563384539318b61c7a900/NOTEBOOK.md?plain=1#L116
[aa142]: https://github.com/blindadventurer/AgeOfTheRingAccess/blob/4c6231db8cbd9e232af563384539318b61c7a900/NOTEBOOK.md?plain=1#L142
[aa141]: https://github.com/blindadventurer/AgeOfTheRingAccess/blob/4c6231db8cbd9e232af563384539318b61c7a900/NOTEBOOK.md?plain=1#L141
[aa160]: https://github.com/blindadventurer/AgeOfTheRingAccess/blob/4c6231db8cbd9e232af563384539318b61c7a900/NOTEBOOK.md?plain=1#L160
[aa209]: https://github.com/blindadventurer/AgeOfTheRingAccess/blob/4c6231db8cbd9e232af563384539318b61c7a900/NOTEBOOK.md?plain=1#L209
[aa210]: https://github.com/blindadventurer/AgeOfTheRingAccess/blob/4c6231db8cbd9e232af563384539318b61c7a900/NOTEBOOK.md?plain=1#L210
[aa259]: https://github.com/blindadventurer/AgeOfTheRingAccess/blob/4c6231db8cbd9e232af563384539318b61c7a900/NOTEBOOK.md?plain=1#L259
[aa1255]: https://github.com/blindadventurer/AgeOfTheRingAccess/blob/4c6231db8cbd9e232af563384539318b61c7a900/NOTEBOOK.md?plain=1#L1255
[aa1262]: https://github.com/blindadventurer/AgeOfTheRingAccess/blob/4c6231db8cbd9e232af563384539318b61c7a900/NOTEBOOK.md?plain=1#L1262
[aa1264]: https://github.com/blindadventurer/AgeOfTheRingAccess/blob/4c6231db8cbd9e232af563384539318b61c7a900/NOTEBOOK.md?plain=1#L1264
[aa143]: https://github.com/blindadventurer/AgeOfTheRingAccess/blob/4c6231db8cbd9e232af563384539318b61c7a900/NOTEBOOK.md?plain=1#L143
[aa634]: https://github.com/blindadventurer/AgeOfTheRingAccess/blob/4c6231db8cbd9e232af563384539318b61c7a900/NOTEBOOK.md?plain=1#L634
[aa1313]: https://github.com/blindadventurer/AgeOfTheRingAccess/blob/4c6231db8cbd9e232af563384539318b61c7a900/NOTEBOOK.md?plain=1#L1313
[accelmodels]: https://github.com/OhadBaehr/bfme2-accelerator/blob/c993d9ac54ad5b5607e5fad1df11bf80a62e4578/src/aotr_merge.inc#L2
[accelread]: https://github.com/OhadBaehr/bfme2-accelerator/blob/c993d9ac54ad5b5607e5fad1df11bf80a62e4578/src/aotr_fdbuf.inc
[accelgames]: https://github.com/OhadBaehr/bfme2-accelerator/blob/main/src/launcher.cpp#L51
[accelshare]: https://github.com/OhadBaehr/bfme2-accelerator/blob/c993d9ac54ad5b5607e5fad1df11bf80a62e4578/src/aotr_rt.inc#L9
[beaconreg]: https://github.com/Dragongamer9/beacon/blob/b6c87e1fa9dc88c7832f1d007e2448f13e112134/crates/beacon-core/src/lib.rs#L774
[fps]: https://github.com/cengizmandros/AotR-60FPS-Ultra-Pack
[fpsstart]: https://github.com/cengizmandros/AotR-60FPS-Ultra-Pack/blob/5c554bb07cff549168aa93a5a550fd251d97c579/src/AotR_60FPS.cs#L1212
[gnnotices]: https://github.com/utkarshdalal/GameNative/blob/bc02ebd0c445cce8c9f1563de0880629c1f074af/THIRD_PARTY_NOTICES
[lutrisscript]: https://lutris.net/games/install/39285/view
[macperf]: https://github.com/maxr0ssi/bfme-mac/blob/6d45017af616ceb8e78610af0cdd38f2c48a8470/docs/PERFORMANCE.md
[obcompat]: https://github.com/Open-BFME/openbfme-godot/blob/0d3da7e7826446f8acfcbfe7357714a6d659090e/docs/MOD-COMPAT.md?plain=1#L43
[obmods]: https://github.com/Open-BFME/openbfme-godot/blob/0d3da7e7826446f8acfcbfe7357714a6d659090e/docs/MODS.md?plain=1#L163
[realms]: https://www.moddb.com/mods/age-of-the-rings-realms-in-exile/downloads/realms-in-exile-087
[vs49688]: https://github.com/vs49688/lotrbfme-launchers
[wlmanifest]: https://github.com/brunodev85/winlator-app/blob/94a5a4ee02a775705d421fa45f05110baf4bcf0d/app/src/main/AndroidManifest.xml#L38
[wowtrim]: https://github.com/jaredgei/wow-forever-android/blob/2751f9345a7e993053cc8d4c6b8db00634322f10/tools/trim_proton_i386.py
