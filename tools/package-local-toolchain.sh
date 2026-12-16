#!/data/data/com.termux/files/usr/bin/bash
# Build a portable offline LaraForge compiler bundle on the phone.
set -euo pipefail
OUT="${1:-$HOME/storage/downloads/LaraForge-OnDevice-Toolchain.zip}"
: "${PREFIX:?Run this script inside Termux.}"

for tool in clang clang++ ld.lld cmake ninja zip unzip; do
  command -v "$tool" >/dev/null 2>&1 || {
    echo "Missing $tool. Install: pkg install clang lld cmake ninja ndk-sysroot ndk-multilib-native-stubs libc++ mesa-dev zip unzip" >&2
    exit 1
  }
done
[ -d "$PREFIX/include" ] && [ -d "$PREFIX/lib/clang" ] || {
  echo "Missing NDK sysroot or Clang resource headers. Install ndk-sysroot and clang." >&2
  exit 1
}
# Termux's ndk-sysroot package intentionally omits EGL/GLES headers;
# mesa-dev supplies the Khronos headers needed by OpenLara's Android renderer.
for header in GLES3/gl3.h GLES3/gl3ext.h GLES2/gl2ext.h EGL/egl.h EGL/eglext.h KHR/khrplatform.h; do
  [ -f "$PREFIX/include/$header" ] || {
    echo "Missing Android graphics header: $PREFIX/include/$header" >&2
    echo "Install mesa-dev, then rerun this script: pkg install mesa-dev" >&2
    exit 1
  }
done
case "$(uname -m)" in
  aarch64|arm64) SYSROOT_TRIPLE="aarch64-linux-android" ;;
  arm*|armv*) SYSROOT_TRIPLE="arm-linux-androideabi" ;;
  *) echo "Unsupported Termux host architecture: $(uname -m)" >&2; exit 1 ;;
esac

STUB_DIR="$PREFIX/opt/ndk-multilib/$SYSROOT_TRIPLE/lib"
[ -d "$STUB_DIR" ] || {
  echo "Missing $STUB_DIR. Install ndk-multilib-native-stubs." >&2
  exit 1
}
for lib in libandroid.so liblog.so libGLESv3.so libOpenSLES.so; do
  find "$STUB_DIR" -name "$lib" -print -quit | grep -q . || {
    echo "Android NDK linker stub is missing $lib. Install ndk-multilib-native-stubs." >&2
    exit 1
  }
done
find "$PREFIX/lib" -name libc++_shared.so -print -quit | grep -q . || {
  echo "libc++_shared.so is missing. Install the libc++ package." >&2
  exit 1
}

STAGE="$(mktemp -d)"
trap 'rm -rf "$STAGE"' EXIT
mkdir -p "$STAGE/usr/bin" "$STAGE/usr/lib" "$STAGE/usr/include" "$STAGE/usr/share"
for tool in clang clang++ ld.lld llvm-ar llvm-ranlib cmake ninja; do
  [ -e "$PREFIX/bin/$tool" ] || { echo "Missing $PREFIX/bin/$tool" >&2; exit 1; }
  cp -L "$PREFIX/bin/$tool" "$STAGE/usr/bin/$tool"
  chmod 755 "$STAGE/usr/bin/$tool"
done
# Dereference Termux symlinks so LaraForge's ZIP importer can safely extract files.
cp -RL --preserve=mode,timestamps "$PREFIX/include/." "$STAGE/usr/include/"
# Some Termux packages leave dangling compatibility symlinks in usr/lib (for
# example libtk.so when Tk is not installed). Skip those entries while
# dereferencing valid links; copy each file separately to avoid hard-link errors.
find -L "$PREFIX/lib" -type f -print0 | while IFS= read -r -d '' file; do
  rel="${file#"$PREFIX/lib/"}"
  mkdir -p "$STAGE/usr/lib/$(dirname "$rel")"
  cp "$file" "$STAGE/usr/lib/$rel"
done
mkdir -p "$STAGE/usr/$SYSROOT_TRIPLE"
cp -RL --preserve=mode,timestamps "$STUB_DIR" "$STAGE/usr/$SYSROOT_TRIPLE/lib"
for item in "$PREFIX"/share/cmake-* "$PREFIX"/share/llvm; do
  [ -e "$item" ] || continue
  cp -RL --preserve=mode,timestamps "$item" "$STAGE/usr/share/"
done

cat > "$STAGE/toolchain.properties" <<EOF
schema=1
format=laraforge-ondevice-toolchain
host_arch=$(uname -m)
target_api=23
compiler=clang
linker=lld
sysroot=termux-ndk-sysroot
EOF
mkdir -p "$(dirname "$OUT")"
rm -f "$OUT"
(cd "$STAGE" && zip -qr "$OUT" usr toolchain.properties)
unzip -tq "$OUT"
echo "LaraForge offline toolchain created: $OUT"
du -h "$OUT"
echo "Import it in LaraForge: TOOLCHAIN -> Import toolchain ZIP."
