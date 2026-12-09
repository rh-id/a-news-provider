#!/usr/bin/env bash
# build-android.sh — canonical native build for :component-translate.
#
# 1. Clones mozilla/bergamot-translator (v0.4.4, archived repo HEAD; shallow +
#    submodules, Windows long-path safe) into ./bergamot-translator
#    (gitignored). Idempotent: an existing checkout is reused.
# 2. Applies the Android portability patches from ./patches in order
#    (tracked by a marker file inside the checkout).
# 3. Vendors sse2neon.h (MIT) into marian's 3rd_party.
# 4. Copies ./jni (the production JNI bridge) into the checkout as jni-smoke/,
#    wired by patch 0001's COMPILE_JNI_SMOKE option.
# 5. Builds bergamot_jni (libbergamot_jni.so) per ABI and copies it into
#    ../src/main/jniLibs/<abi>/.
#
# ABIs: arm64-v8a and x86_64 are REQUIRED (the build fails if either fails).
# armeabi-v7a is best-effort (built with ANDROID_ARM_NEON=on since sse2neon
# needs NEON); a v7a failure is reported but does not fail the script.
#
# Gradle integration: the module's buildBergamotNative task runs this script
# automatically when src/main/jniLibs is missing the required .so files.
#
# CI requirements: bash (Git Bash on Windows), JDK 17+ (for the Gradle build
# that invokes this script), git, curl, unzip, and an Android SDK with
# NDK 25.2.9519653 and CMake 3.22.1 (a CMake >= 3.22 on PATH also works,
# including CMake 4.x: CMAKE_POLICY_VERSION_MINIMUM=3.5 is passed below).
#
# Environment variables honored:
#   ANDROID_HOME / ANDROID_SDK_ROOT  Android SDK location (checked in that
#                                    order; when both are unset or not a
#                                    directory, the sdk.dir entry of the
#                                    repo-root local.properties is read as
#                                    the last fallback)
#   ANDROID_API                      native build platform level (default 21)
#   BUILD_JOBS                       parallel compile jobs (default 10)
#
# `./build-android.sh --print-tools` only resolves and prints the tool paths
# (no build) — useful as a CI environment sanity check.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
CHECKOUT="$SCRIPT_DIR/bergamot-translator"
JNI_LIBS_DIR="$SCRIPT_DIR/../src/main/jniLibs"
API="${ANDROID_API:-21}"
JOBS="${BUILD_JOBS:-10}"

# ------------------------------------------------- tool resolution ----------
# Every tool path is resolved from the environment with explicit fallbacks;
# each resolution failure exits with a one-line error naming the missing tool
# and everywhere it was looked for.

die() {
    echo "!! $1" >&2
    exit 1
}

# $1=file-name-without-extension $2=dir — prints the first existing candidate
# (POSIX name first, then .exe as found in Windows SDK tool directories).
find_in_dir() {
    local candidate
    for ext in "" ".exe"; do
        candidate="$2/$1$ext"
        if [ -f "$candidate" ]; then
            printf '%s' "$candidate"
            return 0
        fi
    done
    return 1
}

resolve_sdk() {
    if [ -n "${ANDROID_HOME:-}" ] && [ -d "$ANDROID_HOME" ]; then
        printf '%s' "$ANDROID_HOME"
        return 0
    fi
    if [ -n "${ANDROID_SDK_ROOT:-}" ] && [ -d "$ANDROID_SDK_ROOT" ]; then
        printf '%s' "$ANDROID_SDK_ROOT"
        return 0
    fi
    local props="$SCRIPT_DIR/../../local.properties"
    if [ -f "$props" ]; then
        local raw
        raw="$(sed -n 's/^[[:space:]]*sdk\.dir[[:space:]]*=[[:space:]]*//p' "$props" \
            | sed -e 's/\r$//' | tail -n 1)"
        if [ -n "$raw" ]; then
            # local.properties values are Java-properties escaped on Windows
            # (C\:\\Users\\...): unescape \\ and \: (via a placeholder byte,
            # so the literal backslashes survive)
            local sdk
            sdk="$(printf '%s' "$raw" \
                | sed -e 's/\\\\/\x01/g' -e 's/\\:/:/g' -e 's/\x01/\\/g')"
            if [ -d "$sdk" ]; then
                printf '%s' "$sdk"
                return 0
            fi
        fi
    fi
    die "Android SDK not found: set ANDROID_HOME (or ANDROID_SDK_ROOT) to an existing SDK directory; also looked at sdk.dir in $props"
}

resolve_ndk() {
    local sdk="$1"
    local ndk_root="$sdk/ndk"
    # the pinned, verified NDK wins; otherwise the highest installed NDK is
    # used (compiles, but the build is only verified against the pin)
    if [ -d "$ndk_root/25.2.9519653" ]; then
        printf '%s' "$ndk_root/25.2.9519653"
        return 0
    fi
    local highest
    highest="$(ls "$ndk_root" 2>/dev/null | sort -V | tail -n 1)"
    if [ -n "$highest" ] && [ -d "$ndk_root/$highest" ]; then
        printf '%s' "$ndk_root/$highest"
        return 0
    fi
    die "Android NDK not found: expected $ndk_root/25.2.9519653, and no installed NDK found under $ndk_root (install with: sdkmanager \"ndk;25.2.9519653\")"
}

resolve_cmake() {
    local sdk="$1"
    if command -v cmake >/dev/null 2>&1; then
        command -v cmake
        return 0
    fi
    if find_in_dir cmake "$sdk/cmake/3.22.1/bin"; then
        return 0
    fi
    die "CMake not found: 'cmake' is not on PATH and no cmake[.exe] exists in $sdk/cmake/3.22.1/bin (install CMake 3.22+ on PATH or run: sdkmanager \"cmake;3.22.1\")"
}

# $1=SDK CMake bin dir (ninja ships inside the SDK CMake package)
resolve_ninja() {
    local cmake_bin_dir="$1"
    if command -v ninja >/dev/null 2>&1; then
        command -v ninja
        return 0
    fi
    if find_in_dir ninja "$cmake_bin_dir"; then
        return 0
    fi
    die "ninja not found: 'ninja' is not on PATH and no ninja[.exe] exists in $cmake_bin_dir (install ninja on PATH or run: sdkmanager \"cmake;3.22.1\")"
}

SDK="$(resolve_sdk)"
NDK="$(resolve_ndk "$SDK")"
[ -f "$NDK/build/cmake/android.toolchain.cmake" ] \
    || die "Android NDK at $NDK is incomplete: $NDK/build/cmake/android.toolchain.cmake missing"
CMAKE_BIN="$(resolve_cmake "$SDK")"
NINJA_BIN="$(resolve_ninja "$SDK/cmake/3.22.1/bin")"

if [ "${1:-}" = "--print-tools" ]; then
    echo "SDK        : $SDK"
    echo "NDK        : $NDK"
    echo "CMake      : $CMAKE_BIN"
    echo "ninja      : $NINJA_BIN"
    echo "API / JOBS : $API / $JOBS"
    exit 0
fi

# ---------------------------------------------------------------- clone ------
if [ ! -d "$CHECKOUT" ]; then
    echo ">> cloning bergamot-translator (shallow + submodules)"
    git -c core.longpaths=true clone --depth 1 \
        --recurse-submodules --shallow-submodules --jobs 4 \
        https://github.com/mozilla/bergamot-translator.git "$CHECKOUT"
else
    echo ">> reusing existing checkout at $CHECKOUT"
fi
# HEAD of the archived repo is v0.4.4 (BERGAMOT_VERSION file) - verify.
grep -q "v0.4.4" "$CHECKOUT/BERGAMOT_VERSION" || {
    echo "!! unexpected bergamot version: $(cat "$CHECKOUT/BERGAMOT_VERSION")" >&2; exit 1;
}

# -------------------------------------------------------------- patches ------
MARKER="$CHECKOUT/.android-patches-applied"
apply_patch() {
    local patch="$1"
    local repo="$2"
    if git -C "$repo" apply --check "$patch" 2>/dev/null; then
        git -C "$repo" apply "$patch"
        echo ">> applied: $(basename "$patch")"
    elif git -C "$repo" apply --reverse --check "$patch" 2>/dev/null; then
        echo ">> already applied: $(basename "$patch")"
    else
        echo "!! patch can neither be applied nor reverted: $patch" >&2
        exit 1
    fi
}
if [ ! -f "$MARKER" ]; then
    for patch in "$SCRIPT_DIR"/patches/*.patch; do
        case "$(basename "$patch")" in
            0001*) apply_patch "$patch" "$CHECKOUT" ;;
            0002*) apply_patch "$patch" "$CHECKOUT/3rd_party/marian-dev" ;;
            0003*) apply_patch "$patch" "$CHECKOUT/3rd_party/marian-dev/src/3rd_party/intgemm" ;;
            0004*) apply_patch "$patch" "$CHECKOUT/3rd_party/ssplit-cpp" ;;
            0005*) apply_patch "$patch" "$CHECKOUT/3rd_party/marian-dev/src/3rd_party/intgemm" ;;
            0006*) apply_patch "$patch" "$CHECKOUT/3rd_party/marian-dev/src/3rd_party/sentencepiece" ;;
            0007*) apply_patch "$patch" "$CHECKOUT/3rd_party/marian-dev" ;;
            *) echo "!! unknown patch: $patch" >&2; exit 1 ;;
        esac
    done
    echo ">> vendoring sse2neon.h (MIT, https://github.com/DLTcollab/sse2neon)"
    curl -sL "https://raw.githubusercontent.com/DLTcollab/sse2neon/master/sse2neon.h" \
        -o "$CHECKOUT/3rd_party/marian-dev/src/3rd_party/sse2neon.h"
    date -u +"%Y-%m-%dT%H:%M:%SZ" > "$MARKER"
else
    echo ">> patches already applied"
fi

# ------------------------------------------------------------ jni bridge -----
echo ">> copying JNI bridge into checkout (jni-smoke/)"
mkdir -p "$CHECKOUT/jni-smoke"
cp "$SCRIPT_DIR/jni/CMakeLists.txt" "$SCRIPT_DIR/jni/bergamot_jni.cpp" "$CHECKOUT/jni-smoke/"

# ---------------------------------------------------------------- build ------
# Export (not just -D): nested cmake invocations (ssplit-cpp builds pcre2 via
# ExternalProject_Add) don't inherit cache args but do inherit the environment.
# CMake >= 4.0 reads this env var; older CMake ignores unknown env vars.
export CMAKE_POLICY_VERSION_MINIMUM=3.5
configure_flags=(
    # CMake >= 4 removed support for cmake_minimum_required < 3.5 (vendored Eigen,
    # sentencepiece); older CMake just records this as an unused cache variable.
    -DCMAKE_POLICY_VERSION_MINIMUM=3.5
    -DCMAKE_MAKE_PROGRAM="$NINJA_BIN"
    -DCMAKE_BUILD_TYPE=Release
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake"
    -DANDROID_PLATFORM="android-$API"
    -DANDROID_STL=c++_static
    -DCOMPILE_WASM=off
    -DUSE_WASM_COMPATIBLE_SOURCE=on
    -DCOMPILE_TESTS=off
    -DCOMPILE_UNIT_TESTS=off
    -DCOMPILE_EXAMPLES=off
    -DCOMPILE_SERVER=off
    -DCOMPILE_PYTHON=off
    -DUSE_STATIC_LIBS=on
    -DSSPLIT_USE_INTERNAL_PCRE2=on
    -DUSE_DOXYGEN=off
    -DUSE_CCACHE=off
    -DBUILD_ARCH=generic
    -DGENERATE_MARIAN_INSTALL_TARGETS=off
    -DCOMPILE_JNI_SMOKE=on
)

build_abi() {
    local abi="$1"
    shift
    local build_dir="$SCRIPT_DIR/build-android-$abi"
    echo ">> building $abi"
    if ! "$CMAKE_BIN" -G Ninja -S "$CHECKOUT" -B "$build_dir" "${configure_flags[@]}" \
        -DANDROID_ABI="$abi" "$@"; then
        echo "!! configure failed for $abi" >&2
        return 1
    fi
    if ! "$CMAKE_BIN" --build "$build_dir" --target bergamot-translator bergamot_jni -- -j "$JOBS"; then
        echo "!! compile failed for $abi" >&2
        return 1
    fi
    mkdir -p "$JNI_LIBS_DIR/$abi"
    cp "$build_dir/jni-smoke/libbergamot_jni.so" "$JNI_LIBS_DIR/$abi/libbergamot_jni.so" || return 1
    echo ">> $abi done: $JNI_LIBS_DIR/$abi/libbergamot_jni.so"
    return 0
}

MISSING_REQUIRED=()

# REQUIRED ABIs
for abi in arm64-v8a x86_64; do
    if ! build_abi "$abi"; then
        MISSING_REQUIRED+=("$abi")
        echo "!! REQUIRED ABI FAILED: $abi" >&2
    fi
done

# best-effort ABI
V7A_FAILED=0
if ! build_abi armeabi-v7a -DANDROID_ARM_NEON=on; then
    V7A_FAILED=1
    echo "!! armeabi-v7a build failed (best-effort); shipping arm64-v8a + x86_64 only" >&2
    rm -rf "$JNI_LIBS_DIR/armeabi-v7a"
fi

echo
echo "=== summary ==="
for abi in arm64-v8a armeabi-v7a x86_64; do
    if [ -f "$JNI_LIBS_DIR/$abi/libbergamot_jni.so" ]; then
        echo "  SHIPPED : $abi ($(stat -c %s "$JNI_LIBS_DIR/$abi/libbergamot_jni.so") bytes)"
    else
        echo "  MISSING : $abi"
    fi
done

if [ "${#MISSING_REQUIRED[@]}" -gt 0 ]; then
    echo "!! required ABIs failed: ${MISSING_REQUIRED[*]}" >&2
    exit 1
fi
if [ "$V7A_FAILED" -eq 1 ]; then
    echo ">> note: armeabi-v7a failed; shipped 2 ABIs (see log above)"
fi
exit 0
