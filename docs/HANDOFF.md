# Handoff

Read this first when picking the project up. Last updated 29 December 2026.

## Current state

There is a first version of the app, and test builds are on the [Releases page](https://github.com/Russianranger/aotr-android/releases).

**The game runs in it on a Thor since 28 December 2026.** Its owner installed version 9.2.0 from the mod's real installer with test build 60, in 14 minutes, and started it. We don't know the FPS yet.

**Version 9.2.0 can only be updated with the mod's newest installer.** The launcher that comes with it is [too old for the mod's server](DEVELOPMENT.md#launchers-that-are-too-old) and crashes, which we can't change. The app says so and shows the other way.

**Version 10.1 needs the mod's launcher once.** Its installer [leaves out the engine](DEVELOPMENT.md#the-engine-comes-separately), `game.dat`, and that launcher downloads it. From build 68 on, the app accepts such a copy and offers to get the engine. Whether the newer launcher works in Wine on the Thor is the big open question now.

| Goal | State | Proven so far |
| --- | --- | --- |
| Use an existing folder | Built | Finds a copy by itself, or lets you pick one |
| Import a ZIP | Built | Unpacks a tiny made-up copy, and the installer from a ZIP of more than 4 GB, like the official one. Not tried with a real one |
| Install from a link | Built | Downloads and unpacks the same tiny copy. The link has to lead to a ZIP of the installed game or of the mod's installer |
| Official Windows installer | Built | The app [unpacks it](DEVELOPMENT.md#what-happens-when-you-install), without Windows. Files, times and registry values come out the same as in Windows, for 15 versions of Inno Setup. As many files as the mod has, but smaller ones, took about two minutes on our Android test machine. Also tried: in the background, after an interruption, with missing and damaged parts, from a ZIP, and onto an SD card. **Works on a Thor with the real installer of version 9.2.0** |
| The same installer in Windows | Built | Only the way out if the app can't unpack it. As many files as the mod has took 15 minutes on the same machine |
| Finding files quickly in Windows | Built | [Two changes](DEVELOPMENT.md#why-windows-is-slow-with-big-folders) that should also help the game itself. Only measured with a test program |
| Updating with the mod's launcher | Open | The one from version 9.2.0 [can't do it any more](DEVELOPMENT.md#launchers-that-are-too-old), but on the Thor it opened, found the game and reached its server. Not tried with a newer one. With a stand-in: it can start itself again, and leads back to our launcher. If it crashes, our launcher says why |
| Updating with a newer installer | Built | It goes into a new folder, and the launcher switches to it. We [checked a part of the real one](RESEARCH.md#the-installer-of-version-1010) of version 10.1.0: the app can read and unpack it. With a stand-in, also the way to the engine works |
| Controller play | Built | Menus, pointer, clicks, view, zoom, army groups and leaving the game all work with a made-up gamepad |
| Offline switch | Built | A Windows program finds a server with the switch off, and none with it on |
| Second screen | Built | Touchpad and buttons work on a simulated one |
| 30 FPS | Open | Reached by hand in stock Winlator on a Thor. Not measured in this app. The session log writes it down every minute |
| Log export | Built | [One button](DEVELOPMENT.md#logs) for a text file with everything about a problem. Also tried after a crash |
| Installing from the Releases page | Built | The public download is the exact app that was tested. A newer build installs over it and keeps the app's files |
| Reliable starts | Fixed | Winlator [sent Windows programs half of the keyboard table](DEVELOPMENT.md#starts-that-failed), which could crash them at the start. With the whole table, 400 of 400 starts worked |

"Proven" means the automated try-outs, which use a small stand-in for the game: the whole app on Android 13, and the SD card on Android 14. [DEVELOPMENT.md](DEVELOPMENT.md) explains how the app works and how it is tested.

## Next: get version 10, and measure it

1. Install test build 68 or newer. Older ones call version 10.1 incomplete.
2. In the Thor's browser, download the ZIP from [ageofthering.net](https://ageofthering.net). In December 2026 it held version 10.1.0, in 20.5 GB. Then choose **Import a ZIP**.
3. Choose **Get the engine**. That opens the newer launcher in Wine for the first time. It may also update the game to 10.1.1.
4. Play for a few minutes, once normally and once in a dense battle. Keep the old copy until the new one has run.
5. Press **Export logs** and send the file along, above all if step 3 fails. It has the errors of the mod's launcher, and the FPS of every minute.
6. Write the results in [DEVICE_TESTS.md](DEVICE_TESTS.md), also if something fails.

If the newer launcher fails, try it without a device. It is at the very end of the installer's packed data, so the last 80 MB or so of the ZIP should hold it, and `try_starts.py` shows how to run Winlator's Wine on GitHub. That needs the owner's yes for the download. Never commit the program, and don't put it into an artifact, because those are public.

If the log doesn't say enough: open **Winlator settings**, then Settings, turn on **Enable Wine debug**, and choose what to report. The next export has that too.

## Open questions

1. **Does version 10 start without the mod's own launcher?** Version 9.2.0 does on the Thor. Another project says that version 10 wasn't reliable on a PC. A likely reason: that launcher [sets some registry values only while it runs](https://www.moddb.com/mods/the-horse-lords-a-total-modification-for-bfme/news/age-of-the-ring-goes-standalone), and our app writes them for good.
2. **Which Winlator settings gave 30 FPS on the Thor?** Graphics driver, DX wrapper, Box64 preset, screen size and environment variables.
3. **Did Android stop a long session because of low memory?** Its list of how the app ended has one such entry from 27 December, from the installation in Windows. Look out for more in the next exports.

Answered by the first export from the Thor: its controller shows up as a normal gamepad (`2020:0112`), and the lower screen as a second display of 1080 x 1240.

## Then, in this order

1. Fix what the logs from the Thor show. Installing took ten minutes there, without the four for deleting. Its log says that writing the files mostly waited for unpacking, which runs on one processor core. The installer has 660 blocks, and several cores could unpack them at the same time.
2. **Saves outside the app.** They sit inside the container now, so uninstalling the app deletes them.
3. **Dense battles.** Measure first, then try the two speed-up plugins in [RESEARCH.md](RESEARCH.md#performance).
4. **Better controls.** A command wheel, and selecting without a pointer.
5. **Stricter offline switch.** A program that already knows a server's number can still connect.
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
| We change two places in Wine's `ntdll.so` | Without that, Wine still reads whole folders for most missing files. The change only goes into the exact version of the library it was made for |
| The mod's launcher runs through a script | Without it, a crash leaves only a number. The script changes nothing else: with a file for its normal output as well, the launcher could crash while printing |
| In Windows, the installer's questions are not suppressed | With a problem halfway, the player can choose to try again. Suppressed, it would undo everything |
| The game starts directly | The mod's own launcher is a 64-bit Python app that may not run in Wine |
| Our own file browser | Works with a controller, opens every folder, and gives the real paths that Windows programs need |
| The launcher never contacts the mod team's server | Their terms don't cover it. For the first download the player pastes a link, and updates come through the mod's own launcher. Ask the mod team before changing this |
| Targets Android API 28 | Newer targets can't run programs from the app's own folder. It rules out Google Play |
| Public key for development builds | Lets each build install over the last. The release key must stay out of the repository |
| The [keyboard mistake](DEVELOPMENT.md#starts-that-failed) isn't reported to Winlator | The owner said not to, on 27 December 2026. It is still in Winlator's newest source (`94a5a4e`), so expect to bring our fix along with each new Winlator version |
| Test builds are public pre-releases | The owner approved this on 27 December 2026. They install from the Thor's browser without a GitHub sign-in. A full release still needs the owner's approval |

## Working on this from a cloud session

- Android can't be built there. Push to `main` and let GitHub build it, which takes about three minutes, plus five to ten for the try-out.
- Build results can't be downloaded there either. Both jobs write their errors as notes on the run, which can be read with `gh api repos/Russianranger/aotr-android/check-runs/<job id>/annotations`.
- Publishing a test build does work from there: `gh workflow run publish.yml --ref main -f build=33`. The result is also a note on the run. See [how it works](DEVELOPMENT.md#publishing-a-test-build). The text of a release can't be changed from there afterwards.
- Screenshots of the try-out can be read from the notes too. Ask for up to three by name: `gh workflow run build.yml --ref main -f screens="6_install 6_installing"`. `tools/print_screen.py` explains the format.
- The core classes and their tests need no Android. They compile and run with plain Java and JUnit.
- The same goes for reading an installer. This prints what the app would do with it, and unpacks it if you add a folder. The program alone is enough for the first part, without its `.bin` files. Never commit any of them.

  ```
  tools/installers/compile.sh
  java -cp "classes:libs/*" UnpackInstaller <installer.exe> [folder]
  ```
