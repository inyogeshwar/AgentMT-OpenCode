package com.inyogeshwar.agentmt.feature.browser

import android.app.DownloadManager
import java.io.File
import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BrowserDownloadsTest {

    @Test
    fun classifiesImagesVideosDocsAndFiles() {
        assertEquals(DownloadCategory.Images, BrowserDownloads.classify("photo.webp", ""))
        assertEquals(DownloadCategory.Images, BrowserDownloads.classify("download", "image/png"))
        assertEquals(DownloadCategory.Videos, BrowserDownloads.classify("clip.mp4", ""))
        assertEquals(DownloadCategory.Videos, BrowserDownloads.classify("stream", "video/webm"))
        assertEquals(DownloadCategory.Documents, BrowserDownloads.classify("guide.pdf", ""))
        assertEquals(DownloadCategory.Documents, BrowserDownloads.classify("notes.md", "text/markdown"))
        assertEquals(DownloadCategory.Files, BrowserDownloads.classify("app.apk", "application/vnd.android.package-archive"))
        assertEquals(DownloadCategory.Files, BrowserDownloads.classify("archive.zip", "application/zip"))
    }

    @Test
    fun sanitizesFilenamesAndAppendsMimeExtension() {
        assertEquals(
            "my_report.pdf",
            BrowserDownloads.sanitizeFileName(
                rawName = null,
                url = "https://example.com/dl?id=1",
                mimeType = "application/pdf",
                contentDisposition = "attachment; filename=\"my:report.pdf\"",
            ),
        )
        assertEquals(
            "download.webp",
            BrowserDownloads.sanitizeFileName(
                rawName = null,
                url = "data:image/webp;base64,AAA",
                mimeType = "image/webp",
                contentDisposition = null,
            ),
        )
        assertEquals(
            "clip.mp4",
            BrowserDownloads.sanitizeFileName(
                rawName = "clip",
                url = "blob:https://example.com/123",
                mimeType = "video/mp4",
                contentDisposition = null,
            ),
        )
    }

    @Test
    fun decodesBase64AndPlainDataUris() {
        val decodedB64 = BrowserDownloads.decodeDataUri("data:image/png;base64,aGVsbG8=")
        assertNotNull(decodedB64)
        assertEquals("image/png", decodedB64!!.first)
        assertArrayEquals("hello".toByteArray(), decodedB64.second)

        val decodedText = BrowserDownloads.decodeDataUri("data:text/plain,hi%20agent")
        assertNotNull(decodedText)
        assertEquals("text/plain", decodedText!!.first)
        assertArrayEquals("hi agent".toByteArray(), decodedText.second)
    }

    @Test
    fun savesAndReloadsDownloadHistoryJson() {
        val dir = createTempDirectory("browser-dl-test").toFile()
        val f = File(dir, "downloads.json")
        val items = listOf(
            BrowserDownload(
                id = 42L,
                fileName = "movie.mp4",
                url = "https://example.com/movie.mp4",
                mimeType = "video/mp4",
                localPath = "/storage/emulated/0/Download/AgentMT/movie.mp4",
                status = DownloadManager.STATUS_SUCCESSFUL,
                downloadedBytes = 2048L,
                totalBytes = 2048L,
                createdAt = 1700000000000L,
            ),
        )
        BrowserDownloads.save(f, items)
        val loaded = BrowserDownloads.load(f)
        assertEquals(1, loaded.size)
        assertEquals(items[0], loaded[0])
        dir.deleteRecursively()
    }
}
