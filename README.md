<img src="docs/icon.png" width="128" alt="Hide App Content icon">

# Hide App Content

An LSPosed module for the Motorola launcher that adds a **Hide content** option
to each app's menu in Overview (the recent apps screen), like the one on
OnePlus phones.

- **Hide content.** Open an app's menu in Overview (the arrow next to its icon)
  and tap **Hide content**. Its card then shows an eye-off icon and
  "App content hidden" instead of the app's screen. The menu item changes to
  **Show content**, which turns it back.
- **The app you just left is hidden too.** Overview normally shows that app
  live (the live tile) instead of a screenshot. A hidden app's live tile shows
  the same placeholder once Overview has opened. You still see the app while
  you swipe up.
- **No screenshot leaks.** Overview's Screenshot option shows the same "not
  allowed" message it shows for secure apps, and choosing split screen for a
  hidden app animates only its icon.
- **Saved per app and user.** The setting survives reboots. A cloned app in a
  second user is hidden or shown separately.

The placeholder follows the system light or dark theme. Hidden apps still open
normally when you tap their card.

## Install

1. Install `HideAppContent-<version>.apk`.
2. In LSPosed, enable **Hide App Content**. Its scope is the Moto launcher
   (`com.motorola.launcher3`) and is set automatically.
3. Restart the launcher (force stop it in Settings → Apps) or reboot.

Needs LSPosed with the modern Xposed API (libxposed API 102 or later).
Tested on a Motorola Razr Fold 2026 running Android 16. It hooks Moto's
Launcher3 QuickStep, so other recent Motorola phones may work, but haven't been
tested. Launchers from other manufacturers are not supported.

## How it works

Everything happens inside the launcher, which draws Overview.

- `TaskOverlayFactory.getEnabledShortcuts` builds each app's Overview menu. The
  hook appends one extra entry, created as an instance of the launcher's own
  `PinSystemShortcut` and remembered by identity. Hooks on
  `SystemShortcut.setIconAndLabelFor` and `createAccessibilityAction` give it
  the Hide/Show label and icon, and a hook on its `onClick` flips the setting
  and redraws the cards. The entry doesn't end the live tile, so Overview stays
  open.
- `TaskThumbnailView.drawOnCanvas` draws each card. For a hidden app it draws
  the placeholder instead. For the live tile the launcher normally clears a hole
  so the running app's window shows through. The placeholder is drawn in its
  place, so the window stays covered.
- `TaskThumbnailView.isRealSnapshot` returns false for hidden apps, which makes
  Overview's Screenshot option refuse, as it does for secure apps.
  `TaskThumbnailView.getThumbnail` returns no bitmap, so the split-screen
  animation shows only the app icon.

The hidden list is a string set of `package:userId` entries in the launcher's
device-protected preferences (`com.trydent.hidecontent.xml`).

## Uninstall

Disable the module in LSPosed (or uninstall the app) and restart the launcher.
The saved list stays in the launcher's data until the launcher's storage is
cleared, so re-enabling the module brings the same apps back as hidden.

## Build

No Gradle. You need JDK 17+, `aapt2`, `d8`, `zipalign` and `apksigner`, plus a
platform `android.jar` (API 34+):

```sh
./build.sh
```

`ANDROID_JAR`, `AAPT_JAR`, `D8_JAR` and `KEYSTORE` override the defaults (see
the top of `build.sh`). The output is `build/HideAppContent.apk`.

The libxposed API sources under `app/libxposed-api` are compile-only. LSPosed
provides them at runtime.

## License

Copyright (C) 2026 Henry Tryban

Hide App Content is free software: you can redistribute it and/or modify it under the terms of the
[GNU General Public License, version 3](LICENSE). Anyone who shares this module or a version of it
must share its full source under the same license. Versions before this license change (commit
`a5e9c70` and earlier) were released under the MIT License.

`app/libxposed-api` is from [libxposed](https://github.com/libxposed/api), under the Apache
License 2.0. It keeps its own license file. The eye icons are Google's Material Icons *visibility*
and *visibility_off*, under the Apache License 2.0.

### Name and icon

The license covers the code, not the Hide App Content name, its icon or its application ID. Use them
only to refer to this module or in unmodified builds of it. If you publish a modified version, give
it a different name, icon and application ID so it isn't mistaken for this one.
