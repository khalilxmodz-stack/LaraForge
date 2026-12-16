# LaraForge

LaraForge is an Android C/C++ workspace built around the OpenLara engine.

<p align="center">
  <img src="laraforge-icon.png" alt="LaraForge application icon" width="150">
</p>

## In-game preview

![LaraForge running OpenLara — Tomb Raider 1](preview.png)

## Version 0.10.0 — resilient editor and local engine recovery

- The APK packages the OpenLara engine source from the pinned `OpenLara/src` submodule as editable assets.
- Source files are copied to app-private storage at `files/OpenLaraSource`.
- **FILES** browses the installed engine source. Tapping a C/C++ file opens its real contents in the editor.
- **OPEN** imports an external source file as a writable workspace copy. **EXPORT** creates a ZIP of the editable source tree.
- **TOOLCHAIN** imports Android-native Clang/LLD and an NDK-compatible sysroot from a local ZIP.
- **BUILD** compiles the OpenLara Android entry point and its C/C++ support files on the phone, links `libgame.so`, verifies the ELF architecture and installs it locally.
- **RUN** detects saved C/C++ source changes and offers **BUILD & RUN** using the local compiler. With no pending source changes, it launches the currently installed engine.
- The editor/build/run workflow has no GitHub token, cloud compiler, Termux runtime dependency or app internet permission.
- **DATA** imports Tomb Raider 1 PC `.PHD` levels from an extracted folder or ZIP archive.
- Deleted and renamed bundled source files are recorded in a persistent workspace tombstone manifest, so app recreation cannot restore them over the user's changes.
- Empty user source files are preserved. Source writes use same-directory atomic rename, and the editor autosaves on pause and after short idle periods with an unsaved-exit warning.
- Source extraction, external-source import, game DATA import and workspace ZIP export run on a background I/O worker.
- Local BUILD is guarded against concurrent runs. A native custom-engine session is crash-guarded, and **ORIGINAL** disables the custom override and selects the packaged engine.

## Offline setup

Import the compiler once from a ZIP stored on the phone. LaraForge does not download compiler tools, source files, libraries or game data. After importing the toolchain and game data, editing, building and running work offline.

The toolchain ZIP contains `toolchain.properties` and a `usr/` prefix with:

- `usr/bin/clang`, `clang++`, `ld.lld`, `llvm-ar`, `llvm-ranlib`, `cmake` and `ninja`.
- `usr/include/` headers, including the EGL, GLES2, GLES3 and KHR headers supplied by Termux `mesa-dev`.
- `usr/lib/clang/<version>/include/` Clang resource headers.
- `usr/lib/` Android system-library stubs and `libc++_shared.so`.

The compiler executables must match the architecture of the running LaraForge process. The sysroot must provide the Android GLESv3, OpenSLES, log and android libraries.

### Prepare the ZIP in Termux

Termux is only a one-time packaging helper; LaraForge does not depend on it after import. On the phone, install the required packages (this initial package installation may need internet access):

```sh
pkg install clang lld cmake ninja ndk-sysroot ndk-multilib-native-stubs libc++ mesa-dev zip unzip
```

Copy `tools/package-local-toolchain.sh` into Termux and run:

```sh
termux-setup-storage
bash package-local-toolchain.sh /sdcard/Download/LaraForge-OnDevice-Toolchain.zip
```

Then open LaraForge → **TOOLCHAIN → Import toolchain ZIP** and select `LaraForge-OnDevice-Toolchain.zip`. LaraForge extracts the compiler into private app storage and runs an actual C++ compile test before accepting it. Keep the ZIP as an offline backup. Create it on the same Android CPU architecture as the phone that runs LaraForge.

### Android executable policy

Launching native compiler executables from writable app-private storage is restricted for applications targeting Android API 29 and later. This sideloaded developer build therefore targets API 28 so the local toolchain can execute. It still compiles against Android SDK 35 and keeps `minSdk 23`. This API target is intended for a sideloaded developer tool, not a Play Store release.

## Native engine build

Build the Android application with JDK 17, Android SDK Platform 35, Android NDK 27.2.12479018, CMake 3.22.1 and Gradle 8.7:

```sh
gradle --no-daemon assembleDebug
```

The APK packages the default OpenLara engine for `arm64-v8a` and `armeabi-v7a`. The on-device BUILD action targets the ABI of the running app process and mirrors the existing Android native target:

- `platform/android/app/src/main/cpp/main.cpp` (with LaraForge's game-data bootstrap and JNI level-switch patch).
- `libs/stb_vorbis/stb_vorbis.c`.
- `libs/minimp3/minimp3.cpp`.
- `libs/tinf/tinflate.c`.

Most OpenLara game logic is implemented through included engine headers, as in the existing Android CMake target. Additional standalone `.cpp` files must be added to that native target before their translation units can be linked.

Build output:

```text
files/NativeBuild/<abi>/libgame_custom.so
files/NativeBuild/<abi>/libc++_shared.so
```

When BUILD & RUN completes before the engine has been loaded in the current process, LaraForge launches the new engine immediately. If an older native library was already loaded, fully force-stop LaraForge and reopen it before pressing RUN; Android cannot unload and replace a native library inside an existing process. The packaged engine remains available as a fallback if the custom library cannot load. A crash guard also selects the packaged engine on the next launch if the process ended while a custom-engine session was active. **ORIGINAL** in the editor disables the custom override. Because Android cannot unload an already loaded native library, force-stop and reopen LaraForge after selecting ORIGINAL.

## Game data

Use **DATA → Choose folder** to select the extracted `Tomb-Raider-1` directory, or choose a ZIP containing original PC `.PHD` levels. LaraForge copies levels into its app-specific `OpenLara/DATA` directory and maps filenames to OpenLara aliases such as `GYM.PHD`, `LEVEL1.PHD`, `LEVEL2.PHD`, `LEVEL3A.PHD` and `LEVEL10C.PHD`. It remembers the SAF folder/ZIP URI when the provider grants persistent access.

The data-only level repository is not a complete retail game installation. LaraForge does not bundle copyrighted Tomb Raider level, audio or video data. Import only files you are legally entitled to use. Do not use Tomb Raider I–III Remastered data; it is not the original data layout expected by this engine path.

## Licensing

OpenLara source and its upstream BSD 2-Clause license are retained. LaraForge does not distribute copyrighted Tomb Raider game data.
