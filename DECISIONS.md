# AgentMT — design decisions

Each entry: what we chose, why, and what it replaces from the architecture pack v1.0.

## D-001 Real app, not a fixture shell (v0.2.0)
All screens now read and write real data. `FixtureStore` is gone. Anything that is not built is absent rather than shown as a working button.

## D-002 ChatGPT/Claude-style navigation
A left drawer (chats grouped by day, search, pin by long-press) replaces the four-tab bottom bar from docs/03. Chat is the home screen; Files, Runs, Tools and Settings open from the drawer. Reason: the owner asked for the feel of the ChatGPT / Claude mobile apps, where the conversation fills the screen.

## D-003 Storage: java.io.File + All files access, plus app-private projects
docs/12 specified SAF for every file operation. The agent's tools (glob, grep, edit, shell in the project folder) need real paths, and SAF DocumentFile is too slow for recursive search. So:
- New projects are created in the app's external files dir (no permission needed).
- Opening any other folder uses the SAF folder picker to choose it, converts it to a path, and requires MANAGE_EXTERNAL_STORAGE ("All files access").
- Every tool path is resolved inside the project root; escaping it is refused (Workspace.resolve).
Play Store note: MANAGE_EXTERNAL_STORAGE needs a policy declaration. Fine for sideloading and for a coding-agent use case.

## D-004 Manual DI
`AppContainer` builds Room, the Keystore vault, settings, skills and the agent engine. No Hilt/Koin yet; one container keeps the build simple and fast. Revisit if modules split.

## D-005 Persistence
Room (`agentmt.db`, schema exported to app/schemas): projects, sessions, messages, runs, providers, rules, mcp_servers. Settings in SharedPreferences behind a StateFlow. Secrets (API keys, MCP tokens) are AES-256-GCM encrypted with an Android Keystore key and never stored in Room or logs.

## D-006 Agent engine
`AgentEngine` is an app-scoped singleton so runs continue when you leave the chat. A foreground service (dataSync) plus a partial wake lock keeps the process alive during a run. Loop: stream → persist assistant message → for each tool call, check rules / approval mode → run → persist result → repeat until no tool calls or max steps.
Providers: OpenAI Chat Completions (works with any compatible endpoint: OpenRouter, Gemini, Groq, DeepSeek, Ollama…) and Anthropic Messages, both streaming with tool calls.

## D-007 Approvals
Three modes (ask before changes [default], ask for everything, auto-approve edits). Ordered rules (first match wins) override the mode. "Always allow" on an approval card creates an exact-target allow rule.

## D-008 MCP
Remote servers over Streamable HTTP (JSON or SSE responses), bearer token optional. Local stdio servers cannot run on Android and are not offered. MCP tools are exposed as `mcp__<server>__<tool>` and default to asking.

## D-009 Shell
`run_command` uses /system/bin/sh (toybox) in the project folder, always behind approval by default. No bundled git/node/gradle; the system prompt tells the model so.

## D-010 Visual identity
Dark default, near-black neutral background, blue primary, cyan secondary, amber for approvals. Icon: terminal chevron + cyan cursor + amber spark on a navy→blue gradient, as an adaptive icon with a monochrome layer. Master art in branding/.

## Not built yet (deliberately hidden)
Voice, remote build runner, git, attachments/images in chat, conversation compaction by summary, undo of file edits, provider export/import.

## v0.3.0 (2026-11-06)
- D-011 Multi-credential providers: keys live in `credentials` (metadata) + vault `cred:<id>`. Legacy `provider:<id>` keys migrate to a "Main" credential on first start.
- D-012 Routing: `RouteRunner` = bounded attempts (default 4, max 8), 180 s pre-first-token deadline, cooldown per key, skip invalid/cooling/capability-incompatible, no fallback after output starts, never after cancel. Pure Kotlin, unit-tested.
- D-013 Room v2 with explicit MIGRATION_1_2 (verified against exported 2.json). No destructive fallback.
- D-014 Workspace backup = zip with manifest, per-table JSON (column-by-column for forward compatibility), files, optional `secrets.enc` (PBKDF2-SHA256 210k + AES-256-GCM). Message/rule ids are reassigned on import.
- D-015 Plugins follow the Claude Code layout; installed disabled; never execute code.
- D-016 Logo drawn in Compose (theme-aware); splash uses values-night colours. Onboarding hero image removed in favour of a live agent demo.
- D-017 targetSdk/compileSdk 36, AGP 8.9.3, Gradle 8.11.1.

## D-018 Crash reporting is local (v0.4.0)
Uncaught exceptions are written to filesDir/last_crash.txt and shown on next launch with Copy. No analytics or network upload.

## D-019 JVM launch tests with Robolectric (v0.4.0)
No emulator in the build sandbox (aarch64, no KVM). AppLaunchTest drives the real MainActivity via Robolectric (LEGACY graphics, Conscrypt off).
Room 2.7 lets tests swap in the bundled SQLite driver (system property agentmt.sqliteDriver) because Robolectric's native SQLite has no linux-aarch64 build. The app itself keeps the platform SQLite.

## D-020 Built-in terminal + Linux via proot (v0.4.0)
Terminal UI = Termux terminal-view/terminal-emulator v0.118.1 (Apache-2.0, JitPack). Linux = Alpine minirootfs 3.24.4 (sha256-checked) run through Termux's proot 5.1.107 build, with libtalloc.
Binaries ship as lib*.so (jniLibs, useLegacyPackaging) because Android 10+ blocks exec from app data (W^X). NEEDED libtalloc.so.2 patched to libtalloc.so so the packager extracts it. arm64 only; other ABIs get the Android shell.
run_command defaults to the Linux environment once installed (environment=android to opt out).

## D-021 Build / Plan agents (from opencode review, v0.4.0)
Plan mode = read-only tool set (Read kinds + web_fetch), plus a system-prompt note. Toggle in the composer. /init writes AGENTS.md; /plan command.

## v0.4.1 — D-022 Terminal view init order
TerminalView.setTextSize must run before setTypeface (renderer created in setTextSize); crash on vivo 1938 / Android 12.

## v0.5.0 (2026-11-07)
- D-023 Linux distros: Ubuntu 24.04.5 (official ubuntu-base arm64 tarball, SHA-256 pinned) or Alpine 3.24.4, both via proot. Ubuntu preferred (glibc, apt). Fake /proc files bound when Android hides the real ones. Pure-JVM TarExtractor, tested on both real tarballs.
- D-024 On-phone APK builds: ApkBuildKit installs JDK 17 (distro pkg), Gradle 8.9, platform-35, build-tools 35 and lzhiyong static arm64 aapt2; ~/.gradle/gradle.properties sets aapt2FromMavenOverride. Agent told how via system prompt only when ready.
- D-025 Tools manager: GitHub repos cloned to /opt/tools/<name> (SKILL.md folders become skills), apt/apk packages, pip packages. Inputs validated by regex; manifest JSON for backup/share/import. Jobs serialized (apt lock).
- D-026 Built-in browser: one shared WebView (cookies shared with agent). Tools browser_read (Read) and browser (Network: open/click/type/scroll/back/run_js) using numbered data-agentmt-id elements.
- D-027 Extensions = userscripts (Tampermonkey format, GM_* shim). Chrome .crx extensions cannot run in Android WebView.
- D-028 Approval mode AutoAll; reasoning_effort sent to OpenAI-compatible APIs only (Anthropic thinking needs signed thinking blocks in tool loops, not supported); TTS voice on task done.

## v0.5.1 / v0.6.0 (2026-11-07)
- D-029 (v0.5.1) AgentService calls startForeground in onCreate and every onStartCommand; stop via "stop" intent with holders (HOLD_AGENT, HOLD_JOBS). Fixes ForegroundServiceDidNotStartInTimeException.
- D-030 Two flavors: `full` (GitHub releases: Linux, build kit, tools, All files access, battery exemption) and `play` (no proot, no runtime-downloaded executables, no MANAGE_EXTERNAL_STORAGE / REQUEST_IGNORE_BATTERY_OPTIMIZATIONS). Reason: Play's Device and Network Abuse policy bans downloading executable code; same reason Termux is not on Play.
- D-031 License rule: from GPL-3.0 projects (termux-app outside terminal-view/emulator, termux-tools, proot-distro, Termux:API) take ideas only, never code. Notices + full texts in assets/licenses, shown in Settings → Open source licenses. See LICENSE_AUDIT.md.
- D-032 libtermux.so rebuilt from unchanged Apache-2.0 termux.c with 16 KB page alignment (Play requirement); pickFirsts makes ours win over the AAR's 4 KB build.
- D-033 Clean-room proot-distro-style distro Back up / Restore / Reset (TarWriter + TarExtractor, .tar.gz) and termux-tools-style Android bridge commands (agentmt-open/-share/-clipboard-get/-set/-notify/-toast) via request files in a bound folder watched by FileObserver.

## D-034 (v0.7.0) Context compaction, background commands & tools kits
Added: context compaction ("summary" rows,
history kept visible, auto at ~60k tokens and on "context too long"), background commands + background_process tool for dev servers,
one-tap kits (Reverse engineering: apktool, radare2, jadx 1.5.6, REA skill; Web dev; Media: ffmpeg + pip yt-dlp), agentmt-install
(REQUEST_INSTALL_PACKAGES, full flavor only), paste a folder path as a project.

## D-035 (v0.8.0) Local stdio MCP via Linux, REA done properly, agent can install tools
- Supports installing skills from chat (`github.com/morluto/rea`), lists npm/pip/git extensions, adds key cooldown reset, custom endpoint presets.
- REA is an npm package (rea-agents, needs Node >=22.23.4) whose MCP server is stdio (`rea mcp`). AgentMT now runs MCP servers written as `linux:<command>` inside proot, one long-lived process per command (StdioMcp), newline JSON-RPC, answers ping/roots.
- RE kit installs Node 22 from nodejs.org, `npm i -g rea-agents`, procps, and auto-adds MCP server "REA" = `linux:rea mcp`.
- New npm tool kind ("Node CLI"); new agent tool install_tool (github/linux/python/npm), Execute approval.
- Routing → Key health: "Reset limit flags" for all keys.
- Known gap: StdioMcp readLine blocks; the timeout is only checked between lines.

## D-036 (v0.8.1) Bundled provider catalog
- Bundled at assets/catalog/providers.json (ProviderCatalog): 211 providers, 5,822 models, rows [id,name,context,tools,in,out,cacheRead,cacheWrite,maxOut]; no keys (models.dev-derived metadata).
- Providers → Add a provider: featured list + search across all catalog providers/models. Onboarding keeps featured only.
- Compaction threshold capped at 75% of the smallest known context window among candidate models.

## D-037 (v0.9.0, 2026-11-07) Use the user's own Termux; Continue instead of restart
- User already has node/python/packages in Termux (GitHub build) and wants AgentMT to use them. Added core/termux/TermuxBridge (public RUN_COMMAND intent, clean-room from the wiki; full flavor manifest declares com.termux.permission.RUN_COMMAND + <queries>). Setting useTermux; run_command environment "termux" (default when on). Termux sees only shared storage.
- MCP "termux:<cmd>": TermuxMcp starts `npx -y supergateway@4 --stdio <cmd> --outputTransport streamableHttp --port P --healthEndpoint /healthz` (supergateway MIT) in Termux and connects to http://127.0.0.1:P/mcp.
- Error card: Continue (keeps all finished steps, sends CONTINUE_TEXT, works after model switch) + Restart (old retry). Unanswered tool calls are already dropped by buildHistory.
- Not device-tested. Termux processes started with nohup may be killed if Termux is stopped; termux-wake-lock helps.

## D-038 (v0.9.1, 2026-11-07) Permissions in onboarding
- New onboarding step 4/5 "Permissions" (feature/onboarding/PermissionsStep.kt): approval mode for coding + phone access rows (all files, notifications, background/battery, install apps, Termux) with Allow buttons; status refreshes on resume. Granting Termux turns useTermux on. Checks wrapped in runCatching (Robolectric threw on isExternalStorageManager).

## D-039 (v0.9.2, 2026-11-08) Ship libandroid-shmem; guard native deps
- Device report: "CANNOT LINK EXECUTABLE libproot.so: library libandroid-shmem.so not found". Termux proot NEEDS libtalloc.so + libandroid-shmem.so; only talloc was bundled, so built-in Linux never ran on a phone (v0.4.0–v0.9.1). Added Termux libandroid-shmem 0.7 aarch64 (BSD-3-Clause, sha256 0da3a24d558b…, 16 KB aligned) to full jniLibs + license. LinuxEnv.supported requires it. NativeLibsTest parses DT_NEEDED of all bundled libs. TermuxBridge.SETUP now uses sed to force allow-external-apps=true.

## D-040 (v0.9.3, 2026-11-08) Never bind host "/" into proot
- Device: kits failed "proot error: '/usr/bin/env' not found (root = /, cwd = /)". LinuxJobs.run default cwd was File("/") and argv() bound every cwd with -b, so host / covered the rootfs. LinuxEnv.guestCwd(): no bind for /, parents of the rootfs, or shared storage; paths inside the rootfs are translated to guest paths. GuestCwdTest.

## v0.9.4 — D-041 Remove the Termux-app bridge and the on-phone APK builder
- Removed `core/termux/TermuxBridge`, the Linux → Termux card, the `termux:` MCP transport, the `useTermux` setting and the `termux` environment of `run_command`, plus the Termux permission/`<queries>` in the full manifest. AgentMT no longer depends on the user installing the Termux app; commands run in the built-in Linux or Android's shell.
- Removed `core/linux/ApkBuildKit` and the APK build section/setting text. The agent can still install tools and run Gradle, but AgentMT does not ship a preconfigured Android SDK/JDK build kit on the phone.
- The bundled terminal UI still uses the Apache-2.0 termux terminal-view/emulator libraries; that is a library dependency, not the Termux app.

## v0.9.4 — D-042 Installed tools first
- Added the read-only `installed_tools` tool: it lists `ToolStore` entries and, for `need=<program>`, checks Linux `command -v` plus the known tool dirs. `SystemPrompt`, `ToolStore.promptNote()` and `run_command` all tell the model to use what is installed before installing anything; `install_tool` returns "already installed" for an existing entry.
- Kept the welcome copy free of nav labels ("Web" instead of "Browser") so Robolectric text selectors stay unambiguous.

## D-043 (v0.9.5) Patch, Diagnostics & Ask-User tools (clean-room implementation)
- `patch` tool (agent/tools/PatchTool.kt): stripped-down diff format (`*** Begin/End Patch`, `*** Add/Update/Delete File`, `@@` hunks, optional `*** Move to`). All hunks are matched against current file text before anything is written, so a bad hunk fails the whole patch.
- `diagnostics` tool (agent/tools/DiagnosticsTool.kt): JSON/XML validity plus bracket/string balance for common source languages; not a compiler.
- `ask_user` tool (agent/tools/QuestionTool.kt): pauses the run and waits for an answer (options or free text); echoed into chat as a user message so it stays visible. Wired into AgentEngine via ToolContext.onAsk + PendingQuestion + questionWaiters, plus QuestionCard in ChatParts and ChatViewModel.answerQuestion. ToolResult gained an `echo` field for this.
- Registered patch/diagnostics/question in AgentEngine.builtinTools. SystemPrompt now prefers patch for multi-file edits, diagnostics after edits, and ask_user for user decisions.
- Tests: PatchToolTest, DiagnosticsTest (Robolectric). :app:assembleFull/PlayDebug and both unit-test tasks pass.

## D-044 (v0.9.5) Bundled REA skill and MCP OAuth
- Bundled the `reverse-engineer-anything` skill (later removed; two clean-room skills were bundled again in D-064), reworded and mobile-adapted from rea (https://github.com/morluto/rea, MIT; attribution kept in the file). It is a single file because asset skills cannot load supporting `references/`. It tells the agent to use the REA MCP tools when present (`linux:rea mcp`), fall back to `npx -y rea-agents@latest`, and, without either, decompile APKs with JADX/apktool inside the built-in Linux — with the same evidence discipline (observations vs inferences vs unknowns).
- Skills were no longer bundled in assets at that point. `SkillStore` starts empty (`BuiltinSkills.None` on Android, an empty `skills/index.txt` on desktop) and only lists skills the user installs, enabled plugins provide, or the project folder contains. Slash commands and task templates carry their instructions inline instead of pointing at a skill name.
- MCP OAuth (agent/mcp/McpOAuth.kt, clean-room): authorization-code + PKCE for remote MCP servers, using RFC 9728 protected-resource metadata and RFC 8414 authorization-server metadata with dynamic client registration (RFC 7591). Tokens are stored in the encrypted SecretVault; the browser redirects to `agentmt://oauth/mcp` (manifest intent-filter, launchMode singleTask, handled in MainActivity). A manually entered Bearer token still wins over OAuth. UI: "Sign in with browser (OAuth)" / "Sign out" on the MCP server screen.
- Not device-tested: the OAuth round trip needs a live OAuth MCP server; the code compiles and the app builds for both flavors.

## D-045 (v0.9.6) Motion-graphics skills + a skills connector
- Video/motion skills like Barty-Bart/motion-graphics (MIT) are Claude-Code-style skills that run Node + Playwright/Chromium and ffmpeg inside Linux to render clips — not browser (MV3) extensions, which Android's WebView cannot run. AgentMT already had the "skills connector" (Tools → Skills → Install: paste owner/repo or a skills.sh link, it finds SKILL.md folders and copies Markdown + supporting files). This change makes the video case usable:
- Added a "Motion graphics" kit (ToolSpecs.KITS): ffmpeg + Python 3 (apt), global Node 22 + Playwright (npm) with `playwright install chromium`, and the motion-graphics repo cloned to /opt/tools/motion-graphics. Cloning it as a tool (not just copying skill text) puts its scripts/engine/reference on disk inside Linux, so the skills' setup.sh/render.js can actually run, and its skills/* surface via ToolStore.skillDirs.
- Added `Barty-Bart/motion-graphics` to the featured repos in the Install skills dialog for one-tap install into a project.
- Raised GitHubFetcher.downloadTree caps from 80 files / 4 MB to 300 files / 12 MB so larger skill repos (engine fonts, examples) copy fully.

## D-046 (v0.9.7) Mid-run steering + storage hints + README rewrite
- Added ability for the user to send extra messages while a run is in progress (steering, like opencode). The running loop re-reads the transcript each step, so the model picks up new instructions immediately.
- Added approximate storage-size hints to each Linux kit `about` text (~300 MB–1.2 GB depending on kit) and a note under the kits row.
- Rewrote the README with comprehensive feature descriptions, native-libraries section (16 KB page-aligned libtermux.so rebuild from termux.c), storage notes, and kit-size table.
- Bumped version to 0.9.7 / versionCode 18 in app/build.gradle.kts.
- Updated SystemPrompt with a note about mid-task user messages.
- Added `RoundIconButton` helper and Send/Stop dual button in ChatScreen composer.
- Added `steer()` and `startTurn()` in AgentEngine with proper guard logic for re-inserted user messages.

## D-047 (v0.12.0) Full build uses the application id `in.agentmt`
Termux packages are compiled for `/data/data/com.termux/files/usr`. `in.agentmt` has the same length as `com.termux`, so the prefix `/data/data/in.agentmt/files/usr` has the same length too and every occurrence can be overwritten byte-for-byte in binaries, scripts and symlinks without rebuilding anything. Only the full flavor changes id; the Kotlin namespace stays `com.inyogeshwar.agentmt` and the Play flavor keeps `com.inyogeshwar.agentmt`. Cost: the full build is a new app on the phone (no in-place update from ≤ 0.11.1).

## D-048 (v0.12.0) Full build targets API 28
Since API 29 Android blocks exec() of files an app wrote to its own data dir (W^X) for apps targeting 29+. Termux, and now AgentMT's full build, target 28 so the relocated packages can run. The Play build stays on 36 and has no native Linux (`BuildConfig.NATIVE_LINUX`). Lint's ExpiredTargetSdkVersion/OldTargetApi checks are disabled for this reason. NativeEnv refuses to run unless the app really targets ≤ 28, runs on arm64 and its files dir is `/data/data/<id>/files` (not a secondary user / work profile, whose path differs).

## D-049 (v0.12.0) AgentMT Linux = Termux bootstrap, relocated at install time
Bootstrap zip downloaded at runtime from termux/termux-packages releases (newest `bootstrap-*+apt.android-7`, else a pinned tag with SHA-256), never bundled. `Relocator` (own code, pure JVM, unit-tested) rewrites contents, symlink targets and names; `agentmt-relocate-debs` (own code) is a dpkg Pre-Install-Pkgs hook that does the same to every .deb apt downloads and regenerates md5sums. Ideas came from studying AntiGem (GPL-3.0); none of its code was used. Native Linux is an extra option: uProot/PRoot distros (D-040 and 0.10.0) remain, and run_command picks native → distro → android by default (`ShellTool.pickEnv`).

## D-050 (v0.12.0) Connect to PC through a tiny LAN companion
`pc/agentmt-pc.mjs` (Node, no deps) exposes exec + file endpoints over HTTP on the LAN with UDP discovery. Pairing uses a 6-digit code proven with HMAC-SHA256 over a server nonce; the PC stores only SHA-256(token), the phone stores the token in SecretVault (`pc:<id>`). PC tools are added to the agent only while a PC is switched on and selected, so the prompt stays small otherwise. Plain HTTP is acceptable for a trusted LAN/VPN and documented; TLS pinning is a possible follow-up.


## D-051 (v0.13.0) Heavy tools on request only (ToolGate)
The model only sees the browser, remote-machine (vps/instabox), image and github_auth tools when the recent user messages ask for that kind of work or the chat already used them; greetings/thanks get a short prompt and no tools. Reason: models were opening the browser for plain chat, and every tool schema costs prompt tokens and first-token latency. `agent/ToolGate.kt` is pure Kotlin (no Android types) so the desktop build can share it. Opt-out: Settings → Browser → "Offer the browser on every message".

## D-052 (v0.13.0) "Nova" design system
AgentMT had drifted to the same warm cream / terracotta / serif look as another Android coding app. v0.13 switches to dark-first cool neutrals, indigo-violet + teal accents and sans-serif throughout; the Ember palette enum value is kept only so old settings parse (mapped to Nova).

## D-053 (desktop 1.0.0) Shared `:core` module + Compose Multiplatform desktop app
The agent (LLM clients, routing, ToolGate, permissions, prompt, AgentEngine, portable tools, MCP, Room entities/DAOs, AppSettings) lives in a
plain Kotlin/JVM `:core` module used by `:app` and `:desktop`; packages are unchanged so Android code and backups did not move. Platform seams
are interfaces (`AgentDb`, `SecretStore`, `SettingsSource`, `ProviderHost`, `BuiltinSkills`, `PromptPlatform`) and engine hooks
(`builtinTools`, `dynamicTools`, `onBusy`/`onIdle`, `onTurnDone`, `materialize`, `StdioMcp.launcher`). `:core` compiles against Android's
own org.json API (vaadin `android-json`) so it never calls a method Android lacks; desktop ships that jar at run time. Android keeps the exact
v0.13 prompt via `AndroidPromptPlatform` and builds its tool list in `AppContainer` in the old order.

## D-054 (desktop 1.0.0) Desktop storage and shell
Room KMP (2.7) with `BundledSQLiteDriver` in the OS app-data folder, same entities as Android (own schema, version 1). Settings are a JSON
file with the workspace-export keys. Keys are AES-256-GCM encrypted in `vault.bin` with a random key in a user-only `vault.key`: protects
against casual reads and copying the vault alone, not against malware running as the user; an OS keychain is a possible follow-up.
`run_command` = bash `-lc` (zsh/sh fallback) on macOS/Linux and PowerShell (`pwsh` if installed) on Windows, confined to the project folder
as its cwd; approvals and rules are the same PermissionEngine as Android. Phone-only features are left out rather than stubbed.

## D-055 (desktop 1.0.0) Desktop CI without the Android SDK
`-Pagentmt.desktopOnly=true` drops `:app` from `settings.gradle.kts`, so the Desktop workflow (windows/macos/ubuntu, JDK 17) needs no Android
SDK. It runs the headless smoke test, then `packageDistributionForCurrentOS`, and uploads the installers as artifacts; no Release is published.

## D-056 (v0.14.0) Pasted secrets become vault placeholders
Detection runs in `:core` (`SecretGuard`) before the user message is stored, so the database, the request, exports and logs only ever hold
`{{secret:name}}`. Values live under `user.secret.<name>` in the platform vault (Android Keystore AES-GCM / desktop AES-GCM file).
Tools receive resolved arguments at execution time only; every tool result passes `SecretGuard.mask` before it is stored. Known prefixes
are matched first; the generic rule needs ≥32 chars, upper+lower+digits, entropy ≥4.2 and rejects hex hashes and paths, to keep false
positives low. Undo puts the raw text back in the stored message and removes only vault entries created by that message.

## D-057 (v0.14.0) Dev screen runs commands in a terminal tab
Build/Run/Test write the command into a new terminal tab (AgentMT Linux when installed) instead of a hidden job, so output streams and the
user can interact (dev servers, prompts). Toolchains install as LinuxJobs (`apt-get` in AgentMT Linux). Flutter and Godot use upstream
glibc builds; the screen says plainly when an Ubuntu distro is the better place. Detection is pure file inspection in `:core` (`DevProjects`).

## D-058 (v0.14.0) Troubleshoot log is in memory and masked
`AppLog` is a 600-entry ring buffer in `:core`; entries are masked on insert and again on export. Nothing is written to disk unless the user
exports, so the log can't leak keys or grow without bound.

## D-059 (v0.14.0) Browser sign-in popups
With one-tab mode on, `window.open` now binds a real popup WebView (keeping `window.opener`), and decides on its first URL: sign-in pages
stay as an overlay, anything else loads in the current tab. Google may still refuse embedded WebViews; the fallback is a Chrome Custom Tab,
whose cookies are not shared with the WebView, and the UI says so.

## D-060 (v0.14.5) Extension workers only script tabs they declared
The `chrome.scripting` shim runs code in shared, signed-in WebViews, so it now requires `scripting`/`activeTab` and a matching
`host_permissions` (or `<all_urls>`) pattern for the tab's URL. Storage is per extension under a fixed area name. Worker origins use a
host-safe slug of the extension id (`plugin:x` → `plugin-x.extension`).

## D-061 (v0.14.5) One live browser view in chat
The in-chat browser card (title, URL, per-step thumbnail, current action) shows only while a turn that used the browser runs, and only
when the docked Watch Live panel is off or hidden. The thumbnail is drawn from the WebView after each agent step (480 px, RGB_565), so it
costs nothing when the agent is not browsing.


## D-062 (after 0.14.5) Per-turn file checkpoints power `/undo` and `/redo`
Every editing turn is a checkpoint. Before a Write-kind tool changes a project file, `AgentEngine.captureBefore` reads the file's
current bytes once per turn (created files are recorded as absent), covering `write_file`, `edit_file`, `patch` and `instabox_fetch`.
When the turn ends — success, error or cancellation — `commitEdits` records an `EditCheckpoint` (`EditHistory.kt` in `:core`) with the
turn's opening label and the backed-up files. `/undo` and `/redo` are virtual built-in commands handled directly in
`ChatViewModel.send` (they are not stored commands), only when the chat is idle. Undo restores files in reverse order, deletes files
the turn created, and pushes a redo checkpoint holding what was there just before the undo; redo does the symmetric thing. A new
checkpoint clears the redo stack. Stacks are per chat and keep the newest 20 checkpoints in memory (`MAX_UNDO`), so long chats do not
grow memory; results surface in `LiveTurn.banner` (dismissed by the next turn or its close button). Remote writes (`pc_write_file`,
`instabox_send`) and manual editor edits are deliberately outside this history, and `.git` paths are skipped.

## D-063 (after 0.14.5) Stop cancels the SSE reader, not just the turn
`Http.forEachSseCancellable` reads OkHttp SSE on a `Dispatchers.IO` reader coroutine and forwards events through an unbounded `Channel`;
the caller iterates the channel. When the turn is cancelled, collection stops, `finally` cancels the reader and closes the `Response`, so
the blocking read does not sit until the next token or EOF. OpenAI, Anthropic and MCP clients all use this path. The earlier
`invokeOnCompletion(onCancelling = true)` idea was rejected because it is internal kotlinx-coroutines API. `AgentEngine.stop` marks the
turn stopped, completes/removes pending approval and question waiters, clears live approval/question/tool state, sets `STOPPED_NOTICE`
and cancels the job. The UI opens a "Task stopped" dialog (Continue / Close) and keeps a persistent stopped banner with Continue /
Dismiss until the next turn; Continue calls the normal `resume` so finished steps stay. Cancelled turns still commit their edit
checkpoints and save partial text as `_(stopped)_`.

## D-064 (after 0.14.5) Optional REA and Craft Anything CLIs inside Ubuntu Linux
Both integrations are optional, full-build-only tools installed on request from **Settings → Reverse engineering** (`ReverseEng` and
`ReverseEngScreen`). Setup scripts (`assets/reverse/rea_setup.sh`, `craft_setup.sh`) run as serialized `LinuxJobs` inside Ubuntu Linux
(installing Ubuntu first if needed) and share the package-manager lock with each other and apt installs. They report progress with a
line protocol (`@@STEP i/N title`, `@@WARN`, `@@FAIL`, `@@RETRY`, `@@DONE`) parsed into `SetupProgress`; finished downloads are kept so
Retry resumes. REA installs a supported Node.js (SHA-256 checked from the official SHASUMS) + `rea-agents` from npm + chosen engines
(`jadx-headless-mcp` 0.7.1 jar pinned by SHA-256, Ghidra 12.1.x built on the phone when its native decompiler is missing, extra analysis
tools); Craft Anything downloads the newest prebuilt Linux release for the CPU with SHA-256 verification when the release publishes a
digest or `SHA256SUMS.txt`, and reuses REA's Ghidra when present. Readiness, versions, doctor reports and progress live under
`/var/lib/agentmt` inside Linux.

Agent tools `rea_exec`, `rea_info`, `craft_exec`, `craft_info` are gated by `ToolGate.REVERSE_ENG`: offered only when recent messages
mention reverse-engineering work (the `REVERSE_INTENT` keywords: APK tooling, JADX, Ghidra, Frida, smali/baksmali, dex2jar, IDA Pro,
"reverse engineering", "decompile … APK", Craft Anything, REA…) or the chat already used them. CLI output is capped (~30 KB inline;
otherwise head/tail plus a log
under `/root/work/rea_out` or `craft_out`). Craft defaults to clean-room mode; `--deep` is only for software the user owns or may
examine, and mutating subcommands (`rebuild`, `setup`, `mcp`, `*_change`) are refused for the agent by `craftBlockedCommand` (the user
manages the tool from Settings). Two clean-room skills (`reverse-engineering`, `craft-anything`) are bundled again in `assets/skills` so
the agent loads scope/safety, workflow and failure guidance before calling the CLIs. Play builds and non-arm64 devices show
"Not available in this build". No third-party CLI binary is bundled in the APK.

## D-065 (after 0.14.5) Instabox: named machines, actionable errors, binary-output hint
Instabox supports several named connections stored as JSON in `instaboxConnections` ({id, name, machine, base}) with one default
(`instaboxDefaultId`); each key lives in the vault as `instabox:<id>` and legacy single-machine settings still resolve on read. The
`connection` parameter selects a machine by name or id across `instabox_exec`, `instabox_send` and `instabox_fetch`; the tools register
only while at least one valid machine exists. 401/403/404/409 responses are translated into messages naming the likely cause (key,
missing `machines:write` / `images:read` scope, unknown machine, stopped/paused machine). Exit code 65 means the command worked but
printed binary output, so the tool appends a hint to use `instabox_fetch` (capped at 50 MB, partial file removed on overflow) instead of
returning gibberish. The Settings card offers per-machine Test, Default and Remove.

## D-066 (after 0.14.5) VPS quick-fill from pasted ssh commands
`SshLink.parse` (pure Kotlin, `VpsTool.kt`) extracts host, optional user and port from a pasted `ssh …` command, `user@host[:port]`,
`ssh://` URL or bare host, handling `-p`/`-l`/common options with arguments and rejecting invalid hosts. The Add server screen uses it
for the Quick-fill field; hosts keep an optional group, and the list shows group filter chips when more than one group exists. Unit
tests live in `VpsLinkTest`.

## D-067 (after 0.14.5) UI pass: categorized tools, task header, question cards, MCP presets, browser bottom bar
- **ToolsScreen**: built-in tools are grouped into six collapsible categories (Files & editing, Terminal & runtime, Web & browser,
  Agent & task, Cloud & remote, Other tools) with counts and descriptions; search still flattens across categories, and the MCP,
  Skills and Plugins tabs are unchanged.
- **TaskHeader**: compact status pill + checklist summary + current-step preview + progress bar, expanding to steps, instructions,
  tags and skills editors; keeps session details visible without opening another screen.
- **QuestionCard**: options are lettered cards with radio selection, a custom-answer field that sends from the IME, and Skip; answers
  still echo as user messages via the existing `ask_user` waiter.
- **MCP editor**: quick-connect presets (GitHub, Instabox `x-api-key`, Stitch `x-goog-api-key`, Notion, Supabase, Vercel). Bearer tokens
  stay in `mcp:<id>`; non-Bearer header tokens are stored as JSON in `mcp:<id>:headers`; deleting a server removes both. Existing
  `linux:` stdio behaviour and OAuth are unchanged.
- **BrowserScreen**: added a Chrome-style bottom navigation bar (Back, Forward, Home, New tab, tab count opening the tab switcher,
  More) while keeping the top bar, address sheet, DevTools and extension menu.
- **SystemPrompt**: expanded into Working style, Task list, Skills, MCP and extra tools, Undo and recovery, and Answering sections so
  instructions are grouped by intent; lite prompt for small talk and per-turn ToolGate gating are unchanged.
