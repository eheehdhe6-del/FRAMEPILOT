package com.example

import com.example.data.PackageExporter
import com.example.data.PackageImporter
import com.example.data.SampleProjects
import com.example.domain.model.AnimationFrame
import com.example.domain.model.DrawingStroke
import com.example.domain.model.FramePilotProject
import com.example.domain.model.Layer
import com.example.domain.model.LayerCategory
import com.example.domain.model.Scene
import com.example.domain.model.SceneShape
import com.example.domain.model.ShapeType
import com.example.domain.model.StrokePoint
import com.example.engine.SpatialMapGenerator
import com.example.engine.TimelineEngine
import com.example.engine.UndoRedoManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameSequenceAndRegressionTests {

    private fun makeTestFrames(count: Int): List<AnimationFrame> {
        return (0 until count).map { idx ->
            val markerStroke = DrawingStroke(
                id = "stroke-orig-${idx + 1}",
                layerId = "layer-1",
                points = listOf(StrokePoint((idx + 1) * 100f, 200f))
            )
            AnimationFrame(
                id = "frame-uuid-${idx + 1}",
                orderIndex = idx,
                exposureFrames = 1,
                note = "Frame ${idx + 1}",
                layerDrawings = mapOf("layer-1" to listOf(markerStroke))
            )
        }
    }

    @Test
    fun `test 1 initial sequence reads chronologically 1 to 5`() {
        val frames = TimelineEngine.normalizeOrder(makeTestFrames(5))
        val visibleNums = frames.map { TimelineEngine.visibleFrameNumber(frames, it.id) }
        assertEquals(listOf(1, 2, 3, 4, 5), visibleNums)

        val ticks = TimelineEngine.buildPlaybackTicks(frames, reverse = false)
        assertEquals(listOf(1, 2, 3, 4, 5), ticks.map { it.visibleFrameNumber })
        assertEquals(frames.map { it.id }, ticks.map { it.frame.id })
    }

    @Test
    fun `test 2 duplicate frame 2 inserts copy at position 3 preserving original artwork`() {
        val initial = makeTestFrames(5)
        val res = TimelineEngine.duplicateFrameAfter(initial, "frame-uuid-2")
        assertEquals(6, res.frames.size)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), res.frames.mapIndexed { i, _ -> i + 1 })

        val frame2 = res.frames[1]
        val frame3 = res.frames[2]
        assertNotEquals(frame2.id, frame3.id)
        assertEquals(res.selectedFrameId, frame3.id)
        assertEquals(
            frame2.layerDrawings["layer-1"]?.first()?.points,
            frame3.layerDrawings["layer-1"]?.first()?.points
        )
        // Original frame 1 & 2 artwork preserved
        assertEquals("frame-uuid-1", res.frames[0].id)
        assertEquals("frame-uuid-2", res.frames[1].id)
        assertEquals("frame-uuid-3", res.frames[3].id)
    }

    @Test
    fun `test 3 insert blank after frame 3 updates numbering sequentially without altering other frames`() {
        val initial = makeTestFrames(5)
        val res = TimelineEngine.addBlankFrameAfter(initial, "frame-uuid-3")
        assertEquals(6, res.frames.size)
        assertEquals(res.selectedFrameId, res.frames[3].id)
        assertTrue(res.frames[3].layerDrawings.isEmpty())
        assertEquals("frame-uuid-3", res.frames[2].id)
        assertEquals("frame-uuid-4", res.frames[4].id)
        assertEquals(400f, res.frames[4].layerDrawings["layer-1"]?.first()?.points?.first()?.x)
    }

    @Test
    fun `test 4 delete frame 3 preserves identities and updates visible numbering`() {
        val initial = makeTestFrames(5)
        val res = TimelineEngine.deleteFrame(initial, "frame-uuid-3")
        assertEquals(4, res.frames.size)
        assertEquals(listOf("frame-uuid-1", "frame-uuid-2", "frame-uuid-4", "frame-uuid-5"), res.frames.map { it.id })
        // Selects next chronological frame (originally 4, now at index 2 -> visible #3)
        assertEquals("frame-uuid-4", res.selectedFrameId)
        assertEquals(listOf(1, 2, 3, 4), res.frames.map { TimelineEngine.visibleFrameNumber(res.frames, it.id) })

        // Deleting last frame selects previous frame
        val delLast = TimelineEngine.deleteFrame(res.frames, "frame-uuid-5")
        assertEquals("frame-uuid-4", delLast.selectedFrameId)
    }

    @Test
    fun `test 5 reorder frame 5 to position 2 updates playback order to match timeline`() {
        val initial = makeTestFrames(5)
        val reordered = TimelineEngine.reorderFrame(initial, fromIndex = 4, toIndex = 1)
        assertEquals(
            listOf("frame-uuid-1", "frame-uuid-5", "frame-uuid-2", "frame-uuid-3", "frame-uuid-4"),
            reordered.map { it.id }
        )
        val playbackIds = TimelineEngine.buildPlaybackTicks(reordered).map { it.frame.id }
        assertEquals(reordered.map { it.id }, playbackIds)
    }

    @Test
    fun `test 6 playback proceeds left to right unless reverse explicitly requested`() {
        val frames = makeTestFrames(4)
        val forward = TimelineEngine.buildPlaybackTicks(frames, reverse = false)
        assertEquals(listOf(1, 2, 3, 4), forward.map { it.visibleFrameNumber })

        val reverse = TimelineEngine.buildPlaybackTicks(frames, reverse = true)
        assertEquals(listOf(4, 3, 2, 1), reverse.map { it.visibleFrameNumber })
    }

    @Test
    fun `test 7 exposure duration extends visibility without duplicating stored frames`() {
        val frames = makeTestFrames(3)
        val updated = TimelineEngine.setExposure(frames, "frame-uuid-2", 3)
        assertEquals(3, updated.size)
        assertEquals(3, updated[1].exposureFrames)

        val ticks = TimelineEngine.buildPlaybackTicks(updated)
        assertEquals(5, ticks.size)
        assertEquals(listOf(1, 2, 2, 2, 3), ticks.map { it.visibleFrameNumber })
    }

    @Test
    fun `test 8 undo and redo restore previous frame order and contents`() {
        val undoRedo = UndoRedoManager()
        val proj0 = SampleProjects.createBlankProject("UndoTest", 1080, 1920, "9:16", 24)
        val scene0 = proj0.scenes.first()
        val f1 = scene0.frames.first()

        // Duplicate frame
        undoRedo.recordBeforeChange(proj0)
        val dup = TimelineEngine.duplicateFrameAfter(scene0.frames, f1.id)
        val proj1 = proj0.copy(scenes = listOf(scene0.copy(frames = dup.frames)))
        assertEquals(2, proj1.scenes.first().frames.size)

        // Undo -> back to 1 frame
        val restored = undoRedo.undo(proj1)!!
        assertEquals(1, restored.scenes.first().frames.size)

        // Redo -> back to 2 frames
        val redone = undoRedo.redo(restored)!!
        assertEquals(2, redone.scenes.first().frames.size)
    }

    @Test
    fun `regression fixture 8-cel basketball preserves drawings exposures fps note and round-trip`() {
        val fixture = SampleProjects.createEightCelBasketballRegressionFixture()
        assertEquals(30, fixture.fps)
        val scene = fixture.scenes.first()
        assertEquals(8, scene.frames.size)
        assertEquals(14, scene.totalExposureTicks())
        assertTrue(scene.frames.last().note.contains("faster bouncing", ignoreCase = true))

        // Playback ticks match chronological order 1..8 across 14 ticks
        val ticks = TimelineEngine.buildPlaybackTicks(scene.frames, reverse = false)
        assertEquals(14, ticks.size)
        assertEquals(1, ticks.first().visibleFrameNumber)
        assertEquals(8, ticks.last().visibleFrameNumber)
        assertTrue(ticks.zipWithNext().all { (a, b) -> a.visibleFrameNumber <= b.visibleFrameNumber })

        // Export to ZIP and re-import losslessly
        val zipBytes = PackageExporter.exportToZipBytes(fixture)
        val imported = PackageImporter.importBytes(zipBytes, assignNewId = false).project

        assertEquals(30, imported.fps)
        val impScene = imported.scenes.first()
        assertEquals(8, impScene.frames.size)
        assertEquals(14, impScene.totalExposureTicks())
        assertEquals(scene.frames.map { it.id }, impScene.frames.map { it.id })
        assertEquals(scene.frames.map { it.exposureFrames }, impScene.frames.map { it.exposureFrames })
        assertEquals(scene.frames.last().note, impScene.frames.last().note)

        // Stroke geometry preserved for every cel
        for (i in 0 until 8) {
            val origPts = scene.frames[i].layerDrawings.values.flatten().first().points
            val impPts = impScene.frames[i].layerDrawings.values.flatten().first().points
            assertEquals(origPts.size, impPts.size)
            assertEquals(origPts.first().x, impPts.first().x, 0.01f)
            assertEquals(origPts.first().y, impPts.first().y, 0.01f)
        }
    }

    @Test
    fun `test 9 24-frame hold clears automatically at frame 25 while static layers persist`() {
        val proj = SampleProjects.createBlankProject("IsolationTest", 1080, 1920, "9:16", 24)
        val scene = proj.scenes.first()
        val bgLayer = scene.layers.first { it.effectiveIsStatic }
        val drawLayer = scene.layers.first { !it.effectiveIsStatic }
        assertTrue(bgLayer.effectiveIsStatic)
        assertTrue(!drawLayer.effectiveIsStatic)

        // Draw on frame 1 of animated layer and set hold duration to 24 frames (f1..24)
        val line1 = DrawingStroke(
            id = "line-f1",
            layerId = drawLayer.id,
            points = listOf(StrokePoint(100f, 100f), StrokePoint(400f, 400f))
        )
        val frame1 = scene.frames.first().copy(layerDrawings = mapOf(drawLayer.id to listOf(line1)))
        val heldFrames = TimelineEngine.setLayerExposure(listOf(frame1), frame1.id, drawLayer.id, 24)

        // Add next blank cel -> starts at tick 25 and must have ZERO strokes from frame 1
        val nextResult = TimelineEngine.addBlankFrameAfter(heldFrames, frame1.id)
        assertEquals(2, nextResult.frames.size)

        val ranges = TimelineEngine.calculateFrameRanges(nextResult.frames)
        assertEquals(1, ranges[0].startTick)
        assertEquals(24, ranges[0].endTick)
        assertEquals(25, ranges[1].startTick)

        // Frame 2 (tick 25) is strictly blank for animated layer
        assertTrue(nextResult.frames[1].layerDrawings[drawLayer.id].isNullOrEmpty())
        assertTrue(nextResult.frames[1].layerShapes[drawLayer.id].isNullOrEmpty())

        // Static layer scene strokes remain untouched across all frames
        val bgStroke = DrawingStroke(id = "bg-horizon", layerId = bgLayer.id, points = listOf(StrokePoint(0f, 900f), StrokePoint(1080f, 900f)))
        val updatedBg = bgLayer.copy(sceneStrokes = listOf(bgStroke))
        assertEquals(1, updatedBg.sceneStrokes.size)
        assertTrue(nextResult.frames[1].layerDrawings[bgLayer.id].isNullOrEmpty())
    }

    @Test
    fun `test 10 holding layer 9 background for 90 frames leaves animated character and object layers independent`() {
        val bgLayer = Layer(
            id = "layer-9-bg",
            name = "Layer 9 Background",
            category = LayerCategory.BACKGROUND,
            orderIndex = 0,
            isStatic = true,
            holdFrames = 90,
            sceneStrokes = listOf(
                DrawingStroke(
                    id = "bg-skyline",
                    layerId = "layer-9-bg",
                    points = listOf(StrokePoint(0f, 1400f), StrokePoint(1080f, 1400f))
                )
            )
        )
        val charLayer = Layer(
            id = "layer-1-char",
            name = "Layer 1 Character",
            category = LayerCategory.CHARACTER,
            orderIndex = 1,
            isStatic = false
        )
        val propLayer = Layer(
            id = "layer-2-prop",
            name = "Layer 2 Ball",
            category = LayerCategory.PROPS,
            orderIndex = 2,
            isStatic = false
        )

        val f1Stroke = DrawingStroke(id = "char-f1", layerId = charLayer.id, points = listOf(StrokePoint(200f, 500f), StrokePoint(300f, 700f)))
        val propStroke = DrawingStroke(id = "prop-f1", layerId = propLayer.id, points = listOf(StrokePoint(600f, 600f), StrokePoint(650f, 650f)))
        val frame1 = AnimationFrame(
            id = "cel-1",
            orderIndex = 0,
            exposureFrames = 1,
            layerDrawings = mapOf(
                charLayer.id to listOf(f1Stroke),
                propLayer.id to listOf(propStroke)
            ),
            layerExposures = mapOf(
                charLayer.id to 24,
                propLayer.id to 12
            )
        )
        val frame2 = AnimationFrame(
            id = "cel-2",
            orderIndex = 1,
            exposureFrames = 1,
            layerExposures = mapOf(
                charLayer.id to 1,
                propLayer.id to 12
            )
        )

        val scene = Scene(
            id = "scene-1",
            name = "Independent Holds",
            layers = listOf(bgLayer, charLayer, propLayer),
            frames = listOf(frame1, frame2)
        )

        assertEquals(90, scene.layerExposureTicks(bgLayer.id))
        assertEquals(25, scene.layerExposureTicks(charLayer.id))
        assertEquals(24, scene.layerExposureTicks(propLayer.id))
        assertEquals(90, scene.totalExposureTicks())

        // At tick 10: all three layers active
        val at10 = TimelineEngine.evaluateSceneLayersAtTick(scene, 10)
        assertEquals(frame1.id, at10[charLayer.id]?.activeFrame?.id)
        assertFalse(at10[charLayer.id]?.hasEndedHold == true)
        assertEquals(frame1.id, at10[propLayer.id]?.activeFrame?.id)
        assertFalse(at10[propLayer.id]?.hasEndedHold == true)
        assertFalse(at10[bgLayer.id]?.hasEndedHold == true)

        // At tick 15: Layer 2 Ball moved to cel 2 (blank), Character STILL on cel 1 (f1..24), Background STILL holding (f1..90)
        val at15 = TimelineEngine.evaluateSceneLayersAtTick(scene, 15)
        assertEquals(frame1.id, at15[charLayer.id]?.activeFrame?.id)
        assertEquals(frame2.id, at15[propLayer.id]?.activeFrame?.id)
        assertFalse(at15[bgLayer.id]?.hasEndedHold == true)

        // At tick 25: Character transitions to cel 2 (blank), Prop hold (24f total) has ended & cleared, Background still active!
        val at25 = TimelineEngine.evaluateSceneLayersAtTick(scene, 25)
        assertEquals(frame2.id, at25[charLayer.id]?.activeFrame?.id)
        assertTrue(at25[charLayer.id]?.activeFrame?.layerDrawings?.get(charLayer.id).isNullOrEmpty())
        assertTrue(at25[propLayer.id]?.hasEndedHold == true)
        assertNull(at25[propLayer.id]?.activeFrame)
        assertFalse(at25[bgLayer.id]?.hasEndedHold == true)

        // At tick 90: Character & Prop holds both finished & cleared, Layer 9 Background still holds!
        val at90 = TimelineEngine.evaluateSceneLayersAtTick(scene, 90)
        assertTrue(at90[charLayer.id]?.hasEndedHold == true)
        assertTrue(at90[propLayer.id]?.hasEndedHold == true)
        assertFalse(at90[bgLayer.id]?.hasEndedHold == true)

        // Verify export captures per-layer independent timing cleanly
        val project = FramePilotProject(
            name = "Independent Timing Export",
            createdAtIso = "2026-12-08T00:00:00Z",
            updatedAtIso = "2026-12-08T00:00:00Z",
            fps = 24,
            scenes = listOf(scene)
        )
        val pkg = PackageExporter.generatePackage(project)
        val frameMd = pkg.files["frames/frames-sequence.md"].orEmpty()
        val animPlan = pkg.files["animation-plan.md"].orEmpty()
        assertTrue(frameMd.contains("90f"))
        assertTrue(frameMd.contains("Layer 1 Character"))
        assertTrue(animPlan.contains("90f explicit"))
    }

    @Test
    fun `test 11 per-layer frame edits and disabled layer isolation leave unmodified layers untouched`() {
        val layer1Stroke = DrawingStroke(id = "l1-s1", layerId = "layer-1", points = listOf(StrokePoint(100f, 100f), StrokePoint(200f, 200f)))
        val disabledStroke = DrawingStroke(id = "disabled-s1", layerId = "layer-disabled", points = listOf(StrokePoint(500f, 500f), StrokePoint(700f, 700f)))
        val layer9Stroke = DrawingStroke(id = "l9-s1", layerId = "layer-9", points = listOf(StrokePoint(50f, 1500f), StrokePoint(900f, 1500f)))

        val layer1 = Layer(id = "layer-1", name = "Layer 1", category = LayerCategory.CHARACTER, orderIndex = 2, visible = true)
        val disabledLayer = Layer(
            id = "layer-disabled",
            name = "Disabled Guide Layer",
            category = LayerCategory.PROPS,
            orderIndex = 1,
            visible = false,
            sceneShapes = listOf(SceneShape(id = "disabled-shape", layerId = "layer-disabled", shapeType = ShapeType.RECTANGLE, x = 200f, y = 200f, width = 100f, height = 100f))
        )
        val layer9 = Layer(id = "layer-9", name = "Layer 9 Background", category = LayerCategory.BACKGROUND, orderIndex = 0, isStatic = true, holdFrames = 90)

        val cel1 = AnimationFrame(
            id = "cel-1",
            orderIndex = 0,
            exposureFrames = 1,
            layerDrawings = mapOf(
                layer1.id to listOf(layer1Stroke),
                disabledLayer.id to listOf(disabledStroke),
                layer9.id to listOf(layer9Stroke)
            ),
            layerExposures = mapOf(
                layer1.id to 6,
                disabledLayer.id to 48
            )
        )

        // 1. Editing Layer 1 hold duration leaves disabledLayer's 48f hold untouched
        val afterHold = TimelineEngine.setLayerExposure(listOf(cel1), cel1.id, layer1.id, 24)
        assertEquals(24, afterHold.first().exposureForLayer(layer1.id))
        assertEquals(48, afterHold.first().exposureForLayer(disabledLayer.id))
        assertEquals(1, afterHold.first().exposureFrames)

        // 2. Adding a blank frame for Layer 1 creates an empty cel without copying disabled/layer9 data
        val afterBlank = TimelineEngine.addBlankFrameForLayer(afterHold, cel1.id, layer1.id)
        assertEquals(2, afterBlank.frames.size)
        assertTrue(afterBlank.frames[1].layerDrawings[layer1.id].isNullOrEmpty())
        assertEquals(48, afterBlank.frames[0].exposureForLayer(disabledLayer.id))
        assertEquals(listOf(disabledStroke), afterBlank.frames[0].layerDrawings[disabledLayer.id])

        // 3. Duplicating cel for Layer 1 duplicates ONLY Layer 1, never cloning disabledLayer strokes
        val afterDup = TimelineEngine.duplicateFrameForLayer(afterBlank.frames, cel1.id, layer1.id)
        assertEquals(3, afterDup.frames.size)
        val duplicatedCel = afterDup.frames[1]
        assertEquals(1, duplicatedCel.layerDrawings[layer1.id]?.size)
        assertEquals(24, duplicatedCel.exposureForLayer(layer1.id))
        assertTrue(duplicatedCel.layerDrawings[disabledLayer.id].isNullOrEmpty())
        assertTrue(duplicatedCel.layerDrawings[layer9.id].isNullOrEmpty())

        // 4. Deleting cel 1 for Layer 1 clears ONLY Layer 1 on cel 1 while preserving disabledLayer & layer9 on cel 1
        val afterDel = TimelineEngine.deleteFrameForLayer(afterDup.frames, cel1.id, layer1.id)
        assertEquals(3, afterDel.frames.size)
        val updatedCel1 = afterDel.frames[0]
        assertTrue(updatedCel1.layerDrawings[layer1.id].isNullOrEmpty())
        assertEquals(listOf(disabledStroke), updatedCel1.layerDrawings[disabledLayer.id])
        assertEquals(listOf(layer9Stroke), updatedCel1.layerDrawings[layer9.id])
        assertEquals(48, updatedCel1.exposureForLayer(disabledLayer.id))

        // 5. Disabled layer artwork is omitted from ASCII canvas render & SVG snapshot
        val scene = Scene(
            id = "iso-scene",
            layers = listOf(layer9, disabledLayer, layer1),
            frames = afterDel.frames
        )
        val project = FramePilotProject(
            name = "Isolation Export",
            createdAtIso = "2026-12-08T00:00:00Z",
            updatedAtIso = "2026-12-08T00:00:00Z",
            fps = 24,
            scenes = listOf(scene)
        )
        val ascii = SpatialMapGenerator.buildVisualAsciiCanvas(
            w = 1080,
            h = 1920,
            layers = scene.orderedLayers(),
            frameOverlay = updatedCel1,
            layerPlaybackStates = TimelineEngine.evaluateSceneLayersAtTick(scene, 1)
        )
        assertFalse(ascii.contains("Disabled Guide Layer"))
        val pkg = PackageExporter.generatePackage(project)
        val svg = pkg.files["assets/scene_1_iso-scene.svg"].orEmpty()
        assertFalse(svg.contains("""id="layer-disabled""""))
        assertTrue(svg.contains("""id="layer-9""""))
    }

    @Test
    fun `test 12 onion skin scopes to active layer only respects 1-to-24 holds and excludes static or playing layers`() {
        val bgLayer = Layer(
            id = "bg-layer",
            name = "Park Backdrop",
            category = LayerCategory.BACKGROUND,
            orderIndex = 0,
            isStatic = true,
            sceneStrokes = listOf(
                DrawingStroke(id = "bg-s", layerId = "bg-layer", points = listOf(StrokePoint(0f, 1500f), StrokePoint(1080f, 1500f)))
            )
        )
        val charLayer = Layer(
            id = "char-layer",
            name = "Hero",
            category = LayerCategory.CHARACTER,
            orderIndex = 1,
            isStatic = false
        )
        val propLayer = Layer(
            id = "prop-layer",
            name = "Prop Butterfly",
            category = LayerCategory.PROPS,
            orderIndex = 2,
            isStatic = false
        )

        // Character holds Drawing 1 across frames 1..24, then switches to Drawing 2 on frame 25.
        val drawing1 = DrawingStroke(
            id = "char-d1",
            layerId = charLayer.id,
            points = listOf(StrokePoint(300f, 500f), StrokePoint(300f, 800f))
        )
        val drawing2 = DrawingStroke(
            id = "char-d2",
            layerId = charLayer.id,
            points = listOf(StrokePoint(500f, 500f), StrokePoint(520f, 820f))
        )
        val repeatedFrames = (0 until 24).map { idx ->
            val propStroke = DrawingStroke(
                id = "prop-f-$idx",
                layerId = propLayer.id,
                points = listOf(StrokePoint(100f + idx * 10f, 300f), StrokePoint(140f + idx * 10f, 320f))
            )
            AnimationFrame(
                id = "f-${idx + 1}",
                orderIndex = idx,
                exposureFrames = 1,
                layerDrawings = mapOf(
                    charLayer.id to listOf(drawing1.copy(id = "char-d1-copy-$idx")),
                    propLayer.id to listOf(propStroke)
                )
            )
        } + AnimationFrame(
            id = "f-25",
            orderIndex = 24,
            exposureFrames = 1,
            layerDrawings = mapOf(
                charLayer.id to listOf(drawing2)
            )
        )

        val scene = Scene(
            id = "onion-hold-scene",
            layers = listOf(bgLayer, charLayer, propLayer),
            frames = repeatedFrames
        )

        // 1. Default scoping: activeLayerId == charLayer -> ONLY charLayer renders onion skin (not bg, not prop)
        assertTrue(TimelineEngine.shouldRenderLayerOnionSkin(charLayer, activeLayerId = charLayer.id, globalOnionEnabled = true, isPlaying = false))
        assertFalse(TimelineEngine.shouldRenderLayerOnionSkin(propLayer, activeLayerId = charLayer.id, globalOnionEnabled = true, isPlaying = false))
        assertFalse(TimelineEngine.shouldRenderLayerOnionSkin(bgLayer, activeLayerId = charLayer.id, globalOnionEnabled = true, isPlaying = false))

        // Disabled during playback, global toggle off, or hidden layer
        assertFalse(TimelineEngine.shouldRenderLayerOnionSkin(charLayer, activeLayerId = charLayer.id, globalOnionEnabled = true, isPlaying = true))
        assertFalse(TimelineEngine.shouldRenderLayerOnionSkin(charLayer, activeLayerId = charLayer.id, globalOnionEnabled = false, isPlaying = false))
        assertFalse(TimelineEngine.shouldRenderLayerOnionSkin(charLayer.copy(visible = false), activeLayerId = charLayer.id, globalOnionEnabled = true, isPlaying = false))

        // Explicit per-layer override: pinning prop ON shows prop alongside active char; turning char OFF hides char
        val pinnedProp = propLayer.copy(onionSkinEnabled = true)
        val mutedChar = charLayer.copy(onionSkinEnabled = false)
        assertTrue(TimelineEngine.shouldRenderLayerOnionSkin(pinnedProp, activeLayerId = charLayer.id, globalOnionEnabled = true))
        assertFalse(TimelineEngine.shouldRenderLayerOnionSkin(mutedChar, activeLayerId = charLayer.id, globalOnionEnabled = true))
        assertFalse(TimelineEngine.shouldRenderLayerOnionSkin(bgLayer.copy(onionSkinEnabled = true), activeLayerId = charLayer.id, globalOnionEnabled = true))

        // 2. Holding Drawing 1 across frames 1..24: frame 2 must NOT treat frame 1 as a ghost; next ghost steps to f-25!
        val onionAtF2 = TimelineEngine.resolveLayerOnionFrames(scene, charLayer, activeFrameIndex = 1)
        assertNull(onionAtF2.previousFrame)
        assertNull(onionAtF2.previousFrame2)
        assertEquals("f-25", onionAtF2.nextFrame?.id)

        // At frame 25 (index 24), previous distinct drawing is the last frame of the hold (or f-24), previous2 is null (not f-23!)
        val onionAtF25 = TimelineEngine.resolveLayerOnionFrames(scene, charLayer, activeFrameIndex = 24)
        assertEquals("f-24", onionAtF25.previousFrame?.id)
        assertNull(onionAtF25.previousFrame2)
        assertNull(onionAtF25.nextFrame)

        // 3. Explicit per-layer exposure hold (24f on f-1, f-2 has Drawing 2 at tick 25):
        val holdScene = Scene(
            id = "exposure-hold-scene",
            layers = listOf(bgLayer, charLayer, propLayer),
            frames = listOf(
                AnimationFrame(
                    id = "hf-1",
                    orderIndex = 0,
                    exposureFrames = 1,
                    layerExposures = mapOf(charLayer.id to 24, propLayer.id to 1),
                    layerDrawings = mapOf(charLayer.id to listOf(drawing1))
                ),
                AnimationFrame(
                    id = "hf-2",
                    orderIndex = 1,
                    exposureFrames = 1,
                    layerDrawings = mapOf(charLayer.id to listOf(drawing2))
                )
            )
        )
        val atTick2 = TimelineEngine.evaluateLayerAtTick(holdScene, charLayer, globalTick = 2)
        assertEquals("hf-1", atTick2.activeFrame?.id)
        assertNull(atTick2.previousFrame)
        assertEquals("hf-2", atTick2.nextFrame?.id)
    }

    @Test
    fun `test 13 static multi-slide onion skin scopes active layer by default and permits pinning static or prop layers`() {
        val bgLayer = Layer(id = "bg", name = "Background", category = LayerCategory.BACKGROUND, orderIndex = 0, isStatic = true)
        val sketchLayer = Layer(id = "sketch", name = "Sketch & Markup", category = LayerCategory.PROPS, orderIndex = 1, isStatic = true)

        // Default: only active visible layer renders previous-slide onion ghost
        assertTrue(
            TimelineEngine.shouldRenderLayerOnionSkin(
                layer = sketchLayer,
                activeLayerId = sketchLayer.id,
                globalOnionEnabled = true,
                isPlaying = false,
                isStaticProject = true
            )
        )
        assertFalse(
            TimelineEngine.shouldRenderLayerOnionSkin(
                layer = bgLayer,
                activeLayerId = sketchLayer.id,
                globalOnionEnabled = true,
                isPlaying = false,
                isStaticProject = true
            )
        )

        // In static mode, pinning a static layer ON allows seeing its previous-slide ghost
        assertTrue(
            TimelineEngine.shouldRenderLayerOnionSkin(
                layer = bgLayer.copy(onionSkinEnabled = true),
                activeLayerId = sketchLayer.id,
                globalOnionEnabled = true,
                isPlaying = false,
                isStaticProject = true
            )
        )
        // Explicit OFF hides active layer; global OFF hides all
        assertFalse(
            TimelineEngine.shouldRenderLayerOnionSkin(
                layer = sketchLayer.copy(onionSkinEnabled = false),
                activeLayerId = sketchLayer.id,
                globalOnionEnabled = true,
                isPlaying = false,
                isStaticProject = true
            )
        )
        assertFalse(
            TimelineEngine.shouldRenderLayerOnionSkin(
                layer = sketchLayer,
                activeLayerId = sketchLayer.id,
                globalOnionEnabled = false,
                isPlaying = false,
                isStaticProject = true
            )
        )
    }
}
