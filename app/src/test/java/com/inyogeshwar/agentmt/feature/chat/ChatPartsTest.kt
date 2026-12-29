package com.inyogeshwar.agentmt.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatPartsTest {

    @Test
    fun extractsDiffCountsAndTextForEditWriteAndPatchTools() {
        val editArgs = """{"path":"app/Main.kt","old_string":"val a = 1\nval b = 2","new_string":"val a = 10\nval b = 20\nval c = 30"}"""
        assertEquals(3 to 2, toolDiffCounts("edit_file", editArgs, null))
        val editDiff = toolDiffText("edit_file", editArgs, null)
        assertTrue(editDiff.contains("- val a = 1"))
        assertTrue(editDiff.contains("+ val c = 30"))

        val writeArgs = """{"path":"foo.txt","content":"line1\nline2"}"""
        assertEquals(2 to 0, toolDiffCounts("write_file", writeArgs, null))
        assertTrue(toolDiffText("write_file", writeArgs, null).contains("+ line1"))

        val patchArgs = """{"patchText":"*** Begin Patch\n*** Update File: a.kt\n@@\n-old\n+new1\n+new2\n*** End Patch"}"""
        assertEquals(2 to 1, toolDiffCounts("patch", patchArgs, null))
        assertTrue(toolDiffText("patch", patchArgs, null).contains("+new2"))
    }
}
