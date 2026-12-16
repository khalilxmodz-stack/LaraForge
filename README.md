# LaraForge

LaraForge is an Android C/C++ learning workspace built around the original OpenLara engine.

## Version 0.5.0

- OpenLara source is pinned as a Git submodule.
- CMake + Android NDK builds native `libgame.so` for `arm64-v8a` and `armeabi-v7a`.
- The APK packages the OpenLara C/C++ source files from `OpenLara/src` as editable starter files.
- On first launch, the source tree is extracted to app-private `files/OpenLaraSource`. Edits persist across launches.
- The editor has a recursive source explorer, compact toolbar controls, syntax highlighting, and multi-file tabs with close buttons.
- **OPEN** lets you pick an external C/C++/shader file and opens a writable copy in the workspace; files inside the source tree can still be opened directly.
- **DATA** imports Tomb Raider 1 PC `.PHD` levels from an extracted folder or ZIP archive, including the `Tomb-Raider-1` folder from the linked map/levels repository. The importer preserves the original filenames and creates the exact OpenLara aliases (`GYM`, `LEVEL1`, `LEVEL2`, `LEVEL3A`…`LEVEL10C`).
- **RUN** launches the native engine in an in-app OpenGL ES 3.0 surface. When a data set has a valid `GYM.PHD` but no `TITLE.PHD`, the Android bootstrap starts directly in the training level instead of exiting while trying to open the missing title level.
- No Termux dependency.

## Build

Requirements: JDK 17, Android SDK Platform 35, Android NDK 27.2.12479018, CMake 3.22.1, Gradle 8.7.

```sh
gradle --no-daemon assembleDebug
```

Gradle packages source files from the pinned OpenLara submodule into the APK and compiles the native engine. APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Importing game data

Use **DATA → Choose folder** and select the extracted `Tomb-Raider-1` directory, or choose the downloaded ZIP from [andrewsyc's Tomb Raider levels repository](https://github.com/andrewsyc/Tomb-Raider-1-2-3-4-5-Map-viewer-and-levels). LaraForge copies PC `.PHD` level files into its app-specific `OpenLara/DATA` directory. It preserves every original filename and creates aliases matching the engine's real level table: `00-Laras-Home.PHD` becomes `GYM.PHD`, `01-Caves.PHD` becomes `LEVEL1.PHD`, `02-City-of-Vilcabamba.PHD` becomes `LEVEL2.PHD`, and subsequent levels map to names such as `LEVEL3A.PHD`, `LEVEL3B.PHD`, `LEVEL7A.PHD`, `LEVEL8A.PHD`, and `LEVEL10C.PHD`. Unfinished Business levels are mapped separately to `EGYPT.PHD`, `CAT.PHD`, `END.PHD`, and `END2.PHD`.

The linked repository contains extracted level data and is not a complete retail game installation; LaraForge does not bundle or download those copyrighted assets. Import only files you are legally entitled to use. For a complete first run, a compatible original Tomb Raider 1 PC/DOS data set is preferable. Do not use Tomb Raider I–III Remastered data; it is not the original data layout expected by this engine path.

OpenLara recognizes original PS1 data such as `PSXDATA/GYM.PSX` too, but the simplest first test is the original PC/DOS TR1 `.PHD` files. OpenLara normally starts from `TITLE.PHD`; LaraForge's Android bootstrap falls back to `GYM.PHD` when a compatible title file is not part of the selected level set. See https://docs.libretro.com/library/openlara/ for supported extensions and folder layout.

## Important source-editing behavior

The editor opens a writable copy of the OpenLara source tree extracted from the APK. C, C++, header, inline, Objective-C, and shader source files are supported in tabs, up to 8 MB per file. Saving edits changes that local source copy, not the pinned Git submodule used by CI. The native library inside an installed APK is already compiled; changing a C++ file in the editor does not hot-recompile or patch `libgame.so`. To run modified engine code, merge the edited source file back into the repository and rebuild the APK with Android NDK. On-device NDK compilation is not implemented.

## Licensing

OpenLara source and its upstream BSD 2-Clause license are retained. LaraForge does not distribute copyrighted Tomb Raider level, audio, or video data. Import data only from a copy you are legally entitled to use.
