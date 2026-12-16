# LaraForge

LaraForge is an Android-based C/C++ learning and development environment built around OpenLara.

## Current status — 0.1.0 foundation

The first Android app foundation includes:
- Dark, compact editor layout with file explorer and output panel.
- Private on-device workspace with a sample `main.cpp`.
- Open and edit text/source files.
- Create, save, rename, and delete workspace files.
- GitHub Actions workflow to build and publish a debug APK artifact.

## Important current limitation

The Build and Run controls are explicit placeholders: this first version does **not** yet compile or launch OpenLara. Next milestones are an on-device Clang/NDK toolchain, C/C++ project configuration, OpenLara source/assets import, native library build, and runtime launch.

## Build

Requires JDK 17 and Android SDK Platform 35:

```sh
gradle --no-daemon assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Workspace

Editable files are currently stored in the app's private workspace. User-selected external project folders and OpenLara import are planned for a later milestone.

OpenLara is a separate upstream project and retains its own license and asset requirements.
