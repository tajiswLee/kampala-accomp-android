#!/bin/bash
# sfz 재생 엔진 sfizz(BSD-2, 맥·윈도우 앱과 같은 1.2.3)를 안드로이드 arm64 정적 라이브러리로 만든다.
# 결과(app/src/main/cpp/lib/arm64-v8a/libsfizz.a)가 저장소에 들어 있으므로 sfizz 판을 바꿀 때만 다시 돌린다
set -euo pipefail
cd "$(dirname "$0")/../.."
VER=1.2.3
SHA=a9339eac7620d7f0f6b44bdfe860680fab73e66efad4b5f15b21198dd9436822
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
CMAKE="$(ls -d "$SDK"/cmake/*/bin/cmake | tail -1)"
NDK="$(ls -d "$SDK"/ndk/* | tail -1)"
AR="$(ls "$NDK"/toolchains/llvm/prebuilt/*/bin/llvm-ar)"
W=$(mktemp -d)
curl -sSL -o "$W/src.tar.gz" "https://github.com/sfztools/sfizz/releases/download/$VER/sfizz-$VER.tar.gz"
echo "$SHA  $W/src.tar.gz" | shasum -a 256 -c -
tar xzf "$W/src.tar.gz" -C "$W"
SRC="$W/sfizz-$VER"
# C++14: 파일 확인(stat)이 sfizz 안에 들어가야 sfz_files.c가 바꿔 끼울 수 있음(17이면 libc++_shared.so 안에서 불려 안 됨)
"$CMAKE" -S "$SRC" -B "$W/build" -G "Unix Makefiles" -DCMAKE_BUILD_TYPE=Release -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-31 -DANDROID_STL=c++_shared -DPROJECT_SYSTEM_PROCESSOR=aarch64 -DCMAKE_CXX_STANDARD=14 \
  -DSFIZZ_SHARED=OFF -DSFIZZ_JACK=OFF -DSFIZZ_RENDER=OFF -DENABLE_LTO=OFF \
  -DCMAKE_CXX_FLAGS="-Wno-missing-template-arg-list-after-template-kw" -DSFIZZ_GIT_SUBMODULE_CHECK=OFF -DCMAKE_POLICY_VERSION_MINIMUM=3.5
"$CMAKE" --build "$W/build" -j8
OUT=app/src/main/cpp/lib/arm64-v8a/libsfizz.a
mkdir -p "$(dirname "$OUT")"; rm -f "$OUT"
# sfizz와 딸린 라이브러리(abseil 등)를 하나로 합침
{ echo "create $W/all.a"; find "$W/build" -name '*.a' -not -path '*/CMakeFiles/*' | while read -r a; do echo "addlib $a"; done; echo save; echo end; } | "$AR" -M
"${AR%ar}strip" --strip-debug "$W/all.a" -o "$OUT"
cp "$SRC/src/sfizz.h" "$SRC/src/sfizz_message.h" app/src/main/cpp/include/
{ echo "sfizz $VER — https://github.com/sfztools/sfizz"; cat "$SRC/LICENSE"
  find "$SRC/external" "$SRC/src/external" \( -iname 'LICENSE*' -o -iname 'COPYING*' \) -type f 2>/dev/null | sort | while read -r f; do
    printf '\n\n===== %s =====\n' "${f#$SRC/}"; cat "$f"; done; } > app/src/main/assets/sfizz-LICENSES.txt
ls -la "$OUT"
