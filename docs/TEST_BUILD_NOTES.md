<!--
The text on the Releases page for the next test build.
Update "What's new" before publishing. tools/publish_test_build.py fills in the names that start with a dollar sign.
-->
**[Download $file]($url)** ($size)

An early test version of an unofficial Android launcher for [Age of the Ring](https://ageofthering.net). It contains no game files.

**The mod installs and starts with it on an Ayn Thor.** We don't know yet how fast it runs there. Everything else is covered by automated checks on Android 13, which use a small stand-in for the game and its installer.

## Installing

You need Android 8 or newer on a 64-bit Arm processor, and your own copy of the mod.

1. Copy one of these to the device or its SD card:
   - the mod's Windows installer, with all the `.bin` files that come with it, or the ZIP that holds them
   - a folder where the mod is already installed, the one that holds `aotr`, `bfme2` and `rotwk`
2. Open this page in the device's browser and tap the download above. Keep the file if the browser warns that this type can be harmful: it says so for every app.
3. Open the file. The first time, Android asks you to allow installs from your browser.
4. Android may warn that the app was made for an older version. That is on purpose, because newer versions don't let an app run Windows programs this way. Look for **More details**, then **Install anyway**.
5. Open **AotR Android** and choose **Find my copy of the game**. If it finds the installer, it offers to install the game from it. The game takes up more space than the installer: 22 GB instead of 15 for version 9.2.0.
6. Press **Play**.

A newer test build installs over an older one and keeps your saves. **Uninstalling the app deletes them.**

## What's new

**Export logs** collects everything that helps to look into a problem in one text file, and lets you share it or save it somewhere. The button is under **Play**. The file also stays in `Documents/AotR Android`.

- It has your device and settings, how the last installation went, and the last four times you played or updated the game
- The launcher now keeps a log while the game or the mod's own launcher runs: errors, crashes, and how many FPS you got each minute (if **Show FPS** is on)
- Nothing is sent anywhere by itself, and serial numbers are left out. It can hold names of files and folders, so look through it before you post it in public

**Don't install this while the game is updating.** That would stop the update.

## Good to know

- When you report a problem, please press **Export logs** and send that file along.
- Expect less than 30 FPS in dense battles.
- Only install test builds from this page. They are signed with a public key, so anyone could make an app that installs over this one.
- [What to write down after a test](https://github.com/$repo/blob/main/docs/DEVICE_TESTS.md)
- [What's inside the app, and under which licenses](https://github.com/$repo/blob/$commit/THIRD_PARTY.md)

It is a fan project. It is not affiliated with or endorsed by the Age of the Ring team, Electronic Arts, Warner Bros., Middle-earth Enterprises, Ayn or the Winlator project.

Build $build, made from [this source](https://github.com/$repo/tree/$commit). [See its checks]($run).
