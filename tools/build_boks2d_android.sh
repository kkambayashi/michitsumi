#!/bin/sh
# 物理エンジン（Boks2d。Box2D を Kotlin から呼ぶライブラリ）の Android 用のネイティブ（libboks2d.so）を、16 KB ページに対応させて作り直す。
#
# Maven にある 0.1.1 の .so は 4 KB 境界でリンクされていて、Google Play の決まり（Android 15 以降向けは 16 KB 対応）を満たさない。
# 16 KB ページの端末では、起動すると互換モードの警告が出る。直す PR（joaomcl/boks2d#4）は出ているが、取り込まれていない。
# そこで、同じ v0.1.1 のソースを、作者と同じ CMake の引数（v0.1.1 の build.gradle.kts）で作り、リンクに 16 KB の設定だけを足す。
# 16 KB が要るのは 64 ビットの端末だけなので、arm64-v8a と x86_64 の 2 つを app/src/main/jniLibs に置く。32 ビットは Maven のものを使う。
#
# 使い方：tools/build_boks2d_android.sh [作業フォルダ]（省略すると一時フォルダ）
# NDK と CMake は Android Studio の SDK Manager で入れる。SDK の場所は local.properties の sdk.dir から読む
set -eu

VERSION=v0.1.1 # gradle/libs.versions.toml の boks2d と同じ版にする（Kotlin 側と .so の関数がずれないように）
ROOT=$(cd "$(dirname "$0")/.." && pwd)
WORK=${1:-$(mktemp -d)}
SDK=$(sed -n 's/^sdk.dir=//p' "$ROOT/local.properties")
# 入っている中でいちばん新しい版を使う（NDK r28 からは、何もしなくても 16 KB でリンクされる）
NDK=$(ls -d "$SDK"/ndk/* | sort -V | tail -1)
CMAKE=$(ls -d "$SDK"/cmake/* | sort -V | tail -1)/bin/cmake

git clone --quiet --depth 1 --branch "$VERSION" --recurse-submodules --shallow-submodules \
    https://github.com/joaomcl/boks2d "$WORK/boks2d"

for ABI in arm64-v8a x86_64; do
    "$CMAKE" -S "$WORK/boks2d/src/jvmCommonMain/cpp" -B "$WORK/build-$ABI" \
        -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM=android-21 \
        -DCMAKE_BUILD_TYPE=Release \
        -DBOX2D_DIR="$WORK/boks2d/box2d" \
        -DCMAKE_SHARED_LINKER_FLAGS="-Wl,-z,max-page-size=16384"
    "$CMAKE" --build "$WORK/build-$ABI" --config Release
    mkdir -p "$ROOT/app/src/main/jniLibs/$ABI"
    # NDK は Release でもデバッグ用の情報を付ける（3 MB ほど）。git に入れるので、動くのに要らない所を落とす
    "$NDK"/toolchains/llvm/prebuilt/*/bin/llvm-strip --strip-unneeded \
        -o "$ROOT/app/src/main/jniLibs/$ABI/libboks2d.so" "$WORK/build-$ABI/libboks2d.so"
done
echo "作り直した：$NDK で $VERSION を → app/src/main/jniLibs"
