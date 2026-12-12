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

        val styleModeLine = if (sketchAsDirectionOnly) {
            val styleDirective = externalStyleGuideNote.trim()
            val styleSuffix = if (styleDirective.isNotBlank()) " Target style / skill.md: `$styleDirective`." else ""
            if (project.isStaticGraphic) {
                "- **Art Direction Rule (Direction Only)**: Rough strokes and basic shapes are **spatial layout, visual hierarchy, and markup direction only**—never treat their sketch roughness as the final visual craft. Follow the user's `skill.md` or polished graphic design direction instead.$styleSuffix"
            } else {
                "- **Art Direction Rule (Direction Only)**: Rough strokes, simple shapes, and 2D stickman skeletons are **spatial, pose, and motion direction only**—never treat their sketch simplicity as the final rendering style. Follow the user's `skill.md` or polished production art direction instead.$styleSuffix"
            }
        } else {
            "- **Art Direction Rule (Faithful Sketch Mode)**: Closely preserve the drawn strokes, shapes, and visual simplicity."
        }

        sb.appendLine("## A. Creative & Aesthetic Direction")
        sb.appendLine("- **Project**: ${project.name} (`${project.id}`)")
        if (project.isStaticGraphic) {
            val deliv = if (project.scenes.size <= 1) {
                "**SINGLE-PAGE STATIC GRAPHIC (NOT a video, reel, or animation)**"
            } else {
                "**MULTI-PAGE STATIC GRAPHIC / SLIDE DECK (NOT a video, reel, or animation)**"
            }
            sb.appendLine("- **Deliverable Type**: $deliv")
            sb.appendLine("- **Mode**: ${if (project.scenes.size == 1) "Single-Page Static Graphic (1 slide)" else "Multi-Slide Static Graphic Deck (${project.scenes.size} slides)"}")
            sb.appendLine("- **Slide ID**: `${scene.id}` (Slide #${scene.orderIndex + 1} of ${project.scenes.size})")
        } else {
            sb.appendLine("- **Deliverable Type**: **ANIMATION / REEL (${project.fps} FPS, ${scene.effectiveDurationMs(project.fps)} ms)**")
            sb.appendLine("- **Scene ID**: `${scene.id}` (Order #${scene.orderIndex + 1} of ${project.scenes.size})")
        }
        sb.appendLine("- **Canvas Dimensions**: ${w}px × ${h}px (Aspect Ratio: ${project.aspectRatioLabel})")
        sb.appendLine("- **Synthesized Creative Overview**: ${synthesizeSceneLayoutSummary(project, scene, orderedLayers, firstFrame, activePosesByLayer)}")
        if (project.creativeBrief.isNotBlank()) {
            sb.appendLine("- **Creator Design Brief**: ${project.creativeBrief}")
        }
        if (scene.notes.isNotBlank()) {
            sb.appendLine("- **Creator Scene / Slide Notes**: ${scene.notes}")
        }
        sb.appendLine(styleModeLine)
        sb.appendLine("- **Semantic Honesty Rule**: FramePilot never invents missing creator labels—unlabelled items are marked `unlabelled` alongside deterministic layout synthesis (`synthesizedIntent`)." + if (sketchAsDirectionOnly) " Keep layout, text copy, and placements accurate while upgrading placeholder sketches into polished artwork." else "")
        sb.appendLine()

        // Background section
        sb.appendLine("## 1. Background & Environment")
        sb.appendLine("- **Type**: ${scene.background.type.label}")
        sb.appendLine("- **Primary Color**: ${formatColorWithName(scene.background.primaryColorHex)} | **Secondary Color**: ${formatColorWithName(scene.background.secondaryColorHex)}")
        if (!scene.background.imageUri.isNullOrBlank()) {
            sb.appendLine("- **Imported Base Image / Photo**: `${scene.background.imageUri}` (sketches and annotations sit directly on top of this image)")
        }
        if (scene.background.textureNote.isNotBlank()) {
            sb.appendLine("- **Texture / Atmosphere**: ${scene.background.textureNote}")
        }
        val envDesc = scene.background.environmentDescription.ifBlank {
            "unlabelled (${describeBackgroundSynthesized(scene)})"
        }
        sb.appendLine("- **Environment Description**: $envDesc")
        if (scene.background.elementsDescription.isNotEmpty()) {
            sb.appendLine("- **Background Elements**:")
            scene.background.elementsDescription.forEach { el ->
                sb.appendLine("  - $el")
            }
        }
        sb.appendLine()

        // Structural Geometry & Relationships
        sb.appendLine("## B. Structural Geometry Blueprint")
        sb.appendLine("- **Coordinate Convention**: Origin `(0, 0)` at **TOP-LEFT**. `+X` increases **RIGHT** (`0..$w`, norm `0.0..1.0`). `+Y` increases **DOWNWARD** (`0..$h`, norm `0.0..1.0`).")
        val relationships = computeSpatialRelationships(project, scene, firstFrame, activePosesByLayer)
        if (relationships.isNotEmpty()) {
            sb.appendLine("- **Spatial Relationships & Composition Flow**:")
            relationships.forEach { rel ->
                sb.appendLine("  - $rel")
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
        sb.appendLine(
            if (sketchAsDirectionOnly) {
                "## 3. Layer Order (Back-to-Front Z-Order) & Spatial Blocking"
            } else {
                "## 3. Layer Order (Back-to-Front Z-Order) & Exact Visual Geometry"
            }
        )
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
                    scene = scene,
                    sketchAsDirectionOnly = sketchAsDirectionOnly,
                    includeStrokeTrace = !sketchAsDirectionOnly,
                    omitLiteralSketchColors = sketchAsDirectionOnly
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
        scene: Scene? = null,
        sketchAsDirectionOnly: Boolean = project.exportSketchAsDirectionOnly,
        includeStrokeTrace: Boolean = true,
        omitLiteralSketchColors: Boolean = false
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
        val directionBadge = if (sketchAsDirectionOnly && layer.name.contains("stickman", ignoreCase = true)) {
            " — Upgrade to Full Illustrated Character"
        } else ""
        sb.appendLine("### Z=$zIdx — ${layer.name} [${layer.category.label}$directionBadge] (`${layer.id}`)")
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
        val allSceneShapes = scene?.orderedLayers()?.flatMap { it.sceneShapes }.orEmpty()
        val allSceneTexts = scene?.orderedLayers()?.flatMap { it.sceneTexts }.orEmpty()
        val hasBaseImage = !scene?.background?.imageUri.isNullOrBlank()
        val firstSceneFrame = scene?.orderedFrames()?.firstOrNull()
        val synthesizedLayerSummary = synthesizeLayerSummary(
            project = project,
            scene = scene,
            layer = layer,
            orderedLayers = orderedLayers,
            zIdx = zIdx,
            activeFrame = firstSceneFrame,
            activePosesByLayer = effectivePoses
        )
        sb.appendLine("- **Synthesized Layer Role**: $synthesizedLayerSummary")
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
        val behindLayer = orderedLayers.getOrNull(zIdx - 1)?.name ?: "Canvas Background"
        val frontLayer = orderedLayers.getOrNull(zIdx + 1)?.name ?: "Topmost (nothing in front)"
        sb.appendLine("- **Depth Relationship**: Z=$zIdx of ${orderedLayers.size} | Behind = ${layer.semantic.behind.ifBlank { behindLayer }}; In Front = ${layer.semantic.inFrontOf.ifBlank { frontLayer }}")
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

        val bbox = computeLayerBounds(layer, w, h, effectivePoses, firstSceneFrame)
        if (bbox != null) {
            val region = describeRegion(bbox.centerX, bbox.centerY, w, h)
            val pctPos = describePercentCoords(bbox.centerX, bbox.centerY, w, h)
            val alignStr = describeBoxAlignment(bbox.minX, bbox.minY, bbox.maxX, bbox.maxY, w, h)
            sb.appendLine("- **Where & Alignment**: $region ($pctPos) · $alignStr · size=(${fmt(bbox.maxX - bbox.minX)}×${fmt(bbox.maxY - bbox.minY)}px)")
            if (!sketchAsDirectionOnly) {
                sb.appendLine("- **Exact Bounding Box**: x=[${fmt(bbox.minX)}..${fmt(bbox.maxX)}] (norm ${fmt(bbox.minX / w)}..${fmt(bbox.maxX / w)}), y=[${fmt(bbox.minY)}..${fmt(bbox.maxY)}] (norm ${fmt(bbox.minY / h)}..${fmt(bbox.maxY / h)}), center=(${fmt(bbox.centerX)}, ${fmt(bbox.centerY)})")
            }
        }

        if (layer.sceneShapes.isNotEmpty()) {
            sb.appendLine("- **Shapes (${layer.sceneShapes.size})**:")
            layer.sceneShapes.forEach { s ->
                val targetPose = RigEngine.resolveTargetPose(s.rigAttachment, layer.id, effectivePoses)
                val deformed = RigEngine.deformShape(s, targetPose)
                sb.appendLine("  - " + summarizeShape(deformed, w, h, groupNames, allSceneTexts, isStaticGraphic = project.isStaticGraphic, omitLiteralSketchColors = omitLiteralSketchColors))
            }
        }
        if (layer.sceneTexts.isNotEmpty()) {
            sb.appendLine("- **Typography Elements (${layer.sceneTexts.size})**:")
            layer.sceneTexts.forEach { t ->
                val targetPose = RigEngine.resolveTargetPose(t.rigAttachment, layer.id, effectivePoses)
                val deformed = RigEngine.deformText(t, targetPose)
                sb.appendLine("  - " + summarizeText(deformed, w, h, groupNames, allSceneShapes))
            }
        }
        val activePose = effectivePoses[layer.id] ?: layer.skeletonPose
        if (activePose != null) {
            val poseIntent = synthesizePoseIntent(activePose, w, h)
            sb.appendLine("- **2D Pose Keyframe (`${activePose.name}`)**: ${activePose.note.ifBlank { "No pose note" }} — **$poseIntent**")
            if (sketchAsDirectionOnly) {
                sb.appendLine("  - **Character Production Rule**: Treat this 2D skeleton strictly as body blocking & proportions — render a full, expressive illustrated character (hair, facial expression, outfit, shoes), NEVER a circle-head stickman or black stick lines.")
                val keyJoints = listOf("head", "neck", "chest", "hip", "leftHand", "rightHand", "leftFoot", "rightFoot")
                    .mapNotNull { j -> activePose.joints[j]?.let { "`$j`=[${describePercentCoords(it.x, it.y, w, h)}]" } }
                    .joinToString(", ")
                if (keyJoints.isNotBlank()) {
                    sb.appendLine("  - **Key Joint Blocking (% canvas)**: $keyJoints")
                }
            } else {
                sb.appendLine("  - Bones: `head-neck-chest-hip`, `neck-leftShoulder-leftElbow-leftHand`, `neck-rightShoulder-rightElbow-rightHand`, `hip-leftKnee-leftFoot`, `hip-rightKnee-rightFoot`")
                activePose.joints.entries.sortedBy { it.key }.forEach { (joint, pt) ->
                    val jPct = describePercentCoords(pt.x, pt.y, w, h)
                    sb.appendLine("  - `$joint`: (${fmt(pt.x)}, ${fmt(pt.y)}) norm=(${fmt(pt.x / w)}, ${fmt(pt.y / h)}) [$jPct]")
                }
            }
        }
        if (layer.sceneStrokes.isNotEmpty()) {
            sb.appendLine(
                if (sketchAsDirectionOnly) "- **Blocking & Accent Guides (${layer.sceneStrokes.size} strokes)**:"
                else "- **Stroke Catalogue (${layer.sceneStrokes.size} strokes)**:"
            )
            if (sketchAsDirectionOnly) {
                sb.appendLine("  - _Direction-only strokes: treat as blocking/accent guides and upgrade rough lines (hills, horizon, stick limbs, underlines, boxes) into cohesive polished artwork._")
            }
            layer.sceneStrokes.forEach { st ->
                val targetPose = RigEngine.resolveTargetPose(st.rigAttachment, layer.id, effectivePoses)
                val deformed = RigEngine.deformStroke(st, targetPose, w, h)
                sb.appendLine("  - " + summarizeStroke(deformed, w, h, maxPolylinePts, groupNames, hasBaseImage, includeTrace = includeStrokeTrace, omitLiteralSketchColors = omitLiteralSketchColors))
            }
        }
        sb.appendLine()
    }

    fun summarizeShape(
        shape: SceneShape,
        w: Int,
        h: Int,
        groupNames: Map<String, String> = emptyMap(),
        textsInScene: List<SceneText> = emptyList(),
        isStaticGraphic: Boolean = true,
        omitLiteralSketchColors: Boolean = false
    ): String {
        val label = shape.semantic.displayLabel("unlabelled")
        val cx = shape.x + shape.width / 2f
        val cy = shape.y + shape.height / 2f
        val region = describeRegion(cx, cy, w, h)
        val pctPos = describePercentCoords(cx, cy, w, h)
        val minX = min(shape.x, shape.x + shape.width)
        val maxX = max(shape.x, shape.x + shape.width)
        val minY = min(shape.y, shape.y + shape.height)
        val maxY = max(shape.y, shape.y + shape.height)
        val align = describeBoxAlignment(minX, minY, maxX, maxY, w, h)
        val intent = synthesizeShapeIntent(shape, w, h, textsInScene, isStaticGraphic = isStaticGraphic)
        val fillStr = if (shape.filled && !shape.fillColorHex.isNullOrBlank()) formatColorWithName(shape.fillColorHex) else "none"
        val groupStr = shape.groupId?.let { gid -> " group=\"${groupNames[gid] ?: gid}\"" }.orEmpty()
        val rigStr = shape.rigAttachment?.let { att -> " rigBone=`${RigEngine.displayBoneLabel(att)}`" }.orEmpty()
        if (omitLiteralSketchColors) {
            return "`${shape.id}` **${shape.shapeType.name}** [layout guide — upgrade to polished craft]: intent=\"$intent\", where=$region ($pctPos | $align)$groupStr$rigStr, label=$label"
        }
        val styleDetails = ", stroke=${formatColorWithName(shape.strokeColorHex)} width=${fmt(shape.strokeWidth)}, fill=$fillStr, opacity=${fmt(shape.opacity)}"
        return "`${shape.id}` **${shape.shapeType.name}**: intent=\"$intent\" where=$region ($pctPos | $align), pos=(${fmt(shape.x)}, ${fmt(shape.y)}), size=(${fmt(shape.width)}×${fmt(shape.height)}px), center=(${fmt(cx)}, ${fmt(cy)}) norm=(${fmt(cx / w)}, ${fmt(cy / h)}), rot=${fmt(shape.rotationDeg)}°$styleDetails$groupStr$rigStr, label=$label"
    }

    fun summarizeText(
        text: SceneText,
        w: Int,
        h: Int,
        groupNames: Map<String, String> = emptyMap(),
        shapesInScene: List<SceneShape> = emptyList()
    ): String {
        val region = describeRegion(text.x, text.y, w, h)
        val pctPos = describePercentCoords(text.x, text.y, w, h)
        val intent = synthesizeTextIntent(text, w, h, shapesInScene)
        val groupStr = text.groupId?.let { gid -> " group=\"${groupNames[gid] ?: gid}\"" }.orEmpty()
        val rigStr = text.rigAttachment?.let { att -> " rigBone=`${RigEngine.displayBoneLabel(att)}`" }.orEmpty()
        return "`${text.id}` **\"${text.text}\"**: intent=\"$intent\" where=$region ($pctPos), pos=(${fmt(text.x)}, ${fmt(text.y)}) norm=(${fmt(text.x / w)}, ${fmt(text.y / h)}), size=${fmt(text.fontSizeSp)}sp, rot=${fmt(text.rotationDeg)}°, color=${formatColorWithName(text.colorHex)}, opacity=${fmt(text.opacity)}, anim=${text.animationStyle.name}$groupStr$rigStr, label=${text.semantic.displayLabel("unlabelled")}"
    }

    fun summarizeStroke(
        stroke: DrawingStroke,
        w: Int,
        h: Int,
        maxTracePoints: Int = 14,
        groupNames: Map<String, String> = emptyMap(),
        hasBaseImage: Boolean = false,
        includeTrace: Boolean = true,
        omitLiteralSketchColors: Boolean = false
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
        val align = describeBoxAlignment(minX, minY, maxX, maxY, w, h)
        val pathLen = computePathLength(pts)
        val simplified = simplifyPolyline(pts, maxTracePoints)
        val shapeDesc = classifyStrokeShape(pts, simplified, stroke.isFilledLoop)
        val intent = synthesizeStrokeIntent(stroke, shapeDesc, w, h, hasBaseImage)
        val fillInfo = if (stroke.isFilledLoop && !stroke.fillColorHex.isNullOrBlank()) " fill=${formatColorWithName(stroke.fillColorHex)}" else ""
        val groupStr = stroke.groupId?.let { gid -> " group=\"${groupNames[gid] ?: gid}\"" }.orEmpty()
        val rigStr = stroke.rigAttachment?.let { att -> " rigBone=`${RigEngine.displayBoneLabel(att)}`" }.orEmpty()
        if (omitLiteralSketchColors && !includeTrace) {
            return "`${stroke.id}` [${stroke.tool.name}] shape=\"$shapeDesc\" [blocking/accent guide] intent=\"$intent\" where=$region ($pctPos | $align)$groupStr$rigStr label=$label"
        }
        val colorSection = if (omitLiteralSketchColors) "" else " color=${formatColorWithName(stroke.colorHex)}$fillInfo opacity=${fmt(stroke.opacity)}"
        val traceSection = if (includeTrace) {
            val traceStr = simplified.joinToString(" -> ") { p ->
                "(${fmt(p.x)},${fmt(p.y)} | n:${fmt(p.x / w)},${fmt(p.y / h)})"
            }
            " width=${fmt(stroke.strokeWidth)} trace(${pts.size}pts->${simplified.size}kpts)=$traceStr"
        } else {
            " sketchPts=${pts.size}"
        }
        return "`${stroke.id}` [${stroke.tool.name}] shape=\"$shapeDesc\" intent=\"$intent\" where=$region ($pctPos | $align)$colorSection len=${fmt(pathLen)}px span=${fmt(spanW)}×${fmt(spanH)}px bbox=[${fmt(minX)}..${fmt(maxX)}, ${fmt(minY)}..${fmt(maxY)}] norm=[${fmt(minX / w)}..${fmt(maxX / w)}, ${fmt(minY / h)}..${fmt(maxY / h)}]$groupStr$rigStr$traceSection label=$label"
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

    fun classifyStrokeShape(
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

    fun describeHexColor(hex: String?): String {
        val clean = hex?.trim().orEmpty()
        if (!clean.startsWith("#")) return "unspecified color"
        val hexBody = clean.removePrefix("#")
        val (r, g, b) = when (hexBody.length) {
            6 -> Triple(
                hexBody.substring(0, 2).toIntOrNull(16) ?: return "custom color",
                hexBody.substring(2, 4).toIntOrNull(16) ?: return "custom color",
                hexBody.substring(4, 6).toIntOrNull(16) ?: return "custom color"
            )
            8 -> Triple(
                hexBody.substring(2, 4).toIntOrNull(16) ?: return "custom color",
                hexBody.substring(4, 6).toIntOrNull(16) ?: return "custom color",
                hexBody.substring(6, 8).toIntOrNull(16) ?: return "custom color"
            )
            3 -> Triple(
                (hexBody.substring(0, 1).repeat(2)).toIntOrNull(16) ?: return "custom color",
                (hexBody.substring(1, 2).repeat(2)).toIntOrNull(16) ?: return "custom color",
                (hexBody.substring(2, 3).repeat(2)).toIntOrNull(16) ?: return "custom color"
            )
            else -> return "custom color"
        }
        val rf = r / 255f
        val gf = g / 255f
        val bf = b / 255f
        val maxC = maxOf(rf, gf, bf)
        val minC = minOf(rf, gf, bf)
        val delta = maxC - minC
        val v = maxC
        val s = if (maxC <= 0f) 0f else delta / maxC
        if (v >= 0.94f && s <= 0.08f) {
            return when {
                rf > bf + 0.02f -> "warm off-white"
                bf > rf + 0.02f -> "cool paper white"
                else -> "pure white"
            }
        }
        if (v <= 0.14f) return if (s > 0.25f) "near-black dark tint" else "near-black charcoal"
        if (s <= 0.12f) {
            return when {
                v >= 0.78f -> "light gray"
                v >= 0.45f -> "medium neutral gray"
                else -> "dark slate charcoal"
            }
        }
        val rawHue = when {
            delta <= 1e-4f -> 0f
            maxC == rf -> 60f * (((gf - bf) / delta) % 6f)
            maxC == gf -> 60f * (((bf - rf) / delta) + 2f)
            else -> 60f * (((rf - gf) / delta) + 4f)
        }
        val hue = (rawHue + 360f) % 360f
        val baseName = when {
            hue < 12f || hue >= 345f -> if (v > 0.8f && s > 0.45f) "coral-red" else "crimson red"
            hue < 28f -> "warm orange-coral"
            hue < 44f -> "warm amber-orange"
            hue < 65f -> "golden yellow"
            hue < 95f -> "lime green"
            hue < 152f -> "mint / emerald green"
            hue < 192f -> "teal / cyan"
            hue < 232f -> "sky blue"
            hue < 258f -> "cobalt / royal blue"
            hue < 292f -> "lavender / violet"
            else -> "rose / magenta pink"
        }
        val prefix = when {
            v < 0.35f -> "dark "
            s < 0.38f && v > 0.78f -> "pastel "
            s < 0.40f -> "muted "
            s >= 0.70f && v >= 0.75f -> "bright "
            else -> ""
        }
        return "$prefix$baseName".trim()
    }

    fun formatColorWithName(hex: String?): String {
        val clean = hex?.trim().orEmpty()
        if (clean.isBlank()) return "`none`"
        return "`$clean` (${describeHexColor(clean)})"
    }

    fun describeBoxAlignment(
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
        w: Int,
        h: Int
    ): String {
        val cw = w.coerceAtLeast(1).toFloat()
        val ch = h.coerceAtLeast(1).toFloat()
        val left = min(minX, maxX).coerceIn(0f, cw)
        val right = max(minX, maxX).coerceIn(0f, cw)
        val top = min(minY, maxY).coerceIn(0f, ch)
        val bottom = max(minY, maxY).coerceIn(0f, ch)
        val spanW = (right - left) / cw
        val spanH = (bottom - top) / ch
        val cxNorm = ((left + right) / 2f) / cw
        val cyNorm = ((top + bottom) / 2f) / ch
        val hAlign = when {
            spanW >= 0.72f -> "full-width spanning"
            cxNorm in 0.42f..0.58f -> "horizontally centered"
            cxNorm < 0.35f -> "left-aligned"
            cxNorm > 0.65f -> "right-aligned"
            cxNorm < 0.5f -> "center-left"
            else -> "center-right"
        }
        val vAlign = when {
            spanH >= 0.72f -> "full-height spanning"
            cyNorm < 0.25f -> "top band"
            cyNorm < 0.42f -> "upper-middle band"
            cyNorm <= 0.58f -> "vertical center"
            cyNorm <= 0.75f -> "lower-middle band"
            else -> "bottom band"
        }
        val xPct1 = ((left / cw) * 100f).roundToInt()
        val xPct2 = ((right / cw) * 100f).roundToInt()
        val yPct1 = ((top / ch) * 100f).roundToInt()
        val yPct2 = ((bottom / ch) * 100f).roundToInt()
        return "$hAlign in $vAlign (x:$xPct1%..$xPct2%, y:$yPct1%..$yPct2%)"
    }

    fun describeBackgroundSynthesized(scene: Scene): String {
        val bg = scene.background
        val primary = formatColorWithName(bg.primaryColorHex)
        return when {
            !bg.imageUri.isNullOrBlank() -> "Imported base image `${bg.imageUri}` over $primary backdrop — user sketches sit on top as markup/layout overlays"
            bg.type == com.example.domain.model.BackgroundType.GRADIENT ->
                "Gradient backdrop from $primary to ${formatColorWithName(bg.secondaryColorHex)} at ${fmt(bg.gradientAngleDeg)}°"
            else -> "${bg.type.label} colored $primary"
        }
    }

    fun synthesizeShapeIntent(
        shape: SceneShape,
        w: Int,
        h: Int,
        textsInScene: List<SceneText> = emptyList(),
        isStaticGraphic: Boolean = true
    ): String {
        val explicit = shape.semantic.displayLabel("").trim()
        val minX = min(shape.x, shape.x + shape.width)
        val maxX = max(shape.x, shape.x + shape.width)
        val minY = min(shape.y, shape.y + shape.height)
        val maxY = max(shape.y, shape.y + shape.height)
        val absW = abs(shape.width)
        val absH = abs(shape.height)
        val wPct = ((absW / w.coerceAtLeast(1)) * 100f).roundToInt()
        val hPct = ((absH / h.coerceAtLeast(1)) * 100f).roundToInt()
        val cyNorm = ((minY + maxY) / 2f) / h.coerceAtLeast(1)

        if (explicit.isNotBlank()) {
            return "$explicit (${wPct}%W × ${hPct}%H)"
        }

        val enclosedTexts = textsInScene.filter { tx ->
            tx.x in (minX - 24f)..(maxX + 24f) && tx.y in (minY - 24f)..(maxY + 24f)
        }
        val textHint = if (enclosedTexts.isNotEmpty()) {
            " enclosing text \"${enclosedTexts.joinToString(" / ") { it.text }}\""
        } else ""

        val geomRole = when (shape.shapeType) {
            ShapeType.RECTANGLE -> if (!isStaticGraphic && enclosedTexts.isEmpty()) {
                "rectangular form / prop silhouette (${wPct}%W × ${hPct}%H)"
            } else {
                when {
                    enclosedTexts.isNotEmpty() && wPct <= 65 && hPct <= 18 -> "button / pill / callout badge$textHint"
                    enclosedTexts.isNotEmpty() -> "content card / container box$textHint"
                    wPct >= 70 && hPct <= 22 && cyNorm < 0.30f -> "top header bar / banner frame"
                    wPct >= 70 && hPct <= 22 && cyNorm > 0.70f -> "bottom footer / CTA bar"
                    wPct >= 68 && hPct >= 62 -> "outer page border / primary canvas frame"
                    wPct <= 30 && hPct >= 55 -> "vertical sidebar / column panel"
                    shape.filled -> "solid filled rectangle / card block (${wPct}%W × ${hPct}%H)"
                    else -> "outlined rectangular region / layout placeholder (${wPct}%W × ${hPct}%H)"
                }
            }
            ShapeType.ELLIPSE -> {
                val aspect = absW / absH.coerceAtLeast(1f)
                if (!isStaticGraphic && enclosedTexts.isEmpty()) {
                    if (aspect in 0.78f..1.28f) "circular form / prop (${wPct}%W × ${hPct}%H)"
                    else "oval form / silhouette (${wPct}%W × ${hPct}%H)"
                } else {
                    if (aspect in 0.78f..1.28f) {
                        "circular badge / avatar / spotlight ring$textHint (${wPct}%W × ${hPct}%H)"
                    } else {
                        "oval / pill highlight$textHint (${wPct}%W × ${hPct}%H)"
                    }
                }
            }
            ShapeType.ARROW -> {
                val startPct = describePercentCoords(shape.x, shape.y, w, h)
                val endPct = describePercentCoords(shape.x + shape.width, shape.y + shape.height, w, h)
                val dir = when {
                    abs(shape.width) > abs(shape.height) * 1.8f -> if (shape.width >= 0) "rightward" else "leftward"
                    abs(shape.height) > abs(shape.width) * 1.8f -> if (shape.height >= 0) "downward" else "upward"
                    shape.width >= 0 && shape.height >= 0 -> "down-right"
                    shape.width >= 0 && shape.height < 0 -> "up-right"
                    shape.width < 0 && shape.height >= 0 -> "down-left"
                    else -> "up-left"
                }
                "directional pointer/callout arrow pointing $dir from ($startPct) to ($endPct)"
            }
            ShapeType.LINE -> when {
                abs(shape.height) < 16f && abs(shape.width) > 40f -> "horizontal divider / underline rule (${wPct}%W)"
                abs(shape.width) < 16f && abs(shape.height) > 40f -> "vertical separator line (${hPct}%H)"
                else -> "diagonal connector / accent rule"
            }
            ShapeType.POLYGON -> "geometric polygon shape$textHint (${wPct}%W × ${hPct}%H)"
        }
        return "Synthesized $geomRole (creator left label blank)"
    }

    fun synthesizeTextIntent(
        text: SceneText,
        w: Int,
        h: Int,
        shapesInScene: List<SceneShape> = emptyList()
    ): String {
        val explicit = text.semantic.displayLabel("").trim()
        val yNorm = text.y / h.coerceAtLeast(1)
        val enclosing = shapesInScene.firstOrNull { sh ->
            sh.shapeType != ShapeType.LINE && sh.shapeType != ShapeType.ARROW &&
                text.x in (min(sh.x, sh.x + sh.width) - 24f)..(max(sh.x, sh.x + sh.width) + 24f) &&
                text.y in (min(sh.y, sh.y + sh.height) - 24f)..(max(sh.y, sh.y + sh.height) + 24f)
        }
        val role = when {
            enclosing != null -> "text placed inside ${enclosing.shapeType.name} (`${enclosing.id}`) — treat as label/CTA inside container"
            text.fontSizeSp >= 30f && yNorm <= 0.36f -> "primary top hero headline (${fmt(text.fontSizeSp)}sp)"
            text.fontSizeSp >= 28f -> "featured display headline (${fmt(text.fontSizeSp)}sp)"
            yNorm >= 0.78f -> "footer / bottom caption or CTA (${fmt(text.fontSizeSp)}sp)"
            text.fontSizeSp >= 20f -> "section subheading / callout (${fmt(text.fontSizeSp)}sp)"
            else -> "body / annotation text (${fmt(text.fontSizeSp)}sp)"
        }
        return if (explicit.isNotBlank()) "$explicit — $role" else "Synthesized $role"
    }

    fun synthesizeStrokeIntent(
        stroke: DrawingStroke,
        shapeDesc: String,
        w: Int,
        h: Int,
        hasBaseImage: Boolean = false
    ): String {
        val explicit = stroke.semanticLabel?.trim().orEmpty()
        val pts = stroke.points
        if (pts.isEmpty()) return explicit.ifBlank { "empty stroke" }
        val spanW = ((pts.maxOf { it.x } - pts.minOf { it.x }) / w.coerceAtLeast(1) * 100f).roundToInt()
        val spanH = ((pts.maxOf { it.y } - pts.minOf { it.y }) / h.coerceAtLeast(1) * 100f).roundToInt()
        val toolFeel = when (stroke.tool.name) {
            "BRUSH" -> "bold brush mark"
            "PENCIL" -> "light pencil sketch stroke"
            else -> "pen stroke"
        }
        val overlayHint = if (hasBaseImage) " annotating/marking over the imported base image" else ""
        val geomRole = when {
            stroke.isFilledLoop -> "filled organic/closed region ($shapeDesc, ${spanW}%W × ${spanH}%H)$overlayHint"
            shapeDesc.contains("closed") -> "closed hand-drawn boundary/callout ($shapeDesc, ${spanW}%W × ${spanH}%H)$overlayHint"
            shapeDesc.contains("straight") -> "hand-drawn $shapeDesc ($toolFeel, span ${spanW}%W × ${spanH}%H)$overlayHint"
            else -> "freehand $shapeDesc ($toolFeel, span ${spanW}%W × ${spanH}%H)$overlayHint"
        }
        if (explicit.isNotBlank()) return "$explicit (${spanW}%W × ${spanH}%H)"
        return "Synthesized $geomRole (creator left label blank)"
    }

    fun synthesizePoseIntent(pose: SkeletonPose, w: Int, h: Int): String {
        val joints = pose.joints
        if (joints.isEmpty()) return "2D pose (${pose.name})"
        val xs = joints.values.map { it.x }
        val ys = joints.values.map { it.y }
        val cx = (xs.min() + xs.max()) / 2f
        val cy = (ys.min() + ys.max()) / 2f
        val heightPct = (((ys.max() - ys.min()) / h.coerceAtLeast(1)) * 100f).roundToInt()
        val pctPos = describePercentCoords(cx, cy, w, h)
        val leftShoulder = joints["leftShoulder"] ?: joints["neck"]
        val rightShoulder = joints["rightShoulder"] ?: joints["neck"]
        val leftHand = joints["leftHand"]
        val rightHand = joints["rightHand"]
        val lFoot = joints["leftFoot"]
        val rFoot = joints["rightFoot"]
        val hip = joints["hip"]
        val head = joints["head"]

        val armDesc = buildList {
            if (leftHand != null && leftShoulder != null && leftHand.y < leftShoulder.y - 12f) add("left arm raised")
            if (rightHand != null && rightShoulder != null && rightHand.y < rightShoulder.y - 12f) add("right arm raised/waving")
        }.joinToString(" & ").ifBlank { "arms lowered/neutral" }

        val stanceDesc = if (lFoot != null && rFoot != null && hip != null) {
            val legSpread = abs(lFoot.x - rFoot.x)
            val torsoH = abs(hip.y - (head?.y ?: hip.y)).coerceAtLeast(20f)
            if (legSpread > torsoH * 0.65f) "wide dynamic stride" else "standing stance"
        } else {
            "figure pose"
        }
        return "2D character skeleton at $pctPos (~${heightPct}% of canvas height): $stanceDesc, $armDesc"
    }

    fun synthesizeLayerSummary(
        project: FramePilotProject,
        scene: Scene?,
        layer: Layer,
        orderedLayers: List<Layer>,
        zIdx: Int,
        activeFrame: AnimationFrame? = null,
        activePosesByLayer: Map<String, SkeletonPose> = emptyMap()
    ): String {
        val w = project.canvasWidth
        val h = project.canvasHeight
        val explicit = layer.semantic.displayLabel("").trim()
        val shapes = layer.sceneShapes + activeFrame?.layerShapes?.get(layer.id).orEmpty()
        val strokes = layer.sceneStrokes + activeFrame?.layerDrawings?.get(layer.id).orEmpty()
        val pose = activePosesByLayer[layer.id] ?: layer.skeletonPose
        val depthPos = when {
            orderedLayers.size <= 1 -> "sole canvas layer"
            zIdx == 0 -> "deepest foreground layer above background (Z=0 of ${orderedLayers.size})"
            zIdx == orderedLayers.lastIndex -> "topmost overlay layer (Z=$zIdx, renders in front of all other layers)"
            else -> "midground layer (Z=$zIdx of ${orderedLayers.size}, in front of '${orderedLayers[zIdx - 1].name}')"
        }
        val contents = buildList {
            if (shapes.isNotEmpty()) add("${shapes.size} shape(s): " + shapes.take(3).joinToString(", ") { it.shapeType.name.lowercase() })
            if (layer.sceneTexts.isNotEmpty()) add("${layer.sceneTexts.size} text(s): " + layer.sceneTexts.take(3).joinToString(", ") { "\"${it.text}\"" })
            if (strokes.isNotEmpty()) add("${strokes.size} drawn stroke(s)")
            if (pose != null) add("2D character rig ('${pose.name}')")
        }.joinToString("; ").ifBlank { "empty placeholder layer" }
        val bbox = computeLayerBounds(layer, w, h, activePosesByLayer, activeFrame)
        val where = if (bbox != null) {
            "positioned ${describeBoxAlignment(bbox.minX, bbox.minY, bbox.maxX, bbox.maxY, w, h)}"
        } else {
            "no plotted bounds"
        }
        val prefix = if (explicit.isNotBlank()) "Creator labelled '$explicit' — " else "Unlabelled layer — auto-synthesized as "
        val visNote = if (!layer.visible) " [HIDDEN/DISABLED — omit from final visual output]" else ""
        return "$prefix$depthPos ($where) containing $contents.$visNote"
    }

    fun computeSpatialRelationships(
        project: FramePilotProject,
        scene: Scene,
        activeFrame: AnimationFrame? = null,
        activePosesByLayer: Map<String, SkeletonPose> = emptyMap()
    ): List<String> {
        val w = project.canvasWidth.coerceAtLeast(1)
        val h = project.canvasHeight.coerceAtLeast(1)
        val rels = mutableListOf<String>()
        val orderedLayers = scene.orderedLayers().filter { it.visible }

        if (!scene.background.imageUri.isNullOrBlank()) {
            rels.add("Overlay relationship: all visible layers sit directly on top of imported base image `${scene.background.imageUri}` as markup/layout annotations.")
        }
        if (orderedLayers.size >= 2) {
            rels.add("Z-stacking (back to front): " + orderedLayers.joinToString(" -> ") { "'${it.name}'" })
        }

        data class VisualItem(
            val id: String,
            val desc: String,
            val minX: Float,
            val minY: Float,
            val maxX: Float,
            val maxY: Float
        ) {
            val cx: Float get() = (minX + maxX) / 2f
            val cy: Float get() = (minY + maxY) / 2f
        }

        val items = mutableListOf<VisualItem>()
        val allShapes = mutableListOf<Pair<String, SceneShape>>()
        val allTexts = mutableListOf<Pair<String, SceneText>>()

        orderedLayers.forEach { layer ->
            val fShapes = activeFrame?.layerShapes?.get(layer.id).orEmpty()
            val fStrokes = activeFrame?.layerDrawings?.get(layer.id).orEmpty()
            (layer.sceneShapes + fShapes).forEach { rawSh ->
                val sh = RigEngine.deformShape(rawSh, RigEngine.resolveTargetPose(rawSh.rigAttachment, layer.id, activePosesByLayer))
                allShapes += layer.name to sh
                val x1 = min(sh.x, sh.x + sh.width)
                val x2 = max(sh.x, sh.x + sh.width)
                val y1 = min(sh.y, sh.y + sh.height)
                val y2 = max(sh.y, sh.y + sh.height)
                items += VisualItem(sh.id, "${sh.shapeType.name} (`${sh.id}`)", x1, y1, x2, y2)
                if (sh.shapeType == ShapeType.ARROW) {
                    val sPct = describePercentCoords(sh.x, sh.y, w, h)
                    val ePct = describePercentCoords(sh.x + sh.width, sh.y + sh.height, w, h)
                    rels.add("Arrow (`${sh.id}`) directs visual flow from ($sPct) to ($ePct).")
                }
            }
            layer.sceneTexts.forEach { rawTx ->
                val tx = RigEngine.deformText(rawTx, RigEngine.resolveTargetPose(rawTx.rigAttachment, layer.id, activePosesByLayer))
                allTexts += layer.name to tx
                items += VisualItem(tx.id, "Text \"${tx.text}\"", tx.x, tx.y, tx.x, tx.y)
            }
            (layer.sceneStrokes + fStrokes).forEach { rawSt ->
                val st = RigEngine.deformStroke(rawSt, RigEngine.resolveTargetPose(rawSt.rigAttachment, layer.id, activePosesByLayer), w, h)
                if (st.points.isNotEmpty()) {
                    val label = st.semanticLabel?.takeIf { it.isNotBlank() }
                        ?: classifyStrokeShape(st.points, simplifyPolyline(st.points, 8), st.isFilledLoop)
                    items += VisualItem(
                        st.id,
                        "Stroke '$label' (`${st.id}`)",
                        st.points.minOf { it.x },
                        st.points.minOf { it.y },
                        st.points.maxOf { it.x },
                        st.points.maxOf { it.y }
                    )
                }
            }
            val pose = activePosesByLayer[layer.id] ?: layer.skeletonPose
            if (pose != null && pose.joints.isNotEmpty()) {
                items += VisualItem(
                    pose.id,
                    "Character '${layer.name}'",
                    pose.joints.values.minOf { it.x },
                    pose.joints.values.minOf { it.y },
                    pose.joints.values.maxOf { it.x },
                    pose.joints.values.maxOf { it.y }
                )
            }
        }

        // Enclosure checks: text inside shapes
        allTexts.forEach { (_, tx) ->
            allShapes.forEach { (_, sh) ->
                if (sh.shapeType != ShapeType.LINE && sh.shapeType != ShapeType.ARROW) {
                    val x1 = min(sh.x, sh.x + sh.width) - 20f
                    val x2 = max(sh.x, sh.x + sh.width) + 20f
                    val y1 = min(sh.y, sh.y + sh.height) - 20f
                    val y2 = max(sh.y, sh.y + sh.height) + 20f
                    if (tx.x in x1..x2 && tx.y in y1..y2) {
                        rels.add("Text \"${tx.text}\" sits inside ${sh.shapeType.name} (`${sh.id}`) — paired label/container.")
                    }
                }
            }
        }

        // Vertical layout ordering of distinct top-to-bottom items (up to 6 concise items)
        if (items.size >= 2) {
            val topToBottom = items.sortedBy { it.cy }.take(6)
            rels.add("Top-to-bottom visual flow: " + topToBottom.joinToString(" -> ") { "${it.desc} (${((it.cy / h) * 100f).roundToInt()}%Y)" })
        }
        return rels
    }

    fun synthesizeSceneLayoutSummary(
        project: FramePilotProject,
        scene: Scene,
        orderedLayers: List<Layer> = scene.orderedLayers(),
        firstFrame: AnimationFrame? = scene.orderedFrames().firstOrNull(),
        activePosesByLayer: Map<String, SkeletonPose> = emptyMap()
    ): String {
        val visible = orderedLayers.filter { it.visible }
        val shapeCount = visible.sumOf { it.sceneShapes.size + (firstFrame?.layerShapes?.get(it.id)?.size ?: 0) }
        val strokeCount = visible.sumOf { it.sceneStrokes.size + (firstFrame?.layerDrawings?.get(it.id)?.size ?: 0) }
        val textCount = visible.sumOf { it.sceneTexts.size }
        val poseCount = visible.count { (activePosesByLayer[it.id] ?: it.skeletonPose) != null }
        val bgPhrase = describeBackgroundSynthesized(scene)
        val unitDesc = if (project.isStaticGraphic) {
            if (project.scenes.size == 1) "Single-page static layout (${project.canvasWidth}×${project.canvasHeight}px)"
            else "Slide ${scene.orderIndex + 1} of ${project.scenes.size} in static deck (${project.canvasWidth}×${project.canvasHeight}px)"
        } else {
            val durSec = String.format(Locale.US, "%.1f", scene.effectiveDurationMs(project.fps) / 1000f)
            "Animation scene ${scene.orderIndex + 1} of ${project.scenes.size} (${durSec}s @ ${project.fps} FPS, ${scene.motionTracks.size} motion track(s))"
        }
        val contentsSummary = buildList {
            if (textCount > 0) add("$textCount text element(s)")
            if (shapeCount > 0) add("$shapeCount geometric shape(s)")
            if (strokeCount > 0) add("$strokeCount drawn stroke(s)")
            if (poseCount > 0) add("$poseCount 2D character rig(s)")
        }.joinToString(", ").ifBlank { "no foreground artwork yet (backdrop only)" }
        return "$unitDesc on $bgPhrase with ${visible.size} visible layer(s) containing $contentsSummary."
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
        val orderedLayers = scene.orderedLayers()
        appendLine("## Simple AI Quick-Read Summary (Easy Read for Any Model)")
        if (project.isStaticGraphic) {
            val scopeLabel = if (project.scenes.size == 1) "a single-page static graphic" else "Slide #${scene.orderIndex + 1} of ${project.scenes.size}"
            appendLine("- **Goal**: Build **$scopeLabel** (`${scene.name}`) — an independent static artboard/page (NOT a video or animation) sized **${w}×${h} px** (${project.aspectRatioLabel}).")
        } else {
            val durSec = String.format(Locale.US, "%.1f", scene.effectiveDurationMs(project.fps) / 1000f)
            appendLine("- **Goal**: Build Scene #${scene.orderIndex + 1} (`${scene.name}`), a **${durSec}s animation** (${project.fps} FPS) sized **${w}×${h} px** (${project.aspectRatioLabel}).")
        }
        val briefOrAuto = project.creativeBrief.ifBlank {
            synthesizeSceneLayoutSummary(project, scene, orderedLayers, firstFrame, activePosesByLayer)
        }
        appendLine("- **What this shows**: $briefOrAuto")
        val bgSummary = scene.background.environmentDescription.ifBlank {
            describeBackgroundSynthesized(scene)
        }
        appendLine("- **Background**: $bgSummary (base color ${formatColorWithName(scene.background.primaryColorHex)}${if (!scene.background.imageUri.isNullOrBlank()) ", imported image: `${scene.background.imageUri}`" else ""}).")
        appendLine(
            "- **How to draw it**: " + if (sketchAsDirectionOnly) {
                val styleExtra = externalStyleGuideNote.trim().takeIf { it.isNotBlank() }?.let { " Style guide: $it" } ?: ""
                "The sketches below are **layout, pose, and motion blocking only** — ALWAYS upgrade stick figures, basic shapes, single-line horizons/mountains, and rough underlines into **polished, expressive illustration or clean design** (full characters with clothing/hair/expression, layered atmospheric scenery/sun/clouds/lighting, and crisp accents; NEVER draw literal stickmen or raw black outlines).$styleExtra"
            } else {
                "Keep the exact hand-drawn look, strokes, and colors described below."
            }
        )
        val visibleLayers = orderedLayers.filter { it.visible }
        val allSceneShapes = visibleLayers.flatMap { it.sceneShapes }
        val allSceneTexts = visibleLayers.flatMap { it.sceneTexts }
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
                val layerIsUnlabelled = layer.semantic.isUnlabelled()
                val parts = buildList {
                    if (shapes.isNotEmpty()) {
                        val shapeList = if (layerIsUnlabelled) {
                            shapes.take(3).joinToString("; ") { synthesizeShapeIntent(it, w, h, allSceneTexts, project.isStaticGraphic) }
                        } else {
                            shapes.take(3).joinToString(", ") { sh ->
                                sh.semantic.displayLabel("").ifBlank { synthesizeShapeIntent(sh, w, h, allSceneTexts, project.isStaticGraphic) }
                            }
                        }
                        add("${shapes.size} shape(s): $shapeList")
                    }
                    if (strokes.isNotEmpty()) {
                        val strokeList = if (layerIsUnlabelled) {
                            strokes.take(3).joinToString("; ") { st ->
                                val simp = simplifyPolyline(st.points, 10)
                                val desc = classifyStrokeShape(st.points, simp, st.isFilledLoop)
                                st.semanticLabel?.takeIf { it.isNotBlank() } ?: if (sketchAsDirectionOnly) {
                                    "$desc (blocking guide)"
                                } else {
                                    "$desc (${formatColorWithName(st.colorHex)})"
                                }
                            }
                        } else {
                            strokes.take(3).mapNotNull { it.semanticLabel?.takeIf { lbl -> lbl.isNotBlank() } }
                                .joinToString(", ")
                                .ifBlank { "${strokes.size} blocking stroke(s)" }
                        }
                        add("${strokes.size} drawn stroke(s): $strokeList")
                    }
                    if (layer.sceneTexts.isNotEmpty()) {
                        add("text " + layer.sceneTexts.joinToString(", ") {
                            "\"${it.text}\" [${synthesizeTextIntent(it, w, h, allSceneShapes)}]"
                        })
                    }
                    val pose = activePosesByLayer[layer.id] ?: layer.skeletonPose
                    if (pose != null) add(synthesizePoseIntent(pose, w, h))
                }.joinToString(" | ").ifBlank { "FX / empty holder" }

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
        if (sketchAsDirectionOnly) {
            appendLine("  4. Keep the subjects, text strings, placements, and timings from steps 1–3 faithful (never invent unrelated topics or extra copy), while **upgrading every stickman, basic shape, and rough line into rich, polished production artwork** (NEVER copy raw stick figures, yellow-circle heads, or wobbly outlines literally).")
        } else {
            appendLine("  4. Faithfully preserve the exact drawn strokes, shapes, colors, and hand-drawn sketch style as written.")
        }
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

    fun generateFrameSequenceMarkdown(
        project: FramePilotProject,
        scene: Scene,
        sketchAsDirectionOnly: Boolean = project.exportSketchAsDirectionOnly
    ): String {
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
        if (sketchAsDirectionOnly) {
            sb.appendLine("- **Art Direction Rule**: Treat cel drawings and 2D poses strictly as timing, action, and silhouette blocking—never trace rough sketch lines or stick figures literally.")
        }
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

            if (!sketchAsDirectionOnly && (totalStrokes > 0 || totalShapes > 0 || frame.layerPoses.isNotEmpty() || tickStates.values.any { it.isStatic && it.visible && !it.hasEndedHold })) {
                sb.appendLine("```text")
                sb.appendLine(buildVisualAsciiCanvas(w, h, orderedLayers, frame, tickStates))
                sb.appendLine("```")
            }

            frame.layerShapes.forEach { (layerId, shapes) ->
                val layer = scene.layers.find { it.id == layerId }
                if (layer?.visible == false) return@forEach
                val layerName = layer?.name ?: layerId
                shapes.forEach { sh ->
                    sb.appendLine("  - [$layerName shape] " + summarizeShape(sh, w, h, isStaticGraphic = project.isStaticGraphic, omitLiteralSketchColors = sketchAsDirectionOnly))
                }
            }
            frame.layerPoses.forEach { (layerId, pose) ->
                val layer = scene.layers.find { it.id == layerId }
                if (layer?.visible == false) return@forEach
                val layerName = layer?.name ?: layerId
                val jointsSummary = if (sketchAsDirectionOnly) {
                    val poseIntent = synthesizePoseIntent(pose, w, h)
                    val keyJoints = listOf("head", "rightHand", "leftHand", "hip")
                        .mapNotNull { j -> pose.joints[j]?.let { "$j=[${describePercentCoords(it.x, it.y, w, h)}]" } }
                        .joinToString(", ")
                    "$poseIntent ($keyJoints)"
                } else {
                    pose.joints.entries.sortedBy { it.key }
                        .joinToString(", ") { (k, pt) -> "$k=(${fmt(pt.x)},${fmt(pt.y)})" }
                }
                sb.appendLine("  - [$layerName pose '${pose.name}']: $jointsSummary")
            }
            frame.layerDrawings.forEach { (layerId, strokes) ->
                val layer = scene.layers.find { it.id == layerId }
                if (layer?.visible == false) return@forEach
                val layerName = layer?.name ?: layerId
                strokes.forEach { st ->
                    sb.appendLine("  - [$layerName] " + summarizeStroke(st, w, h, includeTrace = !sketchAsDirectionOnly, omitLiteralSketchColors = sketchAsDirectionOnly))
                }
            }
            sb.appendLine()
        }
        return sb.toString()
    }

    fun fmt(v: Float): String = String.format(Locale.US, "%.1f", v)
}
