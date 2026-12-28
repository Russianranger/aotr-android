<!--
The text on the Releases page for the next test build.
Update "What's new" before publishing. tools/publish_test_build.py fills in the names that start with a dollar sign.
-->
**[Download $file]($url)** ($size)

An early test version of an unofficial Android launcher for [Age of the Ring](https://ageofthering.net). It contains no game files.

**We don't know yet how the real game runs in it.** The mod's own installer runs in it on an Ayn Thor. Everything else is only covered by automated checks on Android 13, which use a small stand-in for the game.

## Installing

You need Android 8 or newer on a 64-bit Arm processor, and your own copy of the mod.

1. Copy one of these to the device or its SD card:
   - the mod's Windows installer, with all the `.bin` files that come with it, or the ZIP that holds them
   - a folder where the mod is already installed, the one that holds `aotr`, `bfme2` and `rotwk`
2. Open this page in the device's browser and tap the download above. Keep the file if the browser warns that this type can be harmful: it says so for every app.
3. Open the file. The first time, Android asks you to allow installs from your browser.
4. Android may warn that the app was made for an older version. That is on purpose, because newer versions don't let an app run Windows programs this way. Look for **More details**, then **Install anyway**.
5. Open **AotR Android** and choose **Find my copy of the game**. If it finds the installer, it offers to run it. Expect that to take longer than the 20 minutes it needs on a PC, and keep the app on the screen: the installation pauses when you switch away.
6. Press **Play**.

A newer test build installs over an older one and keeps your saves. **Uninstalling the app deletes them.**

## What's new

**You can update the game from the launcher.** **Update the game** opens the mod's own launcher, which finds and downloads new versions. We could only try it with a stand-in, so please tell us whether the real one opens and updates.

**Since build 48, no more black screen at the start.** Now and then, the game or the installer never showed anything. Windows programs got only half of a list of keys, which could crash them as they opened their first window. [More about it](https://github.com/$repo/blob/main/docs/DEVELOPMENT.md#starts-that-failed)

**Since build 47, the launcher can run the mod's own Windows installer.** Put it anywhere on the device or its SD card, and choose **Find my copy of the game**.

- It checks that no part of the installer is missing or cut short before it starts
- You choose where the game goes. It needs more space than the installer: plan for twice as much
- If the installation gets interrupted, the launcher offers to start it again
- It also takes the installer in a ZIP, which is how the mod team offers it. The launcher unpacks it first

## Good to know

- If the installer shows a question or an error, answer it with the left stick and A.
- If something goes wrong while installing, `Documents/AotR Android/install-log.txt` says what the installer did.
- Expect less than 30 FPS in dense battles.
- Only install test builds from this page. They are signed with a public key, so anyone could make an app that installs over this one.
- [What to write down after a test](https://github.com/$repo/blob/main/docs/DEVICE_TESTS.md)
- [What's inside the app, and under which licenses](https://github.com/$repo/blob/$commit/THIRD_PARTY.md)

It is a fan project. It is not affiliated with or endorsed by the Age of the Ring team, Electronic Arts, Warner Bros., Middle-earth Enterprises, Ayn or the Winlator project.

Build $build, made from [this source](https://github.com/$repo/tree/$commit). [See its checks]($run).
