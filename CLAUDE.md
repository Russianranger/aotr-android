# Working in this repository

An Android launcher for the Age of the Ring mod, built from Winlator. Read `docs/HANDOFF.md` first: it has the current state, the decisions and the next steps.

- **This repository is public.** Never commit game files, CD keys, registry exports, device logs with personal details, or signing secrets.
- **Push to `main`.** The owner approved this. Keep commits small, and keep imported Winlator changes apart from our own code.
- **Our code** goes in `com.aotr.launcher`. Change `com.winlator` only where a hook is needed.
- **Say what is tested.** Nothing here can be run without a device, so mark anything that has only been compiled.
- **Before you finish:** update `docs/HANDOFF.md`, and add any device results to `docs/DEVICE_TESTS.md`.
