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
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.AnimationFrame
import com.example.domain.model.FramePilotProject
import com.example.domain.model.MotionActionType
import com.example.domain.model.Scene
import com.example.domain.model.StudioMode
import com.example.engine.TimelineEngine
import com.example.ui.components.renderSceneDocument
import com.example.ui.theme.StudioTheme
import kotlin.math.min

@Composable
fun TimelinePanel(
    state: StudioUiState,
    viewModel: StudioViewModel,
    modifier: Modifier = Modifier,
    isSidePanel: Boolean = false
) {
    val project = state.project ?: return
    val scene = state.activeScene ?: return
    val colors = StudioTheme.colors
    val orderedFrames = remember(scene.frames) { TimelineEngine.normalizeOrder(scene.frames) }
    val selectedIdx = orderedFrames.indexOfFirst { it.id == state.selectedFrameId }.coerceAtLeast(0)
    val selectedFrame = orderedFrames.getOrNull(selectedIdx)

    val showTracksTab = state.activeMode == StudioMode.MOTION_STUDIO
    var showFrameNoteDialog by remember { mutableStateOf(false) }
    var showHoldDialog by remember { mutableStateOf(false) }

    Surface(
        color = colors.surface,
        border = BorderStroke(0.75.dp, colors.border),
        shape = if (isSidePanel) {
            RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)
        } else {
            RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
        },
        shadowElevation = 10.dp,
        modifier = modifier.then(if (isSidePanel) Modifier.fillMaxHeight() else Modifier.fillMaxWidth())
    ) {
        if (isSidePanel) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .displayCutoutPadding()
                    .navigationBarsPadding()
            ) {
                // Row 1: Transport & Collapse
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = { viewModel.stepFrame(-1) },
                        modifier = Modifier
                            .size(30.dp)
                            .testTag("timeline_prev_frame")
                    ) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous frame", tint = colors.ink, modifier = Modifier.size(18.dp))
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (state.isPlaying) colors.lavender else colors.coral,
                        modifier = Modifier
                            .size(32.dp)
                            .clickable { viewModel.togglePlayPause() }
                            .testTag("timeline_play_pause")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                tint = colors.onAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = { viewModel.stopPlayback() },
                        modifier = Modifier
                            .size(30.dp)
                            .testTag("timeline_stop")
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = "Stop playback", tint = colors.ink, modifier = Modifier.size(17.dp))
                    }
                    IconButton(
                        onClick = { viewModel.stepFrame(1) },
                        modifier = Modifier
                            .size(30.dp)
                            .testTag("timeline_next_frame")
                    ) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next frame", tint = colors.ink, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { viewModel.toggleReversePlayback() },
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("timeline_reverse_toggle")
                    ) {
                        Icon(
                            Icons.Rounded.FastRewind,
                            contentDescription = "Reverse playback",
                            tint = if (state.reversePlayback) colors.coral else colors.inkSlate,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(
                        onClick = { viewModel.toggleLoop() },
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("timeline_loop_toggle")
                    ) {
                        Icon(
                            Icons.Rounded.Loop,
                            contentDescription = "Loop playback",
                            tint = if (state.loopPlayback) colors.mint else colors.inkSlate,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Row 2: Status + Reel/Scene + Layers + Expand/Collapse
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val displayText = if (state.connectedScenesMode) {
                        val curGlobal = state.globalPlayheadTimeMs() / 1000f
                        val totGlobal = state.totalReelDurationMs() / 1000f
                        String.format("%.1fs/%.1fs", curGlobal, totGlobal)
                    } else if (state.isPlaying || showTracksTab) {
                        val totalSec = scene.effectiveDurationMs(project.fps) / 1000f
                        val curSec = state.playheadTimeMs / 1000f
                        String.format("%.1fs/%.1fs", curSec, totalSec)
                    } else {
                        "F${selectedIdx + 1}/${orderedFrames.size}"
                    }
                    Text(
                        displayText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.ink,
                        maxLines = 1,
                        modifier = Modifier.testTag("timeline_status_label")
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (state.connectedScenesMode) colors.mintSoft else colors.well,
                            border = BorderStroke(
                                0.75.dp,
                                if (state.connectedScenesMode) colors.mint.copy(alpha = 0.55f) else colors.border
                            ),
                            modifier = Modifier
                                .clickable { viewModel.toggleConnectedScenesMode() }
                                .testTag("timeline_connected_mode_toggle")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.ViewCarousel,
                                    contentDescription = "Whole Reel connected mode",
                                    tint = if (state.connectedScenesMode) colors.mint else colors.inkSlate,
                                    modifier = Modifier.size(13.dp)
                                )
                                if (state.timelineExpanded) {
                                    Text(
                                        if (state.connectedScenesMode) "Reel" else "Scene",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (state.connectedScenesMode) colors.mint else colors.inkSlate
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { viewModel.openSheet(StudioSheet.LAYERS) },
                            modifier = Modifier
                                .size(28.dp)
                                .testTag("timeline_layers_button")
                        ) {
                            Icon(Icons.Rounded.Layers, contentDescription = "Layers", tint = colors.sky, modifier = Modifier.size(17.dp))
                        }
                        IconButton(
                            onClick = { viewModel.toggleTimelineExpanded() },
                            modifier = Modifier
                                .size(28.dp)
                                .testTag("timeline_collapse_toggle")
                        ) {
                            Icon(
                                if (state.timelineExpanded) Icons.AutoMirrored.Rounded.KeyboardArrowRight else Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "Expand or collapse timeline",
                                tint = colors.ink
                            )
                        }
                    }
                }

                if (state.timelineExpanded) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(colors.well)
                            .padding(top = 4.dp)
                    ) {
                        if (state.connectedScenesMode) {
                            ConnectedReelSequenceBar(state = state, viewModel = viewModel)
                        }
                        if (!showTracksTab) {
                            val frameRanges = remember(scene, state.selectedLayerId) {
                                TimelineEngine.calculateLayerFrameRanges(scene, state.selectedLayerId)
                            }
                            val isStaticLayer = state.selectedLayer?.effectiveIsStatic == true
                            val currentRange = if (isStaticLayer) frameRanges.firstOrNull() else frameRanges.getOrNull(selectedIdx)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TimelineActionChip(
                                    label = "Blank +",
                                    icon = Icons.Rounded.Add,
                                    containerColor = colors.coralSoft,
                                    contentColor = colors.coral,
                                    testTag = "frame_add_blank",
                                    onClick = { viewModel.addBlankFrameAfterSelected() }
                                )
                                TimelineActionChip(
                                    label = "Dup",
                                    icon = Icons.Rounded.ContentCopy,
                                    containerColor = colors.lavenderSoft,
                                    contentColor = colors.lavender,
                                    testTag = "frame_duplicate",
                                    onClick = { viewModel.duplicateSelectedFrame() }
                                )
                                if (selectedFrame != null) {
                                    val staticHold = state.selectedLayer?.holdFrames ?: 0
                                    val animatedHold = selectedFrame.exposureForLayer(state.selectedLayerId)
                                    val activeHold = if (isStaticLayer) staticHold else animatedHold
                                    val holdLabel = when {
                                        isStaticLayer && staticHold <= 0 -> "Scene"
                                        isStaticLayer -> "${staticHold}f"
                                        currentRange != null && animatedHold > 1 -> "f${currentRange.startTick}-${currentRange.endTick}"
                                        else -> "${animatedHold}f"
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isStaticLayer) colors.skySoft else colors.surfaceElevated,
                                        border = BorderStroke(
                                            0.75.dp,
                                            if (isStaticLayer) colors.sky.copy(alpha = 0.45f) else colors.border
                                        ),
                                        modifier = Modifier.testTag("timeline_layer_hold_pill")
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                "−",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = if (isStaticLayer) colors.sky else colors.ink,
                                                modifier = Modifier
                                                    .clickable {
                                                        if (isStaticLayer) {
                                                            val next = if (staticHold <= 1) 0 else staticHold - 1
                                                            viewModel.setSelectedLayerExposure(next)
                                                        } else {
                                                            viewModel.setSelectedLayerExposure((animatedHold - 1).coerceAtLeast(1))
                                                        }
                                                    }
                                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                                                    .testTag("timeline_hold_minus")
                                            )
                                            Text(
                                                holdLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isStaticLayer) colors.sky else colors.ink,
                                                modifier = Modifier
                                                    .clickable { showHoldDialog = true }
                                                    .padding(horizontal = 3.dp, vertical = 3.dp)
                                                    .testTag("timeline_hold_value")
                                            )
                                            Text(
                                                "+",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = if (isStaticLayer) colors.sky else colors.ink,
                                                modifier = Modifier
                                                    .clickable {
                                                        val next = if (isStaticLayer && staticHold <= 0) {
                                                            scene.totalExposureTicks().coerceAtLeast(1) + 1
                                                        } else {
                                                            activeHold + 1
                                                        }
                                                        viewModel.setSelectedLayerExposure(next)
                                                    }
                                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                                                    .testTag("timeline_hold_plus")
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { viewModel.reorderFrame(selectedIdx, selectedIdx - 1) },
                                        enabled = selectedIdx > 0,
                                        modifier = Modifier
                                            .size(26.dp)
                                            .testTag("frame_move_left")
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                            contentDescription = "Move frame left",
                                            tint = if (selectedIdx > 0) colors.ink else colors.inkSlate.copy(alpha = 0.3f),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.reorderFrame(selectedIdx, selectedIdx + 1) },
                                        enabled = selectedIdx < orderedFrames.lastIndex,
                                        modifier = Modifier
                                            .size(26.dp)
                                            .testTag("frame_move_right")
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = "Move frame right",
                                            tint = if (selectedIdx < orderedFrames.lastIndex) colors.ink else colors.inkSlate.copy(alpha = 0.3f),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    TimelineActionChip(
                                        label = if (selectedFrame.note.isBlank()) "Note" else "Note ✓",
                                        icon = Icons.Rounded.EditNote,
                                        containerColor = colors.butterSoft,
                                        contentColor = colors.butter,
                                        testTag = "frame_note_button",
                                        onClick = { showFrameNoteDialog = true }
                                    )
                                    TimelineActionChip(
                                        label = "Clear",
                                        icon = Icons.Rounded.DeleteOutline,
                                        containerColor = colors.surfaceElevated,
                                        contentColor = colors.coral,
                                        testTag = "frame_clear_cel",
                                        onClick = { viewModel.clearActiveLayerOrFrame() }
                                    )
                                    TimelineActionChip(
                                        label = "Del",
                                        icon = Icons.Rounded.DeleteOutline,
                                        containerColor = colors.surfaceElevated,
                                        contentColor = colors.error,
                                        testTag = "frame_delete",
                                        onClick = { viewModel.deleteSelectedFrame() }
                                    )
                                }
                            }

                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 68.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .testTag("frame_timeline_strip")
                            ) {
                                gridItemsIndexed(orderedFrames, key = { _, f -> f.id }) { idx, frame ->
                                    val visibleNumber = idx + 1
                                    val isSelected = frame.id == state.selectedFrameId
                                    FrameThumbnailCard(
                                        project = project,
                                        scene = scene,
                                        frame = frame,
                                        selectedLayerId = state.selectedLayerId,
                                        visibleNumber = visibleNumber,
                                        isSelected = isSelected,
                                        onClick = { viewModel.selectFrame(frame.id) }
                                    )
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(vertical = 6.dp)
                            ) {
                                UnifiedTracksView(
                                    project = project,
                                    scene = scene,
                                    playheadMs = state.playheadTimeMs,
                                    selectedTrackId = state.selectedMotionTrackId,
                                    onSeek = { viewModel.seekTimeMs(it) },
                                    onSelectTrack = { trackId ->
                                        viewModel.selectMotionTrack(trackId)
                                        viewModel.openSheet(StudioSheet.MOTION_ACTION)
                                    },
                                    onAddMotion = {
                                        viewModel.selectMotionTrack(null)
                                        viewModel.openSheet(StudioSheet.MOTION_ACTION)
                                    },
                                    onQuickCameraZoom = {
                                        viewModel.addCameraZoomPreset(1.18f, "Smooth 18% zoom-in")
                                        viewModel.showToast("Added camera zoom keyframe")
                                    },
                                    verticalTracks = true
                                )
                            }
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
            // Subtle iPad dock grabber indicator
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.toggleTimelineExpanded() }
                    .padding(top = 4.dp, bottom = 1.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 34.dp, height = 3.dp)
                        .background(colors.border.copy(alpha = 0.95f), CircleShape)
                )
            }

            // Compact Playback & Collapse Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = { viewModel.stepFrame(-1) },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("timeline_prev_frame")
                    ) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous frame", tint = colors.ink)
                    }

                    Surface(
                        shape = CircleShape,
                        color = if (state.isPlaying) colors.lavender else colors.coral,
                        modifier = Modifier
                            .size(36.dp)
                            .clickable { viewModel.togglePlayPause() }
                            .testTag("timeline_play_pause")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                tint = colors.onAccent
                            )
                        }
                    }

                    IconButton(
                        onClick = { viewModel.stopPlayback() },
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("timeline_stop")
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = "Stop playback", tint = colors.ink, modifier = Modifier.size(18.dp))
                    }

                    IconButton(
                        onClick = { viewModel.stepFrame(1) },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("timeline_next_frame")
                    ) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next frame", tint = colors.ink)
                    }

                    IconButton(
                        onClick = { viewModel.toggleReversePlayback() },
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("timeline_reverse_toggle")
                    ) {
                        Icon(
                            Icons.Rounded.FastRewind,
                            contentDescription = "Reverse playback",
                            tint = if (state.reversePlayback) colors.coral else colors.inkSlate,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    IconButton(
                        onClick = { viewModel.toggleLoop() },
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("timeline_loop_toggle")
                    ) {
                        Icon(
                            Icons.Rounded.Loop,
                            contentDescription = "Loop playback",
                            tint = if (state.loopPlayback) colors.mint else colors.inkSlate,
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    val displayText = if (state.connectedScenesMode) {
                        val curGlobal = state.globalPlayheadTimeMs() / 1000f
                        val totGlobal = state.totalReelDurationMs() / 1000f
                        String.format("%.1fs/%.1fs", curGlobal, totGlobal)
                    } else if (state.isPlaying || showTracksTab) {
                        val totalSec = scene.effectiveDurationMs(project.fps) / 1000f
                        val curSec = state.playheadTimeMs / 1000f
                        String.format("%.1fs/%.1fs", curSec, totalSec)
                    } else {
                        "F${selectedIdx + 1}/${orderedFrames.size}"
                    }
                    Text(
                        displayText,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink,
                        maxLines = 1,
                        modifier = Modifier
                            .padding(start = 2.dp, end = 4.dp)
                            .testTag("timeline_status_label")
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (state.connectedScenesMode) colors.mintSoft else colors.well,
                        border = BorderStroke(
                            0.75.dp,
                            if (state.connectedScenesMode) colors.mint.copy(alpha = 0.55f) else colors.border
                        ),
                        modifier = Modifier
                            .clickable { viewModel.toggleConnectedScenesMode() }
                            .testTag("timeline_connected_mode_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                Icons.Rounded.ViewCarousel,
                                contentDescription = "Whole Reel connected mode",
                                tint = if (state.connectedScenesMode) colors.mint else colors.inkSlate,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                if (state.connectedScenesMode) "Reel" else "Scene",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (state.connectedScenesMode) colors.mint else colors.inkSlate
                            )
                        }
                    }

                    IconButton(
                        onClick = { viewModel.openSheet(StudioSheet.LAYERS) },
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("timeline_layers_button")
                    ) {
                        Icon(Icons.Rounded.Layers, contentDescription = "Layers", tint = colors.sky, modifier = Modifier.size(18.dp))
                    }

                    IconButton(
                        onClick = { viewModel.toggleTimelineExpanded() },
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("timeline_collapse_toggle")
                    ) {
                        Icon(
                            if (state.timelineExpanded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                            contentDescription = "Expand or collapse timeline",
                            tint = colors.ink
                        )
                    }
                }
            }

            // Expandable Workspace
            AnimatedVisibility(visible = state.timelineExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.well)
                        .padding(top = 3.dp, bottom = 4.dp)
                ) {
                    if (state.connectedScenesMode) {
                        ConnectedReelSequenceBar(state = state, viewModel = viewModel)
                    }
                    if (!showTracksTab) {
                        val frameRanges = remember(scene, state.selectedLayerId) {
                            TimelineEngine.calculateLayerFrameRanges(scene, state.selectedLayerId)
                        }
                        val isStaticLayer = state.selectedLayer?.effectiveIsStatic == true
                        val currentRange = if (isStaticLayer) frameRanges.firstOrNull() else frameRanges.getOrNull(selectedIdx)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TimelineActionChip(
                                label = "Blank +",
                                icon = Icons.Rounded.Add,
                                containerColor = colors.coralSoft,
                                contentColor = colors.coral,
                                testTag = "frame_add_blank",
                                onClick = { viewModel.addBlankFrameAfterSelected() }
                            )
                            TimelineActionChip(
                                label = "Duplicate",
                                icon = Icons.Rounded.ContentCopy,
                                containerColor = colors.lavenderSoft,
                                contentColor = colors.lavender,
                                testTag = "frame_duplicate",
                                onClick = { viewModel.duplicateSelectedFrame() }
                            )
                            if (selectedFrame != null) {
                                val staticHold = state.selectedLayer?.holdFrames ?: 0
                                val animatedHold = selectedFrame.exposureForLayer(state.selectedLayerId)
                                val activeHold = if (isStaticLayer) staticHold else animatedHold
                                val holdLabel = when {
                                    isStaticLayer && staticHold <= 0 -> "Hold: Scene"
                                    isStaticLayer -> "Hold ${staticHold}f"
                                    currentRange != null && animatedHold > 1 -> "f${currentRange.startTick}–${currentRange.endTick} (${animatedHold}f)"
                                    currentRange != null -> "f${currentRange.startTick} (1f)"
                                    else -> "Hold ${animatedHold}f"
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isStaticLayer) colors.skySoft else colors.surfaceElevated,
                                    border = BorderStroke(
                                        0.75.dp,
                                        if (isStaticLayer) colors.sky.copy(alpha = 0.45f) else colors.border
                                    ),
                                    modifier = Modifier.testTag("timeline_layer_hold_pill")
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "−",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (isStaticLayer) colors.sky else colors.ink,
                                            modifier = Modifier
                                                .clickable {
                                                    if (isStaticLayer) {
                                                        val next = if (staticHold <= 1) 0 else staticHold - 1
                                                        viewModel.setSelectedLayerExposure(next)
                                                    } else {
                                                        viewModel.setSelectedLayerExposure((animatedHold - 1).coerceAtLeast(1))
                                                    }
                                                }
                                                .padding(horizontal = 9.dp, vertical = 4.dp)
                                                .testTag("timeline_hold_minus")
                                        )
                                        Text(
                                            holdLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isStaticLayer) colors.sky else colors.ink,
                                            modifier = Modifier
                                                .clickable { showHoldDialog = true }
                                                .padding(horizontal = 4.dp, vertical = 4.dp)
                                                .testTag("timeline_hold_value")
                                        )
                                        Text(
                                            "+",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (isStaticLayer) colors.sky else colors.ink,
                                            modifier = Modifier
                                                .clickable {
                                                    val next = if (isStaticLayer && staticHold <= 0) {
                                                        scene.totalExposureTicks().coerceAtLeast(1) + 1
                                                    } else {
                                                        activeHold + 1
                                                    }
                                                    viewModel.setSelectedLayerExposure(next)
                                                }
                                                .padding(horizontal = 9.dp, vertical = 4.dp)
                                                .testTag("timeline_hold_plus")
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = colors.surfaceElevated,
                                    border = BorderStroke(0.75.dp, colors.border)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                            contentDescription = "Move frame left",
                                            modifier = Modifier
                                                .clickable(enabled = selectedIdx > 0) {
                                                    viewModel.reorderFrame(selectedIdx, selectedIdx - 1)
                                                }
                                                .padding(5.dp)
                                                .size(16.dp)
                                                .testTag("frame_move_left"),
                                            tint = if (selectedIdx > 0) colors.ink else colors.inkSlate.copy(alpha = 0.3f)
                                        )
                                        Icon(
                                            Icons.Rounded.SwapHoriz,
                                            contentDescription = null,
                                            tint = colors.inkSlate,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Icon(
                                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = "Move frame right",
                                            modifier = Modifier
                                                .clickable(enabled = selectedIdx < orderedFrames.lastIndex) {
                                                    viewModel.reorderFrame(selectedIdx, selectedIdx + 1)
                                                }
                                                .padding(5.dp)
                                                .size(16.dp)
                                                .testTag("frame_move_right"),
                                            tint = if (selectedIdx < orderedFrames.lastIndex) colors.ink else colors.inkSlate.copy(alpha = 0.3f)
                                        )
                                    }
                                }

                                TimelineActionChip(
                                    label = if (selectedFrame.note.isBlank()) "Note" else "Note ✓",
                                    icon = Icons.Rounded.EditNote,
                                    containerColor = colors.butterSoft,
                                    contentColor = colors.butter,
                                    testTag = "frame_note_button",
                                    onClick = { showFrameNoteDialog = true }
                                )

                                TimelineActionChip(
                                    label = "Clear Cel",
                                    icon = Icons.Rounded.DeleteOutline,
                                    containerColor = colors.surfaceElevated,
                                    contentColor = colors.coral,
                                    testTag = "frame_clear_cel",
                                    onClick = { viewModel.clearActiveLayerOrFrame() }
                                )

                                TimelineActionChip(
                                    label = "Delete",
                                    icon = Icons.Rounded.DeleteOutline,
                                    containerColor = colors.surfaceElevated,
                                    contentColor = colors.error,
                                    testTag = "frame_delete",
                                    onClick = { viewModel.deleteSelectedFrame() }
                                )
                            }
                        }

                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("frame_timeline_strip")
                        ) {
                            itemsIndexed(orderedFrames, key = { _, f -> f.id }) { idx, frame ->
                                val visibleNumber = idx + 1
                                val isSelected = frame.id == state.selectedFrameId
                                FrameThumbnailCard(
                                    project = project,
                                    scene = scene,
                                    frame = frame,
                                    selectedLayerId = state.selectedLayerId,
                                    visibleNumber = visibleNumber,
                                    isSelected = isSelected,
                                    onClick = { viewModel.selectFrame(frame.id) }
                                )
                            }
                        }
                    } else {
                        UnifiedTracksView(
                            project = project,
                            scene = scene,
                            playheadMs = state.playheadTimeMs,
                            selectedTrackId = state.selectedMotionTrackId,
                            onSeek = { viewModel.seekTimeMs(it) },
                            onSelectTrack = { trackId ->
                                viewModel.selectMotionTrack(trackId)
                                viewModel.openSheet(StudioSheet.MOTION_ACTION)
                            },
                            onAddMotion = {
                                viewModel.selectMotionTrack(null)
                                viewModel.openSheet(StudioSheet.MOTION_ACTION)
                            },
                            onQuickCameraZoom = {
                                viewModel.addCameraZoomPreset(1.18f, "Smooth 18% zoom-in")
                                viewModel.showToast("Added camera zoom keyframe")
                            }
                        )
                    }
                }
            }
        }
        }
    }

    if (showHoldDialog && selectedFrame != null) {
        val selLayer = state.selectedLayer
        val isStaticLayer = selLayer?.effectiveIsStatic == true
        val initialHold = if (isStaticLayer) {
            selLayer.holdFrames.let { if (it <= 0) scene.totalExposureTicks().coerceAtLeast(1) else it }
        } else {
            selectedFrame.exposureForLayer(state.selectedLayerId)
        }
        var holdInput by remember(selLayer?.id, selectedFrame.id) { mutableStateOf(initialHold.toString()) }
        AlertDialog(
            onDismissRequest = { showHoldDialog = false },
            title = { Text("${selLayer?.name ?: "Layer"} Hold Frames") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (isStaticLayer) {
                            "Set how many frames '${selLayer.name}' holds independently (or 0 to match the whole scene)."
                        } else {
                            "Set how many frames cel ${selectedIdx + 1} holds for '${selLayer?.name ?: "Layer"}' before clearing to the next cel."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSlate
                    )
                    OutlinedTextField(
                        value = holdInput,
                        onValueChange = { txt -> holdInput = txt.filter { it.isDigit() }.take(3) },
                        label = { Text("Frames (1–300)") },
                        singleLine = true,
                        modifier = Modifier.testTag("hold_frames_input")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val parsed = holdInput.toIntOrNull()
                        if (parsed != null) {
                            viewModel.setSelectedLayerExposure(if (isStaticLayer) parsed.coerceIn(0, 300) else parsed.coerceIn(1, 300))
                        }
                        showHoldDialog = false
                    },
                    modifier = Modifier.testTag("hold_frames_apply_button")
                ) { Text("Apply") }
            },
            dismissButton = {
                Row {
                    if (isStaticLayer) {
                        TextButton(onClick = {
                            viewModel.setSelectedLayerExposure(0)
                            showHoldDialog = false
                        }) { Text("Whole Scene") }
                    }
                    TextButton(onClick = { showHoldDialog = false }) { Text("Cancel") }
                }
            }
        )
    }

    if (showFrameNoteDialog && selectedFrame != null) {
        var noteText by remember(selectedFrame.id) { mutableStateOf(selectedFrame.note) }
        AlertDialog(
            onDismissRequest = { showFrameNoteDialog = false },
            title = { Text("Frame ${selectedIdx + 1} Note") },
            text = {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Action or timing note for AI & yourself") },
                    placeholder = { Text("e.g., Faster bouncing on rebound!") },
                    minLines = 2
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setSelectedFrameNote(noteText)
                    showFrameNoteDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showFrameNoteDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun TimelineActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    containerColor: Color,
    contentColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val colors = StudioTheme.colors
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = BorderStroke(0.75.dp, colors.border),
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(14.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = contentColor)
        }
    }
}

@Composable
private fun FrameThumbnailCard(
    project: FramePilotProject,
    scene: Scene,
    frame: AnimationFrame,
    selectedLayerId: String,
    visibleNumber: Int,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val colors = StudioTheme.colors
    val textMeasurer = rememberTextMeasurer()
    val layerExposure = remember(frame, selectedLayerId) {
        if (selectedLayerId.isNotBlank()) frame.exposureForLayer(selectedLayerId) else frame.exposureFrames
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceElevated,
        border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) colors.coral else colors.border),
        shadowElevation = if (isSelected) 4.dp else 0.dp,
        modifier = Modifier
            .size(width = 60.dp, height = 64.dp)
            .clickable(onClick = onClick)
            .testTag("frame_card_$visibleNumber")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(3.dp)
                    .clip(RoundedCornerShape(9.dp))
            ) {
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
                        showPoseSkeleton = false
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(bottomEnd = 8.dp),
                color = if (isSelected) colors.coral else Color(0xCC0D1018),
                modifier = Modifier.align(Alignment.TopStart)
            ) {
                Text(
                    "$visibleNumber",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onAccent,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }

            if (layerExposure > 1) {
                Surface(
                    shape = CircleShape,
                    color = colors.lavenderSoft,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                ) {
                    Text(
                        "${layerExposure}f",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.lavender,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }

            if (frame.note.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(6.dp)
                        .background(colors.mint, CircleShape)
                )
            }
        }
    }
}

@Composable
private fun UnifiedTracksView(
    project: FramePilotProject,
    scene: Scene,
    playheadMs: Long,
    selectedTrackId: String?,
    onSeek: (Long) -> Unit,
    onSelectTrack: (String) -> Unit,
    onAddMotion: () -> Unit,
    onQuickCameraZoom: () -> Unit,
    verticalTracks: Boolean = false
) {
    val colors = StudioTheme.colors
    val totalMs = scene.effectiveDurationMs(project.fps).coerceAtLeast(500L)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "${playheadMs}ms",
                style = MaterialTheme.typography.labelSmall,
                color = colors.lavender
            )
            Slider(
                value = playheadMs.toFloat(),
                onValueChange = { onSeek(it.toLong()) },
                valueRange = 0f..totalMs.toFloat(),
                modifier = Modifier
                    .weight(1f)
                    .height(26.dp)
            )
            TimelineActionChip(
                label = "+ Motion",
                icon = Icons.Rounded.Add,
                containerColor = colors.lavenderSoft,
                contentColor = colors.lavender,
                testTag = "timeline_add_motion",
                onClick = onAddMotion
            )
        }

        if (verticalTracks) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TrackLanePill(
                    title = "Drawing Cels",
                    subtitle = "${scene.frames.size} frame(s) · ${scene.totalExposureTicks()} ticks",
                    color = colors.coralSoft,
                    accent = colors.coral,
                    selected = false,
                    fullWidth = true,
                    onClick = {}
                )

                scene.motionTracks.forEach { track ->
                    val color = when (track.actionType) {
                        MotionActionType.ORBIT, MotionActionType.FOLLOW_PATH -> colors.lavenderSoft to colors.lavender
                        MotionActionType.MORPH, MotionActionType.PARTICLES -> colors.mintSoft to colors.mint
                        else -> colors.skySoft to colors.sky
                    }
                    TrackLanePill(
                        title = track.name,
                        subtitle = "${track.actionType.label} · ${track.startTimeMs / 1000f}s–${(track.startTimeMs + track.durationMs) / 1000f}s",
                        color = color.first,
                        accent = color.second,
                        selected = track.id == selectedTrackId,
                        fullWidth = true,
                        onClick = { onSelectTrack(track.id) }
                    )
                }

                TrackLanePill(
                    title = "Camera",
                    subtitle = if (scene.cameraTrack.keyframes.isEmpty()) "Tap to add zoom" else "${scene.cameraTrack.keyframes.size} keyframe(s)",
                    color = colors.butterSoft,
                    accent = colors.butter,
                    icon = Icons.Rounded.Videocam,
                    selected = false,
                    fullWidth = true,
                    onClick = onQuickCameraZoom
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TrackLanePill(
                    title = "Drawing Cels",
                    subtitle = "${scene.frames.size} frame(s) · ${scene.totalExposureTicks()} ticks",
                    color = colors.coralSoft,
                    accent = colors.coral,
                    selected = false,
                    onClick = {}
                )

                scene.motionTracks.forEach { track ->
                    val color = when (track.actionType) {
                        MotionActionType.ORBIT, MotionActionType.FOLLOW_PATH -> colors.lavenderSoft to colors.lavender
                        MotionActionType.MORPH, MotionActionType.PARTICLES -> colors.mintSoft to colors.mint
                        else -> colors.skySoft to colors.sky
                    }
                    TrackLanePill(
                        title = track.name,
                        subtitle = "${track.actionType.label} · ${track.startTimeMs / 1000f}s–${(track.startTimeMs + track.durationMs) / 1000f}s",
                        color = color.first,
                        accent = color.second,
                        selected = track.id == selectedTrackId,
                        onClick = { onSelectTrack(track.id) }
                    )
                }

                TrackLanePill(
                    title = "Camera",
                    subtitle = if (scene.cameraTrack.keyframes.isEmpty()) "Tap to add zoom" else "${scene.cameraTrack.keyframes.size} keyframe(s)",
                    color = colors.butterSoft,
                    accent = colors.butter,
                    icon = Icons.Rounded.Videocam,
                    selected = false,
                    onClick = onQuickCameraZoom
                )
            }
        }
    }
}

@Composable
private fun TrackLanePill(
    title: String,
    subtitle: String,
    color: Color,
    accent: Color,
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    fullWidth: Boolean = false,
    onClick: () -> Unit
) {
    val colors = StudioTheme.colors
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = color,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) accent else colors.border),
        modifier = Modifier
            .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier.width(164.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            }
            Column {
                Text(title, style = MaterialTheme.typography.labelLarge, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.inkSlate, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ConnectedReelSequenceBar(
    state: StudioUiState,
    viewModel: StudioViewModel
) {
    val colors = StudioTheme.colors
    val activeScene = state.activeScene ?: return
    val orderedScenes = state.orderedScenes()
    val activeIdx = orderedScenes.indexOfFirst { it.id == activeScene.id }.coerceAtLeast(0)
    val totalGlobalMs = state.totalReelDurationMs().coerceAtLeast(500L)
    val curGlobalMs = state.globalPlayheadTimeMs().coerceIn(0L, totalGlobalMs)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.mintSoft.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .testTag("connected_reel_sequence_bar"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                "Reel",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = colors.mint
            )
            Slider(
                value = curGlobalMs.toFloat(),
                onValueChange = { viewModel.seekGlobalTimeMs(it.toLong()) },
                valueRange = 0f..totalGlobalMs.toFloat(),
                modifier = Modifier
                    .weight(1f)
                    .height(22.dp)
                    .testTag("timeline_global_reel_slider")
            )
            Text(
                "${String.format("%.1fs", curGlobalMs / 1000f)}/${String.format("%.1fs", totalGlobalMs / 1000f)}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.ink
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            orderedScenes.forEachIndexed { idx, sc ->
                val isSelected = sc.id == activeScene.id
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) colors.coralSoft else colors.surfaceElevated,
                    border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, if (isSelected) colors.coral else colors.border),
                    modifier = Modifier
                        .clickable { viewModel.selectScene(sc.id) }
                        .testTag("timeline_connected_scene_${sc.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "${idx + 1}. ${sc.name}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) colors.coral else colors.ink
                        )
                        if (isSelected && orderedScenes.size > 1) {
                            Icon(
                                Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "Move scene earlier",
                                tint = if (activeIdx > 0) colors.ink else colors.inkSlate.copy(alpha = 0.3f),
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable(enabled = activeIdx > 0) {
                                        viewModel.moveScene(sc.id, -1)
                                    }
                                    .testTag("timeline_scene_swap_left")
                            )
                            Icon(
                                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Move scene later",
                                tint = if (activeIdx < orderedScenes.lastIndex) colors.ink else colors.inkSlate.copy(alpha = 0.3f),
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable(enabled = activeIdx < orderedScenes.lastIndex) {
                                        viewModel.moveScene(sc.id, 1)
                                    }
                                    .testTag("timeline_scene_swap_right")
                            )
                        }
                    }
                }
            }

            TimelineActionChip(
                label = "+ Cut",
                icon = Icons.Rounded.Add,
                containerColor = colors.surfaceElevated,
                contentColor = colors.coral,
                testTag = "timeline_insert_cut_scene",
                onClick = { viewModel.insertBlankSceneAfter(activeScene.id) }
            )
            TimelineActionChip(
                label = "Fade",
                icon = Icons.Rounded.Flip,
                containerColor = colors.lavenderSoft,
                contentColor = colors.lavender,
                testTag = "timeline_add_fade_button",
                onClick = { viewModel.addSceneFadeEffect(fadeIn = true, fadeOut = true) }
            )
            if (orderedScenes.size > 1) {
                TimelineActionChip(
                    label = "Merge All",
                    icon = Icons.Rounded.SwapHoriz,
                    containerColor = colors.butterSoft,
                    contentColor = colors.butter,
                    testTag = "timeline_merge_all_button",
                    onClick = { viewModel.combineAllScenesIntoOne() }
                )
            }
        }
    }
}
