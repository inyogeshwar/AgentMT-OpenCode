package com.inyogeshwar.agentmt.data

import com.inyogeshwar.agentmt.data.projects.ProjectClone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ProjectCloneTest {
    @Test fun parsesCommonForms() {
        val want = ProjectClone.Spec("inyogeshwar", "AgentMT")
        listOf("https://github.com/inyogeshwar/AgentMT", "https://github.com/inyogeshwar/AgentMT.git", "github.com/inyogeshwar/AgentMT/",
            "git@github.com:inyogeshwar/AgentMT.git", "inyogeshwar/AgentMT", "https://github.com/inyogeshwar/AgentMT/tree/main/core")
            .forEach { assertEquals(it, want, ProjectClone.parse(it)) }
        assertEquals("https://github.com/inyogeshwar/AgentMT.git", want.httpsUrl)
    }

    @Test fun rejectsJunk() {
        listOf("", "AgentMT", "https://github.com/", "a/..", "bad owner/repo", "o/r;rm -rf").forEach { assertNull(it, ProjectClone.parse(it)) }
    }

    @Test fun unzipStripsRootAndBlocksTraversal() {
        val bytes = ByteArrayOutputStream().also { bo ->
            ZipOutputStream(bo).use { z ->
                z.putNextEntry(ZipEntry("repo-abc/")); z.closeEntry()
                z.putNextEntry(ZipEntry("repo-abc/src/a.txt")); z.write("hi".toByteArray()); z.closeEntry()
                z.putNextEntry(ZipEntry("repo-abc/../../evil.txt")); z.write("x".toByteArray()); z.closeEntry()
            }
        }.toByteArray()
        val dir = Files.createTempDirectory("clone").toFile()
        val dest = java.io.File(dir, "out")
        ProjectClone.unzipStripRoot(bytes.inputStream(), dest)
        assertEquals("hi", java.io.File(dest, "src/a.txt").readText())
        assertTrue(!java.io.File(dir, "evil.txt").exists() && !java.io.File(dir.parentFile, "evil.txt").exists())
        dir.deleteRecursively()
    }
}
