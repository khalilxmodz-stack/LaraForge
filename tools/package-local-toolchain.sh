#!/data/data/com.termux/files/usr/bin/bash
# Build a portable offline LaraForge compiler bundle on the phone.
set -euo pipefail
OUT="\${1:-$HOME/storage/downloads/LaraForge-OnDevice-Toolchain.zip}"
: "\${PREFIX:?Run this script inside Termux.}"

for tool in clang clang++ ld.lld cmake ninja zip unzip; do
  command -v "$tool" >/dev/null 2>&1 || {
    echo "Missing $tool. Install: pkg install clang lld cmake ninja ndk-sysroot libc++ zip unzip" >&2
    exit 1
  }
done
[ -d "$PREFIX/include" ] && [ -d "$PREFIX/lib/clang" ] || {
  echo "Missing NDK sysroot or Clang resource headers. Install ndk-sysroot and clang." >&2
  exit 1
}
for lib in libandroid.so liblog.so libGLESv3.so libOpenSLES.so libc++_shared.so; do
  find "$PREFIX/lib" -name "$lib" -print -quit | grep -q . || {
    echo "Android sysroot is missing $lib. Reinstall ndk-sysroot and libc++." >&2
    exit 1
  }
done

STAGE="$(mktemp -d)"
trap 'rm -rf "$STAGE"' EXIT
mkdir -p "$STAGE/usr/bin" "$STAGE/usr/lib" "$STAGE/usr/include" "$STAGE/usr/share"
for tool in clang clang++ ld.lld llvm-ar llvm-ranlib cmake ninja; do
  [ -e "$PREFIX/bin/$tool" ] || { echo "Missing $PREFIX/bin/$tool" >&2; exit 1; }
  cp -L "$PREFIX/bin/$tool" "$STAGE/usr/bin/$tool"
  chmod 755 "$STAGE/usr/bin/$tool"
done
# Dereference Termux symlinks so LaraForge's ZIP importer can safely extract files.
cp -aL "$PREFIX/include/." "$STAGE/usr/include/"
cp -aL "$PREFIX/lib/." "$STAGE/usr/lib/"
for item in "$PREFIX"/share/cmake-* "$PREFIX"/share/llvm; do
  [ -e "$item" ] || continue
  cp -aL "$item" "$STAGE/usr/share/"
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
