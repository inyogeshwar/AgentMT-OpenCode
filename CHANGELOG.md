# Changelog

All notable changes to AgentMT are documented here. Newest first.

## Unreleased — REA & Craft Anything, Instabox cloud builds, undo/redo, stop fix, tool & browser UI
On `main` after the 0.14.5 changes; `versionName` / `versionCode` stay `0.14.5` / `31` until the next release bump.

### Agent loop
- **Undo / redo file edits.** Each editing turn is a checkpoint: before an agent write tool (`write_file`, `edit_file`, `patch`, `instabox_fetch`) first changes a project file, the file's current bytes are kept once for the turn (created files are remembered as absent). When the turn ends — normally, with an error, or stopped — the checkpoint is recorded for that chat. `/undo` restores the files of the most recent editing turn (in reverse order, deleting files the turn created) and pushes the inverse checkpoint on the redo stack; `/redo` re-applies it. Any new edit clears the redo stack. Stacks are per chat and keep the newest 20 checkpoints in memory. `/undo` and `/redo` are virtual built-in slash commands (listed and suggested while typing), only run while the chat is idle, and report through a dismissible banner ("Undo complete: restored 2 files from the turn starting “…”"). Remote-side writes (`pc_write_file`, `instabox_send`) and manual editor edits are not part of this history. Shared with desktop via `:core` (`EditHistory.kt`).
- **Stop cancels immediately.** Streaming responses for OpenAI, Anthropic and MCP now read on a `Dispatchers.IO` coroutine that forwards SSE events through a channel (`Http.forEachSseCancellable`); cancelling the turn cancels the reader and closes the response, so Stop no longer waits for the next token or EOF. `AgentEngine.stop` also resolves pending approval/question waiters, clears the live approval/question/tool state and cancels the turn job.
- **Stopped state UX.** Tapping Stop opens a **Task stopped** dialog ("finished work and file changes are kept") with **Continue** / **Close**. A persistent stopped banner offers **Continue** / **Dismiss** until the next turn; Continue resumes from finished steps instead of restarting. Partial streamed text is kept as a `_(stopped)_` message and the run is recorded as `cancelled`.
- **Prompt & command help.** The system prompt now has dedicated **Working style**, **Task list**, **Skills**, **MCP and extra tools**, **Undo and recovery** and **Answering** sections, and tells the model that each editing turn is a `/undo` checkpoint.

### Reverse engineering: REA & Craft Anything (full build, opt-in)
- **Settings → Reverse engineering.** New screen with an "REA & Craft Anything" status row on Settings. Both optional CLIs install inside **Ubuntu Linux** (installed automatically if needed); setups and apt installs share the Linux package-manager lock so only one runs at a time, and progress continues if you leave the screen.
- **REA card**: Install / Update / Remove, enable switch, engine checkboxes — Android/APK engine (JADX headless MCP 0.7.1 jar, pinned SHA-256), native binary engine (Ghidra 12.1.x; built on the phone, 10–30 min), extra analysis tools (rizin, gdb, wabt, tshark, binwalk, apktool, adb, pwntools, mitmproxy, unblob); step progress, warnings, failure + Retry, doctor report toggle and setup logs.
- **Craft Anything card (early alpha)**: Install / Update / Remove, enable switch, step progress, doctor report, clean-room default; deep studies reuse REA's Ghidra engine and Java when present.
- **Setup scripts** (`assets/reverse/rea_setup.sh`, `craft_setup.sh`): line protocol `@@STEP i/N title`, `@@WARN`, `@@FAIL`, `@@RETRY`, `@@DONE` parsed into `SetupProgress`; finished downloads are kept for Retry; removes delete the installed CLI, engines and reports (with confirmation) while leaving your projects and other packages. REA downloads a supported Node.js (22.23.4+ / 24.22.1+ / 26.12.1+, SHA-256 checked from the official SHASUMS), installs `rea-agents` from npm, the JADX headless engine (`jadx-headless-mcp` 0.7.1, pinned SHA-256), Ghidra 12.1.x and extras. Craft Anything downloads the newest prebuilt Linux release for the phone's CPU (SHA-256 checked when the release publishes it). Play build / non-arm64 devices show "Not available in this build".
- **Agent tools**: `rea_exec`, `rea_info`, `craft_exec`, `craft_info`, all gated by `ToolGate` — only offered when recent messages mention reverse-engineering work (APK, JADX, Ghidra, decompile, Craft Anything, REA…) or the chat already used them. `rea_exec` / `craft_exec` take `args` (anything after the CLI name) and an optional `timeout_ms` (5 s–30 min, default 5 min). Output up to ~30 KB is returned inline; larger output saves a full log inside Linux (`/root/work/rea_out`, `/root/work/craft_out`) and returns only the head and tail plus the log path. Info tools report install state, versions, setup progress/failure and the latest doctor report.
- **Guardrails**: Craft runs clean-room by default; `--deep` is only for software the user owns or may examine. `rebuild`, `setup`, `mcp` and `*_change` subcommands are refused for the agent (`craftBlockedCommand`). The bundled clean-room skills **reverse-engineering** and **craft-anything** (loaded via `load_skill` before the first call) cover scope/authorization, evidence discipline, log inspection and failure handling.
- **Tests**: `ToolGateTest` covers reverse-engineering gating, blocked Craft mutating commands and setup marker parsing.

### Instabox cloud builds & VPS
- **Multiple named Instabox machines.** Settings → Computers & servers → **Advanced** now manages a list of machines: name, machine ID, `ibk_…` API key, API base, default machine, per-machine **Test** and **Remove**. Keys live per machine in the encrypted vault (`instabox:<id>`); legacy single-machine settings still work on read. Tools `instabox_exec`, `instabox_send` and `instabox_fetch` accept `connection=<name|id>` and default to the selected machine.
- **Actionable Instabox errors**: 401 → key rejected (check key), 403 → missing scope (`machines:write`, `images:read`), 404 → machine not found, 409 → machine stopped/paused (next exec wakes it). Exit code 65 (command succeeded with binary output) returns a hint to use `instabox_fetch` instead of printing gibberish. `instabox_fetch` downloads up to 50 MB into the project (refuses larger without leaving a partial file).
- **VPS quick-fill.** In **My VPS servers → Add server**, paste an `ssh …` command, `user@host:port` or `ssh://` URL into the new "Quick fill from ssh command" field (or the host field): `SshLink` extracts host, user and port (`-p`, `-l`, user@host, IPv6 brackets). Hosts screen gains group filter chips when more than one group exists; the SSH Shell sheet and key-file import remain. Covered by the new `VpsLinkTest`.

### Tools & chat UI
- **Categorized Tools screen.** The **Built-in** tab groups all built-in + extra tools into six collapsible sections with counts and one-line descriptions: **Files & editing**, **Terminal & runtime**, **Web & browser**, **Agent & task**, **Cloud & remote**, **Other tools** (extension/connector tools). Search still filters all tools; MCP, Skills and Plugins keep their own tabs.
- **Task header (`TaskHeader`).** Compact header with tappable status pill (To do / In progress / Blocked / Done), checklist summary ("2 of 5 steps done · 1 in progress"), current-step preview, progress bar and tag pills. Expanding shows styled steps (done / active / blocked / to do), an instructions editor, tags editor and skills editor.
- **Question cards (`ask_user`).** Answer options render as lettered cards (A, B, C…), with a custom-answer field that sends from the keyboard, plus Skip.
- **MCP quick-connect presets & auth.** Add MCP server shows quick-connect chips for GitHub, Instabox, Stitch, Notion, Supabase and Vercel. Choosing Instabox sets `x-api-key`, Stitch sets `x-goog-api-key`; the token field names the header it will send. Bearer tokens are stored in `mcp:<id>`; custom-header tokens are stored as encrypted JSON in `mcp:<id>:headers`. Deleting a server removes both. The URL hint mentions `linux:rea mcp` for local stdio servers.
- **Browser bottom navigation bar.** A Chrome-style bottom bar adds Back, Forward, Home, New tab, a tab-count button (opens the tab switcher sheet) and More, alongside the existing top bar, menus, DevTools and extensions.
- **Instabox/VPS settings grouping** now lives under **Computers & servers** (Instabox, Stitch/Jina/Gemini keys folded under "Advanced"), with REA / Craft Anything listed under **Reverse engineering**.

## 0.14.5 — live browser in chat, desktop Dev and logs, review fixes
- **Live browser card in chat.** While the agent uses the built-in browser (or an extension tool), the chat shows a card with the page title, URL, a screenshot refreshed after every browser step and what it is doing now ("Clicking element [4]"). Tap it to open the full Browser. When the turn ends the card goes away and the steps stay in the "Worked" row. It replaces the docked Watch Live panel when that one is off or hidden, so only one live view shows.
- **Desktop: vault banner.** A key pasted into a desktop chat shows "saved to vault as {{secret:…}}" with Undo, like on the phone.
- **Desktop: Dev screen.** Detects the open folder's project type (same detection as Android) and runs Build / Run / Test in your own shell, with a terminal panel (masked output, Stop).
- **Desktop: Troubleshoot & logs.** The in-memory event log with filters (all / tools / problems), Copy, Export to a text file and Clear; keys are masked.
- **Skills are visible to the agent again.** 0.14.3 dropped the skills list from the prompt but load_skill still said "listed in the system prompt", so installed skills were never used. They are listed again, one short line each (capped at 40), honouring disabled and per-task skills.
- **MCP:** up to 10 MCP tools are always offered; the per-server filter from 0.14.3 only applies above that, so a small server does not have to be named to be used.
- **Extensions:** workers of plugin/zip extensions now load (their ids contained ':' which is not valid in the worker's origin); each extension has its own storage and cannot read another's or write outside it; `chrome.scripting` only reaches tabs the manifest's host permissions cover.
- **Scheduled tasks:** the alarm only starts the service when a task is due, and Android 12+'s refusal of a background foreground-service start no longer crashes the app; adding/removing a task arms/cancels the alarm right away.
- **Browser:** an unattended "Leave this page?" prompt is accepted so the agent's navigation is not silently blocked.
- **File viewer:** large text files read only the first 512 KB instead of loading the whole file into memory.
- Version 0.14.5 (31).

## 0.14.4 — background fixes
- **No wakeups without tasks.** The 15-minute task alarm was armed forever, even with no scheduled task. It is now only armed while a task exists and cancelled when the last one is removed.
- **Scheduled tasks hold the foreground service.** A scheduled task's turn now holds `AgentService` (with its wake lock) like a chat turn, so Android does not kill it mid-run; the two services no longer fight over the foreground slot, and progress notifications are separate.

## 0.14.3 — smaller requests, more room to work
Every step sent the full tool schema of everything, every MCP tool of every connected server, every skill's description and one line per installed tool, so a lot of the context window was gone before the chat even started.
- **Only the MCP servers a turn needs.** A connected MCP server's tools are offered when you mention it, when the agent already used them in this chat, or when you ask about MCP/all servers. Other servers stay connected but out of the request.
- **Old tool results are trimmed.** Results beyond the newest steps keep 1.5k characters instead of filling the window until the whole chat is summarized.
- **Leaner system prompt.** Skills are listed only as names in the load_skill tool (their description is read when loaded), installed tools are grouped per source instead of one line each, and the Android build note is a few lines.
- **Earlier auto-compaction.** The default is now ~40k tokens of history (still capped at 75% of the model's window), and the setting offers 20k/40k/60k/120k.
- Version 0.14.3 (29).

## 0.14.2 — chat list fixes in the drawer
- **Per-chat 3-dot menu.** Every chat row in the drawer has its own options button (Pin, Rename, Move to project, Delete) opening next to the row; long-press still works.
- **Search shows a flat list.** Searching chats no longer keeps results hidden inside collapsed project groups: matches are ordered by relevance with their project name, and projects follow that order.
- Version 0.14.2 (28).

## 0.14.1 — smoother streaming, files open in the app
- **Typing no longer blinks the chat.** Message rows only fade in when the answer is finished; while the agent streams, the list updates without per-item animations.
- **Every file opens in-app.** Tapping a file chip now shows it inside AgentMT: text and code inline (monospace, scrollable), images with pinch zoom, video/audio in the player, and PDF, HTML, SVG, Word, Excel, PowerPoint, ODT and RTF through the offline WebView. Archives (zip/jar/apk/docx...) list their entries and small text entries open on tap; unknown types offer "Open with another app" and Share. APKs still go to Android's installer.
- Version 0.14.1 (27).

## 0.14.0 — projects, tokens, secret safety, Dev
### Extensions and skills
- **No bundled skills.** The app ships with zero skills: the agent only sees skills you install, enabled plugins provide, or that live in the project folder. The built-in slash commands and task templates carry their instructions inline.
- **Extension tools.** An installed extension whose `manifest.json` declares `mcp_tools` (or a background service worker) is registered and unpacked on the device; its tools appear to the agent as `ext__<extension>__<tool>` and ride with the browser, so they can use the open tabs. Settings → Extensions lists them with enable/remove, and disabling one stops its worker.
### Projects and chats
- Chats live inside a project: pick a folder or clone from GitHub, grant access, and each project keeps its own history (move/adopt chats, no duplicates).
### Answers
- Inter for text and JetBrains Mono for code (bundled, SIL OFL 1.1). Consecutive tool steps fold into one "Worked 12s · 3 tool calls" row.
- Files the agent mentions are tappable chips: images open in a viewer, video/audio play inline (seek, ±10 s, fullscreen), APKs go to the installer.
- Attachments: photos, files, a folder's files, or **a whole folder as one .zip** (the model sees the archive's file list and can unzip it). Tap an attachment in your own message to view or open it.
### Tokens and context
- Every answer records input/output/cached tokens and the model (Room schema 2→3 on Android, 1→2 on desktop; old rows read 0). A small row under each answer shows tokens and cost; tap for details.
- Context meter ring in the composer with what fills the window, and **Compact now**.
- **Settings → Usage & tokens**: totals per model, project and chat.
### Secret safety
- Keys pasted into chat (OpenRouter `sk-or-`, OpenAI `sk-`/`sk-proj-`, Anthropic `sk-ant-`, Google `AIza`, GitHub `ghp_`/`github_pat_`/`gho_`, AWS `AKIA`, Slack `xox`, Hugging Face, Groq, and other high-entropy tokens) are moved to the encrypted vault before sending and replaced with `{{secret:name}}`. The model never sees the value; tools get it on the device when they run, and tool output, history, logs and exports are masked. A banner says "… saved to vault" with **Undo**. Switch: Settings → Agent behaviour → Protect pasted keys. Shared with desktop via `:core`.
### Dev
- New **Dev** screen (drawer tile and Settings): detects Gradle/Android, Flutter, Node/React, Python, CMake/Make, Rust, Go and Godot projects, installs the toolchain into AgentMT Linux with one tap, and runs Build / Run / Test in a terminal tab so output streams live. The Ubuntu stack kits moved here from the Linux screen (one place for app and game building).
### Troubleshoot & logs
- Settings → About → **Troubleshoot & logs**: in-memory event log (runs, tool calls, Linux jobs, errors, vault events), run history, installed tools/MCP, last crash. Export shares a masked text file.
### Browser
- `window.open` sign-in popups keep `window.opener` (OAuth "Sign in with…" works); other new windows still load in the current tab. No `X-Requested-With` header. Clear Google note: sign in yourself; if Google blocks the in-app browser, **Sign in with Chrome Tab** (that session stays in Chrome).
### Extensions
- Settings → **Extensions** is the one place for GitHub (token moved here from Profile), MCP, plugins, skills and browser add-ons.

## Desktop 1.0.0 — AgentMT for Windows, macOS and Linux
- **New desktop app** (`:desktop`, Compose Multiplatform): chats with live streaming and thinking, tool cards, Plan/Build toggle,
  steering while a task runs, attachments; **Providers & keys** (200+ catalog providers, several keys per provider, fetch/test);
  **Routing & fallback** profiles; model and effort picker; **approvals** (Allow once / Always / Deny, approval modes, allow/ask/deny rules);
  **MCP servers** (https or `stdio: <command>` through the local shell); **Skills** (built-in, yours, project); settings in the Nova look.
- `run_command` uses the machine's shell: bash (zsh/sh fallback) on macOS/Linux, PowerShell on Windows, inside the opened project folder;
  background processes via `background_process`.
- Storage in the OS app-data folder: Room on the bundled SQLite driver, `settings.json`, AES-256-GCM encrypted `vault.bin` for keys.
- Installers: MSI + EXE (Windows), DMG (macOS), DEB + RPM (Linux), built by the new **Desktop** GitHub Actions workflow
  (Run workflow, or push a `desktop-v*` tag); unsigned for now.
- Headless smoke test: a fake OpenAI-compatible server drives AgentEngine through a real `run_command` and an answer.

### Android (no visible change)
- The agent moved into a shared Android-free `:core` module (LLM clients, routing, ToolGate, PermissionEngine, SystemPrompt, AgentEngine,
  file/patch/diagnostics/web/skill/todo/ask/subagent tools, MCP client, Room entities/DAOs, settings model). The Android app plugs in its
  database, vault, settings, run_command/Linux/browser tools, foreground service, done voice and attachments through small interfaces and hooks.
  Prompt text, tool order and the Room schema are unchanged.

## 0.13.0 — "Nova": faster answers, calmer agent, one place per thing, a look of its own
### 1. Faster first token, smoother streaming
- **Connection pre-warm**: when a chat opens and when you start typing, AgentMT opens the TLS connection to the current provider, so the request skips DNS + TCP + TLS setup.
- **Less work before the request**: MCP servers' tool lists are cached for 10 minutes and fetched in parallel with an 8 s cap per server (they were fetched one by one on every turn). Secret-vault reads cache the Keystore key and decrypted values (every key read was a Keystore IPC + AES decrypt). Skills and the system prompt are built off the main thread.
- **Smaller requests**: greetings and thanks ("kaise ho", "thanks", "good morning") go out with a short prompt and **no tools**; heavy tools are only sent when the message needs them (see 2). Fewer tokens = faster first token.
- **Smooth streaming**: the chat screen no longer recomposes on every token: only the streaming row collects the growing text. Finished paragraphs are parsed once; only the paragraph being written is re-parsed. Auto-scroll follows the answer at most ~8×/s. New thinking indicator (pulsing orb + wave dots + current step). Tool-call cards and new messages fade in.
- Reasoning effort defaults to **Auto** (existing installs are moved to Auto once).

### 2. The agent no longer opens the browser by itself
- Browser tools (`browser`, `browser_read`, `install_browser_extension`) are offered only when a message asks for website/browser work (a URL or domain, "website", "browser", YouTube…), or the browser was already used in this chat. Same for remote machines (`vps`, `instabox_*`), image generation and `github_auth`. The phone-bridge prompt section only appears when a message is about the phone.
- System prompt and tool descriptions now say: answer small talk in text, never open the browser unless asked, use web_search/web_fetch for facts.
- New switch **Settings → Browser → Offer the browser on every message** (off by default) for people who want the old behaviour.

### 3. One place per thing
- Drawer: brand header without a gear; tiles **Tasks · Terminal · Browser · Runs**; the footer is the single way into **Settings**. The drawer's "More" menu (Runs / Tools / Connect to PC / Linux / Settings duplicates) is gone. Files lives in the chat's top bar only (removed from the drawer and the chat's ⋮ menu); the chat top bar has no second Settings gear.
- Settings: **Models & providers** (routing & fallback live inside it; the separate Settings row is gone), **Agent behaviour**, **Tools, skills & MCP**, **Linux & terminal**, **Browser**, **Computers & servers** (Connect to PC + SSH/VPS merged into one entry), **Appearance**, **Profile & storage** (no second Backup row), **Backup & restore**, **About**. Instabox and the Stitch/Jina/Gemini key fields are folded under "Advanced" (shown open when an Instabox machine exists). Nothing was deleted from the code.

### 4. New look: "Nova"
- Dark-first theme (new installs start in Dark; your chosen mode is kept), cool graphite / slate neutrals instead of warm cream, an **indigo-violet** accent with **teal** for live state, and **sans-serif everywhere** (no serif headlines). New default palette **Nova**; the old warm "Ember" palette is retired (mapped to Nova). Cyan, Midnight, Emerald, Ocean, Rose and Material You dynamic colour stay.
- New logo tile colours (indigo → violet) for the in-app mark, launcher icon background and splash.
- New home: left-aligned gradient headline "What should we ship today?", a status strip (project · model, both tappable) and a horizontal rail of quick starts.
- New composer: gradient focus border, model chip with a live dot and chevron, rounded-square gradient send button. Model sheet: "Model & effort" header, swipe to close, accent bar on the active model.

### 5. Terminal, Termux-style
- Two fixed rows of extra keys that fill the width, Termux layout: `ESC / - | HOME ↑ END PGUP` and `TAB CTRL ALT ~ ← ↓ → PGDN`. Pure black background.
- Sessions are numbered tabs (1, 2, 3 · shell title) with a compact close and a **+** at the end, so two shells never look the same. AgentMT Linux stays the default shell when installed.

### 6. Fixes
- A malformed tool-call row can no longer crash the chat screen (it is skipped).
- Tests: new `ToolGateTest` (small talk, browser/remote/image gating, streaming split); `AppLaunchTest` follows the new navigation and checks Routing has only one entry.

## 0.12.0 — AgentMT Linux (native) and Connect to PC
### AgentMT Linux: Termux packages, natively, no proot (full build)
- The full build now has the application id **`in.agentmt`** (10 characters, like `com.termux`) and targets **API 28** so it may run programs from its own storage. It installs as a **separate app** next to the old `com.inyogeshwar.agentmt`; chats, settings and keys do not move over automatically (use Settings → Backup & restore). The Google Play build keeps `com.inyogeshwar.agentmt` and target API 36 and has no Linux.
- **Linux & tools → AgentMT Linux → Install** downloads Termux's official aarch64 apt bootstrap (newest release from termux/termux-packages, pinned + SHA-256-checked fallback), extracts it and relocates every path from `/data/data/com.termux` to `/data/data/in.agentmt` in place (same length, so binaries keep their layout), recreates symlinks and runs Termux's second-stage setup.
- `pkg install` / `apt install` work: an apt hook (`agentmt-relocate-debs`, AgentMT's own code) rewrites each downloaded .deb for AgentMT before dpkg unpacks it. A "pkg install" field on the card runs installs as a Linux job with a live log.
- Native Linux is used by default by the **Terminal**, the agent's **run_command** (environment `native`) and Linux jobs when installed. The uProot/PRoot Ubuntu/Alpine distro stays available as an alternative (environment `linux`) for glibc-only software; nothing about it was removed.
- run_command can also use the user's own **Termux app** (environment `termux`, via its RUN_COMMAND permission; card on the Linux screen).

### Connect to PC (all builds)
- New companion **`pc/agentmt-pc.mjs`** (one Node 18+ file, no dependencies, MIT): `node agentmt-pc.mjs` on Windows/macOS/Linux, pair with a 6-digit code (HMAC proof, per-phone token, `--root`, `--no-exec`, `--revoke`). See `pc/README.md`.
- **Settings → Connect to PC** (also in the drawer's More menu): find PCs on the LAN or enter an address, pair, rename, remove, pick the PC in use, live reachability.
- While a PC is in use the agent gets run_command environment `pc` (bash or PowerShell, optional cwd) and `pc_read_file`, `pc_write_file`, `pc_list_dir`, with the normal approval flow.

### Tests
- New `NativeLinuxPcTest`: byte relocation (incl. chunk borders), symlinks and tree relocation, apt hook, bootstrap release picking, environment choice, PC pairing proof (matches the companion), discovery reply and address parsing.

## 0.11.1 — "Ember" speed pass
### Faster
- **Release build is now the one to install**: R8-shrunk, non-debuggable, and signed with the debug key when no `keystore.properties` exists, so it can be sideloaded for testing. Debug builds run Compose in the interpreter and feel several times slower.
- **Baseline profile** (`app/src/main/baseline-prof.txt`) + ProfileInstaller: AgentMT's own code is compiled ahead of time on install, including sideloaded APKs. Faster cold start, first chat open and scrolling.
- **Streaming**: reasoning ("thinking") updates are throttled to one UI update per 50 ms like reply text (they were one per token). The context-compaction retry path is throttled too.
- **Markdown**: all parser regexes are compiled once (they were rebuilt for every line of every streamed chunk); code-block syntax highlighting is cached instead of recomputed on every recomposition.
- **Chat transcript**: message → chat-item conversion (JSON + attachment decoding) runs off the main thread and only when rows really change; list items declare content types so Compose reuses them while scrolling.
- **Navigation + drawer** no longer recompose on every streamed chunk: they only watch which chats are running. Drawer search/grouping is cached.
- Fixed Room flows being re-subscribed on every recomposition (chat list, Projects, Runs, Rules screens re-ran their queries many times a second while a reply streamed).

### Plugins
- **Update** for plugins installed from GitHub (plugin review dialog). Keeps the plugin switched on and its MCP servers wired; a failed download leaves the installed version untouched.

## 0.11.0 — "Ember" redesign
### New look
- New **Ember** design system: warm graphite (dark) and warm paper (light) surfaces, one ember-orange brand accent, sage for live/actions. Calm, Claude-style, content first.
- New **logo** — the "Ember Orbit": a `>_` prompt inside an open orbit (the agent loop) with a reasoning spark. New adaptive launcher icon (incl. themed/monochrome icon) and regenerated PNG mipmaps.
- **Animated logo**: draw-on intro (orbit → prompt → spark pop), blinking cursor; the logo spins while the agent is working (top bar + streaming replies).
- **Splash**: animated system splash (Android 12+ animated vector) followed by a short branded Compose splash with wordmark (tap to skip; once per cold start).
- Serif display face for greetings and the wordmark; status/nav-bar icons follow the in-app theme.

### Chat
- Simplified top bar: menu · model (title) · new chat · more. Fits 320dp phones.
- Claude-style composer: one rounded card with the text field on top and attach · Build/Plan toggle · voice/send underneath (saves a whole row).
- Home screen: time-of-day greeting with your name, animated logo, project chip, calmer suggestion cards.
- Assistant replies run full width; user bubbles are solid and rounder.
- Content stays at a readable width on tablets, foldables and landscape.

### Side panel (drawer)
- Rebuilt: brand header, big "New chat", search with clear button, one-row quick actions (Files, Tasks, Terminal, Browser), recents grouped by day, profile footer, "More" menu for Runs / Tools / Linux / Settings.
- Long-press a chat → Pin/Unpin, Rename, Delete (with confirm). Haptic feedback.
- Responsive width (86% of the screen, max 340dp). The drawer can always be swiped closed.

### Onboarding
- 3 steps instead of 5: Welcome → Connect a model (skippable) → Approvals & phone access. The playground project is created automatically.

### New features
- Voice input in the composer (system speech recognizer, no extra permission).
- Copy / Share / Retry actions under the last reply of each turn.
- Copy conversation and Share conversation from the chat menu.

### Bug fixes
- Notification permission was requested on every launch — now only once, and only if not granted.
- Status-bar icons were invisible when the app theme differed from the system theme (e.g. Light app on a dark phone).
- Drawer could not be swiped closed after opening from a non-chat screen.
- Attachment chip had an oversized 48dp remove button that broke the row on small screens.
- Plan-mode hint text overflowed the composer row on small phones.
- Non-clickable cards were still announced as buttons and swallowed touches.
- Possible NPE when writing the GitHub CLI config if the parent directory was null.
- Telegram upload crashed on null form fields.
- Deprecated icon usage fixed.

## 0.10.0
### Linux
- Built-in Linux now runs on **uProot 0.3.2** (no ptrace, in-process seccomp; MPL-2.0) by default, labelled experimental. PRoot stays bundled as a fallback.
- New "Linux engine" setting on the Linux & tools screen (uProot / PRoot). Applies to the next terminal, job or command.
- If uProot is missing or fails a quick start-up check, AgentMT uses PRoot for that run and shows a short note on the Linux screen and in job logs.

## Unreleased (v0.9.7 + features)
### Agent
- Strict Plan/Build agents with tool allow-list, `PLAN_ENTER`/`PLAN_LEAVE` system reminders and an in-chat approval card when switching from Plan to Build.
- Max steps per task is user-set (1–1000 slider); `0` means unlimited. Auto-continue on limit.
- Loop guard (repeated/alternating calls), execution discipline and evidence-based final answers.
- User profile: name and photo; agent is told the user's name. Custom instructions can be typed or loaded from a `.md` file, with an on/off toggle.
- Subagent tool, scheduled tasks (24x7) with optional Telegram delivery, background foreground service.

### Models / providers
- Provider search fixed (name/id/model, locale-safe), one-click enable/disable, free-model filter and provider chips in the model picker, FREE tags.
- API keys: connected/disconnected (green/red) indicator, best-effort account identity (username / name / org) after validation.
- Provider JSON import/export (providers, keys, fallback profiles, settings) with a file picker.
- New presets: WusRouter, 100milionseek, Token Harbor, plus existing 200+ catalog.

### Browser / web
- Nine search engines selectable in Settings (Google, Bing, DuckDuckGo, Brave, Yahoo, Startpage, Ecosia, Mojeek, SearX).
- Netscape cookie-file import into the WebView cookie store; sign in normally or via cookies; userscripts/extensions from zip/folder.

### Cloud / integrations (opt-in)
- Instabox: multiple machines with per-machine encrypted keys, `connection=<name>` tool parameter, "Save machine" button.
- Telegram: bot token + chat ID, message/file delivery, inbox tool, and a bridge service that forwards incoming Telegram messages to the agent.
- Stitch MCP one-click connect with own API key; MCP presets for GitHub, Instabox, Notion, Supabase, Vercel.
- GitHub CLI kit, Godot, Firebase/Supabase/Vercel kits, REA skill references, skills/plugins.

### Files / UI
- All-file previews (images, video frames, text snippets, audio playback, generic chips), editor find/replace and undo/redo, artifacts drawer.
- System details screen, docs (About/Features/Privacy/Terms), responsive font scaling, strict secret redaction and local crash reports.
- v0.9.7 polished visual design preserved throughout.

## 0.9.7-polished
- Base release: semantic Design System v2 UI, full agent loop, Linux/Proot, browser, tools and skills.
