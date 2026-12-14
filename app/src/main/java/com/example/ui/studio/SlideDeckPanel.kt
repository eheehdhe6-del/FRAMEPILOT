package com.example.ui.studio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.FramePilotProject
import com.example.domain.model.Scene
import com.example.ui.components.rememberSceneBackdropBitmap
import com.example.ui.components.renderSceneDocument
import com.example.ui.theme.StudioTheme
import kotlin.math.min

@Composable
fun SlideDeckPanel(
    state: StudioUiState,
    viewModel: StudioViewModel,
    modifier: Modifier = Modifier,
    isSidePanel: Boolean = false
) {
    val project = state.project ?: return
    val orderedSlides = remember(project.scenes) { project.scenes.sortedBy { it.orderIndex } }
    val selectedIdx = orderedSlides.indexOfFirst { it.id == state.activeScene?.id }.coerceAtLeast(0)
    val activeSlide = orderedSlides.getOrNull(selectedIdx) ?: return
    val colors = StudioTheme.colors

    var renameTarget by remember { mutableStateOf<Scene?>(null) }

    Surface(
        color = colors.surface,
        border = BorderStroke(0.75.dp, colors.border),
        shape = if (isSidePanel) {
            RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)
        } else {
            RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
        },
        shadowElevation = 10.dp,
        modifier = modifier
            .then(if (isSidePanel) Modifier.fillMaxHeight() else Modifier.fillMaxWidth())
            .testTag("slide_deck_panel")
    ) {
        if (isSidePanel) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .displayCutoutPadding()
                    .navigationBarsPadding()
                    .padding(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = { viewModel.stepSlide(-1) },
                        enabled = selectedIdx > 0,
                        modifier = Modifier
                            .size(30.dp)
                            .testTag("slide_prev_button")
                    ) {
                        Icon(
                            Icons.Rounded.ChevronLeft,
                            contentDescription = "Previous slide",
                            tint = if (selectedIdx > 0) colors.ink else colors.inkSlate.copy(alpha = 0.3f)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = colors.lavenderSoft,
                        border = BorderStroke(0.75.dp, colors.lavender.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clickable { viewModel.openSheet(StudioSheet.SCENE_PLANNER) }
                            .testTag("slide_indicator_pill")
                    ) {
                        Text(
                            if (state.slideDeckExpanded) "Slide ${selectedIdx + 1}/${orderedSlides.size}" else "${selectedIdx + 1}/${orderedSlides.size}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.lavender,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    IconButton(
                        onClick = { viewModel.stepSlide(+1) },
                        enabled = selectedIdx < orderedSlides.lastIndex,
                        modifier = Modifier
                            .size(30.dp)
                            .testTag("slide_next_button")
                    ) {
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = "Next slide",
                            tint = if (selectedIdx < orderedSlides.lastIndex) colors.ink else colors.inkSlate.copy(alpha = 0.3f)
                        )
                    }
                    IconButton(
                        onClick = { viewModel.toggleSlideDeckExpanded() },
                        modifier = Modifier
                            .size(30.dp)
                            .testTag("slide_deck_expand_button")
                    ) {
                        Icon(
                            if (state.slideDeckExpanded) Icons.Rounded.ChevronRight else Icons.Rounded.ChevronLeft,
                            contentDescription = if (state.slideDeckExpanded) "Collapse slide strip" else "Expand slide strip",
                            tint = colors.inkSlate
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colors.coral,
                        modifier = Modifier
                            .clickable { viewModel.addBlankSlide() }
                            .testTag("slide_add_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                            Text("Slide", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = colors.well,
                        border = BorderStroke(0.75.dp, colors.border),
                        modifier = Modifier
                            .clickable { viewModel.duplicateSlide(activeSlide.id) }
                            .testTag("slide_duplicate_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate slide", tint = colors.ink, modifier = Modifier.size(13.dp))
                            Text("Dup", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = colors.ink, maxLines = 1)
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = colors.well,
                        border = BorderStroke(0.75.dp, colors.border),
                        modifier = Modifier
                            .clickable { viewModel.openSheet(StudioSheet.LAYERS) }
                            .testTag("slide_layers_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Rounded.Layers, contentDescription = "Layers", tint = colors.sky, modifier = Modifier.size(13.dp))
                            if (state.slideDeckExpanded) {
                                Text("Layers", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = colors.ink, maxLines = 1)
                            }
                        }
                    }
                    IconButton(
                        onClick = { viewModel.moveSlide(activeSlide.id, -1) },
                        enabled = selectedIdx > 0,
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("slide_move_left_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = "Move slide earlier",
                            tint = if (selectedIdx > 0) colors.ink else colors.inkSlate.copy(alpha = 0.3f),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(
                        onClick = { viewModel.moveSlide(activeSlide.id, +1) },
                        enabled = selectedIdx < orderedSlides.lastIndex,
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("slide_move_right_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Move slide later",
                            tint = if (selectedIdx < orderedSlides.lastIndex) colors.ink else colors.inkSlate.copy(alpha = 0.3f),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(
                        onClick = { renameTarget = activeSlide },
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("slide_rename_button")
                    ) {
                        Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = "Rename slide", tint = colors.inkSlate, modifier = Modifier.size(15.dp))
                    }
                    IconButton(
                        onClick = { viewModel.deleteSlide(activeSlide.id) },
                        enabled = orderedSlides.size > 1,
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("slide_delete_button")
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete slide",
                            tint = if (orderedSlides.size > 1) colors.error else colors.inkSlate.copy(alpha = 0.3f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (state.slideDeckExpanded) {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(colors.well.copy(alpha = 0.65f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        itemsIndexed(orderedSlides, key = { _, slide -> slide.id }) { idx, slide ->
                            val isSelected = slide.id == activeSlide.id
                            SlideThumbnailCard(
                                project = project,
                                slide = slide,
                                slideIndex = idx,
                                isSelected = isSelected,
                                onSelect = { viewModel.selectSlide(slide.id) }
                            )
                        }
                    }
                }
            }
        } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.toggleSlideDeckExpanded() }
                    .padding(top = 4.dp, bottom = 2.dp)
                    .testTag("slide_deck_collapse_toggle"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 34.dp, height = 3.dp)
                        .background(colors.border.copy(alpha = 0.95f), CircleShape)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = { viewModel.stepSlide(-1) },
                        enabled = selectedIdx > 0,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("slide_prev_button")
                    ) {
                        Icon(
                            Icons.Rounded.ChevronLeft,
                            contentDescription = "Previous slide",
                            tint = if (selectedIdx > 0) colors.ink else colors.inkSlate.copy(alpha = 0.3f)
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = colors.lavenderSoft,
                        border = BorderStroke(0.75.dp, colors.lavender.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .clickable { viewModel.openSheet(StudioSheet.SCENE_PLANNER) }
                            .testTag("slide_indicator_pill")
                    ) {
                        Text(
                            "Slide ${selectedIdx + 1}/${orderedSlides.size}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.lavender,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }

                    IconButton(
                        onClick = { viewModel.stepSlide(+1) },
                        enabled = selectedIdx < orderedSlides.lastIndex,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("slide_next_button")
                    ) {
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = "Next slide",
                            tint = if (selectedIdx < orderedSlides.lastIndex) colors.ink else colors.inkSlate.copy(alpha = 0.3f)
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = colors.coral,
                        modifier = Modifier
                            .clickable { viewModel.addBlankSlide() }
                            .testTag("slide_add_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                            Text(
                                "Slide",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = colors.well,
                        border = BorderStroke(0.75.dp, colors.border),
                        modifier = Modifier
                            .clickable { viewModel.duplicateSlide(activeSlide.id) }
                            .testTag("slide_duplicate_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate slide", tint = colors.ink, modifier = Modifier.size(13.dp))
                            Text(
                                "Duplicate",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.ink,
                                maxLines = 1
                            )
                        }
                    }

                    IconButton(
                        onClick = { viewModel.moveSlide(activeSlide.id, -1) },
                        enabled = selectedIdx > 0,
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("slide_move_left_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = "Move slide earlier",
                            tint = if (selectedIdx > 0) colors.ink else colors.inkSlate.copy(alpha = 0.3f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    IconButton(
                        onClick = { viewModel.moveSlide(activeSlide.id, +1) },
                        enabled = selectedIdx < orderedSlides.lastIndex,
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("slide_move_right_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Move slide later",
                            tint = if (selectedIdx < orderedSlides.lastIndex) colors.ink else colors.inkSlate.copy(alpha = 0.3f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    IconButton(
                        onClick = { renameTarget = activeSlide },
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("slide_rename_button")
                    ) {
                        Icon(
                            Icons.Rounded.DriveFileRenameOutline,
                            contentDescription = "Rename slide",
                            tint = colors.inkSlate,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    IconButton(
                        onClick = { viewModel.deleteSlide(activeSlide.id) },
                        enabled = orderedSlides.size > 1,
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("slide_delete_button")
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete slide",
                            tint = if (orderedSlides.size > 1) colors.error else colors.inkSlate.copy(alpha = 0.3f),
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = colors.well,
                        border = BorderStroke(0.75.dp, colors.border),
                        modifier = Modifier
                            .clickable { viewModel.openSheet(StudioSheet.LAYERS) }
                            .testTag("slide_layers_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.Layers, contentDescription = null, tint = colors.sky, modifier = Modifier.size(13.dp))
                            Text(
                                "Layers",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.ink,
                                maxLines = 1
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { viewModel.toggleSlideDeckExpanded() },
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("slide_deck_expand_button")
                ) {
                    Icon(
                        if (state.slideDeckExpanded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                        contentDescription = if (state.slideDeckExpanded) "Collapse slide strip" else "Expand slide strip",
                        tint = colors.inkSlate
                    )
                }
            }

            AnimatedVisibility(visible = state.slideDeckExpanded) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(orderedSlides, key = { _, slide -> slide.id }) { idx, slide ->
                        val isSelected = slide.id == activeSlide.id
                        SlideThumbnailCard(
                            project = project,
                            slide = slide,
                            slideIndex = idx,
                            isSelected = isSelected,
                            onSelect = { viewModel.selectSlide(slide.id) }
                        )
                    }
                }
            }
        }
        }
    }

    renameTarget?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = colors.surfaceElevated,
            titleContentColor = colors.ink,
            title = { Text("Rename Slide") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Slide title") },
                    singleLine = true,
                    modifier = Modifier.testTag("slide_rename_input")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renameSlide(target.id, text)
                        renameTarget = null
                    },
                    modifier = Modifier.testTag("slide_rename_save_button")
                ) {
                    Text("Save", color = colors.lavender)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("Cancel", color = colors.inkSlate)
                }
            }
        )
    }
}

@Composable
private fun SlideThumbnailCard(
    project: FramePilotProject,
    slide: Scene,
    slideIndex: Int,
    isSelected: Boolean,
    onSelect: () -> Unit
) {
    val colors = StudioTheme.colors
    val textMeasurer = rememberTextMeasurer()
    val bgBitmap = rememberSceneBackdropBitmap(slide.background, playheadTimeMs = 0L, maxDim = 256)
    val thumbFrame = remember(slide.frames) { slide.orderedFrames().firstOrNull() }
    val thumbW = if (project.canvasWidth >= project.canvasHeight) 82.dp else 58.dp
    val thumbH = 62.dp

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) colors.lavenderSoft else colors.surfaceElevated,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) colors.lavender else colors.border
        ),
        shadowElevation = if (isSelected) 4.dp else 1.dp,
        modifier = Modifier
            .widthIn(min = thumbW + 12.dp, max = 112.dp)
            .clickable(onClick = onSelect)
            .semantics { contentDescription = "Slide ${slideIndex + 1}: ${slide.name}" }
            .testTag("slide_card_${slide.id}")
    ) {
        Column(
            modifier = Modifier.padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(thumbW)
                    .height(thumbH)
                    .clip(RoundedCornerShape(9.dp))
                    .background(colors.well)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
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
                            scene = slide,
                            activeFrame = thumbFrame,
                            onionSkinEnabled = false,
                            textMeasurer = textMeasurer,
                            showPoseSkeleton = false,
                            backgroundImage = bgBitmap
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = if (isSelected) colors.lavender else colors.surfaceGlass,
                    border = BorderStroke(0.5.dp, colors.border),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(3.dp)
                ) {
                    Text(
                        "${slideIndex + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) Color.White else colors.ink,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }

            Text(
                slide.name,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) colors.lavender else colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
