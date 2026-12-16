# LaraForge

LaraForge is an Android C/C++ learning workspace with the original OpenLara engine integrated as a native Android game.

## Version 0.3.0

### Native integration
- Original OpenLara source pinned as a Git submodule from https://github.com/XProger/OpenLara.
- Upstream Android JNI engine entry point compiled as libgame.so.
- CMake + Android NDK native build integrated into the LaraForge Android Gradle application.
- Native ABIs: arm64-v8a and armeabi-v7a.
- In-app OpenGL ES 3.0 game surface and a dedicated game screen launched by RUN.
- Existing editor supports local C++ file create/edit/save/rename/delete and syntax highlighting.
- No Termux dependency, external shell, or Termux permission.

## Native build

Requirements: JDK 17, Android SDK Platform 35, Android NDK 27.2.12479018, CMake 3.22.1, Gradle 8.7.

Run:
    gradle --no-daemon assembleDebug

APK output: app/build/outputs/apk/debug/app-debug.apk.

GitHub Actions checks out the pinned OpenLara submodule, compiles the native JNI engine and audio/compression sources, verifies both native ABIs are packaged, and uploads the APK.

## Game data

Tap RUN to open the native OpenLara renderer inside LaraForge. OpenLara is an engine; copyrighted Tomb Raider game data is not included in this repository or APK. Place legally obtained compatible game data in:

    Android/data/com.laraforge/files/OpenLara/

A successful APK build verifies native compilation and packaging. A playable level still depends on compatible game data being present and must be tested on-device.

## Build behavior

The installed app does not contain a self-hosted Android NDK compiler. BUILD explains that native C++ changes are compiled when a new APK is built by Android Gradle/NDK (for example through GitHub Actions). Editing C++ in the workspace does not hot-recompile the packaged engine. RUN launches the bundled native OpenLara engine.

## Licensing

OpenLara is included as a pinned Git submodule. Its upstream BSD 2-Clause license and notices remain in the submodule. LaraForge does not bundle copyrighted Tomb Raider game data; users must provide their own legally obtained data files.
