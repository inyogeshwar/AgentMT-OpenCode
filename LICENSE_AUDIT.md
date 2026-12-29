# License & Google Play audit (updated 2026-12-25, current `main` 0.14.5)

Every component AgentMT ships or downloads, its license, and how the app uses it. "Idea only" means no code was copied, so
its license puts no duty on AgentMT. Full texts and notices are shown in-app under **Settings → About → Open source licenses**
(`app/src/main/assets/licenses`, including `NOTICES.md`).

## Bundled in the APK (all builds)

| Component | License | How AgentMT uses it | Duty |
|---|---|---|---|
| AndroidX Core, Core-Splashscreen, Activity, Lifecycle, Navigation, Room, Compose UI, Material 3, Material Icons, Browser 1.8.0, WebKit 1.12.1, ProfileInstaller 1.4.1; Media3 ExoPlayer/UI 1.5.1 | Apache-2.0 | UI, navigation, Room DB, Chrome Custom Tabs / User-Agent metadata, in-chat video/audio player, baseline profile install | Keep the Apache notice and NOTICES.md entry (done). |
| Kotlin standard library, kotlinx.coroutines | Apache-2.0 | Runtime, coroutines / streaming | Notice (done). |
| OkHttp 4.12.0, Okio | Apache-2.0 | HTTP, SSE streaming, MCP transport | Notice (done). |
| JSch 0.2.18 (`com.github.mwiede:jsch`) | BSD-style (copyright Atsuhiko Yamanaka, JCraft; maintained fork) | SSH / SFTP for VPS hosts and shell | Notice + full license text in `licenses/JSch-BSD.txt` (done). |
| termux/termux-app `terminal-view` + `terminal-emulator` v0.118.1 (JitPack) | Apache-2.0 (only these two modules) | Terminal UI widget/emulator | Keep Apache notice (done). Do NOT copy anything else from termux-app (GPL-3.0). |
| `libtermux.so` rebuilt from unchanged `termux.c` (Apache-2.0), 16 KB page aligned | Apache-2.0 | Play requirement for target 35+ | Notice (done). |

Desktop (`:desktop`) bundles its own runtime copies of Compose Multiplatform (Apache-2.0), Room + the bundled SQLite driver,
OkHttp/Okio and an `org.json` API copy; these are not in the Android APK.

## Bundled in the full APK only (GitHub release)

| Component | License | How AgentMT uses it | Duty |
|---|---|---|---|
| termux/termux-packages builds of PRoot 5.1.107.102 (`libproot.so`, `libproot-loader.so`) — GPL-2.0 | GPL-2.0 | Separate program for the proot fallback engine; binary's NEEDED entry renamed libtalloc.so.2 → libtalloc.so | Include license text, source link and source offer (done in NOTICES.md). Mere aggregation; AgentMT itself stays under its own license. |
| talloc 2.5.0 Termux build (`libtalloc.so`) | LGPL-3.0-or-later (Termux labels it GPL-3.0; both texts included) | Used only by PRoot | License texts + source link (done). You may replace it with your own build. |
| libandroid-shmem 0.7 (`libandroid-shmem.so`) | BSD-3-Clause | Shared memory needed by PRoot | License text `BSD-3-Clause-libandroid-shmem.txt` + source link (done). |
| wahyuzero/uproot 0.3.2 (`libuproot.so`, unmodified release binary) | MPL-2.0 | Default Linux engine, separate program | Include MPL-2.0 text and source link (done). File-level copyleft only. |
| Inter and JetBrains Mono fonts (regular/medium/semibold/bold and regular/bold) | SIL OFL 1.1 | App text; code, terminal and token counts | Keep copyright + OFL texts (done: `OFL-1.1-Inter.txt`, `OFL-1.1-JetBrains-Mono.txt`). |
| Bundled skills `reverse-engineering` and `craft-anything` (`assets/skills`) | AgentMT's own clean-room text | Teach the agent safe REA / Craft workflows | Written for AgentMT; no third-party skill copied. Attribution for the *ideas* is in `NOTICES.md`. |

## Downloaded only when the user asks (full build; not in the APK)

| Component | License | How AgentMT uses it | Duty |
|---|---|---|---|
| Termux bootstrap + packages (`termux/termux-packages` releases/mirrors) | Each package under its own license | AgentMT Linux (native, no proot): bootstrap downloaded on Install, packages when the user runs `pkg`/`apt`; paths rewritten com.termux → in.agentmt at install time | AgentMT redistributes nothing; notice + source link in NOTICES.md (done). |
| Ubuntu Base 24.04.5 / Alpine 3.24.4 and apt/apk/pip packages | Each package under its own license | Linux distros via uProot/PRoot and user-installed packages | Fetched from official mirrors; not redistributed. Notices/trademark statements done. |
| REA — `rea-agents` npm package (`morluto/rea`, MIT), Node.js (MIT + third-party components, SHA-256 verified), `jadx-headless-mcp` 0.7.1 (Apache-2.0, built on jadx-core; pinned SHA-256 jar), Ghidra 12.1.x (Apache-2.0, built on phone when selected), extra tools via apt/pip/npm (rizin, gdb, wabt, tshark, binwalk, apktool, adb, pwntools, mitmproxy, unblob) | Each component under its own license | Optional, installed on demand from **Settings → Reverse engineering**; driven by `rea_exec` / `rea_info` | Nothing bundled in the APK; each fetched from its official source; listed in NOTICES.md. |
| Craft Anything (`storytold/craft-anything`, Apache-2.0) prebuilt Linux release | Apache-2.0 | Optional, installed on demand from **Settings → Reverse engineering**; driven by `craft_exec` / `craft_info` | Nothing bundled; SHA-256 checked when the release publishes one; listed in NOTICES.md. |
| Skills, plugins and userscripts installed from GitHub, skills.sh or plugin repositories | Each author's license | Installed by the user at runtime | Never bundled (except AgentMT's own two skills above); user is responsible for licenses (in-app docs say so). |

## Idea-only / reference projects (no code copied)

- **AntiGem (GPL-3.0)**: idea only — same-length package id for Termux bootstrap relocation and Connect-to-PC concept. All code (`Relocator`, `agentmt-relocate-debs`, `NativeEnv`, `PcLink`, `pc/agentmt-pc.mjs`) written from scratch.
- **termux/termux-tools (GPL-3.0)**: idea only — `agentmt-open/-share/-clipboard-*/-notify/-toast` bridge scripts written from scratch.
- **termux/proot-distro (GPL-3.0)**: idea only — distro backup / restore / reset written from scratch (`TarWriter`, LinuxEnv).
- **anomalyco/opencode (MIT)**: Build/Plan modes, mid-run steering, theme-role and gating ideas.
- **anthropics/claude-code / claude-plugins-official (proprietary / Apache-2.0)**: plugin folder layout and command format only; never bundle code, prompts or binaries.
- **morluto/rea (MIT)** and **storytold/craft-anything (Apache-2.0)**: only CLI integration and clean-room skill wording; neither is bundled.
- **design skill repos** (taste-skill, hallmark, awesome-design-md, ui-ux-pro-max-skill, bang-motion) and **filiksyos/gitreverse**: design/research reference or installable at runtime only.
- **tashfeenahmed/freellmapi, cheaper-inference/OmniRoute, decolua/9router (MIT)**: patterns only for routing, cooldowns and health.
- **google-ai-edge/gallery, usestrix/strix, yt-dlp, vadimdemedes/ink, lzhiyong/android-sdk-tools**: not bundled and not downloaded by AgentMT (the old on-phone APK build kit was removed in 0.9.4).

## Google Play blockers and how the builds handle them

Play's Device and Network Abuse policy forbids apps downloading executable code from outside Google Play. So the project keeps two flavors:

- **`full`** (`in.agentmt`, target SDK 28; GitHub releases / sideloading): everything — AgentMT Linux, Linux distros, optional REA / Craft Anything installs, APK/toolchain downloads, tools manager, All files access, battery exemption request.
- **`play`** (`com.inyogeshwar.agentmt`, target SDK 36): no native Linux binaries, no REA/Craft Anything, no runtime executable downloads, no `MANAGE_EXTERNAL_STORAGE`, no `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`. Projects live inside app storage; browser, userscripts, skills, MCP, chat and desktop-style features stay. Settings shows "Not available in this build" where a full-only feature is missing.

Still to do for Play Console: foreground service (`dataSync`) declaration with a short video, Data safety form, privacy policy URL, AAB upload (`bundlePlayRelease`) with a release keystore. In-app docs (`assets/docs/PRIVACY.md`, `TERMS.md`, `FEATURES.md`) cover the data practices.
