AgentMT open source notices

AgentMT uses the open source software below. Each keeps its own license; the full texts are in this screen.

BUNDLED IN THE APP (all builds)
- AndroidX (Core, Core-Splashscreen, Activity, Lifecycle, Navigation, Room, Compose UI, Material 3, Material Icons, Browser, WebKit, Media3 ExoPlayer/UI, ProfileInstaller): Apache-2.0. Copyright The Android Open Source Project. https://android.googlesource.com/platform/frameworks/support
  androidx.browser 1.8.0 and androidx.webkit 1.12.1 (Chrome Custom Tabs / User-Agent metadata), androidx.media3 1.5.1 (in-chat video/audio player) and androidx.profileinstaller 1.4.1 (baseline profile) are part of AndroidX/Media3 under Apache-2.0.
- Kotlin standard library and kotlinx.coroutines: Apache-2.0. Copyright JetBrains s.r.o. https://github.com/JetBrains/kotlin
- OkHttp 4.12.0 and Okio: Apache-2.0. Copyright Square, Inc. https://github.com/square/okhttp
- JSch 0.2.18 (com.github.mwiede:jsch), used for SSH / SFTP: BSD-style license (full text: JSch-BSD.txt). Copyright (c) 2002-2015 Atsuhiko Yamanaka, JCraft, Inc.; maintained fork by mwiede and contributors. https://github.com/mwiede/jsch
- Termux terminal-view and terminal-emulator v0.118.1: Apache-2.0. Copyright Termux developers, based on Android Terminal Emulator by Jack Palevich. https://github.com/termux/termux-app/tree/v0.118.1/terminal-view
  libtermux.so is rebuilt by us from the same Apache-2.0 source (termux.c, unchanged) with 16 KB page alignment.
  (Only these two Apache-2.0 libraries are used. No GPLv3 code from the Termux app is included.)

BUNDLED IN THE FULL BUILD ONLY (GitHub release)
- uProot 0.3.2, as libuproot.so (default Linux engine, experimental): MPL-2.0 (text in MPL-2.0.txt). Copyright wahyuzero and uProot contributors.
  Source: https://github.com/wahyuzero/uproot/tree/v0.3.2 . Binary: the unmodified release asset uproot-linux-aarch64 (SHA-256 827641d85b47a4b7dfe6735fc4116ddbbddb6c4d378c974a76bdb74cbea3feb5), renamed so Android installs it.
  uProot runs as a separate program; it is not linked into AgentMT.
- PRoot 5.1.107.102 (Termux build), as libproot.so and libproot-loader.so: GPL-2.0. Copyright STMicroelectronics and PRoot contributors.
  Source: https://github.com/termux/proot/archive/v5.1.107.102.zip and the build recipe https://github.com/termux/termux-packages/tree/master/packages/proot
  Modification: the binary's NEEDED entry was renamed from libtalloc.so.2 to libtalloc.so so Android installs it. Nothing else was changed.
  PRoot runs as a separate program; it is not linked into AgentMT.
- talloc 2.5.0 (Termux build), as libtalloc.so: LGPL-3.0-or-later (the Termux package labels it GPL-3.0; both texts are included). Copyright Andrew Tridgell and Samba team.
  Source: https://www.samba.org/ftp/talloc/talloc-2.5.0.tar.gz and https://github.com/termux/termux-packages/tree/master/packages/libtalloc
  Used only by PRoot. You may replace it with your own build.
- libandroid-shmem 0.7 (Termux build), as libandroid-shmem.so: BSD-3-Clause (text in BSD-3-Clause-libandroid-shmem.txt). Copyright Sergii Pylypenko and Fredrik Fornwall.
  Source: https://github.com/termux/libandroid-shmem. Needed by PRoot for System V shared memory. Unmodified.
  We will also give you the exact source of the PRoot and talloc versions we ship, on request, for three years from the release date.

FONTS (bundled)
- Inter (regular, medium, semibold, bold), Copyright (c) 2016 The Inter Project Authors, https://github.com/rsms/inter — SIL Open Font License 1.1 (full text: OFL-1.1-Inter). Used for the app's text.
- JetBrains Mono (regular, bold), Copyright 2020 The JetBrains Mono Project Authors, https://github.com/JetBrains/JetBrainsMono — SIL Open Font License 1.1 (full text: OFL-1.1-JetBrains-Mono). Used for code, terminal output and token counts.
  The fonts are unmodified and are not sold on their own.

DOWNLOADED ONLY WHEN YOU ASK (full build, not part of the app)
- AgentMT Linux (full build): Termux's bootstrap-aarch64.zip and the Termux packages you install with pkg/apt, from https://github.com/termux/termux-packages releases and Termux's package mirrors. Each package keeps its own license (GPL, LGPL, MIT, BSD, Apache…); their sources are published by the Termux project at https://github.com/termux/termux-packages . AgentMT only rewrites the install path inside them (com.termux → in.agentmt) on your phone; it does not ship or modify their source. Termux is a project of its developers; AgentMT is not affiliated with it.
- Ubuntu Base 24.04.5 (Canonical), Alpine Linux minirootfs 3.24.4, and packages you install with apt, apk or pip: each package under its own license, fetched from the official mirrors. Ubuntu is a trademark of Canonical Ltd.; Alpine Linux is a trademark of its project. AgentMT is not affiliated with either.
- REA and Craft Anything (optional, full build; installed only when you tap Install in Settings → Reverse engineering, never bundled):
  - REA: the `rea-agents` npm package (MIT) https://github.com/morluto/rea , with Node.js (MIT and third-party components, SHA-256 verified against the official SHASUMS), the APK engine `jadx-headless-mcp` 0.7.1 (Apache-2.0) https://github.com/1013503897/jadx-headless-mcp built on JADX (jadx-core, Apache-2.0) https://github.com/skylot/jadx , Ghidra 12.1.x (Apache-2.0) https://github.com/NationalSecurityAgency/ghidra (built on the phone when selected), and optional extra tools installed with apt/pip/npm (rizin, gdb, wabt, tshark, binwalk, apktool, adb, pwntools, mitmproxy, unblob).
  - Craft Anything: prebuilt Linux release from https://github.com/storytold/craft-anything (Apache-2.0), downloaded from its GitHub releases.
  Each component keeps its own license and is fetched from its official source.
- Skills, plugins and userscripts you install from GitHub, skills.sh or Greasy Fork keep their authors' licenses. The two skills bundled with AgentMT (reverse-engineering, craft-anything) were written for AgentMT.

IDEAS, NOT CODE
Some features were designed after studying these projects; no code was copied from them:
opencode (MIT), Claude Code plugin layout (format only), proot-distro (GPL-3.0), termux-tools (GPL-3.0), Termux:API (GPL-3.0), Tampermonkey userscript format (metadata format only), AntiGem (GPL-3.0; package-id relocation and connect-to-PC ideas only), rea (MIT; clean-room skill wording), Craft Anything (Apache-2.0; CLI integration idea only).

AGENTMT PC COMPANION
- pc/agentmt-pc.mjs is AgentMT's own code (MIT) and uses only Node.js built-in modules.
