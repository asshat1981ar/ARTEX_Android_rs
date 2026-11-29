#!/usr/bin/env bash
set -euo pipefail
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK directory}"
ndk="$ANDROID_HOME/ndk/27.2.12479018/toolchains/llvm/prebuilt/linux-x86_64/bin"
export PATH="$HOME/.cargo/bin:$ndk:$PATH"
export CC_aarch64_linux_android="$ndk/aarch64-linux-android26-clang"
export CC_x86_64_linux_android="$ndk/x86_64-linux-android26-clang"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CC_aarch64_linux_android"
export CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER="$CC_x86_64_linux_android"
for pair in 'aarch64-linux-android arm64-v8a' 'x86_64-linux-android x86_64'; do
  read -r target abi <<< "$pair"
  cargo build --locked --manifest-path core/Cargo.toml --target "$target" --release
  mkdir -p "app/src/main/jniLibs/$abi"
  cp "core/target/$target/release/libartex_core.so" "app/src/main/jniLibs/$abi/"
done
./gradlew assembleDebug
