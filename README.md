# LaraForge

LaraForge is an Android C/C++ learning workspace built around the original OpenLara engine.

## Version 0.4.0

- OpenLara source is pinned as a Git submodule.
- CMake + Android NDK builds native `libgame.so` for `arm64-v8a` and `armeabi-v7a`.
- The APK packages the OpenLara C/C++ source files from `OpenLara/src` as editable starter files.
- On first launch, the source tree is extracted to app-private `files/OpenLaraSource`. Edits persist across launches.
- The editor has a recursive source explorer, compact toolbar controls, syntax highlighting, and multi-file tabs with close buttons.
- The **DATA** button imports game data through Android's folder picker.
- **RUN** launches the native engine in an in-app OpenGL ES 3.0 surface.
- No Termux dependency.

## Build

Requirements: JDK 17, Android SDK Platform 35, Android NDK 27.2.12479018, CMake 3.22.1, Gradle 8.7.

```sh
gradle --no-daemon assembleDebug
```

Gradle packages source files from the pinned OpenLara submodule into the APK and compiles the native engine. APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Importing game data

Use **DATA** in LaraForge and select the folder containing the original Tomb Raider 1 PC `DATA` folder (or select the `DATA` folder itself). LaraForge copies the files into its app-specific OpenLara content directory.

For the first test, use the original 1996 PC/DOS Tomb Raider 1 data from a copy you own. The key level file is `DATA/GYM.PHD` (or `GYM.PHD` if you selected the DATA folder itself). Do not use Tomb Raider I–III Remastered data; it is not the original data layout expected by this engine path.

OpenLara recognizes original PS1 data such as `PSXDATA/GYM.PSX` too, but the simplest first test is the original PC/DOS TR1 `.PHD` files. See https://docs.libretro.com/library/openlara/ for supported extensions and folder layout.

## Important source-editing behavior

The editor opens a writable copy of the OpenLara source tree extracted from the APK. Saving edits changes that local source copy, not the pinned Git submodule used by CI. The native library inside an installed APK is already compiled; changing a C++ file in the editor does not hot-recompile or patch `libgame.so`. To run modified engine code, merge the edited source file back into the repository and rebuild the APK with Android NDK. On-device NDK compilation is not implemented.

## Licensing

OpenLara source and its upstream BSD 2-Clause license are retained. LaraForge does not distribute copyrighted Tomb Raider level, audio, or video data. Import data only from a copy you are legally entitled to use.
