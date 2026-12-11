package com.example.engine

import com.example.domain.model.AnimationFrame
import com.example.domain.model.Layer
import com.example.domain.model.Scene
import java.util.UUID
import kotlin.math.roundToInt

data class TimelineFrameResult(
    val frames: List<AnimationFrame>,
    val selectedFrameId: String
)

data class PlaybackTick(
    val frame: AnimationFrame,
    val visibleFrameNumber: Int,
    val exposureSubIndex: Int,
    val exposureTotal: Int,
    val globalTickIndex: Int
)

data class LayerPlaybackState(
    val layerId: String,
    val visible: Boolean,
    val isStatic: Boolean,
    val currentTick: Int,
    val holdDurationFrames: Int,
    val totalLayerTicks: Int,
    val activeFrame: AnimationFrame?,
    val previousFrame: AnimationFrame?,
    val previousFrame2: AnimationFrame?,
    val nextFrame: AnimationFrame?,
    val activeCelNumber: Int,
    val totalLayerCels: Int,
    val hasEndedHold: Boolean
)

data class LayerOnionFrames(
    val previousFrame: AnimationFrame?,
    val previousFrame2: AnimationFrame?,
    val nextFrame: AnimationFrame?
)

object TimelineEngine {

    /**
     * Always normalizes orderIndex to strict 0..N-1 chronological sequence.
     * Visible frame number is ALWAYS (index + 1), never derived from internal UUIDs.
     */
    fun normalizeOrder(frames: List<AnimationFrame>): List<AnimationFrame> {
        return frames
            .sortedBy { it.orderIndex }
            .mapIndexed { index, frame -> frame.copy(orderIndex = index) }
    }

    fun visibleFrameNumber(frames: List<AnimationFrame>, frameId: String): Int {
        val ordered = normalizeOrder(frames)
        val idx = ordered.indexOfFirst { it.id == frameId }
        return if (idx >= 0) idx + 1 else 1
    }

    fun addBlankFrameAfter(
        frames: List<AnimationFrame>,
        afterFrameId: String?
    ): TimelineFrameResult {
        val ordered = normalizeOrder(frames).toMutableList()
        val insertIndex = if (afterFrameId == null) {
            ordered.size
        } else {
            val found = ordered.indexOfFirst { it.id == afterFrameId }
            if (found >= 0) found + 1 else ordered.size
        }
        val newFrame = AnimationFrame(
            id = UUID.randomUUID().toString(),
            orderIndex = insertIndex,
            exposureFrames = 1,
            note = ""
        )
        ordered.add(insertIndex, newFrame)
        val normalized = ordered.mapIndexed { idx, f -> f.copy(orderIndex = idx) }
        return TimelineFrameResult(normalized, newFrame.id)
    }

    /**
     * Inserts a blank cel scoped to [layerId], initializing [layerId]'s exposure to 1
     * without copying or altering any other layer's drawings, shapes, poses, or holds.
     */
    fun addBlankFrameForLayer(
        frames: List<AnimationFrame>,
        afterFrameId: String?,
        layerId: String
    ): TimelineFrameResult {
        val ordered = normalizeOrder(frames).toMutableList()
        val insertIndex = if (afterFrameId == null) {
            ordered.size
        } else {
            val found = ordered.indexOfFirst { it.id == afterFrameId }
            if (found >= 0) found + 1 else ordered.size
        }
        val newFrame = AnimationFrame(
            id = UUID.randomUUID().toString(),
            orderIndex = insertIndex,
            exposureFrames = 1,
            note = "",
            layerExposures = if (layerId.isNotBlank()) mapOf(layerId to 1) else emptyMap()
        )
        ordered.add(insertIndex, newFrame)
        val normalized = ordered.mapIndexed { idx, f -> f.copy(orderIndex = idx) }
        return TimelineFrameResult(normalized, newFrame.id)
    }

    fun duplicateFrameAfter(
        frames: List<AnimationFrame>,
        sourceFrameId: String
    ): TimelineFrameResult {
        val ordered = normalizeOrder(frames).toMutableList()
        val sourceIdx = ordered.indexOfFirst { it.id == sourceFrameId }
        if (sourceIdx < 0) {
            return addBlankFrameAfter(ordered, ordered.lastOrNull()?.id)
        }
        val source = ordered[sourceIdx]
        val duplicatedDrawings = source.layerDrawings.mapValues { (_, strokes) ->
            strokes.map { stroke -> stroke.copy(id = UUID.randomUUID().toString()) }
        }
        val duplicatedShapes = source.layerShapes.mapValues { (_, shapes) ->
            shapes.map { shape -> shape.copy(id = UUID.randomUUID().toString()) }
        }
        val duplicatedPoses = source.layerPoses.mapValues { (_, pose) ->
            pose.copy(id = UUID.randomUUID().toString())
        }
        val copyFrame = AnimationFrame(
            id = UUID.randomUUID().toString(),
            orderIndex = sourceIdx + 1,
            exposureFrames = source.exposureFrames,
            note = source.note,
            layerDrawings = duplicatedDrawings,
            layerShapes = duplicatedShapes,
            layerPoses = duplicatedPoses,
            layerExposures = source.layerExposures
        )
        ordered.add(sourceIdx + 1, copyFrame)
        val normalized = ordered.mapIndexed { idx, f -> f.copy(orderIndex = idx) }
        return TimelineFrameResult(normalized, copyFrame.id)
    }

    /**
     * Duplicates ONLY [layerId]'s artwork, pose, and hold exposure onto a new cel,
     * leaving all other layers (including disabled/hidden layers) untouched.
     */
    fun duplicateFrameForLayer(
        frames: List<AnimationFrame>,
        sourceFrameId: String,
        layerId: String
    ): TimelineFrameResult {
        if (layerId.isBlank()) return duplicateFrameAfter(frames, sourceFrameId)
        val ordered = normalizeOrder(frames).toMutableList()
        val sourceIdx = ordered.indexOfFirst { it.id == sourceFrameId }
        if (sourceIdx < 0) {
            return addBlankFrameForLayer(ordered, ordered.lastOrNull()?.id, layerId)
        }
        val source = ordered[sourceIdx]
        val layerDrawings = source.layerDrawings[layerId]?.let { strokes ->
            mapOf(layerId to strokes.map { it.copy(id = UUID.randomUUID().toString()) })
        }.orEmpty()
        val layerShapes = source.layerShapes[layerId]?.let { shapes ->
            mapOf(layerId to shapes.map { it.copy(id = UUID.randomUUID().toString()) })
        }.orEmpty()
        val layerPoses = source.layerPoses[layerId]?.let { pose ->
            mapOf(layerId to pose.copy(id = UUID.randomUUID().toString()))
        }.orEmpty()
        val layerExposure = source.exposureForLayer(layerId)
        val copyFrame = AnimationFrame(
            id = UUID.randomUUID().toString(),
            orderIndex = sourceIdx + 1,
            exposureFrames = 1,
            note = source.note,
            layerDrawings = layerDrawings,
            layerShapes = layerShapes,
            layerPoses = layerPoses,
            layerExposures = mapOf(layerId to layerExposure)
        )
        ordered.add(sourceIdx + 1, copyFrame)
        val normalized = ordered.mapIndexed { idx, f -> f.copy(orderIndex = idx) }
        return TimelineFrameResult(normalized, copyFrame.id)
    }

    /**
     * Deletes the target frame (if more than 1 frame exists; if only 1 frame, clears its drawings instead of leaving 0 frames).
     * Selects the next chronological frame, or the previous one if the deleted frame was last.
     */
    fun deleteFrame(
        frames: List<AnimationFrame>,
        frameId: String
    ): TimelineFrameResult {
        val ordered = normalizeOrder(frames).toMutableList()
        if (ordered.isEmpty()) {
            val fresh = AnimationFrame(orderIndex = 0)
            return TimelineFrameResult(listOf(fresh), fresh.id)
        }
        if (ordered.size == 1) {
            val cleared = ordered[0].copy(
                layerDrawings = emptyMap(),
                layerShapes = emptyMap(),
                layerPoses = emptyMap(),
                note = ""
            )
            return TimelineFrameResult(listOf(cleared), cleared.id)
        }
        val idx = ordered.indexOfFirst { it.id == frameId }
        if (idx < 0) {
            return TimelineFrameResult(ordered, ordered.first().id)
        }
        ordered.removeAt(idx)
        val normalized = ordered.mapIndexed { i, f -> f.copy(orderIndex = i) }
        val nextSelectedIdx = idx.coerceAtMost(normalized.lastIndex)
        return TimelineFrameResult(normalized, normalized[nextSelectedIdx].id)
    }

    /**
     * Deletes/clears ONLY [layerId]'s data on [frameId]. If other layers (including disabled layers)
     * have drawings, shapes, poses, or explicit holds on [frameId], the frame shell is preserved
     * so unmodified layers are unaffected.
     */
    fun deleteFrameForLayer(
        frames: List<AnimationFrame>,
        frameId: String,
        layerId: String
    ): TimelineFrameResult {
        if (layerId.isBlank()) return deleteFrame(frames, frameId)
        val ordered = normalizeOrder(frames).toMutableList()
        if (ordered.isEmpty()) {
            val fresh = AnimationFrame(orderIndex = 0)
            return TimelineFrameResult(listOf(fresh), fresh.id)
        }
        val idx = ordered.indexOfFirst { it.id == frameId }
        if (idx < 0) {
            return TimelineFrameResult(ordered, ordered.first().id)
        }
        val target = ordered[idx]
        val otherHasDrawings = target.layerDrawings.any { (id, list) -> id != layerId && list.isNotEmpty() }
        val otherHasShapes = target.layerShapes.any { (id, list) -> id != layerId && list.isNotEmpty() }
        val otherHasPoses = target.layerPoses.any { (id, _) -> id != layerId }
        val otherHasExposures = target.layerExposures.any { (id, _) -> id != layerId }
        val otherLayersUseFrame = otherHasDrawings || otherHasShapes || otherHasPoses || otherHasExposures

        if (ordered.size == 1 || otherLayersUseFrame) {
            val clearedForLayer = target.copy(
                layerDrawings = target.layerDrawings - layerId,
                layerShapes = target.layerShapes - layerId,
                layerPoses = target.layerPoses - layerId,
                layerExposures = target.layerExposures - layerId
            )
            ordered[idx] = clearedForLayer
            return TimelineFrameResult(ordered, clearedForLayer.id)
        }
        return deleteFrame(ordered, frameId)
    }

    fun reorderFrame(
        frames: List<AnimationFrame>,
        fromIndex: Int,
        toIndex: Int
    ): List<AnimationFrame> {
        val ordered = normalizeOrder(frames).toMutableList()
        if (fromIndex !in ordered.indices || toIndex !in ordered.indices || fromIndex == toIndex) {
            return ordered
        }
        val item = ordered.removeAt(fromIndex)
        ordered.add(toIndex, item)
        return ordered.mapIndexed { idx, f -> f.copy(orderIndex = idx) }
    }

    fun setExposure(
        frames: List<AnimationFrame>,
        frameId: String,
        exposureFrames: Int
    ): List<AnimationFrame> {
        val clamped = exposureFrames.coerceIn(1, 300)
        return normalizeOrder(frames).map { frame ->
            if (frame.id == frameId) frame.copy(exposureFrames = clamped) else frame
        }
    }

    /**
     * Scopes hold duration strictly to [layerId] in [AnimationFrame.layerExposures],
     * NEVER mutating shared [AnimationFrame.exposureFrames] or any other layer's hold.
     */
    fun setLayerExposure(
        frames: List<AnimationFrame>,
        frameId: String,
        layerId: String,
        exposureFrames: Int
    ): List<AnimationFrame> {
        val clamped = exposureFrames.coerceIn(1, 300)
        return normalizeOrder(frames).map { frame ->
            if (frame.id == frameId) {
                val updated = frame.layerExposures + (layerId to clamped)
                frame.copy(layerExposures = updated)
            } else frame
        }
    }

    data class FrameTickRange(
        val frameIndex: Int,
        val visibleFrameNumber: Int,
        val startTick: Int,
        val endTick: Int,
        val exposure: Int
    )

    private fun effectiveExposure(frame: AnimationFrame, layerId: String?): Int {
        if (!layerId.isNullOrBlank()) {
            return frame.exposureForLayer(layerId)
        }
        return frame.layerExposures.values.singleOrNull()?.coerceAtLeast(1)
            ?: frame.exposureFrames.coerceAtLeast(1)
    }

    fun calculateFrameRanges(frames: List<AnimationFrame>): List<FrameTickRange> =
        calculateFrameRanges(frames, layerId = null)

    fun calculateFrameRanges(
        frames: List<AnimationFrame>,
        layerId: String?
    ): List<FrameTickRange> {
        val ordered = normalizeOrder(frames)
        val list = mutableListOf<FrameTickRange>()
        var currentTick = 1
        ordered.forEachIndexed { index, frame ->
            val exposure = effectiveExposure(frame, layerId)
            val start = currentTick
            val end = currentTick + exposure - 1
            list.add(
                FrameTickRange(
                    frameIndex = index,
                    visibleFrameNumber = index + 1,
                    startTick = start,
                    endTick = end,
                    exposure = exposure
                )
            )
            currentTick = end + 1
        }
        return list
    }

    fun calculateLayerFrameRanges(
        frames: List<AnimationFrame>,
        layerId: String
    ): List<FrameTickRange> = calculateFrameRanges(frames, layerId = layerId)

    fun calculateLayerFrameRanges(
        scene: Scene,
        layerId: String
    ): List<FrameTickRange> {
        val layer = scene.layers.find { it.id == layerId }
        val ordered = normalizeOrder(scene.frames)
        if (layer?.effectiveIsStatic == true) {
            val sceneTicks = scene.totalExposureTicks().coerceAtLeast(1)
            val explicitHold = scene.layerExposureTicks(layerId)
            val hold = if (explicitHold > 0) explicitHold else sceneTicks
            return listOf(
                FrameTickRange(
                    frameIndex = 0,
                    visibleFrameNumber = 1,
                    startTick = 1,
                    endTick = hold,
                    exposure = hold
                )
            )
        }
        return calculateFrameRanges(ordered, layerId = layerId)
    }

    fun setFrameNote(
        frames: List<AnimationFrame>,
        frameId: String,
        note: String
    ): List<AnimationFrame> {
        return normalizeOrder(frames).map { frame ->
            if (frame.id == frameId) frame.copy(note = note) else frame
        }
    }

    /**
     * Builds the chronological playback tick stream from left to right (or reversed ONLY when reverse == true).
     * Respects exposureFrames without duplicating stored frame data.
     */
    fun buildPlaybackTicks(
        frames: List<AnimationFrame>,
        reverse: Boolean = false
    ): List<PlaybackTick> = buildLayerPlaybackTicks(frames = frames, layerId = null, reverse = reverse)

    fun buildLayerPlaybackTicks(
        frames: List<AnimationFrame>,
        layerId: String?,
        reverse: Boolean = false
    ): List<PlaybackTick> {
        val ordered = normalizeOrder(frames)
        val numbered = ordered.mapIndexed { idx, frame -> (idx + 1) to frame }
        val sequence = if (reverse) numbered.reversed() else numbered
        val ticks = mutableListOf<PlaybackTick>()
        var globalIdx = 0
        for ((visibleNumber, frame) in sequence) {
            val exposure = effectiveExposure(frame, layerId)
            for (sub in 0 until exposure) {
                ticks.add(
                    PlaybackTick(
                        frame = frame,
                        visibleFrameNumber = visibleNumber,
                        exposureSubIndex = sub,
                        exposureTotal = exposure,
                        globalTickIndex = globalIdx++
                    )
                )
            }
        }
        return ticks
    }

    fun frameAtTimeMs(
        scene: Scene,
        fps: Int,
        timeMs: Long,
        reverse: Boolean = false,
        layerId: String? = null
    ): PlaybackTick? {
        val ticks = buildLayerPlaybackTicks(scene.frames, layerId = layerId, reverse = reverse)
        if (ticks.isEmpty()) return null
        val safeFps = fps.coerceAtLeast(1)
        val tickDurationMs = 1000.0 / safeFps.toDouble()
        val tickIndex = ((timeMs.coerceAtLeast(0L)) / tickDurationMs).toInt().coerceIn(0, ticks.lastIndex)
        return ticks[tickIndex]
    }

    fun evaluateLayerAtTick(
        scene: Scene,
        layer: Layer,
        globalTick: Int
    ): LayerPlaybackState {
        val orderedFrames = normalizeOrder(scene.frames)
        val safeTick = globalTick.coerceAtLeast(1)
        val sceneTotalTicks = scene.totalExposureTicks().coerceAtLeast(1)

        if (layer.effectiveIsStatic) {
            val explicitStaticHold = maxOf(
                layer.holdFrames.coerceAtLeast(0),
                orderedFrames.sumOf { it.layerExposures[layer.id] ?: 0 }
            )
            val effectiveHold = if (explicitStaticHold > 0) explicitStaticHold else sceneTotalTicks
            val ended = explicitStaticHold > 0 && safeTick > explicitStaticHold
            val firstFrame = if (ended) null else orderedFrames.firstOrNull()
            return LayerPlaybackState(
                layerId = layer.id,
                visible = layer.visible,
                isStatic = true,
                currentTick = safeTick,
                holdDurationFrames = effectiveHold,
                totalLayerTicks = effectiveHold,
                activeFrame = firstFrame,
                previousFrame = null,
                previousFrame2 = null,
                nextFrame = null,
                activeCelNumber = if (ended || firstFrame == null) 0 else 1,
                totalLayerCels = 1,
                hasEndedHold = ended
            )
        }

        val ranges = calculateLayerFrameRanges(orderedFrames, layer.id)
        val totalLayerTicks = ranges.lastOrNull()?.endTick ?: 0
        val matchedRange = ranges.firstOrNull { safeTick in it.startTick..it.endTick }
        if (matchedRange != null) {
            val idx = matchedRange.frameIndex
            val onion = resolveLayerOnionFrames(scene, layer, idx)
            return LayerPlaybackState(
                layerId = layer.id,
                visible = layer.visible,
                isStatic = false,
                currentTick = safeTick,
                holdDurationFrames = matchedRange.exposure,
                totalLayerTicks = totalLayerTicks,
                activeFrame = orderedFrames.getOrNull(idx),
                previousFrame = onion.previousFrame,
                previousFrame2 = onion.previousFrame2,
                nextFrame = onion.nextFrame,
                activeCelNumber = matchedRange.visibleFrameNumber,
                totalLayerCels = orderedFrames.size,
                hasEndedHold = false
            )
        }

        // globalTick is past totalLayerTicks
        val hasAnotherLongerLayer = scene.layers.any { other ->
            other.id != layer.id && scene.layerExposureTicks(other.id) > totalLayerTicks
        }
        val hasPerLayerHoldOrMultiCel = orderedFrames.size > 1 ||
            orderedFrames.any { it.layerExposures.containsKey(layer.id) } ||
            hasAnotherLongerLayer

        if (hasPerLayerHoldOrMultiCel || orderedFrames.isEmpty()) {
            // Animated layer's hold finished -> clears automatically to blank!
            return LayerPlaybackState(
                layerId = layer.id,
                visible = layer.visible,
                isStatic = false,
                currentTick = safeTick,
                holdDurationFrames = 0,
                totalLayerTicks = totalLayerTicks,
                activeFrame = null,
                previousFrame = null,
                previousFrame2 = null,
                nextFrame = null,
                activeCelNumber = 0,
                totalLayerCels = orderedFrames.size,
                hasEndedHold = true
            )
        }

        // Single shared cel on a motion-track scene with no differential holds: hold during motion scene
        val firstRange = ranges.firstOrNull()
        return LayerPlaybackState(
            layerId = layer.id,
            visible = layer.visible,
            isStatic = false,
            currentTick = safeTick,
            holdDurationFrames = firstRange?.exposure ?: 1,
            totalLayerTicks = totalLayerTicks,
            activeFrame = orderedFrames.firstOrNull(),
            previousFrame = null,
            previousFrame2 = null,
            nextFrame = null,
            activeCelNumber = 1,
            totalLayerCels = orderedFrames.size,
            hasEndedHold = false
        )
    }

    /**
     * Canonical visual signature for [layer] on chronological cel [frameIndex] so repeated/held
     * frames across e.g. frames 1..24 resolve to the actual previous/next distinct drawing on
     * that layer rather than treating a held frame as a self-ghost.
     * Returns null when [layer] has no drawing/shape/pose on [frameIndex].
     */
    fun layerFrameSignature(
        layer: Layer,
        frame: AnimationFrame,
        frameIndex: Int
    ): String? {
        val frameStrokes = frame.layerDrawings[layer.id].orEmpty()
        val frameShapes = frame.layerShapes[layer.id].orEmpty()
        val useSceneBase = frameIndex == 0 && frameStrokes.isEmpty() && frameShapes.isEmpty()
        val baseStrokes = if (useSceneBase) layer.sceneStrokes else frameStrokes
        val baseShapes = if (useSceneBase) layer.sceneShapes else frameShapes

        val framePose = frame.layerPoses[layer.id]
        val poseChanged = framePose != null && framePose != layer.skeletonPose
        val strokes = if (baseStrokes.isNotEmpty()) baseStrokes else if (poseChanged) layer.sceneStrokes else emptyList()
        val shapes = if (baseShapes.isNotEmpty()) baseShapes else if (poseChanged) layer.sceneShapes else emptyList()
        val effectivePose = framePose ?: if (frameIndex == 0 || strokes.isNotEmpty() || shapes.isNotEmpty()) layer.skeletonPose else null

        if (strokes.isEmpty() && shapes.isEmpty() && framePose == null) {
            return null
        }
        return buildString {
            strokes.forEach { st ->
                append("S:")
                append(st.colorHex).append('|')
                append((st.strokeWidth * 100f).roundToInt()).append('|')
                append(st.isFilledLoop).append('|').append(st.fillColorHex).append('|')
                append((st.opacity * 100f).roundToInt()).append(':')
                st.points.forEach { pt ->
                    append((pt.x * 100f).roundToInt()).append(',').append((pt.y * 100f).roundToInt()).append(';')
                }
                append('/')
            }
            shapes.forEach { sh ->
                append("H:")
                append(sh.shapeType).append('|')
                append((sh.x * 100f).roundToInt()).append(',').append((sh.y * 100f).roundToInt()).append(',')
                append((sh.width * 100f).roundToInt()).append(',').append((sh.height * 100f).roundToInt()).append(',')
                append((sh.rotationDeg * 100f).roundToInt()).append('|')
                append(sh.strokeColorHex).append('|').append(sh.filled).append('|').append(sh.fillColorHex).append('/')
            }
            effectivePose?.let { pose ->
                append("P:")
                pose.joints.entries.sortedBy { it.key }.forEach { (k, pt) ->
                    append(k).append('=')
                    append((pt.x * 100f).roundToInt()).append(',').append((pt.y * 100f).roundToInt()).append(';')
                }
            }
        }
    }

    /**
     * Resolves previous/previous2/next onion-skin frames strictly for [layer], stepping past
     * blank gaps or consecutive identical held frames on [layer].
     */
    fun resolveLayerOnionFrames(
        scene: Scene,
        layer: Layer,
        activeFrameIndex: Int
    ): LayerOnionFrames {
        if (layer.effectiveIsStatic) {
            return LayerOnionFrames(previousFrame = null, previousFrame2 = null, nextFrame = null)
        }
        val orderedFrames = normalizeOrder(scene.frames)
        if (orderedFrames.isEmpty() || activeFrameIndex !in orderedFrames.indices) {
            return LayerOnionFrames(previousFrame = null, previousFrame2 = null, nextFrame = null)
        }
        val activeSig = layerFrameSignature(layer, orderedFrames[activeFrameIndex], activeFrameIndex)

        var prevIdx1: Int? = null
        var prevSig1: String? = null
        for (i in (activeFrameIndex - 1) downTo 0) {
            val sig = layerFrameSignature(layer, orderedFrames[i], i)
            if (sig != null && sig != activeSig) {
                prevIdx1 = i
                prevSig1 = sig
                break
            }
        }

        var prevIdx2: Int? = null
        if (prevIdx1 != null) {
            for (i in (prevIdx1 - 1) downTo 0) {
                val sig = layerFrameSignature(layer, orderedFrames[i], i)
                if (sig != null && sig != activeSig && sig != prevSig1) {
                    prevIdx2 = i
                    break
                }
            }
        }

        var nextIdx: Int? = null
        for (i in (activeFrameIndex + 1)..orderedFrames.lastIndex) {
            val sig = layerFrameSignature(layer, orderedFrames[i], i)
            if (sig != null && sig != activeSig) {
                nextIdx = i
                break
            }
        }

        return LayerOnionFrames(
            previousFrame = prevIdx1?.let { orderedFrames[it] },
            previousFrame2 = prevIdx2?.let { orderedFrames[it] },
            nextFrame = nextIdx?.let { orderedFrames[it] }
        )
    }

    /**
     * Determines whether onion-skin ghosts should composite inside [layer]'s slot.
     * Strictly a paused viewport overlay: disabled during playback, on hidden/ended layers,
     * on static layers, and scoped to [activeLayerId] by default unless overridden per layer.
     */
    fun shouldRenderLayerOnionSkin(
        layer: Layer,
        activeLayerId: String?,
        globalOnionEnabled: Boolean,
        isPlaying: Boolean = false,
        layerEval: LayerPlaybackState? = null,
        isStaticProject: Boolean = false
    ): Boolean {
        if (!globalOnionEnabled || isPlaying) return false
        if (!layer.visible || layerEval?.visible == false || layerEval?.hasEndedHold == true) return false
        return if (isStaticProject) {
            layer.effectiveOnionSkinEnabledForStatic(activeLayerId)
        } else {
            layer.effectiveOnionSkinEnabled(activeLayerId)
        }
    }

    fun evaluateSceneLayersAtTick(
        scene: Scene,
        globalTick: Int
    ): Map<String, LayerPlaybackState> {
        return scene.orderedLayers().associate { layer ->
            layer.id to evaluateLayerAtTick(scene, layer, globalTick)
        }
    }

    fun evaluateSceneLayersAtTimeMs(
        scene: Scene,
        fps: Int,
        timeMs: Long,
        reverse: Boolean = false
    ): Pair<Int, Map<String, LayerPlaybackState>> {
        val safeFps = fps.coerceAtLeast(1)
        val totalTicks = scene.totalExposureTicks().coerceAtLeast(1)
        val tickDurationMs = 1000.0 / safeFps.toDouble()
        val rawZeroBased = ((timeMs.coerceAtLeast(0L)) / tickDurationMs).toInt()
        val zeroBased = if (reverse) {
            (totalTicks - 1 - rawZeroBased.coerceIn(0, totalTicks - 1))
        } else {
            rawZeroBased
        }
        val tick = (zeroBased + 1).coerceIn(1, totalTicks)
        return tick to evaluateSceneLayersAtTick(scene, tick)
    }
}

