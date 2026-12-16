# LaraForge

LaraForge is an Android C/C++ learning workspace designed to grow into an on-device OpenLara development environment.

## Current version — 0.2.0

### Implemented
- Dark Android editor interface and project file explorer.
- Create, open, edit, save, rename, and delete source files.
- C/C++ syntax highlighting for keywords, types, strings, comments, preprocessor lines, numbers, and function names.
- Shared project folder at `/storage/emulated/0/LaraForgeWorkspace`, allowing the editor and Termux toolchain to access the same files.
- **CLANG** button requests installation of Clang in Termux.
- **BUILD** launches a local C++17 build script through Termux.
- **RUN** launches the compiled console program through Termux.
- GitHub Actions builds a debug APK artifact on pushes to `main`.

### Current build scope — read this carefully

The current Clang integration compiles root-level `.cpp` files into an executable in Termux's private `$HOME/.laraforge/build/LaraForgeApp` directory (not shared storage, which may be mounted `noexec`). It is an initial on-device C++ compile/run pipeline. It does **not yet build the OpenLara Android game**, produce an Android `.so`, or launch the 3D game inside LaraForge. OpenLara source import, its CMake/SDL/NDK configuration, native Android runtime integration, nested source discovery, and in-app compiler diagnostics are future milestones.

## On-device toolchain setup

1. Install Termux from [F-Droid](https://f-droid.org/packages/com.termux/) and open it once.
2. In Termux, run `termux-setup-storage` and grant Termux storage access.
3. In Termux, install the compiler: `pkg update && pkg install clang`. Alternatively, tap **CLANG** in LaraForge after completing the external-command permission setup.
4. In Termux, edit `~/.termux/termux.properties` and set:
   `allow-external-apps = true`
   Then restart Termux.
5. In Android Settings → Apps → LaraForge → Permissions, grant **Run commands in Termux environment**.
6. In Android Settings → Apps → Termux, grant storage access for shared project files. On newer Android versions, Termux may need its file-management/storage permission.
7. Open LaraForge and grant its requested shared-storage permission.

The **BUILD** button compiles all `.cpp` files in the workspace root using:

```sh
mkdir -p "$HOME/.laraforge/build"\nclang++ -std=c++17 -O2 -Wall -Wextra *.cpp -o "$HOME/.laraforge/build/LaraForgeApp"
```

The **RUN** button executes `$HOME/.laraforge/build/LaraForgeApp` in a Termux session. Build and runtime output currently appears in Termux, not yet in LaraForge's output panel.

Termux's external command API requires both the LaraForge permission and Termux's `allow-external-apps` setting. See the [official RUN_COMMAND documentation](https://github.com/termux/termux-app/wiki/RUN_COMMAND-Intent).

## Build the Android app

Requirements: JDK 17 and Android SDK Platform 35.

```sh
gradle --no-daemon assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Roadmap

- Import and manage the OpenLara source tree and assets.
- CMake-based project builds and recursive source discovery.
- Android NDK cross-compilation for supported ABIs.
- Build OpenLara as an Android native library and load it in an in-app game surface.
- Return compiler diagnostics and build status directly to the LaraForge editor.
- Add line numbers, tabs, search, code navigation, and richer editor features.

## Licensing

LaraForge application code is separate from OpenLara. OpenLara and its assets retain their respective upstream licenses and requirements.
