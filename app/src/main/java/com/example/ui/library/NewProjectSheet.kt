package com.example.ui.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.model.AspectRatioPreset
import com.example.domain.model.ProjectType
import com.example.ui.theme.StudioTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NewProjectSheet(
    onDismiss: () -> Unit,
    onCreate: (
        name: String,
        projectType: ProjectType,
        preset: AspectRatioPreset,
        customW: Int,
        customH: Int,
        fps: Int,
        startTutorial: Boolean,
        creativeBrief: String,
        initialImageUri: Uri?,
        initialVideoUri: Uri?
    ) -> Unit
) {
    val colors = StudioTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var projectType by remember { mutableStateOf(ProjectType.ANIMATION) }
    var name by remember { mutableStateOf("My Reel Story") }
    var hasEditedName by remember { mutableStateOf(false) }
    var selectedPreset by remember { mutableStateOf(AspectRatioPreset.REEL_9_16) }
    var customWidth by remember { mutableStateOf("1080") }
    var customHeight by remember { mutableStateOf("1920") }
    var selectedFps by remember { mutableIntStateOf(24) }
    var startTutorial by remember { mutableStateOf(false) }
    var creativeBrief by remember { mutableStateOf("") }
    var pickedImageUri by remember { mutableStateOf<Uri?>(null) }
    var pickedVideoUri by remember { mutableStateOf<Uri?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedImageUri = uri
            pickedVideoUri = null
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedVideoUri = uri
            pickedImageUri = null
        }
    }

    val visiblePresets = remember(projectType) {
        if (projectType == ProjectType.STATIC_GRAPHIC) {
            listOf(
                AspectRatioPreset.PORTRAIT_4_5,
                AspectRatioPreset.SQUARE_1_1,
                AspectRatioPreset.POSTER_A4,
                AspectRatioPreset.YOUTUBE_16_9,
                AspectRatioPreset.REEL_9_16,
                AspectRatioPreset.EMAIL_GRAPHIC,
                AspectRatioPreset.CUSTOM
            )
        } else {
            listOf(
                AspectRatioPreset.REEL_9_16,
                AspectRatioPreset.YOUTUBE_16_9,
                AspectRatioPreset.SQUARE_1_1,
                AspectRatioPreset.PORTRAIT_4_5,
                AspectRatioPreset.CUSTOM
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 680.dp,
        containerColor = colors.surface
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (projectType == ProjectType.STATIC_GRAPHIC) colors.lavenderSoft else colors.coralSoft,
                    border = BorderStroke(
                        1.dp,
                        if (projectType == ProjectType.STATIC_GRAPHIC) colors.lavender.copy(alpha = 0.35f)
                        else colors.coral.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (projectType == ProjectType.STATIC_GRAPHIC) Icons.Rounded.Brush else Icons.Rounded.MovieCreation,
                            contentDescription = null,
                            tint = if (projectType == ProjectType.STATIC_GRAPHIC) colors.lavender else colors.coral
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        if (projectType == ProjectType.STATIC_GRAPHIC) "New Static Graphic" else "New Animation Project",
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.ink
                    )
                    Text(
                        if (projectType == ProjectType.STATIC_GRAPHIC) {
                            "Multi-slide static poster, email, layout sketch or photo markup."
                        } else {
                            "Pick a canvas size and start animating right away."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkSlate
                    )
                }
            }

            // Segmented Project Type Selector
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
                    listOf(
                        ProjectType.ANIMATION to Icons.Rounded.MovieCreation,
                        ProjectType.STATIC_GRAPHIC to Icons.Rounded.Brush
                    ).forEach { (type, icon) ->
                        val selected = projectType == type
                        val accent = if (type == ProjectType.STATIC_GRAPHIC) colors.lavender else colors.coral
                        val accentSoft = if (type == ProjectType.STATIC_GRAPHIC) colors.lavenderSoft else colors.coralSoft
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) accentSoft else colors.surfaceElevated.copy(alpha = 0.4f),
                            border = if (selected) BorderStroke(1.25.dp, accent.copy(alpha = 0.5f)) else null,
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    projectType = type
                                    if (!hasEditedName) {
                                        name = if (type == ProjectType.STATIC_GRAPHIC) "My Graphic Sketch" else "My Reel Story"
                                    }
                                    if (type == ProjectType.STATIC_GRAPHIC && selectedPreset == AspectRatioPreset.REEL_9_16) {
                                        selectedPreset = AspectRatioPreset.PORTRAIT_4_5
                                        customWidth = AspectRatioPreset.PORTRAIT_4_5.width.toString()
                                        customHeight = AspectRatioPreset.PORTRAIT_4_5.height.toString()
                                    } else if (type == ProjectType.ANIMATION &&
                                        (selectedPreset == AspectRatioPreset.POSTER_A4 || selectedPreset == AspectRatioPreset.EMAIL_GRAPHIC)
                                    ) {
                                        selectedPreset = AspectRatioPreset.REEL_9_16
                                        customWidth = AspectRatioPreset.REEL_9_16.width.toString()
                                        customHeight = AspectRatioPreset.REEL_9_16.height.toString()
                                    }
                                }
                                .testTag("project_type_${type.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    icon,
                                    contentDescription = null,
                                    tint = if (selected) accent else colors.inkSlate,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    type.shortLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) accent else colors.inkSlate
                                )
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    hasEditedName = true
                },
                label = { Text("Project Name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("new_project_name_input"),
                shape = RoundedCornerShape(14.dp)
            )

            Text("Canvas Size & Aspect Ratio", style = MaterialTheme.typography.titleSmall, color = colors.ink)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                visiblePresets.forEach { preset ->
                    val isSelected = selectedPreset == preset
                    val accent = if (projectType == ProjectType.STATIC_GRAPHIC) colors.lavender else colors.coral
                    val accentSoft = if (projectType == ProjectType.STATIC_GRAPHIC) colors.lavenderSoft else colors.coralSoft
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) accentSoft else colors.surfaceElevated,
                        border = BorderStroke(
                            width = if (isSelected) 1.75.dp else 1.dp,
                            color = if (isSelected) accent else colors.border
                        ),
                        modifier = Modifier
                            .clickable {
                                selectedPreset = preset
                                if (preset != AspectRatioPreset.CUSTOM) {
                                    customWidth = preset.width.toString()
                                    customHeight = preset.height.toString()
                                }
                            }
                            .testTag("preset_${preset.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val ratioW = when (preset) {
                                AspectRatioPreset.REEL_9_16 -> 10.dp
                                AspectRatioPreset.YOUTUBE_16_9 -> 20.dp
                                AspectRatioPreset.SQUARE_1_1 -> 14.dp
                                AspectRatioPreset.PORTRAIT_4_5 -> 12.dp
                                AspectRatioPreset.POSTER_A4 -> 12.dp
                                AspectRatioPreset.EMAIL_GRAPHIC -> 12.dp
                                AspectRatioPreset.CUSTOM -> 16.dp
                            }
                            val ratioH = when (preset) {
                                AspectRatioPreset.REEL_9_16 -> 18.dp
                                AspectRatioPreset.YOUTUBE_16_9 -> 12.dp
                                AspectRatioPreset.SQUARE_1_1 -> 14.dp
                                AspectRatioPreset.PORTRAIT_4_5 -> 15.dp
                                AspectRatioPreset.POSTER_A4 -> 17.dp
                                AspectRatioPreset.EMAIL_GRAPHIC -> 16.dp
                                AspectRatioPreset.CUSTOM -> 16.dp
                            }
                            Box(
                                modifier = Modifier
                                    .size(width = ratioW, height = ratioH)
                                    .background(
                                        if (isSelected) accent else colors.inkSlate.copy(alpha = 0.4f),
                                        RoundedCornerShape(3.dp)
                                    )
                            )
                            Column {
                                Text(
                                    preset.shortCode,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.ink
                                )
                                Text(
                                    if (preset == AspectRatioPreset.CUSTOM) "Custom px"
                                    else "${preset.width}×${preset.height}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.inkSlate
                                )
                            }
                        }
                    }
                }
            }

            if (selectedPreset == AspectRatioPreset.CUSTOM || projectType == ProjectType.STATIC_GRAPHIC) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = customWidth,
                        onValueChange = {
                            customWidth = it.filter { ch -> ch.isDigit() }
                            selectedPreset = AspectRatioPreset.CUSTOM
                        },
                        label = { Text("Width (px)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_width_input"),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.well,
                        border = BorderStroke(1.dp, colors.border),
                        modifier = Modifier.size(44.dp)
                    ) {
                        IconButton(
                            onClick = {
                                val oldW = customWidth
                                customWidth = customHeight
                                customHeight = oldW
                                selectedPreset = AspectRatioPreset.CUSTOM
                            },
                            modifier = Modifier.testTag("swap_dimensions_button")
                        ) {
                            Icon(
                                Icons.Rounded.SwapHoriz,
                                contentDescription = "Swap width and height",
                                tint = colors.ink
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customHeight,
                        onValueChange = {
                            customHeight = it.filter { ch -> ch.isDigit() }
                            selectedPreset = AspectRatioPreset.CUSTOM
                        },
                        label = { Text("Height (px)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_height_input"),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }

            if (projectType == ProjectType.STATIC_GRAPHIC) {
                OutlinedTextField(
                    value = creativeBrief,
                    onValueChange = { creativeBrief = it },
                    label = { Text("Design Goal / Brief for OpenCode (optional)") },
                    placeholder = { Text("e.g., Summer sale poster, newsletter header, or edited photo layout") },
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("static_brief_input"),
                    shape = RoundedCornerShape(14.dp)
                )
            } else {
                Text("Frame Rate (FPS)", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(12 to "12 FPS · Sketch", 24 to "24 FPS · Smooth", 30 to "30 FPS · Reels").forEach { (fps, label) ->
                        FilterChip(
                            selected = selectedFps == fps,
                            onClick = { selectedFps = fps },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.lavenderSoft,
                                selectedLabelColor = colors.ink
                            ),
                            modifier = Modifier.testTag("fps_chip_$fps")
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.well,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = colors.lavender)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("Show quick studio tips", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                                Text("Short interactive hints while you draw", style = MaterialTheme.typography.bodySmall, color = colors.inkSlate)
                            }
                        }
                        Switch(checked = startTutorial, onCheckedChange = { startTutorial = it })
                    }
                }
            }

            // Optional Base Media Import (either Image OR Video) available in BOTH modes
            Text(
                "Import Reference Media (Optional)",
                style = MaterialTheme.typography.titleSmall,
                color = colors.ink
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (pickedImageUri != null) colors.mint else colors.border
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("new_project_import_image_button")
                ) {
                    Icon(
                        Icons.Rounded.Image,
                        contentDescription = null,
                        tint = if (pickedImageUri != null) colors.mint else colors.sky,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (pickedImageUri != null) "Image Ready ✓" else "Import Image",
                        color = colors.ink,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = {
                        videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (pickedVideoUri != null) colors.mint else colors.border
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("new_project_import_video_button")
                ) {
                    Icon(
                        Icons.Rounded.VideoFile,
                        contentDescription = null,
                        tint = if (pickedVideoUri != null) colors.mint else colors.lavender,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (pickedVideoUri != null) "Video Ready ✓" else "Import Video",
                        color = colors.ink,
                        maxLines = 1
                    )
                }

                if (pickedImageUri != null || pickedVideoUri != null) {
                    IconButton(onClick = {
                        pickedImageUri = null
                        pickedVideoUri = null
                    }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Remove imported media", tint = colors.inkSlate)
                    }
                }
            }

            Button(
                onClick = {
                    val defaultName = if (projectType == ProjectType.STATIC_GRAPHIC) "Untitled Graphic" else "Untitled Studio"
                    onCreate(
                        name.trim().ifBlank { defaultName },
                        projectType,
                        selectedPreset,
                        customWidth.toIntOrNull() ?: 1080,
                        customHeight.toIntOrNull() ?: if (projectType == ProjectType.STATIC_GRAPHIC) 1350 else 1920,
                        selectedFps,
                        startTutorial,
                        creativeBrief,
                        pickedImageUri,
                        pickedVideoUri
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("start_creating_button"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (projectType == ProjectType.STATIC_GRAPHIC) colors.lavender else colors.coral,
                    contentColor = colors.onAccent
                )
            ) {
                Text(
                    if (projectType == ProjectType.STATIC_GRAPHIC) "Open Graphic Canvas" else "Start Creating",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
