# Age of the Ring for Android

An unofficial Android launcher for [Age of the Ring](https://ageofthering.net), the standalone mod for *The Battle for Middle-earth II: The Rise of the Witch-king*. It targets the Ayn Thor and is built on [Winlator](https://github.com/brunodev85/winlator).

**Status: early development.** The mod installs, updates and runs with it on an Ayn Thor, at 30 FPS for most of a match. Big battles are slower, and that is what we work on now. See [docs/HANDOFF.md](docs/HANDOFF.md) for what works and what comes next.

![The launcher's start screen, with a Play button, a button for the logs, and switches for offline play, the FPS counter and the second screen](docs/images/launcher.webp)

## Goals

- Install from a URL, a ZIP or an existing folder
- Play with a controller
- Hold at least 30 FPS
- An offline switch
- Run well on the Ayn Thor, including its second screen

## Trying it

You need an Android device with a 64-bit Arm processor and Android 8 or newer, and your own copy of the mod.

1. Copy one of these to the device or its SD card:
   - the mod's Windows installer, with all the `.bin` files that come with it, or the ZIP that holds them
   - a folder where the mod is already installed, the one that holds `aotr`, `bfme2` and `rotwk`
2. Open the [Releases page](https://github.com/Russianranger/aotr-android/releases) in the device's browser, download the newest test build, and open the file to install it. The text there explains the warnings you may see.
3. Open **AotR Android** and choose **Find my copy of the game**. If it finds the installer, it offers to install the game from it.
4. Press **Play**. The first start takes longer, because it sets up Windows support.

When a new version of the mod comes out, **Update the game** opens the mod's own launcher, which downloads it. The one that comes with version 9.2.0 is too old for that. In this case, download the newest ZIP from [ageofthering.net](https://ageofthering.net) and choose **Import a ZIP** instead. It gets a folder of its own, and your saves stay.

If big battles are slow, try the switch **BFME2 Accelerator**. It adds [somebody else's add-on](docs/DEVELOPMENT.md#the-bfme2-accelerator) to the game, which then uses more than one processor core. It is new, so it is off at first.

A newer test build installs over an older one and keeps your saves. Uninstalling the app deletes them.

## Documents

| File | What it holds |
| --- | --- |
| [docs/HANDOFF.md](docs/HANDOFF.md) | Current state, decisions and next steps. Start here |
| [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) | How the app works, and how to build and test it |
| [docs/RESEARCH.md](docs/RESEARCH.md) | What we know, with sources |
| [docs/DEVICE_TESTS.md](docs/DEVICE_TESTS.md) | Results from real hardware, and how to record them |

## Game files

This project contains no game files and never will. You need your own copy of Age of the Ring from the [mod team's site](https://ageofthering.net/download).

It is a fan project. It is not affiliated with or endorsed by the Age of the Ring team, Electronic Arts, Warner Bros., Middle-earth Enterprises, Ayn or the Winlator project.

## License

[LGPL-2.1](LICENSE), the same as Winlator, which this app is built from. [THIRD_PARTY.md](THIRD_PARTY.md) lists the parts by others and their licenses.
