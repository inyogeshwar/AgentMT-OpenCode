package com.inyogeshwar.agentmt.dev

import org.json.JSONObject
import java.io.File

/**
 * Works out what kind of project a folder is and which commands build, run and test it.
 * Shared by the Android Dev screen and the desktop app; it only reads files, never runs anything.
 */
object DevProjects {
    /**
     * One toolchain the Dev screen can offer.
     * [pkgs] are AgentMT Linux (apt) package names; [script] is an extra install script when a package isn't enough;
     * [check] is a shell test that succeeds when the toolchain is already there.
     */
    data class Toolchain(val label: String, val check: String, val pkgs: String, val script: String = "", val note: String = "")

    data class Stack(
        val id: String,
        val label: String,
        /** Why we think so, e.g. "build.gradle.kts". */
        val evidence: String,
        val build: String?,
        val run: String?,
        val test: String?,
        val toolchain: Toolchain,
        /** One line about running it on a phone, shown under the buttons. */
        val hint: String = "",
    )

    val JDK = Toolchain("JDK 21 + Gradle", "command -v java >/dev/null", "openjdk-21 gradle unzip git")
    val ANDROID = Toolchain("JDK 21 + Android SDK", "command -v java >/dev/null && [ -n \"\$ANDROID_HOME\" ]", "openjdk-21 gradle unzip git aapt2",
        note = "Android SDK platform and build-tools are fetched by the APK Build Kit on first build.")
    val FLUTTER = Toolchain("Flutter SDK", "command -v flutter >/dev/null", "git curl unzip xz-utils",
        script = "[ -d \"\$HOME/flutter\" ] || git clone --depth 1 -b stable https://github.com/flutter/flutter.git \"\$HOME/flutter\"\n" +
            "ln -sf \"\$HOME/flutter/bin/flutter\" \"\${PREFIX:-/usr/local}/bin/flutter\"\nflutter --version || true",
        note = "Flutter's own Dart download targets glibc Linux; if it fails in AgentMT Linux, use an Ubuntu distro from Linux & terminal.")
    val NODE = Toolchain("Node.js + pnpm", "command -v node >/dev/null", "nodejs git", script = "npm install -g pnpm || true")
    val PYTHON = Toolchain("Python 3 + pip", "command -v python3 >/dev/null || command -v python >/dev/null", "python git", script = "python3 -m pip install -q pytest || pip install -q pytest || true")
    val CPP = Toolchain("Clang, CMake, Make", "command -v cmake >/dev/null && (command -v clang >/dev/null || command -v gcc >/dev/null)", "clang cmake make ninja git")
    val RUST = Toolchain("Rust (cargo)", "command -v cargo >/dev/null", "rust git")
    val GO = Toolchain("Go", "command -v go >/dev/null", "golang git")
    val GODOT = Toolchain("Godot 4 (headless)", "command -v godot >/dev/null", "curl unzip",
        script = "URL=\$(curl -fsSL https://api.github.com/repos/godotengine/godot/releases/latest | grep -o 'https://[^\"]*linux.arm64.zip' | grep -v mono | head -1)\n" +
            "[ -n \"\$URL\" ] || { echo 'Godot arm64 build not found'; exit 1; }\nmkdir -p \"\$HOME/godot\" && cd \"\$HOME/godot\" && curl -fL \"\$URL\" -o g.zip && unzip -oq g.zip && rm g.zip\n" +
            "B=\$(find \"\$HOME/godot\" -maxdepth 1 -type f -name 'Godot*' | head -1); chmod +x \"\$B\"; ln -sf \"\$B\" \"\${PREFIX:-/usr/local}/bin/godot\"; godot --version",
        note = "Official Godot Linux builds need glibc; an Ubuntu distro is the safer place to run them.")

    /** Every stack found in [dir], most specific first. An Android project is not also listed as plain Gradle. */
    fun detect(dir: File): List<Stack> {
        if (!dir.isDirectory) return emptyList()
        fun f(name: String) = File(dir, name)
        fun has(vararg names: String) = names.firstOrNull { f(it).exists() }
        val out = ArrayList<Stack>()

        has("pubspec.yaml")?.let { ev ->
            out += Stack("flutter", "Flutter", ev, "flutter build apk --debug", "flutter run -d web-server --web-port 8080", "flutter test", FLUTTER,
                "Run serves the web build on port 8080; open it in the Browser tab.")
        }
        val gradleFile = has("build.gradle.kts", "build.gradle", "settings.gradle.kts", "settings.gradle")
        if (gradleFile != null && out.none { it.id == "flutter" }) {
            val gw = if (f("gradlew").exists()) "sh ./gradlew" else "gradle"
            val android = isAndroid(dir)
            out += if (android) Stack("android", "Android (Gradle)", gradleFile, "$gw assembleDebug --console=plain",
                "$gw assembleDebug --console=plain && find . -path '*/outputs/apk/*' -name '*.apk' | head -5", "$gw testDebugUnitTest --console=plain", ANDROID,
                "Run builds the debug APK and lists it; tap the APK in Files to install.")
            else Stack("gradle", "Java / Kotlin (Gradle)", gradleFile, "$gw build --console=plain", "$gw run --console=plain", "$gw test --console=plain", JDK)
        }
        has("package.json")?.let { ev ->
            val pm = when { f("pnpm-lock.yaml").exists() -> "pnpm"; f("yarn.lock").exists() -> "yarn"; f("bun.lockb").exists() || f("bun.lock").exists() -> "bun"; else -> "npm" }
            val scripts = runCatching { JSONObject(f("package.json").readText()).optJSONObject("scripts") }.getOrNull()
            fun s(vararg names: String) = names.firstOrNull { scripts?.has(it) == true }
            val install = if (f("node_modules").isDirectory) "" else "$pm install && "
            fun cmd(name: String?) = name?.let { install + if (pm == "npm" && it == "test") "npm test" else "$pm run $it" }
            val react = runCatching { f("package.json").readText().let { it.contains("\"react\"") || it.contains("\"next\"") } }.getOrDefault(false)
            out += Stack("node", if (react) "React / Node ($pm)" else "Node.js ($pm)", ev, cmd(s("build")), cmd(s("dev", "start", "serve", "preview")), cmd(s("test")), NODE,
                "Dev servers open in the Browser tab at the port they print.")
        }
        has("pyproject.toml", "requirements.txt", "setup.py", "manage.py", "main.py", "app.py")?.let { ev ->
            if (ev in listOf("main.py", "app.py") && out.isNotEmpty()) return@let
            val deps = when { f("requirements.txt").exists() -> "python3 -m pip install -r requirements.txt"; f("pyproject.toml").exists() || f("setup.py").exists() -> "python3 -m pip install -e ."; else -> null }
            val run = when { f("manage.py").exists() -> "python3 manage.py runserver 0.0.0.0:8000"; f("main.py").exists() -> "python3 main.py"; f("app.py").exists() -> "python3 app.py"; else -> null }
            out += Stack("python", "Python", ev, deps, run, "python3 -m pytest -q", PYTHON)
        }
        has("CMakeLists.txt")?.let { ev ->
            out += Stack("cmake", "C / C++ (CMake)", ev, "cmake -S . -B build -G Ninja && cmake --build build -j4",
                "cmake --build build -j4 && find build -maxdepth 2 -type f -perm -u+x ! -name '*.so' | head -1 | sh", "ctest --test-dir build --output-on-failure", CPP)
        }
        if (out.none { it.id == "cmake" }) has("Makefile", "makefile", "GNUmakefile")?.let { ev ->
            val text = runCatching { f(ev).readText() }.getOrDefault("")
            fun target(t: String) = Regex("(?m)^$t\\s*:").containsMatchIn(text)
            out += Stack("make", "C / C++ (Make)", ev, "make -j4", if (target("run")) "make run" else null, if (target("test")) "make test" else if (target("check")) "make check" else null, CPP)
        }
        has("Cargo.toml")?.let { out += Stack("rust", "Rust", it, "cargo build", "cargo run", "cargo test", RUST) }
        has("go.mod")?.let { out += Stack("go", "Go", it, "go build ./...", "go run .", "go test ./...", GO) }
        has("project.godot")?.let { ev ->
            val preset = runCatching { Regex("""(?m)^name="([^"]+)"""").find(f("export_presets.cfg").readText())?.groupValues?.get(1) }.getOrNull()
            out += Stack("godot", "Godot", ev,
                preset?.let { "mkdir -p build && godot --headless --path . --export-debug \"$it\" build/" } ?: "godot --headless --path . --import",
                "godot --headless --path . --quit-after 600", if (f("addons/gut").isDirectory) "godot --headless --path . -s addons/gut/gut_cmdln.gd -gexit" else null, GODOT,
                if (preset == null) "Add an export preset in Godot to build a game package; Build re-imports assets until then." else "")
        }
        return out
    }

    fun isAndroid(dir: File): Boolean {
        val candidates = listOf("app/build.gradle.kts", "app/build.gradle", "build.gradle.kts", "build.gradle")
        if (candidates.any { File(dir, it).exists() && File(dir, it).readText().let { t -> t.contains("com.android.application") || t.contains("com.android.library") || t.contains("android {") } }) return true
        return File(dir, "app/src/main/AndroidManifest.xml").exists() || File(dir, "src/main/AndroidManifest.xml").exists()
    }

    /** One shell line that prints which toolchains are present, as "id=1" or "id=0" per line. */
    fun checkScript(stacks: List<Stack>): String = stacks.distinctBy { it.id }.joinToString("\n") { "if ${it.toolchain.check}; then echo ${it.id}=1; else echo ${it.id}=0; fi" }

    fun parseCheck(output: String): Map<String, Boolean> = output.lines().mapNotNull { l ->
        val m = Regex("^([a-z]+)=([01])$").find(l.trim()) ?: return@mapNotNull null
        m.groupValues[1] to (m.groupValues[2] == "1")
    }.toMap()
}
