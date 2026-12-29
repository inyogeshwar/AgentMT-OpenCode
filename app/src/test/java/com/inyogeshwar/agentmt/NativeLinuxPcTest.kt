package com.inyogeshwar.agentmt

import com.inyogeshwar.agentmt.agent.tools.ShellTool
import com.inyogeshwar.agentmt.core.linux.NativeEnv
import com.inyogeshwar.agentmt.core.linux.RelocateDebsScript
import com.inyogeshwar.agentmt.core.linux.Relocator
import com.inyogeshwar.agentmt.core.pc.PcLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.nio.file.Paths

/** v0.12.0: AgentMT Linux (native Termux packages) and Connect to PC. */
class NativeLinuxPcTest {
    @Test fun idsHaveTheSameLength() {
        assertEquals(Relocator.FROM.length, Relocator.TO.length)
        assertEquals("/data/data/com.termux/files/usr".length, "/data/data/in.openamt/files/usr".length)
    }

    @Test fun rewriteBytesInPlace() {
        val b = "x/data/data/com.termux/files/usr/bin\u0000com.termuxcom.termux".toByteArray()
        val size = b.size
        assertEquals(3, Relocator.rewrite(b))
        assertEquals(size, b.size)
        assertEquals("x/data/data/in.openamt/files/usr/bin\u0000in.openamtin.openamt", String(b))
    }

    @Test fun rewriteFileAcrossChunkBorders() {
        val dir = Files.createTempDirectory("reloc").toFile()
        try {
            val f = File(dir, "bin")
            // Put matches right on small chunk borders, plus random binary filler.
            val rnd = java.util.Random(7)
            val out = java.io.ByteArrayOutputStream()
            repeat(50) { i ->
                val filler = ByteArray(rnd.nextInt(40)).also { rnd.nextBytes(it) }
                // keep filler from accidentally containing the pattern start letters in a matching run
                out.write(filler.map { if (it == 'c'.code.toByte()) 0 else it }.toByteArray())
                out.write("com.termux".toByteArray())
                if (i % 3 == 0) out.write("com.termu".toByteArray()) // near miss
            }
            f.writeBytes(out.toByteArray())
            val before = f.length()
            assertEquals(50, Relocator.rewriteFile(f, chunk = 16))
            assertEquals(before, f.length())
            val text = String(f.readBytes(), Charsets.ISO_8859_1)
            assertFalse(text.contains("com.termux"))
            assertEquals(50, Regex("in\\.openamt").findAll(text).count())
        } finally { dir.deleteRecursively() }
    }

    @Test fun symlinksAndTree() {
        val root = Files.createTempDirectory("prefix").toFile()
        try {
            val links = Relocator.parseSymlinks("bash←./bin/sh\n/data/data/com.termux/files/usr/lib/libz.so.1←./lib/libz.so\n\n")
            assertEquals(listOf("bash" to "./bin/sh", "/data/data/com.termux/files/usr/lib/libz.so.1" to "./lib/libz.so"), links)
            File(root, "bin").mkdirs(); File(root, "bin/bash").writeText("#!/data/data/com.termux/files/usr/bin/sh\n")
            File(root, "share/com.termux").mkdirs(); File(root, "share/com.termux/x").writeText("ok")
            assertEquals(2, Relocator.createSymlinks(root, links))
            assertEquals("/data/data/in.openamt/files/usr/lib/libz.so.1", Files.readSymbolicLink(File(root, "lib/libz.so").toPath()).toString())
            Files.createSymbolicLink(File(root, "bin/old").toPath(), Paths.get("/data/data/com.termux/files/home"))
            val st = Relocator.relocateTree(root)
            assertTrue(st.filesChanged >= 1)
            assertEquals(0, Relocator.remaining(root))
            assertTrue(File(root, "share/in.openamt/x").exists())
            assertEquals("#!/data/data/in.openamt/files/usr/bin/sh\n", File(root, "bin/bash").readText())
        } finally { root.deleteRecursively() }
    }

    @Test fun executablesAndEnv() {
        assertTrue(Relocator.isExecutable("./bin/apt"))
        assertTrue(Relocator.isExecutable("lib/apt/methods/http"))
        assertFalse(Relocator.isExecutable("lib/libc++_shared.so"))
        val env = NativeEnv.buildEnv("/data/data/in.openamt/files/usr", "/data/data/in.openamt/files/home", mapOf("ANDROID_ROOT" to "/system", "SECRET" to "x"))
        assertEquals("/data/data/in.openamt/files/usr/bin", env["PATH"])
        assertEquals("/system", env["ANDROID_ROOT"])
        assertNull(env["SECRET"])
        assertTrue(env["LD_PRELOAD"]!!.endsWith("libtermux-exec.so"))
    }

    @Test fun aptHookAndPkgScript() {
        val p = "/data/data/in.openamt/files/usr"
        assertTrue(RelocateDebsScript.aptConf(p).contains("DPkg::Pre-Install-Pkgs {\"$p/libexec/agentmt-relocate-debs\";};"))
        val sh = RelocateDebsScript.script(p)
        assertTrue(sh.startsWith("#!$p/bin/sh\n"))
        assertTrue(sh.contains("OLD='com.termux'") && sh.contains("NEW='in.openamt'"))
        val pkg = NativeEnv.pkgInstallScript("python  nodejs; rm -rf /")
        assertTrue(pkg.endsWith("apt-get install -y -o Dpkg::Options::=--force-confnew python rm\n"))
        assertFalse(pkg.contains(";") || pkg.contains("-rf"))
    }

    @Test fun pickBootstrapRelease() {
        val json = """[{"tag_name":"bootstrap-2026.12.06-r1+pacman-android-7","assets":[{"name":"bootstrap-aarch64.zip","browser_download_url":"p"}]},
            {"tag_name":"bootstrap-2026.12.06-r1+apt.android-7","draft":false,"assets":[{"name":"bootstrap-arm.zip","browser_download_url":"a"},
            {"name":"bootstrap-aarch64.zip","browser_download_url":"https://x/b.zip"}]}]"""
        assertEquals("bootstrap-2026.12.06-r1+apt.android-7" to "https://x/b.zip", NativeEnv.pickBootstrap(json))
        assertNull(NativeEnv.pickBootstrap("[]"))
    }

    @Test fun shellEnvironmentChoice() {
        assertEquals("native", ShellTool.pickEnv("", nativeReady = true, prootReady = true))
        assertEquals("linux", ShellTool.pickEnv("", nativeReady = false, prootReady = true))
        assertEquals("android", ShellTool.pickEnv("", nativeReady = false, prootReady = false))
        assertEquals("linux", ShellTool.pickEnv("proot", nativeReady = true, prootReady = true))
        assertEquals("native", ShellTool.pickEnv("linux", nativeReady = true, prootReady = false))
        assertEquals("pc", ShellTool.pickEnv(" PC ", nativeReady = true, prootReady = true))
    }

    @Test fun pcPairingHelpers() {
        // Same value as pairingProof('123456', 'abc') in pc/agentmt-pc.mjs (node pc/agentmt-pc.mjs, 2026-12-11).
        assertEquals("f6ced6f4883ffc0981a6b9945819f680102b43097ad8ef7a0df9bde06fb3d2e4", PcLink.proof("123456", "abc"))
        assertEquals(64, PcLink.proof("000000", "n").length)
        assertEquals(PcLink.Found("My-PC", "10.0.0.2", 1250), PcLink.parseReply("AGENTMT_PC My-PC 1250\n", "10.0.0.2"))
        assertNull(PcLink.parseReply("HELLO x 1", "h"))
        assertNull(PcLink.parseReply("AGENTMT_PC x 99999", "h"))
        assertEquals("192.168.1.5" to 1250, PcLink.parseAddress("192.168.1.5"))
        assertEquals("192.168.1.5" to 8080, PcLink.parseAddress("http://192.168.1.5:8080/"))
        assertNull(PcLink.parseAddress(""))
        assertNull(PcLink.parseAddress("host:abc"))
        assertEquals("aabbcc", PcLink.normalizeFingerprint("AA:BB:cc "))
        val pinned = PcLink.Pc("id", "MyPC", "192.168.1.5", 1250, tlsFingerprint = "a".repeat(64))
        assertEquals("https://192.168.1.5:1250", pinned.base)
        assertEquals(true, pinned.isEncrypted)
        val legacy = PcLink.Pc("id2", "OldPC", "192.168.1.6", 1250)
        assertEquals("http://192.168.1.6:1250", legacy.base)
        assertEquals(false, legacy.isEncrypted)
        // Cross-language parity with signRequest() in pc/agentmt-pc.mjs.
        assertEquals(
            "6b2a433ba7ddf28a2ff4ea931d639e70fd142b503127b64ab504387dc25b3664",
            PcLink.signRequest("k1", "GET", "/info", "1700000000", "0123456789abcdef0123456789abcdef", ByteArray(0)),
        )
        assertEquals(
            "90df358656039e3a1d26b271558c4c82d176a5de56e52c94770440691d9334c8",
            PcLink.signRequest("k1", "POST", "/exec", "1700000000", "fedcba9876543210fedcba9876543210", """{"cmd":"ls"}""".toByteArray(Charsets.UTF_8)),
        )
    }
}
