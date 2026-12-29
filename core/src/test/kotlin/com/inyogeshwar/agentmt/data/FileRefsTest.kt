package com.inyogeshwar.agentmt.data

import com.inyogeshwar.agentmt.agent.files.FileRefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class FileRefsTest {
    @Test fun findsCodeSpansLinksAndBarePaths() {
        val t = "Project export: `antigem-hub-1080p.mp4` (12.3 MB). See [the frame](out/export-check.jpg) and build/app-debug.apk. " +
            "Version v0.14.0, e.g. this, https://example.com/a.png\n```\nnot/this.txt\n```"
        val c = FileRefs.candidates(t)
        assertEquals(listOf("antigem-hub-1080p.mp4", "out/export-check.jpg", "build/app-debug.apk"), c)
    }

    @Test fun resolvesOnlyExistingFiles() {
        val root = Files.createTempDirectory("refs").toFile()
        java.io.File(root, "out").mkdirs(); java.io.File(root, "out/a.png").writeText("x")
        val got = FileRefs.resolve("made `out/a.png` and `out/missing.png`", root)
        assertEquals(1, got.size); assertTrue(got[0].path.replace('\\', '/').endsWith("out/a.png"))
        assertEquals(FileRefs.Kind.Apk, FileRefs.kindOf("x.APK")); assertEquals("12.3 MB", FileRefs.humanSize(12_897_484))
        root.deleteRecursively()
    }
}
