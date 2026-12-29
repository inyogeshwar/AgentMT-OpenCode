# AgentMT 0.14.5 — release notes

**Version:** `0.14.5` (`versionCode 31`) · **Min SDK:** 26 · **Namespace:** `com.inyogeshwar.agentmt`
**Packages:** `in.agentmt` (full build, target SDK 28) · `com.inyogeshwar.agentmt` (Play build, target SDK 36, `versionName 0.14.5-play`)
**Branch:** `main` — latest published GitHub release is `v0.14.4`; `v0.14.5` and the changes below are on `main`. Full history is in [`CHANGELOG.md`](CHANGELOG.md).

AgentMT is an on-device coding agent for Android: it reads and edits project files, runs tools inside AgentMT Linux or a Linux distro, controls a built-in browser with an encrypted vault, connects to VPS hosts, Instabox cloud machines and a paired PC, and builds from chat.

## Highlights in this build

### Agent loop
- **Undo / redo file edits**: every editing turn is a checkpoint. `/undo` restores the files of the last editing turn (deleting files it created) and `/redo` re-applies it. New edits clear redo; results show in a dismissible banner.
- **Stop works immediately**: SSE readers for OpenAI, Anthropic and MCP are cancelled with the turn, so Stop does not wait for the next token. Stopping opens a **Task stopped** dialog with **Continue** / **Close** and leaves a persistent notice with **Continue** / **Dismiss**; finished work and file changes are kept.
- **System prompt refresh**: Working style, Task list, Skills, MCP/extra tools, Undo and recovery and Answering sections; `/undo` and `/redo` are suggested as built-in commands.

### REA & Craft Anything (optional, full build)
- **Settings → Reverse engineering**: install, update or remove **REA** and **Craft Anything** inside Ubuntu Linux, with live step progress, warnings, failures with Retry, doctor reports, setup logs and removal confirmations.
- **REA engines**: Android/APK (`jadx-headless-mcp` 0.7.1, pinned SHA-256 jar built on jadx-core), native binary (Ghidra 12.1.x), optional extras (rizin, gdb, wabt, tshark, binwalk, apktool, adb, pwntools, mitmproxy, unblob). Node.js is verified against the official SHASUMS; JADX is pinned by SHA-256; Ghidra and the Craft release are checked against published digests or `SHA256SUMS.txt` when present.
- **Craft Anything (early alpha)**: installs the newest prebuilt Linux release for the phone's CPU and reuses REA's Ghidra when present.
- **Agent tools**: `rea_exec`, `rea_info`, `craft_exec`, `craft_info`, offered only when recent messages mention reverse-engineering work (APK, JADX, Ghidra, decompile, Craft Anything, REA…) or the chat already used them. Large output spills to a log with head/tail returned. Craft is clean-room by default, `--deep` is only for authorized targets, and `rebuild`, `setup`, `mcp`, `*_change` are blocked for the agent.
- Bundled clean-room skills `reverse-engineering` and `craft-anything`.

### Instabox cloud builds & VPS
- **Multiple named Instabox machines** with per-machine encrypted keys, a default machine and per-machine **Test** / **Remove**. `instabox_exec`, `instabox_send` and `instabox_fetch` accept `connection=<name|id>`; fetch is capped at 50 MB.
- **Clearer Instabox errors**: 401/403/404/409 explain the likely cause and required scopes; exit 65 (binary output) tells the agent to fetch the file instead.
- **VPS quick-fill**: paste `ssh root@host -p 22` (or `user@host:port` / `ssh://…`) when adding a server to fill host, user and port; group filter chips when multiple groups exist.

### Chat, tools & browser UI
- **Tools screen**: built-in tools grouped into six collapsible categories (Files & editing, Terminal & runtime, Web & browser, Agent & task, Cloud & remote, Other tools) with counts and descriptions; search, MCP, Skills and Plugins tabs remain.
- **Task header**: status pill, checklist progress, current step and tags at a glance; expand for steps, instructions, tags and skills editors.
- **Question cards**: lettered option cards, custom answer with keyboard send, and Skip.
- **MCP quick connect**: presets for GitHub, Instabox, Stitch, Notion, Supabase and Vercel; Bearer or custom header auth (`x-api-key`, `x-goog-api-key`), encrypted in the vault.
- **Browser**: Chrome-style bottom bar with Back, Forward, Home, New tab, tab count and More, alongside the existing top bar. The 0.14.5 **live browser card** shows the page title, URL, per-step screenshot and current action while the agent browses.
- **Scheduled tasks & background fixes (0.14.4–0.14.5)**: the task alarm exists only while a scheduled task exists; scheduled runs hold the foreground service.

### Desktop (1.0.0)
- The desktop app shares `:core` with Android and now includes a **Dev** screen (detect project type, run Build / Run / Test in your own shell with a terminal panel), **Troubleshoot & logs** (filtered, masked, export/copy) and the vault-saved banner with Undo when a pasted key is moved to the vault.

## Upgrade notes

- **Full vs Play**: full is a separate app (`in.agentmt`) from the Play build (`com.inyogeshwar.agentmt`); moving between them is via **Settings → Backup & restore**. The Play build has no native Linux, no REA/Craft and shows "Not available in this build" on the Reverse engineering screen.
- **Database**: Android Room schema v4 (`MIGRATION_3_4` adds `sessions.archived`); desktop schema v3 adds the matching column. Existing chats, projects, keys, rules and MCP servers are kept.
- **REA / Craft**: nothing is installed automatically. Installing from Settings requires internet; setup shares the Linux package-manager lock and keeps finished downloads on failure for Retry.
- **Instabox**: existing single-machine settings keep working; add more machines under **Settings → Computers & servers → Advanced**.
- **Release signing**: release builds use `keystore.properties` when present; otherwise they are signed with the debug key so they can be sideloaded for testing.

## Verification

- Code build on the Instabox build machine: `:core:test` + `:app:assembleFullDebug` succeeded (APK produced).
- Unit tests cover reverse-engineering tool gating, blocked Craft subcommands and setup marker parsing (`ToolGateTest`) and `ssh` link parsing (`VpsLinkTest`). This docs-only pass did not change code.
