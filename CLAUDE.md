# Working in this repository

An Android launcher for the Age of the Ring mod, built from Winlator. Read `docs/HANDOFF.md` first: it has the current state, the decisions and the next steps. `docs/DEVELOPMENT.md` explains how the app works and how to test it.

- **This repository is public.** Never commit game files, CD keys, registry exports, device logs with personal details, or signing secrets.
- **Push to `main`.** The owner approved this. Keep commits small, and keep imported Winlator changes apart from our own code.
- **Test builds may go on the Releases page, as pre-releases.** The owner approved this on 27 December 2026. `docs/DEVELOPMENT.md` explains how.
- **Ask the owner before** publishing a full release, or posting anywhere else, such as Winlator's issue tracker.
- **Our code** goes in `com.aotr.launcher`. Change `com.winlator` only where a hook is needed, mark the change with `AotR`, and list it in `docs/DEVELOPMENT.md`.
- **Check your work.** Every push builds the app and tries it on Android 13. Read the notes on the run: a failed try-out doesn't fail the build. When you add a feature, add a check for it to `tools/try_launcher.py`.
- **Say what is proven.** The try-out uses a stand-in for the game. Only a real device can tell us about the real game, its graphics and its frame rate.
- **Before you finish:** update `docs/HANDOFF.md`, and add any device results to `docs/DEVICE_TESTS.md`.
