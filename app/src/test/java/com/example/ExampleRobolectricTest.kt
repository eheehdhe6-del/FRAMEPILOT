package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ProjectStore
import com.example.data.SampleProjects
import com.example.domain.model.DrawingTool
import com.example.domain.model.ShapeType
import com.example.domain.model.StrokePoint
import com.example.ui.studio.StudioViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("FramePilot", appName)
    }

    @Test
    fun `project store seeds stickman and butterfly sample instead of graduation reel`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ProjectStore.clearAllProjects(context)
        val store = ProjectStore(context)
        val summaries = store.ensureSeededAndList()
        assertTrue(summaries.any { it.id == "sample-park-butterfly" && it.name == "Park Butterfly Reel" })
        assertFalse(summaries.any { it.id == "sample-graduation-reel" })
        ProjectStore.clearAllProjects(context)
    }

    @Test
    fun `studio viewmodel bucket fill fills closed cel loop and closed shape without flooding background on empty tap`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        kotlinx.coroutines.runBlocking {
            ProjectStore.clearAllProjects(app)
        }
        val blank = SampleProjects.createBlankProject("Fill Check", 1080, 1920, "9:16", 24)
        kotlinx.coroutines.runBlocking {
            ProjectStore(app).saveProject(blank)
        }

        val vm = StudioViewModel(app)
        vm.loadProject(blank.id)
        val deadline = System.currentTimeMillis() + 5_000L
        while (vm.uiState.value.project == null && System.currentTimeMillis() < deadline) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Thread.sleep(15)
        }

        val origBg = vm.uiState.value.activeScene!!.background.primaryColorHex
        vm.setTool(DrawingTool.PEN)
        // Draw a closed freehand loop on the active animated character layer (lands on active frame cel)
        vm.addCompletedStroke(
            listOf(
                StrokePoint(300f, 300f, 1f, 300f / 1080f, 300f / 1920f),
                StrokePoint(500f, 300f, 1f, 500f / 1080f, 300f / 1920f),
                StrokePoint(500f, 500f, 1f, 500f / 1080f, 500f / 1920f),
                StrokePoint(300f, 500f, 1f, 300f / 1080f, 500f / 1920f),
                StrokePoint(304f, 305f, 1f, 304f / 1080f, 305f / 1920f)
            )
        )
        // Add a closed rectangle on the active animated layer
        vm.addShape(ShapeType.RECTANGLE, 600f, 700f, 800f, 900f)

        vm.setBrushColor("#FF6B5B")
        vm.setTool(DrawingTool.FILL)

        // 1. Tap empty space -> background must remain completely untouched
        vm.handleFillTap(100f, 1500f)
        assertEquals(origBg, vm.uiState.value.activeScene!!.background.primaryColorHex)

        // 2. Tap inside closed freehand loop on animated cel -> loop becomes filled
        vm.handleFillTap(400f, 400f)
        val celStrokes = vm.uiState.value.selectedFrame!!.layerDrawings[vm.uiState.value.selectedLayerId].orEmpty()
        assertTrue(celStrokes.single().isFilledLoop)
        assertEquals("#FF6B5B", celStrokes.single().fillColorHex)
        assertEquals(origBg, vm.uiState.value.activeScene!!.background.primaryColorHex)

        // 3. Tap inside closed rectangle on animated cel -> rectangle becomes filled
        vm.setBrushColor("#4EA8FF")
        vm.handleFillTap(700f, 800f)
        val celShapes = vm.uiState.value.selectedFrame!!.layerShapes[vm.uiState.value.selectedLayerId].orEmpty()
        assertTrue(celShapes.single().filled)
        assertEquals("#4EA8FF", celShapes.single().fillColorHex)
        assertEquals(origBg, vm.uiState.value.activeScene!!.background.primaryColorHex)

        kotlinx.coroutines.runBlocking {
            ProjectStore.clearAllProjects(app)
        }
    }

    @Test
    fun `onion skin toggles scope per layer and onion ghosts are excluded from bucket fill`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        kotlinx.coroutines.runBlocking {
            ProjectStore.clearAllProjects(app)
        }
        val sample = SampleProjects.createParkButterflySample()
        kotlinx.coroutines.runBlocking {
            ProjectStore(app).saveProject(sample)
        }

        val vm = StudioViewModel(app)
        vm.loadProject(sample.id)
        val deadline = System.currentTimeMillis() + 5_000L
        while (vm.uiState.value.project == null && System.currentTimeMillis() < deadline) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Thread.sleep(15)
        }

        val state0 = vm.uiState.value
        val activeLayer = state0.selectedLayer!!
        val otherAnimated = state0.activeScene!!.layers.first { !it.effectiveIsStatic && it.id != activeLayer.id }
        val bgLayer = state0.activeScene!!.layers.first { it.effectiveIsStatic }

        // Default is active-layer-only
        assertTrue(activeLayer.effectiveOnionSkinEnabled(activeLayer.id))
        assertFalse(otherAnimated.effectiveOnionSkinEnabled(activeLayer.id))
        assertFalse(bgLayer.effectiveOnionSkinEnabled(activeLayer.id))

        // Toggle active layer off -> back on; pin other animated layer on -> reset all
        vm.toggleLayerOnionSkin(activeLayer.id)
        assertEquals(false, vm.uiState.value.activeScene!!.layers.find { it.id == activeLayer.id }?.onionSkinEnabled)
        vm.toggleLayerOnionSkin(otherAnimated.id)
        assertEquals(true, vm.uiState.value.activeScene!!.layers.find { it.id == otherAnimated.id }?.onionSkinEnabled)
        vm.resetOnionSkinToActiveLayerOnly()
        assertTrue(vm.uiState.value.activeScene!!.layers.all { it.onionSkinEnabled == null })

        // Bucket fill must NOT hit onion-skin ghost loops from Frame 1 when current Frame 2 is blank
        vm.selectLayer(otherAnimated.id)
        vm.setTool(DrawingTool.PEN)
        vm.addCompletedStroke(
            listOf(
                StrokePoint(200f, 200f, 1f, 200f / 1080f, 200f / 1920f),
                StrokePoint(400f, 200f, 1f, 400f / 1080f, 200f / 1920f),
                StrokePoint(400f, 400f, 1f, 400f / 1080f, 400f / 1920f),
                StrokePoint(200f, 400f, 1f, 200f / 1080f, 400f / 1920f),
                StrokePoint(204f, 204f, 1f, 204f / 1080f, 204f / 1920f)
            )
        )
        // Advance to a newly added blank Frame 2 (Frame 1 is now only an onion-skin ghost!)
        vm.addBlankFrameAfterSelected()
        vm.setBrushColor("#2EC49A")
        vm.setTool(DrawingTool.FILL)
        vm.handleFillTap(300f, 300f)

        // Frame 2 remains empty & Frame 1 loop remains unfilled
        val curFrames = vm.uiState.value.activeScene!!.orderedFrames()
        assertTrue(curFrames[1].layerDrawings[otherAnimated.id].isNullOrEmpty())
        assertFalse(curFrames[0].layerDrawings[otherAnimated.id].orEmpty().any { it.isFilledLoop })

        kotlinx.coroutines.runBlocking {
            ProjectStore.clearAllProjects(app)
        }
    }

    @Test
    fun `static multi-slide deck viewmodel supports add duplicate reorder rename delete and blocks playback`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        kotlinx.coroutines.runBlocking {
            ProjectStore.clearAllProjects(app)
        }
        val staticProj = SampleProjects.createBlankProject(
            name = "Pitch Deck",
            width = 1080,
            height = 1080,
            aspectLabel = "1:1",
            fps = 1,
            projectType = com.example.domain.model.ProjectType.STATIC_GRAPHIC,
            creativeBrief = "Multi-slide square social deck"
        )
        kotlinx.coroutines.runBlocking {
            ProjectStore(app).saveProject(staticProj)
        }

        val vm = StudioViewModel(app)
        vm.loadProject(staticProj.id)
        val deadline = System.currentTimeMillis() + 5_000L
        while (vm.uiState.value.project == null && System.currentTimeMillis() < deadline) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Thread.sleep(15)
        }

        // Static deck opens with onion skin OFF, and playback/frame/motion controls are strict no-ops
        assertTrue(vm.uiState.value.isStaticProject)
        assertFalse(vm.uiState.value.onionSkinEnabled)
        vm.togglePlayPause()
        vm.addBlankFrameAfterSelected()
        vm.setLayerHoldFrames(staticProj.scenes.first().layers.first().id, 24)
        vm.setMode(com.example.domain.model.StudioMode.MOTION_STUDIO)
        assertFalse(vm.uiState.value.isPlaying)
        assertEquals(1, vm.uiState.value.activeScene!!.frames.size)
        assertEquals(com.example.domain.model.StudioMode.DRAW_FRAMES, vm.uiState.value.activeMode)

        // Add Slide 2, draw a stroke on Slide 2, duplicate into Slide 3, rename Slide 3, reorder, step, and delete
        vm.addBlankSlide("Features")
        assertEquals(2, vm.uiState.value.orderedScenes().size)
        assertEquals("Features", vm.uiState.value.activeScene!!.name)
        vm.addCompletedStroke(
            listOf(
                StrokePoint(100f, 100f, 1f, 100f / 1080f, 100f / 1080f),
                StrokePoint(400f, 400f, 1f, 400f / 1080f, 400f / 1080f)
            )
        )
        // Slide 1 must remain isolated/empty while Slide 2 holds the new stroke
        assertEquals(0, vm.uiState.value.orderedScenes()[0].layers.sumOf { it.sceneStrokes.size })
        assertEquals(1, vm.uiState.value.orderedScenes()[1].layers.sumOf { it.sceneStrokes.size })

        vm.duplicateSlide()
        assertEquals(3, vm.uiState.value.orderedScenes().size)
        val dupSlideId = vm.uiState.value.activeScene!!.id
        vm.renameSlide(dupSlideId, "Pricing")
        assertEquals("Pricing", vm.uiState.value.activeScene!!.name)

        // Move Pricing earlier before Features
        vm.moveSlide(dupSlideId, -1)
        assertEquals(listOf("Slide 1", "Pricing", "Features"), vm.uiState.value.orderedScenes().map { it.name })

        // Step backward & forward across slides
        vm.stepSlide(-1)
        assertEquals("Slide 1", vm.uiState.value.activeScene!!.name)
        vm.stepSlide(+1)
        assertEquals("Pricing", vm.uiState.value.activeScene!!.name)

        // Onion skin toggle & per-layer toggle work in static mode
        vm.toggleOnionSkin()
        assertTrue(vm.uiState.value.onionSkinEnabled)
        val activeLayerId = vm.uiState.value.selectedLayerId
        vm.toggleLayerOnionSkin(activeLayerId)
        assertEquals(false, vm.uiState.value.activeScene!!.layers.find { it.id == activeLayerId }?.onionSkinEnabled)

        // Delete Pricing slide -> leaves Slide 1 & Features
        vm.deleteSlide(dupSlideId)
        assertEquals(listOf("Slide 1", "Features"), vm.uiState.value.orderedScenes().map { it.name })

        kotlinx.coroutines.runBlocking {
            ProjectStore.clearAllProjects(app)
        }
    }
}
