package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ExportResolutionPreset
import com.example.data.ImageExportFormat
import com.example.data.MediaExporter
import com.example.data.ProjectMediaRenderer
import com.example.data.SampleProjects
import com.example.domain.model.ProjectType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MediaExportTests {

    @Test
    fun `computeOutputDimensions preserves aspect ratio and aligns video frames to multiples of 16`() {
        val (fullW, fullH) = ProjectMediaRenderer.computeOutputDimensions(
            docWidth = 1080,
            docHeight = 1920,
            maxLongEdgePx = null,
            alignForVideo = false
        )
        assertEquals(1080, fullW)
        assertEquals(1920, fullH)

        val (hdW, hdH) = ProjectMediaRenderer.computeOutputDimensions(
            docWidth = 1080,
            docHeight = 1920,
            maxLongEdgePx = 720,
            alignForVideo = false
        )
        assertEquals(405, hdW)
        assertEquals(720, hdH)

        val (vidW, vidH) = ProjectMediaRenderer.computeOutputDimensions(
            docWidth = 1080,
            docHeight = 1920,
            maxLongEdgePx = 1080,
            alignForVideo = true
        )
        assertEquals(0, vidW % 16)
        assertEquals(0, vidH % 16)
        assertTrue(vidW > 0 && vidH <= 1080)
    }

    @Test
    fun `exportSceneImageBytes renders valid PNG and JPEG images from animated sample`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val sample = SampleProjects.createParkButterflySample()

        val pngBytes = MediaExporter.exportSceneImageBytes(
            context = ctx,
            project = sample,
            sceneIndex = 0,
            timeMs = 1500L,
            format = ImageExportFormat.PNG,
            resolutionPreset = ExportResolutionPreset.HD_720
        )
        assertTrue("PNG bytes should not be empty", pngBytes.size > 100)
        // PNG magic header: 89 50 4E 47
        assertEquals(0x89.toByte(), pngBytes[0])
        assertEquals(0x50.toByte(), pngBytes[1])
        assertEquals(0x4E.toByte(), pngBytes[2])
        assertEquals(0x47.toByte(), pngBytes[3])

        val jpgBytes = MediaExporter.exportSceneImageBytes(
            context = ctx,
            project = sample,
            sceneIndex = 0,
            timeMs = 1500L,
            format = ImageExportFormat.JPEG,
            resolutionPreset = ExportResolutionPreset.HD_720
        )
        assertTrue("JPEG bytes should not be empty", jpgBytes.size > 100)
        // JPEG magic header: FF D8 FF
        assertEquals(0xFF.toByte(), jpgBytes[0])
        assertEquals(0xD8.toByte(), jpgBytes[1])
        assertEquals(0xFF.toByte(), jpgBytes[2])
    }

    @Test
    fun `exportAllSlidesZipBytes bundles every slide image in multi-slide static deck`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val base = SampleProjects.createBlankProject(
            name = "Brand Deck",
            width = 1080,
            height = 1080,
            aspectLabel = "1:1",
            fps = 1,
            projectType = ProjectType.STATIC_GRAPHIC
        )
        val slide1 = base.scenes.first().copy(name = "Cover")
        val slide2 = slide1.copy(id = "slide-2", orderIndex = 1, name = "Features")
        val deck = base.copy(scenes = listOf(slide1, slide2))

        val zipBytes = MediaExporter.exportAllSlidesZipBytes(
            context = ctx,
            project = deck,
            format = ImageExportFormat.PNG,
            resolutionPreset = ExportResolutionPreset.HD_720
        )

        val entries = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries += entry.name
                val content = zis.readBytes()
                assertEquals(0x89.toByte(), content[0])
                assertEquals(0x50.toByte(), content[1])
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        assertEquals(2, entries.size)
        assertTrue(entries[0].startsWith("slide_01_cover") && entries[0].endsWith(".png"))
        assertTrue(entries[1].startsWith("slide_02_features") && entries[1].endsWith(".png"))

        // Video duration uses per-slide seconds for static decks
        assertEquals(6000L, MediaExporter.computeVideoDurationMs(deck, staticSlideDurationMs = 3000L))
    }
}
