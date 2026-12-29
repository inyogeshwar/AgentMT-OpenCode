---
name: craft-anything
description: Study how websites, apps, games, binaries, Android/APK, Electron/JavaScript and firmware work, and check your own rebuild against the original using Craft Anything (early alpha). Load before the first craft_exec call.
---

# Craft Anything (early alpha)

Craft Anything is an optional CLI installed inside the phone's Ubuntu Linux subsystem. The agent
drives it through `craft_exec` (arguments go after `craft-anything-cli`) and checks installation,
version and doctor state with `craft_info`.

## Before you start

1. Call `craft_info` once. If Craft Anything is not set up or is switched off, stop and ask the
   user to open **Settings → Reverse engineering**, switch Craft Anything on and tap Install.
2. Confirm the user owns the software or is authorized to examine it. Never download a third-party
   app or binary just to study it, and never use Craft Anything on software you are not allowed to
   inspect. Never bypass DRM, logins, paywalls or anti-cheat.
3. Load this skill before the first `craft_exec` call.

## Modes and commands

- **Clean-room mode is the default.** Run `craft_exec` with the normal CLI arguments and it
  studies behavior, layout and structure without producing a copy of protected code or assets.
- Add `--deep` to `args` only when the user explicitly says they own or are authorized to examine
  the software. If that is unclear, ask the user before using `--deep`.
- `rebuild`, `setup`, `mcp` and any `*_change` subcommands are blocked in `craft_exec`. Build
  your own project with the normal workspace file/edit tools, and let the user manage Craft
  Anything itself from **Settings → Reverse engineering**.
- Use `craft_info` for the latest doctor report and version. When the CLI help is needed, call
  `craft_exec` with `--help` in `args`.

## Workflow

- Describe what you want to learn (for example screens, flows, data format, interaction rules)
  and pass the matching CLI arguments. Keep each call focused so the output stays useful.
- Outputs over the inline limit are spilled to a log file under `/root/work/craft_out`; the tool
  returns the start and end of the output with the log path. Inspect the rest with `head`, `tail`
  or `grep` through `run_command` instead of repeating the run.
- Treat generated study notes as reference for writing the user's own clean implementation. Do
  not copy protected source, assets, logos, names or strings from the studied software.
- Craft Anything is early alpha: results can be incomplete or fail on some inputs. If a command
  times out or crashes, check `craft_info` (doctor output). Do not loop retries; tell the user what
  failed and what options remain (for example retry setup, or study the software with REA).
