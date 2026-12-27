# Age of the Ring for Android

An unofficial Android launcher for [Age of the Ring](https://ageofthering.net), the standalone mod for *The Battle for Middle-earth II: The Rise of the Witch-king*. It targets the Ayn Thor and is built on [Winlator](https://github.com/brunodev85/winlator).

**Status: early development.** The first version is built and passes its automated checks, but nobody has run it on a real device yet. See [docs/HANDOFF.md](docs/HANDOFF.md) for what works and what comes next.

![The launcher's start screen, with a Play button and switches for offline play, the FPS counter and the second screen](docs/images/launcher.webp)

## Goals

- Install from a URL, a ZIP or an existing folder
- Play with a controller
- Hold at least 30 FPS
- An offline switch
- Run well on the Ayn Thor, including its second screen

## Trying it

You need an Android device with a 64-bit Arm processor and Android 8 or newer, and a copy of the mod that is already installed: the folder that holds `aotr`, `bfme2` and `rotwk`.

1. Copy that folder to the device or its SD card.
2. Open the [Releases page](https://github.com/Russianranger/aotr-android/releases) in the device's browser, download the newest test build, and open the file to install it. The text there explains the warnings you may see.
3. Open **AotR Android**, choose **Find my copy of the game**, then **Play**. The first start takes longer, because it sets up Windows support.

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
