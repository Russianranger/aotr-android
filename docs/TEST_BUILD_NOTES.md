<!--
The text on the Releases page for the next test build.
Update "What's new" before publishing. tools/publish_test_build.py fills in the names that start with a dollar sign.
-->
**[Download $file]($url)** ($size)

An early test version of an unofficial Android launcher for [Age of the Ring](https://ageofthering.net). It contains no game files.

**It has not run with the real game or on a real device yet.** It passes its automated checks on Android 13, which use a small stand-in for the game.

## Installing

You need Android 8 or newer on a 64-bit Arm processor, and a copy of the mod that is already installed: the folder that holds `aotr`, `bfme2` and `rotwk`.

1. Copy that folder to the device or its SD card.
2. Open this page in the device's browser and tap the download above. Keep the file if the browser warns that this type can be harmful: it says so for every app.
3. Open the file. The first time, Android asks you to allow installs from your browser.
4. Android may warn that the app was made for an older version. That is on purpose, because newer versions don't let an app run Windows programs this way. Look for **More details**, then **Install anyway**.
5. Open **AotR Android** and choose **Find my copy of the game**, then **Play**. The first start takes longer, because it sets up Windows support.

A newer test build installs over an older one and keeps your saves. **Uninstalling the app deletes them.**

## What's new

This is the first test build.

- Finds an installed copy by itself, or lets you pick its folder. It can also unpack a ZIP of one, from the device or from a link
- Controller layout, with the pointer on the left stick
- Switches for offline play, an FPS counter, and a touchpad on the second screen

## Good to know

- The mod's own Windows installer doesn't work in the launcher yet. Install the mod on a PC or in Winlator first, then copy the folder.
- Expect less than 30 FPS in dense battles.
- Only install test builds from this page. They are signed with a public key, so anyone could make an app that installs over this one.
- [What to write down after a test](https://github.com/$repo/blob/main/docs/DEVICE_TESTS.md)
- [What's inside the app, and under which licenses](https://github.com/$repo/blob/$commit/THIRD_PARTY.md)

It is a fan project. It is not affiliated with or endorsed by the Age of the Ring team, Electronic Arts, Warner Bros., Middle-earth Enterprises, Ayn or the Winlator project.

Build $build, made from [this source](https://github.com/$repo/tree/$commit). [See its checks]($run).
