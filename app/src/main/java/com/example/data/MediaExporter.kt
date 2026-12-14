package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.ExifInterface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.domain.model.AnimationFrame
import com.example.domain.model.BackgroundType
import com.example.domain.model.DrawingStroke
import com.example.domain.model.DrawingTool
import com.example.domain.model.FramePilotProject
import com.example.domain.model.MotionActionType
import com.example.domain.model.Scene
import com.example.domain.model.SceneShape
import com.example.domain.model.SceneText
import com.example.domain.model.ShapeType
import com.example.domain.model.TextAnimationStyle
import com.example.engine.EvaluatedMotion
import com.example.engine.LayerPlaybackState
import com.example.engine.MotionEvaluator
import com.example.engine.RigEngine
import com.example.engine.SpatialMapGenerator
import com.example.engine.TimelineEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class ImageExportFormat(
    val label: String,
    val shortLabel: String,
    val ext: String,
    val mimeType: String,
    val compressFormat: Bitmap.CompressFormat,
    val quality: Int
) {
    PNG(
        label = "PNG (Lossless)",
        shortLabel = "PNG",
        ext = "png",
        mimeType = "image/png",
        compressFormat = Bitmap.CompressFormat.PNG,
        quality = 100
    ),
    JPEG(
        label = "JPG (Compact)",
        shortLabel = "JPG",
        ext = "jpg",
        mimeType = "image/jpeg",
        compressFormat = Bitmap.CompressFormat.JPEG,
        quality = 95
    )
}

enum class ExportResolutionPreset(
    val label: String,
    val maxLongEdgePx: Int?
) {
    ORIGINAL("Full", null),
    HD_1080("1080p", 1080),
    HD_720("720p", 720)
}

/**
 * Pure Android Graphics (Canvas/Bitmap) renderer matching StudioRenderHelpers for headless
 * PNG/JPG image export, multi-slide ZIP image export, and H.264 MP4 video encoding.
 */
object ProjectMediaRenderer {

    fun computeOutputDimensions(
        docWidth: Int,
        docHeight: Int,
        maxLongEdgePx: Int?,
        alignForVideo: Boolean
    ): Pair<Int, Int> {
        val safeW = docWidth.coerceAtLeast(16).toFloat()
        val safeH = docHeight.coerceAtLeast(16).toFloat()
        val longest = max(safeW, safeH)
        val scale = if (maxLongEdgePx != null && longest > maxLongEdgePx.toFloat()) {
            maxLongEdgePx.toFloat() / longest
        } else {
            1f
        }
        var outW = (safeW * scale).roundToInt().coerceAtLeast(16)
        var outH = (safeH * scale).roundToInt().coerceAtLeast(16)
        if (alignForVideo) {
            // H.264 hardware encoders reliably require dimensions divisible by 16 (or at least 2)
            outW = ((outW / 16) * 16).coerceAtLeast(16)
            outH = ((outH / 16) * 16).coerceAtLeast(16)
        }
        return outW to outH
    }

    class MediaAssetCache(private val context: Context) {
        private val imageBitmaps = mutableMapOf<String, Bitmap?>()
        private val videoRetrievers = mutableMapOf<String, MediaMetadataRetriever?>()

        fun getImageBitmap(uriString: String?, maxDim: Int): Bitmap? {
            if (uriString.isNullOrBlank()) return null
            val key = "$uriString|$maxDim"
            if (imageBitmaps.containsKey(key)) return imageBitmaps[key]
            val decoded = decodeImageBitmap(context, uriString, maxDim)
            imageBitmaps[key] = decoded
            return decoded
        }

        fun getVideoFrameBitmap(
            videoUri: String?,
            posterUri: String?,
            timeMs: Long,
            videoDurationMs: Long,
            maxDim: Int
        ): Bitmap? {
            if (videoUri.isNullOrBlank()) return getImageBitmap(posterUri, maxDim)
            val effectiveMs = if (videoDurationMs > 0L) {
                timeMs.coerceAtLeast(0L) % videoDurationMs
            } else {
                timeMs.coerceAtLeast(0L)
            }
            if (effectiveMs == 0L && !posterUri.isNullOrBlank()) {
                getImageBitmap(posterUri, maxDim)?.let { return it }
            }
            val retriever = videoRetrievers.getOrPut(videoUri) {
                openVideoRetriever(context, videoUri)
            }
            if (retriever != null) {
                val frame = runCatching {
                    val timeUs = effectiveMs * 1000L
                    retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.getFrameAtTime(timeUs)
                }.getOrNull()
                if (frame != null) {
                    val longest = max(frame.width, frame.height)
                    return if (longest > maxDim) {
                        val s = maxDim.toFloat() / longest.toFloat()
                        Bitmap.createScaledBitmap(
                            frame,
                            (frame.width * s).roundToInt().coerceAtLeast(1),
                            (frame.height * s).roundToInt().coerceAtLeast(1),
                            true
                        ).also { if (it !== frame) frame.recycle() }
                    } else {
                        frame
                    }
                }
            }
            return getImageBitmap(posterUri, maxDim)
        }

        fun release() {
            imageBitmaps.values.forEach { bmp ->
                runCatching { if (bmp != null && !bmp.isRecycled) bmp.recycle() }
            }
            imageBitmaps.clear()
            videoRetrievers.values.forEach { r ->
                runCatching { r?.release() }
            }
            videoRetrievers.clear()
        }
    }

    fun renderSceneToBitmap(
        context: Context,
        project: FramePilotProject,
        scene: Scene,
        timeMs: Long? = null,
        maxLongEdgePx: Int? = null,
        alignForVideo: Boolean = false,
        cache: MediaAssetCache? = null
    ): Bitmap {
        val (outW, outH) = computeOutputDimensions(
            docWidth = project.canvasWidth,
            docHeight = project.canvasHeight,
            maxLongEdgePx = maxLongEdgePx,
            alignForVideo = alignForVideo
        )
        val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val ownCache = cache == null
        val activeCache = cache ?: MediaAssetCache(context)
        try {
            drawSceneOnCanvas(
                canvas = canvas,
                outWidth = outW,
                outHeight = outH,
                project = project,
                scene = scene,
                timeMs = timeMs,
                cache = activeCache
            )
        } finally {
            if (ownCache) activeCache.release()
        }
        return bitmap
    }

    fun drawSceneOnCanvas(
        canvas: Canvas,
        outWidth: Int,
        outHeight: Int,
        project: FramePilotProject,
        scene: Scene,
        timeMs: Long? = null,
        cache: MediaAssetCache? = null
    ) {
        val docW = project.canvasWidth.toFloat().coerceAtLeast(1f)
        val docH = project.canvasHeight.toFloat().coerceAtLeast(1f)
        val scaleX = outWidth.toFloat() / docW
        val scaleY = outHeight.toFloat() / docH
        val maxBgDim = max(outWidth, outHeight).coerceIn(512, 2048)

        val orderedFrames = scene.orderedFrames()
        val evaluateAtMs = timeMs?.coerceAtLeast(0L)
        val layerPlaybackStates: Map<String, LayerPlaybackState>
        val activeFrame: AnimationFrame?
        if (evaluateAtMs != null && orderedFrames.isNotEmpty()) {
            val (_, states) = TimelineEngine.evaluateSceneLayersAtTimeMs(
                scene = scene,
                fps = project.fps,
                timeMs = evaluateAtMs,
                reverse = false
            )
            layerPlaybackStates = states
            activeFrame = states.values.firstOrNull { it.activeFrame != null }?.activeFrame
                ?: orderedFrames.firstOrNull()
        } else {
            layerPlaybackStates = emptyMap()
            activeFrame = orderedFrames.firstOrNull()
        }

        val evalCamera = if (evaluateAtMs != null && !project.isStaticGraphic) {
            MotionEvaluator.evaluateCamera(scene.cameraTrack, evaluateAtMs)
        } else null

        canvas.save()
        canvas.scale(scaleX, scaleY)
        canvas.clipRect(0f, 0f, docW, docH)

        // Apply camera transform if active
        if (evalCamera != null) {
            val cx = docW / 2f
            val cy = docH / 2f
            canvas.translate(evalCamera.panX + evalCamera.shakeX, evalCamera.panY + evalCamera.shakeY)
            canvas.scale(evalCamera.zoom, evalCamera.zoom, cx, cy)
            canvas.rotate(evalCamera.rotationDeg, cx, cy)
        }

        // 1. Background
        val primaryColor = parseColorInt(scene.background.primaryColorHex, Color.parseColor("#FFFDF9"))
        val secondaryColor = parseColorInt(scene.background.secondaryColorHex, Color.parseColor("#E4F1FF"))
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        when (scene.background.type) {
            BackgroundType.GRADIENT -> {
                val angleRad = scene.background.gradientAngleDeg * PI.toFloat() / 180f
                val dx = cos(angleRad) * docW * 0.5f
                val dy = sin(angleRad) * docH * 0.5f
                bgPaint.shader = LinearGradient(
                    docW / 2f - dx,
                    docH / 2f - dy,
                    docW / 2f + dx,
                    docH / 2f + dy,
                    primaryColor,
                    secondaryColor,
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, docW, docH, bgPaint)
            }
            else -> {
                bgPaint.color = primaryColor
                canvas.drawRect(0f, 0f, docW, docH, bgPaint)
            }
        }

        // 2. Background Image / Video Frame
        val bgBitmap = when (scene.background.type) {
            BackgroundType.IMAGE -> cache?.getImageBitmap(scene.background.imageUri, maxBgDim)
            BackgroundType.VIDEO -> cache?.getVideoFrameBitmap(
                videoUri = scene.background.videoUri,
                posterUri = scene.background.imageUri,
                timeMs = evaluateAtMs ?: 0L,
                videoDurationMs = scene.background.videoDurationMs,
                maxDim = maxBgDim
            )
            else -> null
        }
        var shouldRecycleBgBitmap = false
        if (bgBitmap != null && !bgBitmap.isRecycled) {
            // Note: video frames returned by getVideoFrameBitmap are newly extracted unless cached poster
            if (scene.background.type == BackgroundType.VIDEO &&
                !scene.background.videoUri.isNullOrBlank() &&
                (evaluateAtMs ?: 0L) > 0L
            ) {
                shouldRecycleBgBitmap = true
            }
            val imgW = bgBitmap.width.toFloat().coerceAtLeast(1f)
            val imgH = bgBitmap.height.toFloat().coerceAtLeast(1f)
            val fitScale = min(docW / imgW, docH / imgH)
            val dstW = imgW * fitScale
            val dstH = imgH * fitScale
            val dstLeft = (docW - dstW) / 2f
            val dstTop = (docH - dstH) / 2f
            val dstRect = RectF(dstLeft, dstTop, dstLeft + dstW, dstTop + dstH)
            val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(bgBitmap, null, dstRect, imgPaint)
        }
        if (shouldRecycleBgBitmap && bgBitmap != null && !bgBitmap.isRecycled) {
            runCatching { bgBitmap.recycle() }
        }

        // 3. Layers
        val activePosesByLayer = RigEngine.buildActivePosesByLayer(scene, activeFrame, layerPlaybackStates)
        val layerCenters = mutableMapOf<String, Pair<Float, Float>>()
        scene.orderedLayers().forEach { layer ->
            val eval = layerPlaybackStates[layer.id]
            if (!layer.visible || eval?.visible == false || eval?.hasEndedHold == true) return@forEach
            val layerFrame = eval?.activeFrame ?: activeFrame
            val b = SpatialMapGenerator.computeLayerBounds(
                layer,
                project.canvasWidth,
                project.canvasHeight,
                activePosesByLayer,
                layerFrame
            )
            if (b != null) layerCenters[layer.id] = b.centerX to b.centerY
        }

        val orderedLayers = scene.orderedLayers()
        val firstSceneFrameId = orderedFrames.firstOrNull()?.id

        orderedLayers.forEach { layer ->
            val layerEval = layerPlaybackStates[layer.id]
            if (!layer.visible || layerEval?.visible == false || layerEval?.hasEndedHold == true) return@forEach

            val layerTracks = if (evaluateAtMs != null && !project.isStaticGraphic) {
                scene.motionTracks.filter { it.targetId == layer.id }
            } else emptyList()

            val combinedMotion = if (evaluateAtMs != null && layerTracks.isNotEmpty()) {
                combineMotions(
                    layerTracks.map { tr ->
                        MotionEvaluator.evaluateTrack(
                            track = tr,
                            timeMs = evaluateAtMs,
                            canvasWidth = project.canvasWidth,
                            canvasHeight = project.canvasHeight,
                            targetCenters = layerCenters,
                            selfCenter = layerCenters[layer.id]
                        )
                    }
                )
            } else EvaluatedMotion()

            val center = layerCenters[layer.id] ?: (docW / 2f to docH / 2f)

            val morphEval = if (evaluateAtMs != null && !project.isStaticGraphic) {
                layerTracks.firstOrNull { it.actionType == MotionActionType.MORPH }?.let { tr ->
                    MotionEvaluator.evaluateTrack(tr, evaluateAtMs, project.canvasWidth, project.canvasHeight)
                }
            } else null

            val particleEval = if (evaluateAtMs != null && !project.isStaticGraphic) {
                layerTracks.firstOrNull { it.actionType == MotionActionType.PARTICLES }?.let { tr ->
                    MotionEvaluator.evaluateTrack(tr, evaluateAtMs, project.canvasWidth, project.canvasHeight)
                }
            } else null

            val layerAlpha = (layer.opacity * combinedMotion.opacity).coerceIn(0f, 1f)
            if (layerAlpha > 0.005f) {
                canvas.save()
                canvas.clipRect(0f, 0f, docW, docH)
                canvas.translate(combinedMotion.offsetX, combinedMotion.offsetY)
                canvas.rotate(combinedMotion.rotationDeg, center.first, center.second)
                canvas.scale(combinedMotion.scaleX, combinedMotion.scaleY, center.first, center.second)

                val isStaticLayer = layer.effectiveIsStatic
                val layerActiveFrame = if (layerEval != null) layerEval.activeFrame else activeFrame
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

                if (morphEval != null && morphEval.morphPoints.isNotEmpty()) {
                    val mPath = Path().apply {
                        morphEval.morphPoints.forEachIndexed { idx, pt ->
                            if (idx == 0) moveTo(pt.first, pt.second) else lineTo(pt.first, pt.second)
                        }
                        close()
                    }
                    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.FILL
                        color = applyAlpha(parseColorInt(morphEval.morphColorHex, Color.parseColor("#4EA8FF")), layerAlpha)
                    }
                    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 6f
                        color = applyAlpha(Color.parseColor("#22242C"), layerAlpha)
                    }
                    canvas.drawPath(mPath, fillPaint)
                    canvas.drawPath(mPath, strokePaint)
                } else {
                    deformedShapes.forEach { drawShapeOnCanvas(canvas, it, layerAlpha) }
                }

                deformedStrokes.forEach { drawStrokeOnCanvas(canvas, it, layerAlpha) }
                deformedFrameShapes.forEach { drawShapeOnCanvas(canvas, it, layerAlpha) }
                deformedFrameStrokes.forEach { drawStrokeOnCanvas(canvas, it, layerAlpha) }
                deformedTexts.forEach { drawTextOnCanvas(canvas, it, layerAlpha, evaluateAtMs) }

                canvas.restore()
            }

            if (particleEval != null && particleEval.particles.isNotEmpty()) {
                val trackCfg = layerTracks.firstOrNull { it.actionType == MotionActionType.PARTICLES }?.particleConfig
                val basePColor = parseColorInt(trackCfg?.colorHex, Color.parseColor("#FFD15C"))
                val pPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                particleEval.particles.forEachIndexed { idx, p ->
                    val alpha = (p.alpha * layer.opacity).coerceIn(0f, 1f)
                    pPaint.color = applyAlpha(basePColor, alpha)
                    if (p.vx != 0f || p.vy != 0f) {
                        pPaint.style = Paint.Style.STROKE
                        pPaint.strokeCap = Paint.Cap.ROUND
                        pPaint.strokeWidth = p.radius.coerceIn(2f, 5f)
                        canvas.drawLine(p.x, p.y, p.x + p.vx, p.y + p.vy, pPaint)
                    } else if (p.isLeaf) {
                        pPaint.style = Paint.Style.FILL
                        canvas.save()
                        canvas.rotate((idx * 37f) % 360f, p.x, p.y)
                        val rect = RectF(
                            p.x - p.radius,
                            p.y - p.radius * 0.55f,
                            p.x + p.radius,
                            p.y + p.radius * 0.55f
                        )
                        canvas.drawOval(rect, pPaint)
                        canvas.restore()
                    } else {
                        pPaint.style = Paint.Style.FILL
                        canvas.drawCircle(p.x, p.y, p.radius.coerceAtLeast(2f), pPaint)
                    }
                }
            }
        }

        canvas.restore()
    }

    private fun drawStrokeOnCanvas(
        canvas: Canvas,
        stroke: DrawingStroke,
        layerAlpha: Float
    ) {
        if (stroke.points.isEmpty()) return
        val alpha = (stroke.opacity * layerAlpha).coerceIn(0f, 1f)
        if (alpha <= 0.005f) return

        val widthMultiplier = when (stroke.tool) {
            DrawingTool.PENCIL -> 0.8f
            DrawingTool.PEN -> 1.0f
            DrawingTool.BRUSH -> 1.55f
            else -> 1.0f
        }
        val effectiveWidth = (stroke.strokeWidth * widthMultiplier).coerceAtLeast(1.5f)
        val baseColor = applyAlpha(parseColorInt(stroke.colorHex, Color.parseColor("#22242C")), alpha)

        if (stroke.isFilledLoop && !stroke.fillColorHex.isNullOrBlank() && stroke.points.size >= 3) {
            val fillPath = Path().apply {
                stroke.points.forEachIndexed { idx, p ->
                    if (idx == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                }
                close()
            }
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = applyAlpha(parseColorInt(stroke.fillColorHex, Color.TRANSPARENT), alpha)
            }
            canvas.drawPath(fillPath, fillPaint)
        }

        if (stroke.points.size == 1) {
            val p = stroke.points.first()
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = baseColor
            }
            canvas.drawCircle(p.x, p.y, effectiveWidth * 0.5f * p.pressure, dotPaint)
        } else {
            val path = Path().apply {
                moveTo(stroke.points[0].x, stroke.points[0].y)
                for (i in 1 until stroke.points.size) {
                    val prev = stroke.points[i - 1]
                    val curr = stroke.points[i]
                    val midX = (prev.x + curr.x) / 2f
                    val midY = (prev.y + curr.y) / 2f
                    quadTo(prev.x, prev.y, midX, midY)
                }
                val last = stroke.points.last()
                lineTo(last.x, last.y)
            }
            val avgPressure = stroke.points.map { it.pressure }.average().toFloat().coerceIn(0.6f, 1.4f)
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = effectiveWidth * avgPressure
                color = baseColor
            }
            canvas.drawPath(path, strokePaint)
        }
    }

    private fun drawShapeOnCanvas(
        canvas: Canvas,
        shape: SceneShape,
        layerAlpha: Float
    ) {
        val alpha = (shape.opacity * layerAlpha).coerceIn(0f, 1f)
        if (alpha <= 0.005f) return

        val strokeColor = applyAlpha(parseColorInt(shape.strokeColorHex, Color.parseColor("#22242C")), alpha)
        val fillColor = shape.fillColorHex?.let { applyAlpha(parseColorInt(it, Color.TRANSPARENT), alpha) }
        val cx = shape.x + shape.width / 2f
        val cy = shape.y + shape.height / 2f

        canvas.save()
        canvas.rotate(shape.rotationDeg, cx, cy)
        val left = min(shape.x, shape.x + shape.width)
        val top = min(shape.y, shape.y + shape.height)
        val w = abs(shape.width).coerceAtLeast(4f)
        val h = abs(shape.height).coerceAtLeast(4f)
        val rect = RectF(left, top, left + w, top + h)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            if (fillColor != null) color = fillColor
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = shape.strokeWidth
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = strokeColor
        }

        when (shape.shapeType) {
            ShapeType.RECTANGLE -> {
                if (shape.filled && fillColor != null) {
                    canvas.drawRoundRect(rect, 12f, 12f, fillPaint)
                }
                if (shape.strokeWidth > 0.05f) {
                    canvas.drawRoundRect(rect, 12f, 12f, strokePaint)
                }
            }
            ShapeType.ELLIPSE -> {
                if (shape.filled && fillColor != null) {
                    canvas.drawOval(rect, fillPaint)
                }
                if (shape.strokeWidth > 0.05f) {
                    canvas.drawOval(rect, strokePaint)
                }
            }
            ShapeType.LINE -> {
                strokePaint.strokeWidth = shape.strokeWidth.coerceAtLeast(1f)
                canvas.drawLine(shape.x, shape.y, shape.x + shape.width, shape.y + shape.height, strokePaint)
            }
            ShapeType.ARROW -> {
                val endX = shape.x + shape.width
                val endY = shape.y + shape.height
                canvas.drawLine(shape.x, shape.y, endX, endY, strokePaint)
                val angle = atan2(endY - shape.y, endX - shape.x)
                val headLen = (shape.strokeWidth * 3.5f).coerceIn(22f, 54f)
                val p1x = endX - headLen * cos(angle - 0.5f)
                val p1y = endY - headLen * sin(angle - 0.5f)
                val p2x = endX - headLen * cos(angle + 0.5f)
                val p2y = endY - headLen * sin(angle + 0.5f)
                canvas.drawLine(endX, endY, p1x, p1y, strokePaint)
                canvas.drawLine(endX, endY, p2x, p2y, strokePaint)
            }
            ShapeType.POLYGON -> {
                val poly = MotionEvaluator.sampleShapePolygon(ShapeType.POLYGON, cx, cy, w, h, 5)
                val path = Path().apply {
                    poly.forEachIndexed { i, pt ->
                        if (i == 0) moveTo(pt.first, pt.second) else lineTo(pt.first, pt.second)
                    }
                    close()
                }
                if (shape.filled && fillColor != null) canvas.drawPath(path, fillPaint)
                if (shape.strokeWidth > 0.05f) canvas.drawPath(path, strokePaint)
            }
        }
        canvas.restore()
    }

    private fun drawTextOnCanvas(
        canvas: Canvas,
        item: SceneText,
        layerAlpha: Float,
        animateAtMs: Long?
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

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = applyAlpha(parseColorInt(item.colorHex, Color.parseColor("#22242C")), alpha)
            textSize = item.fontSizeSp.coerceAtLeast(8f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val lines = displayText.split("\n")
        val maxLineWidth = lines.maxOfOrNull { line -> textPaint.measureText(line) }
            ?.coerceAtLeast(1f) ?: 1f
        val layoutWidth = (maxLineWidth + 8f).roundToInt().coerceAtLeast(1)
        val staticLayout = StaticLayout.Builder
            .obtain(displayText, 0, displayText.length, textPaint, layoutWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .build()

        val textHeight = staticLayout.height.toFloat().coerceAtLeast(item.fontSizeSp)
        val pivotX = item.x + maxLineWidth / 2f
        val pivotY = item.y - textHeight * 0.2f

        canvas.save()
        canvas.translate(0f, animOffsetY)
        canvas.rotate(item.rotationDeg, item.x, item.y)
        canvas.scale(animScale, animScale, pivotX, pivotY)
        canvas.translate(item.x, item.y - textHeight * 0.7f)
        staticLayout.draw(canvas)
        canvas.restore()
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
        return EvaluatedMotion(
            offsetX = ox,
            offsetY = oy,
            rotationDeg = rot,
            scaleX = sx,
            scaleY = sy,
            opacity = op
        )
    }

    private fun parseColorInt(hex: String?, fallback: Int): Int {
        if (hex.isNullOrBlank()) return fallback
        return runCatching { Color.parseColor(hex.trim()) }.getOrDefault(fallback)
    }

    private fun applyAlpha(color: Int, alpha: Float): Int {
        val baseA = Color.alpha(color) / 255f
        val finalA = (baseA * alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        return Color.argb(finalA, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun decodeImageBitmap(context: Context, imageUri: String, maxDim: Int): Bitmap? {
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
            while (max(srcW / sampleSize, srcH / sampleSize) > maxDim) {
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

            if (rotationDeg != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDeg) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }
        }.getOrNull()
    }

    private fun openVideoRetriever(context: Context, videoUri: String): MediaMetadataRetriever? {
        val retriever = MediaMetadataRetriever()
        val parsed = Uri.parse(videoUri)
        val ok = if (parsed.scheme == "file" || parsed.scheme.isNullOrBlank()) {
            val f = File(parsed.path ?: videoUri)
            if (f.exists()) runCatching { retriever.setDataSource(f.absolutePath); true }.getOrDefault(false) else false
        } else {
            runCatching { retriever.setDataSource(context, parsed); true }.getOrDefault(false)
        }
        return if (ok) retriever else {
            runCatching { retriever.release() }
            null
        }
    }
}

object MediaExporter {

    fun sanitizeFileStem(name: String): String {
        val cleaned = name.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
        return cleaned.ifBlank { "framepilot-export" }
    }

    fun exportSceneImageBytes(
        context: Context,
        project: FramePilotProject,
        sceneIndex: Int = 0,
        timeMs: Long? = null,
        format: ImageExportFormat = ImageExportFormat.PNG,
        resolutionPreset: ExportResolutionPreset = ExportResolutionPreset.ORIGINAL
    ): ByteArray {
        val orderedScenes = project.scenes.sortedBy { it.orderIndex }
        val scene = orderedScenes.getOrNull(sceneIndex) ?: orderedScenes.firstOrNull()
            ?: error("Project contains no scenes to export")
        val bitmap = ProjectMediaRenderer.renderSceneToBitmap(
            context = context,
            project = project,
            scene = scene,
            timeMs = timeMs,
            maxLongEdgePx = resolutionPreset.maxLongEdgePx,
            alignForVideo = false
        )
        return try {
            ByteArrayOutputStream().use { baos ->
                bitmap.compress(format.compressFormat, format.quality, baos)
                baos.toByteArray()
            }
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    fun exportAllSlidesZipBytes(
        context: Context,
        project: FramePilotProject,
        format: ImageExportFormat = ImageExportFormat.PNG,
        resolutionPreset: ExportResolutionPreset = ExportResolutionPreset.ORIGINAL
    ): ByteArray {
        val orderedScenes = project.scenes.sortedBy { it.orderIndex }
        val cache = ProjectMediaRenderer.MediaAssetCache(context)
        return try {
            val baos = ByteArrayOutputStream()
            ZipOutputStream(baos).use { zos ->
                orderedScenes.forEachIndexed { idx, scene ->
                    val bitmap = ProjectMediaRenderer.renderSceneToBitmap(
                        context = context,
                        project = project,
                        scene = scene,
                        timeMs = null,
                        maxLongEdgePx = resolutionPreset.maxLongEdgePx,
                        alignForVideo = false,
                        cache = cache
                    )
                    try {
                        val prefix = if (project.isStaticGraphic) "slide" else "scene"
                        val entryName = "${prefix}_${String.format("%02d", idx + 1)}_${sanitizeFileStem(scene.name)}.${format.ext}"
                        zos.putNextEntry(ZipEntry(entryName))
                        bitmap.compress(format.compressFormat, format.quality, zos)
                        zos.closeEntry()
                    } finally {
                        if (!bitmap.isRecycled) bitmap.recycle()
                    }
                }
            }
            baos.toByteArray()
        } finally {
            cache.release()
        }
    }

    /**
     * Computes total duration and per-scene duration slots for video export.
     */
    fun computeVideoDurationMs(
        project: FramePilotProject,
        staticSlideDurationMs: Long = 3000L
    ): Long {
        val ordered = project.scenes.sortedBy { it.orderIndex }
        if (ordered.isEmpty()) return 1000L
        return if (project.isStaticGraphic) {
            ordered.size * staticSlideDurationMs.coerceIn(1000L, 10000L)
        } else {
            ordered.sumOf { it.effectiveDurationMs(project.fps) }.coerceAtLeast(500L)
        }
    }

    suspend fun exportVideoToFile(
        context: Context,
        project: FramePilotProject,
        outputFile: File,
        resolutionPreset: ExportResolutionPreset = ExportResolutionPreset.HD_1080,
        staticSlideDurationMs: Long = 3000L,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.Default) {
        runCatching {
            val orderedScenes = project.scenes.sortedBy { it.orderIndex }
            require(orderedScenes.isNotEmpty()) { "Project contains no scenes to export" }

            // Cap video encoding max edge at 1080p when ORIGINAL is chosen for high-res canvas reliability
            val targetMaxEdge = resolutionPreset.maxLongEdgePx ?: 1080
            val (videoW, videoH) = ProjectMediaRenderer.computeOutputDimensions(
                docWidth = project.canvasWidth,
                docHeight = project.canvasHeight,
                maxLongEdgePx = targetMaxEdge,
                alignForVideo = true
            )
            val fps = if (project.isStaticGraphic) 12 else project.fps.coerceIn(12, 30)

            val sceneSlots = orderedScenes.map { sc ->
                val durMs = if (project.isStaticGraphic) {
                    staticSlideDurationMs.coerceIn(1000L, 10000L)
                } else {
                    sc.effectiveDurationMs(fps)
                }
                sc to durMs
            }
            val totalDurationMs = sceneSlots.sumOf { it.second }.coerceAtLeast(500L)
            val totalFrames = ((totalDurationMs * fps) / 1000.0).roundToInt().coerceAtLeast(1)

            outputFile.parentFile?.mkdirs()
            if (outputFile.exists()) outputFile.delete()

            val bitRate = (videoW * videoH * 4).coerceIn(1_800_000, 10_000_000)
            val mediaFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, videoW, videoH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                }
            }

            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            var muxer: MediaMuxer? = null
            var inputSurface: android.view.Surface? = null
            var muxerStarted = false
            var trackIndex = -1
            val cache = ProjectMediaRenderer.MediaAssetCache(context)
            val frameBitmap = Bitmap.createBitmap(videoW, videoH, Bitmap.Config.ARGB_8888)
            val frameCanvas = Canvas(frameBitmap)

            try {
                encoder.configure(mediaFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                inputSurface = encoder.createInputSurface()
                encoder.start()
                muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

                val bufferInfo = MediaCodec.BufferInfo()
                var outputFrameIndex = 0L

                fun drainEncoder(endOfStream: Boolean) {
                    if (endOfStream) {
                        encoder.signalEndOfInputStream()
                    }
                    while (true) {
                        val status = encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                        if (status == MediaCodec.INFO_TRY_AGAIN_LATER) {
                            if (!endOfStream) break
                        } else if (status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                            check(!muxerStarted) { "MediaFormat changed twice" }
                            trackIndex = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        } else if (status >= 0) {
                            val encodedData = encoder.getOutputBuffer(status)
                                ?: error("Encoder output buffer $status was null")
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                bufferInfo.size = 0
                            }
                            if (bufferInfo.size != 0) {
                                check(muxerStarted) { "Muxer has not started" }
                                encodedData.position(bufferInfo.offset)
                                encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                val ptsUs = (outputFrameIndex * 1_000_000L) / fps
                                val muxInfo = MediaCodec.BufferInfo().apply {
                                    set(bufferInfo.offset, bufferInfo.size, ptsUs, bufferInfo.flags)
                                }
                                muxer.writeSampleData(trackIndex, encodedData, muxInfo)
                                outputFrameIndex++
                            }
                            encoder.releaseOutputBuffer(status, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                break
                            }
                        }
                    }
                }

                for (frameIdx in 0 until totalFrames) {
                    if (!coroutineContext.isActive) {
                        error("Video export cancelled")
                    }
                    val globalTimeMs = (frameIdx * 1000L) / fps
                    var accumMs = 0L
                    var activeScene = sceneSlots.last().first
                    var localTimeMs = 0L
                    for ((sc, dur) in sceneSlots) {
                        if (globalTimeMs < accumMs + dur || sc == sceneSlots.last().first) {
                            activeScene = sc
                            localTimeMs = (globalTimeMs - accumMs).coerceAtLeast(0L)
                            break
                        }
                        accumMs += dur
                    }

                    ProjectMediaRenderer.drawSceneOnCanvas(
                        canvas = frameCanvas,
                        outWidth = videoW,
                        outHeight = videoH,
                        project = project,
                        scene = activeScene,
                        timeMs = if (project.isStaticGraphic) null else localTimeMs,
                        cache = cache
                    )

                    val surfaceCanvas = inputSurface.lockCanvas(null)
                    try {
                        surfaceCanvas.drawBitmap(frameBitmap, 0f, 0f, null)
                    } finally {
                        inputSurface.unlockCanvasAndPost(surfaceCanvas)
                    }

                    drainEncoder(endOfStream = false)

                    val progress = ((frameIdx + 1).toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f)
                    onProgress(progress, "Encoding frame ${frameIdx + 1} / $totalFrames")
                }

                drainEncoder(endOfStream = true)
                onProgress(1f, "Finalizing MP4...")
                outputFile
            } finally {
                if (!frameBitmap.isRecycled) runCatching { frameBitmap.recycle() }
                cache.release()
                runCatching { encoder.stop() }
                runCatching { encoder.release() }
                runCatching { inputSurface?.release() }
                if (muxerStarted) runCatching { muxer?.stop() }
                runCatching { muxer?.release() }
            }
        }
    }
}
