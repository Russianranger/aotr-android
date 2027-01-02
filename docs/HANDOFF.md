# Handoff

Read this first when picking the project up. Last updated 2 January 2027.

## Current state

There is a first version of the app, and test builds are on the [Releases page](https://github.com/Russianranger/aotr-android/releases).

**The whole way works on a Thor.** On 1 January 2027, its owner installed version 10.1.0 from the official ZIP with test build 73, played it, and updated it to 10.1.1 with the mod's own launcher. [The results](DEVICE_TESTS.md).

**It runs at 30 FPS for most of a match**, which is as fast as the game goes. What is left are short stops, long loading times and big battles. The owner asked for more speed, so that is the work now: [what we changed](DEVELOPMENT.md#what-makes-the-game-faster). None of it is measured with the real game yet.

**The largest step for speed is a switch now.** Since test build 88, the player can turn on the BFME2 Accelerator, an add-on by someone else that lets the game use more than one processor core. [What it gained in our test](RESEARCH.md#the-bfme2-accelerator), and [how it is built in](DEVELOPMENT.md#the-bfme2-accelerator). It is off at first, and nobody has tried it with the real game yet.

**Test builds up to 81 can freeze**, because of [a mistake in Box64](DEVELOPMENT.md#games-that-freeze). It froze about one in ten starts of our test battle. Test build 83 has the fix.

**Version 9.2.0 can only be updated with the mod's newest installer.** The launcher that comes with it is [too old for the mod's server](DEVELOPMENT.md#launchers-that-are-too-old) and crashes, which we can't change. The app says so and shows the other way.

**Version 10.1 needs build 73 or newer.** Its installer [puts the engine somewhere else](DEVELOPMENT.md#the-engine-comes-separately), and from this build on, the app copies it into the game.

| Goal | State | Proven so far |
| --- | --- | --- |
| Use an existing folder | Built | Finds a copy by itself, or lets you pick one |
| Import a ZIP | Built | **Works on a Thor with the official ZIP of version 10.1.0**, in ten minutes. Also unpacks a made-up copy of the installed game |
| Install from a link | Built | Downloads and unpacks the same tiny copy. The link has to lead to a ZIP of the installed game or of the mod's installer |
| Official Windows installer | Built | The app [unpacks it](DEVELOPMENT.md#what-happens-when-you-install), without Windows. Files, times and registry values come out the same as in Windows, for 15 versions of Inno Setup. As many files as the mod has, but smaller ones, took about two minutes on our Android test machine. Also tried: in the background, after an interruption, with missing and damaged parts, from a ZIP, and onto an SD card. **Works on a Thor with the real installers of versions 9.2.0 and 10.1.0** |
| The same installer in Windows | Built | Only the way out if the app can't unpack it. As many files as the mod has took 15 minutes on the same machine |
| Finding files quickly in Windows | Built | [Three changes in Wine](DEVELOPMENT.md#why-windows-is-slow-with-big-folders) that should also help the game itself. Only measured with a test program |
| Updating with the mod's launcher | Built | **Works on a Thor, from 10.1.0 to 10.1.1.** The one from version 9.2.0 [can't do it any more](DEVELOPMENT.md#launchers-that-are-too-old). With a stand-in: it can start itself again, and leads back to our launcher. If it crashes, our launcher says why |
| Updating with a newer installer | Built | It goes into a new folder, and the launcher switches to it. **Works on a Thor, from 9.2.0 to 10.1.0** |
| Controller play | Built | Menus, pointer, clicks, view, zoom, army groups and leaving the game all work with a made-up gamepad |
| Offline switch | Built | A Windows program finds a server with the switch off, and none with it on |
| Second screen | Built | Touchpad and buttons work on a simulated one |
| 30 FPS | Mostly | On a Thor, 28 to 30 on average in most minutes of a match. Big battles still have to be measured. The log has the speed of every second |
| Using more than one processor core | Built | [The accelerator](DEVELOPMENT.md#the-bfme2-accelerator), as a switch. On Android 13, it gets into a stand-in for the game. In a made-up battle on other Arm machines, all pictures stay the same, and drawing takes 70% less of the game's time |
| Finding out what is slow | Built | [A switch](DEVELOPMENT.md#what-keeps-the-game-busy) that notes which parts of the game keep the processor busy. On our Android test machine, it found the right place in 291 of 292 looks at a test program. Not tried with the real game |
| Log export | Built | [One button](DEVELOPMENT.md#logs) for a text file with everything about a problem. Also tried after a crash |
| Installing from the Releases page | Built | The public download is the exact app that was tested. A newer build installs over it and keeps the app's files |
| No freezes while drawing | Fixed | Two threads could get [the same memory](DEVELOPMENT.md#games-that-freeze) from Box64. With the fix, 144 of 144 starts of our test battle worked, and 148 of 162 before |
| Reliable starts | Fixed | Winlator [sent Windows programs half of the keyboard table](DEVELOPMENT.md#starts-that-failed), which could crash them at the start. With the whole table, 400 of 400 starts worked |

"Proven" means the automated try-outs, which use a small stand-in for the game: the whole app on Android 13, and the SD card on Android 14. [DEVELOPMENT.md](DEVELOPMENT.md) explains how the app works and how it is tested.

## Next: a big battle without and with the accelerator

1. Install test build 88 or newer. Save in the middle of a big battle.
2. Load that save, play for a few minutes, and leave the game. Then turn on **BFME2 Accelerator**, near the end of the launcher's list, and do the same again.
3. Press **Export logs**. The file has both games, with the speed of every second and what the processor was allowed to do. It also has the add-on's log. `RENDER THREAD LIVE` in there means that it works.
4. Once more with **Measure the next game**, the last switch. This shows [which parts of the game](DEVELOPMENT.md#what-keeps-the-game-busy) take the time. `python3 tools/read_measured.py <log>` sums it up. Don't compare the speed of this one with the others, because measuring costs a little.
5. Compare the Thor's performance modes, and one screen with both: [what others measured](RESEARCH.md#performance).
6. Write the results in [DEVICE_TESTS.md](DEVICE_TESTS.md).

How to read the speed of every second:

| What it shows | What that means |
| --- | --- |
| The busiest thread is near 100% | The processor limits the game. Look at its clock speed, and at what keeps it busy |
| That thread runs at much less than the allowed clock speed | The device saves power. A higher performance mode may help |
| The allowed clock speed is far below the possible one | The device holds the processor back, because of its mode or of heat |
| The graphics chip is near 100% | Lower the details, or the picture's size |
| Many reads in the second of a stop | The game waits for the storage. Reading those files ahead could help |

If the log doesn't say enough: open **Winlator settings**, then Settings, turn on **Enable Wine debug**, and choose what to report. The next export has that too. Each download from the mod team's server needs the owner's yes.

## Open questions

1. **How much do the two changes help in the real game?** We only know how they do in our own tests.
2. **Does the processor run slower than it could?** In the first log, the fastest core never went above 2.5 of 3.2 GHz. The next one says whether the device holds it back.
3. **Does the real game run with the BFME2 Accelerator, and how much faster?** If it holds up, it could be on for everyone. That is up to the owner.
4. **Did Android stop a long session because of low memory?** Its list of how the app ended has one such entry from 27 December, from the installation in Windows. Look out for more in the next exports.

Answered by the logs from the Thor: its controller shows up as a normal gamepad (`2020:0112`), and the lower screen as a second display of 1080 x 1240. Version 10.1 runs without the mod's own launcher being open.

## Then, in this order

1. **Speed**, as the logs from the Thor suggest. Candidates: sage-boost, a faster `msvcr71.dll`, Wine's own `d3dx9_27.dll` with the missing part added, and reading files ahead.
2. **Saves outside the app.** They sit inside the container now, so uninstalling the app deletes them.
3. **Better controls.** A command wheel, and selecting without a pointer.
4. **Stricter offline switch.** A program that already knows a server's number can still connect.
5. **Installing faster.** The time goes into creating 63,706 files and into unpacking on one core. The installer's blocks don't need each other, so several cores could do it. Reading them straight from the ZIP would also save 20 GB of space.
6. **A full release.** It needs:
   - a private signing key. Testers then have to uninstall the test build, which deletes their saves, so do step 2 first
   - an answer on [Microsoft's files](../THIRD_PARTY.md#microsofts-files), which come with Winlator: check the terms, fetch them from Microsoft on the device, or do without
   - a look at the name and artwork, and a word with the mod team

## Decisions

| Decision | Why |
| --- | --- |
| Built on Winlator, not GameNative | The mod already runs in it on the Thor. It is smaller, has no closed parts or analytics, and allows an open license without extra duties |
| LGPL-2.1 for everything | Same as Winlator. So no code from GPL projects such as GameNative or WoW Forever, only ideas |
| App id `com.aotr.app` | Has to be as long as `com.winlator`. It also lets both apps sit side by side |
| Windows layer fetched during the build | 155 MB of binaries don't belong in the repository |
| The app unpacks the mod's installer. Windows is only the way out | In Windows it takes many times as long, and it stops when the player leaves the app. Our code follows Inno Setup's source and compares every file with the checksum in the installer, so an unknown format leads to Windows and not to a broken game |
| Our own build of Box64, with only two changes | Newer versions are slower in our tests of everything except textures. With two small changes on top of Winlator's version, we know what they do, and can check that it calculates like a PC |
| The BFME2 Accelerator is a switch, off at first | The owner approved this on 2 January 2027. It is somebody else's program that changes the running game, and nobody has tried it with the mod on a device, or with other players |
| We build that add-on ourselves | For [a change](../tools/accelerator/arm.patch) that Arm processors may need, and to leave out parts that we haven't tried |
| Measuring is a switch that turns itself off | It stops the game for a moment many times a second, and nobody should leave that on by accident |
| We change three places in Wine's `ntdll.so` | Without that, Wine reads whole folders for each missing file. The changes only go into the exact version of the library they were made for |
| The mod's launcher runs through a script | Without it, a crash leaves only a number. The script changes nothing else: with a file for its normal output as well, the launcher could crash while printing |
| In Windows, the installer's questions are not suppressed | With a problem halfway, the player can choose to try again. Suppressed, it would undo everything |
| The game starts directly | The mod's own launcher does nothing for it that our app doesn't do, and it takes longer |
| Our own file browser | Works with a controller, opens every folder, and gives the real paths that Windows programs need |
| The launcher never contacts the mod team's server | Their terms don't cover it. For the first download the player pastes a link, and updates come through the mod's own launcher. Ask the mod team before changing this |
| Targets Android API 28 | Newer targets can't run programs from the app's own folder. It rules out Google Play |
| Public key for development builds | Lets each build install over the last. The release key must stay out of the repository |
| The [keyboard mistake](DEVELOPMENT.md#starts-that-failed) isn't reported to Winlator | The owner said not to, on 27 December 2026. It is still in Winlator's newest source (`94a5a4e`), so expect to bring our fix along with each new Winlator version |
| Test builds are public pre-releases | The owner approved this on 27 December 2026. They install from the Thor's browser without a GitHub sign-in. A full release still needs the owner's approval |

## Working on this from a cloud session

- Android can't be built there. Push to `main` and let GitHub build it, which takes about five minutes, plus 17 for the try-out. If Box64 changes, add another five.
- Changes to Box64 can be tried there without an Arm machine: build it with `aarch64-linux-gnu-gcc`, and run it with `qemu-aarch64 -L /usr/aarch64-linux-gnu`. That shows whether it calculates correctly, but not how fast it is.
- Build results can't be downloaded there either. Both jobs write their errors as notes on the run, which can be read with `gh api repos/Russianranger/aotr-android/check-runs/<job id>/annotations`.
- Publishing a test build does work from there: `gh workflow run publish.yml --ref main -f build=33`. The result is also a note on the run. See [how it works](DEVELOPMENT.md#publishing-a-test-build). The text of a release can't be changed from there afterwards.
- Screenshots of the try-out can be read from the notes too. Ask for up to three by name: `gh workflow run build.yml --ref main -f screens="6_install 6_installing"`. `tools/print_screen.py` explains the format.
- The core classes and their tests need no Android. They compile and run with plain Java and JUnit.
- The same goes for reading an installer. This prints what the app would do with it, and unpacks it if you add a folder. The program alone is enough for the first part, without its `.bin` files. Never commit any of them.

  ```
  tools/installers/compile.sh
  java -cp "classes:libs/*" UnpackInstaller <installer.exe> [folder]
  ```
