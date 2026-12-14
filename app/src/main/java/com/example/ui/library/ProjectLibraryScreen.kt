package com.example.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ProjectSummary
import com.example.data.ThemePreferenceStore
import com.example.domain.model.ProjectType
import com.example.ui.components.rememberSceneBackdropBitmap
import com.example.ui.components.renderProjectThumbnail
import com.example.ui.theme.StudioTheme

@Composable
fun ProjectLibraryScreen(
    viewModel: LibraryViewModel,
    onOpenProject: (String) -> Unit,
    onOpenExport: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isDark by ThemePreferenceStore.isDarkMode.collectAsStateWithLifecycle()
    val colors = StudioTheme.colors
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showNewProjectSheet by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var deleteTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var showOverflowMenu by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()?.let { bytes ->
                viewModel.importPackageBytes(bytes) { importedId ->
                    onOpenProject(importedId)
                }
            }
        }
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    val navInsets = WindowInsets.navigationBars.asPaddingValues()
    val layoutDirection = LocalLayoutDirection.current

    Scaffold(
        containerColor = colors.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                snackbarHostState,
                modifier = Modifier.navigationBarsPadding()
            )
        }
    ) { _ ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isLandscapeCompact = maxWidth > maxHeight && maxHeight < 580.dp
            val isWideLayout = maxWidth >= 680.dp

            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // Edge-to-Edge Studio Hero Header with subtle atmospheric studio glow
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = if (colors.isDark) {
                                    listOf(
                                        colors.lavender.copy(alpha = 0.16f),
                                        colors.coral.copy(alpha = 0.08f),
                                        colors.background
                                    )
                                } else {
                                    listOf(colors.coralSoft.copy(alpha = 0.65f), colors.background)
                                }
                            )
                        )
                        .statusBarsPadding()
                        .displayCutoutPadding()
                        .padding(
                            horizontal = if (isLandscapeCompact) 16.dp else 20.dp,
                            vertical = if (isLandscapeCompact) 8.dp else 14.dp
                        )
                ) {
                    if (isLandscapeCompact) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(colors.coral, colors.lavender)
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.MovieCreation,
                                    contentDescription = null,
                                    tint = colors.onAccent,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "FramePilot",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = colors.ink,
                                    maxLines = 1
                                )
                                Text(
                                    "Animations, static graphics & AI briefs",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.inkSlate,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Button(
                                onClick = { showNewProjectSheet = true },
                                modifier = Modifier
                                    .height(42.dp)
                                    .testTag("new_project_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.coral,
                                    contentColor = colors.onAccent
                                )
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("New Project", fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }

                            OutlinedButton(
                                onClick = {
                                    importLauncher.launch(arrayOf("application/zip", "application/json", "*/*"))
                                },
                                modifier = Modifier
                                    .height(42.dp)
                                    .testTag("import_package_button"),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, colors.border),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = colors.surfaceElevated.copy(alpha = 0.72f),
                                    contentColor = colors.ink
                                )
                            ) {
                                Icon(Icons.Rounded.FileOpen, contentDescription = null, tint = colors.lavender, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Import", color = colors.ink, fontWeight = FontWeight.Medium, maxLines = 1)
                            }

                            Surface(
                                shape = CircleShape,
                                color = colors.surfaceElevated,
                                border = BorderStroke(1.dp, colors.border),
                                modifier = Modifier
                                    .size(38.dp)
                                    .clickable { ThemePreferenceStore.toggleDarkMode(context) }
                                    .testTag("theme_toggle_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                        contentDescription = if (isDark) "Switch to light mode" else "Switch to dark mode",
                                        tint = if (isDark) colors.butter else colors.lavender,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Box {
                                Surface(
                                    shape = CircleShape,
                                    color = colors.surfaceElevated,
                                    border = BorderStroke(1.dp, colors.border),
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    IconButton(
                                        onClick = { showOverflowMenu = true },
                                        modifier = Modifier.testTag("library_more_button")
                                    ) {
                                        Icon(
                                            Icons.Rounded.MoreVert,
                                            contentDescription = "More library actions",
                                            tint = colors.ink,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = showOverflowMenu,
                                    onDismissRequest = { showOverflowMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Load Stickman & Butterfly Sample") },
                                        leadingIcon = { Icon(Icons.Rounded.MovieCreation, contentDescription = null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            viewModel.loadSampleButterflyReel(onOpenProject)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (isDark) "Switch to Light Mode" else "Switch to Dark Mode") },
                                        leadingIcon = {
                                            Icon(
                                                if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                                contentDescription = null
                                            )
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            ThemePreferenceStore.toggleDarkMode(context)
                                        }
                                    )
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(RoundedCornerShape(15.dp))
                                            .background(
                                                Brush.linearGradient(
                                                    colors = listOf(colors.coral, colors.lavender)
                                                )
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Rounded.MovieCreation,
                                            contentDescription = null,
                                            tint = colors.onAccent,
                                            modifier = Modifier.size(25.dp)
                                        )
                                    }
                                    Column {
                                        Text(
                                            "FramePilot",
                                            style = MaterialTheme.typography.displaySmall,
                                            color = colors.ink
                                        )
                                        Text(
                                            "Animations, static graphics & AI layout briefs",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.inkSlate,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    // Dark / Light Studio Mode Toggle
                                    Surface(
                                        shape = CircleShape,
                                        color = colors.surfaceElevated,
                                        border = BorderStroke(1.dp, colors.border),
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clickable { ThemePreferenceStore.toggleDarkMode(context) }
                                            .testTag("theme_toggle_button")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                                contentDescription = if (isDark) "Switch to light mode" else "Switch to dark mode",
                                                tint = if (isDark) colors.butter else colors.lavender,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }

                                    Box {
                                        Surface(
                                            shape = CircleShape,
                                            color = colors.surfaceElevated,
                                            border = BorderStroke(1.dp, colors.border),
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            IconButton(
                                                onClick = { showOverflowMenu = true },
                                                modifier = Modifier.testTag("library_more_button")
                                            ) {
                                                Icon(
                                                    Icons.Rounded.MoreVert,
                                                    contentDescription = "More library actions",
                                                    tint = colors.ink,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                        }
                                        DropdownMenu(
                                            expanded = showOverflowMenu,
                                            onDismissRequest = { showOverflowMenu = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Load Stickman & Butterfly Sample") },
                                                leadingIcon = { Icon(Icons.Rounded.MovieCreation, contentDescription = null) },
                                                onClick = {
                                                    showOverflowMenu = false
                                                    viewModel.loadSampleButterflyReel(onOpenProject)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(if (isDark) "Switch to Light Mode" else "Switch to Dark Mode") },
                                                leadingIcon = {
                                                    Icon(
                                                        if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                                        contentDescription = null
                                                    )
                                                },
                                                onClick = {
                                                    showOverflowMenu = false
                                                    ThemePreferenceStore.toggleDarkMode(context)
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { showNewProjectSheet = true },
                                    modifier = Modifier
                                        .weight(1.35f)
                                        .height(48.dp)
                                        .testTag("new_project_button"),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.coral,
                                        contentColor = colors.onAccent
                                    )
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("New Project", fontWeight = FontWeight.SemiBold)
                                }

                                OutlinedButton(
                                    onClick = {
                                        importLauncher.launch(arrayOf("application/zip", "application/json", "*/*"))
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("import_package_button"),
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, colors.border),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = colors.surfaceElevated.copy(alpha = 0.72f),
                                        contentColor = colors.ink
                                    )
                                ) {
                                    Icon(Icons.Rounded.FileOpen, contentDescription = null, tint = colors.lavender)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Import", color = colors.ink, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                }

                // Recent Projects Section
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .displayCutoutPadding()
                        .padding(horizontal = 20.dp, vertical = if (isLandscapeCompact) 2.dp else 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Your Studio Projects",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.ink
                    )
                    Surface(
                        shape = CircleShape,
                        color = colors.surfaceElevated,
                        border = BorderStroke(0.75.dp, colors.border)
                    ) {
                        Text(
                            "${state.projects.size} project(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkSlate,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                if (state.projects.isEmpty() && !state.isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                "Your studio desk is clear",
                                style = MaterialTheme.typography.headlineSmall,
                                color = colors.ink
                            )
                            Text(
                                "Tap New Project to start sketching, or reload the sample reel from the top menu.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.inkSlate
                            )
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = if (isWideLayout) 240.dp else 272.dp),
                        contentPadding = PaddingValues(
                            start = 16.dp + navInsets.calculateStartPadding(layoutDirection),
                            end = 16.dp + navInsets.calculateEndPadding(layoutDirection),
                            top = 6.dp,
                            bottom = 24.dp + navInsets.calculateBottomPadding()
                        ),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .displayCutoutPadding()
                            .testTag("library_projects_grid")
                    ) {
                        items(state.projects, key = { it.id }) { summary ->
                            ProjectCard(
                                summary = summary,
                                thumbHeightDp = if (isLandscapeCompact) 138 else 178,
                                onOpen = { onOpenProject(summary.id) },
                                onDuplicate = { viewModel.duplicateProject(summary.id) },
                                onRename = { renameTarget = summary },
                                onExport = { onOpenExport(summary.id) },
                                onDelete = { deleteTarget = summary }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNewProjectSheet) {
        NewProjectSheet(
            onDismiss = { showNewProjectSheet = false },
            onCreate = { name, type, preset, w, h, fps, tutorial, brief, imgUri, vidUri ->
                showNewProjectSheet = false
                viewModel.createProject(name, type, preset, w, h, fps, tutorial, brief, imgUri, vidUri, onOpenProject)
            }
        )
    }

    renameTarget?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Project") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text("Project name") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameProject(target.id, text)
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete '${target.name}'?") },
            text = { Text("This removes the project and its scenes from local storage.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteProject(target.id)
                    deleteTarget = null
                }) { Text("Delete", color = colors.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ProjectCard(
    summary: ProjectSummary,
    thumbHeightDp: Int = 178,
    onOpen: () -> Unit,
    onDuplicate: () -> Unit,
    onRename: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = StudioTheme.colors
    val textMeasurer = rememberTextMeasurer()
    var menuExpanded by remember { mutableStateOf(false) }

    val firstScene = summary.previewProject.scenes.sortedBy { it.orderIndex }.firstOrNull()
    val bgBitmap = firstScene?.background?.let { rememberSceneBackdropBitmap(it, playheadTimeMs = 0L, maxDim = 768) }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surfaceElevated,
        border = BorderStroke(1.dp, colors.border),
        shadowElevation = if (colors.isDark) 6.dp else 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .testTag("project_card_${summary.id}")
    ) {
        Column {
            // Live Artwork Gallery Thumbnail Stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(thumbHeightDp.dp)
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(colors.well)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    renderProjectThumbnail(summary.previewProject, textMeasurer, backgroundImage = bgBitmap)
                }

                // Aspect Ratio Frosted Pill
                Surface(
                    shape = CircleShape,
                    color = Color(0xCC0D1018),
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.16f)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                ) {
                    Text(
                        summary.aspectRatioLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }

                // Type / FPS + Frames Frosted Pill
                Surface(
                    shape = CircleShape,
                    color = colors.surfaceGlass,
                    border = BorderStroke(0.75.dp, colors.border),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                ) {
                    Text(
                        if (summary.projectType == ProjectType.STATIC_GRAPHIC) {
                            "Static · ${summary.sceneCount} slide(s) · ${summary.canvasWidth}×${summary.canvasHeight}"
                        } else {
                            "${summary.fps} FPS · ${summary.totalFrames} cel(s)"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (summary.projectType == ProjectType.STATIC_GRAPHIC) colors.lavender else colors.ink,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        summary.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val sec = summary.totalDurationMs / 1000f
                    Text(
                        if (summary.projectType == ProjectType.STATIC_GRAPHIC) {
                            "Static Deck · ${summary.sceneCount} slide(s)"
                        } else {
                            "${summary.sceneCount} scene(s) · ${String.format("%.1fs", sec)}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSlate
                    )
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = "Project options",
                            tint = colors.inkSlate
                        )
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("Export OpenCode Package") },
                            leadingIcon = { Icon(Icons.Rounded.IosShare, contentDescription = null, tint = colors.sky) },
                            onClick = { menuExpanded = false; onExport() }
                        )
                        DropdownMenuItem(
                            text = { Text("Duplicate") },
                            leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = colors.mint) },
                            onClick = { menuExpanded = false; onDuplicate() }
                        )
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                            onClick = { menuExpanded = false; onRename() }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = colors.error) },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = colors.error) },
                            onClick = { menuExpanded = false; onDelete() }
                        )
                    }
                }
            }
        }
    }
}
