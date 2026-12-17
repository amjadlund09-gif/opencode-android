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

## MCP Server Manager (v1.1.0)

The **MCP** tab manages Model Context Protocol servers for the local OpenCode agent.

- **OpenCode v2 config**: servers are written to `/root/.config/opencode/opencode.json` under `mcp.servers.<name>` (`type: local|remote`, `command`, `cwd`, `environment`, `url`, `headers`, `disabled`, `codemode`). Every other key in the file is preserved, and the previous file is kept as `opencode.json.bak` before each write. Existing v1 entries under `mcp.*` are still read and migrated when the same name is saved.
- **Dashboard**: configured servers with live status dots, tool counts, Enable/Disable switch, per-server probe, “Probe all”, “Restart OpenCode”, and OpenCode’s own view from `opencode mcp list`.
- **Free & open-source catalog** (exactly what each needs):
  | Server | Transport | Installs | Needs |
  |---|---|---|---|
  | Context7 | remote `https://mcp.context7.com/mcp` | nothing | optional API key for higher limits |
  | Filesystem | local stdio, `/workspace` only | `npm -g @modelcontextprotocol/server-filesystem` | nothing |
  | GitHub | local stdio | `npm -g @modelcontextprotocol/server-github` | GitHub personal access token |
  | Playwright | local stdio (headless Chromium) | `npm -g @playwright/mcp` + “Download Chromium” | ~150 MB, may be unstable under PRoot |
  | SQLite | local stdio, `/workspace/mcp.sqlite` | `pip install mcp-server-sqlite` (+ python3/pip if missing) | nothing |
  | Fetch | local stdio | `pip install mcp-server-fetch` (+ python3/pip if missing) | nothing |
  | Everything | local stdio (test server) | `npm -g @modelcontextprotocol/server-everything` | nothing |
- **One-click install**: preflight checks (Ubuntu, Node.js, free space), npm and Python/pip installation inside Ubuntu ARM64 through PRoot, progress plus live log lines, retry by reinstalling, and uninstall (packages shared with another configured server are kept).
- **Real verification, no fake status**: `mcp-probe.mjs` (bundled asset, deployed to `/root/.config/opencode/mcp-probe.mjs`) performs an actual MCP `initialize` → `notifications/initialized` → `tools/list` exchange over stdio or Streamable HTTP (JSON and SSE, pagination, session headers). The **Tool Explorer** lists the tools that server really returned; failures show the server’s stderr or HTTP error. `opencode mcp list` is parsed separately to show OpenCode’s own connection view.
- **Secrets**: values are encrypted with an Android Keystore AES-256-GCM key and kept in app-private prefs; `opencode.json` only receives `{env:MCP_<SERVER>_<KEY>}` references. `opencode serve` (and the probe/CLI helpers) receive those variables at launch, so tokens are never written to config or logs and the UI masks them.
- **Standalone test process**: start/stop the exact configured local command in PRoot and stream its output to the log.
- **Logs**: per-server log card and the full MCP log screen (copy/clear, MCP-only or all lines, secrets never logged).
- **Custom servers**: add/edit local or remote servers with validation (name, command whitelist, https URLs, env/header names); unknown executables require an explicit confirmation dialog before saving.

## How to Build in CodeAssist IDE

1. Open this project folder (`OpenCodeAI`) or import `OpenCodeAI.zip` in **CodeAssist**.
2. Wait for dependencies (`androidx.compose.*`, `material3:1.4.0`, `activity-compose:1.13.0`, `commons-compress:1.26.2`) to resolve.
3. Tap **Run / Build** in CodeAssist (`assembleDebug`).

## Upstream References

- **OpenCode**: https://github.com/anomalyco/opencode
- **AntiGem rootfs-v2 release (`bootrapz_2026-11-19.zip`)**: https://github.com/antigem/antigem/releases/tag/rootfs-v2
- **PRoot arm64 packaging pattern**: https://github.com/devshubh6/CLI-AGENT-CODEASSIST
