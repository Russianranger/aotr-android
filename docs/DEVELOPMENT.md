# Development

How the app is put together, and how to build and test it. For the current state and next steps, see [HANDOFF.md](HANDOFF.md).

## The parts

| Part | Where | What it does |
| --- | --- | --- |
| Launcher | `app/src/main/java/com/aotr/launcher` | Our code: the start screen, importing, setup, controller layout, second screen, logs |
| Launcher core | `.../launcher/core` | The parts with no Android in them, covered by unit tests |
| LZMA decoder | `app/src/main/cpp/aotr` | A part of 7-Zip in C and Arm assembly, and what connects it to `NativeLzma` |
| Winlator | `app/src/main/java/com/winlator`, `app/src/main/cpp` | Imported source: the screen, sound, input and container code |
| Windows layer | `app/engine` (not in the repository) | Wine, Box64, graphics drivers and a small Linux system |
| Box64 | `tools/build_box64.sh`, `tools/box64` | Our own build of the part that translates the game for an Arm processor. [Why](#what-makes-the-game-faster) |
| Windows program | `app/src/main/windows` | Stays beside the game if the player asks for it, [to help it](#our-windows-program) |
| BFME2 Accelerator | `tools/build_accelerator.sh`, `tools/accelerator` | Somebody else's add-on for the game, in our own build. [How we use it](#the-bfme2-accelerator) |

The Windows layer is 155 MB of ready-made archives from Winlator. `tools/prepare_engine.py` downloads them at a fixed version and swaps the app's folder name inside them.

**The app's id must stay 12 characters long.** Winlator's programs have `/data/data/com.winlator` built in. `com.aotr.app` has the same length, so the name can be swapped without breaking them.

## What happens when you press Play

1. `LauncherActivity` checks that the game folder is still complete.
2. `RootFSInstaller` unpacks the Windows layer. Only the first time.
3. `GameSetup` prepares the container, which is a small Windows installation of its own:
   - the game folder becomes drive `G:`, wherever it really is, and Wine learns [how names work on its storage](#why-windows-is-slow-with-big-folders)
   - the registry gets the values the mod's installer would write (`GameRegistry`)
   - the installer's settings files are copied from `.aotr-appdata` in the game folder, and `Options.ini` gets settings that suit a handheld. Neither replaces a file that is already there
   - the start command and the controller layout are saved as a Winlator shortcut
4. Winlator's `XServerDisplayActivity` opens and runs `G:\rotwk\lotrbfme2ep1.exe -mod G:\aotr`. If the player has turned on the accelerator or measuring, [our own Windows program](#our-windows-program) starts it.
5. `LauncherApp` opens the touchpad on the second screen, if there is one, and gives DXVK [a setting for the game](#what-makes-the-game-faster) (`DrawingSettings`).
6. When the game closes, the app restarts into the launcher.

Settings that the player changes in Winlator's own screens are kept. The launcher only updates its own values.

### Using the registry of a working install

`GameRegistry.defaults` holds [the values that the installer of version 9.2.0 writes](RESEARCH.md#what-the-installer-does). If the game folder holds a file named `aotr.reg`, its values replace ours, with their paths pointed at drive `G:`. The launcher makes this file itself after an installation. For a copied folder, run this where the mod was installed, in Windows or in Winlator:

```
regedit /E D:\aotr.reg "HKEY_LOCAL_MACHINE\Software\Wow6432Node\AotR"
```

It can contain a serial number, so never commit one. The mod's installer makes up random ones. If there is none, so do we.

The same values also go under the original games' own keys (`Electronic Arts\Electronic Arts\...`), in case the game looks there. [Why](RESEARCH.md#the-mod).

## What happens when you install

`GameInstaller` recognizes the mod's installer by its name. It also checks that every part is there with its full size, which each part states in its first bytes. `GameInstall` then asks where the game should go, and picks a new folder there.

The app unpacks the installer itself, without Windows:

1. `InnoSetup` reads the installer's lists: files, folders, registry values, and where each file is packed.
2. `InstallPlan` works out what goes where, with the choices the installer suggests by itself.
3. `UnpackService` runs `Unpacking` in the background, with a notification. The player can stop it, or use other apps.
4. `SetupUnpacker` unpacks the files, compares each one with the checksum in the installer, and writes it. LZMA, the usual way of packing, goes through 7-Zip's decoder in C (`NativeLzma`, `app/src/main/cpp/aotr`).
5. The registry values go into `aotr.reg` in the game folder, from where every start picks them up. Files for the game's settings folder in Windows wait in `.aotr-appdata`.

`Documents/AotR Android/install-log.txt` says how it went. It also lists what the installer would do on a PC and we don't: files for other places, conditions we can't check, and programs it runs at the end.

An installer with as many files and folders as the mod's, but smaller files (0.69 GB from 0.25 GB), takes this long to unpack:

| Where | How | Time |
| --- | --- | --- |
| Android 13 in a container | As in the app | About 2 min, nearly all of it for creating the files |
| | The installer itself in Windows, with [the changes below](#why-windows-is-slow-with-big-folders) | 15 min |
| Linux on the same kind of Arm machine | As in the app | 6 s |
| | Without the decoder's part in Arm assembly | 8 s |
| | With the decoder in Java | 14 s |

LZMA doesn't decide much here, because there is so little of it. For 14.8 GB, expect about five minutes more at the speed we measured with larger files, about 50 MB of packed data per second.

Large numbers can bring out other mistakes than small ones. So on 28 December 2026 we also unpacked an installer with one piece of 4.9 GB, spread over four parts, and a file of 4.4 GB in it. Every file was right.

### Checking a new installer

A new version of the mod can come with an installer that the app can't handle. **Check an installer on the web** (`.github/workflows/check_installer.yml`) finds that out before anybody downloads 20 GB. It reads about 10 MB: the list of files in the ZIP, the installer's program, and the beginning of its data. `tools/check_installer.py` puts them into files that are as large as the real ones but empty otherwise, and the app's own code reads those. Look through the list of programs on the run page, too: that is how we noticed that `game.dat` is missing from the game's folder in version 10.1.0. Then look for files in other places. We first overlooked that this one is only somewhere else.

The installer writes most of its registry values from a small program of its own. `tools/installers/show_code.py` shows its steps, from the installer's program file alone. If they change, `GameRegistry` has to change too.

It asks the mod team's server for these parts, so it never runs by itself. Ask the owner first, each time.

### Copies that aren't complete

Until an installation is done, its folder holds a file named `.aotr-unfinished`. The launcher doesn't take such a folder for a copy of the game, and deletes it when the installation starts again. The same goes for a folder with an empty `unins000.dat`, which an interrupted installer leaves behind.

### If the app can't read an installer

The format isn't documented, and changes with most versions of Inno Setup, the program that makes these installers. `InnoSetup` follows the definitions in Inno Setup's source, from version 6.0 to 7.1. It reads a newer version like the newest one it knows, and turns the installer down if that doesn't add up.

Then the installer runs in Windows, in a session like the one for the game. The place for the game is drive `G:`, and the installer's folder is drive `I:`. The script from `InstallScript` runs the installer, exports the mod's registry keys, writes down the exit code, and ends the session. That takes much longer, so the launcher only offers it if unpacking fails.

To add a new version of Inno Setup:

1. Compare `Projects/Src/Shared.Struct.pas` in [its source](https://github.com/jrsoftware/issrc) with the last version in `InnoSetup`.
2. Add the version to `.github/workflows/installers.yml`. That builds an installer with it, runs it in Windows, unpacks it with our code, and compares every file, its time, and the registry values.

## Why Windows is slow with big folders

The mod has many thousands of files in some folders. That made Windows programs very slow here, and the installer most of all.

Windows ignores upper and lower case in names. If a program asks for a file that isn't there, Wine reads the whole folder, to see if it is there under another spelling. Android's shared storage goes through a slow extra layer (FUSE), which makes that expensive. Creating a file the way the installer does takes several such searches.

Measured with a test program on our Android test machine:

| What it does | In a folder with | Before | Now |
| --- | --- | --- | --- |
| Asks for a file that isn't there | 4,000 files | 38 ms | 0.2 ms |
| Creates a file, the way the installer does | Up to 2,000 files | 61 ms | 4 ms |
| | 2,000 to 4,000 files | 162 ms | 4 ms |
| | 8,000 to 10,000 files | 480 ms | 4 ms |

The mod has 25,841 files in one folder.

Android's shared storage ignores upper and lower case by itself, so these searches never find anything. Wine only believes that about folders that hold a file named `.ciopfs`, which comes from another file system with the same habit. Even then, it still reads the folder for names of up to eight letters, and when a program lists a single file.

So before each start, `WinePatch` makes three changes in Wine's `ntdll.so`. One of them replaces the name `.ciopfs` by `.`, which is there in every folder. `LetterCase` first tries out whether the storage of the game really ignores upper and lower case. If not, that name stays as it is. Wine only asks this about storage behind FUSE, such as Android's shared storage and SD cards.

Test builds up to 68 put a file named `.ciopfs` in each of the game's folders instead. The mod's launcher called these 3,600 files unknown, and offered to delete them. The next start removes them.

Winlator doesn't publish the source of its Wine, so `WinePatch` changes the finished library. It leaves any other version of the library alone. In [Wine's source](https://github.com/wine-mirror/wine/blob/wine-10.10/dlls/ntdll/unix/file.c), the changes look like this:

```diff
 static BOOLEAN get_dir_case_sensitivity_stat( ... )
              stfs.f_type == 0x65735546 /* FUSE_SUPER_MAGIC */ &&
-             fstatat( fd, ".ciopfs", &st, AT_NO_AUTOMOUNT ) == 0)
+             fstatat( fd, ".", &st, AT_NO_AUTOMOUNT ) == 0)

 static NTSTATUS find_file_in_dir( ... )
     is_name_8_dot_3 = is_legal_8dot3_name( name, length );
-#ifndef VFAT_IOCTL_READDIR_BOTH
     is_name_8_dot_3 = is_name_8_dot_3 && length >= 8 && name[4] == '~';
-#endif
     ...
-#ifdef VFAT_IOCTL_READDIR_BOTH
-    /* asks a FAT disk for its short names, which Android doesn't allow */
-#endif

 static NTSTATUS read_directory_data_stat( ... )
-    if (!get_dir_case_sensitivity( AT_FDCWD, "." )) return STATUS_NO_SUCH_FILE;
-    if (stat( unix_name, &st ) == -1) return STATUS_NO_SUCH_FILE;
+    if (stat( unix_name, &st ) == -1)
+    {
+        /* this makes the caller read the whole folder */
+        if (get_dir_case_sensitivity( AT_FDCWD, "." ) || unix_name[4] == '~') return STATUS_NO_SUCH_FILE;
+        return STATUS_SUCCESS;  /* with an empty list */
+    }
```

Without these changes, everything works as before, only slower. If a new version of Winlator brings another `ntdll.so`, the try-out fails at "Windows quickly finds out that a file isn't there".

To measure this again, run [Measure on Android](https://github.com/Russianranger/aotr-android/actions/workflows/measure.yml) with the id of a build's run. If you add the id of a run of "Unpack installers", it measures a whole installation instead.

One thing can still make big folders slow, and we can't change it: since 2025, Linux itself goes through the whole folder for a missing name on storage that ignores case. [That change](https://android.googlesource.com/kernel/common/+/cb850525fc3ec39bb5c10bda183b74bcff43ad1a) is in some Android kernels too. With it, creating a file in a folder of 12,000 took 30 ms instead of 4.

## How the game gets updated

The launcher doesn't look for new versions of the mod. **Update the game** opens the mod's own launcher instead, `AotR_Launcher.exe`, in a session like the one for the game. The row only shows up if that program is in the game folder, which is where the installer puts it. It turns the offline switch off first.

Nothing in our app contacts the mod team's server. Their launcher does that, as it would on a PC.

The script from `UpdateScript` runs it, because a crash would leave nothing but a number otherwise:

1. It asks Qt, which the mod's launcher is made with, to report errors (`QT_FORCE_STDERR_LOGGING`), and keeps them in `C:\aotr\update.log`.
2. When the launcher ends, it writes the exit code to `C:\aotr\result.txt`.
3. If that was a crash, our launcher says so when the player is back (`UpdateResult`). It names the error, or says that the mod's launcher is too old, and points to the way with a newer installer. The log export has both files under "Last update".

Only errors go to a file. With a file for the normal output too, a test program crashed as soon as it printed a letter that isn't in Windows' own alphabet.

The session stays open as long as any program in it runs, so the mod's launcher can replace itself and start again. The errors of that second start aren't kept. They are when the player opens it the next time.

### The engine comes separately

Since version 10.1, the mod's installer puts the engine, `game.dat`, into the folder of the mod's launcher instead of the game's. On a PC, it opens that launcher at the end, which copies the engine into the game.

Our app does that itself. `InstallPlan` puts the files for the settings folder into `.aotr-appdata`, inside the game's folder. If `game.dat` is all that is missing, `GameFolder.complete` looks for an engine there (`EngineBuild`), compares its checksums, and copies it to `rotwk`. It does that whenever the start screen looks at the folder, so it also completes copies from test build 68. The registry gets the engine's version, like from the installer. The mod's launcher then installs the same engine once more when it first starts, and a newer one if there is one.

A copy without an engine in either place counts as installed too, if the mod's launcher is there (`GameFolder.Status.NEEDS_DOWNLOAD`). The main button then says **Get the engine** instead of **Play**, and opens that launcher in the same way as **Update the game**. It downloads the engine by itself.

### Launchers that are too old

**The launcher that comes with version 9.2.0 can't update the game any more.** It crashes as soon as the mod's server answers. We know that from a Thor, since 29 December 2026:

```
  File "app\data_manager.py", line 246, in compare_versions
TypeError: Version.__init__() takes 5 positional arguments but 7 were given
```

The server sends six values: the versions of the game and the launcher, a checksum, the number of the latest news, and the version and checksum of the engine. That launcher takes only the first four (the fifth argument is the object itself). The other two must have come with the engine's own version numbers, which start on [16 December 2026](https://ageofthering.net/changelog/engine/).

So this has nothing to do with Wine or the device, and should happen on a PC as well. Up to that point, the launcher worked on the Thor: its window, the registry, its settings and the connection. Our app recognizes the error (`UpdateResult.isTooOld`) and says that the launcher is too old.

We don't change the mod team's launcher or its answers to get around this. They can: if the server left those two values out for old launchers, those would work again. Otherwise it takes the newest installer, which brings a newer launcher.

### Trying the mod's launcher

The try-out of each build opens a stand-in for that launcher. **Try the mod's launcher** (`.github/workflows/try_updater.yml`) opens the real one, in the app on the same Android test machine. It takes that program from the end of the mod's installer on the web, which takes about 70 MB instead of 20 GB:

- `tools/fetch_last_file.py` goes backwards through the packed data until there is a place where unpacking can start. The app's own code does the unpacking.
- `tools/look_into_launcher.py` lists what the program is made of.
- `tools/try_updater.py` puts it into a made-up copy of the game and opens it. It keeps pictures and logs, and can click.

**Ask the owner before you run it with a link.** It asks the mod team's server for files, and the launcher itself loads about 15 MB at its first start. What the first run has read is kept for a week, so later ones don't ask for it again. With `traffic` set to 0, Android gets no network at all.

The results belong to the mod team, and this repository is public. So they are printed encrypted, with a key that you choose. The workflow says how to read them. Never publish them, and never let that launcher repair the made-up game: it would download all of it.

Watch out for newer launchers. The one we tried is made with Python 3.12 and Qt 6.7. From Qt 6.10 on, that needs a Windows file that Winlator's Wine doesn't have (`icuuc.dll`).

A newer installer works too. It puts the game in a new folder next to the old one, and the launcher switches to it. Saves and settings stay, because they are in the container and not in the game folder.

## Logs

**Export logs** puts everything that helps to look into a problem in one text file, and opens Android's share screen for it. The file also stays in `Documents/AotR Android`. `LogExport` writes it, with these parts:

| Part | What's in it |
| --- | --- |
| Device | Model, Android version, processor, graphics chip, free memory and storage, screens, controllers |
| Launcher, Windows settings | Every setting, and the version of the mod |
| Last sessions | See below. The last four |
| Last installation | What `install-log.txt` says: how long each part took, or why it failed |
| Last update | How the mod's launcher ended, and the errors it reported |
| Logs of the game and its launcher | Text files that changed in the last two weeks, from the game folder and the game's settings folder |
| How this app ended before | Android's own list, such as "crash" or "low memory". From Android 11 on |
| Android's log for this app | The last lines, without most of those that repeat |

It leaves the registry out, because that holds serial numbers. It can hold names of files and folders, so look through it before posting it in public.

`SessionLog` writes a log while Windows runs, for the game as well as for the mod's launcher and installer. `LauncherApp` starts it.

- **Errors.** It has Wine report errors, which Winlator turns off (`WINEDEBUG=fixme-all` instead of `-all`), and reads what the programs print. If a program crashes, Wine says where. If you chose your own debug settings in Winlator, those count instead.
- **Speed, every minute.** The average and lowest FPS, free memory, the clock speed of the fastest core, and Android's heat level. Winlator only counts frames while **Show FPS** is on.
- **Speed, every second.** A table in a second file, while `game.dat` runs: pictures, the longest stop between two of them, how busy the game's threads and the graphics chip are, on which core and at which clock speed the busiest thread runs, how fast that core is allowed to run, and how much the game reads. `SpeedWatch` gets most of it from `/proc` and `/sys`. What the device doesn't tell is -1.
- **Settings.** Which Box64 preset, drivers and details in the game were chosen, and how fast each core was allowed to run at the start.
- **The end.** "The session ended" is the last line if Winlator closed the session in the normal way. Without it, the app crashed or Android stopped it.

A log can't grow without limit: `CappedLog` keeps the beginning and the end, 192 KB at most, and counts lines that repeat.

## What makes the game faster

The game calculates and draws on **one thread**, and never shows more than 30 pictures per second. So only the speed of a single core counts, and everything that this thread has to wait for. If a picture takes longer than 33 ms, the battle itself slows down.

What we changed for that, on 1 January 2027:

- **DXVK gets its setting for this game.** The game reads back shapes that it has already handed over for drawing. DXVK normally keeps those where the processor can only read them very slowly. With `d3d9.cachedDynamicBuffers`, it uses other memory. DXVK [turns this on by itself](https://github.com/doitsujin/dxvk/pull/4085) for the original game since version 2.4, but goes by the folder's name, and the mod's folder is called `rotwk`. [A player of this mod](https://github.com/doitsujin/dxvk/issues/3950) had 20 FPS with 15 spiders on the screen and 5 FPS with 30, on a PC with an RTX 3060, and none of that with the setting. `DrawingSettings` passes it on in `DXVK_CONFIG`. DXVK 1.10.3, which Winlator uses for devices without Vulkan 1.3, doesn't know either of them.
- **Our own Box64.** It is the same version as Winlator's, 0.4.4, with two changes from newer ones. One is [against freezes](#games-that-freeze), and [the other](../tools/box64/x87-integers.patch) makes it faster. Programs from the time of this game turn fractions into whole numbers all the time, and [`game.dat` sets how the processor rounds in 527 places](https://github.com/hansnery/sage-boost/blob/2c5f563ce4a2e5f7346f52e3af9ea02675f5241e/docs/specs/2026-10-13-perf-dll-design.md), mostly for that. Box64 used to switch the real processor's rounding back and forth for each number, which is slow. With the change, it picks an instruction that rounds in the right way by itself. In Winlator's settings, 0.4.4-aotr is ours and 0.4.4 is the one from Winlator.

These are times on GitHub's Arm machines, from programs that work like the game (`tools/made_up_game/speed.c`, `textures.c`, `effects.c`). **Nothing of this is measured with the real game yet.**

| What | Winlator's Box64 | Ours | Difference |
| --- | --- | --- | --- |
| 1,200 units that look for enemies, move and fight | 8.5 ms | 6.5 ms | -23% |
| Packing a new texture, with Microsoft's `d3dx9_27.dll` | 64.4 ms | 39.8 ms | -38% |
| Making its smaller versions, with the same | 25.1 ms | 16.5 ms | -34% |
| Reading settings files | 41.0 ms | 30.5 ms | -26% |
| Animating models | 12.5 ms | 12.9 ms | +3% |
| Taking turns with other threads, 10,000 times | 9.1 ms | 8.6 ms | -6% |
| Reading a few bytes from a file, 20,000 times | 12.6 ms | 12.0 ms | -5% |

The units have more of these conversions than most of the game, so don't expect 23% there.

Box64 doesn't leave much to gain for calculations any more. We ran the same tests on a PC processor, an Intel Xeon at 2.3 GHz: units took 5.7 ms there, and animations 11.4. Other things take about twice as long with Box64 as there: reading settings files (30.5 ms instead of 14), calls between small functions (4.3 instead of 2.1), and setting up 1,500 units to be drawn with Microsoft's `d3dx9_27.dll` (1.25 instead of 0.7).

### What didn't help

| Tried | Result |
| --- | --- |
| Box64 0.4.5 from Winlator | Units 28% slower, animation 9%. Settings files 28% faster |
| Box64 0.4.6, from 30 December 2026 | Textures as fast as with our change. Units 16% slower. Taking turns with other threads, small reads and asking for the time take two to three times as long |
| Keeping the translated code for the next start (`BOX64_DYNACACHE=1`) | No gain, and a slower start |
| `CALLRET=2`, `FORWARD=1024`, `BIGBLOCK=2`, `ALIGNED_ATOMICS=1`, leaving out the processor's newest features (`afp`) | No difference |
| `SAFEFLAGS=0` | Units 5% and calls 11% faster, but programs can go wrong with it |
| `X87DOUBLE=1`, as in the more careful presets | Slower |
| `STRONGMEM=1`, as in the more careful presets | Drawing takes twice as long, and so does getting memory |
| `SAFEFLAGS=0` only for DXVK | No difference |
| Two more changes from Box64 0.4.6, for SSE and for flags | No difference |

Wine's own `d3dx9_27.dll` packs a texture in 24 ms, but lacks something that the game needs to draw units.

### Trying something else

[Compare speed](https://github.com/Russianranger/aotr-android/actions/workflows/speed.yml) runs these programs on the Arm test machine with any settings next to each other, and can build other versions of Box64 for it. The results vary by 1 or 2% from start to start, apart from the time until the start.

```
gh workflow run speed.yml --ref main -f run=<id of a build's run> \
  -f tries='["BOX64_DYNACACHE=1 | preset=CONSERVATIVE", "box64=box64/box64-0/box64"]' \
  -f box64='[{"system": "ubuntu-22.04-arm", "version": "v0.4.6"}]'
```

A setting of Box64 can also be for a single library: `/d3d9.dll:BOX64_DYNAREC_SAFEFLAGS=0`. That only works for libraries on drive C. Android lets nothing run from its shared storage, so Wine copies programs from there into memory, and Box64 doesn't know what they are.

**A change must not change any number.** Players whose game calculates differently can't play together. `tools/made_up_game/numbers.c` turns 20,000 numbers into whole ones in each way that the processor knows. The build of Box64 stops if one result differs from a PC's, and the try-out on Android checks the same inside Windows.

If you change a finished Box64 file with a new version of `patchelf`, it crashes at the start. `tools/build_box64.sh` sets everything while linking.

## Our Windows program

`helper.exe` starts the game and stays beside it until the end. The launcher only uses it if the player has turned on something that needs it (`HelperCommand`). The first word says what to do:

```
C:\aotr-helper\helper.exe accelerate,measure G:\rotwk\lotrbfme2ep1.exe -mod G:\aotr
```

- `accelerate` loads [the BFME2 Accelerator](#the-bfme2-accelerator) into the game.
- `measure` notes [what keeps the game busy](#what-keeps-the-game-busy).

What it did, and how the game ended, is in `helper.txt` beside it. An end with `c0000005` is a crash. The log export has that file, too.

## The BFME2 Accelerator

[This add-on](https://github.com/OhadBaehr/bfme2-accelerator) has the game use more than one processor core. [What it gained in our test](RESEARCH.md#the-bfme2-accelerator). The player can turn it on, and it is off at first.

1. Before the game starts, `GameSetup` unpacks the add-on beside our Windows program, with [our settings](../app/src/main/windows/bfme2_accel.ini).
2. Our program waits until the game has its libraries. Then it has a new thread in the game load `bfme2_accel.dll` (`accelerate.c`). Its maker's own loader does the same, but starts the mod through the mod's launcher.
3. The add-on recognizes the game and puts its own functions in front of some others. That is only in memory. No file changes.

It keeps textures that it has made ready, up to 1 GB, in the app's cache. Android can clear that at any time. Its log is in the log export.

**We build it ourselves**, from its maker's source and with the same compiler. Our [change](../tools/accelerator/arm.patch) does two things:

- **It keeps the order between threads.** The add-on's threads tell each other with plain numbers in memory how far they are. On a PC's processor, whoever sees such a number also sees everything that was written before it. An Arm processor doesn't promise that, so a thread could read something that isn't there yet. This is a precaution: we never saw it go wrong without the change, not even in [hard tests](RESEARCH.md#the-bfme2-accelerator).
- **It leaves out what depends on the version of the game's engine.** The add-on doesn't know the mod's 1.1.1, so it would leave that out there anyway. For older versions, those parts are not tried on Arm processors.

Without our change, the build gives almost the same code as its maker's download: about 640 of 202,000 instructions differ. The build prints that comparison each time.

To take a newer version of the add-on, change the commit in `tools/build_accelerator.sh`. Then look for new places where its threads meet without a lock, such as variables that are `volatile`, and run the battle with the hard tests again.

## What keeps the game busy

To find out what to improve next, the player can turn on **Measure the next game**. Up to 50 times a second, [our Windows program](#our-windows-program) then stops the game's busiest thread for a moment, and notes at which place in the program it is (`measure.c`). It changes nothing in the game. On our Android test machine, each look took 0.1 ms, which is less than 1% of the thread's time. If a look takes longer, it looks less often, so that it never costs more than about 4%. The switch turns itself off again after one game.

The result is in the log export, under "What kept the game busy". Each half minute looks like this, with made-up numbers:

```
18:20:30 UTC, thread 178: 1343 looks, busy 97% of the time. Each look took 0.20 ms, the longest 1.1
game.dat 902: 1a4770*31 163310*29 ...
msvcr71.dll 40: 9f20(strncmp)*12 ... called from 5a1b2c*9 ...
```

`python3 tools/read_measured.py <log>` sums it up, for the whole game or from one minute to another. To read it by hand:

- `1a4770*31` means that the thread was at this place in `game.dat` 31 times. Places count from the start of the file in memory, in steps of 16 bytes. Add 400000 for the address in most tools.
- After "called from" is the place in `game.dat` that called the library.
- The times are in UTC. Compare them with the speed of every second, which is in the device's time.
- Several projects describe what is where in `game.dat`: [sage-boost](https://github.com/hansnery/sage-boost), [BFME2 Accelerator](https://github.com/OhadBaehr/bfme2-accelerator), [AotR Access](https://github.com/blindadventurer/AgeOfTheRingAccess). Engine 1.1.1 has its code in the same places as version 2.02 of the original game.

## Starts that failed

Up to test build 47, a start now and then ended in a black screen that didn't react to anything. The cause was a mistake in Winlator's screen server.

When a Windows program opens its first window, Wine loads its driver for the screen. That driver asks the screen server for the symbols on every key. Winlator announced two symbols for each of 248 keys, but sent only half of the list, so the driver read on past the end of it. Usually it found something harmless there. If the list happened to be the last thing in its block of memory, the driver crashed, and that program could never open a window.

We now send the whole list (`Keyboard`, `KeyboardRequests`). Starts of the stand-in for the game that opened their window, on our Arm test machine:

| Which program opened the window | esync | Before | After |
| --- | --- | --- | --- |
| The first one to start | On | 29 of 120 | **200 of 200** |
| The first one to start | Off | 52 of 52 | **200 of 200** |
| One that another program started | Off | 283 of 285 | Counted above |

Wine's esync and the Box64 preset only changed how often the list ended up in the wrong place. At first that looked like the cause, so test builds 33 and 47 turned esync off. Now it is on again, as in Winlator. `GameSetup` also turns it on in setups that those builds made.

If starts fail again:

1. Run [Count how many starts work](https://github.com/Russianranger/aotr-android/actions/workflows/starts.yml) with the id of a build's run and the settings to compare. It starts the stand-in 40 times on each machine.
2. Add `log=driver,seh,module` to a setting to see what Wine says about a start that fails. `handle_syscall_fault` marks a crash. Its `ip`, minus the address where that library starts, is the place in the file.

## Games that freeze

When we tried [an add-on for the game](RESEARCH.md#the-bfme2-accelerator), about one in ten starts of our made-up battle froze in the first picture, with the add-on and without it. One thread was busy without getting anywhere.

The cause was a mistake in Box64 0.4.4, the version that comes with Winlator. It chooses the place for new memory itself, for Windows programs and for the graphics driver. If two threads asked at the same moment, both could get the same place, and one of them silently replaced what the other had there. In our case, the code of a freshly translated shader ended up in the middle of a program's data. Then it is a matter of luck whether something freezes, crashes, or only looks wrong.

Box64's makers fixed that in September 2026, and [we took their fix over](../tools/box64/memory-race.patch). Starts of a battle with 3,000 models, on GitHub's Arm machines:

| Box64 | Frozen |
| --- | --- |
| 0.4.4 with the faster conversions, as in test build 81 | 14 of 162 |
| The same with the fix | **0 of 144** |

The Thor's driver should get its memory in the same way, so this could happen with the real game too, most likely while something loads. We don't know how often, and nobody has reported it.

To look for such problems again, run many short battles:

```
gh workflow run speed.yml --ref main -f run=<id of a build's run> -f tries='[]' -f box64='[]' -f starts=18 \
  -f battles='["groups=1000 rounds=0 seconds=1; seconds=1"]'
```

If one doesn't end, `tools/measure_battle.py` prints what each thread waits for, which instruction the busiest one is at, and what kind of memory that one uses.

## Changes to Winlator's code

Everything we changed in `com.winlator` is marked with `AotR` in a comment, apart from the renaming.

| File | Change |
| --- | --- |
| `XServerDisplayActivity` | Sticks reach the controller mapping even if the game looks for gamepads. Select opens the side menu, and the controller can move through it. Two threads can no longer stop a session at the same time. That crashed the app once in builds 66 to 72, when the player chose Exit in the moment the last program ended |
| `InputControlsView`, `GamepadState`, `ExternalControllerBindingsActivity` | Analog triggers work, and stay down while a stick moves. A fast flick of a stick no longer leaves the first direction pressed |
| `RootFSInstaller` | Any screen can start the first install and is told when it is done |
| `Keyboard`, `KeyboardRequests` | Windows programs get the whole list of keys. [Why](#starts-that-failed) |
| `AppUtils` | After a game, the app returns to the launcher |
| `NetworkInfoUpdateComponent` | Applies the offline switch |
| `FrameRating`, `file_paths.xml` | The frame counter tells the session log about each picture. Log exports can be shared |
| `DefaultVersion`, `GeneralComponents` | [Our own Box64](#what-makes-the-game-faster) is the default. Winlator's stays as a choice |
| `AndroidManifest.xml` | Our start screen and app class; plain `http` allowed, for a ZIP shared from a PC on the same network |
| Names, icons, folders | "AotR Android" and `com.aotr.app` instead of Winlator's |

To take in a new Winlator version: import its source in one commit without other changes, apply these again, update the commit id in `tools/prepare_engine.py`, and run the checks below.

## Building

Every push to `main` builds the app on GitHub (`.github/workflows/build.yml`). Builds worth testing go on the [Releases page](https://github.com/Russianranger/aotr-android/releases). To get any other one, open [its run](https://github.com/Russianranger/aotr-android/actions/workflows/build.yml) and download `aotr-android-dev-<number>` under Artifacts. That takes a GitHub sign-in, and builds are kept for 90 days.

On your own computer, with the Android SDK, NDK 24.0.8215888, CMake 3.22.1, Java 17, MinGW-w64 and zstd:

```
pip install zstandard
python3 tools/prepare_engine.py
mkdir -p app/ours/assets/box64
tools/build_helper.sh accelerator app/ours/assets/helper.tzst
./gradlew testDebugUnitTest assembleDebug
```

Two parts come from other kinds of computers. Each build on GitHub keeps them under Artifacts, and `.github/workflows/build.yml` shows how it makes them:

- `accelerator`, a folder with the add-on. `tools/build_accelerator.sh` needs Windows with Visual Studio 2022.
- `box64`, which belongs into `app/ours/assets/box64`. `tools/build_box64.sh` needs an Arm computer with Ubuntu.

Development builds are signed with `app/dev.keystore`, which is public on purpose, so that each build installs over the last. Full releases need a private key that never enters this repository.

### Publishing a test build

Nothing is published by itself. `.github/workflows/publish.yml` puts one build on the Releases page as a pre-release. It takes the very file that the try-out ran, and refuses a build that didn't pass. It also refuses one that is older than the last change to a workflow file, because GitHub doesn't let a workflow tag that.

1. Update "What's new" in [TEST_BUILD_NOTES.md](TEST_BUILD_NOTES.md), the text that goes with the download, and push it.
2. Open [Publish a test build](https://github.com/Russianranger/aotr-android/actions/workflows/publish.yml) on GitHub, choose **Run workflow**, and enter the build number. Leave it empty for the newest build. From a command line: `gh workflow run publish.yml --ref main -f build=33`.

## Testing

| Check | What it covers | How |
| --- | --- | --- |
| Unit tests | Folder check, search, ZIP, unpacking an installer, the engine, upper and lower case, registry, settings file, drives, start command, logs and keyboard table | `./gradlew testDebugUnitTest` |
| Real installers | Unpacking installers from 15 versions of Inno Setup, compared with what they do in Windows | Runs when that code changes. `.github/workflows/installers.yml` |
| Try-out on Android 13 | The whole app up to and including Windows programs, on an Arm machine | Runs after every build. `tools/try_launcher.py` runs it on any connected device, but erases this app's data there |
| SD card on Android 14 | Finding the installer on an SD card, choosing between the card and the device, and installing to the card | Runs after every build, on an emulator. `tools/try_card.py` |
| Real device | The game itself, graphics, frame rate, the real controller and second screen | By hand; write results in [DEVICE_TESTS.md](DEVICE_TESTS.md) |

The try-out uses a made-up copy of the game, and a made-up installer for it that is built with the same tool as the real one. Its program (`tools/made_up_game`) writes down what it was given: the command, registry values, settings, network and key presses. Like the real game, it is a starter that launches `game.dat`. It also updates from the test build on the Releases page, because one that doesn't install over it would cost testers their saves. The results are on the run's page, with screenshots under Artifacts.

There is a second made-up installer that takes longer, to watch the progress, stop it, and leave the app in the meantime.

It can't tell us anything about the real game, the Thor's graphics chip or the frame rate.

A problem in either try-out doesn't fail the build. Look for "Launcher try-out" and "SD card" in the notes on the run's page.
