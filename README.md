<div align="center">

<img src="branding/icon-rounded-512.png" width="108" alt="AgentMT Logo" />

# AgentMT

**On-Device AI Coding Agent for Android**

[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2026)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](app/build.gradle.kts)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](app/build.gradle.kts)
[![Version](https://img.shields.io/badge/Version-0.14.5-7C6CFF?style=for-the-badge)](https://github.com/inyogeshwar/AgentMT/releases)

Reads, edits, and creates code, runs Linux toolchains, controls a built-in browser with encrypted autofill, connects to VPS hosts, Instabox cloud machines and your PC, studies software with optional REA / Craft Anything tools, and builds from chat — with your projects and keys staying on your device.

[Core Features](#core-features) · [Reverse Engineering](#reverse-engineering-with-rea--craft-anything) · [Browser & Vault](#one-tab-browser--encrypted-vault) · [Plugins & MCP](#universal-plugins--mcp) · [Cloud & Remote](#remote-vps-search--cloud-opt-in) · [Desktop](#desktop-windows-macos-linux) · [Quick Start](#quick-start) · [Build](#build-from-source)

</div>

---

## What's new (0.14.5 + current `main`)

> [!NOTE]
> `main` keeps `versionName 0.14.5` / `versionCode 31`; the newest published GitHub release is `v0.14.4`. These changes are listed under **Unreleased** in [`CHANGELOG.md`](CHANGELOG.md).

- **GitHub Flavored Markdown (GFM) output & skill.** Rich in-chat Markdown rendering with nested inline styles (`**bold _italic_**`, `~~strike~~`, `<sub>`, `<sup>`, `<ins>`, `<kbd>`, `<br>`), task lists (`- [x]`), GitHub Alerts (`NOTE`, `TIP`, `IMPORTANT`, `WARNING`, `CAUTION`), aligned pipe tables, collapsed `<details>` sections, footnotes (`[^1]`), block/inline math (`$$…$$`), `diff` highlighting, diagram badges (`mermaid`, `geojson`, `topojson`, `stl`), autolinks (URLs & emails), and HTML comment stripping — plus the bundled [`github-formatting`](app/src/main/assets/skills/github-formatting/SKILL.md) skill.

- **Undo / redo file edits.** Every editing turn is a checkpoint: `/undo` reverts the last turn's file changes and `/redo` re-applies them. Result shown in a dismissible banner.
- **Stop really stops.** Streaming reads are cancelled immediately (OpenAI, Anthropic, MCP); a **Task stopped** dialog offers Continue, and a persistent stopped notice keeps Continue / Dismiss.
- **REA & Craft Anything (optional, full build).** Install, update or remove both CLIs inside Ubuntu Linux from **Settings → Reverse engineering** — engine choices (JADX, Ghidra, extra analysis tools), live step progress, doctor reports, removal confirmations and clean-room guardrails.
- **Instabox cloud builds.** Multiple named machines with per-machine encrypted keys and a default machine; `connection=` on `instabox_exec` / `instabox_send` / `instabox_fetch`; actionable 401/403/404/409 errors; binary-output (exit 65) hint to fetch the file.
- **Cleaner tools & chat UI.** Built-in tools grouped into six collapsible categories; task header with status, checklist progress, current step, instructions, tags and skills; multiple-choice question cards with lettered options, custom answer and Skip.
- **MCP quick connect.** Presets for GitHub, Instabox, Stitch, Notion, Supabase and Vercel; Bearer or custom header auth (`x-api-key`, `x-goog-api-key`), stored encrypted.
- **Browser bottom bar.** Back, Forward, Home, New tab, tab count and More in a Chrome-style bottom navigation bar.
- **Live browser card & desktop extras (0.14.5).** In-chat card with page title, URL, per-step screenshot and current action; desktop vault banner, desktop Dev screen and Troubleshoot & logs; skills visible to the agent again.
- **Leaner requests & background fixes (0.14.1–0.14.4).** Per-turn MCP selection, trimmed old tool results, earlier auto-compaction, per-chat drawer menus, in-app file viewer, scheduled-task alarm only when tasks exist, and foreground-service fixes for scheduled tasks.

Earlier in 0.14: projects with their own chat history, per-answer tokens/cost and context meter with **Compact now**, pasted keys moved to the encrypted vault as `{{secret:…}}` placeholders, **Dev** build/run/test screen, **Troubleshoot & logs**, Extensions hub, browser sign-in popups, and **AgentMT Desktop 1.0.0**. Full history: [`CHANGELOG.md`](CHANGELOG.md).

---

## Core Features

| Area | Capabilities |
| :--- | :--- |
| **AI Chat & Agent** | Streaming Markdown replies with copy-code bar, collapsible Thinking trace, **Plan / Build** modes, **Effort** (`Auto` / `Low` / `Medium` / `High`), searchable Model Hub + recent models, `@` file/folder mentions, subagents, scheduled tasks, loop guard, mid-run steering, and multiple-choice `ask_user` cards. |
| **Tasks, Undo & Stop** | Task header with status pill, checklist progress and current step (expand for steps, instructions, tags and skills); per-turn file checkpoints with built-in `/undo` and `/redo`; immediate Stop with a **Task stopped** dialog (Continue / Close) and a persistent notice. |
| **Tokens & Context** | Per-answer input/output/cached tokens, model and cost row; context-window meter in the composer with **Compact now**; earlier auto-compaction and trimmed old tool results; **Usage & tokens** totals per model, project and chat. |
| **Secret safety** | Keys pasted into chat are moved to the encrypted vault before the message is stored or sent; the model only sees `{{secret:name}}` and tools resolve it on the device. Tool output, history, logs and exports are masked; banner has Undo. |
| **Attachments & Media** | Attach from **Camera**, **Photos**, **Documents**, or an entire **Folder** in chat, plus generated-image previews, in-app file viewer and an interactive Artifacts drawer. |
| **Files & Editor** | Project tree, read / write / edit / unified patch tools, glob & regex grep, built-in code editor with find/replace & undo/redo, syntax-highlighted previews, and in-app viewing of text, images, audio/video, PDF, Office and archive files. |
| **AgentMT Linux (`full`)** | Termux's packages running **natively, no proot**: one-tap install from Linux & tools, then `pkg install python nodejs git clang…`. Used by default by the Terminal, the agent's `run_command` and Linux jobs. The full build is the separate app **`in.agentmt`** targeting API 28. |
| **Linux distro (`full`)** | Ubuntu or Alpine Linux inside the app (glibc software) using **uProot** (default) with automatic **PRoot** fallback, interactive terminal view, and toolkits for **Node (`pnpm`)**, **Python**, **Go**, **Rust**, **C/C++**, **Java/Android**, and **Godot 4**. |
| **Reverse engineering (`full`, opt-in)** | **REA** (JADX / Ghidra / extra analysis tools) and **Craft Anything** (early alpha) install inside Ubuntu Linux; agent tools `rea_exec`, `rea_info`, `craft_exec`, `craft_info` are offered only when recent messages mention reverse-engineering work. See [Reverse Engineering](#reverse-engineering-with-rea--craft-anything). |
| **Connect to PC** | Run `node agentmt-pc.mjs` on Windows/macOS/Linux, pair in **Settings → Computers & servers → Connect to PC**, and the agent runs commands (`run_command` environment `pc`) and edits files on your computer over Wi-Fi. See [pc/README.md](pc/README.md). |
| **Tools & Skills** | Categorized Tools screen (**Built-in**, **MCP**, **Skills**, **Plugins**); built-in tools grouped into six collapsible sections; skills from GitHub / skills.sh / plugins / project; extension tools (`ext__<extension>__<tool>`) with per-extension storage and host-permission-scoped scripting. |
| **Multi-Provider Models** | 200+ OpenAI-compatible, Anthropic, Google Gemini, OpenRouter & local presets, provider/free-model filters, fallback routing profiles, key rotation, and encrypted JSON backups. |

---

## Reverse Engineering with REA & Craft Anything

Optional, opt-in, full build only (64-bit ARM phones): both CLIs install inside AgentMT's **Ubuntu Linux** subsystem and are managed from **Settings → Reverse engineering**.

- **REA** (`rea-agents`, Node 22.23.4+ / 24.22.1+ / 26.12.1+): reverse-engineering agent for APKs, native binaries, JavaScript/.NET apps, firmware and network captures. Choose engines when installing:
  - **Android / APK engine (JADX headless)** — jadx-headless-mcp 0.7.1 (built on jadx-core) decompiles APKs and DEX; installed from a pinned jar with SHA-256 verification.
  - **Native binary engine (Ghidra 12.1.x)** — disassembly and decompiler; building its native decompiler on a phone can take 10–30 minutes.
  - **Extra analysis tools** — rizin, gdb, wabt, tshark, binwalk, apktool, adb, pwntools, mitmproxy, unblob (larger download).
- **Craft Anything (early alpha)**: studies how websites, apps, games, binaries, Android/APK, Electron/JavaScript and firmware work, and compares your own rebuild against the original. Installs the newest prebuilt Linux release for the phone's CPU; deep studies reuse REA's Ghidra engine and Java when present.
- **Setup experience**: install, update and remove per tool; step progress (`Step 3/9 · Installing Node.js 22+`), warnings, failures with Retry (finished downloads are kept), doctor reports, setup logs, and a busy notice when another setup or apt job is running. Removing asks for confirmation; the Play build says "Not available in this build".
- **Agent guardrails**:
  - Tools are gated by `ToolGate`: `rea_*` / `craft_*` are offered only when recent messages mention reverse-engineering work (APK, JADX, Ghidra, decompile, Craft Anything, REA…) or the chat already used them. Their tool descriptions and the bundled `reverse-engineering` / `craft-anything` skills tell the agent to check `rea_info` / `craft_info` and load the matching skill before the first run.
  - Output above ~30 KB is saved to a log under `/root/work/rea_out` or `/root/work/craft_out`; only the beginning and end return inline, with the log path for `head` / `tail` / `grep`.
  - Craft Anything runs in **clean-room mode by default**. `--deep` is only for software the user owns or may examine.
  - Mutating Craft subcommands (`rebuild`, `setup`, `mcp`, `*_change`) are **blocked** for the agent — it studies with `craft_exec` and writes your own implementation with the normal file tools.
  - Analyze only software you own or are authorized to examine; never bypass DRM, logins, paywalls or anti-cheat.

---

## One-Tab Browser & Encrypted Vault

AgentMT pairs an agent-controlled WebView with mobile-friendly Chrome ergonomics and strict on-device credential privacy:

- **Chrome-style controls**: top bar with page title / overlay plus a bottom navigation bar — **Back**, **Forward**, **Home**, **New tab**, **tab count** (opens the tab switcher sheet) and **More**.
- **Live browser card in chat**: while the agent browses, a card shows the page title, URL, a screenshot refreshed after each browser step and the current action ("Clicking element [4]"). Tap it to open the full Browser; it gives way to the docked Watch Live panel when that one is on.
- **One-Tab Mode & Chrome Custom Tabs**: clean single-tab browsing with a tab-switcher sheet and **Use Chrome Tab** handoff for Google Sign-In / OAuth flows.
- **Aligned Client-Hints (`androidx.webkit`)**: matches `User-Agent` with Chromium `UserAgentMetadata` (`Sec-CH-UA` & `navigator.userAgentData`) across mobile and desktop modes.
- **React & Async JS ready**: `autofill` and `type` sync controlled React inputs (`_valueTracker` reset), and `browser(action="run_js")` supports `async`/`await`.
- **Gate detection (safe handoff)**: detects Google Sign-In blocks, Cloudflare Turnstile, reCAPTCHA and hCaptcha (`[GATE_DETECTED]`) so the agent pauses and hands verification to you instead of blind-retrying. Sign-in popups keep `window.opener`; unattended "Leave this page?" prompts are accepted.
- **Blind-autofill credential vault**: store site logins encrypted with **Android Keystore**; passwords stay blurred in Settings and hidden from the LLM while injected directly on matching domains.
- **Built-in DevTools & privacy**: 1-tap **Clear Cache & History** (with optional cookie/sign-out clear), live **Console / Storage / Info** inspector, Chrome extension (`.crx` / zip) and userscript support.

---

## Universal Plugins & MCP

Manage local tools, MCP servers, browser automation scripts, skills and plugin bundles from **Tools** (`Built-in` | `MCP` | `Skills` | `Plugins`):

- **MCP quick connect**: presets for **GitHub**, **Instabox** (`x-api-key`), **Stitch** (`x-goog-api-key`), **Notion**, **Supabase** and **Vercel**, plus custom server URLs.
- **Flexible auth**: Bearer tokens (`Authorization: Bearer …`), custom header auth (`x-api-key`, `x-goog-api-key`, …) stored encrypted in the vault, and OAuth (authorization code + PKCE with dynamic client registration) for remote MCP servers.
- **Local worker & remote MCP**: remote servers over Streamable HTTP (JSON or SSE responses), or local stdio workers inside Linux (`linux:<command>`, e.g. `linux:rea mcp`) with Node/Python installed.
- **Multiple install sources**: install plugins/skills from local `.zip` archives, GitHub plugin repositories (`marketplace.json`, `plugins.json`, `*-plugins.json`), direct JSON manifests, skills.sh links or remote MCP URLs. GitHub-installed plugins support **Update** without losing their enabled state, skills or MCP wiring.
- **Slash commands & script sync**: enabled plugin commands appear in chat via `/plu:<id>`, and plugin browser scripts sync live to the in-app WebView.
- **Extension runtime**: enabled extensions' `mcp_tools` and workers register on the device; each extension gets its own storage area, workers use a host-safe origin, and `chrome.scripting` only reaches tabs covered by the manifest's host permissions.

---

## Remote VPS, Search & Cloud (Opt-In)

- **Instabox cloud machines**: add multiple named machines (**Settings → Computers & servers → Advanced → Instabox machines**) with machine ID, `ibk_…` API key (encrypted per machine), API base, a default machine and per-machine **Test**. Agent tools:
  - `instabox_exec` — run heavy remote commands (APK/Gradle builds, renders, large searches); options for `connection`, `timeout_seconds`, `cwd`, `envs`.
  - `instabox_send` — upload project files to a remote path.
  - `instabox_fetch` — download remote files back into the project (max 50 MB).
  - Structured errors for 401/403/404/409 explain missing scopes (`machines:write`, `images:read`) or a stopped/paused machine; binary output (exit 65) returns a hint to fetch the file instead.
- **Multi-host VPS SSH & SFTP**: multiple servers with optional groups, vault-encrypted SSH keys or passwords, key file import (`.pem` / `id_rsa`), live connection testing, and an interactive **SSH Shell** sheet. **Add server** accepts a pasted `ssh root@host -p 22` command (or `user@host:port` / `ssh://` link) and fills host, user and port automatically. The `vps` tool supports exec, upload, download, test and list.
- **Free web search + SSRF-hardened fetch**: works out-of-the-box with free built-in search (`Auto`) or optional user-supplied search / Jina keys, plus public-DNS-validated `web_fetch` (private/loopback/link-local/metadata IPs blocked, per-hop redirect validation).
- **Developer integrations**: GitHub CLI setup (`github_auth`), Notion, Supabase, Vercel, Google Stitch MCP one-click connect, Telegram bot delivery/inbox, and image generation (Nano Banana via your Gemini key).

---

## Privacy & Background Stability

- **On-device security**: zero telemetry or analytics, Android Keystore encryption for API keys/logins/SSH/MCP secrets, redacted sensitive errors, and local crash diagnostics.
- **Local history controls**: undo checkpoints stay in memory per chat (newest 20), never on disk; Troubleshoot & logs keeps a masked 600-entry in-memory ring buffer (export only when you ask); clearing cache/history leaves your projects untouched.
- **Keep-alive & performance**: `largeHeap` support, `onTrimMemory` WebView cache trimming, sticky foreground `AgentService` with clean `WakeLock` lifecycle, scheduled tasks holding the foreground service while running, and the task alarm armed only when a scheduled task exists.
- **Approvals first**: three approval modes, ordered allow/ask/deny rules, in-chat approval cards, and "Always allow" creating an exact-target rule. Plan mode is read-only.

---

## Desktop (Windows, macOS, Linux)

**AgentMT Desktop 1.0.0** is the same agent on your computer: chats with streaming, providers & keys, routing/fallback,
model and effort picker, approvals and rules, MCP servers and skills, in the same dark "Nova" look. It shares its agent core
(`:core`) with the Android app, and `run_command` runs in your computer's own shell: **bash** on macOS and Linux, **PowerShell**
on Windows, in the project folder you open, as you (with approvals). It also includes a **Dev** screen (detects the open
folder's project type and runs Build / Run / Test in your own shell with a terminal panel), **Troubleshoot & logs** (filter,
copy, export, keys masked) and the vault-saved banner with Undo when a pasted key is moved to the desktop vault.

**Download**: open [Actions → Desktop](https://github.com/inyogeshwar/AgentMT/actions/workflows/desktop.yml), pick the latest
green run and download the artifact for your system (you need to be signed in to the repo):

| Artifact | Contains |
| :--- | :--- |
| `AgentMT-desktop-windows` | `AgentMT-1.0.0.msi` and `AgentMT-1.0.0.exe` (per-user install, no admin) |
| `AgentMT-desktop-macos` | `AgentMT-1.0.0.dmg` (Apple Silicon runner build) |
| `AgentMT-desktop-linux` | `agentmt_1.0.0-1_amd64.deb` and `agentmt-1.0.0-1.x86_64.rpm` |

The installers are **not code-signed** yet:
- **Windows**: SmartScreen says "Windows protected your PC" → **More info → Run anyway**.
- **macOS**: Gatekeeper blocks the first launch → right-click AgentMT in Applications → **Open** → **Open**, or run
  `xattr -dr com.apple.quarantine /Applications/AgentMT.app`. The DMG is built on an Apple Silicon runner (arm64).
- **Linux**: `sudo apt install ./agentmt_*.deb` or `sudo dnf install ./agentmt-*.rpm`; AgentMT appears in the Development menu.

**Your data** stays on your computer, in `%APPDATA%\AgentMT` (Windows), `~/Library/Application Support/AgentMT` (macOS) or
`~/.local/share/AgentMT` (Linux; `$XDG_DATA_HOME/AgentMT` when set): `agentmt.db` (chats, providers, rules, MCP), `settings.json`,
your skills, and API keys in `vault.bin`, encrypted with AES-256-GCM under a key file only your user can read (not the OS keychain).
Set `AGENTMT_HOME` to use another folder.

Not in the desktop app (phone-only): AgentMT Linux and Termux, REA / Craft Anything, the built-in browser and its vault, Connect to PC,
VPS/Instabox, image generation, plugins from GitHub and backups. Local MCP servers work with `stdio: <command>`.

Build it yourself (JDK 17+): `./gradlew -Pagentmt.desktopOnly=true :desktop:run`, or
`:desktop:packageDistributionForCurrentOS` for an installer. `-Pagentmt.desktopOnly=true` skips the Android app, so no Android SDK is needed.

---

## Quick Start

1. **Install APK**: download the latest published **Release APK** from [GitHub Releases](https://github.com/inyogeshwar/AgentMT/releases) — `full` (`in.agentmt`, includes on-device Linux and the optional REA/Craft tools) or `play` (`com.inyogeshwar.agentmt`, no native Linux downloads; get it from the Play build repo when published). To try the unreleased changes above, build `main` as shown below.
2. **Add a provider**: open **Settings → Models & providers** and add your API key (supports free-tier & custom endpoints).
3. **Open a workspace**: pick or open any folder under **Projects**.
4. **Start building**: type a prompt, use `@` to reference files/folders, `/plu:` for plugin commands, `/undo` or `/redo` to step file edits back and forward, or switch between **Plan** and **Build** modes.

---

## Build from Source

**Package:** `in.agentmt` (full, target SDK 28) · `com.inyogeshwar.agentmt` (Play, target SDK 36) · **Min SDK:** 26 · **Version:** `0.14.5` (`versionCode 31`)

```bash
# Core JVM tests + Full debug APK
./gradlew :core:test :app:testFullDebugUnitTest :app:assembleFullDebug

# Full Release APK / AAB (includes on-device Linux + optional REA/Craft tools)
./gradlew :app:assembleFullRelease
./gradlew :app:bundleFullRelease

# Play-compatible Release APK / AAB (no embedded Linux binaries)
./gradlew :app:assemblePlayRelease

# Desktop app (no Android SDK needed): tests, run, installer for this OS
./gradlew -Pagentmt.desktopOnly=true :desktop:test :desktop:run
./gradlew -Pagentmt.desktopOnly=true :desktop:packageDistributionForCurrentOS
```

- Release builds are R8-shrunk with the baseline profile and signed with `keystore.properties` when present; without it they are signed with the debug key for sideloading/testing.
- Modules: `:core` (plain Kotlin/JVM: LLM clients, routing, ToolGate, permissions, AgentEngine, EditHistory checkpoints, portable tools, MCP, Room entities/DAOs), `:app` (Android), `:desktop` (Compose Multiplatform).

---

## Documentation & Links

- [`CHANGELOG.md`](CHANGELOG.md) · [`DECISIONS.md`](DECISIONS.md) · [`RELEASE_NOTES.md`](RELEASE_NOTES.md) · [`POLISH_NOTES.md`](POLISH_NOTES.md)
- [`REFERENCES.md`](REFERENCES.md) · [`REPOS.md`](REPOS.md) · [`LICENSE_AUDIT.md`](LICENSE_AUDIT.md) · [`pc/README.md`](pc/README.md) · [`native/termux-jni/README.md`](native/termux-jni/README.md)
- In-app docs: **Settings → About → Features & documentation** (`About`, `Features`, `Privacy`, `Terms`) and **Open source licenses**
- Design v2 base: https://github.com/yogesh670/agentmt-design-v2
- Google Play variant: https://github.com/inyogeshwar/agentmt-play

<details>
<summary>Supported GitHub Flavored Markdown (GFM) quick reference</summary>

- **Inline:** `**bold**`, `*italic*`, `***both***`, `~~strike~~`, `` `code` ``, `<sub>`, `<sup>`, `<ins>`, `<kbd>`, `<br>`, escaped chars, URL & email autolinks
- **Blocks:** Headings (`#`–`######`), rules, nested & task lists (`- [ ]` / `- [x]`), multi-line & nested blockquotes, GitHub Alerts (`[!NOTE]`/`TIP`/`IMPORTANT`/`WARNING`/`CAUTION`)
- **Advanced:** Aligned tables (`:---` / `:---:` / `---:`), collapsed `<details>`, footnotes (`[^1]`), `$$…$$` math, `diff`/`patch` highlighting, diagram headers (`mermaid`, `geojson`, `topojson`, `stl`), HTML comment stripping

</details>
