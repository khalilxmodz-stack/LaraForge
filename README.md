# LaraForge

LaraForge is an Android C/C++ learning workspace built around the original OpenLara engine.

## Version 0.7.0

- OpenLara source is pinned as a Git submodule.
- CMake + Android NDK builds native `libgame.so` for `arm64-v8a` and `armeabi-v7a`.
- The APK packages the OpenLara engine source from `OpenLara/src`, including C/C++, headers, assembly, shaders, and native build files, as editable assets.
- On launch, the packaged source is installed into app-private `files/OpenLaraSource`. The installer distinguishes files from folders correctly, repairs the earlier empty-folder extraction bug, and moves those legacy placeholders to a hidden backup folder rather than losing them.
- The editor starts with a full-width code pane and a **FILES** button. The source explorer navigates one folder at a time; tapping a source file opens its actual contents in the editor. The app reports the installed source-file count and size.
- **OPEN** imports an external C/C++/shader file as a writable workspace copy. **EXPORT** creates a ZIP of the editable source tree. Saved edits, renames, and deletions are recorded in the **BUILD & APPLY** change list.
- **DATA** imports Tomb Raider 1 PC `.PHD` levels from an extracted folder or ZIP archive, including the `Tomb-Raider-1` folder from the linked map/levels repository. The importer preserves the original filenames and creates the exact OpenLara aliases (`GYM`, `LEVEL1`, `LEVEL2`, `LEVEL3A`…`LEVEL10C`).
- **RUN** launches the native engine in an in-app OpenGL ES 3.0 surface. The game screen has **LEVELS** to switch between imported stages and **EDITOR** to return to the open editor session. When `TITLE.PHD` is absent, the Android bootstrap can start directly in `GYM.PHD`.
- No Termux dependency.

## Build

Requirements: JDK 17, Android SDK Platform 35, Android NDK 27.2.12479018, CMake 3.22.1, Gradle 8.7.

```sh
gradle --no-daemon assembleDebug
```

Gradle packages source files from the pinned OpenLara submodule into the APK and compiles the native engine. APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Importing game data

Use **DATA → Choose folder** and select the extracted `Tomb-Raider-1` directory, or choose the downloaded ZIP from [andrewsyc's Tomb Raider levels repository](https://github.com/andrewsyc/Tomb-Raider-1-2-3-4-5-Map-viewer-and-levels). LaraForge remembers the SAF folder/ZIP URI when the Android document provider grants persistent access. Re-import it later from **DATA → Re-import remembered location**; forgetting the bookmark does not delete the copied game files. LaraForge copies PC `.PHD` level files into its app-specific `OpenLara/DATA` directory. It preserves every original filename and creates aliases matching the engine's real level table: `00-Laras-Home.PHD` becomes `GYM.PHD`, `01-Caves.PHD` becomes `LEVEL1.PHD`, `02-City-of-Vilcabamba.PHD` becomes `LEVEL2.PHD`, and subsequent levels map to names such as `LEVEL3A.PHD`, `LEVEL3B.PHD`, `LEVEL7A.PHD`, `LEVEL8A.PHD`, and `LEVEL10C.PHD`. Unfinished Business levels are mapped separately to `EGYPT.PHD`, `CAT.PHD`, `END.PHD`, and `END2.PHD`.

The linked repository contains extracted level data and is not a complete retail game installation; LaraForge does not bundle or download those copyrighted assets. Import only files you are legally entitled to use. For a complete first run, a compatible original Tomb Raider 1 PC/DOS data set is preferable. Do not use Tomb Raider I–III Remastered data; it is not the original data layout expected by this engine path.

OpenLara recognizes original PS1 data such as `PSXDATA/GYM.PSX` too, but the simplest first test is the original PC/DOS TR1 `.PHD` files. OpenLara normally starts from `TITLE.PHD`; LaraForge's Android bootstrap falls back to `GYM.PHD` when a compatible title file is not part of the selected level set. See https://docs.libretro.com/library/openlara/ for supported extensions and folder layout.

## Important source-editing behavior

The editor opens a writable copy of the OpenLara source tree extracted from the APK. C, C++, header, inline, Objective-C, and shader source files are supported in tabs, up to 8 MB per file. **SAVE** preserves edits in the app's private source workspace; **EXPORT** packages that workspace as a ZIP. Saving C/C++ text updates the editable workspace and records the changed source paths, but does not hot-recompile the native `libgame.so` already loaded by the game. The next stage for applying arbitrary C/C++ edits is a native rebuild pipeline that compiles this saved workspace with the Android NDK and installs the rebuilt APK. The current Android app does not yet contain an on-device C++ compiler; **BUILD & APPLY** shows the pending changes and exports the source workspace for that native build.

## Licensing

OpenLara source and its upstream BSD 2-Clause license are retained. LaraForge does not distribute copyrighted Tomb Raider level, audio, or video data. Import data only from a copy you are legally entitled to use.
