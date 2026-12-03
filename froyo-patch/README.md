# Froyo Launcher (2.2-only) APK patch

`base.apk` is the 2.2-only Froyo Launcher build (unsigned). Pushing to this branch runs
`.github/workflows/froyo-patch.yml`, which compiles `GBSystemBridge.java` (window.GBSys: real RAM and running
services), applies `patch.py` (registers GBSys, turns off the two native access AlertDialogs so the 2.2 theme's own
dialogs are the only ones, adds KILL_BACKGROUND_PROCESSES and PACKAGE_USAGE_STATS) and commits
`patched-unsigned.apk` here. It is signed afterwards with the same key as the earlier Froyo Launcher builds.
