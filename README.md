# ARTEX Mobile

An early Android companion for [BaaRai/ARTEX](https://github.com/BaaRai/ARTEX), targeting v0.7.0 (commit `22ae88afabf66e47e73644a0528d8b427c4c80b8`). It uses a Rust network core and Kotlin Android UI. ARTEX remains responsible for execution, scope, and approvals. This project is independent of upstream.

The initial client supports login, task listing and pause/resume, pending approval decisions, paginated findings, and linked traffic previews. It does not run scans on the device or create tasks. ARTEX can start a task immediately upon creation, so create and configure tasks in the server interface. It requires a publicly trusted HTTPS certificate; credentials and bearer token are held in memory, so sign in again after the process is destroyed. Do not expose an ARTEX server directly to an untrusted network without appropriate access controls.

## Build

Install JDK 21, Android SDK platform 35, build tools 35.0.0 and NDK 27.2.12479018, Rust with `aarch64-linux-android` and `x86_64-linux-android` targets. Set `ANDROID_HOME` to your SDK and run `./build-android.sh`. The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. Run Rust tests with `cargo test --manifest-path core/Cargo.toml`.

The mobile package is AGPL-3.0 licensed; see LICENSE. ARTEX is copyright its respective contributors and is also AGPL-3.0. No upstream source code is bundled beyond its license text.
