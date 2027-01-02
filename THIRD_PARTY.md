# Parts by others

The app is built from [Winlator 11.3](https://github.com/brunodev85/winlator) and contains the parts below. The Windows and Linux ones come ready-made from [Winlator's repository](https://github.com/brunodev85/winlator-app): `tools/prepare_engine.py` fetches them at a fixed version and only changes the app's folder name inside them. The exceptions are a second copy of Box64 and the BFME2 Accelerator, which we build ourselves.

The app's own source, including everything taken from Winlator, is in this repository under [LGPL-2.1](LICENSE).

| Part | What it does | License |
| --- | --- | --- |
| [Winlator 11.3](https://github.com/brunodev85/winlator), with [Vortek](https://github.com/brunodev85/vortek) and [Gladio](https://github.com/brunodev85/gladio) | The app this one is built from, and two of its graphics drivers | LGPL-2.1 |
| [Wine 10.10](https://www.winehq.org), built by Winlator | Runs Windows programs | LGPL-2.1 or later |
| [Box64 0.4.4](https://github.com/ptitSeb/box64) | Translates PC code for Arm processors. The app has Winlator's build of it and [our own](tools/build_box64.sh), with [two changes](tools/box64) from newer versions | MIT |
| [Mesa](https://www.mesa3d.org): Turnip 26.2.0, Zink 22.2.5, VirGL 23.1.9 | Graphics drivers | MIT |
| [DXVK](https://github.com/doitsujin/dxvk) 1.10.3 and 2.4.1, [D8VK 1.0](https://github.com/AlpyneDreams/d8vk), [D7VK 2.5](https://github.com/WinterSnowfall/d7vk) | Direct3D up to version 11 | zlib |
| [VKD3D-Proton 2.14.1](https://github.com/HansKristian-Work/vkd3d-proton) | Direct3D 12 | LGPL-2.1 |
| [cnc-ddraw 7.1](https://github.com/FunkyFr3sh/cnc-ddraw) | DirectDraw | MIT |
| [GNU C Library 2.39](https://www.gnu.org/software/libc/), with [patches from Termux Pacman](https://github.com/termux-pacman/glibc-packages) | The base of the small Linux system under Wine | LGPL-2.1 or later |
| GStreamer, FFmpeg, PulseAudio, FluidSynth, GLib, GnuTLS, FreeType, X11 and other libraries | Sound, video, text and windows | Each under its own open license, mostly LGPL or MIT |
| [7-Zip](https://www.7-zip.org) | Opens archives inside Windows | LGPL-2.1 or later, with a restriction on the unRAR code |
| LZMA decoder from [7-Zip 26.06](https://github.com/ip7z/7zip), in `app/src/main/cpp/aotr/lzma` | Unpacks the mod's installer | Public domain |
| [BFME2 Accelerator 2.0](https://github.com/OhadBaehr/bfme2-accelerator) by Ohad Baehr, with [rpmalloc](https://github.com/mjansson/rpmalloc) in it | An add-on for the game, which the player can turn on. [Our own build](tools/build_accelerator.sh), with [a change for Arm processors](tools/accelerator/arm.patch) | MIT. rpmalloc is in the public domain |
| SONiVOX sound font | Plays MIDI music | Apache-2.0 |
| AndroidX, Material Components, Apache Commons Compress | Android screens and ZIP support | Apache-2.0 |
| [zstd-jni](https://github.com/luben/zstd-jni), [XZ for Java](https://tukaani.org/xz/java.html) | Unpacking | BSD-2-Clause, 0BSD |

The code that reads the mod's installer is our own. It follows the definitions in the source of [Inno Setup](https://github.com/jrsoftware/issrc), the program that made the installer, but contains none of it.

We found no public copy of the changes Winlator made to Wine.

## Microsoft's files

Winlator also includes files that belong to Microsoft, and so does this app. They aren't open source, and our license doesn't cover them.

| Files | Archive in `app/engine/assets` |
| --- | --- |
| DirectX helpers: `d3dx9` to `d3dx11`, `d3dcompiler`, `d3dcsx` | `wincomponents/direct3d.tzst` |
| Sound, music, video and network play: XAudio, DirectSound, DirectMusic, DirectShow, DirectPlay, Windows Media decoders | Other archives in `wincomponents` |
| Visual C++ 2005 and 2010 runtimes, and `mfc42.dll` | `wincomponents/vcrun*.tzst`, `rootfs_patches.tzst` |
| Fonts such as Arial, Times New Roman and Verdana | `rootfs_patches.tzst` |

We haven't checked whether Microsoft's terms allow a public app to include them this way. That has to be settled before a full release. Test builds contain the same files as Winlator's own public downloads.

## Not included

There are no files from Age of the Ring or from Electronic Arts' games in this repository or in the app.
