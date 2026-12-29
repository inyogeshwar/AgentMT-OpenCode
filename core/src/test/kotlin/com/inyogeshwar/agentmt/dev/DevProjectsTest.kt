package com.inyogeshwar.agentmt.dev

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DevProjectsTest {
    private fun dir(vararg files: Pair<String, String>): File = Files.createTempDirectory("dev").toFile().also { d ->
        files.forEach { (n, t) -> File(d, n).apply { parentFile.mkdirs(); writeText(t) } }
    }

    @Test fun android() {
        val s = DevProjects.detect(dir("settings.gradle.kts" to "", "gradlew" to "", "app/build.gradle.kts" to "plugins { id(\"com.android.application\") }")).single()
        assertEquals("android", s.id); assertTrue(s.build!!.startsWith("sh ./gradlew assembleDebug"))
    }

    @Test fun plainGradleAndFlutterWins() {
        assertEquals("gradle", DevProjects.detect(dir("build.gradle" to "plugins { id 'java' }")).single().id)
        assertEquals(listOf("flutter"), DevProjects.detect(dir("pubspec.yaml" to "name: x", "android/build.gradle" to "", "build.gradle" to "")).map { it.id })
    }

    @Test fun nodeUsesLockfileAndScripts() {
        val s = DevProjects.detect(dir("package.json" to """{"scripts":{"dev":"vite","build":"vite build"},"dependencies":{"react":"18"}}""", "pnpm-lock.yaml" to "")).single()
        assertEquals("React / Node (pnpm)", s.label)
        assertEquals("pnpm install && pnpm run build", s.build)
        assertEquals("pnpm install && pnpm run dev", s.run)
        assertNull(s.test)
    }

    @Test fun pythonCmakeMakeRustGoGodot() {
        assertEquals("python3 manage.py runserver 0.0.0.0:8000", DevProjects.detect(dir("manage.py" to "", "requirements.txt" to "")).single().run)
        assertEquals("cmake", DevProjects.detect(dir("CMakeLists.txt" to "", "Makefile" to "")).single().id)
        assertEquals("make test", DevProjects.detect(dir("Makefile" to "all:\n\tcc x.c\ntest:\n\t./t\n")).single().test)
        assertEquals("cargo run", DevProjects.detect(dir("Cargo.toml" to "")).single().run)
        assertEquals("go test ./...", DevProjects.detect(dir("go.mod" to "")).single().test)
        val g = DevProjects.detect(dir("project.godot" to "", "export_presets.cfg" to "[preset.0]\nname=\"Android\"\n")).single()
        assertTrue(g.build!!.contains("--export-debug \"Android\""))
    }

    @Test fun checkRoundTrip() {
        val st = DevProjects.detect(dir("Cargo.toml" to "", "go.mod" to ""))
        assertTrue(DevProjects.checkScript(st).contains("command -v cargo"))
        assertEquals(mapOf("rust" to true, "go" to false), DevProjects.parseCheck("rust=1\nnoise\ngo=0\n"))
    }
}
