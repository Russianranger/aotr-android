<!--
The text on the Releases page for the next test build.
Update "What's new" before publishing. tools/publish_test_build.py fills in the names that start with a dollar sign.
-->
**[Download $file]($url)** ($size)

An early test version of an unofficial Android launcher for [Age of the Ring](https://ageofthering.net). It contains no game files.

**The mod installs and starts with it on an Ayn Thor.** Updating it with the mod's own launcher doesn't work there yet, and we don't know yet how fast the game runs. Everything else is covered by automated checks on Android 13, which use a small stand-in for the game and its installer.

## Installing

You need Android 8 or newer on a 64-bit Arm processor, and your own copy of the mod.

1. Copy one of these to the device or its SD card:
   - the mod's Windows installer, with all the `.bin` files that come with it, or the ZIP that holds them
   - a folder where the mod is already installed, the one that holds `aotr`, `bfme2` and `rotwk`
2. Open this page in the device's browser and tap the download above. Keep the file if the browser warns that this type can be harmful: it says so for every app.
3. Open the file. The first time, Android asks you to allow installs from your browser.
4. Android may warn that the app was made for an older version. That is on purpose, because newer versions don't let an app run Windows programs this way. Look for **More details**, then **Install anyway**.
5. Open **AotR Android** and choose **Find my copy of the game**. If it finds the installer, it offers to install the game from it. The game takes up more space than the installer: 22 GB instead of 15 for version 9.2.0, and 28 instead of 21 for version 10.1.0.
6. Press **Play**.

A newer test build installs over an older one and keeps your saves. **Uninstalling the app deletes them.**

## What's new

**You need this build for version 10.1 of the mod.** Its installer leaves out one part, the game's engine, and older test builds would call the installation incomplete. This one offers to **Get the engine**: that opens the mod's own launcher, which downloads it. We haven't seen that launcher run on a real device yet. If it doesn't, please send the logs.

**How to get version 10.1:** download the ZIP from [ageofthering.net](https://ageofthering.net) and choose **Import a ZIP**. It gets a folder of its own, and the launcher switches to it. Your saves and settings stay. You need about 70 GB while it installs: 20.5 for the ZIP, the same again for what is in it, and 28 for the game. Keep the old copy until you have seen the new one run: **Choose the game folder** switches back to it. A campaign that you started in version 9 may not go on properly in version 10, which has one more mission.

**You can't update version 9.2.0 with its own launcher any more.** The mod's server has changed, and that launcher crashes when it gets an answer. Your device isn't the problem. The app now says so.

**Export logs** puts your device and settings, the last installation, and the last four times you played or updated the game in one text file. Nothing is sent anywhere by itself, and serial numbers are left out. It can hold names of files and folders, so look through it before you post it in public.

**Don't install this while the game is updating or installing.** That would stop it.

## Good to know

- When you report a problem, please press **Export logs** and send that file along.
- Expect less than 30 FPS in dense battles.
- Only install test builds from this page. They are signed with a public key, so anyone could make an app that installs over this one.
- [What to write down after a test](https://github.com/$repo/blob/main/docs/DEVICE_TESTS.md)
- [What's inside the app, and under which licenses](https://github.com/$repo/blob/$commit/THIRD_PARTY.md)

It is a fan project. It is not affiliated with or endorsed by the Age of the Ring team, Electronic Arts, Warner Bros., Middle-earth Enterprises, Ayn or the Winlator project.

Build $build, made from [this source](https://github.com/$repo/tree/$commit). [See its checks]($run).
