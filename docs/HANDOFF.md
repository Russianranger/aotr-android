# Handoff

Read this first when picking the project up. Last updated 27 December 2026.

## Current state

There is a first version of the app, and test builds are on the [Releases page](https://github.com/Russianranger/aotr-android/releases). **It has not run on a real device, or with the real game, yet.**

| Goal | State | Proven so far |
| --- | --- | --- |
| Use an existing folder | Built | Finds a copy by itself, or lets you pick one |
| Import a ZIP | Built | Unpacks a tiny made-up copy. Not tried with a real one |
| Install from a link | Built | Downloads and unpacks the same tiny copy. The link has to lead to a ZIP of an installed game |
| Official Windows installer | Not started | The launcher recognizes it and asks for an installed copy instead |
| Controller play | Built | Menus, pointer, clicks, view, zoom, army groups and leaving the game all work with a made-up gamepad |
| Offline switch | Built | A Windows program finds a server with the switch off, and none with it on |
| Second screen | Built | Touchpad and buttons work on a simulated one |
| 30 FPS | Open | Reached by hand in stock Winlator on a Thor. Not measured in this app |
| Installing from the Releases page | Built | The public download is the exact app that was tested. A newer build installs over it and keeps the app's files |
| Reliable starts | Fixed | Half of the starts hung until we [turned off Wine's esync](DEVELOPMENT.md#starts-that-hang) |

"Proven" means the automated try-out on Android 13, which uses a small stand-in for the game. [DEVELOPMENT.md](DEVELOPMENT.md) explains how the app works and how it is tested.

## Next: the first run on a Thor

1. Put the installed game folder, the one that holds `aotr`, `bfme2` and `rotwk`, in the device's shared storage. If the game now lives on the `C:` drive of another Winlator, copy it out with that Winlator's file manager. `D:` is the Download folder.
2. Install the newest test build from the [Releases page](https://github.com/Russianranger/aotr-android/releases), in the Thor's browser. Open it and choose **Find my copy of the game**, then **Play**.
3. Write the result in [DEVICE_TESTS.md](DEVICE_TESTS.md), also if it fails.

If the game doesn't start: open **Winlator settings**, then Settings, and turn on **Enable Wine debug** and **Save logs to file**. Start the game again. The log is `Documents/AotR Android/logs.txt`. Check it for personal details before sharing it.

## Open questions

1. **Which registry values does the game need?** Ours are partly reconstructed. An export from a working install would settle it: see [how to make one](DEVELOPMENT.md#using-the-registry-of-a-working-install).
2. **Does the game start without the mod's own launcher?** One tool does it this way, and another project says it wasn't reliable. See [RESEARCH.md](RESEARCH.md#the-mod).
3. **Which Winlator settings gave 30 FPS on the Thor?** Graphics driver, DX wrapper, Box64 preset, screen size and environment variables.
4. **Does the Thor's controller show up as a normal gamepad,** and does the lower screen show up as a second display?
5. **Does stock Winlator sometimes hang on a black screen when the game starts?** That would confirm the esync problem on the Thor.

## Then, in this order

1. Fix what the first run shows.
2. **Official installer.** Either run it in the container with `/VERYSILENT /SUPPRESSMSGBOXES /NORESTART /DIR=G:\...`, or unpack it directly. It needs about 60 GB free in total: the ZIP, the installer inside it, and the installed game.
3. **Saves outside the app.** They sit inside the container now, so uninstalling the app deletes them.
4. **Dense battles.** Measure first, then try the two speed-up plugins in [RESEARCH.md](RESEARCH.md#performance).
5. **Better controls.** A command wheel, and selecting without a pointer.
6. **Stricter offline switch.** A program that already knows a server's number can still connect.
7. **A full release.** It needs:
   - a private signing key. Testers then have to uninstall the test build, which deletes their saves, so do step 3 first
   - an answer on [Microsoft's files](../THIRD_PARTY.md#microsofts-files), which come with Winlator: check the terms, fetch them from Microsoft on the device, or do without
   - a look at the name and artwork, and a word with the mod team

## Decisions

| Decision | Why |
| --- | --- |
| Built on Winlator, not GameNative | The mod already runs in it on the Thor. It is smaller, has no closed parts or analytics, and allows an open license without extra duties |
| LGPL-2.1 for everything | Same as Winlator. So no code from GPL projects such as GameNative or WoW Forever, only ideas |
| App id `com.aotr.app` | Has to be as long as `com.winlator`. It also lets both apps sit side by side |
| Windows layer fetched during the build | 155 MB of binaries don't belong in the repository |
| The game starts directly | The mod's own launcher is a 64-bit Python app that may not run in Wine |
| Our own file browser | Works with a controller, opens every folder, and gives the real paths that Windows programs need |
| The launcher never contacts the mod team's server | Their terms don't cover it. The player pastes a link. Ask them before changing this |
| Wine's esync is off | It made about half of the starts hang on the test machine. [Details](DEVELOPMENT.md#starts-that-hang) |
| Targets Android API 28 | Newer targets can't run programs from the app's own folder. It rules out Google Play |
| Public key for development builds | Lets each build install over the last. The release key must stay out of the repository |
| Test builds are public pre-releases | The owner approved this on 27 December 2026. They install from the Thor's browser without a GitHub sign-in. A full release still needs the owner's approval |

## Working on this from a cloud session

- Android can't be built there. Push to `main` and let GitHub build it, which takes about three minutes, plus five to ten for the try-out.
- Build results can't be downloaded there either. Both jobs write their errors as notes on the run, which can be read with `gh api repos/Russianranger/aotr-android/check-runs/<job id>/annotations`.
- Publishing a test build does work from there: `gh workflow run publish.yml --ref main -f build=33`. The result is also a note on the run. See [how it works](DEVELOPMENT.md#publishing-a-test-build).
- The core classes and their tests need no Android. They compile and run with plain Java and JUnit.
