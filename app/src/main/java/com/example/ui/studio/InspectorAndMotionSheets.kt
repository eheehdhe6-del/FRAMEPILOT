package com.example.ui.studio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MergeType
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.model.AspectRatioPreset
import com.example.domain.model.EasingType
import com.example.domain.model.MotionActionType
import com.example.domain.model.MotionKeyframe
import com.example.domain.model.MotionTargetType
import com.example.domain.model.MotionTrack
import com.example.domain.model.OrbitConfig
import com.example.domain.model.OrbitDirection
import com.example.domain.model.ParticleConfig
import com.example.domain.model.SemanticInfo
import com.example.domain.model.ShapeMorphConfig
import com.example.domain.model.ShapeType
import com.example.domain.model.defaultStickmanJoints
import com.example.ui.components.parseHexColor
import com.example.ui.theme.StudioSwatches
import com.example.ui.theme.StudioTheme
import java.util.UUID
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiInspectorSheet(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onDismiss: () -> Unit
) {
    val layer = state.selectedLayer ?: return
    val colors = StudioTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sem = layer.semantic

    var whatIsIt by remember(layer.id) { mutableStateOf(sem.whatIsIt) }
    var represents by remember(layer.id) { mutableStateOf(sem.represents) }
    var whatDoing by remember(layer.id) { mutableStateOf(sem.whatIsItDoing) }
    var whereLocated by remember(layer.id) { mutableStateOf(sem.whereLocated) }
    var inFrontOf by remember(layer.id) { mutableStateOf(sem.inFrontOf) }
    var behind by remember(layer.id) { mutableStateOf(sem.behind) }
    var howMove by remember(layer.id) { mutableStateOf(sem.howShouldItMove) }
    var whatNext by remember(layer.id) { mutableStateOf(sem.whatShouldHappenNext) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 680.dp,
        containerColor = colors.surface,
        contentColor = colors.ink
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp)
                .imePadding()
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = colors.lavender)
                Column {
                    Text("Describe '${layer.name}' for AI", style = MaterialTheme.typography.headlineSmall, color = colors.ink)
                    Text(
                        "Plain-language descriptions let text-only OpenCode models understand rough sketches without vision.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSlate
                    )
                }
            }

            if (whatIsIt.isBlank() && represents.isBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.butterSoft,
                    border = BorderStroke(1.dp, colors.butter.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Currently marked as 'unlabelled' in AI exports until you add a description below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            val isStatic = state.isStaticProject
            OutlinedTextField(
                value = whatIsIt,
                onValueChange = { whatIsIt = it },
                label = { Text("What is this?") },
                placeholder = { Text(if (isStatic) "e.g., Hero headline box, edited photo callout, CTA button" else "e.g., A stickman hero, a butterfly, a basketball") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_what_is_it_input")
            )
            OutlinedTextField(
                value = represents,
                onValueChange = { represents = it },
                label = { Text("What does it represent?") },
                placeholder = { Text(if (isStatic) "e.g., Primary focal point of the poster layout" else "e.g., Main character enjoying a morning walk") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = whatDoing,
                onValueChange = { whatDoing = it },
                label = { Text(if (isStatic) "Role in design / layout?" else "What is it doing?") },
                placeholder = { Text(if (isStatic) "e.g., Anchor banner text at the top center" else "e.g., Standing and waving up at the sky") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (!isStatic) {
                OutlinedTextField(
                    value = howMove,
                    onValueChange = { howMove = it },
                    label = { Text("How should it move?") },
                    placeholder = { Text("e.g., Bounce gently and wave right arm") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = whatNext,
                    onValueChange = { whatNext = it },
                    label = { Text("What should happen next?") },
                    placeholder = { Text("e.g., Watches the butterfly circle overhead") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = whereLocated,
                    onValueChange = { whereLocated = it },
                    label = { Text("Where located?") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = behind,
                    onValueChange = { behind = it },
                    label = { Text("Behind it?") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            OutlinedTextField(
                value = inFrontOf,
                onValueChange = { inFrontOf = it },
                label = { Text("What is in front of it?") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    viewModel.updateLayerSemantic(
                        layer.id,
                        SemanticInfo(
                            whatIsIt = whatIsIt.trim(),
                            represents = represents.trim(),
                            whatIsItDoing = whatDoing.trim(),
                            whereLocated = whereLocated.trim(),
                            inFrontOf = inFrontOf.trim(),
                            behind = behind.trim(),
                            howShouldItMove = howMove.trim(),
                            whatShouldHappenNext = whatNext.trim()
                        )
                    )
                    viewModel.showToast("Saved AI description")
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_ai_description_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.lavender,
                    contentColor = Color.White
                )
            ) {
                Text("Save Description")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MotionActionSheet(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onDismiss: () -> Unit
) {
    val scene = state.activeScene ?: return
    val project = state.project ?: return
    val colors = StudioTheme.colors
    val existing = state.selectedMotionTrack
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var trackName by remember(existing?.id) {
        mutableStateOf(existing?.name ?: "${state.selectedLayer?.name ?: "Object"} Motion")
    }
    var targetLayerId by remember(existing?.id) {
        mutableStateOf(existing?.targetId ?: state.selectedLayerId)
    }
    var actionType by remember(existing?.id) {
        mutableStateOf(existing?.actionType ?: MotionActionType.ORBIT)
    }
    var startMs by remember(existing?.id) { mutableFloatStateOf((existing?.startTimeMs ?: 0L).toFloat()) }
    var durationMs by remember(existing?.id) { mutableFloatStateOf((existing?.durationMs ?: 2500L).toFloat()) }
    var repeatCount by remember(existing?.id) { mutableIntStateOf(existing?.repeatCount ?: 1) }
    var pingPong by remember(existing?.id) { mutableStateOf(existing?.pingPong ?: false) }
    var easing by remember(existing?.id) { mutableStateOf(existing?.easing ?: EasingType.EASE_IN_OUT) }
    var description by remember(existing?.id) { mutableStateOf(existing?.description ?: "") }

    // Orbit simple parameters
    val defaultOrbitTarget = scene.orderedLayers().firstOrNull { it.id != targetLayerId }?.id ?: targetLayerId
    var orbitTargetId by remember(existing?.id) {
        mutableStateOf(existing?.orbitConfig?.targetId ?: defaultOrbitTarget)
    }
    var orbitDir by remember(existing?.id) {
        mutableStateOf(existing?.orbitConfig?.direction ?: OrbitDirection.CLOCKWISE)
    }
    var orbitRadius by remember(existing?.id) {
        mutableFloatStateOf(existing?.orbitConfig?.radiusPx ?: 200f)
    }
    var orientToPath by remember(existing?.id) { mutableStateOf(existing?.orientToPath ?: false) }

    // Morph parameters
    var morphFrom by remember(existing?.id) {
        mutableStateOf(existing?.morphConfig?.sourceShape ?: ShapeType.ELLIPSE)
    }
    var morphTo by remember(existing?.id) {
        mutableStateOf(existing?.morphConfig?.targetShape ?: ShapeType.RECTANGLE)
    }

    var showAdvanced by remember(state.advancedMode) { mutableStateOf(state.advancedMode) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 680.dp,
        containerColor = colors.surface,
        contentColor = colors.ink
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp)
                .imePadding()
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(if (existing == null) "Add Movement" else "Edit Movement", style = MaterialTheme.typography.headlineSmall, color = colors.ink)
                    Text("Choose what moves and how it behaves.", style = MaterialTheme.typography.bodySmall, color = colors.inkSlate)
                }
                if (existing != null) {
                    TextButton(onClick = {
                        viewModel.deleteMotionTrack(existing.id)
                        onDismiss()
                    }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = colors.error, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Remove", color = colors.error)
                    }
                }
            }

            OutlinedTextField(
                value = trackName,
                onValueChange = { trackName = it },
                label = { Text("Motion label") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // What moves?
            Text("Which layer moves?", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                scene.orderedLayers().forEach { l ->
                    FilterChip(
                        selected = targetLayerId == l.id,
                        onClick = { targetLayerId = l.id },
                        label = { Text(l.name) }
                    )
                }
            }

            // Simple beginner action picker
            Text("What should it do?", style = MaterialTheme.typography.titleSmall)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MotionActionType.entries.forEach { act ->
                    FilterChip(
                        selected = actionType == act,
                        onClick = { actionType = act },
                        label = { Text(act.label) },
                        modifier = Modifier.testTag("motion_action_${act.name.lowercase()}")
                    )
                }
            }

            // Contextual friendly parameters
            when (actionType) {
                MotionActionType.ORBIT -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.lavenderSoft.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, colors.lavender.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Orbit Around Target", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                scene.orderedLayers().forEach { l ->
                                    FilterChip(
                                        selected = orbitTargetId == l.id,
                                        onClick = { orbitTargetId = l.id },
                                        label = { Text(l.name) }
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OrbitDirection.entries.forEach { dir ->
                                    FilterChip(
                                        selected = orbitDir == dir,
                                        onClick = { orbitDir = dir },
                                        label = { Text(dir.label) }
                                    )
                                }
                            }
                            Text("Orbit Distance: ${orbitRadius.toInt()} px", style = MaterialTheme.typography.labelMedium, color = colors.ink)
                            Slider(value = orbitRadius, onValueChange = { orbitRadius = it }, valueRange = 60f..500f)
                        }
                    }
                }
                MotionActionType.FOLLOW_PATH, MotionActionType.MOVE -> {
                    OutlinedButton(
                        onClick = {
                            val trackId = existing?.id ?: UUID.randomUUID().toString()
                            val draft = MotionTrack(
                                id = trackId,
                                name = trackName.ifBlank { "Path Motion" },
                                targetType = MotionTargetType.LAYER,
                                targetId = targetLayerId,
                                actionType = actionType,
                                startTimeMs = startMs.toLong(),
                                durationMs = durationMs.toLong().coerceAtLeast(300L),
                                repeatCount = repeatCount,
                                pingPong = pingPong,
                                easing = easing,
                                orientToPath = orientToPath,
                                pathPoints = existing?.pathPoints.orEmpty(),
                                description = description.ifBlank { "Follows drawn path across the scene" }
                            )
                            viewModel.addOrUpdateMotionTrack(draft)
                            viewModel.startRecordingPathForTrack(trackId)
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, colors.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Draw, contentDescription = null, tint = colors.lavender)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (existing?.pathPoints?.isNotEmpty() == true)
                                "Redraw Path on Canvas (${existing.pathPoints.size} pts)"
                            else
                                "Draw Movement Path on Canvas",
                            color = colors.ink
                        )
                    }
                }
                MotionActionType.MORPH -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.mintSoft.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, colors.mint.copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Shape Transformation", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                            Text("From shape:", style = MaterialTheme.typography.labelMedium, color = colors.ink)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(ShapeType.ELLIPSE, ShapeType.RECTANGLE, ShapeType.LINE, ShapeType.POLYGON).forEach { sh ->
                                    FilterChip(selected = morphFrom == sh, onClick = { morphFrom = sh }, label = { Text(sh.label) })
                                }
                            }
                            Text("To shape:", style = MaterialTheme.typography.labelMedium, color = colors.ink)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(ShapeType.RECTANGLE, ShapeType.ELLIPSE, ShapeType.POLYGON, ShapeType.LINE).forEach { sh ->
                                    FilterChip(selected = morphTo == sh, onClick = { morphTo = sh }, label = { Text(sh.label) })
                                }
                            }
                            Text(
                                "Uses 32-point perimeter polyline resampling for smooth visual preview & AI export.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.inkSlate
                            )
                        }
                    }
                }
                else -> {}
            }

            // Simple Duration & Timing
            Text("Duration: ${String.format("%.1fs", durationMs / 1000f)} (starts at ${String.format("%.1fs", startMs / 1000f)})", style = MaterialTheme.typography.labelMedium, color = colors.ink)
            Slider(
                value = durationMs,
                onValueChange = { durationMs = it },
                valueRange = 300f..(scene.effectiveDurationMs(project.fps).coerceAtLeast(3000L)).toFloat()
            )

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Describe the movement in plain words (for AI)") },
                placeholder = { Text("e.g., Make the butterfly fly around the character") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // Expandable Advanced Motion Controls (hidden by default for beginners!)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.well,
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showAdvanced = !showAdvanced }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Advanced (Easing, Start Time, Repeat, Keyframes)", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                    Icon(if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = colors.inkSlate)
                }
            }

            AnimatedVisibility(visible = showAdvanced) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Start Time: ${startMs.toLong()} ms", style = MaterialTheme.typography.labelMedium)
                    Slider(value = startMs, onValueChange = { startMs = it }, valueRange = 0f..5000f)

                    Text("Easing Curve", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        EasingType.entries.forEach { e ->
                            FilterChip(selected = easing == e, onClick = { easing = e }, label = { Text(e.label) })
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Repeat: ${repeatCount}x", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { if (repeatCount > 1) repeatCount-- }) { Text("−") }
                            OutlinedButton(onClick = { repeatCount++ }) { Text("+") }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Ping-Pong (back & forth)", style = MaterialTheme.typography.labelMedium)
                        Switch(checked = pingPong, onCheckedChange = { pingPong = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Orient along path direction", style = MaterialTheme.typography.labelMedium)
                        Switch(checked = orientToPath, onCheckedChange = { orientToPath = it })
                    }
                }
            }

            Button(
                onClick = {
                    val targetLayerName = scene.layers.find { it.id == orbitTargetId }?.name.orEmpty()
                    val track = MotionTrack(
                        id = existing?.id ?: UUID.randomUUID().toString(),
                        name = trackName.trim().ifBlank { actionType.label },
                        targetType = if (actionType == MotionActionType.PARTICLES) MotionTargetType.PARTICLES else MotionTargetType.LAYER,
                        targetId = targetLayerId,
                        actionType = actionType,
                        startTimeMs = startMs.toLong(),
                        durationMs = durationMs.toLong().coerceAtLeast(300L),
                        repeatCount = repeatCount,
                        pingPong = pingPong,
                        easing = easing,
                        orientToPath = orientToPath,
                        orbitConfig = if (actionType == MotionActionType.ORBIT) {
                            OrbitConfig(
                                targetId = orbitTargetId,
                                targetName = targetLayerName,
                                direction = orbitDir,
                                radiusPx = orbitRadius
                            )
                        } else null,
                        pathPoints = existing?.pathPoints.orEmpty(),
                        morphConfig = if (actionType == MotionActionType.MORPH) {
                            ShapeMorphConfig(
                                sourceShape = morphFrom,
                                targetShape = morphTo,
                                centerX = project.canvasWidth / 2f,
                                centerY = project.canvasHeight / 2f
                            )
                        } else null,
                        particleConfig = if (actionType == MotionActionType.PARTICLES) {
                            ParticleConfig(
                                originX = project.canvasWidth / 2f,
                                originY = project.canvasHeight / 2f
                            )
                        } else null,
                        keyframes = existing?.keyframes.orEmpty().ifEmpty {
                            listOf(
                                MotionKeyframe(timeMs = 0L),
                                MotionKeyframe(timeMs = durationMs.toLong().coerceAtLeast(300L))
                            )
                        },
                        description = description.trim().ifBlank { "${actionType.label} animation" }
                    )
                    viewModel.addOrUpdateMotionTrack(track)
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_motion_track_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.coral,
                    contentColor = Color.White
                )
            ) {
                Text("Save Animation", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun PoseEditorPanel(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    maxPanelHeight: Dp = 200.dp,
    isSidePanel: Boolean = false
) {
    val project = state.project ?: return
    val layer = state.selectedLayer ?: return
    val colors = StudioTheme.colors
    val pose = state.activePoseFor(layer)
    val defaultJoints = remember(project.canvasWidth, project.canvasHeight) {
        defaultStickmanJoints(project.canvasWidth / 2f, project.canvasHeight / 2f)
    }
    val joints = pose?.joints?.takeIf { it.isNotEmpty() } ?: defaultJoints
    val selectedJoint = state.selectedPoseJoint.takeIf { it in joints } ?: joints.keys.first()
    val pt = joints[selectedJoint] ?: joints.values.first()

    val (wholeCenterX, wholeCenterY) = PoseGeometry.computeCenter(joints)
    val wholeScale = PoseGeometry.computeScale(joints)
    val wholeAngleDeg = PoseGeometry.computeAngleDeg(joints)

    var sliderUndoRecorded by remember(state.poseEditWholeBody, selectedJoint, state.selectedFrameId) {
        mutableStateOf(false)
    }

    val canvasW = project.canvasWidth.toFloat().coerceAtLeast(100f)
    val canvasH = project.canvasHeight.toFloat().coerceAtLeast(100f)
    val isEditingFramePose = !layer.effectiveIsStatic && state.selectedFrame != null
    val frameSubtitle = if (isEditingFramePose) {
        val frames = state.activeScene?.orderedFrames().orEmpty()
        val fIdx = frames.indexOfFirst { it.id == state.selectedFrameId }.coerceAtLeast(0)
        " · Frame ${fIdx + 1}"
    } else " · Whole Scene"
    val unboundArtCount = layer.sceneShapes.count { it.rigAttachment == null } +
        layer.sceneStrokes.count { it.rigAttachment == null }

    Surface(
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
        shape = if (isSidePanel) {
            RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp)
        } else {
            RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
        },
        shadowElevation = 10.dp,
        modifier = modifier
            .then(if (isSidePanel) Modifier.fillMaxHeight() else Modifier.fillMaxWidth())
            .testTag("pose_editor_panel")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isSidePanel) {
                        Modifier
                            .fillMaxHeight()
                            .displayCutoutPadding()
                    } else {
                        Modifier.heightIn(max = maxPanelHeight)
                    }
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Roomy Header: Title + Reset + Done
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "2D Pose${frameSubtitle}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${layer.name} · Drag canvas or handles",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSlate,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = { viewModel.resetLayerPoseToDefault(layer.id) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier
                        .height(36.dp)
                        .testTag("pose_reset_default_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = colors.inkSlate, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reset", style = MaterialTheme.typography.labelMedium, color = colors.ink)
                }

                Button(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.coral,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .height(36.dp)
                        .testTag("pose_editor_done_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Done", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }

            if (unboundArtCount > 0) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.lavenderSoft,
                    border = BorderStroke(1.dp, colors.lavender.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.autoBindLayerToRig(layer.id) }
                        .testTag("pose_auto_bind_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "$unboundArtCount shape/stroke(s) on '${layer.name}' not rigged yet",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.ink,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Auto-Attach Art",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.lavender
                        )
                    }
                }
            }

            // Spacious Segmented Mode Switch: Whole Body vs Single Joint
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.well,
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (state.poseEditWholeBody) colors.lavenderSoft else Color.Transparent,
                        border = if (state.poseEditWholeBody) BorderStroke(1.dp, colors.lavender.copy(alpha = 0.45f)) else null,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { viewModel.setPoseEditWholeBody(true) }
                            .testTag("pose_mode_whole_body")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Rounded.OpenWith,
                                contentDescription = null,
                                tint = if (state.poseEditWholeBody) colors.lavender else colors.inkSlate,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Whole Body",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (state.poseEditWholeBody) FontWeight.Bold else FontWeight.Medium,
                                color = if (state.poseEditWholeBody) colors.lavender else colors.inkSlate,
                                maxLines = 1
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (!state.poseEditWholeBody) colors.coralSoft else Color.Transparent,
                        border = if (!state.poseEditWholeBody) BorderStroke(1.dp, colors.coral.copy(alpha = 0.45f)) else null,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { viewModel.setPoseEditWholeBody(false) }
                            .testTag("pose_mode_single_joint")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Rounded.AccessibilityNew,
                                contentDescription = null,
                                tint = if (!state.poseEditWholeBody) colors.coral else colors.inkSlate,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Single Joint",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (!state.poseEditWholeBody) FontWeight.Bold else FontWeight.Medium,
                                color = if (!state.poseEditWholeBody) colors.coral else colors.inkSlate,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (state.poseEditWholeBody) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceElevated,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Position X & Y
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Character X: ${wholeCenterX.toInt()} px",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.ink,
                                    maxLines = 1,
                                    modifier = Modifier.testTag("pose_whole_x_label")
                                )
                                Slider(
                                    value = wholeCenterX.coerceIn(0f, canvasW),
                                    onValueChange = { newCx ->
                                        viewModel.setLayerPosePosition(
                                            layerId = layer.id,
                                            targetCenterX = newCx,
                                            targetCenterY = wholeCenterY,
                                            recordUndo = !sliderUndoRecorded
                                        )
                                        sliderUndoRecorded = true
                                    },
                                    onValueChangeFinished = { sliderUndoRecorded = false },
                                    valueRange = 0f..canvasW,
                                    modifier = Modifier
                                        .height(34.dp)
                                        .testTag("pose_whole_x_slider")
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Character Y: ${wholeCenterY.toInt()} px",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.ink,
                                    maxLines = 1,
                                    modifier = Modifier.testTag("pose_whole_y_label")
                                )
                                Slider(
                                    value = wholeCenterY.coerceIn(0f, canvasH),
                                    onValueChange = { newCy ->
                                        viewModel.setLayerPosePosition(
                                            layerId = layer.id,
                                            targetCenterX = wholeCenterX,
                                            targetCenterY = newCy,
                                            recordUndo = !sliderUndoRecorded
                                        )
                                        sliderUndoRecorded = true
                                    },
                                    onValueChangeFinished = { sliderUndoRecorded = false },
                                    valueRange = 0f..canvasH,
                                    modifier = Modifier
                                        .height(34.dp)
                                        .testTag("pose_whole_y_slider")
                                )
                            }
                        }

                        // Whole Skeleton Size (Scale)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Skeleton Size: ${(wholeScale * 100f).roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.ink,
                                    modifier = Modifier.testTag("pose_whole_scale_label")
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = colors.well,
                                    border = BorderStroke(1.dp, colors.border),
                                    modifier = Modifier
                                        .clickable {
                                            viewModel.finishPoseTransformSession()
                                            viewModel.setLayerPoseScale(layer.id, 1f, recordUndo = true)
                                            viewModel.finishPoseTransformSession()
                                        }
                                        .testTag("pose_whole_scale_reset")
                                ) {
                                    Text(
                                        "100%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.coral,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Slider(
                                value = wholeScale.coerceIn(0.25f, 3.0f),
                                onValueChange = { newScale ->
                                    viewModel.setLayerPoseScale(
                                        layerId = layer.id,
                                        targetScale = newScale,
                                        recordUndo = !sliderUndoRecorded
                                    )
                                    sliderUndoRecorded = true
                                },
                                onValueChangeFinished = {
                                    sliderUndoRecorded = false
                                    viewModel.finishPoseTransformSession()
                                },
                                valueRange = 0.25f..3.0f,
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("pose_whole_scale_slider")
                            )
                        }

                        // Whole Skeleton Angle (Rotation)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Skeleton Angle: ${wholeAngleDeg.roundToInt()}°",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.ink,
                                    modifier = Modifier.testTag("pose_whole_angle_label")
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = colors.well,
                                    border = BorderStroke(1.dp, colors.border),
                                    modifier = Modifier
                                        .clickable {
                                            viewModel.finishPoseTransformSession()
                                            viewModel.setLayerPoseAngle(layer.id, 0f, recordUndo = true)
                                            viewModel.finishPoseTransformSession()
                                        }
                                        .testTag("pose_whole_angle_reset")
                                ) {
                                    Text(
                                        "0°",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.lavender,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Slider(
                                value = wholeAngleDeg.coerceIn(-180f, 180f),
                                onValueChange = { newAngle ->
                                    viewModel.setLayerPoseAngle(
                                        layerId = layer.id,
                                        targetAngleDeg = newAngle,
                                        recordUndo = !sliderUndoRecorded
                                    )
                                    sliderUndoRecorded = true
                                },
                                onValueChangeFinished = {
                                    sliderUndoRecorded = false
                                    viewModel.finishPoseTransformSession()
                                },
                                valueRange = -180f..180f,
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("pose_whole_angle_slider")
                            )
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceElevated,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            joints.keys.sorted().forEach { name ->
                                val isJointSelected = selectedJoint == name
                                Surface(
                                    shape = CircleShape,
                                    color = if (isJointSelected) colors.coralSoft else colors.well,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isJointSelected) colors.coral else colors.border
                                    ),
                                    modifier = Modifier
                                        .clickable { viewModel.selectPoseJoint(name) }
                                        .testTag("pose_joint_chip_$name")
                                ) {
                                    Text(
                                        name,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isJointSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isJointSelected) colors.coral else colors.ink,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "$selectedJoint X: ${pt.x.toInt()} px",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.ink,
                                maxLines = 1,
                                modifier = Modifier.testTag("pose_joint_x_label")
                            )
                            Slider(
                                value = pt.x.coerceIn(0f, canvasW),
                                onValueChange = { newX ->
                                    viewModel.updateLayerPoseJoint(
                                        layerId = layer.id,
                                        jointName = selectedJoint,
                                        x = newX,
                                        y = pt.y,
                                        recordUndo = !sliderUndoRecorded
                                    )
                                    sliderUndoRecorded = true
                                },
                                onValueChangeFinished = { sliderUndoRecorded = false },
                                valueRange = 0f..canvasW,
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("pose_joint_x_slider")
                            )
                        }

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "$selectedJoint Y: ${pt.y.toInt()} px",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.ink,
                                maxLines = 1,
                                modifier = Modifier.testTag("pose_joint_y_label")
                            )
                            Slider(
                                value = pt.y.coerceIn(0f, canvasH),
                                onValueChange = { newY ->
                                    viewModel.updateLayerPoseJoint(
                                        layerId = layer.id,
                                        jointName = selectedJoint,
                                        x = pt.x,
                                        y = newY,
                                        recordUndo = !sliderUndoRecorded
                                    )
                                    sliderUndoRecorded = true
                                },
                                onValueChangeFinished = { sliderUndoRecorded = false },
                                valueRange = 0f..canvasH,
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("pose_joint_y_slider")
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScenePlannerSheet(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onDismiss: () -> Unit
) {
    val project = state.project ?: return
    val scene = state.activeScene ?: return
    val colors = StudioTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val orderedScenes = project.scenes.sortedBy { it.orderIndex }

    var durationSec by remember(scene.id) { mutableFloatStateOf(scene.durationMs / 1000f) }
    var voiceover by remember(scene.id) { mutableStateOf(scene.audioPlan.voiceoverText) }
    var captions by remember(scene.id) { mutableStateOf(scene.audioPlan.captionsText) }
    var music by remember(scene.id) { mutableStateOf(scene.audioPlan.musicTrackNote) }
    var pauses by remember(scene.id) { mutableStateOf(scene.audioPlan.pausesAndSilenceNote) }
    var notes by remember(scene.id) { mutableStateOf(scene.notes) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 680.dp,
        containerColor = colors.surface,
        contentColor = colors.ink
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp)
                .imePadding()
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Reel Scenes & Audio Plan", style = MaterialTheme.typography.headlineSmall, color = colors.ink)
                    Text(
                        "Total Reel Duration: ${String.format("%.1fs", project.totalDurationMs / 1000f)} across ${project.scenes.size} scene(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.lavender
                    )
                }
                OutlinedButton(
                    onClick = { viewModel.addNewScene("Scene ${orderedScenes.size + 1}", 3000L) },
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.testTag("planner_add_scene_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = colors.coral, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Scene", color = colors.ink)
                }
            }

            // Customizable Scene Sequence Organizer (Swap / Duplicate / Insert Cut / Delete)
            Text("Scene Sequence (Hard Cuts)", style = MaterialTheme.typography.titleSmall, color = colors.ink)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                orderedScenes.forEachIndexed { idx, sc ->
                    val isSelected = sc.id == scene.id
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) colors.coralSoft else colors.surfaceElevated,
                        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, if (isSelected) colors.coral else colors.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { viewModel.selectScene(sc.id) }
                                    .testTag("scene_chip_${sc.id}")
                            ) {
                                Text(
                                    "${idx + 1}. ${sc.name}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${String.format("%.1fs", sc.effectiveDurationMs(project.fps) / 1000f)} · ${sc.frames.size} frame(s) · Hard Cut",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.inkSlate
                                )
                            }

                            IconButton(
                                onClick = { viewModel.moveScene(sc.id, -1) },
                                enabled = idx > 0,
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("scene_move_up_${sc.id}")
                            ) {
                                Icon(
                                    Icons.Rounded.ArrowUpward,
                                    contentDescription = "Move scene earlier",
                                    tint = if (idx > 0) colors.ink else colors.inkSlate.copy(alpha = 0.3f),
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            IconButton(
                                onClick = { viewModel.moveScene(sc.id, 1) },
                                enabled = idx < orderedScenes.lastIndex,
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("scene_move_down_${sc.id}")
                            ) {
                                Icon(
                                    Icons.Rounded.ArrowDownward,
                                    contentDescription = "Move scene later",
                                    tint = if (idx < orderedScenes.lastIndex) colors.ink else colors.inkSlate.copy(alpha = 0.3f),
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            IconButton(
                                onClick = { viewModel.duplicateScene(sc.id) },
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("scene_duplicate_${sc.id}")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate scene", tint = colors.lavender, modifier = Modifier.size(16.dp))
                            }
                            IconButton(
                                onClick = { viewModel.insertBlankSceneAfter(sc.id) },
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("scene_insert_after_${sc.id}")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Insert manual cut after", tint = colors.mint, modifier = Modifier.size(17.dp))
                            }
                            if (orderedScenes.size > 1) {
                                IconButton(
                                    onClick = { viewModel.deleteScene(sc.id) },
                                    modifier = Modifier
                                        .size(34.dp)
                                        .testTag("scene_delete_${sc.id}")
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete scene", tint = colors.error, modifier = Modifier.size(17.dp))
                                }
                            }
                        }
                    }
                }
            }

            // Scene Transition Cuts & Combine Tools
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.mintSoft.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, colors.mint.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Scene Fades & Combine", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.addSceneFadeEffect(fadeIn = true, fadeOut = false) },
                            border = BorderStroke(1.dp, colors.border),
                            modifier = Modifier.testTag("planner_add_fade_in_button")
                        ) {
                            Text("+ Fade In (0.5s)", color = colors.ink)
                        }
                        OutlinedButton(
                            onClick = { viewModel.addSceneFadeEffect(fadeIn = false, fadeOut = true) },
                            border = BorderStroke(1.dp, colors.border),
                            modifier = Modifier.testTag("planner_add_fade_out_button")
                        ) {
                            Text("+ Fade Out (0.5s)", color = colors.ink)
                        }
                        if (orderedScenes.indexOfFirst { it.id == scene.id } in 0 until orderedScenes.lastIndex) {
                            OutlinedButton(
                                onClick = { viewModel.mergeSceneWithNext(scene.id) },
                                border = BorderStroke(1.dp, colors.border),
                                modifier = Modifier.testTag("planner_merge_next_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.MergeType, contentDescription = null, tint = colors.ink, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Merge Next", color = colors.ink)
                            }
                        }
                        if (orderedScenes.size > 1) {
                            OutlinedButton(
                                onClick = { viewModel.combineAllScenesIntoOne() },
                                border = BorderStroke(1.dp, colors.border),
                                modifier = Modifier.testTag("planner_combine_all_scenes_button")
                            ) {
                                Text("Combine All (${orderedScenes.size})", color = colors.ink)
                            }
                        }
                    }
                }
            }

            Text("Scene Duration: ${String.format("%.1fs", durationSec)}", style = MaterialTheme.typography.labelMedium, color = colors.ink)
            Slider(value = durationSec, onValueChange = { durationSec = it }, valueRange = 1f..20f)

            OutlinedTextField(
                value = voiceover,
                onValueChange = { voiceover = it },
                label = { Text("Voiceover / Narration script") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = captions,
                onValueChange = { captions = it },
                label = { Text("On-screen Captions") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = music,
                onValueChange = { music = it },
                label = { Text("Background Music & SFX direction") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = pauses,
                onValueChange = { pauses = it },
                label = { Text("Pauses / Silence timing") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Scene direction notes") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    viewModel.updateSceneReelDetails(
                        durationMs = (durationSec * 1000f).toLong(),
                        audioPlan = scene.audioPlan.copy(
                            voiceoverText = voiceover.trim(),
                            captionsText = captions.trim(),
                            musicTrackNote = music.trim(),
                            pausesAndSilenceNote = pauses.trim()
                        ),
                        notes = notes.trim()
                    )
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.coral,
                    contentColor = Color.White
                )
            ) {
                Text("Save Scene Plan")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColorAndBrushSheet(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onDismiss: () -> Unit
) {
    val colors = StudioTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var hexInput by remember(state.brushColorHex) { mutableStateOf(state.brushColorHex) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 680.dp,
        containerColor = colors.surface,
        contentColor = colors.ink
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .imePadding()
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Brush & Color Palette", style = MaterialTheme.typography.headlineSmall, color = colors.ink)

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StudioSwatches.forEach { hex ->
                    val isSelected = state.brushColorHex.equals(hex, ignoreCase = true)
                    Surface(
                        shape = CircleShape,
                        color = parseHexColor(hex),
                        border = BorderStroke(if (isSelected) 3.dp else 1.5.dp, if (isSelected) colors.coral else colors.border),
                        modifier = Modifier
                            .size(40.dp)
                            .clickable {
                                hexInput = hex
                                viewModel.setBrushColor(hex)
                            }
                    ) {}
                }
            }

            OutlinedTextField(
                value = hexInput,
                onValueChange = {
                    hexInput = it
                    if (Regex("^#[0-9A-Fa-f]{6}$").matches(it.trim())) {
                        viewModel.setBrushColor(it.trim().uppercase())
                    }
                },
                label = { Text("Custom Hex Color (#RRGGBB)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text("Stroke Size: ${state.brushSize.toInt()} px", style = MaterialTheme.typography.labelMedium, color = colors.ink)
            Slider(
                value = state.brushSize,
                onValueChange = { viewModel.setBrushSize(it) },
                valueRange = 2f..60f
            )

            Text("Brush Opacity: ${(state.brushOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = colors.ink)
            Slider(
                value = state.brushOpacity,
                onValueChange = { viewModel.setBrushOpacity(it) },
                valueRange = 0.1f..1f
            )

            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.coral,
                    contentColor = Color.White
                )
            ) {
                Text("Done")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StaticDesignBriefSheet(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onDismiss: () -> Unit
) {
    val project = state.project ?: return
    val scene = state.activeScene ?: return
    val colors = StudioTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val orderedSlides = remember(project.scenes) { project.scenes.sortedBy { it.orderIndex } }

    val presets = remember {
        listOf(
            AspectRatioPreset.PORTRAIT_4_5,
            AspectRatioPreset.SQUARE_1_1,
            AspectRatioPreset.POSTER_A4,
            AspectRatioPreset.YOUTUBE_16_9,
            AspectRatioPreset.REEL_9_16,
            AspectRatioPreset.EMAIL_GRAPHIC,
            AspectRatioPreset.CUSTOM
        )
    }

    var selectedPreset by remember(project.id, project.canvasWidth, project.canvasHeight) {
        mutableStateOf(
            presets.firstOrNull {
                it != AspectRatioPreset.CUSTOM &&
                    it.width == project.canvasWidth &&
                    it.height == project.canvasHeight
            } ?: AspectRatioPreset.CUSTOM
        )
    }
    var widthText by remember(project.id, project.canvasWidth) { mutableStateOf(project.canvasWidth.toString()) }
    var heightText by remember(project.id, project.canvasHeight) { mutableStateOf(project.canvasHeight.toString()) }
    var brief by remember(project.id, project.creativeBrief) { mutableStateOf(project.creativeBrief) }
    var slideName by remember(scene.id, scene.name) { mutableStateOf(scene.name) }
    var notes by remember(scene.id, scene.notes) { mutableStateOf(scene.notes) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 680.dp,
        containerColor = colors.surface,
        contentColor = colors.ink
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp)
                .imePadding()
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.lavenderSoft,
                    border = BorderStroke(1.dp, colors.lavender.copy(alpha = 0.4f)),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Brush, contentDescription = null, tint = colors.lavender, modifier = Modifier.size(18.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Slides, Size & Design Brief", style = MaterialTheme.typography.headlineSmall, color = colors.ink)
                    Text(
                        "Multi-page static artboards & OpenCode deck direction (no video timeline).",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSlate
                    )
                }
            }

            // Slide Deck Sequence Management
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Slide Deck (${orderedSlides.size} page(s))", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                OutlinedButton(
                    onClick = { viewModel.addBlankSlide() },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.lavender.copy(alpha = 0.5f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("brief_add_slide_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = colors.lavender, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Slide", style = MaterialTheme.typography.labelMedium, color = colors.lavender)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                orderedSlides.forEachIndexed { idx, slide ->
                    val isCurrent = slide.id == scene.id
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isCurrent) colors.lavenderSoft.copy(alpha = 0.7f) else colors.surfaceElevated,
                        border = BorderStroke(
                            if (isCurrent) 1.5.dp else 1.dp,
                            if (isCurrent) colors.lavender else colors.border
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.selectSlide(slide.id) }
                            .testTag("brief_slide_row_${slide.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${idx + 1}. ${slide.name}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isCurrent) colors.lavender else colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${slide.layers.size} layer(s)${if (slide.notes.isNotBlank()) " · ${slide.notes}" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.inkSlate,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { viewModel.moveSlide(slide.id, -1) },
                                enabled = idx > 0,
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("brief_slide_up_${slide.id}")
                            ) {
                                Icon(
                                    Icons.Rounded.ArrowUpward,
                                    contentDescription = "Move slide earlier",
                                    tint = if (idx > 0) colors.inkSlate else colors.inkSlate.copy(alpha = 0.25f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = { viewModel.moveSlide(slide.id, +1) },
                                enabled = idx < orderedSlides.lastIndex,
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("brief_slide_down_${slide.id}")
                            ) {
                                Icon(
                                    Icons.Rounded.ArrowDownward,
                                    contentDescription = "Move slide later",
                                    tint = if (idx < orderedSlides.lastIndex) colors.inkSlate else colors.inkSlate.copy(alpha = 0.25f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = { viewModel.duplicateSlide(slide.id) },
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("brief_slide_duplicate_${slide.id}")
                            ) {
                                Icon(
                                    Icons.Rounded.ContentCopy,
                                    contentDescription = "Duplicate slide",
                                    tint = colors.inkSlate,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = { viewModel.deleteSlide(slide.id) },
                                enabled = orderedSlides.size > 1,
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("brief_slide_delete_${slide.id}")
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete slide",
                                    tint = if (orderedSlides.size > 1) colors.error else colors.inkSlate.copy(alpha = 0.25f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            Text("Preset Dimensions (Applies to Deck)", style = MaterialTheme.typography.titleSmall, color = colors.ink)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                presets.forEach { preset ->
                    FilterChip(
                        selected = selectedPreset == preset,
                        onClick = {
                            selectedPreset = preset
                            if (preset != AspectRatioPreset.CUSTOM) {
                                widthText = preset.width.toString()
                                heightText = preset.height.toString()
                            }
                        },
                        label = {
                            Text(
                                if (preset == AspectRatioPreset.CUSTOM) "Custom" else "${preset.shortCode} · ${preset.width}×${preset.height}"
                            )
                        },
                        modifier = Modifier.testTag("brief_preset_${preset.name.lowercase()}")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = widthText,
                    onValueChange = { raw ->
                        widthText = raw.filter { it.isDigit() }.take(4)
                        selectedPreset = AspectRatioPreset.CUSTOM
                    },
                    label = { Text("Width (px)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("brief_custom_width_input")
                )
                IconButton(
                    onClick = {
                        val oldW = widthText
                        widthText = heightText
                        heightText = oldW
                        selectedPreset = AspectRatioPreset.CUSTOM
                    },
                    modifier = Modifier.testTag("brief_swap_dimensions_button")
                ) {
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = "Swap width and height", tint = colors.lavender)
                }
                OutlinedTextField(
                    value = heightText,
                    onValueChange = { raw ->
                        heightText = raw.filter { it.isDigit() }.take(4)
                        selectedPreset = AspectRatioPreset.CUSTOM
                    },
                    label = { Text("Height (px)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("brief_custom_height_input")
                )
            }

            OutlinedTextField(
                value = brief,
                onValueChange = { brief = it },
                label = { Text("Deck Goal / Deliverable Brief (for OpenCode)") },
                placeholder = { Text("e.g., 3-slide product carousel with bold headline, photo callouts, and CTA") },
                minLines = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("brief_goal_input")
            )

            OutlinedTextField(
                value = slideName,
                onValueChange = { slideName = it },
                label = { Text("Current Slide Title") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("brief_slide_name_input")
            )

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Current Slide Layout & Export Notes") },
                placeholder = { Text("e.g., Clean editorial typography, warm off-white background, sharp contrast") },
                minLines = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("brief_notes_input")
            )

            Button(
                onClick = {
                    val w = (widthText.toIntOrNull() ?: project.canvasWidth).coerceIn(240, 4096)
                    val h = (heightText.toIntOrNull() ?: project.canvasHeight).coerceIn(240, 4096)
                    val aspectLabel = if (selectedPreset != AspectRatioPreset.CUSTOM &&
                        selectedPreset.width == w &&
                        selectedPreset.height == h
                    ) {
                        selectedPreset.shortCode
                    } else {
                        "${w}×${h}"
                    }
                    viewModel.updateStaticCanvasSpecs(
                        width = w,
                        height = h,
                        aspectLabel = aspectLabel,
                        brief = brief,
                        notes = notes,
                        slideName = slideName
                    )
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_static_brief_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.lavender,
                    contentColor = Color.White
                )
            ) {
                Text("Save Deck & Brief", fontWeight = FontWeight.Bold)
            }
        }
    }
}

