package com.inyogeshwar.agentmt.data

import com.inyogeshwar.agentmt.agent.attachments.AttachmentCodec
import com.inyogeshwar.agentmt.agent.attachments.Attachment
import com.inyogeshwar.agentmt.agent.attachments.FolderZip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class FolderZipTest {
    @Test fun packsUnderRootAndCapsSize() {
        val f = Files.createTempFile("z", ".zip").toFile()
        val entries = sequenceOf(
            FolderZip.Entry("src/Main.kt", 5) { "hello".byteInputStream() },
            FolderZip.Entry("../evil.txt", 1) { "x".byteInputStream() },
            FolderZip.Entry("big.bin", 100) { ByteArray(100).inputStream() },
        )
        val r = f.outputStream().use { FolderZip.write(it, "My App", entries, maxBytes = 50) }
        assertEquals(2, r.files); assertEquals(1, r.skipped)
        val names = FolderZip.list(f)
        assertTrue(names.any { it.startsWith("My App/src/Main.kt") })
        assertTrue(names.any { it.startsWith("My App/evil.txt") }) // ".." stripped
        assertTrue(FolderZip.skipDir("node_modules"))
        val (text, _) = AttachmentCodec.materialize(listOf(Attachment("My App.zip", "application/zip", "x", f.length(), "binary")), true, { f }, { null })
        assertTrue(text.contains("<attached_archive") && text.contains("Main.kt"))
    }
}
