# LaraForge

LaraForge is an Android C/C++ learning workspace built around the original OpenLara engine.

## Version 0.8.0

- OpenLara source is pinned as a Git submodule.
- CMake + Android NDK builds native `libgame.so` for `arm64-v8a` and `armeabi-v7a`. The same CI run publishes a separate `LaraForge-native-libraries` artifact for in-app native updates.
- The APK packages the OpenLara engine source from `OpenLara/src`, including C/C++, headers, assembly, shaders, and native build files, as editable assets.
- On launch, the packaged source is installed into app-private `files/OpenLaraSource`. The installer distinguishes files from folders correctly, repairs the earlier empty-folder extraction bug, and moves those legacy placeholders to a hidden backup folder rather than losing them.
- The editor starts with a full-width code pane and a **FILES** button. The source explorer navigates one folder at a time; tapping a source file opens its actual contents in the editor. The app reports the installed source-file count and size.
- **OPEN** imports an external C/C++/shader file as a writable workspace copy. **EXPORT** creates a ZIP of the editable source tree. Saved C/C++ edits, renames, and deletions are recorded for native compilation.
- **GITHUB** securely saves a fine-grained GitHub token using Android Keystore. **APPLY** uploads the changed C/C++ source overlay to `runtime_overrides/` on `main`, waits for the Android CI workflow, downloads the rebuilt native libraries, and installs the matching `libgame.so` into app-private storage.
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

## Native C/C++ build and apply

The app does not run the Linux-hosted Android NDK compiler on the phone. Instead, **APPLY** uses GitHub Actions as the build runner and the repository's pinned Android NDK/CMake toolchain. Only the saved C/C++ and header files in the change list are uploaded, as `runtime_overrides/source-overrides.zip`, together with a deletion manifest. The workflow overlays those files onto the pinned OpenLara submodule before Gradle/CMake compiles `libgame.so` for both supported Android ABIs.

### One-time GitHub connection

1. Create a GitHub fine-grained personal access token for only `khalilxmodz-stack/LaraForge`.
2. Grant **Contents: Read and write** and **Actions: Read**. The repository must have GitHub Actions enabled and allow pushes to `main`.
3. In LaraForge, open **GITHUB**, paste the token, and choose **Verify and save**. The token is encrypted with Android Keystore and stored in this app's private preferences.
4. Save your C/C++ edits, then press **APPLY** and confirm **Build native engine**.

LaraForge commits the source overlay to `main`, waits for that exact commit's Android CI run, and downloads the `LaraForge-native-libraries` artifact when the NDK build passes. The matching `libgame.so` is installed at `files/NativeBuild/<abi>/libgame_custom.so`. The original APK and game-data folder are not replaced.

**Restart requirement:** Android cannot replace a native library already loaded into the current process. After APPLY reports success, fully close LaraForge and open it again. The next `RUN` loads the downloaded native library instead of the packaged default library. If the native build fails, the previous installed game library remains available.

The current Android target compiles the OpenLara Android entry point and the upstream Android native dependencies; most game logic is included through the engine headers. Editing unrelated platform-specific `.cpp` files that are not part of the Android target will not add those files to the Android link automatically. Shader, Java, XML, and other non-C/C++ edits are not part of this native library update path. The **EXPORT** ZIP remains available for moving the source workspace outside the app.

### Token permissions and privacy

The token is sent only to `api.github.com` for repository commits, workflow status, and artifact downloads. It is not written to the source ZIP or committed repository. The Android app stores the encrypted token locally; revoke it from GitHub settings when no longer needed.

## Licensing

OpenLara source and its upstream BSD 2-Clause license are retained. LaraForge does not distribute copyrighted Tomb Raider level, audio, or video data. Import data only from a copy you are legally entitled to use.
