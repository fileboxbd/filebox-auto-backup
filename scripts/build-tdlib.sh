#!/usr/bin/env bash
# Builds TDLib (Java interface) for Android with TDLib's own example/android scripts.
# Output: app/tdlib-prebuilt/{java,jniLibs,LICENSE_1_0.txt,SHA256SUMS}
set -euo pipefail
TDLIB_COMMIT="$1"          # pinned commit, see TDLIB_COMMIT in .github/workflows/build.yml
NDK_VERSION="23.2.8568313"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$RUNNER_TEMP/td"
OUT="$ROOT/app/tdlib-prebuilt"

"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "ndk;$NDK_VERSION" "cmake;3.22.1" "platforms;android-34" "build-tools;34.0.0" > /dev/null

rm -rf "$WORK" && mkdir -p "$WORK" && cd "$WORK"
git init -q td && cd td
git remote add origin https://github.com/tdlib/td.git
git fetch -q --depth 1 origin "$TDLIB_COMMIT"
git checkout -q FETCH_HEAD
echo "TDLib $(grep -oE 'TDLib VERSION [0-9.]+' CMakeLists.txt) at $(git rev-parse HEAD)"

cd example/android
./build-openssl.sh "$ANDROID_HOME" "$NDK_VERSION" third-party/openssl
./build-tdlib.sh "$ANDROID_HOME" "$NDK_VERSION" third-party/openssl c++_static Java 26 "arm64-v8a armeabi-v7a"

rm -rf "$OUT" && mkdir -p "$OUT/java" "$OUT/jniLibs"
cp -r tdlib/java/org "$OUT/java/"
cp -r tdlib/libs/* "$OUT/jniLibs/"
cp ../../LICENSE_1_0.txt "$OUT/"
(cd "$OUT" && find jniLibs -name '*.so' -exec sha256sum {} \; > SHA256SUMS && cat SHA256SUMS)
echo "$TDLIB_COMMIT" > "$OUT/COMMIT"

# 16 KB page size applies to 64-bit devices: every LOAD segment of the arm64 .so must be
# aligned to 2**14 or more. (32-bit ARM phones use 4 KB pages, so armeabi-v7a is not checked.)
for so in $(find "$OUT/jniLibs/arm64-v8a" -name '*.so'); do
  objdump -p "$so" | awk -v f="$so" '/LOAD/ { split($NF, a, "\\*\\*"); if (a[2] < 14) { print "not 16 KB aligned: " f; bad=1 } } END { exit bad }'
done
echo "TDLib ready"
