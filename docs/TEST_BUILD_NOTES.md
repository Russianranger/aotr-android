<!--
The text on the Releases page for the next test build.
Update "What's new" before publishing. tools/publish_test_build.py fills in the names that start with a dollar sign.
-->
**[Download $file]($url)** ($size)

An early test version of an unofficial Android launcher for [Age of the Ring](https://ageofthering.net). It contains no game files.

**The mod installs, updates and runs with it on an Ayn Thor.** In the first match we have a log of, it ran at 30 FPS for most of the time, with short stops in between. That is as fast as the game goes. Everything else is covered by automated checks on Android 13, which use a small stand-in for the game and its installer.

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

**A switch for the BFME2 Accelerator.** This is [an add-on by Ohad Baehr](https://github.com/OhadBaehr/bfme2-accelerator) that lets the game use more than one processor core. In our test battle on other Arm machines, drawing took 70% less of the game's time, and getting a new texture ready 97% less. **Nobody has tried it with the real game on a device yet**, so it is off at first. You find it near the end of the launcher's list.

To see what it does on your device:

1. Save in the middle of a big battle.
2. Load that save, play for a few minutes, and leave the game.
3. Turn on **BFME2 Accelerator**, and do the same again.
4. Press **Export logs**, and send the file along. It has the speed of every second of both games.

A later game with it can be smoother than the first one, because it keeps textures that it has made ready. Turn it off again if the game crashes or something looks wrong, and please tell us. Leave it off when you play with others. More cores at work can also mean a warmer device.

**Since test build 83: one cause of freezes is gone.** Box64, which translates the game for your device's processor, sometimes gave the same memory to two parts of a program at once. In our test on other Arm machines, that froze about one in ten starts. With the fix, all 144 worked. We don't know whether it ever happened with the real game on a device. If yours has frozen before, please tell us whether it still does.

**Since test build 81: two changes for when a lot is on the screen.** We measured them with test programs. Nobody has told us yet what they do for the real game on a device.

- **Grass, and crowds of units such as spiders.** The part that draws the picture, DXVK, has a setting for exactly this game. On PCs without it, [this mod fell to 5 FPS](https://github.com/doitsujin/dxvk/issues/3950) with 30 spiders on the screen. DXVK only knows the folder of the original game, though, so the mod never got the setting. Now it does.
- **Shorter stops when something new shows up.** The app has its own version of Box64. It turns fractions into whole numbers faster, and this game does that all the time. Getting a new texture ready takes 38% less time in our test, and calculations like those for units 23% less.

**The log now has the speed of every second**, with what the processor, the graphics chip and the storage were doing. If a battle or a stop bothers you, leave the game after it, press **Export logs**, and send the file along. Nothing is sent anywhere by itself, and serial numbers are left out. The file can hold names of files and folders, so look through it before you post it in public.

**To help us find out what slows the game down**, turn on **Measure the next game** before a big battle. It is the last switch in the list. The log then also shows which parts of the game keep the processor busy. This makes the game a little slower, so the switch turns itself off afterwards.

**The launcher says so if your device holds its processor back.** On an Ayn device, swipe down from the top and try the performance mode **High Performance**, with the fan on **Smart** or **Sport**.

**If the game doesn't start any more, or something looks wrong,** go back to the Box64 from before: open **Winlator settings**, then Settings, and choose Box64 version 0.4.4 instead of 0.4.4-aotr. And please tell us.

**Version 10.1 of the mod:** download the ZIP from [ageofthering.net](https://ageofthering.net) and choose **Import a ZIP**. It gets a folder of its own, and the launcher switches to it. Your saves and settings stay. You need about 70 GB while it installs: 20.5 for the ZIP, the same again for what is in it, and 28 for the game. After that, **Update the game** brings the newest version. The download is small, but checking all files afterwards took 12 minutes on a Thor.

**To go on with a campaign from version 9**, open **Update the game** once before you play. Version 10 has one more mission, so the mod's launcher converts your saves, and asks you three questions about your story. After that, don't go on with them in version 9.

**You can't update version 9.2.0 with its own launcher any more.** The mod's server has changed, and that launcher crashes when it gets an answer. Import the ZIP of version 10.1 instead.

**Don't install this while the game is updating or installing.** That would stop it.

## Good to know

- When you report a problem, please press **Export logs** and send that file along.
- Expect less than 30 FPS in dense battles.
- Only install test builds from this page. They are signed with a public key, so anyone could make an app that installs over this one.
- [What to write down after a test](https://github.com/$repo/blob/main/docs/DEVICE_TESTS.md)
- [What's inside the app, and under which licenses](https://github.com/$repo/blob/$commit/THIRD_PARTY.md)

It is a fan project. It is not affiliated with or endorsed by the Age of the Ring team, Electronic Arts, Warner Bros., Middle-earth Enterprises, Ayn or the Winlator project.

Build $build, made from [this source](https://github.com/$repo/tree/$commit). [See its checks]($run).
