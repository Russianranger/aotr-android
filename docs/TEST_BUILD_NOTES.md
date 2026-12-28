<!--
The text on the Releases page for the next test build.
Update "What's new" before publishing. tools/publish_test_build.py fills in the names that start with a dollar sign.
-->
**[Download $file]($url)** ($size)

An early test version of an unofficial Android launcher for [Age of the Ring](https://ageofthering.net). It contains no game files.

**We don't know yet how the real game runs in it.** The app is only covered by automated checks on Android 13, which use a small stand-in for the game and its installer.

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

**Installing takes minutes instead of hours.** The launcher now unpacks the mod's installer itself. Before, the installer ran in Windows, and on an Ayn Thor it was only two thirds done after five hours. On our test machine, unpacking as many files as the mod has took about two minutes. The real files are much larger, so it will take longer than that. We haven't timed it on a Thor yet.

- **If an older test build is still installing, just install this one over it.** That stops the old installation. Then open the app and choose **Install again**, or **Find my copy of the game** if it doesn't ask. The launcher deletes the unfinished files first
- You can use other apps in the meantime. A notification shows how far it is
- Every file is checked. If a part of the installer is damaged, the launcher says so
- If the launcher can't unpack the installer, it can still run in Windows, like before

**Windows finds files much faster.** That was what made the installer so slow. It may also shorten the game's loading times, but we could only measure it with a test program.

## Good to know

- `Documents/AotR Android/install-log.txt` says how the installation went and how long it took. Please send it along when you report a problem.
- Expect less than 30 FPS in dense battles.
- Only install test builds from this page. They are signed with a public key, so anyone could make an app that installs over this one.
- [What to write down after a test](https://github.com/$repo/blob/main/docs/DEVICE_TESTS.md)
- [What's inside the app, and under which licenses](https://github.com/$repo/blob/$commit/THIRD_PARTY.md)

It is a fan project. It is not affiliated with or endorsed by the Age of the Ring team, Electronic Arts, Warner Bros., Middle-earth Enterprises, Ayn or the Winlator project.

Build $build, made from [this source](https://github.com/$repo/tree/$commit). [See its checks]($run).
