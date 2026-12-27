# Development

How the app is put together, and how to build and test it. For the current state and next steps, see [HANDOFF.md](HANDOFF.md).

## The parts

| Part | Where | What it does |
| --- | --- | --- |
| Launcher | `app/src/main/java/com/aotr/launcher` | Our code: the start screen, importing, setup, controller layout, second screen |
| Launcher core | `.../launcher/core` | The parts with no Android in them, covered by unit tests |
| Winlator | `app/src/main/java/com/winlator`, `app/src/main/cpp` | Imported source: the screen, sound, input and container code |
| Windows layer | `app/engine` (not in the repository) | Wine, Box64, graphics drivers and a small Linux system |

The Windows layer is 155 MB of ready-made archives from Winlator. `tools/prepare_engine.py` downloads them at a fixed version and swaps the app's folder name inside them.

**The app's id must stay 12 characters long.** Winlator's programs have `/data/data/com.winlator` built in. `com.aotr.app` has the same length, so the name can be swapped without breaking them.

## What happens when you press Play

1. `LauncherActivity` checks that the game folder is still complete.
2. `RootFSInstaller` unpacks the Windows layer. Only the first time.
3. `GameSetup` prepares the container, which is a small Windows installation of its own:
   - the game folder becomes drive `G:`, wherever it really is
   - the registry gets the values the mod's installer would write (`GameRegistry`)
   - `Options.ini` is written if there is none yet
   - the start command and the controller layout are saved as a Winlator shortcut
4. Winlator's `XServerDisplayActivity` opens and runs `G:\rotwk\lotrbfme2ep1.exe -mod G:\aotr`.
5. `LauncherApp` opens the touchpad on the second screen, if there is one.
6. When the game closes, the app restarts into the launcher.

Settings that the player changes in Winlator's own screens are kept. The launcher only updates its own values.

### Using the registry of a working install

`GameRegistry.defaults` is our best reconstruction. If the game folder holds a file named `aotr.reg`, the launcher uses that instead and points its paths at drive `G:`. To make one, run this in Windows or in Winlator:

```
regedit /E D:\aotr.reg "HKEY_LOCAL_MACHINE\Software\Wow6432Node\AotR"
```

It can contain the player's CD key, so never commit one.

## Starts that hang

Wine has a fast way for programs to signal each other, called esync. Winlator turns it on. On our Arm test machine that made many starts hang: a black screen, before the program drew anything, with no reaction to input.

| Box64 preset | esync | Starts that worked |
| --- | --- | --- |
| Performance, Winlator's default | On | 10 of 26 |
| Performance with one or three switches changed | On | 29 of 60 |
| None, or with one Performance switch added | On | 59 of 59 |
| Performance | **Off** | **52 of 52** |

The same Wine started 40 of 40 times on a PC, without Box64. The second screen and the FPS counter made no difference.

So `GameSetup` creates the container with `WINEESYNC=0` and keeps the Performance preset. The game does most of its work on one thread, so this should cost little speed, but that still has to be measured on a Thor. To compare, change `WINEESYNC` in Winlator settings: edit the container "Age of the Ring" and look under Environment Variables.

## Changes to Winlator's code

Everything we changed in `com.winlator` is marked with `AotR` in a comment, apart from the renaming.

| File | Change |
| --- | --- |
| `XServerDisplayActivity` | Sticks reach the controller mapping even if the game looks for gamepads. Select opens the side menu, and the controller can move through it |
| `InputControlsView`, `GamepadState`, `ExternalControllerBindingsActivity` | Analog triggers work, and stay down while a stick moves. A fast flick of a stick no longer leaves the first direction pressed |
| `RootFSInstaller` | Any screen can start the first install and is told when it is done |
| `AppUtils` | After a game, the app returns to the launcher |
| `NetworkInfoUpdateComponent` | Applies the offline switch |
| `AndroidManifest.xml` | Our start screen and app class; plain `http` allowed, for a ZIP shared from a PC on the same network |
| Names, icons, folders | "AotR Android" and `com.aotr.app` instead of Winlator's |

To take in a new Winlator version: import its source in one commit without other changes, apply these again, update the commit id in `tools/prepare_engine.py`, and run the checks below.

## Building

Every push to `main` builds the app on GitHub (`.github/workflows/build.yml`). Builds worth testing go on the [Releases page](https://github.com/Russianranger/aotr-android/releases). To get any other one, open [its run](https://github.com/Russianranger/aotr-android/actions/workflows/build.yml) and download `aotr-android-dev-<number>` under Artifacts. That takes a GitHub sign-in, and builds are kept for 90 days.

On your own computer, with the Android SDK, NDK 24.0.8215888, CMake 3.22.1 and Java 17:

```
pip install zstandard
python3 tools/prepare_engine.py
./gradlew testDebugUnitTest assembleDebug
```

Development builds are signed with `app/dev.keystore`, which is public on purpose, so that each build installs over the last. Full releases need a private key that never enters this repository.

### Publishing a test build

Nothing is published by itself. `.github/workflows/publish.yml` puts one build on the Releases page as a pre-release. It takes the very file that the try-out ran, and refuses a build that didn't pass.

1. Update "What's new" in [TEST_BUILD_NOTES.md](TEST_BUILD_NOTES.md), the text that goes with the download, and push it.
2. Open [Publish a test build](https://github.com/Russianranger/aotr-android/actions/workflows/publish.yml) on GitHub, choose **Run workflow**, and enter the build number. Leave it empty for the newest build. From a command line: `gh workflow run publish.yml --ref main -f build=33`.

## Testing

| Check | What it covers | How |
| --- | --- | --- |
| Unit tests | Folder check, search, ZIP, registry, settings file, drive and start command | `./gradlew testDebugUnitTest` |
| Try-out on Android 13 | The whole app up to and including a Windows program, on an Arm machine | Runs after every build. `tools/try_launcher.py` runs it on any connected device, but erases this app's data there |
| Real device | The game itself, graphics, frame rate, the real controller and second screen | By hand; write results in [DEVICE_TESTS.md](DEVICE_TESTS.md) |

The try-out uses a made-up copy of the game. Its program (`tools/made_up_game`) writes down what it was given: the command, registry values, settings, network and key presses. Like the real game, it is a starter that launches `game.dat`. It also updates from the test build on the Releases page, because one that doesn't install over it would cost testers their saves. The results are on the run's page, with screenshots under Artifacts.

It can't tell us anything about the real game, the Thor's graphics chip or the frame rate.

A problem in the try-out doesn't fail the build. Look for "Launcher try-out" in the notes on the run's page.
