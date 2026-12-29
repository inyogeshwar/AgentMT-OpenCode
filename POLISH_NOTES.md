# AgentMT — UI & UX polish notes

## Current pass (0.14.5 / `main`): tools, tasks, answers, stop, browser

- **Tools screen (`ToolsScreen.kt`)**: the **Built-in** tab now groups all built-in + extra tools into six collapsible sections — **Files & editing**, **Terminal & runtime**, **Web & browser**, **Agent & task**, **Cloud & remote**, **Other tools** — each header with a one-line description and count. Rows stay compact (name, description, kind pill); search flattens across groups. MCP, Skills and Plugins keep their own tabs.
- **Task header (`TaskHeader.kt`)**: compact card with a tappable status pill (To do / In progress / Blocked / Done), checklist summary ("2 of 5 steps done · 1 in progress"), current-step preview, thin progress bar and tag pills; expanding reveals styled steps (done / active / blocked / to do), an instructions editor, tag editor and skills editor.
- **Question cards (`ChatParts.kt`, `ask_user`)**: options shown as lettered cards (A, B, C…) with a clear selected state, a custom-answer field that sends from the keyboard, and Skip. Answers echo into the chat as user messages.
- **Stop flow (`ChatScreen.kt`)**: the composer Stop button opens a **Task stopped** dialog (Continue / Close) explaining that finished work and file changes are kept; a persistent stopped notice with Continue / Dismiss stays until the next turn.
- **Banners**: `/undo` / `/redo` results appear in a dismissible success-tinted banner with an Undo-style icon; the vault-saved banner keeps its Undo action.
- **REA & Craft settings (`ReverseEngScreen.kt`)**: Settings row "REA & Craft Anything" with live status summary (`REA ready/off/installing/not installed · Craft …`), cards with status pills, enable switches, engine checkboxes, Install / Retry / Update / Remove actions, step + linear progress, warnings, failure text, expandable monospace doctor report and setup job log cards. Remove asks for confirmation.
- **Browser (`BrowserScreen.kt`)**: Chrome-style bottom navigation bar with Back, Forward, Home, New tab, a square tab-count button (opens the tab switcher) and More, with navigation-bar inset padding; the existing top bar, address sheet, DevTools, extensions and menu stay.
- **MCP editor (`McpEditScreen.kt`)**: horizontal quick-connect preset chips (GitHub, Instabox, Stitch, Notion, Supabase, Vercel); token label names the exact header that will be sent (`Authorization: Bearer` vs `x-api-key` / `x-goog-api-key`); shows a "Saved — leave blank to keep" placeholder; removes both vault entries when a server is deleted.
- **Settings grouping**: Instabox machines, VPS servers, Connect to PC and Stitch/Jina/Gemini keys live under **Computers & servers** (advanced keys folded when no Instabox machine exists); REA / Craft under **Reverse engineering**.
- **Polish scope**: no change to the Nova palette or typography from 0.13; these are layout/flow refinements over the existing `:core` agent behaviour.

---

## v0.9.7 — Polished Edition (earlier pass)

A design/UX polish pass over the `v0.9.7` tag of `yogesh670/AgentMT`, informed by
deep research into two reference projects:

- **anomalyco/opencode** — semantic theme-role discipline, semantic hue scales,
  raised-surface tiers, staged Once/Always/Deny approvals, non-shifting collapsed
  reasoning, grouped model picker, command palette.
- **Modern mobile design principles** — seed-and-derive contrast-aware theming, flat borderless
  tool-call rows with state verbs, coloured connection-status dot, compact type
  ramp (10–16.5sp), 2–24dp spacing rhythm, live theme previews, per-agent accents.

## What changed (UI / design only — engine untouched)

### Design system (`app/theme/Theme.kt`)
- New **v2 semantic palette**: deep indigo-black surfaces (`#0A0B14` bg), violet
  "reasoning" accent (`#A78BFA`), cyan "action" accent (`#22D3EE`), mint success,
  amber warning, rose danger — cohesive across light/dark Material 3 schemes.
- Full semantic container colours derived from seeds; all M3 surface tiers set.
- `Extra` extended with `reasoning / action / link / toolRunning / toolSuccess /
  toolError / surfaceRaised / border` alongside the existing fields.
- New `AgentColors` (stable per-agent categorical accents), `TypeRamp`
  (compact 10–16.5sp scale), `Space` (2–24dp rhythm).

### Chat UI (`feature/chat/ChatParts.kt`, `ChatScreen.kt`)
- **Tool rows**: flat tinted cards, state-driven colour (running/ok/denied/error),
  action verbs (Reading…/Editing…/Executing…/Done), animated chevron, expandable output.
- **Thinking accordion**: one-line non-shifting preview ("Thought · …"), accent dot,
  left-rule expanded content, smooth expand/collapse.
- **Live status**: pill with accent spinner + icon.
- **User bubble**: subtle gradient, refined 18/5dp corner radius.
- **Top bar**: brand avatar with live-status dot, pill-shaped model selector.
- **Welcome**: violet→cyan gradient hero, icon-tinted suggestion cards.
- **Composer**: accent focus ring, gradient send button, circular attach control.
- **Approval / question cards**: tighter radii, stronger state accents.

### Shared components (`core/ui/Components.kt`)
- `SectionLabel` with accent marker bar; `Card` with elevation + softer container;
  `ListRow` icon tiles tinted with the reasoning accent; `EmptyState` with ringed
  accent icon; accent progress in onboarding.

### Branding (`core/ui/Brand.kt`)
- Logo tile + spark updated to the new violet/indigo/cyan identity.

### Onboarding (`feature/onboarding/OnboardingScreen.kt`)
- Accent progress bar; wrapped welcome hero card with icon.

## Verification
- `:app:testFullDebugUnitTest` — all tests pass.
- `:app:assembleFullRelease` and `:app:bundleFullRelease` — successful.
- Package `com.inyogeshwar.agentmt`, version `0.9.7` (code 18) preserved.

## Artifacts
- `AgentMT-0.9.7-polished.apk` / `.aab` / `.apks` (universal set) — signed with
  a fresh `agentmt-polish.jks` key (not committed).
- `SHA256SUMS.txt` — checksums.

## Scope note
This is a **visual design / UX refinement**, not a functional rewrite. All agent
features (tools, MCP, skills, Linux, providers, tasks) are unchanged from v0.9.7.
