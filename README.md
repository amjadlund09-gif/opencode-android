# OpenCode AI (Android · Jetpack Compose Material 3)

A real Android Jetpack Compose Material 3 client for **OpenCode** (`anomalyco/opencode`) that installs and runs a self-contained Ubuntu 22.04 + Node.js + OpenCode CLI environment inside app storage via PRoot — no root required, `targetSdk 34` compatible (Android 14/15/16).

## Features

- **Real On-Device Environment Setup** (in the **Setup** tab):
  1. **Ubuntu 22.04 Base ARM64** (`~30 MB`) unpacked with symlink & permission preservation (`commons-compress` + `Os.chmod`).
  2. **Node.js `v26.15.0` ARM64** official binary installed into `/usr/local`.
  3. **OpenCode CLI (`@opencode/cli`)** with `libatomic1` & `ca-certificates` + SHA-512 verification.
  - Live progress bar, cancel support, `Repair` / `Delete` maintenance, and a live `Terminal` log viewer.
- **Native Jetpack Compose Material 3 Chat** (in the **Chat** tab):
  - Starts `opencode serve` locally inside PRoot (`127.0.0.1` with generated Basic Auth password).
  - Live model discovery (`GET /api/model`) featuring **OpenCode's free models** (e.g. `DeepSeek V4.1 Flash Free`, `Big Pickle`, `MiMo-V2.6-Flash Free`, `Iceman Free`, `Nemotron 3.5 Super VL Free`, `Nemotron 3.5 Lightning Free`, `Hy4 flash Free`, `SubQ Savant 1.4 Free`, `Muse Ember 1.1 Free`, `Flint 40B Free`, `Tinsel Alpha Free`, etc.).
  - Model picker with Free-only / All toggle & search, collapsible Reasoning display, Stop generation, Copy reply, and Recent Chats session switcher.

## How to Build in CodeAssist IDE

1. Open this project folder (`OpenCodeAI`) or import `OpenCodeAI.zip` in **CodeAssist**.
2. Wait for dependencies (`androidx.compose.*`, `material3:1.4.0`, `activity-compose:1.13.0`, `commons-compress:1.26.2`) to resolve.
3. Tap **Run / Build** in CodeAssist (`assembleDebug`).

## Upstream References

- **OpenCode**: https://github.com/anomalyco/opencode
- **AntiGem rootfs-v2 release (`bootrapz_2026-11-19.zip`)**: https://github.com/antigem/antigem/releases/tag/rootfs-v2
- **PRoot arm64 packaging pattern**: https://github.com/devshubh6/CLI-AGENT-CODEASSIST
