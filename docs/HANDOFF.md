# Handoff

Read this first when picking the project up. Last updated 28 December 2026.

## Current state

There is a first version of the app, and test builds are on the [Releases page](https://github.com/Russianranger/aotr-android/releases).

**Installing was far too slow, and that is fixed since test build 60.** On a Thor, the mod's installer ran in Windows for more than five hours and got about two thirds through. The app now unpacks the installer itself, which takes minutes on our test machine. That hasn't been tried with the real 14 GB yet, and the game itself hasn't run in the app.

| Goal | State | Proven so far |
| --- | --- | --- |
| Use an existing folder | Built | Finds a copy by itself, or lets you pick one |
| Import a ZIP | Built | Unpacks a tiny made-up copy. Not tried with a real one |
| Install from a link | Built | Downloads and unpacks the same tiny copy. The link has to lead to a ZIP of the installed game or of the mod's installer |
| Official Windows installer | Built | The app [unpacks it](DEVELOPMENT.md#what-happens-when-you-install), without Windows. Files, times and registry values come out the same as in Windows, for 15 versions of Inno Setup. As many files as the mod has, but smaller ones, took about two minutes on our Android test machine. Also tried: in the background, after an interruption, with missing and damaged parts, from a ZIP, and onto an SD card. The app can read the lists in the real installer of version 9.2.0. Its 14 GB of files weren't available for a test |
| The same installer in Windows | Built | Only the way out if the app can't unpack it. As many files as the mod has took 15 minutes on the same machine |
| Finding files quickly in Windows | Built | [Two changes](DEVELOPMENT.md#why-windows-is-slow-with-big-folders) that should also help the game itself. Only measured with a test program |
| Updating the game | Built | A row opens the mod's own launcher. A stand-in for it opens, has a network, and leads back to our launcher. [A test program made with the same tools](DEVELOPMENT.md#how-the-game-gets-updated) runs too. Not tried with the real one |
| Controller play | Built | Menus, pointer, clicks, view, zoom, army groups and leaving the game all work with a made-up gamepad |
| Offline switch | Built | A Windows program finds a server with the switch off, and none with it on |
| Second screen | Built | Touchpad and buttons work on a simulated one |
| 30 FPS | Open | Reached by hand in stock Winlator on a Thor. Not measured in this app |
| Installing from the Releases page | Built | The public download is the exact app that was tested. A newer build installs over it and keeps the app's files |
| Reliable starts | Fixed | Winlator [sent Windows programs half of the keyboard table](DEVELOPMENT.md#starts-that-failed), which could crash them at the start. With the whole table, 400 of 400 starts worked |

"Proven" means the automated try-outs, which use a small stand-in for the game: the whole app on Android 13, and the SD card on Android 14. [DEVELOPMENT.md](DEVELOPMENT.md) explains how the app works and how it is tested.

## Next: the first run on a Thor

It starts from version 9.2.0 of the mod's installer on an SD card: a program and ten `.bin` files, 14 GB together. The newest version is 10.1.1.

1. Install the newest test build from the [Releases page](https://github.com/Russianranger/aotr-android/releases) over the old one, in the Thor's browser. That also stops an installation that is still running.
2. Open it. If it says that the game isn't installed yet, choose **Install again**. Otherwise choose **Find my copy of the game**. Then choose **Install**. It deletes what the old installation left behind, unless someone cancelled that in the installer's own window: then the new one goes into `Age of the Ring 2`, and the old folder has to be deleted by hand.
3. Write down how long it takes, and keep `Documents/AotR Android/install-log.txt`.
4. Press **Play**. Write down whether the game starts, and its FPS.
5. Choose **Update the game**. Write down whether the mod's launcher opens, how much it downloads, and whether the game still starts afterwards.
6. Write the results in [DEVICE_TESTS.md](DEVICE_TESTS.md), also if it fails.

If the installation fails, that log says why. **Use Windows** is a way around it, but a slow one.

If the game doesn't start: open **Winlator settings**, then Settings, and turn on **Enable Wine debug** and **Save logs to file**. Start the game again. The log is `Documents/AotR Android/logs.txt`. Check it for personal details before sharing it.

## Open questions

1. **Does the game start without the mod's own launcher?** One tool does it this way, and another project says it wasn't reliable. See [RESEARCH.md](RESEARCH.md#the-mod).
2. **Which Winlator settings gave 30 FPS on the Thor?** Graphics driver, DX wrapper, Box64 preset, screen size and environment variables.
3. **Does the Thor's controller show up as a normal gamepad,** and does the lower screen show up as a second display?

## Then, in this order

1. Fix what the first run shows. If installing is still slow, the last line of the log says where the time goes:
   - More than one block means that several processor cores could unpack at the same time. We use one for each installer that is packed in one piece, like the mod's.
   - A lot of time for creating files means that Android's shared storage is the slow part.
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
