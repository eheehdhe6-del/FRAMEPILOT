package com.example.engine

import com.example.domain.model.AnimationFrame
import com.example.domain.model.DrawingStroke
import com.example.domain.model.FramePilotProject
import com.example.domain.model.Layer
import com.example.domain.model.Scene
import com.example.domain.model.SceneShape
import com.example.domain.model.SceneText
import com.example.domain.model.ShapeType
import com.example.domain.model.SkeletonPose
import com.example.domain.model.StrokePoint
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class MissingInfoWarning(
    val severity: String,
    val targetId: String,
    val targetName: String,
    val message: String
)

object SpatialMapGenerator {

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

    private val LAYER_DRAW_SYMBOLS = charArrayOf('#', '*', '+', '%', '&', 'X', 'W', 'M', 'K', 'Z')

    fun collectWarnings(project: FramePilotProject): List<MissingInfoWarning> {
        val warnings = mutableListOf<MissingInfoWarning>()
        project.scenes.sortedBy { it.orderIndex }.forEachIndexed { sIdx, scene ->
            val unitLabel = if (project.isStaticGraphic) "Slide" else "Scene"
            val sceneTag = "$unitLabel ${sIdx + 1} (${scene.name})"
            if (scene.background.environmentDescription.isBlank() &&
                scene.background.elementsDescription.isEmpty()
            ) {
                warnings.add(
                    MissingInfoWarning(
                        severity = "WARNING",
                        targetId = scene.id,
                        targetName = "$sceneTag Background",
                        message = "Background environment has no description; text-only AI knows color/type (${scene.background.type}) only."
                    )
                )
            }
            scene.orderedLayers().forEach { layer ->
                val hasContent = layer.sceneStrokes.isNotEmpty() ||
                    layer.sceneShapes.isNotEmpty() ||
                    layer.sceneTexts.isNotEmpty() ||
                    scene.frames.any {
                        !it.layerDrawings[layer.id].isNullOrEmpty() || !it.layerShapes[layer.id].isNullOrEmpty()
                    }
                if (hasContent && layer.semantic.isUnlabelled()) {
                    warnings.add(
                        MissingInfoWarning(
                            severity = "UNLABELLED",
                            targetId = layer.id,
                            targetName = "$sceneTag -> Layer '${layer.name}'",
                            message = "Layer contains visual geometry but has no creator description. Marked explicitly as unlabelled."
                        )
                    )
                }
                val unlabelledStrokes = layer.sceneStrokes.count { it.semanticLabel.isNullOrBlank() }
                if (unlabelledStrokes > 0 && layer.semantic.isUnlabelled()) {
                    warnings.add(
                        MissingInfoWarning(
                            severity = "UNLABELLED",
                            targetId = layer.id,
                            targetName = "$sceneTag -> Layer '${layer.name}' strokes",
                            message = "$unlabelledStrokes scene stroke(s) have no individual or layer semantic label (marked unlabelled)."
                        )
                    )
                }
            }
        }
        return warnings
    }

    fun generateSceneSpatialMap(
        project: FramePilotProject,
        scene: Scene,
        sketchAsDirectionOnly: Boolean = project.exportSketchAsDirectionOnly,
        externalStyleGuideNote: String = project.exportStyleGuideNote
    ): String {
        val sb = StringBuilder()
        val w = project.canvasWidth
        val h = project.canvasHeight
        val orderedLayers = scene.orderedLayers()

        sb.appendLine("# ${if (project.isStaticGraphic) "Static Layout & Spatial Coordinate Map" else "Spatial Coordinate Map"} — ${scene.name}")
        sb.appendLine()
        val firstFrame = TimelineEngine.normalizeOrder(scene.frames).firstOrNull()
        val tick1States = TimelineEngine.evaluateSceneLayersAtTick(scene, 1)
        val activePosesByLayer = RigEngine.buildActivePosesByLayer(scene, firstFrame, tick1States)

        sb.append(
            buildPlainEnglishSceneSummary(
                project = project,
                scene = scene,
                firstFrame = firstFrame,
                activePosesByLayer = activePosesByLayer,
                sketchAsDirectionOnly = sketchAsDirectionOnly,
                externalStyleGuideNote = externalStyleGuideNote
            )
        )
        sb.appendLine()

        sb.appendLine("- **Project**: ${project.name} (`${project.id}`)")
        if (project.isStaticGraphic) {
            sb.appendLine("- **Deliverable Type**: **MULTI-PAGE STATIC GRAPHIC / SLIDE DECK (NOT a video, reel, or animation)**")
            sb.appendLine("- **Mode**: Multi-Slide Static Graphic / Quick Sketch")
            sb.appendLine("- **Slide ID**: `${scene.id}` (Slide #${scene.orderIndex + 1} of ${project.scenes.size})")
        } else {
            sb.appendLine("- **Scene ID**: `${scene.id}` (Order #${scene.orderIndex + 1})")
        }
        sb.appendLine("- **Canvas Dimensions**: ${w}px × ${h}px (Aspect Ratio: ${project.aspectRatioLabel})")
        if (!project.isStaticGraphic) {
            sb.appendLine("- **Frame Rate**: ${project.fps} FPS | **Effective Duration**: ${scene.effectiveDurationMs(project.fps)} ms")
        } else if (project.creativeBrief.isNotBlank()) {
            sb.appendLine("- **Creator Design Brief**: ${project.creativeBrief}")
        }
        sb.appendLine("- **Coordinate Convention**: Origin `(0, 0)` at **TOP-LEFT**. `+X` increases **RIGHT** (`0..$w`, norm `0.0..1.0`). `+Y` increases **DOWNWARD** (`0..$h`, norm `0.0..1.0`).")
        sb.appendLine("- **Semantic Honesty Rule**: FramePilot does NOT invent object recognition. Any stroke or layer without a creator-authored description is explicitly marked `unlabelled`, while its exact geometric shape, dimensions, color, and polyline path are fully preserved.")
        if (sketchAsDirectionOnly) {
            val styleDirective = externalStyleGuideNote.trim()
            val styleSuffix = if (styleDirective.isNotBlank()) " Target style / skill.md: `$styleDirective`." else ""
            if (project.isStaticGraphic) {
                sb.appendLine("- **Art Direction Rule (Direction Only)**: Rough strokes and basic shapes are **spatial layout, visual hierarchy, and markup direction only**—never treat their sketch roughness as the final visual craft. Follow the user's `skill.md` or polished graphic design direction instead.$styleSuffix")
            } else {
                sb.appendLine("- **Art Direction Rule (Direction Only)**: Rough strokes, simple shapes, and 2D stickman skeletons are **spatial, pose, and motion direction only**—never treat their sketch simplicity as the final rendering style. Follow the user's `skill.md` or polished production art direction instead.$styleSuffix")
            }
        } else {
            sb.appendLine("- **Art Direction Rule (Faithful Sketch Mode)**: Closely preserve the drawn strokes, shapes, and visual simplicity.")
        }
        sb.appendLine()

        // Background section
        sb.appendLine("## 1. Background & Environment")
        sb.appendLine("- **Type**: ${scene.background.type.label}")
        sb.appendLine("- **Primary Color**: `${scene.background.primaryColorHex}` | **Secondary Color**: `${scene.background.secondaryColorHex}`")
        if (!scene.background.videoUri.isNullOrBlank()) {
            val durInfo = if (scene.background.videoDurationMs > 0L) " (${scene.background.videoDurationMs}ms)" else ""
            sb.appendLine("- **Imported Reference Video**: `${scene.background.videoUri}`$durInfo (sketches and annotations sit on top of this video)")
        }
        if (!scene.background.imageUri.isNullOrBlank()) {
            val label = if (!scene.background.videoUri.isNullOrBlank()) "Extracted Video Poster Frame" else "Imported Base Image / Photo"
            sb.appendLine("- **$label**: `${scene.background.imageUri}` (sketches and annotations sit on top of this visual)")
        }
        if (scene.background.textureNote.isNotBlank()) {
            sb.appendLine("- **Texture / Atmosphere**: ${scene.background.textureNote}")
        }
        val envDesc = scene.background.environmentDescription.ifBlank { "unlabelled (no environment description provided)" }
        sb.appendLine("- **Environment Description**: $envDesc")
        if (scene.background.elementsDescription.isNotEmpty()) {
            sb.appendLine("- **Background Elements**:")
            scene.background.elementsDescription.forEach { el ->
                sb.appendLine("  - $el")
            }
        }
        sb.appendLine()

        // True 2D Visual ASCII Render (rasterized strokes, shapes, poses, text)
        sb.appendLine("## 2. 2D Visual Canvas Render (Text-Only AI Sight)")
        sb.appendLine("> Rasterized directly from visible strokes, shapes, 2D stickman skeletons, and text positions so non-vision AI models can see the exact visual layout and silhouettes.")
        sb.appendLine()
        sb.appendLine("```text")
        sb.appendLine(buildVisualAsciiCanvas(w, h, orderedLayers, firstFrame, tick1States))
        sb.appendLine("```")
        sb.appendLine()

        // Z-order and Depth Relationships
        sb.appendLine("## 3. Layer Order (Back-to-Front Z-Order) & Exact Visual Geometry")
        if (orderedLayers.isEmpty()) {
            sb.appendLine("_No layers in scene._")
        } else {
            orderedLayers.forEachIndexed { zIdx, layer ->
                appendLayerVisualDetails(
                    sb = sb,
                    project = project,
                    orderedLayers = orderedLayers,
                    zIdx = zIdx,
                    layer = layer,
                    activePosesByLayer = activePosesByLayer,
                    scene = scene
                )
            }
        }
        return sb.toString()
    }

    fun appendLayerVisualDetails(
        sb: StringBuilder,
        project: FramePilotProject,
        orderedLayers: List<Layer>,
        zIdx: Int,
        layer: Layer,
        maxPolylinePts: Int = 14,
        activePosesByLayer: Map<String, SkeletonPose> = emptyMap(),
        scene: Scene? = null
    ) {
        val w = project.canvasWidth
        val h = project.canvasHeight
        val effectivePoses = if (activePosesByLayer.isNotEmpty()) {
            activePosesByLayer
        } else {
            orderedLayers.mapNotNull { l -> l.skeletonPose?.let { l.id to it } }.toMap()
        }
        val groupNames = layer.groups.associate { it.id to it.name }
        val label = layer.semantic.displayLabel("unlabelled")
        sb.appendLine("### Z=$zIdx — ${layer.name} [${layer.category.label}] (`${layer.id}`)")
        sb.appendLine("- **Visibility**: ${layer.visible} | **Locked**: ${layer.locked} | **Opacity**: ${fmt(layer.opacity)}")
        if (!project.isStaticGraphic) {
            if (layer.effectiveIsStatic) {
                val holdDesc = if (layer.holdFrames > 0) {
                    "Static Hold (${layer.holdFrames} frames independent of other layers)"
                } else {
                    val sceneTicks = scene?.totalExposureTicks()?.coerceAtLeast(1) ?: 1
                    "Static (Holds entire scene: $sceneTicks frames)"
                }
                sb.appendLine("- **Independent Layer Timing**: $holdDesc")
            } else if (scene != null) {
                val ranges = TimelineEngine.calculateLayerFrameRanges(scene, layer.id)
                val layerTotal = scene.layerExposureTicks(layer.id)
                val rangeSummary = ranges.joinToString(", ") {
                    val endSuffix = if (it.exposure > 1) "..${it.endTick}" else ""
                    "Cel ${it.visibleFrameNumber}: f${it.startTick}$endSuffix (${it.exposure}f)"
                }
                sb.appendLine("- **Independent Layer Timing**: Animated ($layerTotal frames total — $rangeSummary; clears automatically after hold ends)")
            }
        }
        sb.appendLine("- **Creator Label (What is this?)**: $label")
        if (layer.semantic.represents.isNotBlank()) {
            sb.appendLine("- **Represents**: ${layer.semantic.represents}")
        }
        if (layer.semantic.whatIsItDoing.isNotBlank()) {
            val labelKey = if (project.isStaticGraphic) "Role in Design / Layout" else "Action / State"
            sb.appendLine("- **$labelKey**: ${layer.semantic.whatIsItDoing}")
        }
        if (layer.semantic.whereLocated.isNotBlank()) {
            sb.appendLine("- **Creator Location Note**: ${layer.semantic.whereLocated}")
        }
        val behindLayer = orderedLayers.getOrNull(zIdx - 1)?.name ?: "Background"
        val frontLayer = orderedLayers.getOrNull(zIdx + 1)?.name ?: "Topmost (nothing in front)"
        sb.appendLine("- **Depth Relationship**: Behind = ${layer.semantic.behind.ifBlank { behindLayer }}; In Front = ${layer.semantic.inFrontOf.ifBlank { frontLayer }}")
        if (!project.isStaticGraphic) {
            if (layer.semantic.howShouldItMove.isNotBlank()) {
                sb.appendLine("- **Intended Movement**: ${layer.semantic.howShouldItMove}")
            }
            if (layer.semantic.whatShouldHappenNext.isNotBlank()) {
                sb.appendLine("- **What Happens Next**: ${layer.semantic.whatShouldHappenNext}")
            }
        }
        if (layer.groups.isNotEmpty()) {
            sb.appendLine("- **Element Groups (${layer.groups.size})**: " + layer.groups.joinToString(", ") { "${it.name} (`${it.id}`)" })
        }

        val firstSceneFrame = scene?.orderedFrames()?.firstOrNull()
        val bbox = computeLayerBounds(layer, w, h, effectivePoses, firstSceneFrame)
        if (bbox != null) {
            val region = describeRegion(bbox.centerX, bbox.centerY, w, h)
            val pctPos = describePercentCoords(bbox.centerX, bbox.centerY, w, h)
            sb.appendLine("- **Where & Size**: $region ($pctPos), size=(${fmt(bbox.maxX - bbox.minX)}×${fmt(bbox.maxY - bbox.minY)}px)")
            sb.appendLine("- **Exact Bounding Box**: x=[${fmt(bbox.minX)}..${fmt(bbox.maxX)}] (norm ${fmt(bbox.minX / w)}..${fmt(bbox.maxX / w)}), y=[${fmt(bbox.minY)}..${fmt(bbox.maxY)}] (norm ${fmt(bbox.minY / h)}..${fmt(bbox.maxY / h)}), center=(${fmt(bbox.centerX)}, ${fmt(bbox.centerY)})")
        }

        if (layer.sceneShapes.isNotEmpty()) {
            sb.appendLine("- **Shapes (${layer.sceneShapes.size})**:")
            layer.sceneShapes.forEach { s ->
                val targetPose = RigEngine.resolveTargetPose(s.rigAttachment, layer.id, effectivePoses)
                val deformed = RigEngine.deformShape(s, targetPose)
                sb.appendLine("  - " + summarizeShape(deformed, w, h, groupNames))
            }
        }
        if (layer.sceneTexts.isNotEmpty()) {
            sb.appendLine("- **Typography Elements (${layer.sceneTexts.size})**:")
            layer.sceneTexts.forEach { t ->
                val targetPose = RigEngine.resolveTargetPose(t.rigAttachment, layer.id, effectivePoses)
                val deformed = RigEngine.deformText(t, targetPose)
                sb.appendLine("  - " + summarizeText(deformed, w, h, groupNames))
            }
        }
        val activePose = effectivePoses[layer.id] ?: layer.skeletonPose
        if (activePose != null) {
            sb.appendLine("- **2D Pose Keyframe (`${activePose.name}`)**: ${activePose.note.ifBlank { "No pose note" }}")
            sb.appendLine("  - Bones: `head-neck-chest-hip`, `neck-leftShoulder-leftElbow-leftHand`, `neck-rightShoulder-rightElbow-rightHand`, `hip-leftKnee-leftFoot`, `hip-rightKnee-rightFoot`")
            activePose.joints.entries.sortedBy { it.key }.forEach { (joint, pt) ->
                sb.appendLine("  - `$joint`: (${fmt(pt.x)}, ${fmt(pt.y)}) norm=(${fmt(pt.x / w)}, ${fmt(pt.y / h)})")
            }
        }
        if (layer.sceneStrokes.isNotEmpty()) {
            sb.appendLine("- **Stroke Catalogue (${layer.sceneStrokes.size} strokes)**:")
            layer.sceneStrokes.forEach { st ->
                val targetPose = RigEngine.resolveTargetPose(st.rigAttachment, layer.id, effectivePoses)
                val deformed = RigEngine.deformStroke(st, targetPose, w, h)
                sb.appendLine("  - " + summarizeStroke(deformed, w, h, maxPolylinePts, groupNames))
            }
        }
        sb.appendLine()
    }

    fun summarizeShape(
        shape: SceneShape,
        w: Int,
        h: Int,
        groupNames: Map<String, String> = emptyMap()
    ): String {
        val label = shape.semantic.displayLabel("unlabelled")
        val cx = shape.x + shape.width / 2f
        val cy = shape.y + shape.height / 2f
        val region = describeRegion(cx, cy, w, h)
        val pctPos = describePercentCoords(cx, cy, w, h)
        val fillStr = if (shape.filled && !shape.fillColorHex.isNullOrBlank()) shape.fillColorHex else "none"
        val groupStr = shape.groupId?.let { gid -> " group=\"${groupNames[gid] ?: gid}\"" }.orEmpty()
        val rigStr = shape.rigAttachment?.let { att -> " rigBone=`${RigEngine.displayBoneLabel(att)}`" }.orEmpty()
        return "`${shape.id}` **${shape.shapeType.name}**: where=$region ($pctPos), pos=(${fmt(shape.x)}, ${fmt(shape.y)}), size=(${fmt(shape.width)}×${fmt(shape.height)}px), center=(${fmt(cx)}, ${fmt(cy)}) norm=(${fmt(cx / w)}, ${fmt(cy / h)}), rot=${fmt(shape.rotationDeg)}°, stroke=`${shape.strokeColorHex}` width=${fmt(shape.strokeWidth)}, fill=`$fillStr`, opacity=${fmt(shape.opacity)}$groupStr$rigStr, label=$label"
    }

    fun summarizeText(
        text: SceneText,
        w: Int,
        h: Int,
        groupNames: Map<String, String> = emptyMap()
    ): String {
        val region = describeRegion(text.x, text.y, w, h)
        val pctPos = describePercentCoords(text.x, text.y, w, h)
        val groupStr = text.groupId?.let { gid -> " group=\"${groupNames[gid] ?: gid}\"" }.orEmpty()
        val rigStr = text.rigAttachment?.let { att -> " rigBone=`${RigEngine.displayBoneLabel(att)}`" }.orEmpty()
        return "`${text.id}` **\"${text.text}\"**: where=$region ($pctPos), pos=(${fmt(text.x)}, ${fmt(text.y)}) norm=(${fmt(text.x / w)}, ${fmt(text.y / h)}), size=${fmt(text.fontSizeSp)}sp, rot=${fmt(text.rotationDeg)}°, color=`${text.colorHex}`, opacity=${fmt(text.opacity)}, anim=${text.animationStyle.name}$groupStr$rigStr, label=${text.semantic.displayLabel("unlabelled")}"
    }

    fun summarizeStroke(
        stroke: DrawingStroke,
        w: Int,
        h: Int,
        maxTracePoints: Int = 14,
        groupNames: Map<String, String> = emptyMap()
    ): String {
        val label = stroke.semanticLabel?.takeIf { it.isNotBlank() } ?: "unlabelled"
        val pts = stroke.points
        if (pts.isEmpty()) return "`${stroke.id}` [${stroke.tool.name}] (0 pts) label=$label"
        val minX = pts.minOf { it.x }
        val maxX = pts.maxOf { it.x }
        val minY = pts.minOf { it.y }
        val maxY = pts.maxOf { it.y }
        val spanW = maxX - minX
        val spanH = maxY - minY
        val cx = (minX + maxX) / 2f
        val cy = (minY + maxY) / 2f
        val region = describeRegion(cx, cy, w, h)
        val pctPos = describePercentCoords(cx, cy, w, h)
        val pathLen = computePathLength(pts)
        val simplified = simplifyPolyline(pts, maxTracePoints)
        val shapeDesc = classifyStrokeShape(pts, simplified, stroke.isFilledLoop)
        val fillInfo = if (stroke.isFilledLoop && !stroke.fillColorHex.isNullOrBlank()) " fill=`${stroke.fillColorHex}`" else ""
        val groupStr = stroke.groupId?.let { gid -> " group=\"${groupNames[gid] ?: gid}\"" }.orEmpty()
        val rigStr = stroke.rigAttachment?.let { att -> " rigBone=`${RigEngine.displayBoneLabel(att)}`" }.orEmpty()
        val traceStr = simplified.joinToString(" -> ") { p ->
            "(${fmt(p.x)},${fmt(p.y)} | n:${fmt(p.x / w)},${fmt(p.y / h)})"
        }
        return "`${stroke.id}` [${stroke.tool.name}] shape=\"$shapeDesc\" where=$region ($pctPos) color=`${stroke.colorHex}`$fillInfo width=${fmt(stroke.strokeWidth)} opacity=${fmt(stroke.opacity)} len=${fmt(pathLen)}px span=${fmt(spanW)}×${fmt(spanH)}px bbox=[${fmt(minX)}..${fmt(maxX)}, ${fmt(minY)}..${fmt(maxY)}] norm=[${fmt(minX / w)}..${fmt(maxX / w)}, ${fmt(minY / h)}..${fmt(maxY / h)}]$groupStr$rigStr trace(${pts.size}pts->${simplified.size}kpts)=$traceStr label=$label"
    }

    private fun computePathLength(pts: List<StrokePoint>): Float {
        var total = 0f
        for (i in 1 until pts.size) {
            total += hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
        }
        return total
    }

    fun simplifyPolyline(pts: List<StrokePoint>, maxPoints: Int = 14): List<StrokePoint> {
        if (pts.size <= maxPoints.coerceAtLeast(2)) return pts
        val minX = pts.minOf { it.x }
        val maxX = pts.maxOf { it.x }
        val minY = pts.minOf { it.y }
        val maxY = pts.maxOf { it.y }
        val diag = hypot(maxX - minX, maxY - minY)
        var epsilon = (diag * 0.02f).coerceAtLeast(3f)
        var simplified = rdpSimplify(pts, epsilon)
        var guard = 0
        while (simplified.size > maxPoints && guard < 10) {
            epsilon *= 1.45f
            simplified = rdpSimplify(pts, epsilon)
            guard++
        }
        if (simplified.size > maxPoints) {
            val result = mutableListOf<StrokePoint>()
            val step = (simplified.size - 1).toFloat() / (maxPoints - 1)
            for (i in 0 until maxPoints - 1) {
                result.add(simplified[(i * step).roundToInt().coerceIn(0, simplified.lastIndex)])
            }
            result.add(simplified.last())
            return result
        }
        return simplified
    }

    private fun rdpSimplify(pts: List<StrokePoint>, epsilon: Float): List<StrokePoint> {
        if (pts.size <= 2) return pts
        val start = pts.first()
        val end = pts.last()
        var maxDist = -1f
        var index = 0
        for (i in 1 until pts.lastIndex) {
            val d = pointToSegmentDistance(pts[i], start, end)
            if (d > maxDist) {
                maxDist = d
                index = i
            }
        }
        return if (maxDist > epsilon && index > 0) {
            val left = rdpSimplify(pts.subList(0, index + 1), epsilon)
            val right = rdpSimplify(pts.subList(index, pts.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }

    private fun pointToSegmentDistance(p: StrokePoint, a: StrokePoint, b: StrokePoint): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-4f) return hypot(p.x - a.x, p.y - a.y)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        val projX = a.x + t * dx
        val projY = a.y + t * dy
        return hypot(p.x - projX, p.y - projY)
    }

    private fun classifyStrokeShape(
        rawPts: List<StrokePoint>,
        simplified: List<StrokePoint>,
        isFilledLoop: Boolean
    ): String {
        if (rawPts.size <= 1) return "dot / single tap"
        val minX = rawPts.minOf { it.x }
        val maxX = rawPts.maxOf { it.x }
        val minY = rawPts.minOf { it.y }
        val maxY = rawPts.maxOf { it.y }
        val spanW = maxX - minX
        val spanH = maxY - minY
        val diag = hypot(spanW, spanH)
        if (diag < 12f) return "short dot / mark"

        val first = rawPts.first()
        val last = rawPts.last()
        val endToEnd = hypot(last.x - first.x, last.y - first.y)
        val pathLen = computePathLength(rawPts).coerceAtLeast(1f)
        val isClosed = isFilledLoop || (rawPts.size >= 4 && endToEnd <= max(24f, diag * 0.25f))

        if (isClosed) {
            val filledTag = if (isFilledLoop) "filled " else ""
            val corners = if (simplified.size >= 2 &&
                hypot(simplified.last().x - simplified.first().x, simplified.last().y - simplified.first().y) <= max(16f, diag * 0.12f)
            ) {
                simplified.dropLast(1)
            } else {
                simplified
            }
            if (corners.size == 3) {
                return "${filledTag}closed triangle (3 corners)"
            }
            if (corners.size == 4 && areCornersRoughlyRectangular(corners)) {
                return "${filledTag}closed rectangle/square (4 corners)"
            }

            val cx = rawPts.map { it.x }.average().toFloat()
            val cy = rawPts.map { it.y }.average().toFloat()
            val radii = rawPts.map { hypot(it.x - cx, it.y - cy) }
            val meanR = radii.average().toFloat().coerceAtLeast(1f)
            val stdDev = sqrt(radii.map { (it - meanR) * (it - meanR) }.average()).toFloat()
            val relVar = stdDev / meanR
            val aspect = spanW / spanH.coerceAtLeast(1f)
            return when {
                relVar < 0.22f && aspect in 0.72f..1.38f -> "${filledTag}closed circle-like loop"
                relVar < 0.28f -> "${filledTag}closed oval/ellipse loop"
                else -> "${filledTag}closed freehand contour (${(simplified.size - 1).coerceAtLeast(3)} segments)"
            }
        }

        val straightness = endToEnd / pathLen
        if (straightness >= 0.92f) {
            val dx = last.x - first.x
            val dy = last.y - first.y
            val deg = abs(atan2(dy, dx) * 180.0 / PI)
            val orientation = when {
                deg <= 20.0 || deg >= 160.0 -> "horizontal"
                deg in 70.0..110.0 -> "vertical"
                else -> "diagonal"
            }
            return "straight $orientation line"
        }

        val turns = countSignificantTurns(simplified)
        return when {
            turns <= 1 -> "smooth curved arc"
            turns <= 3 -> "curved wave/S-path ($turns bends)"
            else -> "multi-bend freehand stroke ($turns bends)"
        }
    }

    private fun areCornersRoughlyRectangular(corners: List<StrokePoint>): Boolean {
        if (corners.size != 4) return false
        for (i in corners.indices) {
            val prev = corners[(i + 3) % 4]
            val curr = corners[i]
            val next = corners[(i + 1) % 4]
            val ax = prev.x - curr.x
            val ay = prev.y - curr.y
            val bx = next.x - curr.x
            val by = next.y - curr.y
            val ma = hypot(ax, ay)
            val mb = hypot(bx, by)
            if (ma < 4f || mb < 4f) return false
            val cosTheta = ((ax * bx + ay * by) / (ma * mb)).coerceIn(-1f, 1f)
            val deg = Math.toDegrees(kotlin.math.acos(cosTheta.toDouble()))
            if (deg !in 65.0..115.0) return false
        }
        return true
    }

    private fun countSignificantTurns(pts: List<StrokePoint>): Int {
        if (pts.size < 3) return 0
        var turns = 0
        for (i in 1 until pts.lastIndex) {
            val ax = pts[i].x - pts[i - 1].x
            val ay = pts[i].y - pts[i - 1].y
            val bx = pts[i + 1].x - pts[i].x
            val by = pts[i + 1].y - pts[i].y
            val magA = hypot(ax, ay)
            val magB = hypot(bx, by)
            if (magA > 1f && magB > 1f) {
                val cosTheta = ((ax * bx + ay * by) / (magA * magB)).coerceIn(-1f, 1f)
                val angleDeg = Math.toDegrees(kotlin.math.acos(cosTheta.toDouble()))
                if (angleDeg > 35.0) turns++
            }
        }
        return turns
    }

    fun describeRegion(x: Float, y: Float, w: Int, h: Int): String {
        val nx = (x / w.coerceAtLeast(1)).coerceIn(0f, 1f)
        val ny = (y / h.coerceAtLeast(1)).coerceIn(0f, 1f)
        val horiz = when {
            nx < 0.33f -> "left"
            nx > 0.67f -> "right"
            else -> "center"
        }
        val vert = when {
            ny < 0.33f -> "top"
            ny > 0.67f -> "bottom"
            else -> "middle"
        }
        return if (horiz == "center" && vert == "middle") "dead-center" else "$vert-$horiz"
    }

    data class LayerBounds(
        val minX: Float,
        val minY: Float,
        val maxX: Float,
        val maxY: Float
    ) {
        val centerX: Float get() = (minX + maxX) / 2f
        val centerY: Float get() = (minY + maxY) / 2f
    }

    fun describePercentCoords(x: Float, y: Float, w: Int, h: Int): String {
        val px = ((x / w.coerceAtLeast(1)) * 100f).roundToInt().coerceIn(0, 100)
        val py = ((y / h.coerceAtLeast(1)) * 100f).roundToInt().coerceIn(0, 100)
        return "$px% across, $py% down"
    }

    fun buildPlainEnglishSceneSummary(
        project: FramePilotProject,
        scene: Scene,
        firstFrame: AnimationFrame?,
        activePosesByLayer: Map<String, SkeletonPose>,
        sketchAsDirectionOnly: Boolean,
        externalStyleGuideNote: String = ""
    ): String = buildString {
        val w = project.canvasWidth
        val h = project.canvasHeight
        appendLine("## Simple AI Quick-Read Summary (Easy Read for Any Model)")
        if (project.isStaticGraphic) {
            appendLine("- **Goal**: Build **Slide #${scene.orderIndex + 1} of ${project.scenes.size}** (`${scene.name}`) — an independent static artboard/page (NOT a video or animation) sized **${w}×${h} px** (${project.aspectRatioLabel}).")
        } else {
            val durSec = String.format(Locale.US, "%.1f", scene.effectiveDurationMs(project.fps) / 1000f)
            appendLine("- **Goal**: Build Scene #${scene.orderIndex + 1} (`${scene.name}`), a **${durSec}s animation** (${project.fps} FPS) sized **${w}×${h} px** (${project.aspectRatioLabel}).")
        }
        if (project.creativeBrief.isNotBlank()) {
            appendLine("- **What this shows**: ${project.creativeBrief}")
        }
        val bgSummary = scene.background.environmentDescription.ifBlank {
            "${scene.background.type.label} colored ${scene.background.primaryColorHex}"
        }
        val mediaSuffix = buildString {
            if (!scene.background.videoUri.isNullOrBlank()) {
                append(", imported video: `${scene.background.videoUri}`")
                if (scene.background.videoDurationMs > 0L) append(" (${scene.background.videoDurationMs}ms)")
            }
            if (!scene.background.imageUri.isNullOrBlank()) {
                val kind = if (!scene.background.videoUri.isNullOrBlank()) "poster image" else "imported image"
                append(", $kind: `${scene.background.imageUri}`")
            }
        }
        appendLine("- **Background**: $bgSummary (base color `${scene.background.primaryColorHex}`$mediaSuffix).")
        appendLine(
            "- **How to draw it**: " + if (sketchAsDirectionOnly) {
                val styleExtra = externalStyleGuideNote.trim().takeIf { it.isNotBlank() }?.let { " Style guide: $it" } ?: ""
                "The sketches below are a **layout & pose guide only** — render polished final artwork, NOT rough stick figures or messy lines.$styleExtra"
            } else {
                "Keep the exact hand-drawn look, strokes, and colors described below."
            }
        )
        val visibleLayers = scene.orderedLayers().filter { it.visible }
        if (visibleLayers.isNotEmpty()) {
            appendLine("- **Objects in Scene (listed Back-to-Front so you know what covers what)**:")
            visibleLayers.forEachIndexed { idx, layer ->
                val bounds = computeLayerBounds(layer, w, h, activePosesByLayer, firstFrame)
                val whereText = if (bounds != null) {
                    val region = describeRegion(bounds.centerX, bounds.centerY, w, h)
                    val pct = describePercentCoords(bounds.centerX, bounds.centerY, w, h)
                    val bw = (bounds.maxX - bounds.minX).roundToInt()
                    val bh = (bounds.maxY - bounds.minY).roundToInt()
                    "at **$region** ($pct, size ~${bw}×${bh}px)"
                } else {
                    layer.semantic.whereLocated.ifBlank { "on canvas" }
                }
                val shapes = layer.sceneShapes + firstFrame?.layerShapes?.get(layer.id).orEmpty()
                val strokes = layer.sceneStrokes + firstFrame?.layerDrawings?.get(layer.id).orEmpty()
                val parts = buildList {
                    if (shapes.isNotEmpty()) add("${shapes.size} shape(s)")
                    if (strokes.isNotEmpty()) add("${strokes.size} drawn line(s)")
                    if (layer.sceneTexts.isNotEmpty()) {
                        add("text " + layer.sceneTexts.joinToString(", ") { "\"${it.text}\"" })
                    }
                    if ((activePosesByLayer[layer.id] ?: layer.skeletonPose) != null) add("2D character pose")
                }.joinToString(", ").ifBlank { "FX / empty holder" }

                val roleOrAction = layer.semantic.whatIsItDoing.ifBlank { layer.semantic.howShouldItMove }
                val tracksForLayer = scene.motionTracks.filter { it.targetId == layer.id }
                val motionNote = when {
                    project.isStaticGraphic -> "Static (does not move)"
                    tracksForLayer.isNotEmpty() -> tracksForLayer.joinToString("; ") { "${it.actionType.label}: ${it.description.ifBlank { it.name }}" }
                    roleOrAction.isNotBlank() -> roleOrAction
                    layer.effectiveIsStatic -> "Holds still"
                    else -> "Frame-by-frame animation"
                }
                val whatText = layer.semantic.displayLabel("unlabelled")
                appendLine("  ${idx + 1}. **${layer.name}** (${layer.category.label}): $whatText — $whereText. Contains: $parts. Motion/Role: $motionNote.")
            }
        }
        appendLine("- **Easy 4-Step Checklist**:")
        appendLine("  1. Create a `${w}×${h}px` canvas (`0%, 0%` = top-left) with the background above.")
        appendLine("  2. Draw/place items 1..${visibleLayers.size.coerceAtLeast(1)} in order from back to front using the `% across / % down` places above (exact coordinates are in Section 3).")
        if (project.isStaticGraphic) {
            appendLine("  3. Output a static graphic layout/artboard for this slide — do NOT create video frames or animation loops.")
        } else {
            appendLine("  3. Apply the movements, frame timings, and camera zoom/pan listed below.")
        }
        appendLine("  4. Do not guess or invent extra things for items marked `unlabelled` — draw their exact shapes/lines as written.")
    }

    fun computeLayerBounds(
        layer: Layer,
        canvasW: Int,
        canvasH: Int,
        activePosesByLayer: Map<String, SkeletonPose> = emptyMap(),
        activeFrame: AnimationFrame? = null
    ): LayerBounds? {
        val xs = mutableListOf<Float>()
        val ys = mutableListOf<Float>()
        (layer.sceneStrokes + activeFrame?.layerDrawings?.get(layer.id).orEmpty()).forEach { st ->
            val targetPose = RigEngine.resolveTargetPose(st.rigAttachment, layer.id, activePosesByLayer)
            val def = RigEngine.deformStroke(st, targetPose, canvasW, canvasH)
            def.points.forEach { pt -> xs.add(pt.x); ys.add(pt.y) }
        }
        (layer.sceneShapes + activeFrame?.layerShapes?.get(layer.id).orEmpty()).forEach { sh ->
            val targetPose = RigEngine.resolveTargetPose(sh.rigAttachment, layer.id, activePosesByLayer)
            val def = RigEngine.deformShape(sh, targetPose)
            xs.add(def.x); xs.add(def.x + def.width)
            ys.add(def.y); ys.add(def.y + def.height)
        }
        layer.sceneTexts.forEach { tx ->
            val targetPose = RigEngine.resolveTargetPose(tx.rigAttachment, layer.id, activePosesByLayer)
            val def = RigEngine.deformText(tx, targetPose)
            xs.add(def.x); ys.add(def.y)
        }
        (activePosesByLayer[layer.id] ?: layer.skeletonPose)?.joints?.values?.forEach { j ->
            xs.add(j.x); ys.add(j.y)
        }
        if (xs.isEmpty() || ys.isEmpty()) return null
        return LayerBounds(
            minX = xs.min().coerceIn(0f, canvasW.toFloat()),
            minY = ys.min().coerceIn(0f, canvasH.toFloat()),
            maxX = xs.max().coerceIn(0f, canvasW.toFloat()),
            maxY = ys.max().coerceIn(0f, canvasH.toFloat())
        )
    }

    fun buildVisualAsciiCanvas(
        w: Int,
        h: Int,
        layers: List<Layer>,
        frameOverlay: AnimationFrame? = null,
        layerPlaybackStates: Map<String, LayerPlaybackState> = emptyMap()
    ): String {
        val (cols, rows) = when {
            h > w * 1.25f -> 34 to 26
            w > h * 1.25f -> 52 to 18
            else -> 36 to 20
        }
        val grid = Array(rows) { CharArray(cols) { '.' } }
        val legend = mutableListOf<String>()
        var symIdx = 0

        fun toCol(x: Float): Int = ((x / w.coerceAtLeast(1)) * (cols - 1)).roundToInt().coerceIn(0, cols - 1)
        fun toRow(y: Float): Int = ((y / h.coerceAtLeast(1)) * (rows - 1)).roundToInt().coerceIn(0, rows - 1)

        fun plot(c: Int, r: Int, ch: Char) {
            if (r in 0 until rows && c in 0 until cols) {
                grid[r][c] = ch
            }
        }

        fun drawLineGrid(x0: Float, y0: Float, x1: Float, y1: Float, ch: Char) {
            var c0 = toCol(x0)
            var r0 = toRow(y0)
            val c1 = toCol(x1)
            val r1 = toRow(y1)
            val dc = abs(c1 - c0)
            val dr = abs(r1 - r0)
            val sc = if (c0 < c1) 1 else -1
            val sr = if (r0 < r1) 1 else -1
            var err = dc - dr
            while (true) {
                plot(c0, r0, ch)
                if (c0 == c1 && r0 == r1) break
                val e2 = 2 * err
                if (e2 > -dr) {
                    err -= dr
                    c0 += sc
                }
                if (e2 < dc) {
                    err += dc
                    r0 += sr
                }
            }
        }

        fun drawPolylineGrid(pts: List<Pair<Float, Float>>, ch: Char, closed: Boolean) {
            if (pts.isEmpty()) return
            if (pts.size == 1) {
                plot(toCol(pts[0].first), toRow(pts[0].second), ch)
                return
            }
            for (i in 1 until pts.size) {
                drawLineGrid(pts[i - 1].first, pts[i - 1].second, pts[i].first, pts[i].second, ch)
            }
            if (closed && pts.size >= 3) {
                drawLineGrid(pts.last().first, pts.last().second, pts.first().first, pts.first().second, ch)
            }
        }

        fun rotatePoint(px: Float, py: Float, cx: Float, cy: Float, deg: Float): Pair<Float, Float> {
            if (abs(deg) < 0.01f) return px to py
            val rad = Math.toRadians(deg.toDouble())
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            val dx = px - cx
            val dy = py - cy
            return (cx + dx * cosA - dy * sinA) to (cy + dx * sinA + dy * cosA)
        }

        fun drawShapeGrid(sh: SceneShape, ch: Char) {
            val cx = sh.x + sh.width / 2f
            val cy = sh.y + sh.height / 2f
            val left = min(sh.x, sh.x + sh.width)
            val right = max(sh.x, sh.x + sh.width)
            val top = min(sh.y, sh.y + sh.height)
            val bottom = max(sh.y, sh.y + sh.height)
            when (sh.shapeType) {
                ShapeType.LINE -> drawLineGrid(sh.x, sh.y, sh.x + sh.width, sh.y + sh.height, ch)
                ShapeType.ARROW -> {
                    val endX = sh.x + sh.width
                    val endY = sh.y + sh.height
                    drawLineGrid(sh.x, sh.y, endX, endY, ch)
                    val tipChar = when {
                        abs(sh.width) >= abs(sh.height) -> if (sh.width >= 0f) '>' else '<'
                        sh.height >= 0f -> 'v'
                        else -> '^'
                    }
                    plot(toCol(endX), toRow(endY), tipChar)
                }
                ShapeType.RECTANGLE -> {
                    val corners = listOf(
                        rotatePoint(left, top, cx, cy, sh.rotationDeg),
                        rotatePoint(right, top, cx, cy, sh.rotationDeg),
                        rotatePoint(right, bottom, cx, cy, sh.rotationDeg),
                        rotatePoint(left, bottom, cx, cy, sh.rotationDeg)
                    )
                    drawPolylineGrid(corners, ch, closed = true)
                }
                ShapeType.ELLIPSE -> {
                    val rx = abs(sh.width) / 2f
                    val ry = abs(sh.height) / 2f
                    val ring = (0 until 24).map { idx ->
                        val a = (2.0 * PI * idx / 24.0)
                        val px = cx + rx * cos(a).toFloat()
                        val py = cy + ry * sin(a).toFloat()
                        rotatePoint(px, py, cx, cy, sh.rotationDeg)
                    }
                    drawPolylineGrid(ring, ch, closed = true)
                }
                ShapeType.POLYGON -> {
                    val poly = MotionEvaluator.sampleShapePolygon(
                        ShapeType.POLYGON,
                        cx,
                        cy,
                        abs(sh.width),
                        abs(sh.height),
                        5
                    ).map { rotatePoint(it.first, it.second, cx, cy, sh.rotationDeg) }
                    drawPolylineGrid(poly, ch, closed = true)
                }
            }
        }

        fun drawPoseGrid(pose: SkeletonPose) {
            POSE_BONES.forEach { (a, b) ->
                val pa = pose.joints[a] ?: return@forEach
                val pb = pose.joints[b] ?: return@forEach
                val dx = pb.x - pa.x
                val dy = pb.y - pa.y
                val boneChar = when {
                    abs(dx) < abs(dy) * 0.45f -> '|'
                    abs(dy) < abs(dx) * 0.45f -> '-'
                    dx * dy > 0f -> '\\'
                    else -> '/'
                }
                drawLineGrid(pa.x, pa.y, pb.x, pb.y, boneChar)
            }
            pose.joints.forEach { (name, pt) ->
                plot(toCol(pt.x), toRow(pt.y), if (name == "head") '@' else 'o')
            }
        }

        val activePosesByLayer = buildMap<String, SkeletonPose> {
            layers.forEach { layer ->
                if (!layer.visible) return@forEach
                val eval = layerPlaybackStates[layer.id]
                if (eval != null && (!eval.visible || eval.hasEndedHold)) return@forEach
                val effectiveFrame = if (eval != null) eval.activeFrame else frameOverlay
                val p = effectiveFrame?.layerPoses?.get(layer.id) ?: layer.skeletonPose
                if (p != null) put(layer.id, p)
            }
        }

        layers.filter { it.visible }.forEach { layer ->
            val eval = layerPlaybackStates[layer.id]
            if (eval != null && (!eval.visible || eval.hasEndedHold)) return@forEach
            val effectiveFrame = if (eval != null) eval.activeFrame else frameOverlay
            val frameStrokes = effectiveFrame?.layerDrawings?.get(layer.id).orEmpty()
            val frameShapes = effectiveFrame?.layerShapes?.get(layer.id).orEmpty()
            val allStrokes = (layer.sceneStrokes + frameStrokes).map { st ->
                val targetPose = RigEngine.resolveTargetPose(st.rigAttachment, layer.id, activePosesByLayer)
                RigEngine.deformStroke(st, targetPose, w, h)
            }
            val allShapes = (layer.sceneShapes + frameShapes).map { sh ->
                val targetPose = RigEngine.resolveTargetPose(sh.rigAttachment, layer.id, activePosesByLayer)
                RigEngine.deformShape(sh, targetPose)
            }
            val activePose = activePosesByLayer[layer.id]

            if (allStrokes.isEmpty() && allShapes.isEmpty() && layer.sceneTexts.isEmpty() && activePose == null) {
                return@forEach
            }

            val symbol = LAYER_DRAW_SYMBOLS[symIdx % LAYER_DRAW_SYMBOLS.size]
            symIdx++

            val extras = buildList {
                if (allStrokes.isNotEmpty()) add("${allStrokes.size} stroke(s)")
                if (allShapes.isNotEmpty()) add("${allShapes.size} shape(s)")
                if (layer.sceneTexts.isNotEmpty()) add("${layer.sceneTexts.size} text")
                if (activePose != null) add("2D pose(@/o)")
            }.joinToString(", ")
            legend.add("$symbol = ${layer.name} [${layer.semantic.displayLabel("unlabelled")}] ($extras)")

            allShapes.forEach { drawShapeGrid(it, symbol) }
            allStrokes.forEach { st ->
                drawPolylineGrid(st.points.map { it.x to it.y }, symbol, closed = st.isFilledLoop)
            }
            activePose?.let { drawPoseGrid(it) }
            layer.sceneTexts.forEach { rawTx ->
                val tx = RigEngine.deformText(
                    rawTx,
                    RigEngine.resolveTargetPose(rawTx.rigAttachment, layer.id, activePosesByLayer)
                )
                val tag = "\"${tx.text.take(10)}\""
                val startCol = toCol(tx.x).coerceIn(0, (cols - tag.length).coerceAtLeast(0))
                val r = toRow(tx.y)
                tag.forEachIndexed { idx, c ->
                    plot(startCol + idx, r, c)
                }
            }
        }

        val out = StringBuilder()
        out.appendLine("+(0,0)" + "-".repeat((cols - 12).coerceAtLeast(4)) + "-> +X ($w)")
        grid.forEach { row ->
            out.appendLine("|" + row.concatToString() + "|")
        }
        out.appendLine("v +Y ($h)")
        if (legend.isNotEmpty()) {
            out.appendLine("Legend: " + legend.joinToString(" | "))
        } else {
            out.appendLine("Legend: (empty canvas)")
        }
        return out.toString().trimEnd()
    }

    fun generateFrameSequenceMarkdown(project: FramePilotProject, scene: Scene): String {
        val ordered = TimelineEngine.normalizeOrder(scene.frames)
        val w = project.canvasWidth
        val h = project.canvasHeight
        val orderedLayers = scene.orderedLayers()
        val primaryAnimLayer = orderedLayers.lastOrNull { !it.effectiveIsStatic }
        val primaryRanges = TimelineEngine.calculateFrameRanges(ordered, primaryAnimLayer?.id)
        val sb = StringBuilder()
        sb.appendLine("# Frame-by-Frame Sequence — ${scene.name}")
        sb.appendLine()
        sb.appendLine("- **FPS**: ${project.fps} | **Authored Cels**: ${ordered.size} | **Total Scene Ticks**: ${scene.totalExposureTicks()}")
        sb.appendLine("- **Playback Order**: Strict Left-to-Right (`1 -> ${ordered.size}`) with independent per-layer holds")
        if (orderedLayers.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("## Independent Layer Timing Matrix")
            orderedLayers.forEach { layer ->
                val visNote = if (layer.visible) "visible" else "disabled/hidden"
                if (layer.effectiveIsStatic) {
                    val hold = if (layer.holdFrames > 0) "${layer.holdFrames}f (f1..${layer.holdFrames})" else "${scene.totalExposureTicks()}f (whole scene)"
                    sb.appendLine("- **${layer.name}** (`${layer.id}`, Static, $visNote): holds **$hold**")
                } else {
                    val ranges = TimelineEngine.calculateLayerFrameRanges(scene, layer.id)
                    val layerTotal = scene.layerExposureTicks(layer.id)
                    val spanDesc = ranges.joinToString(", ") {
                        "Cel ${it.visibleFrameNumber}: f${it.startTick}..${it.endTick} (${it.exposure}f)"
                    }
                    sb.appendLine("- **${layer.name}** (`${layer.id}`, Animated, $visNote): $layerTotal ticks total -> $spanDesc")
                }
            }
        }
        sb.appendLine()
        var tickCursor = 0
        ordered.forEachIndexed { idx, frame ->
            val visibleNum = idx + 1
            val primaryExposure = primaryRanges.getOrNull(idx)?.exposure ?: frame.exposureFrames.coerceAtLeast(1)
            val startTick = tickCursor + 1
            val startMs = (tickCursor * 1000L) / project.fps.coerceAtLeast(1)
            tickCursor += primaryExposure
            val endMs = (tickCursor * 1000L) / project.fps.coerceAtLeast(1)
            val tickStates = TimelineEngine.evaluateSceneLayersAtTick(scene, startTick)
            sb.appendLine("## Frame $visibleNum (ID: `${frame.id}`)")
            sb.appendLine("- **Default Exposure Window**: $primaryExposure frame(s) (f$startTick..$tickCursor, ${startMs}ms .. ${endMs}ms)")
            val customLayerHolds = orderedLayers.filter { !it.effectiveIsStatic }.mapNotNull { l ->
                val exp = frame.exposureForLayer(l.id)
                val range = TimelineEngine.calculateLayerFrameRanges(scene, l.id).getOrNull(idx)
                if (range != null) "${l.name}=f${range.startTick}..${range.endTick} (${exp}f)" else null
            }
            if (customLayerHolds.isNotEmpty()) {
                sb.appendLine("- **Per-Layer Holds on Cel $visibleNum**: ${customLayerHolds.joinToString(" | ")}")
            }
            if (frame.note.isNotBlank()) {
                sb.appendLine("- **Creator Frame Note**: ${frame.note}")
            }
            val totalStrokes = frame.layerDrawings.values.sumOf { it.size }
            val totalShapes = frame.layerShapes.values.sumOf { it.size }
            sb.appendLine("- **Cel Contents**: $totalStrokes stroke(s), $totalShapes shape(s), ${frame.layerPoses.size} pose override(s)")

            if (totalStrokes > 0 || totalShapes > 0 || frame.layerPoses.isNotEmpty() || tickStates.values.any { it.isStatic && it.visible && !it.hasEndedHold }) {
                sb.appendLine("```text")
                sb.appendLine(buildVisualAsciiCanvas(w, h, orderedLayers, frame, tickStates))
                sb.appendLine("```")
            }

            frame.layerShapes.forEach { (layerId, shapes) ->
                val layer = scene.layers.find { it.id == layerId }
                if (layer?.visible == false) return@forEach
                val layerName = layer?.name ?: layerId
                shapes.forEach { sh ->
                    sb.appendLine("  - [$layerName shape] " + summarizeShape(sh, w, h))
                }
            }
            frame.layerPoses.forEach { (layerId, pose) ->
                val layer = scene.layers.find { it.id == layerId }
                if (layer?.visible == false) return@forEach
                val layerName = layer?.name ?: layerId
                val jointsSummary = pose.joints.entries.sortedBy { it.key }
                    .joinToString(", ") { (k, pt) -> "$k=(${fmt(pt.x)},${fmt(pt.y)})" }
                sb.appendLine("  - [$layerName pose '${pose.name}']: $jointsSummary")
            }
            frame.layerDrawings.forEach { (layerId, strokes) ->
                val layer = scene.layers.find { it.id == layerId }
                if (layer?.visible == false) return@forEach
                val layerName = layer?.name ?: layerId
                strokes.forEach { st ->
                    sb.appendLine("  - [$layerName] " + summarizeStroke(st, w, h))
                }
            }
            sb.appendLine()
        }
        return sb.toString()
    }

    fun fmt(v: Float): String = String.format(Locale.US, "%.1f", v)
}
