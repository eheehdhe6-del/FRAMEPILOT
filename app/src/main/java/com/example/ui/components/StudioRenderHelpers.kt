package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import com.example.domain.model.AnimationFrame
import com.example.domain.model.BackgroundSpec
import com.example.domain.model.BackgroundType
import com.example.domain.model.DrawingStroke
import com.example.domain.model.DrawingTool
import com.example.domain.model.FramePilotProject
import com.example.domain.model.Layer
import com.example.domain.model.MotionActionType
import com.example.domain.model.Scene
import com.example.domain.model.SceneShape
import com.example.domain.model.SceneText
import com.example.domain.model.ShapeType
import com.example.domain.model.SkeletonPose
import com.example.domain.model.TextAnimationStyle
import com.example.engine.EvaluatedMotion
import com.example.engine.LayerPlaybackState
import com.example.engine.MotionEvaluator
import com.example.engine.RigEngine
import com.example.engine.SpatialMapGenerator
import com.example.engine.TimelineEngine
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

fun parseHexColor(hex: String?, fallback: Color = Color(0xFF22242C)): Color {
    if (hex.isNullOrBlank()) return fallback
    return runCatching {
        val clean = hex.trim().removePrefix("#")
        val value = when (clean.length) {
            6 -> 0xFF000000L or clean.toLong(16)
            8 -> clean.toLong(16)
            else -> return fallback
        }
        Color(value)
    }.getOrDefault(fallback)
}

fun colorToHex(color: Color): String {
    val r = (color.red * 255f).toInt().coerceIn(0, 255)
    val g = (color.green * 255f).toInt().coerceIn(0, 255)
    val b = (color.blue * 255f).toInt().coerceIn(0, 255)
    return String.format("#%02X%02X%02X", r, g, b)
}

@Composable
fun rememberSceneBackgroundBitmap(
    imageUri: String?,
    maxDim: Int = 2048
): ImageBitmap? {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = imageUri, key2 = maxDim) {
        if (imageUri.isNullOrBlank()) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            runCatching {
                val parsedUri = Uri.parse(imageUri)
                fun openStream(): InputStream? {
                    return if (parsedUri.scheme == "file" || parsedUri.scheme.isNullOrBlank()) {
                        val path = parsedUri.path ?: imageUri
                        val f = File(path)
                        if (f.exists()) f.inputStream() else null
                    } else {
                        context.contentResolver.openInputStream(parsedUri)
                    }
                }

                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                openStream()?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
                val srcW = boundsOpts.outWidth
                val srcH = boundsOpts.outHeight
                if (srcW <= 0 || srcH <= 0) return@runCatching null

                var sampleSize = 1
                while (kotlin.math.max(srcW / sampleSize, srcH / sampleSize) > maxDim) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val decoded = openStream()?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
                    ?: return@runCatching null

                val rotationDeg = openStream()?.use { input ->
                    runCatching {
                        val exif = ExifInterface(input)
                        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                            else -> 0f
                        }
                    }.getOrDefault(0f)
                } ?: 0f

                val finalBitmap = if (rotationDeg != 0f) {
                    val matrix = Matrix().apply { postRotate(rotationDeg) }
                    Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                        if (it !== decoded) decoded.recycle()
                    }
                } else {
                    decoded
                }
                finalBitmap.asImageBitmap()
            }.getOrNull()
        }
    }
    return bitmap
}

private val videoFrameCache = LruCache<String, ImageBitmap>(24)

@Composable
fun rememberSceneBackdropBitmap(
    background: BackgroundSpec,
    playheadTimeMs: Long = 0L,
    maxDim: Int = 2048
): ImageBitmap? {
    if (background.type != BackgroundType.VIDEO || background.videoUri.isNullOrBlank()) {
        return rememberSceneBackgroundBitmap(background.imageUri, maxDim = maxDim)
    }

    val context = LocalContext.current
    val dur = background.videoDurationMs
    val effectiveMs = if (dur > 0L) (playheadTimeMs.coerceAtLeast(0L) % dur) else playheadTimeMs.coerceAtLeast(0L)
    val bucketMs = (effectiveMs / 100L) * 100L
    val videoUri = background.videoUri
    val posterUri = background.imageUri

    val bitmap by produceState<ImageBitmap?>(
        initialValue = videoFrameCache.get("$videoUri|$bucketMs|$maxDim"),
        key1 = videoUri,
        key2 = posterUri,
        key3 = bucketMs
    ) {
        val cacheKey = "$videoUri|$bucketMs|$maxDim"
        videoFrameCache.get(cacheKey)?.let { cached ->
            value = cached
            return@produceState
        }

        val decoded = withContext(Dispatchers.IO) {
            if (bucketMs == 0L && !posterUri.isNullOrBlank()) {
                decodeBitmapFromUri(context, posterUri, maxDim)?.let { return@withContext it }
            }
            extractVideoFrameFromUri(context, videoUri, bucketMs, maxDim)
                ?: posterUri?.let { decodeBitmapFromUri(context, it, maxDim) }
        }
        if (decoded != null) {
            videoFrameCache.put(cacheKey, decoded)
            value = decoded
        }
    }
    return bitmap
}

private fun decodeBitmapFromUri(context: Context, imageUri: String, maxDim: Int): ImageBitmap? {
    return runCatching {
        val parsedUri = Uri.parse(imageUri)
        fun openStream(): InputStream? {
            return if (parsedUri.scheme == "file" || parsedUri.scheme.isNullOrBlank()) {
                val path = parsedUri.path ?: imageUri
                val f = File(path)
                if (f.exists()) f.inputStream() else null
            } else {
                context.contentResolver.openInputStream(parsedUri)
            }
        }

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openStream()?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
        val srcW = boundsOpts.outWidth
        val srcH = boundsOpts.outHeight
        if (srcW <= 0 || srcH <= 0) return null

        var sampleSize = 1
        while (kotlin.math.max(srcW / sampleSize, srcH / sampleSize) > maxDim) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = openStream()?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
            ?: return null

        val rotationDeg = openStream()?.use { input ->
            runCatching {
                val exif = ExifInterface(input)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }.getOrDefault(0f)
        } ?: 0f

        val finalBitmap = if (rotationDeg != 0f) {
            val matrix = Matrix().apply { postRotate(rotationDeg) }
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }
        finalBitmap.asImageBitmap()
    }.getOrNull()
}

private fun extractVideoFrameFromUri(
    context: Context,
    videoUri: String,
    timeMs: Long,
    maxDim: Int
): ImageBitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        val parsed = Uri.parse(videoUri)
        val ready = if (parsed.scheme == "file" || parsed.scheme.isNullOrBlank()) {
            val f = File(parsed.path ?: videoUri)
            if (f.exists()) {
                runCatching { retriever.setDataSource(f.absolutePath); true }.getOrDefault(false)
            } else false
        } else {
            runCatching { retriever.setDataSource(context, parsed); true }.getOrDefault(false)
        }
        if (!ready) return null
        val timeUs = (timeMs.coerceAtLeast(0L)) * 1000L
        val raw = runCatching {
            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(timeUs)
        }.getOrNull() ?: return null

        val longest = kotlin.math.max(raw.width, raw.height)
        val scaled = if (longest > maxDim) {
            val scale = maxDim.toFloat() / longest.toFloat()
            Bitmap.createScaledBitmap(
                raw,
                (raw.width * scale).toInt().coerceAtLeast(1),
                (raw.height * scale).toInt().coerceAtLeast(1),
                true
            ).also {
                if (it !== raw) raw.recycle()
            }
        } else {
            raw
        }
        scaled.asImageBitmap()
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

/**
 * Shared document-space renderer used across StudioCanvas, Project thumbnails, and Frame thumbnails.
 */
fun DrawScope.renderSceneDocument(
    project: FramePilotProject,
    scene: Scene,
    activeFrame: AnimationFrame?,
    previousFrame: AnimationFrame? = null,
    nextFrame: AnimationFrame? = null,
    onionSkinEnabled: Boolean = false,
    evaluateMotionAtMs: Long? = null,
    textMeasurer: TextMeasurer? = null,
    showPoseSkeleton: Boolean = true,
    selectedShapeIds: Set<String> = emptySet(),
    selectedTextIds: Set<String> = emptySet(),
    selectedStrokeIds: Set<String> = emptySet(),
    activeMotionTrackId: String? = null,
    poseHighlightLayerId: String? = null,
    highlightedPoseJoint: String? = null,
    highlightWholePose: Boolean = false,
    ghostPrevScene: Pair<Scene, AnimationFrame?>? = null,
    ghostNextScene: Pair<Scene, AnimationFrame?>? = null,
    previousFrame2: AnimationFrame? = null,
    backgroundImage: ImageBitmap? = null,
    layerPlaybackStates: Map<String, LayerPlaybackState> = emptyMap(),
    activeLayerId: String? = null
) {
    val w = project.canvasWidth.toFloat().coerceAtLeast(1f)
    val h = project.canvasHeight.toFloat().coerceAtLeast(1f)

    // 1. Background
    val primaryBg = parseHexColor(scene.background.primaryColorHex, Color(0xFFFFFDF9))
    val secondaryBg = parseHexColor(scene.background.secondaryColorHex, Color(0xFFE4F1FF))
    when (scene.background.type) {
        BackgroundType.GRADIENT -> {
            val angleRad = scene.background.gradientAngleDeg * PI.toFloat() / 180f
            val dx = cos(angleRad) * w * 0.5f
            val dy = sin(angleRad) * h * 0.5f
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(primaryBg, secondaryBg),
                    start = Offset(w / 2f - dx, h / 2f - dy),
                    end = Offset(w / 2f + dx, h / 2f + dy)
                ),
                topLeft = Offset.Zero,
                size = Size(w, h)
            )
        }
        else -> {
            drawRect(color = primaryBg, topLeft = Offset.Zero, size = Size(w, h))
        }
    }

    if ((scene.background.type == BackgroundType.IMAGE || scene.background.type == BackgroundType.VIDEO) &&
        backgroundImage != null
    ) {
        val imgW = backgroundImage.width.toFloat().coerceAtLeast(1f)
        val imgH = backgroundImage.height.toFloat().coerceAtLeast(1f)
        val fitScale = min(w / imgW, h / imgH)
        val dstW = (imgW * fitScale).toInt().coerceAtLeast(1)
        val dstH = (imgH * fitScale).toInt().coerceAtLeast(1)
        val dstX = ((w - dstW) / 2f).toInt()
        val dstY = ((h - dstH) / 2f).toInt()
        drawImage(
            image = backgroundImage,
            dstOffset = IntOffset(dstX, dstY),
            dstSize = IntSize(dstW, dstH)
        )
    }

    val activePosesByLayer = RigEngine.buildActivePosesByLayer(scene, activeFrame, layerPlaybackStates)
    val orderedSceneFrames = scene.orderedFrames()

    // Precompute layer centers for orbit / attach tracks
    val layerCenters = mutableMapOf<String, Pair<Float, Float>>()
    scene.orderedLayers().forEach { layer ->
        val eval = layerPlaybackStates[layer.id]
        if (!layer.visible || eval?.visible == false || eval?.hasEndedHold == true) return@forEach
        val layerFrame = eval?.activeFrame ?: activeFrame
        val b = SpatialMapGenerator.computeLayerBounds(layer, project.canvasWidth, project.canvasHeight, activePosesByLayer, layerFrame)
        if (b != null) layerCenters[layer.id] = b.centerX to b.centerY
    }

    // 3. Layers in ascending Z-order
    val orderedLayers = scene.orderedLayers()
    orderedLayers.forEach { layer ->
        val layerEval = layerPlaybackStates[layer.id]
        if (!layer.visible || layerEval?.visible == false) return@forEach
        if (layerEval?.hasEndedHold == true) return@forEach

        val layerTracks = if (evaluateMotionAtMs != null) {
            scene.motionTracks.filter { it.targetId == layer.id }
        } else emptyList()

        val combinedMotion = if (evaluateMotionAtMs != null && layerTracks.isNotEmpty()) {
            combineMotions(
                tracks = layerTracks.map { tr ->
                    MotionEvaluator.evaluateTrack(
                        track = tr,
                        timeMs = evaluateMotionAtMs,
                        canvasWidth = project.canvasWidth,
                        canvasHeight = project.canvasHeight,
                        targetCenters = layerCenters,
                        selfCenter = layerCenters[layer.id]
                    )
                }
            )
        } else EvaluatedMotion()

        val center = layerCenters[layer.id] ?: (w / 2f to h / 2f)

        // Draw morph override if active
        val morphEval = if (evaluateMotionAtMs != null) {
            layerTracks.firstOrNull { it.actionType == MotionActionType.MORPH }?.let { tr ->
                MotionEvaluator.evaluateTrack(tr, evaluateMotionAtMs, project.canvasWidth, project.canvasHeight)
            }
        } else null

        // Draw particle emitters on this layer if active
        val particleEval = if (evaluateMotionAtMs != null) {
            layerTracks.firstOrNull { it.actionType == MotionActionType.PARTICLES }?.let { tr ->
                MotionEvaluator.evaluateTrack(tr, evaluateMotionAtMs, project.canvasWidth, project.canvasHeight)
            }
        } else null

        withTransform({
            clipRect(left = 0f, top = 0f, right = w, bottom = h)
            translate(combinedMotion.offsetX, combinedMotion.offsetY)
            rotate(combinedMotion.rotationDeg, pivot = Offset(center.first, center.second))
            scale(combinedMotion.scaleX, combinedMotion.scaleY, pivot = Offset(center.first, center.second))
        }) {
            val layerAlpha = (layer.opacity * combinedMotion.opacity).coerceIn(0f, 1f)

            val isStaticLayer = layer.effectiveIsStatic
            val layerActiveFrame = if (layerEval != null) layerEval.activeFrame else activeFrame
            val showLayerOnion = TimelineEngine.shouldRenderLayerOnionSkin(
                layer = layer,
                activeLayerId = activeLayerId,
                globalOnionEnabled = onionSkinEnabled,
                isPlaying = false,
                layerEval = layerEval,
                isStaticProject = project.isStaticGraphic
            )
            val layerPrevFrame: AnimationFrame?
            val layerPrevFrame2: AnimationFrame?
            val layerNextFrame: AnimationFrame?
            if (layerEval != null) {
                layerPrevFrame = layerEval.previousFrame
                layerPrevFrame2 = layerEval.previousFrame2
                layerNextFrame = layerEval.nextFrame
            } else if (showLayerOnion) {
                val activeIdx = layerActiveFrame?.let { af -> orderedSceneFrames.indexOfFirst { it.id == af.id } } ?: -1
                val resolved = TimelineEngine.resolveLayerOnionFrames(scene, layer, activeIdx)
                layerPrevFrame = resolved.previousFrame
                layerPrevFrame2 = resolved.previousFrame2
                layerNextFrame = resolved.nextFrame
            } else {
                layerPrevFrame = null
                layerPrevFrame2 = null
                layerNextFrame = null
            }

            val firstSceneFrameId = orderedSceneFrames.firstOrNull()?.id
            val isFirstFrame = if (layerEval != null) {
                layerEval.activeCelNumber == 1
            } else {
                layerActiveFrame == null || layerActiveFrame.id == firstSceneFrameId
            }

            val deformedShapes = if (isStaticLayer || (isFirstFrame && layerActiveFrame?.layerShapes?.get(layer.id).isNullOrEmpty())) {
                layer.sceneShapes.map { shape ->
                    val targetPose = RigEngine.resolveTargetPose(shape.rigAttachment, layer.id, activePosesByLayer)
                    RigEngine.deformShape(shape, targetPose)
                }
            } else emptyList()

            val deformedFrameShapes = layerActiveFrame?.layerShapes?.get(layer.id).orEmpty().map { shape ->
                val targetPose = RigEngine.resolveTargetPose(shape.rigAttachment, layer.id, activePosesByLayer)
                RigEngine.deformShape(shape, targetPose)
            }

            val deformedStrokes = if (isStaticLayer || (isFirstFrame && layerActiveFrame?.layerDrawings?.get(layer.id).isNullOrEmpty())) {
                layer.sceneStrokes.map { stroke ->
                    val targetPose = RigEngine.resolveTargetPose(stroke.rigAttachment, layer.id, activePosesByLayer)
                    RigEngine.deformStroke(stroke, targetPose, project.canvasWidth, project.canvasHeight)
                }
            } else emptyList()

            val deformedFrameStrokes = layerActiveFrame?.layerDrawings?.get(layer.id).orEmpty().map { stroke ->
                val targetPose = RigEngine.resolveTargetPose(stroke.rigAttachment, layer.id, activePosesByLayer)
                RigEngine.deformStroke(stroke, targetPose, project.canvasWidth, project.canvasHeight)
            }
            val deformedTexts = layer.sceneTexts.map { tx ->
                val targetPose = RigEngine.resolveTargetPose(tx.rigAttachment, layer.id, activePosesByLayer)
                RigEngine.deformText(tx, targetPose)
            }

            // Per-layer Onion Skin Ghosts composited strictly inside this layer's own bounds,
            // transform, opacity, and stacking slot—behind this layer's active strokes so ghosts
            // never bleed into other layers.
            if (showLayerOnion && layerAlpha > 0.005f) {
                if ((project.isStaticGraphic || layerPrevFrame == null) && ghostPrevScene != null) {
                    val (gScene, gFrame) = ghostPrevScene
                    val currentLayerIdx = orderedLayers.indexOfFirst { it.id == layer.id }
                    val matchingCrossLayer = gScene.layers.find { it.id == layer.id }
                        ?: gScene.layers.find {
                            (project.isStaticGraphic || !it.effectiveIsStatic) &&
                                it.name.equals(layer.name, ignoreCase = true)
                        }
                        ?: if (project.isStaticGraphic && currentLayerIdx >= 0) {
                            gScene.orderedLayers().getOrNull(currentLayerIdx)
                        } else null
                    if (matchingCrossLayer != null && matchingCrossLayer.visible &&
                        (project.isStaticGraphic || !matchingCrossLayer.effectiveIsStatic)
                    ) {
                        drawLayerOnionGhost(
                            project = project,
                            sourceScene = gScene,
                            layer = matchingCrossLayer,
                            ghostFrame = gFrame,
                            activePose = activePosesByLayer[layer.id],
                            tintHex = "#E11D48",
                            alphaFactor = 0.85f,
                            layerAlpha = layerAlpha,
                            isCrossScene = true,
                            allowStaticProjectGhost = project.isStaticGraphic,
                            textMeasurer = textMeasurer
                        )
                    }
                }
                if (layerPrevFrame2 != null) {
                    drawLayerOnionGhost(
                        project = project,
                        sourceScene = scene,
                        layer = layer,
                        ghostFrame = layerPrevFrame2,
                        activePose = activePosesByLayer[layer.id],
                        tintHex = "#E11D48",
                        alphaFactor = 0.48f,
                        layerAlpha = layerAlpha,
                        isCrossScene = false
                    )
                }
                if (layerPrevFrame != null) {
                    drawLayerOnionGhost(
                        project = project,
                        sourceScene = scene,
                        layer = layer,
                        ghostFrame = layerPrevFrame,
                        activePose = activePosesByLayer[layer.id],
                        tintHex = "#E11D48",
                        alphaFactor = 1f,
                        layerAlpha = layerAlpha,
                        isCrossScene = false
                    )
                } else if (evaluateMotionAtMs != null && evaluateMotionAtMs > 0L && layerTracks.isNotEmpty()) {
                    val prevTimeMs = (evaluateMotionAtMs - 300L).coerceAtLeast(0L)
                    val prevMotion = combineMotions(
                        layerTracks.map { tr ->
                            MotionEvaluator.evaluateTrack(
                                track = tr,
                                timeMs = prevTimeMs,
                                canvasWidth = project.canvasWidth,
                                canvasHeight = project.canvasHeight,
                                targetCenters = layerCenters,
                                selfCenter = layerCenters[layer.id]
                            )
                        }
                    )
                    // Offset motion ghost relative to current layer transform
                    withTransform({
                        translate(prevMotion.offsetX - combinedMotion.offsetX, prevMotion.offsetY - combinedMotion.offsetY)
                        rotate(prevMotion.rotationDeg - combinedMotion.rotationDeg, pivot = Offset(center.first, center.second))
                        val rx = (prevMotion.scaleX / combinedMotion.scaleX.coerceAtLeast(0.05f)).coerceIn(0.2f, 4f)
                        val ry = (prevMotion.scaleY / combinedMotion.scaleY.coerceAtLeast(0.05f)).coerceIn(0.2f, 4f)
                        scale(rx, ry, pivot = Offset(center.first, center.second))
                    }) {
                        deformedShapes.forEach { shape ->
                            drawShapeItem(
                                shape.copy(
                                    strokeColorHex = "#E11D48",
                                    fillColorHex = if (shape.filled) "#E11D48" else null,
                                    opacity = (0.24f * layerAlpha).coerceIn(0f, 1f)
                                )
                            )
                        }
                        (deformedStrokes + deformedFrameStrokes).forEach { stroke ->
                            drawStrokeItem(
                                stroke.copy(
                                    colorHex = "#E11D48",
                                    fillColorHex = if (stroke.isFilledLoop) "#E11D48" else null,
                                    opacity = (0.28f * layerAlpha).coerceIn(0f, 1f)
                                )
                            )
                        }
                    }
                }
                if (layerNextFrame != null) {
                    drawLayerOnionGhost(
                        project = project,
                        sourceScene = scene,
                        layer = layer,
                        ghostFrame = layerNextFrame,
                        activePose = activePosesByLayer[layer.id],
                        tintHex = "#2563EB",
                        alphaFactor = 0.90f,
                        layerAlpha = layerAlpha,
                        isCrossScene = false
                    )
                } else if (!project.isStaticGraphic && ghostNextScene != null) {
                    val (gScene, gFrame) = ghostNextScene
                    val matchingCrossLayer = gScene.layers.find { it.id == layer.id }
                        ?: gScene.layers.find { !it.effectiveIsStatic && it.name == layer.name }
                    if (matchingCrossLayer != null && matchingCrossLayer.visible && !matchingCrossLayer.effectiveIsStatic) {
                        drawLayerOnionGhost(
                            project = project,
                            sourceScene = gScene,
                            layer = matchingCrossLayer,
                            ghostFrame = gFrame,
                            activePose = activePosesByLayer[layer.id],
                            tintHex = "#2563EB",
                            alphaFactor = 0.80f,
                            layerAlpha = layerAlpha,
                            isCrossScene = true
                        )
                    }
                }
            }

            if (morphEval != null && morphEval.morphPoints.isNotEmpty()) {
                val mPath = Path().apply {
                    morphEval.morphPoints.forEachIndexed { idx, pt ->
                        if (idx == 0) moveTo(pt.first, pt.second) else lineTo(pt.first, pt.second)
                    }
                    close()
                }
                val mColor = parseHexColor(morphEval.morphColorHex, Color(0xFF4EA8FF)).copy(alpha = layerAlpha)
                drawPath(path = mPath, color = mColor)
                drawPath(path = mPath, color = Color(0xFF22242C).copy(alpha = layerAlpha), style = Stroke(width = 6f))
            } else {
                // Scene persistent shapes (static layers or initial cel)
                deformedShapes.forEach { shape ->
                    drawShapeItem(shape, layerAlpha, isSelected = shape.id in selectedShapeIds)
                }
            }

            // Scene persistent strokes (static layers or initial cel)
            deformedStrokes.forEach { stroke ->
                drawStrokeItem(stroke, layerAlpha, isSelected = stroke.id in selectedStrokeIds)
            }

            // Frame-specific shapes
            deformedFrameShapes.forEach { shape ->
                drawShapeItem(shape, layerAlpha, isSelected = shape.id in selectedShapeIds)
            }

            // Frame-specific strokes
            deformedFrameStrokes.forEach { stroke ->
                drawStrokeItem(stroke, layerAlpha, isSelected = stroke.id in selectedStrokeIds)
            }

            // Combined group/multi-selection outline
            val selectedGroupIds = buildSet {
                deformedShapes.filter { it.id in selectedShapeIds && it.groupId != null }.forEach { add(it.groupId!!) }
                deformedStrokes.filter { it.id in selectedStrokeIds && it.groupId != null }.forEach { add(it.groupId!!) }
                deformedTexts.filter { it.id in selectedTextIds && it.groupId != null }.forEach { add(it.groupId!!) }
            }
            if (selectedGroupIds.isNotEmpty() && evaluateMotionAtMs == null) {
                selectedGroupIds.forEach { gId ->
                    val xs = mutableListOf<Float>()
                    val ys = mutableListOf<Float>()
                    deformedShapes.filter { it.groupId == gId }.forEach { s ->
                        xs += min(s.x, s.x + s.width); xs += kotlin.math.max(s.x, s.x + s.width)
                        ys += min(s.y, s.y + s.height); ys += kotlin.math.max(s.y, s.y + s.height)
                    }
                    deformedStrokes.filter { it.groupId == gId }.forEach { st ->
                        st.points.forEach { p -> xs += p.x; ys += p.y }
                    }
                    deformedTexts.filter { it.groupId == gId }.forEach { tx ->
                        xs += tx.x; ys += tx.y
                    }
                    if (xs.isNotEmpty() && ys.isNotEmpty()) {
                        val gLeft = xs.min() - 18f
                        val gTop = ys.min() - 18f
                        val gW = (xs.max() - xs.min() + 36f).coerceAtLeast(36f)
                        val gH = (ys.max() - ys.min() + 36f).coerceAtLeast(36f)
                        drawRect(
                            color = Color(0xFF2EC49A),
                            topLeft = Offset(gLeft, gTop),
                            size = Size(gW, gH),
                            style = Stroke(width = 4.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 10f), 0f))
                        )
                    }
                }
            }

            // 2D Pose skeleton overlay (for character layers)
            val activePose = activePosesByLayer[layer.id]
            if (showPoseSkeleton && activePose != null) {
                val isEditingThisPose = layer.id == poseHighlightLayerId
                drawSkeletonPose(
                    pose = activePose,
                    layerAlpha = layerAlpha,
                    highlightedJointName = if (isEditingThisPose) highlightedPoseJoint else null,
                    showWholeBoundingGuide = isEditingThisPose && highlightWholePose
                )
            }

            // Scene text elements
            if (textMeasurer != null) {
                deformedTexts.forEach { textItem ->
                    drawTextItem(
                        item = textItem,
                        textMeasurer = textMeasurer,
                        layerAlpha = layerAlpha,
                        isSelected = textItem.id in selectedTextIds,
                        animateAtMs = evaluateMotionAtMs
                    )
                }
            }
        }

        // Particles render in world space around emitter
        if (particleEval != null && particleEval.particles.isNotEmpty()) {
            val trackCfg = layerTracks.firstOrNull { it.actionType == MotionActionType.PARTICLES }?.particleConfig
            val pColor = parseHexColor(trackCfg?.colorHex, Color(0xFFFFD15C))
            particleEval.particles.forEachIndexed { idx, p ->
                val c = pColor.copy(alpha = (p.alpha * layer.opacity).coerceIn(0f, 1f))
                if (p.vx != 0f || p.vy != 0f) {
                    drawLine(
                        color = c,
                        start = Offset(p.x, p.y),
                        end = Offset(p.x + p.vx, p.y + p.vy),
                        strokeWidth = p.radius.coerceIn(2f, 5f),
                        cap = StrokeCap.Round
                    )
                } else if (p.isLeaf) {
                    rotate(degrees = (idx * 37f) % 360f, pivot = Offset(p.x, p.y)) {
                        drawOval(
                            color = c,
                            topLeft = Offset(p.x - p.radius, p.y - p.radius * 0.55f),
                            size = Size(p.radius * 2f, p.radius * 1.1f)
                        )
                    }
                } else {
                    drawCircle(
                        color = c,
                        radius = p.radius.coerceAtLeast(2f),
                        center = Offset(p.x, p.y)
                    )
                }
            }
        }
    }

    // 4. Optional motion path / orbit guide overlay in editor (when paused or track selected)
    if (evaluateMotionAtMs == null) {
        scene.motionTracks.forEach { track ->
            val isHighlighted = track.id == activeMotionTrackId
            val guideAlpha = if (isHighlighted) 0.85f else 0.35f
            if (track.pathPoints.size >= 2) {
                val path = Path().apply {
                    track.pathPoints.forEachIndexed { i, pt ->
                        if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                    }
                }
                drawPath(
                    path = path,
                    color = Color(0xFF7E6BFF).copy(alpha = guideAlpha),
                    style = Stroke(
                        width = if (isHighlighted) 6f else 4f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f), 0f)
                    )
                )
            }
            track.orbitConfig?.let { orbit ->
                val center = layerCenters[orbit.targetId] ?: (w / 2f to h / 2f)
                drawOval(
                    color = Color(0xFFFF6B5B).copy(alpha = guideAlpha),
                    topLeft = Offset(center.first - orbit.radiusPx, center.second - orbit.radiusPx * orbit.verticalSquash),
                    size = Size(orbit.radiusPx * 2f, orbit.radiusPx * 2f * orbit.verticalSquash),
                    style = Stroke(
                        width = if (isHighlighted) 5f else 3f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                    )
                )
            }
        }
    }
}

private fun combineMotions(tracks: List<EvaluatedMotion>): EvaluatedMotion {
    var ox = 0f
    var oy = 0f
    var rot = 0f
    var sx = 1f
    var sy = 1f
    var op = 1f
    tracks.forEach { m ->
        ox += m.offsetX
        oy += m.offsetY
        rot += m.rotationDeg
        sx *= m.scaleX
        sy *= m.scaleY
        op *= m.opacity
    }
    return EvaluatedMotion(offsetX = ox, offsetY = oy, rotationDeg = rot, scaleX = sx, scaleY = sy, opacity = op)
}

fun DrawScope.drawStrokeItem(
    stroke: DrawingStroke,
    layerAlpha: Float = 1f,
    isSelected: Boolean = false
) {
    if (stroke.points.isEmpty()) return
    val baseColor = parseHexColor(stroke.colorHex).copy(alpha = (stroke.opacity * layerAlpha).coerceIn(0f, 1f))
    val widthMultiplier = when (stroke.tool) {
        DrawingTool.PENCIL -> 0.8f
        DrawingTool.PEN -> 1.0f
        DrawingTool.BRUSH -> 1.55f
        else -> 1.0f
    }
    val effectiveWidth = (stroke.strokeWidth * widthMultiplier).coerceAtLeast(1.5f)

    if (stroke.isFilledLoop && !stroke.fillColorHex.isNullOrBlank() && stroke.points.size >= 3) {
        val fillPath = Path().apply {
            stroke.points.forEachIndexed { idx, p ->
                if (idx == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
            }
            close()
        }
        drawPath(
            path = fillPath,
            color = parseHexColor(stroke.fillColorHex).copy(alpha = (stroke.opacity * layerAlpha).coerceIn(0f, 1f))
        )
    }

    if (stroke.points.size == 1) {
        val p = stroke.points.first()
        drawCircle(color = baseColor, radius = effectiveWidth * 0.5f * p.pressure, center = Offset(p.x, p.y))
    } else {
        val path = Path().apply {
            moveTo(stroke.points[0].x, stroke.points[0].y)
            for (i in 1 until stroke.points.size) {
                val prev = stroke.points[i - 1]
                val curr = stroke.points[i]
                val midX = (prev.x + curr.x) / 2f
                val midY = (prev.y + curr.y) / 2f
                quadraticTo(prev.x, prev.y, midX, midY)
            }
            val last = stroke.points.last()
            lineTo(last.x, last.y)
        }
        val avgPressure = stroke.points.map { it.pressure }.average().toFloat().coerceIn(0.6f, 1.4f)
        drawPath(
            path = path,
            color = baseColor,
            style = Stroke(
                width = effectiveWidth * avgPressure,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }

    if (isSelected) {
        val minX = stroke.points.minOf { it.x } - 12f
        val maxX = stroke.points.maxOf { it.x } + 12f
        val minY = stroke.points.minOf { it.y } - 12f
        val maxY = stroke.points.maxOf { it.y } + 12f
        drawRect(
            color = Color(0xFF7E6BFF),
            topLeft = Offset(minX, minY),
            size = Size((maxX - minX).coerceAtLeast(20f), (maxY - minY).coerceAtLeast(20f)),
            style = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f))
        )
    }
}

fun DrawScope.drawShapeItem(
    shape: SceneShape,
    layerAlpha: Float = 1f,
    isSelected: Boolean = false
) {
    val alpha = (shape.opacity * layerAlpha).coerceIn(0f, 1f)
    val strokeColor = parseHexColor(shape.strokeColorHex).copy(alpha = alpha)
    val fillColor = shape.fillColorHex?.let { parseHexColor(it).copy(alpha = alpha) }
    val cx = shape.x + shape.width / 2f
    val cy = shape.y + shape.height / 2f

    rotate(shape.rotationDeg, pivot = Offset(cx, cy)) {
        val left = min(shape.x, shape.x + shape.width)
        val top = min(shape.y, shape.y + shape.height)
        val w = kotlin.math.abs(shape.width).coerceAtLeast(4f)
        val h = kotlin.math.abs(shape.height).coerceAtLeast(4f)

        when (shape.shapeType) {
            ShapeType.RECTANGLE -> {
                if (shape.filled && fillColor != null) {
                    drawRoundRect(color = fillColor, topLeft = Offset(left, top), size = Size(w, h), cornerRadius = CornerRadius(12f, 12f))
                }
                if (shape.strokeWidth > 0.05f) {
                    drawRoundRect(color = strokeColor, topLeft = Offset(left, top), size = Size(w, h), cornerRadius = CornerRadius(12f, 12f), style = Stroke(width = shape.strokeWidth))
                }
            }
            ShapeType.ELLIPSE -> {
                if (shape.filled && fillColor != null) {
                    drawOval(color = fillColor, topLeft = Offset(left, top), size = Size(w, h))
                }
                if (shape.strokeWidth > 0.05f) {
                    drawOval(color = strokeColor, topLeft = Offset(left, top), size = Size(w, h), style = Stroke(width = shape.strokeWidth))
                }
            }
            ShapeType.LINE -> {
                drawLine(
                    color = strokeColor,
                    start = Offset(shape.x, shape.y),
                    end = Offset(shape.x + shape.width, shape.y + shape.height),
                    strokeWidth = shape.strokeWidth.coerceAtLeast(1f),
                    cap = StrokeCap.Round
                )
            }
            ShapeType.ARROW -> {
                val start = Offset(shape.x, shape.y)
                val end = Offset(shape.x + shape.width, shape.y + shape.height)
                drawLine(color = strokeColor, start = start, end = end, strokeWidth = shape.strokeWidth, cap = StrokeCap.Round)
                val angle = atan2(end.y - start.y, end.x - start.x)
                val headLen = (shape.strokeWidth * 3.5f).coerceIn(22f, 54f)
                val p1 = Offset(end.x - headLen * cos(angle - 0.5f), end.y - headLen * sin(angle - 0.5f))
                val p2 = Offset(end.x - headLen * cos(angle + 0.5f), end.y - headLen * sin(angle + 0.5f))
                drawLine(color = strokeColor, start = end, end = p1, strokeWidth = shape.strokeWidth, cap = StrokeCap.Round)
                drawLine(color = strokeColor, start = end, end = p2, strokeWidth = shape.strokeWidth, cap = StrokeCap.Round)
            }
            ShapeType.POLYGON -> {
                val poly = MotionEvaluator.sampleShapePolygon(ShapeType.POLYGON, cx, cy, w, h, 5)
                val path = Path().apply {
                    poly.forEachIndexed { i, pt -> if (i == 0) moveTo(pt.first, pt.second) else lineTo(pt.first, pt.second) }
                    close()
                }
                if (shape.filled && fillColor != null) drawPath(path, fillColor)
                if (shape.strokeWidth > 0.05f) {
                    drawPath(path, strokeColor, style = Stroke(width = shape.strokeWidth, join = StrokeJoin.Round))
                }
            }
        }

        if (isSelected) {
            drawRect(
                color = Color(0xFF7E6BFF),
                topLeft = Offset(left - 10f, top - 10f),
                size = Size(w + 20f, h + 20f),
                style = Stroke(width = 4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f))
            )
            // Corner resize handles
            listOf(
                Offset(left - 10f, top - 10f),
                Offset(left + w + 10f, top - 10f),
                Offset(left - 10f, top + h + 10f),
                Offset(left + w + 10f, top + h + 10f)
            ).forEach { corner ->
                drawCircle(color = Color.White, radius = 10f, center = corner)
                drawCircle(color = Color(0xFF7E6BFF), radius = 10f, center = corner, style = Stroke(width = 3f))
            }
        }
    }
}

fun DrawScope.drawTextItem(
    item: SceneText,
    textMeasurer: TextMeasurer,
    layerAlpha: Float = 1f,
    isSelected: Boolean = false,
    animateAtMs: Long? = null
) {
    var animAlpha = 1f
    var animOffsetY = 0f
    var animScale = 1f
    var displayText = item.text

    if (animateAtMs != null && item.text.isNotEmpty()) {
        val tSec = animateAtMs / 1000f
        when (item.animationStyle) {
            TextAnimationStyle.FADE_IN -> {
                animAlpha = (animateAtMs / 550f).coerceIn(0f, 1f)
            }
            TextAnimationStyle.SLIDE_UP -> {
                val p = (animateAtMs / 600f).coerceIn(0f, 1f)
                val ease = 1f - (1f - p) * (1f - p) * (1f - p)
                animAlpha = ease
                animOffsetY = (1f - ease) * 28f
            }
            TextAnimationStyle.BOUNCE_IN -> {
                val p = (animateAtMs / 600f).coerceIn(0f, 1f)
                val ease = 1f - (1f - p) * (1f - p)
                animAlpha = ease
                animScale = 0.88f + 0.12f * ease
            }
            TextAnimationStyle.PULSE -> {
                animScale = 1f + sin(tSec * 3.2f) * 0.03f
            }
            TextAnimationStyle.TYPEWRITER -> {
                val frac = (animateAtMs / 1300f).coerceIn(0f, 1f)
                val count = (item.text.length * frac).toInt().coerceIn(1, item.text.length)
                displayText = item.text.substring(0, count)
            }
            TextAnimationStyle.NONE -> {}
        }
    }

    val alpha = (item.opacity * layerAlpha * animAlpha).coerceIn(0f, 1f)
    if (alpha <= 0.01f || displayText.isEmpty()) return

    val style = TextStyle(
        color = parseHexColor(item.colorHex).copy(alpha = alpha),
        fontSize = item.fontSizeSp.coerceAtLeast(8f).toSp(),
        fontWeight = FontWeight.Bold
    )
    val measured = textMeasurer.measure(displayText, style = style)
    val pivot = Offset(item.x + measured.size.width / 2f, item.y - measured.size.height * 0.2f)
    withTransform({
        translate(0f, animOffsetY)
        rotate(item.rotationDeg, pivot = Offset(item.x, item.y))
        scale(animScale, animScale, pivot = pivot)
    }) {
        drawText(
            textLayoutResult = measured,
            topLeft = Offset(item.x, item.y - measured.size.height * 0.7f)
        )
        if (isSelected) {
            drawRect(
                color = Color(0xFF7E6BFF),
                topLeft = Offset(item.x - 10f, item.y - measured.size.height * 0.75f - 8f),
                size = Size(measured.size.width + 20f, measured.size.height + 16f),
                style = Stroke(width = 3.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f))
            )
        }
    }
}

private val POSE_BONES = listOf(
    "head" to "neck",
    "neck" to "chest",
    "chest" to "hip",
    "neck" to "leftShoulder",
    "leftShoulder" to "leftElbow",
    "leftElbow" to "leftHand",
    "neck" to "rightShoulder",
    "rightShoulder" to "rightElbow",
    "rightElbow" to "rightHand",
    "hip" to "leftKnee",
    "leftKnee" to "leftFoot",
    "hip" to "rightKnee",
    "rightKnee" to "rightFoot"
)

private fun DrawScope.drawLayerOnionGhost(
    project: FramePilotProject,
    sourceScene: Scene,
    layer: Layer,
    ghostFrame: AnimationFrame?,
    activePose: SkeletonPose?,
    tintHex: String,
    alphaFactor: Float,
    layerAlpha: Float = 1f,
    isCrossScene: Boolean,
    allowStaticProjectGhost: Boolean = false,
    textMeasurer: TextMeasurer? = null
) {
    if ((!allowStaticProjectGhost && layer.effectiveIsStatic) || layerAlpha <= 0.005f) return
    val posesByLayer = RigEngine.buildActivePosesByLayer(sourceScene, ghostFrame)
    val ghostPose = posesByLayer[layer.id]
    val hasPoseOverride = ghostFrame?.layerPoses?.get(layer.id) != null
    val poseDiffers = ghostPose != null && activePose != null && ghostPose != activePose
    val isGhostFirstFrame = ghostFrame != null && ghostFrame.id == sourceScene.orderedFrames().firstOrNull()?.id
    val ghostHasEmptyCelLists = ghostFrame?.layerShapes?.get(layer.id).isNullOrEmpty() &&
        ghostFrame?.layerDrawings?.get(layer.id).isNullOrEmpty()

    val shapeOpacity = (0.30f * alphaFactor * layerAlpha).coerceIn(0f, 0.50f)
    val strokeOpacity = (0.38f * alphaFactor * layerAlpha).coerceIn(0f, 0.55f)

    if (allowStaticProjectGhost || isCrossScene || hasPoseOverride || poseDiffers || (isGhostFirstFrame && ghostHasEmptyCelLists)) {
        layer.sceneShapes.forEach { shape ->
            val target = RigEngine.resolveTargetPose(shape.rigAttachment, layer.id, posesByLayer)
            val def = RigEngine.deformShape(shape, target)
            drawShapeItem(
                def.copy(
                    strokeColorHex = tintHex,
                    fillColorHex = if (def.filled) tintHex else null,
                    opacity = shapeOpacity
                )
            )
        }
        layer.sceneStrokes.forEach { stroke ->
            val target = RigEngine.resolveTargetPose(stroke.rigAttachment, layer.id, posesByLayer)
            val def = RigEngine.deformStroke(stroke, target, project.canvasWidth, project.canvasHeight)
            drawStrokeItem(
                def.copy(
                    colorHex = tintHex,
                    fillColorHex = if (def.isFilledLoop) tintHex else null,
                    opacity = strokeOpacity
                )
            )
        }
        if (allowStaticProjectGhost && textMeasurer != null) {
            layer.sceneTexts.forEach { tx ->
                drawTextItem(
                    item = tx.copy(colorHex = tintHex, opacity = shapeOpacity),
                    textMeasurer = textMeasurer,
                    layerAlpha = layerAlpha
                )
            }
        }
    }
    ghostFrame?.layerShapes?.get(layer.id).orEmpty().forEach { shape ->
        val target = RigEngine.resolveTargetPose(shape.rigAttachment, layer.id, posesByLayer)
        val def = RigEngine.deformShape(shape, target)
        drawShapeItem(
            def.copy(
                strokeColorHex = tintHex,
                fillColorHex = if (def.filled) tintHex else null,
                opacity = shapeOpacity
            )
        )
    }
    ghostFrame?.layerDrawings?.get(layer.id).orEmpty().forEach { stroke ->
        val target = RigEngine.resolveTargetPose(stroke.rigAttachment, layer.id, posesByLayer)
        val def = RigEngine.deformStroke(stroke, target, project.canvasWidth, project.canvasHeight)
        drawStrokeItem(
            def.copy(
                colorHex = tintHex,
                fillColorHex = if (def.isFilledLoop) tintHex else null,
                opacity = strokeOpacity
            )
        )
    }
    val skeletonToDraw = ghostFrame?.layerPoses?.get(layer.id)
        ?: if (isCrossScene || poseDiffers) layer.skeletonPose else null
    if (skeletonToDraw != null) {
        drawGhostSkeletonPose(
            pose = skeletonToDraw,
            tintColor = parseHexColor(tintHex, Color(0xFFE11D48)),
            alpha = (0.34f * alphaFactor * layerAlpha).coerceIn(0f, 0.50f)
        )
    }
}

private fun DrawScope.drawGhostSkeletonPose(
    pose: SkeletonPose,
    tintColor: Color,
    alpha: Float
) {
    val boneColor = tintColor.copy(alpha = alpha)
    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
    POSE_BONES.forEach { (from, to) ->
        val p1 = pose.joints[from] ?: return@forEach
        val p2 = pose.joints[to] ?: return@forEach
        drawLine(
            color = boneColor,
            start = Offset(p1.x, p1.y),
            end = Offset(p2.x, p2.y),
            strokeWidth = 4f,
            cap = StrokeCap.Round,
            pathEffect = dash
        )
    }
    pose.joints.values.forEach { pt ->
        drawCircle(
            color = boneColor,
            radius = 7f,
            center = Offset(pt.x, pt.y)
        )
    }
}

fun DrawScope.drawSkeletonPose(
    pose: SkeletonPose,
    layerAlpha: Float,
    highlightedJointName: String? = null,
    showWholeBoundingGuide: Boolean = false
) {
    val isEditing = highlightedJointName != null || showWholeBoundingGuide
    val boneColor = Color(0xFF7E6BFF).copy(alpha = (if (isEditing) 0.72f else 0.45f) * layerAlpha)
    val jointColor = Color(0xFFFF6B5B).copy(alpha = (if (isEditing) 0.90f else 0.75f) * layerAlpha)

    if (showWholeBoundingGuide && pose.joints.isNotEmpty()) {
        val rawMinX = pose.joints.values.minOf { it.x } - 30f
        val rawMaxX = pose.joints.values.maxOf { it.x } + 30f
        val rawMinY = pose.joints.values.minOf { it.y } - 30f
        val rawMaxY = pose.joints.values.maxOf { it.y } + 30f
        val boxW = (rawMaxX - rawMinX).coerceAtLeast(40f)
        val boxH = (rawMaxY - rawMinY).coerceAtLeast(40f)
        val cx = (rawMinX + rawMaxX) / 2f
        val cy = (rawMinY + rawMaxY) / 2f
        drawRect(
            color = Color(0xFF7E6BFF).copy(alpha = 0.75f),
            topLeft = Offset(rawMinX, rawMinY),
            size = Size(boxW, boxH),
            style = Stroke(width = 4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f))
        )
        drawCircle(
            color = Color(0xFF7E6BFF).copy(alpha = 0.85f),
            radius = 12f,
            center = Offset(cx, cy),
            style = Stroke(width = 3f)
        )
        // Top-center rotation handle
        val rotHandleY = rawMinY - 46f
        drawLine(
            color = Color(0xFF7E6BFF).copy(alpha = 0.8f),
            start = Offset(cx, rawMinY),
            end = Offset(cx, rotHandleY),
            strokeWidth = 3.5f
        )
        drawCircle(color = Color.White, radius = 15f, center = Offset(cx, rotHandleY))
        drawCircle(color = Color(0xFF7E6BFF), radius = 15f, center = Offset(cx, rotHandleY), style = Stroke(width = 3.5f))
        drawCircle(color = Color(0xFF7E6BFF), radius = 5.5f, center = Offset(cx, rotHandleY))

        // Bottom-right scale handle
        val scaleCorner = Offset(rawMinX + boxW, rawMinY + boxH)
        drawCircle(color = Color.White, radius = 14f, center = scaleCorner)
        drawCircle(color = Color(0xFFFF6B5B), radius = 14f, center = scaleCorner, style = Stroke(width = 3.5f))
        drawCircle(color = Color(0xFFFF6B5B), radius = 5f, center = scaleCorner)
    }

    POSE_BONES.forEach { (a, b) ->
        val pa = pose.joints[a]
        val pb = pose.joints[b]
        if (pa != null && pb != null) {
            drawLine(
                color = boneColor,
                start = Offset(pa.x, pa.y),
                end = Offset(pb.x, pb.y),
                strokeWidth = if (isEditing) 5.5f else 4f
            )
        }
    }
    pose.joints.forEach { (name, pt) ->
        val isHighlighted = name == highlightedJointName
        if (isHighlighted) {
            drawCircle(color = Color(0xFF7E6BFF).copy(alpha = 0.24f), radius = 26f, center = Offset(pt.x, pt.y))
            drawCircle(color = Color.White, radius = 15f, center = Offset(pt.x, pt.y))
            drawCircle(color = Color(0xFF7E6BFF), radius = 15f, center = Offset(pt.x, pt.y), style = Stroke(width = 4f))
            drawCircle(color = jointColor, radius = 9.5f, center = Offset(pt.x, pt.y))
        } else {
            if (isEditing) {
                drawCircle(color = Color.White, radius = 10.5f, center = Offset(pt.x, pt.y))
            }
            drawCircle(color = jointColor, radius = 8f, center = Offset(pt.x, pt.y))
        }
    }
}

fun DrawScope.renderProjectThumbnail(
    project: FramePilotProject,
    textMeasurer: TextMeasurer,
    backgroundImage: ImageBitmap? = null
) {
    val scene = project.scenes.sortedBy { it.orderIndex }.firstOrNull() ?: return
    val frame = TimelineEngine.normalizeOrder(scene.frames).firstOrNull()
    val docW = project.canvasWidth.toFloat().coerceAtLeast(1f)
    val docH = project.canvasHeight.toFloat().coerceAtLeast(1f)
    val scale = min(size.width / docW, size.height / docH)
    val dx = (size.width - docW * scale) / 2f
    val dy = (size.height - docH * scale) / 2f

    withTransform({
        translate(dx, dy)
        scale(scale, scale, pivot = Offset.Zero)
    }) {
        renderSceneDocument(
            project = project,
            scene = scene,
            activeFrame = frame,
            textMeasurer = textMeasurer,
            showPoseSkeleton = false,
            backgroundImage = backgroundImage
        )
    }
}
