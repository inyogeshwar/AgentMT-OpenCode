# Reference review (updated 2026-12-25, current `main`)

Each listed repo/source was judged for relevance, licence, Android feasibility and security. Nothing was copied unless its
licence and the audit allow it; patterns were re-implemented clean-room. See [`LICENSE_AUDIT.md`](LICENSE_AUDIT.md) for
the bundled binaries and their obligations.

| Reference | Verdict | What AgentMT uses / why not |
|---|---|---|
| tashfeenahmed/freellmapi, cheaper-inference/OmniRoute, decolua/9router | **Used (patterns)** | Per-key cooldown on 429, `Retry-After` / `X-RateLimit-Reset` parsing, ordered fallback profiles, key health and usage ledger, OpenAI-compatible gateway as a custom provider. Implemented in `:core` routing. No account rotation to evade quotas. |
| Custom OpenAI-compatible gateways | Built-in | Covered by the "Custom (OpenAI-compatible)" provider preset. |
| anthropics/skills, skills.sh (vercel-labs/skills) | **Used (format + install)** | `SKILL.md` format; install from GitHub/skills.sh links, repo browser, enable/disable, project/global scope, supporting files via `load_skill(file=…)`. Scripts are not run by the skill loader. |
| anthropics/claude-plugins-official | **Used (format)** | Plugin installer reads `.claude-plugin/plugin.json`, `marketplace.json`, `skills/`, `commands/`, `.mcp.json` (HTTP servers). Hooks, agents, scripts and stdio MCP are listed as unsupported and never run. |
| anthropics/claude-code | Used (UX patterns) | Slash commands with `$ARGUMENTS`, todo checklist, approvals, prompt sectioning. No code, prompts or strings copied. |
| anomalyco/opencode | Used (UX patterns, MIT) | Build/Plan modes, mid-run steering, semantic theme-role discipline, staged approvals. Ideas only. |
| morluto/rea | **Integrated (optional, MIT)** | REA (`rea-agents` on npm, Node 22.23.4+/24.22.1+/26.12.1+) is installed on demand inside Ubuntu Linux by **Settings → Reverse engineering** and driven by `rea_exec` / `rea_info`. Supporting engines (JADX, Ghidra 12.1.x, extra analysis tools) download at runtime, not bundled. Bundled `reverse-engineering` skill is AgentMT's own clean-room wording. |
| storytold/craft-anything | **Integrated (optional, early alpha)** | Craft Anything installs on demand from its prebuilt Linux GitHub release inside Ubuntu Linux and is driven by `craft_exec` / `craft_info`. Clean-room mode is the default; `--deep` is only for software the user owns or may examine; `rebuild`, `setup`, `mcp`, `*_change` are blocked for the agent. Not bundled. |
| NationalSecurityAgency/ghidra | Downloaded at runtime (Apache-2.0) | Optional "native binary engine" for REA; built on the phone (10–30 min); reused by Craft Anything deep studies when present. Not bundled. |
| 1013503897/jadx-headless-mcp + skylot/jadx | Downloaded at runtime (Apache-2.0) | Optional "Android / APK engine" for REA: `jadx-headless-mcp-0.7.1-all.jar` (built on jadx-core), pinned by SHA-256 in `rea_setup.sh`. Not bundled. |
| iBotPeaches/Apktool, google/smali, AbdurazaaqMohammed/AntiSplit-M | Downloaded at runtime via REA extras / apt | Not bundled. Rebuilding/signing APKs on-device is out of scope. |
| yt-dlp/yt-dlp | Downloaded at runtime via pip kit | Not bundled. Play policy/dependency caution still applies to the play build's downloads. |
| google-ai-edge/gallery (Apache-2.0) | Not used | Local models work through Ollama / LM Studio / llama.cpp OpenAI-compatible servers; no LiteRT runtime is bundled. |
| usestrix/strix | Not integrated | Docker-based security agent; needs a desktop/server. |
| filiksyos/gitreverse | Pattern only | "Analyze a GitHub repo" task template uses the GitHub API + `web_fetch`; also installable as a skill repo at runtime. |
| vadimdemedes/ink | Not relevant | React for terminal UIs (Node). |
| VoltAgent/awesome-design-md, nextlevelbuilder/ui-ux-pro-max-skill, Leonxlnx/taste-skill, Nutlope/hallmark, bangtutorial/bang-motion | Used as design guidance / installable at runtime | Informed the flatter UI and the Nova palette; available as installable skills, never bundled by the app. |
| gauravghongde/social-icons | Not used | App uses Material Icons; do not bundle (no licence). |
| api.instabox.sh (Instabox API docs) | **Integrated (opt-in)** | Multi-machine `instabox_exec` / `instabox_send` / `instabox_fetch` tools; 401/403/404/409 errors translated, exit 65 hints binary fetch, 50 MB fetch cap. Keys stay in the encrypted vault. |
| lzhiyong/android-sdk-tools | Not used by the app | The old on-phone APK build kit was removed in 0.9.4; aapt2 is no longer downloaded by AgentMT. |
| AntiGem (GPL-3.0) | Idea only | Same-length package id for Termux bootstrap relocation and Connect-to-PC concept; all code (`Relocator`, `agentmt-relocate-debs`, `NativeEnv`, `PcLink`, `pc/agentmt-pc.mjs`) written from scratch. No code copied. |
| termux/termux-packages, termux/termux-app, termux/proot-distro, termux/termux-tools, wahyuzero/uproot | Dependencies / ideas | Only Apache-2.0 terminal-view + terminal-emulator libraries and separately-licensed runtime binaries are used; see [`LICENSE_AUDIT.md`](LICENSE_AUDIT.md) and in-app notices. |

## Review notes

- **Tool gating** follows the opencode-style idea that heavy tools should appear only when relevant (`ToolGate`), extended
  here to browser/extensions, VPS/Instabox, image generation, GitHub CLI and REA/Craft (only when reverse-engineering keywords
  appear in recent messages or the tools were already used in the chat).
- **Undo/redo** is a per-chat in-memory checkpoint design (files' before-bytes per editing turn, newest 20 kept); no external
  code used.
- **Cancellable SSE** is AgentMT's own channel-based reader in `:core/llm/Http.kt`; no external code used.
- New third-party dependencies added in 0.14: `androidx.media3` (ExoPlayer + UI, Apache-2.0) for in-chat media playback and
  `androidx.profileinstaller` (Apache-2.0). Both are AAR dependencies listed in in-app notices.
