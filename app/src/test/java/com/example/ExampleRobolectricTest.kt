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
}
