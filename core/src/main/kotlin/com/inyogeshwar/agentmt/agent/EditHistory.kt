package com.inyogeshwar.agentmt.agent

import java.io.File

/** A file's bytes before an agent edit; [existed] false means the edit created it, so undo deletes it. */
class FileBackup(val path: String, val existed: Boolean, val bytes: ByteArray?) {
    fun restore() {
        val f = File(path)
        if (existed && bytes != null) {
            f.parentFile?.mkdirs()
            f.writeBytes(bytes)
        } else if (f.exists()) {
            f.delete()
        }
    }
}

/** Files changed during one turn, with their state before that turn's first edit. */
class EditCheckpoint(val label: String, val at: Long, val files: List<FileBackup>, val messageId: Long = 0L)

/** Summary of what rewinding to [targetMessageId] will change before the user confirms. */
data class RewindPreview(
    val targetMessageId: Long,
    val messagesToRemove: Int,
    val filesToRestore: List<String>,
    val filesToDelete: List<String>,
    val hasFileCheckpoints: Boolean,
)

/** Computes the earliest backup state per file across checkpoints whose [EditCheckpoint.messageId] >= [targetMessageId]. */
fun planFileRewind(checkpoints: List<EditCheckpoint>, targetMessageId: Long): Map<String, FileBackup> {
    val earliest = LinkedHashMap<String, FileBackup>()
    // Walk newest → oldest so later writes are overwritten by the earlier pre-change state.
    checkpoints.asReversed()
        .filter { it.messageId >= targetMessageId && it.messageId > 0L }
        .forEach { cp -> cp.files.forEach { b -> earliest[b.path] = b } }
    return earliest
}
