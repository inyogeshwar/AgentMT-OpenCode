---
name: reverse-engineering
description: Inspect APKs, native binaries, JavaScript/.NET apps, firmware and network captures with REA, collecting evidence and stating limits. Load before the first rea_exec call.
---

# Reverse engineering with REA

REA runs inside the phone's Ubuntu Linux subsystem. The agent drives it through the `rea_exec`
tool (arguments go after the `rea` program name) and checks installation/doctor state with
`rea_info`.

## Before you start

1. Call `rea_info` once to confirm REA is installed, switched on and which engines are available
   (Android/JADX, native/Ghidra, extra tools). If it says REA is not set up or switched off, stop
   and ask the user to open **Settings → Reverse engineering**, switch REA on and tap Install.
2. Check that the software is the user's own or that the user is authorized to examine it. If the
   request is about an app, APK, binary or service the user does not own, do not inspect it.
   Never download an APK or program from the internet to reverse engineer it.
3. Prefer analyzing files already on the user's phone or inside their project. If a file is in the
   shared phone storage, look for it under `/sdcard` or `/storage/emulated/0` from inside Linux;
   the user's project folder is reachable from its path shown by the workspace tools.

## Workflow

- Use `rea_exec` with `args` set to the exact CLI arguments. When unsure of the available
  commands, run `rea_exec` with `--help` or `rea_info` to read the doctor report first.
- Long projects can be slow, especially a first import. Set `timeout_ms` when you already know the
  job needs longer than the default; do not retry a timed-out import blindly — check whether the
  generated project/index already exists and continue from it.
- Outputs over the inline limit are spilled to a log file under `/root/work/rea_out`. The tool
  returns the beginning and end of the output plus the log path. Use `run_command` with
  `head`, `tail` or `grep` on that file to inspect the rest instead of rerunning the analysis.
- REA returns evidence with limitations. Quote concrete findings (class/method names, offsets,
  strings, permissions, call paths) and say clearly when an engine is missing or a result is
  inconclusive. Do not invent code you did not read.

## Failure handling

- A non-zero exit code usually includes a hint to run `rea_info` for the doctor report or
  `rea_exec` with `--help`. Fix arguments from the error message before trying again.
- If the doctor shows a missing engine, tell the user which engine is unavailable and that they
  can retry setup in **Settings → Reverse engineering** (finished downloads are kept).
- Do not attempt to install packages or repair REA by hand with `run_command`; the app's setup
  job owns the installation and shares the package-manager lock.

## Scope and safety

- Only analyze software the user owns or is authorized to examine.
- Stay within the user's request: report what the evidence shows, including protections or
  limitations, and do not use findings to attack third-party systems, bypass logins or remove
  DRM/anti-cheat.
- Keep secrets you encounter (keys, tokens, personal data) out of your answer unless the user
  specifically asked about the file's handling of them; redact where practical.
