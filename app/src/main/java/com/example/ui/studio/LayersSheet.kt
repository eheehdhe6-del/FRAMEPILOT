package com.example.ui.studio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.BackgroundType
import com.example.domain.model.Layer
import com.example.domain.model.LayerCategory
import com.example.ui.components.parseHexColor
import com.example.ui.theme.StudioSwatches
import com.example.ui.theme.StudioTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LayersSheet(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onDismiss: () -> Unit
) {
    val scene = state.activeScene ?: return
    val colors = StudioTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showAddLayerDialog by remember { mutableStateOf(false) }
    var renameLayerTarget by remember { mutableStateOf<Layer?>(null) }

    // Display top-most layer first in panel (standard drawing app convention!)
    val layersTopFirst = remember(scene.layers) { scene.orderedLayers().reversed() }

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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Layers & Environment", style = MaterialTheme.typography.headlineSmall, color = colors.ink)
                    Text(
                        if (state.isStaticProject) "Top layer sits in front · Onion skin references previous slide."
                        else "Top layer sits in front · Onion skin defaults to active layer only.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSlate
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { viewModel.openSheet(StudioSheet.BACKGROUND) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.border)
                    ) {
                        Icon(Icons.Rounded.Landscape, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.sky)
                        Spacer(Modifier.width(4.dp))
                        Text("Backdrop", color = colors.ink)
                    }
                    Button(
                        onClick = { showAddLayerDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.coral,
                            contentColor = colors.onAccent
                        ),
                        modifier = Modifier.testTag("add_layer_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Layer")
                    }
                }
            }

            // Opacity control for selected layer
            state.selectedLayer?.let { sel ->
                val riggedCount = sel.sceneShapes.count { it.rigAttachment != null } +
                    sel.sceneStrokes.count { it.rigAttachment != null }
                val unboundCount = sel.sceneShapes.count { it.rigAttachment == null } +
                    sel.sceneStrokes.count { it.rigAttachment == null }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceElevated,
                    border = BorderStroke(1.dp, colors.border)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Selected: ${sel.name}", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                            Text("${(sel.opacity * 100).toInt()}% opacity", style = MaterialTheme.typography.labelSmall, color = colors.inkSlate)
                        }
                        if (!state.isStaticProject && (sel.groups.isNotEmpty() || riggedCount > 0)) {
                            Text(
                                "${sel.groups.size} group(s) · $riggedCount rigged element(s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.lavender
                            )
                        }
                        Slider(
                            value = sel.opacity,
                            onValueChange = { viewModel.setLayerOpacity(sel.id, it) },
                            valueRange = 0.05f..1f
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            TextButton(onClick = { viewModel.openSheet(StudioSheet.AI_INSPECTOR) }) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.lavender)
                                Spacer(Modifier.width(4.dp))
                                Text("Describe for AI", color = colors.lavender)
                            }
                            if (!state.isStaticProject) {
                                if (sel.category == LayerCategory.CHARACTER || sel.skeletonPose != null) {
                                    TextButton(
                                        onClick = { viewModel.openSheet(StudioSheet.POSE_EDITOR) },
                                        modifier = Modifier.testTag("edit_2d_pose_button")
                                    ) {
                                        Text("Edit 2D Pose", color = colors.mint)
                                    }
                                    if (unboundCount > 0) {
                                        TextButton(
                                            onClick = { viewModel.autoBindLayerToRig(sel.id) },
                                            modifier = Modifier.testTag("layers_auto_rig_button")
                                        ) {
                                            Text("Auto-Attach ($unboundCount)", color = colors.lavender)
                                        }
                                    }
                                } else {
                                    TextButton(
                                        onClick = {
                                            viewModel.ensureSkeletonRigOnLayer(sel.id)
                                            viewModel.openSheet(StudioSheet.POSE_EDITOR)
                                        },
                                        modifier = Modifier.testTag("add_2d_rig_button")
                                    ) {
                                        Text("Add 2D Rig", color = colors.mint)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (scene.layers.any { it.onionSkinEnabled != null }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Custom onion-skin overrides active",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.mint
                    )
                    TextButton(
                        onClick = { viewModel.resetOnionSkinToActiveLayerOnly() },
                        modifier = Modifier.testTag("reset_onion_active_only_button")
                    ) {
                        Text("Reset to Active Only", color = colors.mint)
                    }
                }
            }

            // Layers list
            layersTopFirst.forEach { layer ->
                val isSelected = layer.id == state.selectedLayerId
                val catColor = parseHexColor(layer.category.colorHex, colors.coral)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) colors.coralSoft.copy(alpha = 0.6f) else colors.surfaceElevated,
                    border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, if (isSelected) colors.coral else colors.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.selectLayer(layer.id) }
                        .testTag("layer_row_${layer.id}")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(catColor)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(layer.name, style = MaterialTheme.typography.titleSmall, color = colors.ink)
                                val labelText = layer.semantic.displayLabel("unlabelled")
                                Text(
                                    "${layer.category.label} · $labelText",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.inkSlate,
                                    maxLines = 1
                                )
                            }
                            IconButton(onClick = { viewModel.toggleLayerVisible(layer.id) }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    if (layer.visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                    contentDescription = "Toggle visibility",
                                    tint = if (layer.visible) colors.ink else colors.inkSlate.copy(alpha = 0.4f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(onClick = { viewModel.toggleLayerLocked(layer.id) }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    if (layer.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                    contentDescription = "Toggle lock",
                                    tint = if (layer.locked) colors.coral else colors.inkSlate,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                                if (!state.isStaticProject) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (layer.effectiveIsStatic) colors.skySoft else colors.coralSoft.copy(alpha = 0.8f),
                                        border = BorderStroke(
                                            1.dp,
                                            if (layer.effectiveIsStatic) colors.sky.copy(alpha = 0.45f) else colors.coral.copy(alpha = 0.45f)
                                        ),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 32.dp)
                                            .clickable { viewModel.toggleLayerStatic(layer.id) }
                                            .testTag("toggle_static_layer_${layer.id}")
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                        ) {
                                            Text(
                                                if (layer.effectiveIsStatic) "Static · Holds Scene" else "Animated · Cels",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (layer.effectiveIsStatic) colors.sky else colors.coral
                                            )
                                        }
                                    }
                                }
                                if (state.isStaticProject || !layer.effectiveIsStatic) {
                                    val isLayerOnionShown = state.onionSkinEnabled &&
                                        if (state.isStaticProject) {
                                            layer.effectiveOnionSkinEnabledForStatic(state.selectedLayerId)
                                        } else {
                                            layer.effectiveOnionSkinEnabled(state.selectedLayerId)
                                        }
                                    val onionLabel = when {
                                        !state.onionSkinEnabled -> if (state.isStaticProject) "Prev Slide: Muted" else "Onion: Muted"
                                        layer.onionSkinEnabled == true -> if (state.isStaticProject) "Prev Slide: On" else "Onion: On"
                                        layer.onionSkinEnabled == false -> if (state.isStaticProject) "Prev Slide: Off" else "Onion: Off"
                                        layer.id == state.selectedLayerId -> if (state.isStaticProject) "Prev Slide: Active" else "Onion: Active"
                                        else -> if (state.isStaticProject) "Prev Slide: Off" else "Onion: Off"
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isLayerOnionShown) colors.mintSoft else colors.well,
                                        border = BorderStroke(
                                            1.dp,
                                            if (isLayerOnionShown) colors.mint.copy(alpha = 0.50f) else colors.border
                                        ),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 32.dp)
                                            .clickable { viewModel.toggleLayerOnionSkin(layer.id) }
                                            .testTag("toggle_onion_layer_${layer.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Flip,
                                                contentDescription = "Toggle onion skin for ${layer.name}",
                                                tint = if (isLayerOnionShown) colors.mint else colors.inkSlate,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                onionLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isLayerOnionShown) colors.mint else colors.inkSlate
                                            )
                                        }
                                    }
                                }
                            }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { viewModel.moveLayer(layer.id, +1) }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move layer forward", tint = colors.inkSlate, modifier = Modifier.size(17.dp))
                            }
                            IconButton(onClick = { viewModel.moveLayer(layer.id, -1) }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move layer backward", tint = colors.inkSlate, modifier = Modifier.size(17.dp))
                            }
                            IconButton(onClick = { renameLayerTarget = layer }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = "Rename layer", tint = colors.inkSlate, modifier = Modifier.size(17.dp))
                            }
                            IconButton(onClick = { viewModel.duplicateLayer(layer.id) }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate layer", tint = colors.inkSlate, modifier = Modifier.size(17.dp))
                            }
                            IconButton(onClick = { viewModel.deleteLayer(layer.id) }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete layer", tint = colors.error, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddLayerDialog) {
        var newName by remember { mutableStateOf("") }
        var category by remember { mutableStateOf(LayerCategory.PROPS) }
        var isStatic by remember(state.isStaticProject) { mutableStateOf(state.isStaticProject) }
        AlertDialog(
            onDismissRequest = { showAddLayerDialog = false },
            containerColor = colors.surfaceElevated,
            titleContentColor = colors.ink,
            textContentColor = colors.inkSlate,
            title = { Text("New Layer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Layer name") },
                        placeholder = { Text(if (state.isStaticProject) "e.g., Header, Photo Callouts, CTA" else "e.g., Hero, Butterfly, Trees") },
                        singleLine = true
                    )
                    Text("Category", style = MaterialTheme.typography.labelMedium, color = colors.ink)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LayerCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = {
                                    category = cat
                                    if (cat == LayerCategory.BACKGROUND || state.isStaticProject) isStatic = true
                                },
                                label = { Text(cat.label) }
                            )
                        }
                    }
                    if (!state.isStaticProject) {
                        Text("Layer Timing & Behavior", style = MaterialTheme.typography.labelMedium, color = colors.ink)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !isStatic,
                                onClick = { isStatic = false },
                                label = { Text("Animated (Cels)") },
                                modifier = Modifier.testTag("add_layer_animated_chip")
                            )
                            FilterChip(
                                selected = isStatic,
                                onClick = { isStatic = true },
                                label = { Text("Static (Holds Scene)") },
                                modifier = Modifier.testTag("add_layer_static_chip")
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.createLayer(newName, category, isStatic)
                    showAddLayerDialog = false
                }) { Text("Create", color = colors.coral) }
            },
            dismissButton = {
                TextButton(onClick = { showAddLayerDialog = false }) { Text("Cancel", color = colors.inkSlate) }
            }
        )
    }

    renameLayerTarget?.let { layer ->
        var text by remember(layer.id) { mutableStateOf(layer.name) }
        AlertDialog(
            onDismissRequest = { renameLayerTarget = null },
            containerColor = colors.surfaceElevated,
            titleContentColor = colors.ink,
            title = { Text("Rename Layer") },
            text = {
                OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameLayer(layer.id, text)
                    renameLayerTarget = null
                }) { Text("Save", color = colors.coral) }
            },
            dismissButton = {
                TextButton(onClick = { renameLayerTarget = null }) { Text("Cancel", color = colors.inkSlate) }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackgroundEditorSheet(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onDismiss: () -> Unit
) {
    val scene = state.activeScene ?: return
    val bg = scene.background
    val colors = StudioTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var type by remember(scene.id, bg.type) { mutableStateOf(bg.type) }
    var primaryHex by remember(scene.id) { mutableStateOf(bg.primaryColorHex) }
    var secondaryHex by remember(scene.id) { mutableStateOf(bg.secondaryColorHex) }
    var envDesc by remember(scene.id) { mutableStateOf(bg.environmentDescription) }
    var elementsText by remember(scene.id) { mutableStateOf(bg.elementsDescription.joinToString("\n")) }
    var textureNote by remember(scene.id) { mutableStateOf(bg.textureNote) }
    var imageUri by remember(scene.id, bg.imageUri) { mutableStateOf(bg.imageUri) }
    var videoUri by remember(scene.id, bg.videoUri) { mutableStateOf(bg.videoUri) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            type = BackgroundType.IMAGE
            videoUri = null
            viewModel.importBackgroundImageFromUri(uri)
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            type = BackgroundType.VIDEO
            viewModel.importBackgroundVideoFromUri(uri)
        }
    }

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
            Text(
                if (state.isStaticProject) "Backdrop, Image & Video" else "Background, Image & Video",
                style = MaterialTheme.typography.headlineSmall,
                color = colors.ink
            )
            Text(
                if (state.isStaticProject) {
                    "Pick a solid/gradient backdrop or import an image or video frame to sketch layouts and annotations on top."
                } else {
                    "Describe the world behind your characters or import an image/video reference to animate and trace over."
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSlate
            )

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BackgroundType.entries.forEach { bt ->
                    FilterChip(
                        selected = type == bt,
                        onClick = { type = bt },
                        label = { Text(bt.label) }
                    )
                }
            }

            Text("Backdrop Colors", style = MaterialTheme.typography.titleSmall, color = colors.ink)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("#FFFDF9", "#DFF2FF", "#FFE7E3", "#EEEBFF", "#DDF7EE", "#FFF5D6", "#1F2430", "#0A0B10").forEach { hex ->
                    Surface(
                        shape = CircleShape,
                        color = parseHexColor(hex),
                        border = BorderStroke(if (primaryHex == hex) 3.dp else 1.dp, if (primaryHex == hex) colors.coral else colors.border),
                        modifier = Modifier
                            .size(36.dp)
                            .clickable { primaryHex = hex }
                    ) {}
                }
            }

            if (type == BackgroundType.GRADIENT) {
                Text("Gradient Bottom Color", style = MaterialTheme.typography.labelMedium, color = colors.ink)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("#FFF7E4", "#E4F1FF", "#FFD15C", "#FF6B5B", "#7E6BFF", "#2EC49A", "#131621").forEach { hex ->
                        Surface(
                            shape = CircleShape,
                            color = parseHexColor(hex),
                            border = BorderStroke(if (secondaryHex == hex) 3.dp else 1.dp, if (secondaryHex == hex) colors.lavender else colors.border),
                            modifier = Modifier
                                .size(34.dp)
                                .clickable { secondaryHex = hex }
                        ) {}
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (type == BackgroundType.IMAGE && !imageUri.isNullOrBlank()) colors.mint else colors.border),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("background_import_image_button")
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, tint = colors.sky, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        if (type == BackgroundType.IMAGE && !imageUri.isNullOrBlank()) "Replace Image ✓" else "Import Image",
                        color = colors.ink,
                        maxLines = 1
                    )
                }
                OutlinedButton(
                    onClick = {
                        videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (!videoUri.isNullOrBlank()) colors.mint else colors.border),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("background_import_video_button")
                ) {
                    Icon(Icons.Rounded.VideoFile, contentDescription = null, tint = colors.lavender, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        if (!videoUri.isNullOrBlank()) "Replace Video ✓" else "Import Video",
                        color = colors.ink,
                        maxLines = 1
                    )
                }
            }
            if (!imageUri.isNullOrBlank() || !videoUri.isNullOrBlank()) {
                OutlinedButton(
                    onClick = {
                        viewModel.removeBackgroundImage()
                        imageUri = null
                        videoUri = null
                        type = BackgroundType.SOLID
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.error.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("remove_background_image_button")
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove imported media", tint = colors.error, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Remove Imported Media", color = colors.error)
                }
            }

            OutlinedTextField(
                value = envDesc,
                onValueChange = { envDesc = it },
                label = { Text("What is this environment? (for AI)") },
                placeholder = { Text("e.g., Sunny park with blue sky, distant mountains, grass floor") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = elementsText,
                onValueChange = { elementsText = it },
                label = { Text("Background elements (one per line)") },
                placeholder = { Text("Sky: soft blue gradient\nMountains: distant purple ridge\nFloor: green grass") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = textureNote,
                onValueChange = { textureNote = it },
                label = { Text("Lighting / Texture mood") },
                placeholder = { Text("e.g., Warm morning paper grain, soft shadows") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    viewModel.updateBackground(
                        bg.copy(
                            type = type,
                            primaryColorHex = primaryHex,
                            secondaryColorHex = secondaryHex,
                            imageUri = imageUri,
                            videoUri = videoUri,
                            textureNote = textureNote,
                            environmentDescription = envDesc.trim(),
                            elementsDescription = elementsText.lines().map { it.trim() }.filter { it.isNotBlank() }
                        )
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
                Text("Save Backdrop")
            }
        }
    }
}
