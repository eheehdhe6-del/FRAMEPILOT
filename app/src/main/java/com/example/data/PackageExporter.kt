package com.example.data

import com.example.domain.model.BackgroundType
import com.example.domain.model.CURRENT_SCHEMA_VERSION
import com.example.domain.model.DrawingTool
import com.example.domain.model.FramePilotProject
import com.example.domain.model.Scene
import com.example.domain.model.ShapeType
import com.example.engine.MotionEvaluator
import com.example.engine.RigEngine
import com.example.engine.SpatialMapGenerator
import com.example.engine.TimelineEngine
import com.squareup.moshi.Types
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

data class ExportOptions(
    val sketchAsDirectionOnly: Boolean = true,
    val externalStyleGuideNote: String = ""
)

data class ExportedPackage(
    val rootFolderName: String,
    val files: Map<String, String>
)

object PackageExporter {

    fun generatePackage(
        project: FramePilotProject,
        options: ExportOptions = ExportOptions(
            sketchAsDirectionOnly = project.exportSketchAsDirectionOnly,
            externalStyleGuideNote = project.exportStyleGuideNote
        )
    ): ExportedPackage {
        val cleanStyleNote = options.externalStyleGuideNote.trim()
        val effectiveOptions = options.copy(externalStyleGuideNote = cleanStyleNote)
        val normalized = ProjectSerializer.normalizeProject(
            project.copy(
                exportSketchAsDirectionOnly = effectiveOptions.sketchAsDirectionOnly,
                exportStyleGuideNote = cleanStyleNote
            )
        )
        val safeName = normalized.name.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "framepilot-project" }
        val root = "FramePilot-$safeName"

        val files = linkedMapOf<String, String>()
        val projectJson = ProjectSerializer.toJson(normalized)
        val warnings = SpatialMapGenerator.collectWarnings(normalized)

        if (normalized.isStaticGraphic) {
            val slidesDeckJson = buildSlidesDeckJson(normalized, effectiveOptions, includeRawPoints = true, includePrimitiveArrays = true)
            val promptSlidesJson = if (effectiveOptions.sketchAsDirectionOnly) {
                buildSlidesDeckJson(normalized, effectiveOptions, includeRawPoints = false, includePrimitiveArrays = false)
            } else slidesDeckJson
            val openCodePrompt = buildOpenCodePrompt(normalized, warnings, effectiveOptions, embeddedDeckJson = promptSlidesJson)
            files["OPENCODE-PROMPT.md"] = openCodePrompt
            files["slides-deck.json"] = slidesDeckJson
            files["design-brief.md"] = buildStaticDesignBrief(normalized)
            files["sketches/spatial-map.md"] = buildAllSpatialMaps(normalized, effectiveOptions)
            files["layers/layers-catalogue.md"] = buildLayersCatalogue(normalized)
            files["project.json"] = projectJson
            files["project-schema.json"] = buildSchemaJson(normalized)
            files["README.md"] = buildReadme(normalized, effectiveOptions)
            files["START-HERE.md"] = buildStartHere(normalized, warnings.size, effectiveOptions)
            files["accessibility/missing-info-warnings.md"] = buildWarningsMarkdown(warnings)
            files["skills/opencode-implementation-guide.md"] = buildOpenCodeSkillGuide(normalized, effectiveOptions)

            normalized.scenes.sortedBy { it.orderIndex }.forEachIndexed { idx, scene ->
                val num = idx + 1
                files["assets/slide_${num}_${scene.id}.svg"] = buildSceneSvg(normalized, scene)
            }
        } else {
            val animationDeckJson = buildAnimationDeckJson(normalized, effectiveOptions, includeRawPoints = true, includePrimitiveArrays = true)
            val promptAnimationJson = if (effectiveOptions.sketchAsDirectionOnly) {
                buildAnimationDeckJson(normalized, effectiveOptions, includeRawPoints = false, includePrimitiveArrays = false)
            } else animationDeckJson
            files["OPENCODE-PROMPT.md"] = openCodePromptWithAnimation(normalized, warnings, effectiveOptions, promptAnimationJson)
            files["animation-deck.json"] = animationDeckJson
            files["project.json"] = projectJson
            files["project-schema.json"] = buildSchemaJson(normalized)
            files["README.md"] = buildReadme(normalized, effectiveOptions)
            files["START-HERE.md"] = buildStartHere(normalized, warnings.size, effectiveOptions)
            files["creative-direction.md"] = buildCreativeDirection(normalized)
            files["animation-plan.md"] = buildAnimationPlan(normalized)
            files["sketches/spatial-map.md"] = buildAllSpatialMaps(normalized, effectiveOptions)
            files["frames/frames-sequence.md"] = buildAllFramesMarkdown(normalized, effectiveOptions)
            files["layers/layers-catalogue.md"] = buildLayersCatalogue(normalized)
            files["motion/motion-specs.md"] = buildMotionSpecs(normalized)
            files["accessibility/missing-info-warnings.md"] = buildWarningsMarkdown(warnings)
            files["skills/opencode-implementation-guide.md"] = buildOpenCodeSkillGuide(normalized, effectiveOptions)

            normalized.scenes.sortedBy { it.orderIndex }.forEachIndexed { idx, scene ->
                val num = idx + 1
                files["scenes/scene_${num}_${scene.id}.md"] = SpatialMapGenerator.generateSceneSpatialMap(
                    project = normalized,
                    scene = scene,
                    sketchAsDirectionOnly = effectiveOptions.sketchAsDirectionOnly,
                    externalStyleGuideNote = cleanStyleNote
                )
                files["scenes/scene_${num}_${scene.id}.json"] = ProjectSerializer.moshi.adapter(Scene::class.java).indent("  ").toJson(scene)
                files["assets/scene_${num}_${scene.id}.svg"] = buildSceneSvg(normalized, scene)
            }
        }

        files["package-manifest.json"] = buildManifestJson(normalized, files.keys.toList(), effectiveOptions)
        return ExportedPackage(rootFolderName = root, files = files)
    }

    private fun openCodePromptWithAnimation(
        project: FramePilotProject,
        warnings: List<com.example.engine.MissingInfoWarning>,
        options: ExportOptions,
        animationDeckJson: String
    ): String = buildOpenCodePrompt(project, warnings, options, embeddedDeckJson = animationDeckJson)

    fun exportToZipBytes(
        project: FramePilotProject,
        options: ExportOptions = ExportOptions(
            sketchAsDirectionOnly = project.exportSketchAsDirectionOnly,
            externalStyleGuideNote = project.exportStyleGuideNote
        )
    ): ByteArray {
        val pkg = generatePackage(project, options)
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            pkg.files.forEach { (relPath, content) ->
                val entry = ZipEntry("${pkg.rootFolderName}/$relPath")
                zos.putNextEntry(entry)
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun buildReadme(project: FramePilotProject, options: ExportOptions): String = buildString {
        appendLine("# ${project.name} — FramePilot ${if (project.isStaticGraphic) "Multi-Slide Static Graphic Direction" else "Production"} Package")
        appendLine()
        if (project.isStaticGraphic) {
            appendLine("This canonical FramePilot package bundles all **${project.scenes.size} static slide(s)** into one unified output (`OPENCODE-PROMPT.md` + `slides-deck.json`) with exact layout geometry, imported base image references, palette, 2D ASCII spatial maps, and semantic annotations so text-only AI coding agents (such as OpenCode) can build the entire multi-page static deck in one pass—**NOT a video or animation**.")
        } else {
            appendLine("This canonical FramePilot package contains complete geometric, structural, semantic, and timing instructions for text-only AI coding agents (such as OpenCode) and supports lossless re-import into FramePilot.")
        }
        appendLine()
        appendLine("## Project Overview")
        appendLine("- **Project ID**: `${project.id}`")
        appendLine("- **Deliverable Type**: " + if (project.isStaticGraphic) "**MULTI-PAGE STATIC GRAPHIC / SLIDE DECK (NOT a video, reel, or animation)**" else "Animation / Reel")
        appendLine("- **Schema Version**: `$CURRENT_SCHEMA_VERSION`")
        appendLine("- **Canvas**: ${project.canvasWidth} × ${project.canvasHeight} px (${project.aspectRatioLabel})")
        if (!project.isStaticGraphic) {
            appendLine("- **Frame Rate**: ${project.fps} FPS")
            appendLine("- **Scenes**: ${project.scenes.size} | **Total Duration**: ${project.totalDurationMs} ms")
        } else {
            appendLine("- **Slides**: ${project.scenes.size} ordered static artboard(s)")
            if (project.creativeBrief.isNotBlank()) {
                appendLine("- **Design Brief**: ${project.creativeBrief}")
            }
        }
        appendLine("- **Coordinate Convention**: Origin `(0, 0)` at top-left, `+X` right, `+Y` down.")
        appendLine(
            "- **Sketch Interpretation Mode**: " + if (options.sketchAsDirectionOnly) {
                if (project.isStaticGraphic) {
                    "Direction-Only Blueprint (rough sketches & callouts specify composition, placement, and hierarchy only; follow user's skill.md or target graphic style for final craft)"
                } else {
                    "Direction-Only Blueprint (rough sketches & stickman rigs specify layout, pose, and motion only; follow user's skill.md or target style for final visual craft)"
                }
            } else {
                "Faithful Sketch Reconstruction (closely preserve drawn shapes, strokes, and style)"
            }
        )
        if (options.sketchAsDirectionOnly && options.externalStyleGuideNote.isNotBlank()) {
            appendLine("- **Target Style / `skill.md` Reference**: ${options.externalStyleGuideNote}")
        }
        appendLine()
        appendLine("## Package Contents")
        appendLine("- `START-HERE.md` — Reading order for humans and AI coding agents")
        appendLine("- `OPENCODE-PROMPT.md` — Ready-to-paste unified prompt with complete ${if (project.isStaticGraphic) "multi-slide layout, image, coordinate, and embedded `slides-deck.json` context" else "scene, coordinate, and motion"} context")
        if (project.isStaticGraphic) {
            appendLine("- `slides-deck.json` — Single combined JSON deck spec with an ordered `slides` array, spatial relationships, synthesized element intents, and inline `schemaDocumentation`")
        } else {
            appendLine("- `animation-deck.json` — Unified AI-ready animation JSON spec with ordered `scenes`, spatial relationships, synthesized element intents, timing/motion tracks, and inline `schemaDocumentation`")
        }
        appendLine("- `project.json` — Lossless canonical FramePilot v$CURRENT_SCHEMA_VERSION project data")
        appendLine("- `project-schema.json` — Field definitions, inline `fieldDescriptions`, and coordinate convention")
        if (project.isStaticGraphic) {
            appendLine("- `design-brief.md` — Static deck dimensions, deliverable brief, palette with color names, base images & slide notes")
        } else {
            appendLine("- `creative-direction.md` — Reel/Short plan, voiceover, captions, music, and SFX")
            appendLine("- `animation-plan.md` — Unified timeline across backgrounds, characters, frames, motion, text, and camera")
        }
        appendLine("- `sketches/spatial-map.md` — True 2D Visual ASCII Canvas Render + exact geometry & stroke polylines")
        if (!project.isStaticGraphic) {
            appendLine("- `frames/frames-sequence.md` — Chronological frame-by-frame visual renders, shapes, poses & drawings")
        }
        appendLine("- `layers/layers-catalogue.md` — Z-ordered layer hierarchy & depth relationships")
        if (!project.isStaticGraphic) {
            appendLine("- `motion/motion-specs.md` — Orbits, paths, keyframes, easing, morphs, particles & camera")
        }
        appendLine("- `accessibility/missing-info-warnings.md` — Honest list of unlabelled items")
        appendLine("- `assets/*.svg` — Full vector SVG canvas snapshots (shapes, smoothed strokes, text, gradients)")
    }

    private fun buildStartHere(project: FramePilotProject, warningCount: Int, options: ExportOptions): String = buildString {
        appendLine("# START HERE — OpenCode & AI Agent Reading Order")
        appendLine()
        if (project.isStaticGraphic) {
            appendLine("You do **NOT** need vision or image-reading capabilities to see or build this multi-page static graphic deck.")
            appendLine()
            appendLine("> **DELIVERABLE TYPE = MULTI-PAGE STATIC GRAPHIC / SLIDE DECK (NOT A VIDEO / REEL / ANIMATION)**: Output **${project.scenes.size} independent static visual artboard(s)/slide(s)** at exact dimensions **${project.canvasWidth}×${project.canvasHeight}px**. Do **NOT** generate a video, FPS loop, timeline, or frame-by-frame animation.")
            appendLine()
        } else {
            appendLine("You do **NOT** need vision or image-reading capabilities to see or build this animation.")
            appendLine()
        }
        if (options.sketchAsDirectionOnly) {
            if (project.isStaticGraphic) {
                appendLine("> **CRITICAL ART DIRECTION RULE (SKETCH = DIRECTION ONLY)**: Treat rough freehand strokes, boxes, arrows, and markup callouts strictly as spatial layout, proportions, and visual hierarchy. Polish the final graphic design cleanly in the user's requested style or `skill.md`.")
            } else {
                appendLine("> **CRITICAL ART DIRECTION RULE (SKETCH = DIRECTION ONLY)**: The simplicity or roughness of the drawings and stickman figures in this export must **NOT** equal the visual quality of your output. Treat every rough stroke, basic shape, and stickman rig strictly as spatial layout, pose, scale, and motion direction. If the user supplied a `skill.md` or style guide, **follow that `skill.md` / target style**—not the raw stickman/sketch style.")
            }
            if (options.externalStyleGuideNote.isNotBlank()) {
                appendLine("> **Target Style / `skill.md` Note**: ${options.externalStyleGuideNote}")
            }
            appendLine()
        }
        appendLine("## Quick 4-Step Guide (Works for Any AI Model)")
        if (project.isStaticGraphic) {
            appendLine("- **Step 1**: You are creating a **${project.scenes.size}-page static graphic/slide deck** (`${project.canvasWidth}×${project.canvasHeight}px` per slide) — NOT a video.")
            appendLine("- **Step 2**: Read `OPENCODE-PROMPT.md` or parse `slides-deck.json` — both contain the entire ordered `slides` array, `synthesizedIntent`, spatial relationships, and inline `schemaDocumentation` in one place.")
            appendLine("- **Step 3**: For each slide, place layers from back to front (`zIndex` 0 -> N) using the `% across / % down` and `alignment` cues (0%,0% = top-left).")
            appendLine("- **Step 4**: Use `design-brief.md`, `sketches/spatial-map.md`, `assets/slide_*.svg`, or `project.json` if you need extra details.")
        } else {
            appendLine("- **Step 1**: You are creating an **animation/reel** (`${project.canvasWidth}×${project.canvasHeight}px`, ${project.fps} FPS, ${project.totalDurationMs} ms).")
            appendLine("- **Step 2**: Read `OPENCODE-PROMPT.md` starting from the **System Execution Rules** and **Simple AI Quick-Read Summary** (or parse `animation-deck.json` + `schemaDocumentation`).")
            appendLine("- **Step 3**: Build each scene in order, drawing visible layers back to front (`zIndex` 0 -> N) using `% across / % down` (0%,0% = top-left).")
            appendLine("- **Step 4**: Apply the listed movements/frames/camera notes. Use `animation-deck.json`, `project.json`, or `assets/*.svg` for exact code data.")
        }
        appendLine()
        if (project.isStaticGraphic) {
            appendLine("1. Read `OPENCODE-PROMPT.md` (or parse `slides-deck.json`) for the unified multi-slide 2D Visual ASCII Renders, exact pixel dimensions, imported base images, palettes with color names, Z-ordered layers, shapes, text, stroke markups, synthesized intents, and slide notes.")
            appendLine("2. Inspect `design-brief.md` for the deck brief, custom dimensions, and slide summaries.")
            appendLine("3. Read `sketches/spatial-map.md` and `layers/layers-catalogue.md` for full depth hierarchy and exact normalized/pixel geometry.")
            appendLine("4. Parse `slides-deck.json`, `project.json`, or `assets/slide_*.svg` programmatically if generating HTML/CSS, Slide Deck UI, SVG, Canvas, Email HTML, or Compose code directly from geometry.")
        } else {
            appendLine("1. Read `OPENCODE-PROMPT.md` (or parse `animation-deck.json`) for the self-contained 2D Visual ASCII Canvas Render, palette with color names, exact geometry, synthesized layout intents, stroke traces, poses, cels, and motion plan.")
            appendLine("2. Inspect `creative-direction.md` for Reel timing, voiceover, captions, and audio cues.")
            appendLine("3. Read `sketches/spatial-map.md` for full per-scene visual renders, depth order, spatial relationships, and polyline geometry.")
            appendLine("4. Read `motion/motion-specs.md` and `frames/frames-sequence.md` for exact movement, easing, and cel timings.")
            appendLine("5. Parse `animation-deck.json`, `project.json`, or `assets/*.svg` programmatically if generating Remotion, Canvas, SVG/CSS, Lottie, or Compose code directly from geometry.")
        }
        appendLine()
        appendLine("> **Missing Information Warnings**: $warningCount item(s) flagged in `accessibility/missing-info-warnings.md`. Any unlabelled element is explicitly marked `unlabelled` alongside its deterministic geometric synthesis (`synthesizedIntent`)—never invent unrelated topics or unauthored text copy.")
    }

    private fun buildOpenCodePrompt(
        project: FramePilotProject,
        warnings: List<com.example.engine.MissingInfoWarning>,
        options: ExportOptions,
        embeddedDeckJson: String? = null
    ): String = buildString {
        val orderedScenes = project.scenes.sortedBy { it.orderIndex }
        val modeTag = when {
            project.isStaticGraphic && orderedScenes.size <= 1 -> "Single-Page Static Graphic Direction"
            project.isStaticGraphic -> "Multi-Slide Static Graphic Direction"
            else -> "Production Animation Prompt"
        }
        val jsonFileName = if (project.isStaticGraphic) "slides-deck.json" else "animation-deck.json"
        appendLine("# OpenCode $modeTag — ${project.name}")
        appendLine()
        appendLine("## SYSTEM EXECUTION RULES (READ FIRST — STRICT AI AGENT CONTRACT)")
        appendLine("1. **Deliverable Mode Lock**: " + when {
            project.isStaticGraphic && orderedScenes.size <= 1 ->
                "Mode is **SINGLE-PAGE STATIC GRAPHIC** (`1` standalone artboard, `${project.canvasWidth}×${project.canvasHeight}px`). Do NOT generate video timelines, FPS loops, or motion keyframes."
            project.isStaticGraphic ->
                "Mode is **MULTI-PAGE STATIC SLIDE DECK** (`${orderedScenes.size}` ordered static artboards, `${project.canvasWidth}×${project.canvasHeight}px` each). Do NOT generate video timelines, FPS loops, or keyframed animation."
            else ->
                "Mode is **ANIMATION / REEL** (`${orderedScenes.size}` scene(s), `${project.canvasWidth}×${project.canvasHeight}px`, `${project.fps} FPS`, `${project.totalDurationMs} ms` total). Render scenes in `orderIndex` order using Hard Cuts (0ms) between scenes."
        })
        appendLine("2. **JSON Parsing Protocol (`$jsonFileName`)**: " + if (options.sketchAsDirectionOnly) {
            "Use the compact semantic blueprint JSON at the bottom (read `schemaDocumentation` first) for layer order, bounding boxes, text copy, poses, and timing. Do NOT seek raw wireframe stroke coordinates to trace literally—render polished studio-grade visuals instead."
        } else {
            "Parse the unified JSON specification embedded at the bottom of this prompt (or `$jsonFileName` in the package). Read `schemaDocumentation` first so every field name, unit, and rule is unambiguous."
        })
        appendLine("3. **Coordinate & Depth Math**: Origin `(0, 0)` is **TOP-LEFT**. Convert normalized coordinates via `xPx = normX * ${project.canvasWidth}`, `yPx = normY * ${project.canvasHeight}`. Render `layers` strictly in ascending `zIndex` order (`0` = deepest layer just above background, higher = closer to viewer). Omit any layer with `visible == false`.")
        appendLine("4. **Separate Direction vs. Geometry**: Use **Creative & Aesthetic Direction** (mood, color palette, style brief, slide/scene notes, motion intent) for visual craft, and **Structural Geometry** (`boundingBox`, `alignment`, `spatialRelationships`, `texts`, `2D pose`) for placement, proportions, and timing.")
        appendLine(
            "5. **Sketch Fidelity Rule**: " + if (options.sketchAsDirectionOnly) {
                val styleRef = options.externalStyleGuideNote.trim().takeIf { it.isNotBlank() }?.let { " Follow creator style directive: `$it`." } ?: ""
                if (project.isStaticGraphic) {
                    "`sketchAsDirectionOnly = true` — NEVER copy rough wireframe boxes, crude arrows, or jagged underlines literally! Treat every drawn shape and stroke strictly as layout blocking and hierarchy, and upgrade them into crisp UI cards, clean vector badges, refined dividers, and polished typography.$styleRef"
                } else {
                    "`sketchAsDirectionOnly = true` — NEVER trace stick figures, yellow-circle heads, black stick limbs, zig-zag landscape strokes, or rough brush underlines literally! Treat them strictly as placement/pose blocking and upgrade every element into **polished production illustration or clean graphic design** (full characters with hair/outfit/expression, layered atmospheric sky/hills/lighting, clean typography accents).$styleRef"
                }
            } else {
                "`sketchAsDirectionOnly = false` — Faithfully preserve the creator's drawn strokes, shapes, colors, and proportions."
            }
        )
        appendLine("6. **Subject Truth vs. Craft Upgrade**: When creator labels or notes are blank (`unlabelled`), never invent unrelated brand names, topics, or extra headline copy—keep the creator's exact layout zones, text strings, and synthesized roles (`synthesizedIntent`)." + if (options.sketchAsDirectionOnly) " At the same time, DO enrich visual craft with polished surfaces, lighting, depth, character detail, and clean styling so the final output looks studio-made rather than a rough wireframe." else "")
        appendLine()

        if (project.isStaticGraphic) {
            val staticHeader = if (orderedScenes.size <= 1) {
                "## DELIVERABLE TYPE: SINGLE-PAGE STATIC GRAPHIC (NOT A VIDEO)"
            } else {
                "## DELIVERABLE TYPE: MULTI-PAGE STATIC GRAPHIC / SLIDE DECK (NOT A VIDEO)"
            }
            appendLine(staticHeader)
            if (orderedScenes.size <= 1) {
                appendLine("> Output **1 standalone static visual design/layout** at **${project.canvasWidth}×${project.canvasHeight}px** (`${project.aspectRatioLabel}`) — **NOT a video, reel, FPS loop, or animation**.")
            } else {
                appendLine("> Output this **${orderedScenes.size}-slide static graphic deck** (`1..${orderedScenes.size}`) at **${project.canvasWidth}×${project.canvasHeight}px** (`${project.aspectRatioLabel}`) each — **NOT a video, reel, FPS loop, or animation**.")
            }
            appendLine()
        }
        if (options.sketchAsDirectionOnly) {
            appendLine("## IMPORTANT: Sketch Fidelity ≠ Final Output Style (Direction Only)")
            if (project.isStaticGraphic) {
                appendLine("> **READ FIRST — SKETCH & MARKUP ARE LAYOUT DIRECTION ONLY**: Rough boxes, circles, arrows, and strokes indicate **composition, hierarchy, and placement**—NOT final art. Upgrade them into crisp, production-grade graphic design following the creator's brief or `skill.md`.")
            } else {
                appendLine("> **READ FIRST — DO NOT COPY ROUGH SKETCH OR STICKMAN STYLE**: Every rough stroke, basic shape, and 2D stickman rig below is **strictly spatial blocking, pose, scale, and motion direction**—NEVER render crude stick figures or wireframe lines as final art. Follow the creator's brief or `skill.md` for full character illustration, layered scenery, and polish.")
            }
            if (options.externalStyleGuideNote.isNotBlank()) {
                appendLine("> **Creator Style / `skill.md` Directive**: ${options.externalStyleGuideNote}")
            }
            appendLine()
        } else {
            appendLine("> **Visual Mode — Faithful Sketch Reconstruction**: Closely preserve the drawn shapes, strokes, proportions, and visual style captured below.")
            appendLine()
        }
        if (project.isStaticGraphic) {
            val specSummary = if (options.sketchAsDirectionOnly) {
                "Gives text-only AI models (including OpenCode) complete spatial, compositional, typography, base-image, and hierarchy direction for all **${orderedScenes.size} slide(s)** in one combined static deck."
            } else {
                "Gives text-only AI models (including OpenCode) exact sight of all **${orderedScenes.size} slide(s)** in one combined deck using aspect-accurate 2D Visual ASCII Renders, base image/color backdrops, extracted palettes with human-readable color names, geometric shapes, text placements, polyline stroke markups, spatial relationships, and a complete unified `slides-deck.json` payload."
            }
            appendLine("> **Zero-Vision Complete Static Deck Specification**: $specSummary")
            appendLine()
            appendLine("- **Deliverable Type**: ${if (orderedScenes.size <= 1) "Single-Page Static Graphic (NOT a video)" else "Multi-Page Static Graphic / Slide Deck (NOT a video)"}")
            appendLine("- **Page Layout Mode**: ${if (orderedScenes.size <= 1) "Single-Page Static Graphic (1 standalone slide)" else "Multi-Page Static Deck (${orderedScenes.size} ordered slides)"}")
            appendLine("- **Slide Count**: ${orderedScenes.size} ordered slide(s)")
            appendLine("- **Target Slide Size**: ${project.canvasWidth}×${project.canvasHeight}px (${project.aspectRatioLabel})")
        } else {
            val specSummary = if (options.sketchAsDirectionOnly) {
                "This self-contained blueprint gives text-only AI models (including OpenCode) complete spatial composition, scene narrative, character-pose blocking, theme palette, and unified motion/camera direction."
            } else {
                "This self-contained prompt gives text-only AI models (including OpenCode) exact sight of everything drawn on the canvas using an aspect-accurate 2D Visual ASCII Canvas Render, extracted color palette with color names, geometric shape classifications, simplified polyline coordinates, vector shapes, 2D skeleton joints, frame-by-frame cels, motion/camera specs, and a unified `animation-deck.json` payload."
            }
            appendLine("> **Zero-Vision Complete Visual Specification**: $specSummary")
            appendLine()
            appendLine("- **Deliverable Type**: Animation / Reel")
            appendLine("- **Target Format**: ${project.canvasWidth}×${project.canvasHeight} (${project.aspectRatioLabel}) at ${project.fps} FPS")
            appendLine("- **Total Duration**: ${project.totalDurationMs} ms across ${project.scenes.size} scene(s)")
        }
        appendLine("- **Coordinate System**: Origin `(0, 0)` at **TOP-LEFT**. `+X` increases **RIGHT** (`0..${project.canvasWidth}`, norm `0.0..1.0`). `+Y` increases **DOWNWARD** (`0..${project.canvasHeight}`, norm `0.0..1.0`).")
        appendLine("- **Creator Brief**: ${project.creativeBrief.ifBlank { "(none supplied — see synthesized layout overview & structural blueprint below)" }}")
        appendLine()
        orderedScenes.forEachIndexed { idx, scene ->
            val orderedLayers = scene.orderedLayers()
            val orderedFrames = TimelineEngine.normalizeOrder(scene.frames)
            val firstFrame = orderedFrames.firstOrNull()
            val tick1States = TimelineEngine.evaluateSceneLayersAtTick(scene, 1)
            val firstFramePoses = if (project.isStaticGraphic) emptyMap() else RigEngine.buildActivePosesByLayer(scene, firstFrame, tick1States)

            if (project.isStaticGraphic) {
                appendLine("## Slide ${idx + 1} of ${orderedScenes.size}: ${scene.name} (${project.canvasWidth}×${project.canvasHeight}px)")
            } else {
                appendLine("## Scene ${idx + 1} of ${orderedScenes.size}: ${scene.name} (${scene.effectiveDurationMs(project.fps)} ms)")
            }
            appendLine("### A. Creative & Aesthetic Direction")
            appendLine("- **Auto-Synthesized Overview**: ${SpatialMapGenerator.synthesizeSceneLayoutSummary(project, scene, orderedLayers, firstFrame, firstFramePoses)}")
            appendLine("- **Background**: ${scene.background.type.label} (${SpatialMapGenerator.formatColorWithName(scene.background.primaryColorHex)} -> ${SpatialMapGenerator.formatColorWithName(scene.background.secondaryColorHex)}, angle=${SpatialMapGenerator.fmt(scene.background.gradientAngleDeg)}°) — ${scene.background.environmentDescription.ifBlank { "unlabelled (${SpatialMapGenerator.describeBackgroundSynthesized(scene)})" }}")
            if (!scene.background.imageUri.isNullOrBlank()) {
                appendLine("- **Imported Base Image**: `${scene.background.imageUri}` (creator placed layout/markup sketches directly over this image)")
            }
            if (scene.background.elementsDescription.isNotEmpty()) {
                appendLine("- **Background Elements**: ${scene.background.elementsDescription.joinToString("; ")}")
            }
            if (scene.notes.isNotBlank()) {
                appendLine("- **Layout & Export Notes**: ${scene.notes}")
            }
            val palette = collectScenePalette(scene, excludeWireframeSketchColors = options.sketchAsDirectionOnly)
            if (palette.isNotEmpty()) {
                val paletteNote = if (options.sketchAsDirectionOnly) {
                    " _(mood & accent palette — harmonize, shade, and polish naturally; never trace raw charcoal/placeholder outlines)_"
                } else ""
                appendLine("- **Colors Used**: ${palette.joinToString(", ") { SpatialMapGenerator.formatColorWithName(it) }}$paletteNote")
            }
            appendLine()

            append(
                SpatialMapGenerator.buildPlainEnglishSceneSummary(
                    project = project,
                    scene = scene,
                    firstFrame = firstFrame,
                    activePosesByLayer = firstFramePoses,
                    sketchAsDirectionOnly = options.sketchAsDirectionOnly,
                    externalStyleGuideNote = options.externalStyleGuideNote
                )
            )
            appendLine()

            appendLine("### B. Structural Geometry & Spatial Relationships")
            val relationships = SpatialMapGenerator.computeSpatialRelationships(project, scene, firstFrame, firstFramePoses)
            if (relationships.isNotEmpty()) {
                relationships.forEach { rel ->
                    appendLine("- $rel")
                }
                appendLine()
            }
            appendLine("### 2D Visual Canvas Render (What the Creator Sees)")
            if (options.sketchAsDirectionOnly) {
                appendLine(
                    if (project.isStaticGraphic) {
                        "_Layout & composition direction only: use these zones, shapes, arrows, text placements, and proportions as blueprint while rendering final polished graphic design._"
                    } else {
                        "_Compositional & pose direction only: use these positions, proportions, and silhouettes as blocking while rendering final visuals in your target `skill.md` / production style, not raw stickman or rough-sketch quality._"
                    }
                )
            }
            appendLine("```text")
            appendLine(SpatialMapGenerator.buildVisualAsciiCanvas(project.canvasWidth, project.canvasHeight, orderedLayers, firstFrame, tick1States))
            appendLine("```")
            appendLine()

            appendLine(
                if (options.sketchAsDirectionOnly) {
                    "### Layers & Spatial Blocking (Back-to-Front Z-Order)"
                } else {
                    "### Layers & Exact Visual Geometry (Back-to-Front Z-Order)"
                }
            )
            if (orderedLayers.isEmpty()) {
                appendLine("_No layers in canvas._")
                appendLine()
            } else {
                orderedLayers.forEachIndexed { zIdx, layer ->
                    SpatialMapGenerator.appendLayerVisualDetails(
                        sb = this,
                        project = project,
                        orderedLayers = orderedLayers,
                        zIdx = zIdx,
                        layer = layer,
                        maxPolylinePts = 12,
                        activePosesByLayer = firstFramePoses,
                        scene = scene,
                        sketchAsDirectionOnly = options.sketchAsDirectionOnly,
                        includeStrokeTrace = !options.sketchAsDirectionOnly,
                        omitLiteralSketchColors = options.sketchAsDirectionOnly
                    )
                }
            }

            if (!project.isStaticGraphic) {
                val hasCelArtwork = orderedFrames.any {
                    it.layerDrawings.isNotEmpty() || it.layerShapes.isNotEmpty() || it.layerPoses.isNotEmpty()
                }
                val hasDifferentialLayerHolds = orderedLayers.any { it.effectiveIsStatic && it.holdFrames > 0 } ||
                    orderedFrames.any { it.layerExposures.isNotEmpty() }
                if (orderedFrames.size > 1 || hasCelArtwork || hasDifferentialLayerHolds) {
                    val primaryAnimLayer = orderedLayers.lastOrNull { !it.effectiveIsStatic }
                    val primaryRanges = TimelineEngine.calculateFrameRanges(orderedFrames, primaryAnimLayer?.id)
                    appendLine("### Frame-by-Frame Cels & Independent Layer Holds (${orderedFrames.size} cel(s), ${scene.totalExposureTicks()} total ticks @ ${project.fps} FPS)")
                    var tickCursor = 0
                    orderedFrames.forEachIndexed { fIdx, frame ->
                        val primaryExposure = primaryRanges.getOrNull(fIdx)?.exposure ?: frame.exposureFrames.coerceAtLeast(1)
                        val startTick = tickCursor + 1
                        val startMs = (tickCursor * 1000L) / project.fps.coerceAtLeast(1)
                        tickCursor += primaryExposure
                        val endMs = (tickCursor * 1000L) / project.fps.coerceAtLeast(1)
                        val tickStates = TimelineEngine.evaluateSceneLayersAtTick(scene, startTick)
                        val celStrokes = frame.layerDrawings.values.sumOf { it.size }
                        val celShapes = frame.layerShapes.values.sumOf { it.size }
                        val perLayerSummary = orderedLayers.filter { !it.effectiveIsStatic }.joinToString(", ") { l ->
                            val r = TimelineEngine.calculateLayerFrameRanges(scene, l.id).getOrNull(fIdx)
                            if (r != null) "${l.name}:${r.exposure}f" else "${l.name}:${frame.exposureForLayer(l.id)}f"
                        }
                        val holdTag = if (perLayerSummary.isNotBlank()) " [$perLayerSummary]" else ""
                        appendLine("- **Frame ${fIdx + 1}** (`${frame.id}`, ${primaryExposure} tick(s), ${startMs}ms..${endMs}ms$holdTag): $celStrokes stroke(s), $celShapes shape(s), ${frame.layerPoses.size} pose(s)${if (frame.note.isNotBlank()) " — ${frame.note}" else ""}")
                        if (celStrokes > 0 || celShapes > 0 || frame.layerPoses.isNotEmpty()) {
                            if (!options.sketchAsDirectionOnly && (fIdx > 0 || orderedFrames.size > 1)) {
                                appendLine("```text")
                                appendLine(SpatialMapGenerator.buildVisualAsciiCanvas(project.canvasWidth, project.canvasHeight, orderedLayers, frame, tickStates))
                                appendLine("```")
                            }
                            frame.layerShapes.forEach { (layerId, shapes) ->
                                val layer = scene.layers.find { it.id == layerId }
                                if (layer?.visible == false) return@forEach
                                val layerName = layer?.name ?: layerId
                                shapes.forEach { sh ->
                                    appendLine("  - [$layerName cel shape] " + SpatialMapGenerator.summarizeShape(sh, project.canvasWidth, project.canvasHeight, isStaticGraphic = project.isStaticGraphic, omitLiteralSketchColors = options.sketchAsDirectionOnly))
                                }
                            }
                            frame.layerPoses.forEach { (layerId, pose) ->
                                val layer = scene.layers.find { it.id == layerId }
                                if (layer?.visible == false) return@forEach
                                val layerName = layer?.name ?: layerId
                                val poseIntent = SpatialMapGenerator.synthesizePoseIntent(pose, project.canvasWidth, project.canvasHeight)
                                val jointsSummary = if (options.sketchAsDirectionOnly) {
                                    val keyJoints = listOf("head", "rightHand", "leftHand", "hip")
                                        .mapNotNull { j -> pose.joints[j]?.let { "$j=[${SpatialMapGenerator.describePercentCoords(it.x, it.y, project.canvasWidth, project.canvasHeight)}]" } }
                                        .joinToString(", ")
                                    "$poseIntent ($keyJoints)"
                                } else {
                                    pose.joints.entries.sortedBy { it.key }
                                        .joinToString(", ") { (k, pt) -> "$k=(${SpatialMapGenerator.fmt(pt.x)},${SpatialMapGenerator.fmt(pt.y)})" }
                                }
                                appendLine("  - [$layerName cel pose '${pose.name}']: $jointsSummary")
                            }
                            frame.layerDrawings.forEach { (layerId, strokes) ->
                                val layer = scene.layers.find { it.id == layerId }
                                if (layer?.visible == false) return@forEach
                                val layerName = layer?.name ?: layerId
                                strokes.forEach { st ->
                                    appendLine("  - [$layerName cel stroke] " + SpatialMapGenerator.summarizeStroke(st, project.canvasWidth, project.canvasHeight, maxTracePoints = 12, includeTrace = !options.sketchAsDirectionOnly, omitLiteralSketchColors = options.sketchAsDirectionOnly))
                                }
                            }
                        }
                    }
                    appendLine()
                }

                if (scene.motionTracks.isNotEmpty()) {
                    appendLine("### Motion Tracks")
                    scene.motionTracks.forEach { tr ->
                        appendLine("- **${tr.name}** -> target=`${tr.targetId}` (${tr.targetType.label}, ${tr.actionType.label}, ${tr.startTimeMs}ms..${tr.startTimeMs + tr.durationMs}ms, repeat=${tr.repeatCount}, pingPong=${tr.pingPong}, easing=${tr.easing.name}): ${tr.description}")
                        tr.orbitConfig?.let { o ->
                            appendLine("  - Orbit: target=`${o.targetName.ifBlank { o.targetId }}` (`${o.targetId}`), dir=${o.direction.name}, radius=${o.radiusPx}px, revolutions=${o.revolutions}, squash=${o.verticalSquash}")
                        }
                        if (tr.pathPoints.isNotEmpty()) {
                            appendLine("  - Path (${tr.pathPoints.size} pts, orient=${tr.orientToPath}): " + tr.pathPoints.joinToString(" -> ") { "(${it.x.toInt()},${it.y.toInt()})" })
                        }
                        tr.morphConfig?.let { m ->
                            appendLine("  - Morph: ${m.sourceShape.name} (${m.sourceWidth}×${m.sourceHeight}, ${m.sourceColorHex}) -> ${m.targetShape.name} (${m.targetWidth}×${m.targetHeight}, ${m.targetColorHex}) at (${m.centerX}, ${m.centerY})")
                        }
                        tr.particleConfig?.let { p ->
                            appendLine("  - Particles: ${p.style}, origin=(${p.originX}, ${p.originY}), count=${p.count}, spread=${p.spreadRadius}px, color=`${p.colorHex}`, gravity=${p.gravity}")
                        }
                        if (tr.keyframes.isNotEmpty()) {
                            appendLine("  - Keyframes: " + tr.keyframes.sortedBy { it.timeMs }.joinToString("; ") { k ->
                                "@${k.timeMs}ms(dx=${k.offsetX},dy=${k.offsetY},rot=${k.rotationDeg}°,sx=${k.scaleX},sy=${k.scaleY},op=${k.opacity})"
                            })
                        }
                    }
                    appendLine()
                }
                if (scene.cameraTrack.keyframes.isNotEmpty()) {
                    appendLine("### Camera")
                    appendLine("- **Summary**: ${scene.cameraTrack.directionSummary.ifBlank { "${scene.cameraTrack.keyframes.size} keyframe(s)" }}")
                    scene.cameraTrack.keyframes.sortedBy { it.timeMs }.forEach { k ->
                        appendLine("  - @${k.timeMs}ms: pan=(${k.panX}, ${k.panY}), zoom=${k.zoom}x, rot=${k.rotationDeg}°, shake=${k.shakeIntensity} ${k.note}")
                    }
                    appendLine()
                }
                if (scene.audioPlan.voiceoverText.isNotBlank() || scene.audioPlan.captionsText.isNotBlank()) {
                    appendLine("### Audio & Captions")
                    if (scene.audioPlan.voiceoverText.isNotBlank()) appendLine("- **Voiceover**: \"${scene.audioPlan.voiceoverText}\"")
                    if (scene.audioPlan.captionsText.isNotBlank()) appendLine("- **Captions**: \"${scene.audioPlan.captionsText}\"")
                    appendLine()
                }
            }
        }
        if (warnings.isNotEmpty()) {
            appendLine("## Semantic Honesty Warnings (${warnings.size})")
            warnings.take(10).forEach { w ->
                appendLine("- [${w.severity}] ${w.targetName}: ${w.message}")
            }
            appendLine()
        }
        if (project.isStaticGraphic) {
            val deckJson = embeddedDeckJson ?: buildSlidesDeckJson(
                project,
                options,
                includeRawPoints = !options.sketchAsDirectionOnly,
                includePrimitiveArrays = !options.sketchAsDirectionOnly
            )
            appendLine("## Unified Multi-Slide Deck JSON Specification (`slides-deck.json`)")
            appendLine("```json")
            appendLine(deckJson)
            appendLine("```")
        } else {
            val animJson = embeddedDeckJson ?: buildAnimationDeckJson(
                project,
                options,
                includeRawPoints = !options.sketchAsDirectionOnly,
                includePrimitiveArrays = !options.sketchAsDirectionOnly
            )
            appendLine("## Unified Animation Reel JSON Specification (`animation-deck.json`)")
            appendLine("```json")
            appendLine(animJson)
            appendLine("```")
        }
        if (options.sketchAsDirectionOnly) {
            appendLine()
            appendLine("## FINAL VISUAL CRAFT CHECK (READ LAST BEFORE GENERATING)")
            if (project.isStaticGraphic) {
                appendLine("- **Never Output Raw Sketch Wireframes**: Upgrade rough drawn rectangles into polished UI cards/containers with clean spacing, radii, and elevation; upgrade rough circles/ellipses into crisp badges, avatars, or spotlight accents; upgrade hand-drawn arrows and underlines into clean vector directional connectors and refined editorial typography emphasis; frame any imported base photo cleanly.")
            } else {
                appendLine("- **Never Output Stickmen or Raw Sketch Strokes**: Upgrade any stick figure or 2D pose into a **fully illustrated, appealing character** (hair, eyes/expression, shirt/vest, pants, shoes) following the exact pose & motion; upgrade simple horizon/mountain strokes into **layered scenic hills, soft sky sun/clouds, and textured meadow depth**; upgrade hand-drawn underlines into **clean editorial typography emphasis**.")
            }
            appendLine("- **Faithful Blocking & Timing**: Preserve the creator's exact layout zones (`pctCoords`, `alignment`), text copy, motion tracks, and deliverable mode while delivering studio-grade visual polish.")
        }
    }

    private fun buildStaticDesignBrief(project: FramePilotProject): String = buildString {
        val orderedSlides = project.scenes.sortedBy { it.orderIndex }
        appendLine("# Static Graphic Deck Brief — ${project.name}")
        appendLine()
        appendLine("- **Deliverable Type**: **MULTI-PAGE STATIC GRAPHIC / SLIDE DECK (NOT a video, reel, or animation)**")
        appendLine("- **Total Slides**: ${orderedSlides.size} ordered slide(s)")
        appendLine("- **Target Slide Dimensions**: `${project.canvasWidth} × ${project.canvasHeight} px` (${project.aspectRatioLabel})")
        appendLine("- **Design Goal / Creator Brief**: ${project.creativeBrief.ifBlank { "(none specified — infer hierarchy from spatial map and layer labels)" }}")
        appendLine()
        orderedSlides.forEachIndexed { idx, scene ->
            appendLine("## Slide ${idx + 1}: ${scene.name} (`${scene.id}`)")
            appendLine("- **Backdrop**: ${scene.background.type.label} (`${scene.background.primaryColorHex}`" +
                if (scene.background.type == BackgroundType.GRADIENT) " -> `${scene.background.secondaryColorHex}`)" else ")")
            if (!scene.background.imageUri.isNullOrBlank()) {
                appendLine("- **Imported Base Image / Photo**: `${scene.background.imageUri}`")
            }
            if (scene.background.environmentDescription.isNotBlank()) {
                appendLine("- **Backdrop Context**: ${scene.background.environmentDescription}")
            }
            if (scene.notes.isNotBlank()) {
                appendLine("- **Layout & Style Notes**: ${scene.notes}")
            }
            val palette = collectScenePalette(scene)
            if (palette.isNotEmpty()) {
                appendLine("- **Palette Swatches**: ${palette.joinToString(", ") { "`$it`" }}")
            }
            appendLine("- **Composition Layers (${scene.layers.size})**:")
            scene.orderedLayers().forEachIndexed { z, layer ->
                appendLine("  - **Z=$z `${layer.name}`** [${layer.category.label}] — label: `${layer.semantic.displayLabel("unlabelled")}` (${layer.sceneShapes.size} shape(s), ${layer.sceneTexts.size} text(s), ${layer.sceneStrokes.size} stroke(s))")
            }
            appendLine()
        }
    }

    private fun collectScenePalette(
        scene: Scene,
        excludeWireframeSketchColors: Boolean = false
    ): List<String> {
        val wireframeDarks = setOf("#22242C", "#000000", "#111111", "#1A1A1A", "#212121")
        fun isPlaceholderWireframeColor(hex: String, isCharacterOrUnfilled: Boolean): Boolean {
            if (!excludeWireframeSketchColors) return false
            val upper = hex.trim().uppercase()
            return isCharacterOrUnfilled && upper in wireframeDarks
        }

        val colors = linkedSetOf<String>()
        colors.add(scene.background.primaryColorHex)
        if (scene.background.type == BackgroundType.GRADIENT) {
            colors.add(scene.background.secondaryColorHex)
        }
        scene.orderedLayers().forEach { layer ->
            val isCharLayer = layer.category == com.example.domain.model.LayerCategory.CHARACTER || layer.skeletonPose != null
            layer.sceneStrokes.forEach { st ->
                if (!isPlaceholderWireframeColor(st.colorHex, isCharacterOrUnfilled = isCharLayer || !st.isFilledLoop)) {
                    colors.add(st.colorHex)
                }
                if (st.isFilledLoop && !st.fillColorHex.isNullOrBlank()) colors.add(st.fillColorHex)
            }
            layer.sceneShapes.forEach { sh ->
                if (!isPlaceholderWireframeColor(sh.strokeColorHex, isCharacterOrUnfilled = isCharLayer || !sh.filled)) {
                    colors.add(sh.strokeColorHex)
                }
                if (sh.filled && !sh.fillColorHex.isNullOrBlank() && !(excludeWireframeSketchColors && isCharLayer && sh.id.contains("stickman", ignoreCase = true))) {
                    colors.add(sh.fillColorHex)
                }
            }
            layer.sceneTexts.forEach { tx -> colors.add(tx.colorHex) }
        }
        scene.frames.forEach { f ->
            f.layerDrawings.forEach { (layerId, strokes) ->
                val layer = scene.layers.find { it.id == layerId }
                val isCharLayer = layer?.category == com.example.domain.model.LayerCategory.CHARACTER || layer?.skeletonPose != null || f.layerPoses.containsKey(layerId)
                strokes.forEach { st ->
                    if (!isPlaceholderWireframeColor(st.colorHex, isCharacterOrUnfilled = isCharLayer || !st.isFilledLoop)) {
                        colors.add(st.colorHex)
                    }
                    if (st.isFilledLoop && !st.fillColorHex.isNullOrBlank()) colors.add(st.fillColorHex)
                }
            }
            f.layerShapes.forEach { (layerId, shapes) ->
                val layer = scene.layers.find { it.id == layerId }
                val isCharLayer = layer?.category == com.example.domain.model.LayerCategory.CHARACTER || layer?.skeletonPose != null || f.layerPoses.containsKey(layerId)
                shapes.forEach { sh ->
                    if (!isPlaceholderWireframeColor(sh.strokeColorHex, isCharacterOrUnfilled = isCharLayer || !sh.filled)) {
                        colors.add(sh.strokeColorHex)
                    }
                    if (sh.filled && !sh.fillColorHex.isNullOrBlank() && !(excludeWireframeSketchColors && isCharLayer && sh.id.contains("stickman", ignoreCase = true))) {
                        colors.add(sh.fillColorHex)
                    }
                }
            }
        }
        return colors.filter { it.isNotBlank() }
    }

    private fun buildCreativeDirection(project: FramePilotProject): String = buildString {
        appendLine("# Creative Direction & Reel Production Plan — ${project.name}")
        appendLine()
        appendLine("- **Aspect Ratio**: ${project.aspectRatioLabel} (${project.canvasWidth}×${project.canvasHeight})")
        appendLine("- **Total Runtime**: ${project.totalDurationMs} ms (${project.scenes.size} scene(s))")
        if (project.creativeBrief.isNotBlank()) {
            appendLine("- **Overall Brief**: ${project.creativeBrief}")
        }
        appendLine()
        var cursorMs = 0L
        project.scenes.sortedBy { it.orderIndex }.forEachIndexed { idx, scene ->
            val dur = scene.effectiveDurationMs(project.fps)
            appendLine("## Scene ${idx + 1}: ${scene.name} (`${cursorMs}ms .. ${cursorMs + dur}ms`)")
            cursorMs += dur
            appendLine("- **Transition Out**: Hard Cut (0ms)")
            appendLine("- **Background Environment**: ${scene.background.environmentDescription.ifBlank { "unlabelled" }}")
            appendLine("- **Camera Direction**: ${scene.cameraTrack.directionSummary.ifBlank { "Static camera" }}")
            appendLine("- **Voiceover**: ${scene.audioPlan.voiceoverText.ifBlank { "(none)" }}")
            appendLine("- **On-Screen Captions**: ${scene.audioPlan.captionsText.ifBlank { "(none)" }}")
            appendLine("- **Music**: ${scene.audioPlan.musicTrackNote.ifBlank { "(none)" }}")
            appendLine("- **Pauses / Silence**: ${scene.audioPlan.pausesAndSilenceNote.ifBlank { "(none)" }}")
            if (scene.audioPlan.soundEffects.isNotEmpty()) {
                appendLine("- **Sound Effect Cues**:")
                scene.audioPlan.soundEffects.forEach { cue ->
                    appendLine("  - @${cue.timeMs}ms [${cue.type}]: ${cue.description}")
                }
            }
            if (scene.notes.isNotBlank()) {
                appendLine("- **Scene Notes**: ${scene.notes}")
            }
            appendLine()
        }
    }

    private fun buildAnimationPlan(project: FramePilotProject): String = buildString {
        appendLine("# Unified Animation Plan — ${project.name}")
        appendLine()
        appendLine("All drawing frames, per-layer independent holds, character poses, object paths, shape morphs, text, effects, and camera movements share a single millisecond/FPS project timebase.")
        appendLine()
        project.scenes.sortedBy { it.orderIndex }.forEachIndexed { idx, scene ->
            appendLine("## Scene ${idx + 1}: ${scene.name} (${scene.effectiveDurationMs(project.fps)}ms @ ${project.fps} FPS)")
            appendLine("- **Drawing Track**: ${scene.frames.size} frame cel(s), ${scene.totalExposureTicks()} scene ticks")
            scene.orderedLayers().forEach { layer ->
                if (layer.effectiveIsStatic) {
                    val holdStr = if (layer.holdFrames > 0) "${layer.holdFrames}f explicit" else "holds whole scene (${scene.totalExposureTicks()}f)"
                    appendLine("  - Layer **${layer.name}** (`${layer.id}`, Static, visible=${layer.visible}): $holdStr")
                } else {
                    val ranges = TimelineEngine.calculateLayerFrameRanges(scene, layer.id)
                    val span = ranges.joinToString(", ") { "Cel ${it.visibleFrameNumber}=f${it.startTick}..${it.endTick}(${it.exposure}f)" }
                    appendLine("  - Layer **${layer.name}** (`${layer.id}`, Animated, visible=${layer.visible}): ${scene.layerExposureTicks(layer.id)}f -> $span")
                }
            }
            appendLine("- **Motion Tracks**: ${scene.motionTracks.size} track(s)")
            scene.motionTracks.forEach { tr ->
                appendLine("  - `${tr.id}` **${tr.name}** -> target=`${tr.targetId}` (${tr.targetType.name}), action=`${tr.actionType.name}`, window=`${tr.startTimeMs}..${tr.startTimeMs + tr.durationMs}ms`, repeat=${tr.repeatCount}, pingPong=${tr.pingPong}, easing=`${tr.easing.name}`")
            }
            appendLine("- **Camera Keyframes**: ${scene.cameraTrack.keyframes.size}")
            appendLine()
        }
    }

    private fun buildAllSpatialMaps(project: FramePilotProject, options: ExportOptions): String = buildString {
        project.scenes.sortedBy { it.orderIndex }.forEach { scene ->
            appendLine(
                SpatialMapGenerator.generateSceneSpatialMap(
                    project = project,
                    scene = scene,
                    sketchAsDirectionOnly = options.sketchAsDirectionOnly,
                    externalStyleGuideNote = options.externalStyleGuideNote
                )
            )
            appendLine("---")
            appendLine()
        }
    }

    private fun buildAllFramesMarkdown(project: FramePilotProject, options: ExportOptions): String = buildString {
        project.scenes.sortedBy { it.orderIndex }.forEach { scene ->
            appendLine(
                SpatialMapGenerator.generateFrameSequenceMarkdown(
                    project = project,
                    scene = scene,
                    sketchAsDirectionOnly = options.sketchAsDirectionOnly
                )
            )
        }
    }

    private fun buildLayersCatalogue(project: FramePilotProject): String = buildString {
        appendLine("# Layers & Depth Catalogue — ${project.name}")
        appendLine()
        val unitLabel = if (project.isStaticGraphic) "Slide" else "Scene"
        project.scenes.sortedBy { it.orderIndex }.forEachIndexed { sIdx, scene ->
            appendLine("## $unitLabel ${sIdx + 1}: ${scene.name}")
            scene.orderedLayers().forEachIndexed { z, layer ->
                val timingNote = if (project.isStaticGraphic) "" else if (layer.effectiveIsStatic) {
                    ", timing=static(holdFrames=${layer.holdFrames})"
                } else {
                    ", timing=animated(totalTicks=${scene.layerExposureTicks(layer.id)})"
                }
                appendLine("- **Z=$z `${layer.name}`** (`${layer.id}`, ${layer.category.label}): visible=${layer.visible}, locked=${layer.locked}, opacity=${layer.opacity}$timingNote, label=${layer.semantic.displayLabel("unlabelled")}")
            }
            appendLine()
        }
    }

    private fun buildMotionSpecs(project: FramePilotProject): String = buildString {
        appendLine("# Motion Graphics Specifications — ${project.name}")
        appendLine()
        project.scenes.sortedBy { it.orderIndex }.forEachIndexed { sIdx, scene ->
            appendLine("## Scene ${sIdx + 1}: ${scene.name}")
            if (scene.motionTracks.isEmpty() && scene.cameraTrack.keyframes.isEmpty()) {
                appendLine("_No motion or camera tracks authored for this scene._")
            }
            scene.motionTracks.forEach { tr ->
                appendLine("### ${tr.name} (`${tr.id}`)")
                appendLine("- **Action**: ${tr.actionType.label} | **Target**: `${tr.targetId}` (${tr.targetType.label})")
                appendLine("- **Timing**: start=${tr.startTimeMs}ms, duration=${tr.durationMs}ms, repeat=${tr.repeatCount}, pingPong=${tr.pingPong}, easing=${tr.easing.name}")
                if (tr.description.isNotBlank()) appendLine("- **Description**: ${tr.description}")
                tr.orbitConfig?.let { o ->
                    appendLine("- **Orbit**: target=`${o.targetName.ifBlank { o.targetId }}` (`${o.targetId}`), direction=${o.direction.name}, radius=${o.radiusPx}px, revolutions=${o.revolutions}, verticalSquash=${o.verticalSquash}")
                }
                if (tr.pathPoints.isNotEmpty()) {
                    appendLine("- **Motion Path (${tr.pathPoints.size} pts, orientToPath=${tr.orientToPath})**: " + tr.pathPoints.joinToString(" -> ") { "(${it.x.toInt()},${it.y.toInt()})" })
                }
                tr.morphConfig?.let { m ->
                    appendLine("- **Shape Morph**: ${m.sourceShape.name} (${m.sourceWidth}×${m.sourceHeight}, ${m.sourceColorHex}) -> ${m.targetShape.name} (${m.targetWidth}×${m.targetHeight}, ${m.targetColorHex}) at center=(${m.centerX}, ${m.centerY}). Method: `${m.interpolationMethod}` (polyline perimeter resampling, not topology-preserving spline morph).")
                }
                tr.particleConfig?.let { p ->
                    appendLine("- **Particles**: style=${p.style}, origin=(${p.originX}, ${p.originY}), count=${p.count}, spread=${p.spreadRadius}px, color=${p.colorHex}, gravity=${p.gravity}")
                }
                if (tr.keyframes.isNotEmpty()) {
                    appendLine("- **Keyframes**:")
                    tr.keyframes.sortedBy { it.timeMs }.forEach { k ->
                        appendLine("  - @${k.timeMs}ms: offset=(${k.offsetX}, ${k.offsetY}), rot=${k.rotationDeg}°, scale=(${k.scaleX}, ${k.scaleY}), opacity=${k.opacity}, easing=${k.easing.name}")
                    }
                }
                appendLine()
            }
            if (scene.cameraTrack.keyframes.isNotEmpty()) {
                appendLine("### Camera Track")
                appendLine("- **Summary**: ${scene.cameraTrack.directionSummary.ifBlank { "Keyframed camera" }}")
                scene.cameraTrack.keyframes.sortedBy { it.timeMs }.forEach { k ->
                    appendLine("  - @${k.timeMs}ms: pan=(${k.panX}, ${k.panY}), zoom=${k.zoom}x, rot=${k.rotationDeg}°, shake=${k.shakeIntensity}, note=${k.note}")
                }
                appendLine()
            }
        }
    }

    private fun buildWarningsMarkdown(warnings: List<com.example.engine.MissingInfoWarning>): String = buildString {
        appendLine("# Missing Information & Semantic Honesty Report")
        appendLine()
        if (warnings.isEmpty()) {
            appendLine("All layers, strokes, and backgrounds in this project have creator-authored descriptions.")
        } else {
            appendLine("The following elements do not yet have creator descriptions. FramePilot explicitly reports them as `unlabelled` rather than guessing:")
            appendLine()
            warnings.forEach { w ->
                appendLine("- **[${w.severity}]** ${w.targetName} (`${w.targetId}`): ${w.message}")
            }
        }
    }

    private val svgPoseBones = listOf(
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

    private fun buildSceneSvg(project: FramePilotProject, scene: Scene): String = buildString {
        val w = project.canvasWidth
        val h = project.canvasHeight
        appendLine("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 $w $h" width="$w" height="$h">""")
        if (scene.background.type == BackgroundType.GRADIENT) {
            val angleRad = scene.background.gradientAngleDeg * PI / 180.0
            val dx = cos(angleRad) * 0.5
            val dy = sin(angleRad) * 0.5
            val x1Pct = ((0.5 - dx) * 100.0).coerceIn(0.0, 100.0)
            val y1Pct = ((0.5 - dy) * 100.0).coerceIn(0.0, 100.0)
            val x2Pct = ((0.5 + dx) * 100.0).coerceIn(0.0, 100.0)
            val y2Pct = ((0.5 + dy) * 100.0).coerceIn(0.0, 100.0)
            appendLine("""  <defs>""")
            appendLine("""    <linearGradient id="bgGrad_${scene.id}" x1="${x1Pct.toInt()}%" y1="${y1Pct.toInt()}%" x2="${x2Pct.toInt()}%" y2="${y2Pct.toInt()}%">""")
            appendLine("""      <stop offset="0%" stop-color="${scene.background.primaryColorHex}" />""")
            appendLine("""      <stop offset="100%" stop-color="${scene.background.secondaryColorHex}" />""")
            appendLine("""    </linearGradient>""")
            appendLine("""  </defs>""")
            appendLine("""  <rect width="$w" height="$h" fill="url(#bgGrad_${scene.id})" />""")
        } else {
            appendLine("""  <rect width="$w" height="$h" fill="${scene.background.primaryColorHex}" />""")
        }
        val firstFrame = TimelineEngine.normalizeOrder(scene.frames).firstOrNull()
        val tick1States = TimelineEngine.evaluateSceneLayersAtTick(scene, 1)
        val activePosesByLayer = RigEngine.buildActivePosesByLayer(scene, firstFrame, tick1States)
        scene.orderedLayers().filter { layer ->
            val eval = tick1States[layer.id]
            layer.visible && (eval == null || (eval.visible && !eval.hasEndedHold))
        }.forEach { layer ->
            val evalFrame = tick1States[layer.id]?.activeFrame ?: firstFrame
            appendLine("""  <g id="${layer.id}" opacity="${layer.opacity}">""")
            val allShapes = (layer.sceneShapes + evalFrame?.layerShapes?.get(layer.id).orEmpty()).map { sh ->
                val targetPose = RigEngine.resolveTargetPose(sh.rigAttachment, layer.id, activePosesByLayer)
                RigEngine.deformShape(sh, targetPose)
            }
            allShapes.forEach { s ->
                val fill = if (s.filled) (s.fillColorHex ?: s.strokeColorHex) else "none"
                val cx = s.x + s.width / 2f
                val cy = s.y + s.height / 2f
                val left = min(s.x, s.x + s.width)
                val top = min(s.y, s.y + s.height)
                val sw = abs(s.width).coerceAtLeast(4f)
                val sh = abs(s.height).coerceAtLeast(4f)
                val transformAttr = if (abs(s.rotationDeg) > 0.01f) """ transform="rotate(${s.rotationDeg} $cx $cy)"""" else ""
                when (s.shapeType) {
                    ShapeType.RECTANGLE ->
                        appendLine("""    <rect x="$left" y="$top" width="$sw" height="$sh" rx="14" ry="14" stroke="${s.strokeColorHex}" stroke-width="${s.strokeWidth}" fill="$fill" opacity="${s.opacity}"$transformAttr />""")
                    ShapeType.ELLIPSE ->
                        appendLine("""    <ellipse cx="$cx" cy="$cy" rx="${sw / 2f}" ry="${sh / 2f}" stroke="${s.strokeColorHex}" stroke-width="${s.strokeWidth}" fill="$fill" opacity="${s.opacity}"$transformAttr />""")
                    ShapeType.LINE ->
                        appendLine("""    <line x1="${s.x}" y1="${s.y}" x2="${s.x + s.width}" y2="${s.y + s.height}" stroke="${s.strokeColorHex}" stroke-width="${s.strokeWidth}" stroke-linecap="round" opacity="${s.opacity}"$transformAttr />""")
                    ShapeType.ARROW -> {
                        val endX = s.x + s.width
                        val endY = s.y + s.height
                        val angle = atan2(endY - s.y, endX - s.x)
                        val headLen = (s.strokeWidth * 3.5f).coerceIn(22f, 54f)
                        val p1x = endX - headLen * cos(angle - 0.5f)
                        val p1y = endY - headLen * sin(angle - 0.5f)
                        val p2x = endX - headLen * cos(angle + 0.5f)
                        val p2y = endY - headLen * sin(angle + 0.5f)
                        appendLine("""    <g opacity="${s.opacity}"$transformAttr>""")
                        appendLine("""      <line x1="${s.x}" y1="${s.y}" x2="$endX" y2="$endY" stroke="${s.strokeColorHex}" stroke-width="${s.strokeWidth}" stroke-linecap="round" />""")
                        appendLine("""      <line x1="$endX" y1="$endY" x2="$p1x" y2="$p1y" stroke="${s.strokeColorHex}" stroke-width="${s.strokeWidth}" stroke-linecap="round" />""")
                        appendLine("""      <line x1="$endX" y1="$endY" x2="$p2x" y2="$p2y" stroke="${s.strokeColorHex}" stroke-width="${s.strokeWidth}" stroke-linecap="round" />""")
                        appendLine("""    </g>""")
                    }
                    ShapeType.POLYGON -> {
                        val poly = MotionEvaluator.sampleShapePolygon(ShapeType.POLYGON, cx, cy, sw, sh, 5)
                        val ptsAttr = poly.joinToString(" ") { "${it.first},${it.second}" }
                        appendLine("""    <polygon points="$ptsAttr" stroke="${s.strokeColorHex}" stroke-width="${s.strokeWidth}" stroke-linejoin="round" fill="$fill" opacity="${s.opacity}"$transformAttr />""")
                    }
                }
            }
            val strokes = (layer.sceneStrokes + evalFrame?.layerDrawings?.get(layer.id).orEmpty()).map { st ->
                val targetPose = RigEngine.resolveTargetPose(st.rigAttachment, layer.id, activePosesByLayer)
                RigEngine.deformStroke(st, targetPose, w, h)
            }
            strokes.forEach { st ->
                if (st.points.isNotEmpty()) {
                    val widthMult = when (st.tool) {
                        DrawingTool.PENCIL -> 0.8f
                        DrawingTool.BRUSH -> 1.55f
                        else -> 1.0f
                    }
                    val avgPressure = st.points.map { it.pressure }.average().toFloat().coerceIn(0.6f, 1.4f)
                    val effWidth = (st.strokeWidth * widthMult).coerceAtLeast(1.5f) * avgPressure

                    if (st.isFilledLoop && !st.fillColorHex.isNullOrBlank() && st.points.size >= 3) {
                        val fillD = st.points.mapIndexed { idx, p -> "${if (idx == 0) "M" else "L"}${p.x} ${p.y}" }.joinToString(" ") + " Z"
                        appendLine("""    <path d="$fillD" fill="${st.fillColorHex}" fill-opacity="${st.opacity}" stroke="none" />""")
                    }
                    if (st.points.size == 1) {
                        val p = st.points.first()
                        appendLine("""    <circle cx="${p.x}" cy="${p.y}" r="${effWidth * 0.5f}" fill="${st.colorHex}" fill-opacity="${st.opacity}" />""")
                    } else {
                        val d = buildString {
                            append("M${st.points[0].x} ${st.points[0].y}")
                            for (i in 1 until st.points.size) {
                                val prev = st.points[i - 1]
                                val curr = st.points[i]
                                val midX = (prev.x + curr.x) / 2f
                                val midY = (prev.y + curr.y) / 2f
                                append(" Q${prev.x} ${prev.y} $midX $midY")
                            }
                            val last = st.points.last()
                            append(" L${last.x} ${last.y}")
                        }
                        appendLine("""    <path d="$d" stroke="${st.colorHex}" stroke-width="$effWidth" stroke-opacity="${st.opacity}" fill="none" stroke-linecap="round" stroke-linejoin="round" />""")
                    }
                }
            }
            val activePose = activePosesByLayer[layer.id]
            if (activePose != null) {
                appendLine("""    <g class="skeleton-pose" data-pose-name="${activePose.name}">""")
                svgPoseBones.forEach { (a, b) ->
                    val pa = activePose.joints[a]
                    val pb = activePose.joints[b]
                    if (pa != null && pb != null) {
                        appendLine("""      <line x1="${pa.x}" y1="${pa.y}" x2="${pb.x}" y2="${pb.y}" stroke="#7E6BFF" stroke-opacity="0.45" stroke-width="4" stroke-linecap="round" />""")
                    }
                }
                activePose.joints.entries.sortedBy { it.key }.forEach { (jointName, pt) ->
                    appendLine("""      <circle data-joint="$jointName" cx="${pt.x}" cy="${pt.y}" r="8" fill="#FF6B5B" fill-opacity="0.75" />""")
                }
                appendLine("""    </g>""")
            }
            layer.sceneTexts.forEach { rawT ->
                val t = RigEngine.deformText(
                    rawT,
                    RigEngine.resolveTargetPose(rawT.rigAttachment, layer.id, activePosesByLayer)
                )
                val escaped = t.text
                    .replace("&", "&amp;")
                    .replace("<", "&lt;")
                    .replace(">", "&gt;")
                    .replace("\"", "&quot;")
                val rotAttr = if (abs(t.rotationDeg) > 0.01f) """ transform="rotate(${t.rotationDeg} ${t.x} ${t.y})"""" else ""
                appendLine("""    <text x="${t.x}" y="${t.y}" font-size="${t.fontSizeSp}" font-weight="bold" fill="${t.colorHex}" opacity="${t.opacity}"$rotAttr>$escaped</text>""")
            }
            appendLine("""  </g>""")
        }
        appendLine("</svg>")
    }

    private fun buildOpenCodeSkillGuide(project: FramePilotProject, options: ExportOptions): String = buildString {
        appendLine("# OpenCode Implementation Guide for FramePilot Packages")
        appendLine()
        if (project.isStaticGraphic) {
            appendLine("1. Parse `slides-deck.json` (or the embedded JSON inside `OPENCODE-PROMPT.md`) as the primary unified deck specification (`project.json` preserves FramePilot re-import state).")
            appendLine("2. Deliverable is a **MULTI-PAGE STATIC GRAPHIC DECK** (`projectType == \"STATIC_GRAPHIC\"`, ${project.scenes.size} slide(s), ${project.canvasWidth}×${project.canvasHeight}px each)—**do NOT build a video, reel, or animation timeline**.")
            appendLine("3. Iterate through `slides` in `orderIndex` ascending (`1..${project.scenes.size}`); within each slide render `layers` sorted by `zIndex` ascending (0 = back) on top of `background` (including any `imageUri` base image) using top-left `(0, 0)` coordinates with `+X` right and `+Y` down.")
            appendLine("4. Export or code all static slides/pages (HTML/CSS, React/Deck, Email HTML, SVG, Canvas, or Compose) matching `${project.canvasWidth}×${project.canvasHeight}px`.")
        } else {
            appendLine("1. Parse `project.json` as the single source of truth.")
            appendLine("2. Render scenes in `orderIndex` order; within each scene render `layers` sorted by `orderIndex` ascending (0 = back).")
            appendLine("3. Use top-left `(0, 0)` coordinates with `+X` right and `+Y` down.")
            appendLine("4. Evaluate each layer's timing independently by `layerId`: static layers hold for `holdFrames` (or the entire scene if `0`), while animated layers hold each cel for `layerExposures[layerId] ?: exposureFrames` ticks and clear automatically once their hold ends.")
            appendLine("5. Evaluate `motionTracks` and `cameraTrack` on the same millisecond timebase (`0..effectiveDurationMs`).")
        }
        if (options.sketchAsDirectionOnly) {
            val stepNum = if (project.isStaticGraphic) 5 else 6
            val nextStep = stepNum + 1
            appendLine("$stepNum. **Sketch Simplicity ≠ Output Visual Style**: Never copy rough sketch strokes or placeholder geometry literally into final rendered assets unless asked. Treat drawings as layout, hierarchy, and placement direction, and follow the user's `skill.md` or production style guide instead.")
            if (options.externalStyleGuideNote.isNotBlank()) {
                appendLine("$nextStep. **Target Style / `skill.md` Directive**: ${options.externalStyleGuideNote}")
            }
        }
    }

    private val anyMapAdapter = ProjectSerializer.moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    ).indent("  ")

    private fun buildSchemaDocumentation(
        isStaticGraphic: Boolean,
        includePrimitiveArrays: Boolean = true
    ): Map<String, Any?> {
        val fieldDocs = linkedMapOf<String, Any?>(
            "structuralLayout" to "Synthesized layout summary, spatial relationships (Z-stacking, text-in-shape enclosures, vertical visual flow, arrows, image markup overlays).",
            "boundingBox" to "Pixel (`minX/minY/maxX/maxY/centerX/centerY/widthPx/heightPx`), normalized (`0..1`), and English `alignment` for the layer or element.",
            "texts" to "Typography items with `text`, `fontSizeSp`, pixel/norm coords, `colorName`, `animationStyle`, and `synthesizedIntent`."
        )
        if (includePrimitiveArrays) {
            fieldDocs["shapes"] = "Geometric primitives (RECTANGLE, ELLIPSE, LINE, ARROW, POLYGON) with pixel/norm bounds, colorName, fillColorName, and synthesizedIntent."
            fieldDocs["strokes"] = "Freehand/polygonal strokes with classified `shapeType` (straight line, closed circle, oval, curved arc, etc.), `colorName`, and `synthesizedIntent`."
        } else {
            fieldDocs["blockingSummary"] = "Direction-only craft upgrade directive replacing raw primitive stroke/shape arrays so rough blocking is elevated to polished production quality."
        }
        return linkedMapOf(
            "coordinateConvention" to "Top-left origin (0,0). +X goes right (0..canvasWidth, normX 0..1), +Y goes down (0..canvasHeight, normY 0..1). Convert norm to pixels via norm * canvasWidth/canvasHeight.",
            "zOrderRule" to "Layers in `layers` are sorted by `zIndex` ascending (0 = deepest foreground layer above background; highest zIndex = topmost overlay). Skip layers where `visible == false`.",
            "colorFormat" to "Hex color strings (#RRGGBB) paired with deterministic English `colorName` / `fillColorName` descriptions.",
            "sketchInterpretation" to "When `sketchAsDirectionOnly` is true, treat strokes, basic shapes, and poses as spatial layout/motion direction and render high-craft assets matching `creativeDirection` or `externalStyleGuideNote`.",
            "zeroGuessworkRule" to "Items without creator labels have `displayLabel = 'unlabelled'` plus deterministic `synthesizedIntent` and `structuralLayout` fields describing exact geometry, alignment, and spatial relationships—keep subjects/copy faithful while upgrading visual craft when `sketchAsDirectionOnly` is true.",
            "modeSpecificRule" to if (isStaticGraphic) {
                "Static Graphic / Slide Deck: `isAnimated` is false. Render independent static artboards from `slides` in `orderIndex` order. Do NOT generate FPS playback or motion."
            } else {
                "Animation Reel: `isAnimated` is true. Evaluate `scenes` sequentially (`orderIndex` 0..N-1) at `fps` using Hard Cut (0ms) between scenes, independent per-layer `timing` (`holdFrames` / `frames`), `motionTracks`, and `cameraTrack`."
            },
            "fieldDescriptions" to fieldDocs
        )
    }

    private fun buildCreativeDirectionMap(project: FramePilotProject, options: ExportOptions): Map<String, Any?> {
        val orderedScenes = project.scenes.sortedBy { it.orderIndex }
        val firstScene = orderedScenes.firstOrNull()
        val autoOverview = if (firstScene != null) {
            SpatialMapGenerator.synthesizeSceneLayoutSummary(project, firstScene)
        } else {
            "${project.canvasWidth}×${project.canvasHeight}px project"
        }
        return linkedMapOf(
            "synthesizedOverview" to if (project.isStaticGraphic) {
                if (orderedScenes.size <= 1) "Single-page static graphic (${project.canvasWidth}×${project.canvasHeight}px): $autoOverview"
                else "Multi-page static deck of ${orderedScenes.size} ordered slides (${project.canvasWidth}×${project.canvasHeight}px each)."
            } else {
                "Animation reel of ${orderedScenes.size} scene(s), ${project.totalDurationMs}ms total @ ${project.fps} FPS (${project.canvasWidth}×${project.canvasHeight}px)."
            },
            "creatorBrief" to project.creativeBrief,
            "sketchAsDirectionOnly" to options.sketchAsDirectionOnly,
            "externalStyleGuideNote" to options.externalStyleGuideNote,
            "visualCraftDirective" to if (options.sketchAsDirectionOnly) {
                "Use sketch geometry as spatial blueprint & hierarchy direction only; render polished high-craft output."
            } else {
                "Faithfully reconstruct drawn strokes, shapes, proportions, and visual simplicity."
            }
        )
    }

    private fun buildBackgroundExportMap(scene: Scene): Map<String, Any?> = linkedMapOf(
        "type" to scene.background.type.name,
        "typeLabel" to scene.background.type.label,
        "primaryColorHex" to scene.background.primaryColorHex,
        "primaryColorName" to SpatialMapGenerator.describeHexColor(scene.background.primaryColorHex),
        "secondaryColorHex" to scene.background.secondaryColorHex,
        "secondaryColorName" to SpatialMapGenerator.describeHexColor(scene.background.secondaryColorHex),
        "gradientAngleDeg" to scene.background.gradientAngleDeg,
        "imageUri" to scene.background.imageUri,
        "textureNote" to scene.background.textureNote,
        "environmentDescription" to scene.background.environmentDescription,
        "synthesizedBackgroundSummary" to SpatialMapGenerator.describeBackgroundSynthesized(scene),
        "elementsDescription" to scene.background.elementsDescription
    )

    private fun buildLayerDeckMaps(
        project: FramePilotProject,
        scene: Scene,
        orderedLayers: List<com.example.domain.model.Layer>,
        firstFrame: com.example.domain.model.AnimationFrame?,
        activePosesByLayer: Map<String, com.example.domain.model.SkeletonPose>,
        includeRawPoints: Boolean = true,
        sketchAsDirectionOnly: Boolean = false,
        includePrimitiveArrays: Boolean = true
    ): List<Map<String, Any?>> {
        val w = project.canvasWidth.coerceAtLeast(1)
        val h = project.canvasHeight.coerceAtLeast(1)
        val allSceneTexts = orderedLayers.flatMap { it.sceneTexts }
        val allSceneShapes = orderedLayers.flatMap { it.sceneShapes }
        val hasBaseImage = !scene.background.imageUri.isNullOrBlank()

        return orderedLayers.mapIndexed { zIdx, layer ->
            val allShapes = (layer.sceneShapes + firstFrame?.layerShapes?.get(layer.id).orEmpty()).map { s ->
                RigEngine.deformShape(s, RigEngine.resolveTargetPose(s.rigAttachment, layer.id, activePosesByLayer))
            }
            val allStrokes = (layer.sceneStrokes + firstFrame?.layerDrawings?.get(layer.id).orEmpty()).map { st ->
                RigEngine.deformStroke(st, RigEngine.resolveTargetPose(st.rigAttachment, layer.id, activePosesByLayer), w, h)
            }
            val allTexts = layer.sceneTexts.map { tx ->
                RigEngine.deformText(tx, RigEngine.resolveTargetPose(tx.rigAttachment, layer.id, activePosesByLayer))
            }
            val activePose = activePosesByLayer[layer.id] ?: layer.skeletonPose
            val bbox = SpatialMapGenerator.computeLayerBounds(layer, w, h, activePosesByLayer, firstFrame)
            val depthRole = when {
                orderedLayers.size <= 1 -> "Z=0 of 1 (sole layer above background)"
                zIdx == 0 -> "Z=0 of ${orderedLayers.size} (backmost foreground layer)"
                zIdx == orderedLayers.lastIndex -> "Z=$zIdx of ${orderedLayers.size} (topmost overlay layer)"
                else -> "Z=$zIdx of ${orderedLayers.size} (between '${orderedLayers[zIdx - 1].name}' and '${orderedLayers[zIdx + 1].name}')"
            }

            linkedMapOf<String, Any?>(
                "zIndex" to zIdx,
                "depthRole" to depthRole,
                "layerId" to layer.id,
                "name" to layer.name,
                "category" to layer.category.name,
                "visible" to layer.visible,
                "locked" to layer.locked,
                "opacity" to layer.opacity,
                "synthesizedSummary" to SpatialMapGenerator.synthesizeLayerSummary(
                    project, scene, layer, orderedLayers, zIdx, firstFrame, activePosesByLayer
                ),
                "semantic" to linkedMapOf<String, Any?>(
                    "whatIsIt" to layer.semantic.whatIsIt,
                    "represents" to layer.semantic.represents,
                    "roleInDesign" to layer.semantic.whatIsItDoing,
                    "whereLocated" to layer.semantic.whereLocated,
                    "inFrontOf" to layer.semantic.inFrontOf,
                    "behind" to layer.semantic.behind,
                    "howShouldItMove" to layer.semantic.howShouldItMove,
                    "displayLabel" to layer.semantic.displayLabel("unlabelled")
                ),
                "timing" to if (project.isStaticGraphic) null else linkedMapOf<String, Any?>(
                    "isStatic" to layer.effectiveIsStatic,
                    "holdFrames" to layer.holdFrames,
                    "totalLayerTicks" to scene.layerExposureTicks(layer.id)
                ),
                "boundingBox" to bbox?.let { b ->
                    linkedMapOf<String, Any?>(
                        "minX" to b.minX,
                        "minY" to b.minY,
                        "maxX" to b.maxX,
                        "maxY" to b.maxY,
                        "widthPx" to (b.maxX - b.minX),
                        "heightPx" to (b.maxY - b.minY),
                        "centerX" to b.centerX,
                        "centerY" to b.centerY,
                        "normMinX" to b.minX / w,
                        "normMinY" to b.minY / h,
                        "normMaxX" to b.maxX / w,
                        "normMaxY" to b.maxY / h,
                        "pctCoords" to SpatialMapGenerator.describePercentCoords(b.centerX, b.centerY, w, h),
                        "alignment" to SpatialMapGenerator.describeBoxAlignment(b.minX, b.minY, b.maxX, b.maxY, w, h)
                    )
                },
                "shapes" to if (!includePrimitiveArrays) {
                    null
                } else {
                    allShapes.map { s ->
                        val cx = s.x + s.width / 2f
                        val cy = s.y + s.height / 2f
                        linkedMapOf<String, Any?>(
                            "id" to s.id,
                            "shapeType" to s.shapeType.name,
                            "x" to s.x,
                            "y" to s.y,
                            "width" to s.width,
                            "height" to s.height,
                            "normX" to s.x / w,
                            "normY" to s.y / h,
                            "normWidth" to s.width / w,
                            "normHeight" to s.height / h,
                            "pctCoords" to SpatialMapGenerator.describePercentCoords(cx, cy, w, h),
                            "alignment" to SpatialMapGenerator.describeBoxAlignment(s.x, s.y, s.x + s.width, s.y + s.height, w, h),
                            "rotationDeg" to s.rotationDeg,
                            "strokeColorHex" to s.strokeColorHex,
                            "strokeColorName" to SpatialMapGenerator.describeHexColor(s.strokeColorHex),
                            "strokeWidth" to s.strokeWidth,
                            "filled" to s.filled,
                            "fillColorHex" to s.fillColorHex,
                            "fillColorName" to s.fillColorHex?.takeIf { it.isNotBlank() }?.let { SpatialMapGenerator.describeHexColor(it) },
                            "opacity" to s.opacity,
                            "label" to s.semantic.displayLabel("unlabelled"),
                            "synthesizedIntent" to SpatialMapGenerator.synthesizeShapeIntent(s, w, h, allSceneTexts, isStaticGraphic = project.isStaticGraphic)
                        ).apply {
                            if (sketchAsDirectionOnly) {
                                put("renderRule", "BLOCKING_OR_ACCENT_ONLY_UPGRADE_TO_POLISHED_CRAFT")
                            }
                        }
                    }
                },
                "strokes" to if (!includePrimitiveArrays) {
                    null
                } else {
                    allStrokes.map { st ->
                        val simplified = SpatialMapGenerator.simplifyPolyline(st.points, 14)
                        val classifiedShape = SpatialMapGenerator.classifyStrokeShape(st.points, simplified, st.isFilledLoop)
                        val minX = st.points.minOfOrNull { it.x } ?: 0f
                        val maxX = st.points.maxOfOrNull { it.x } ?: 0f
                        val minY = st.points.minOfOrNull { it.y } ?: 0f
                        val maxY = st.points.maxOfOrNull { it.y } ?: 0f
                        val cx = (minX + maxX) / 2f
                        val cy = (minY + maxY) / 2f
                        linkedMapOf<String, Any?>(
                            "id" to st.id,
                            "tool" to st.tool.name,
                            "classifiedShape" to classifiedShape,
                            "colorHex" to st.colorHex,
                            "colorName" to SpatialMapGenerator.describeHexColor(st.colorHex),
                            "opacity" to st.opacity,
                            "isFilledLoop" to st.isFilledLoop,
                            "fillColorHex" to st.fillColorHex,
                            "fillColorName" to st.fillColorHex?.takeIf { it.isNotBlank() }?.let { SpatialMapGenerator.describeHexColor(it) },
                            "pctCoords" to SpatialMapGenerator.describePercentCoords(cx, cy, w, h),
                            "alignment" to SpatialMapGenerator.describeBoxAlignment(minX, minY, maxX, maxY, w, h),
                            "label" to (st.semanticLabel?.takeIf { it.isNotBlank() } ?: "unlabelled"),
                            "synthesizedIntent" to SpatialMapGenerator.synthesizeStrokeIntent(st, classifiedShape, w, h, hasBaseImage),
                            "pointCount" to st.points.size
                        ).apply {
                            if (includeRawPoints) {
                                put("strokeWidth", st.strokeWidth)
                                put("points", st.points.map { p ->
                                    linkedMapOf<String, Any?>(
                                        "x" to p.x,
                                        "y" to p.y,
                                        "normX" to (p.x / w),
                                        "normY" to (p.y / h),
                                        "pressure" to p.pressure
                                    )
                                })
                            }
                            if (sketchAsDirectionOnly) {
                                put("renderRule", "BLOCKING_OR_ACCENT_ONLY_UPGRADE_TO_POLISHED_CRAFT")
                            }
                        }
                    }
                },
                "blockingSummary" to if (includePrimitiveArrays) {
                    null
                } else {
                    val craftTag = if (sketchAsDirectionOnly) "BLOCKING_OR_ACCENT_ONLY_UPGRADE_TO_POLISHED_CRAFT — " else ""
                    val targetMedium = if (project.isStaticGraphic) "polished static graphic design / UI cards & crisp typography" else "polished production illustration matching creativeDirection & externalStyleGuideNote"
                    "${craftTag}Direction-only layout blocking (${allShapes.size} shape guide(s), ${allStrokes.size} sketch stroke(s)) — upgrade to $targetMedium following semantic & boundingBox"
                },
                "texts" to allTexts.map { tx ->
                    linkedMapOf<String, Any?>(
                        "id" to tx.id,
                        "text" to tx.text,
                        "x" to tx.x,
                        "y" to tx.y,
                        "normX" to (tx.x / w),
                        "normY" to (tx.y / h),
                        "pctCoords" to SpatialMapGenerator.describePercentCoords(tx.x, tx.y, w, h),
                        "fontSizeSp" to tx.fontSizeSp,
                        "rotationDeg" to tx.rotationDeg,
                        "colorHex" to tx.colorHex,
                        "colorName" to SpatialMapGenerator.describeHexColor(tx.colorHex),
                        "opacity" to tx.opacity,
                        "animationStyle" to tx.animationStyle.name,
                        "label" to tx.semantic.displayLabel("unlabelled"),
                        "synthesizedIntent" to SpatialMapGenerator.synthesizeTextIntent(tx, w, h, allSceneShapes)
                    )
                },
                "skeletonPose" to activePose?.let { pose ->
                    linkedMapOf<String, Any?>(
                        "id" to pose.id,
                        "name" to pose.name,
                        "note" to pose.note,
                        "synthesizedPosture" to SpatialMapGenerator.synthesizePoseIntent(pose, w, h),
                        "joints" to pose.joints.entries.sortedBy { it.key }.associate { (k, pt) ->
                            k to linkedMapOf(
                                "x" to pt.x,
                                "y" to pt.y,
                                "normX" to pt.x / w,
                                "normY" to pt.y / h,
                                "pctCoords" to SpatialMapGenerator.describePercentCoords(pt.x, pt.y, w, h)
                            )
                        }
                    )
                }
            )
        }
    }

    private fun buildSlidesDeckJson(
        project: FramePilotProject,
        options: ExportOptions,
        includeRawPoints: Boolean = true,
        includePrimitiveArrays: Boolean = true
    ): String {
        val w = project.canvasWidth.coerceAtLeast(1)
        val h = project.canvasHeight.coerceAtLeast(1)
        val orderedSlides = project.scenes.sortedBy { it.orderIndex }

        val slideMaps = orderedSlides.mapIndexed { idx, scene ->
            val orderedLayers = scene.orderedLayers()
            val firstFrame = TimelineEngine.normalizeOrder(scene.frames).firstOrNull()
            val tick1States = TimelineEngine.evaluateSceneLayersAtTick(scene, 1)
            val ascii = SpatialMapGenerator.buildVisualAsciiCanvas(w, h, orderedLayers, firstFrame, tick1States)
            val layerMaps = buildLayerDeckMaps(
                project = project,
                scene = scene,
                orderedLayers = orderedLayers,
                firstFrame = firstFrame,
                activePosesByLayer = emptyMap(),
                includeRawPoints = includeRawPoints,
                sketchAsDirectionOnly = options.sketchAsDirectionOnly,
                includePrimitiveArrays = includePrimitiveArrays
            )
            val palette = collectScenePalette(scene, excludeWireframeSketchColors = options.sketchAsDirectionOnly)
            val combinedNotes = buildList {
                if (scene.notes.isNotBlank()) add(scene.notes.trim())
                val frameNote = firstFrame?.note?.trim().orEmpty()
                if (frameNote.isNotBlank() && frameNote != "Static layout slide" && frameNote != scene.notes.trim()) {
                    add(frameNote)
                }
            }.joinToString(" | ")
            val relationships = SpatialMapGenerator.computeSpatialRelationships(project, scene, firstFrame, emptyMap())
            linkedMapOf<String, Any?>(
                "slideNumber" to (idx + 1),
                "orderIndex" to idx,
                "slideId" to scene.id,
                "name" to scene.name,
                "notes" to combinedNotes,
                "background" to buildBackgroundExportMap(scene),
                "palette" to palette,
                "paletteDetailed" to palette.map { hex ->
                    linkedMapOf("hex" to hex, "colorName" to SpatialMapGenerator.describeHexColor(hex))
                },
                "structuralLayout" to linkedMapOf(
                    "layoutSummary" to SpatialMapGenerator.synthesizeSceneLayoutSummary(project, scene, orderedLayers, firstFrame, emptyMap()),
                    "spatialRelationships" to relationships,
                    "visibleLayerCount" to orderedLayers.count { it.visible }
                ),
                "visualAsciiMap" to ascii,
                "layers" to layerMaps
            )
        }

        val pageMode = if (orderedSlides.size <= 1) "SINGLE_PAGE_STATIC_GRAPHIC" else "MULTI_PAGE_STATIC_DECK"
        val deckMap = linkedMapOf<String, Any?>(
            "schema" to "https://framepilot.studio/schemas/static-slides-deck-v1.json",
            "schemaVersion" to CURRENT_SCHEMA_VERSION,
            "deliverableType" to if (orderedSlides.size <= 1) "SINGLE_PAGE_STATIC_GRAPHIC" else "MULTI_PAGE_STATIC_SLIDES",
            "pageMode" to pageMode,
            "isAnimated" to false,
            "projectId" to project.id,
            "projectName" to project.name,
            "projectType" to project.projectType.name,
            "canvasWidth" to project.canvasWidth,
            "canvasHeight" to project.canvasHeight,
            "aspectRatio" to project.aspectRatioLabel,
            "coordinateSystem" to "origin=(0,0) top-left, +X right (0..${project.canvasWidth}, norm 0..1), +Y down (0..${project.canvasHeight}, norm 0..1)",
            "creativeBrief" to project.creativeBrief,
            "sketchAsDirectionOnly" to options.sketchAsDirectionOnly,
            "externalStyleGuideNote" to options.externalStyleGuideNote,
            "blueprintNotice" to if (options.sketchAsDirectionOnly && includePrimitiveArrays) {
                "RAW_BLOCKING_GEOMETRY_ONLY — Never trace rough shapes, stroke widths, or placeholder colors literally; upgrade to polished static graphic craft per creativeDirection."
            } else null,
            "creativeDirection" to buildCreativeDirectionMap(project, options),
            "schemaDocumentation" to buildSchemaDocumentation(isStaticGraphic = true, includePrimitiveArrays = includePrimitiveArrays),
            "slideCount" to orderedSlides.size,
            "slides" to slideMaps
        )
        return anyMapAdapter.toJson(deckMap)
    }

    private fun buildAnimationDeckJson(
        project: FramePilotProject,
        options: ExportOptions,
        includeRawPoints: Boolean = true,
        includePrimitiveArrays: Boolean = true
    ): String {
        val w = project.canvasWidth.coerceAtLeast(1)
        val h = project.canvasHeight.coerceAtLeast(1)
        val orderedScenes = project.scenes.sortedBy { it.orderIndex }

        val sceneMaps = orderedScenes.mapIndexed { idx, scene ->
            val orderedLayers = scene.orderedLayers()
            val orderedFrames = TimelineEngine.normalizeOrder(scene.frames)
            val firstFrame = orderedFrames.firstOrNull()
            val tick1States = TimelineEngine.evaluateSceneLayersAtTick(scene, 1)
            val activePosesByLayer = RigEngine.buildActivePosesByLayer(scene, firstFrame, tick1States)
            val ascii = SpatialMapGenerator.buildVisualAsciiCanvas(w, h, orderedLayers, firstFrame, tick1States)
            val layerMaps = buildLayerDeckMaps(
                project,
                scene,
                orderedLayers,
                firstFrame,
                activePosesByLayer,
                includeRawPoints = includeRawPoints,
                sketchAsDirectionOnly = options.sketchAsDirectionOnly,
                includePrimitiveArrays = includePrimitiveArrays
            )
            val palette = collectScenePalette(scene, excludeWireframeSketchColors = options.sketchAsDirectionOnly)
            val relationships = SpatialMapGenerator.computeSpatialRelationships(project, scene, firstFrame, activePosesByLayer)

            linkedMapOf<String, Any?>(
                "sceneNumber" to (idx + 1),
                "orderIndex" to idx,
                "sceneId" to scene.id,
                "name" to scene.name,
                "durationMs" to scene.effectiveDurationMs(project.fps),
                "totalExposureTicks" to scene.totalExposureTicks(),
                "transitionOut" to "HARD_CUT_0MS",
                "notes" to scene.notes,
                "background" to buildBackgroundExportMap(scene),
                "palette" to palette,
                "paletteDetailed" to palette.map { hex ->
                    linkedMapOf("hex" to hex, "colorName" to SpatialMapGenerator.describeHexColor(hex))
                },
                "structuralLayout" to linkedMapOf(
                    "layoutSummary" to SpatialMapGenerator.synthesizeSceneLayoutSummary(project, scene, orderedLayers, firstFrame, activePosesByLayer),
                    "spatialRelationships" to relationships,
                    "visibleLayerCount" to orderedLayers.count { it.visible }
                ),
                "visualAsciiMap" to ascii,
                "layers" to layerMaps,
                "frames" to orderedFrames.mapIndexed { fIdx, f ->
                    linkedMapOf<String, Any?>(
                        "celNumber" to (fIdx + 1),
                        "frameId" to f.id,
                        "exposureFrames" to f.exposureFrames,
                        "layerExposures" to f.layerExposures,
                        "note" to f.note,
                        "celStrokeCount" to f.layerDrawings.values.sumOf { it.size },
                        "celShapeCount" to f.layerShapes.values.sumOf { it.size },
                        "celPoseCount" to f.layerPoses.size
                    )
                },
                "motionTracks" to scene.motionTracks.map { tr ->
                    linkedMapOf<String, Any?>(
                        "id" to tr.id,
                        "name" to tr.name,
                        "targetId" to tr.targetId,
                        "targetType" to tr.targetType.name,
                        "actionType" to tr.actionType.name,
                        "startTimeMs" to tr.startTimeMs,
                        "durationMs" to tr.durationMs,
                        "easing" to tr.easing.name,
                        "repeatCount" to tr.repeatCount,
                        "pingPong" to tr.pingPong,
                        "description" to tr.description
                    )
                },
                "cameraTrack" to linkedMapOf<String, Any?>(
                    "directionSummary" to scene.cameraTrack.directionSummary,
                    "keyframeCount" to scene.cameraTrack.keyframes.size,
                    "keyframes" to scene.cameraTrack.keyframes.sortedBy { it.timeMs }.map { k ->
                        linkedMapOf(
                            "timeMs" to k.timeMs,
                            "panX" to k.panX,
                            "panY" to k.panY,
                            "zoom" to k.zoom,
                            "rotationDeg" to k.rotationDeg,
                            "note" to k.note
                        )
                    }
                ),
                "audioPlan" to linkedMapOf<String, Any?>(
                    "voiceoverText" to scene.audioPlan.voiceoverText,
                    "captionsText" to scene.audioPlan.captionsText,
                    "musicTrackNote" to scene.audioPlan.musicTrackNote
                )
            )
        }

        val animMap = linkedMapOf<String, Any?>(
            "schema" to "https://framepilot.studio/schemas/animation-deck-v1.json",
            "schemaVersion" to CURRENT_SCHEMA_VERSION,
            "deliverableType" to "ANIMATION_REEL",
            "isAnimated" to true,
            "projectId" to project.id,
            "projectName" to project.name,
            "projectType" to project.projectType.name,
            "canvasWidth" to project.canvasWidth,
            "canvasHeight" to project.canvasHeight,
            "aspectRatio" to project.aspectRatioLabel,
            "fps" to project.fps,
            "totalDurationMs" to project.totalDurationMs,
            "coordinateSystem" to "origin=(0,0) top-left, +X right (0..${project.canvasWidth}, norm 0..1), +Y down (0..${project.canvasHeight}, norm 0..1)",
            "creativeBrief" to project.creativeBrief,
            "sketchAsDirectionOnly" to options.sketchAsDirectionOnly,
            "externalStyleGuideNote" to options.externalStyleGuideNote,
            "blueprintNotice" to if (options.sketchAsDirectionOnly && includePrimitiveArrays) {
                "RAW_BLOCKING_GEOMETRY_ONLY — Never trace stickman strokes, yellow-circle heads, or placeholder outline colors literally; upgrade to polished illustration per creativeDirection."
            } else null,
            "creativeDirection" to buildCreativeDirectionMap(project, options),
            "schemaDocumentation" to buildSchemaDocumentation(isStaticGraphic = false, includePrimitiveArrays = includePrimitiveArrays),
            "sceneCount" to orderedScenes.size,
            "scenes" to sceneMaps
        )
        return anyMapAdapter.toJson(animMap)
    }

    private fun buildSchemaJson(project: FramePilotProject): String {
        val map = linkedMapOf<String, Any?>(
            "schema" to "https://framepilot.studio/schemas/project-v2.json",
            "schemaVersion" to CURRENT_SCHEMA_VERSION,
            "projectType" to project.projectType.name,
            "coordinateSystem" to "origin=top-left (0,0), +X=right, +Y=down",
            "requiredRootFields" to listOf("schemaVersion", "id", "name", "projectType", "canvasWidth", "canvasHeight", "scenes"),
            "deliverableRule" to if (project.isStaticGraphic) {
                "STATIC_GRAPHIC: Multi-page static slide deck bundled in slides-deck.json; ignore FPS, frame exposure holds, motionTracks, and cameraTrack."
            } else {
                "ANIMATION: Animation reel bundled in animation-deck.json & project.json; frames are ordered strictly by ascending orderIndex; visible number = sorted index + 1."
            },
            "schemaDocumentation" to buildSchemaDocumentation(isStaticGraphic = project.isStaticGraphic)
        )
        return anyMapAdapter.toJson(map)
    }

    private fun buildManifestJson(project: FramePilotProject, fileList: List<String>, options: ExportOptions): String {
        val map = linkedMapOf<String, Any?>(
            "format" to "framepilot-canonical-package",
            "schemaVersion" to CURRENT_SCHEMA_VERSION,
            "projectId" to project.id,
            "projectName" to project.name,
            "projectType" to project.projectType.name,
            "deliverableType" to if (project.isStaticGraphic) "static_graphic_deck" else "animation",
            "canvasWidth" to project.canvasWidth,
            "canvasHeight" to project.canvasHeight,
            "aspectRatioLabel" to project.aspectRatioLabel
        )
        if (project.isStaticGraphic) {
            map["slideCount"] = project.scenes.size
            map["staticPageMode"] = if (project.scenes.size <= 1) "single_page_static" else "multi_page_slide_deck"
        } else {
            map["fps"] = project.fps
            map["sceneCount"] = project.scenes.size
        }
        map["sketchAsDirectionOnly"] = options.sketchAsDirectionOnly
        map["externalStyleGuideNote"] = options.externalStyleGuideNote
        map["files"] = fileList
        return anyMapAdapter.toJson(map)
    }
}
