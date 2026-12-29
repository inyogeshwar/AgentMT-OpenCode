---
name: godot-game-dev
description: Build, edit, validate, and export Godot 4 2D & 3D games and interactive apps. Use when creating or opening a Godot project, locating project.godot on Android or desktop, writing GDScript (.gd) or .tscn scenes, running headless checks/exports, or setting up Godot MCP tooling.
---

# Godot 4 Game & App Development

Use this skill whenever the user asks to create, open, edit, debug, or build a **Godot 4** 2D or 3D project.

## 1. Locating `project.godot`

A Godot project is any directory containing a `project.godot` file (`res://` maps to that directory; `user://` maps to persistent app/save data).

**Common storage locations:**
- **Android (Godot Android Editor):** User-selected folder inside internal storage or SD card (needs *All files access* permission). Check common folders first:
  - `/storage/emulated/0/Documents/`
  - `/storage/emulated/0/Godot/`
  - `/storage/emulated/0/Download/`
  - User's active AgentMT project folder
  - Note: `user://` on Android resolves inside Godot's private app data directory (`/data/user/0/org.godotengine.editor/app_userdata/<project>/`), which is not directly readable without root.
- **Desktop:**
  - Windows: `%USERPROFILE%\Documents\`, `%APPDATA%\Godot\app_userdata\<project>\`
  - Linux: `~/Documents/`, `~/.local/share/godot/app_userdata/<project>/`
  - macOS: `~/Documents/`, `~/Library/Application Support/Godot/app_userdata/<project>/`

To find an existing project quickly:
```sh
find /storage/emulated/0/Documents /storage/emulated/0/Godot . -maxdepth 3 -name "project.godot" 2>/dev/null
```

## 2. Official Project Organization (2D & 3D)

Follow Godot's official **feature/scene-based** organization and naming rules:
- **Files & folders:** `snake_case` (prevents Android/Linux case-sensitivity export bugs).
- **Node names in `.tscn`:** `PascalCase` (matches built-in Godot nodes).
- **C# scripts (if used):** `PascalCase` to match class names.
- **Third-party addons:** keep under `addons/`.
- **Non-imported docs/notes:** put a `.gdignore` file inside folders like `docs/`.

Recommended minimal layout:
```text
res://
├── project.godot
├── icon.svg
├── scenes/
│   ├── main.tscn
│   └── ui/
├── scripts/
│   └── autoloads/
├── assets/
│   ├── sprites/      # 2D PNG/SVG textures & TileSets
│   ├── models/       # 3D .glb / .gltf models
│   └── audio/        # .ogg / .wav SFX & music
└── addons/
```

## 3. Core `project.godot` Checklist

When scaffolding a new Godot 4 project:
- Set `config_version=5`.
- Set `run/main_scene="res://scenes/main.tscn"` under `[application]`.
- For **mobile / Android**, prefer the `mobile` or `gl_compatibility` renderer:
  - `renderer/rendering_method="gl_compatibility"` (widest phone GPU compatibility)
  - `window/handheld/orientation=1` (portrait) or `0` (landscape)
  - Add `[input]` actions and touch controls (on-screen joystick/buttons) so the game is playable on phones without a keyboard.
- Use `CharacterBody2D` / `Area2D` / `TileMapLayer` for 2D, and `CharacterBody3D` / `Node3D` / `Camera3D` / `DirectionalLight3D` for 3D.

## 4. Validating & Building Headlessly (CLI)

Official Godot 4 Linux arm64 builds require `glibc` (best run inside Ubuntu or on a remote host/PC). Always check if `godot` is installed first:
```sh
command -v godot && godot --version
```

- **Import assets & refresh `.godot/` cache:**
  ```sh
  godot --headless --path . --import --quit
  ```
- **Syntax-check a GDScript file without running the game:**
  ```sh
  godot --headless --path . --check-only --script res://scripts/player.gd
  ```
- **Run briefly for startup/runtime error checks:**
  ```sh
  godot --headless --path . --quit-after 300
  ```
- **Run GUT unit tests (if `addons/gut` exists):**
  ```sh
  godot --headless --path . -s addons/gut/gut_cmdln.gd -gexit
  ```
- **Export build (requires matching preset in `export_presets.cfg` and installed export templates):**
  ```sh
  mkdir -p build
  godot --headless --path . --export-debug "Android" build/game-debug.apk
  godot --headless --path . --export-release "Android" build/game-release.apk
  ```
  If `export_presets.cfg` or export templates are missing, tell the user clearly what to add in Godot Editor (*Project → Export → Add Preset*) instead of claiming an APK was exported.

## 5. Godot MCP Servers (Optional)

There is **no official Godot-maintained MCP server**, but popular community bridges exist:
- **`Coding-Solo/godot-mcp`** (Node.js / TypeScript) — launches editor, runs projects, reads debug logs, edits scenes.
- **`IvanMurzak/Godot-MCP`** (C# addon, Godot 4.3+) — editor integration for scenes, nodes, resources & screenshots.
- **`NPGameDev/godot-mcp-server`** (Node.js + `godot-mcp-toolkit`, Godot 4.2+) — stdio-to-WebSocket bridge.

Only suggest/install an MCP server when the user wants live editor control alongside file editing; for creating/editing `.gd`, `.tscn`, and `project.godot`, direct file tools + headless CLI are faster and work directly on Android.

## 6. Verification Discipline

- Never claim a Godot project "runs" or "builds cleanly" unless `--check-only` / `--import` / `--export-*` actually succeeded in this session.
- If `godot` or Android export templates are not installed in the current environment, mark runtime/APK verification as `UNVERIFIED` and report the exact files created plus how to open/export `project.godot` in Godot Android Editor or on desktop.
