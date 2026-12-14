package com.example.ui.export

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.ExportResolutionPreset
import com.example.data.ImageExportFormat
import com.example.data.MediaExporter
import com.example.data.PackageExporter
import com.example.data.ProjectMediaRenderer
import com.example.domain.model.FramePilotProject
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@Composable
fun ExportPreviewScreen(
    projectId: String,
    onBack: () -> Unit,
    exportViewModel: ExportViewModel = viewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val colors = StudioTheme.colors

    val uiState by exportViewModel.uiState.collectAsStateWithLifecycle()
    var selectedFile by remember { mutableStateOf("OPENCODE-PROMPT.md") }
    var showStyleNoteField by remember { mutableStateOf(false) }

    LaunchedEffect(projectId) {
        selectedFile = "OPENCODE-PROMPT.md"
        showStyleNoteField = false
        exportViewModel.loadProject(projectId)
    }

    val saveZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val p = uiState.project ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.Default) {
                    PackageExporter.exportToZipBytes(p, uiState.exportOptions)
                }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                }
                snackbarHostState.showSnackbar("Saved FramePilot ZIP package (${bytes.size / 1024} KB)")
            }
        }
    }

    suspend fun saveRenderedImageToUri(uri: android.net.Uri, format: ImageExportFormat) {
        val proj = uiState.project ?: return
        val sceneIndex = uiState.selectedSceneIndex
        val timeMs = if (proj.isStaticGraphic) null else uiState.previewTimeMs
        val preset = uiState.resolutionPreset
        exportViewModel.setMediaExportProgress(true, 0.45f, "Rendering ${format.shortLabel}...")
        val result = runCatching {
            val bytes = withContext(Dispatchers.Default) {
                MediaExporter.exportSceneImageBytes(
                    context = context,
                    project = proj,
                    sceneIndex = sceneIndex,
                    timeMs = timeMs,
                    format = format,
                    resolutionPreset = preset
                )
            }
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error("Unable to open destination file")
            }
            bytes.size
        }
        exportViewModel.setMediaExportProgress(false)
        result.onSuccess { sizeBytes ->
            snackbarHostState.showSnackbar("Saved ${format.shortLabel} image (${(sizeBytes / 1024).coerceAtLeast(1)} KB)")
        }.onFailure { err ->
            snackbarHostState.showSnackbar("Image export failed: ${err.message ?: "Unknown error"}")
        }
    }

    val savePngLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        if (uri != null) scope.launch { saveRenderedImageToUri(uri, ImageExportFormat.PNG) }
    }

    val saveJpgLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/jpeg")
    ) { uri ->
        if (uri != null) scope.launch { saveRenderedImageToUri(uri, ImageExportFormat.JPEG) }
    }

    val saveAllSlidesZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val proj = uiState.project ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch {
                val format = uiState.imageFormat
                val preset = uiState.resolutionPreset
                exportViewModel.setMediaExportProgress(true, 0.35f, "Rendering all ${proj.scenes.size} slides...")
                val result = runCatching {
                    val bytes = withContext(Dispatchers.Default) {
                        MediaExporter.exportAllSlidesZipBytes(
                            context = context,
                            project = proj,
                            format = format,
                            resolutionPreset = preset
                        )
                    }
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: error("Unable to open destination file")
                    }
                    bytes.size
                }
                exportViewModel.setMediaExportProgress(false)
                result.onSuccess { sizeBytes ->
                    snackbarHostState.showSnackbar("Saved ${proj.scenes.size} ${format.shortLabel} slides ZIP (${(sizeBytes / 1024).coerceAtLeast(1)} KB)")
                }.onFailure { err ->
                    snackbarHostState.showSnackbar("Slides ZIP failed: ${err.message ?: "Unknown error"}")
                }
            }
        }
    }

    val saveVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri ->
        val proj = uiState.project ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch {
                val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
                val tempMp4 = File(exportsDir, "${MediaExporter.sanitizeFileStem(proj.name)}_temp.mp4")
                exportViewModel.setMediaExportProgress(true, 0.02f, "Preparing MP4 encoder...")
                val res = MediaExporter.exportVideoToFile(
                    context = context,
                    project = proj,
                    outputFile = tempMp4,
                    resolutionPreset = uiState.resolutionPreset,
                    staticSlideDurationMs = uiState.staticSlideSeconds * 1000L,
                    onProgress = { progress, status ->
                        exportViewModel.setMediaExportProgress(true, progress, status)
                    }
                )
                if (res.isSuccess) {
                    val copyResult = runCatching {
                        withContext(Dispatchers.IO) {
                            context.contentResolver.openOutputStream(uri)?.use { out ->
                                tempMp4.inputStream().use { inp -> inp.copyTo(out) }
                            } ?: error("Unable to write to chosen video URI")
                        }
                        tempMp4.length()
                    }
                    runCatching { tempMp4.delete() }
                    exportViewModel.setMediaExportProgress(false)
                    copyResult.onSuccess { bytes ->
                        snackbarHostState.showSnackbar("Saved MP4 video (${(bytes / 1024).coerceAtLeast(1)} KB)")
                    }.onFailure { err ->
                        snackbarHostState.showSnackbar("Failed saving MP4: ${err.message ?: "Unknown error"}")
                    }
                } else {
                    runCatching { tempMp4.delete() }
                    exportViewModel.setMediaExportProgress(false)
                    snackbarHostState.showSnackbar(
                        "Video export failed: ${res.exceptionOrNull()?.message ?: "Encoder unavailable"}"
                    )
                }
            }
        }
    }

    Scaffold(
        containerColor = colors.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        val pkg = uiState.exportedPackage
        val proj = uiState.project
        val warningCount = uiState.warningCount
        val err = uiState.loadError
        if (err != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Unable to prepare export: $err",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.error,
                        modifier = Modifier.testTag("export_error_text")
                    )
                    OutlinedButton(onClick = onBack) { Text("Back", color = colors.ink) }
                }
            }
            return@Scaffold
        }
        if (pkg == null || proj == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = colors.coral)
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
        ) {
            // Top bar + Inline Mode Switcher
            Surface(
                color = colors.surface,
                border = BorderStroke(0.5.dp, colors.border)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("export_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = colors.ink)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (uiState.activeTab == ExportTab.MEDIA_EXPORT) {
                                "Image & Video Export"
                            } else {
                                "OpenCode Package Export"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (uiState.activeTab == ExportTab.MEDIA_EXPORT) {
                                "${proj.canvasWidth}×${proj.canvasHeight}px · PNG, JPG & MP4"
                            } else if (proj.isStaticGraphic) {
                                "${pkg.files.size} files · Static Deck (${proj.scenes.size} slide(s))"
                            } else {
                                "${pkg.files.size} structured files · Text-only AI ready"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSlate,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Compact segmented mode toggle
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surfaceElevated,
                        border = BorderStroke(1.dp, colors.border)
                    ) {
                        Row(
                            modifier = Modifier.padding(2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ExportTabPill(
                                label = "AI",
                                icon = Icons.Rounded.Code,
                                selected = uiState.activeTab == ExportTab.OPENCODE_SPEC,
                                onClick = { exportViewModel.setActiveTab(ExportTab.OPENCODE_SPEC) },
                                modifier = Modifier.testTag("export_mode_opencode_tab")
                            )
                            ExportTabPill(
                                label = "Media",
                                icon = Icons.Rounded.Image,
                                selected = uiState.activeTab == ExportTab.MEDIA_EXPORT,
                                onClick = { exportViewModel.setActiveTab(ExportTab.MEDIA_EXPORT) },
                                modifier = Modifier.testTag("export_mode_media_tab")
                            )
                        }
                    }
                }
            }

            val options = uiState.exportOptions

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val isLandscapeSplit = maxWidth >= 640.dp && maxWidth > maxHeight

                if (uiState.activeTab == ExportTab.MEDIA_EXPORT) {
                    MediaExportPane(
                        project = proj,
                        uiState = uiState,
                        isLandscapeSplit = isLandscapeSplit,
                        onSelectScene = { exportViewModel.setSelectedSceneIndex(it) },
                        onScrubTime = { exportViewModel.setPreviewTimeMs(it) },
                        onSelectFormat = { exportViewModel.setImageFormat(it) },
                        onSelectResolution = { exportViewModel.setResolutionPreset(it) },
                        onSelectSlideSeconds = { exportViewModel.setStaticSlideSeconds(it) },
                        onSaveImage = {
                            val stem = MediaExporter.sanitizeFileStem(proj.name)
                            val sceneTag = if (proj.scenes.size > 1) "_${uiState.selectedSceneIndex + 1}" else ""
                            val fmt = uiState.imageFormat
                            val filename = "${stem}${sceneTag}.${fmt.ext}"
                            if (fmt == ImageExportFormat.PNG) {
                                savePngLauncher.launch(filename)
                            } else {
                                saveJpgLauncher.launch(filename)
                            }
                        },
                        onShareImage = {
                            scope.launch {
                                val fmt = uiState.imageFormat
                                val stem = MediaExporter.sanitizeFileStem(proj.name)
                                val sceneTag = if (proj.scenes.size > 1) "_${uiState.selectedSceneIndex + 1}" else ""
                                exportViewModel.setMediaExportProgress(true, 0.45f, "Preparing ${fmt.shortLabel}...")
                                val res = runCatching {
                                    val bytes = withContext(Dispatchers.Default) {
                                        MediaExporter.exportSceneImageBytes(
                                            context = context,
                                            project = proj,
                                            sceneIndex = uiState.selectedSceneIndex,
                                            timeMs = if (proj.isStaticGraphic) null else uiState.previewTimeMs,
                                            format = fmt,
                                            resolutionPreset = uiState.resolutionPreset
                                        )
                                    }
                                    val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
                                    val outFile = File(exportsDir, "${stem}${sceneTag}.${fmt.ext}")
                                    withContext(Dispatchers.IO) { outFile.writeBytes(bytes) }
                                    outFile
                                }
                                exportViewModel.setMediaExportProgress(false)
                                res.onSuccess { outFile ->
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = fmt.mimeType
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share ${fmt.shortLabel} Image"))
                                }.onFailure { err ->
                                    snackbarHostState.showSnackbar("Share failed: ${err.message ?: "Unknown error"}")
                                }
                            }
                        },
                        onSaveAllSlidesZip = {
                            val stem = MediaExporter.sanitizeFileStem(proj.name)
                            saveAllSlidesZipLauncher.launch("${stem}_images.zip")
                        },
                        onSaveVideo = {
                            val stem = MediaExporter.sanitizeFileStem(proj.name)
                            saveVideoLauncher.launch("${stem}.mp4")
                        },
                        onShareVideo = {
                            scope.launch {
                                val stem = MediaExporter.sanitizeFileStem(proj.name)
                                val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
                                val outFile = File(exportsDir, "${stem}.mp4")
                                exportViewModel.setMediaExportProgress(true, 0.02f, "Preparing MP4 encoder...")
                                val res = MediaExporter.exportVideoToFile(
                                    context = context,
                                    project = proj,
                                    outputFile = outFile,
                                    resolutionPreset = uiState.resolutionPreset,
                                    staticSlideDurationMs = uiState.staticSlideSeconds * 1000L,
                                    onProgress = { progress, status ->
                                        exportViewModel.setMediaExportProgress(true, progress, status)
                                    }
                                )
                                exportViewModel.setMediaExportProgress(false)
                                res.onSuccess { mp4File ->
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", mp4File)
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "video/mp4"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share MP4 Video"))
                                }.onFailure { err ->
                                    snackbarHostState.showSnackbar(
                                        "Video export failed: ${err.message ?: "Encoder unavailable"}"
                                    )
                                }
                            }
                        }
                    )
                } else {
                    @Composable
                    fun ReadinessAndOptionsBlock(horizontalPad: androidx.compose.ui.unit.Dp) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (warningCount == 0) colors.mintSoft else colors.butterSoft,
                            border = BorderStroke(
                                1.dp,
                                if (warningCount == 0) colors.mint.copy(alpha = 0.4f) else colors.butter.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizontalPad, vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    if (warningCount == 0) Icons.Rounded.CheckCircleOutline else Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = if (warningCount == 0) colors.mint else colors.butter,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    if (warningCount == 0)
                                        "All layers and backgrounds have clear descriptions for OpenCode."
                                    else
                                        "$warningCount unlabelled notice(s) documented honestly in missing-info-warnings.md.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.ink
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (options.sketchAsDirectionOnly) colors.lavenderSoft else colors.surfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (options.sketchAsDirectionOnly) colors.lavender.copy(alpha = 0.45f) else colors.border
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizontalPad, vertical = 4.dp)
                                .testTag("export_direction_only_card")
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = if (options.sketchAsDirectionOnly) colors.lavender else colors.inkSlate,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Sketch = Direction Only",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.ink
                                        )
                                        Text(
                                            if (options.sketchAsDirectionOnly) {
                                                if (proj.isStaticGraphic) {
                                                    "Tells OpenCode to render a polished static graphic from your layout sketch & skill.md (not a video)."
                                                } else {
                                                    "Tells OpenCode not to copy rough/stickman art — follow your skill.md or target style instead."
                                                }
                                            } else {
                                                "Literal mode: OpenCode reproduces your drawn sketch style closely."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.inkSlate
                                        )
                                        if (options.sketchAsDirectionOnly) {
                                            Text(
                                                text = when {
                                                    showStyleNoteField -> "Hide skill.md / target style note"
                                                    options.externalStyleGuideNote.isNotBlank() ->
                                                        "Style: ${options.externalStyleGuideNote} (tap to edit)"
                                                    else -> "+ Specify skill.md / target style (optional)"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.lavender,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .padding(top = 3.dp)
                                                    .clickable { showStyleNoteField = !showStyleNoteField }
                                                    .testTag("export_style_note_toggle")
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Switch(
                                        checked = options.sketchAsDirectionOnly,
                                        onCheckedChange = { exportViewModel.setSketchAsDirectionOnly(it) },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = colors.lavender
                                        ),
                                        modifier = Modifier.testTag("export_direction_only_switch")
                                    )
                                }

                                AnimatedVisibility(visible = options.sketchAsDirectionOnly && showStyleNoteField) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            val presets = if (proj.isStaticGraphic) {
                                                listOf(
                                                    "Follow my skill.md",
                                                    "Modern Editorial Poster",
                                                    "Responsive Email Layout"
                                                )
                                            } else {
                                                listOf(
                                                    "Follow my skill.md",
                                                    "Polished 2D Vector",
                                                    "Clean Anime / Cel"
                                                )
                                            }
                                            presets.forEach { preset ->
                                                SuggestionChip(
                                                    onClick = { exportViewModel.setExternalStyleGuideNote(preset) },
                                                    label = { Text(preset, style = MaterialTheme.typography.labelSmall) }
                                                )
                                            }
                                        }
                                        OutlinedTextField(
                                            value = options.externalStyleGuideNote,
                                            onValueChange = { exportViewModel.setExternalStyleGuideNote(it) },
                                            label = { Text("Target style or skill.md instruction") },
                                            placeholder = { Text("e.g. Follow skill.md (no stickman style)") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("export_style_note_input")
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(4.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizontalPad),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    val content = pkg.files[selectedFile] ?: pkg.files["OPENCODE-PROMPT.md"].orEmpty()
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText(selectedFile, content))
                                    scope.launch { snackbarHostState.showSnackbar("Copied $selectedFile") }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("copy_export_file_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.lavender,
                                    contentColor = Color.White
                                )
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Copy File", fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }

                            OutlinedButton(
                                onClick = { saveZipLauncher.launch("${pkg.rootFolderName}.zip") },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("save_zip_button"),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, colors.border)
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.coral)
                                Spacer(Modifier.width(5.dp))
                                Text("Save ZIP", color = colors.ink, maxLines = 1)
                            }

                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val bytes = withContext(Dispatchers.Default) {
                                            PackageExporter.exportToZipBytes(proj, uiState.exportOptions)
                                        }
                                        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
                                        val zipFile = File(exportsDir, "${pkg.rootFolderName}.zip")
                                        withContext(Dispatchers.IO) { zipFile.writeBytes(bytes) }
                                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", zipFile)
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/zip"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(shareIntent, "Share FramePilot Package"))
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, colors.border),
                                modifier = Modifier.testTag("share_zip_button")
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share ZIP", tint = colors.ink, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    @Composable
                    fun DocumentPreviewPane(modifier: Modifier = Modifier) {
                        Column(modifier = modifier) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 14.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                pkg.files.keys.forEach { path ->
                                    FilterChip(
                                        selected = selectedFile == path,
                                        onClick = { selectedFile = path },
                                        label = { Text(path.substringAfterLast('/')) },
                                        modifier = Modifier.testTag("export_tab_${path.replace('/', '_')}")
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = colors.surfaceElevated,
                                border = BorderStroke(1.dp, colors.border),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(14.dp)
                                ) {
                                    Text(
                                        selectedFile,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.coral
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        pkg.files[selectedFile].orEmpty(),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.ink,
                                        modifier = Modifier.testTag("export_file_content_text")
                                    )
                                }
                            }
                        }
                    }

                    if (isLandscapeSplit) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(0.42f)
                                    .widthIn(min = 270.dp, max = 380.dp)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                                    .padding(vertical = 4.dp)
                            ) {
                                ReadinessAndOptionsBlock(horizontalPad = 6.dp)
                            }
                            DocumentPreviewPane(
                                modifier = Modifier
                                    .weight(0.58f)
                                    .fillMaxHeight()
                            )
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Spacer(Modifier.height(4.dp))
                            ReadinessAndOptionsBlock(horizontalPad = 14.dp)
                            Spacer(Modifier.height(6.dp))
                            DocumentPreviewPane(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportTabPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = StudioTheme.colors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) colors.lavenderSoft else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, colors.lavender) else null,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) colors.lavender else colors.inkSlate,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) colors.lavender else colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MediaExportPane(
    project: FramePilotProject,
    uiState: ExportUiState,
    isLandscapeSplit: Boolean,
    onSelectScene: (Int) -> Unit,
    onScrubTime: (Long) -> Unit,
    onSelectFormat: (ImageExportFormat) -> Unit,
    onSelectResolution: (ExportResolutionPreset) -> Unit,
    onSelectSlideSeconds: (Int) -> Unit,
    onSaveImage: () -> Unit,
    onShareImage: () -> Unit,
    onSaveAllSlidesZip: () -> Unit,
    onSaveVideo: () -> Unit,
    onShareVideo: () -> Unit
) {
    val context = LocalContext.current
    val colors = StudioTheme.colors
    val orderedScenes = remember(project.scenes) { project.scenes.sortedBy { it.orderIndex } }
    val safeSceneIdx = uiState.selectedSceneIndex.coerceIn(0, (orderedScenes.size - 1).coerceAtLeast(0))
    val activeScene = orderedScenes.getOrNull(safeSceneIdx)
    val sceneDurationMs = activeScene?.effectiveDurationMs(project.fps) ?: 4000L

    val previewBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = project,
        key2 = safeSceneIdx,
        key3 = if (project.isStaticGraphic) -1L else uiState.previewTimeMs
    ) {
        val sc = activeScene ?: return@produceState
        val bmp = withContext(Dispatchers.Default) {
            ProjectMediaRenderer.renderSceneToBitmap(
                context = context,
                project = project,
                scene = sc,
                timeMs = if (project.isStaticGraphic) null else uiState.previewTimeMs,
                maxLongEdgePx = 720,
                alignForVideo = false
            )
        }
        value = bmp.asImageBitmap()
    }

    val (outW, outH) = remember(project.canvasWidth, project.canvasHeight, uiState.resolutionPreset) {
        ProjectMediaRenderer.computeOutputDimensions(
            docWidth = project.canvasWidth,
            docHeight = project.canvasHeight,
            maxLongEdgePx = uiState.resolutionPreset.maxLongEdgePx,
            alignForVideo = false
        )
    }
    val totalVideoMs = remember(project, uiState.staticSlideSeconds) {
        MediaExporter.computeVideoDurationMs(project, uiState.staticSlideSeconds * 1000L)
    }

    @Composable
    fun PreviewCard(modifier: Modifier = Modifier) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.surfaceElevated,
            border = BorderStroke(1.dp, colors.border),
            modifier = modifier
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = activeScene?.name ?: "Preview",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${outW}×${outH}px",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkSlate
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f, fill = true)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.canvasDeskBottom),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = previewBitmap
                    if (bmp != null) {
                        val ratio = (project.canvasWidth.toFloat() / project.canvasHeight.toFloat()).coerceIn(0.25f, 4f)
                        Image(
                            bitmap = bmp,
                            contentDescription = "Rendered export preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .padding(8.dp)
                                .aspectRatio(ratio)
                                .clip(RoundedCornerShape(6.dp))
                                .testTag("export_media_preview_image")
                        )
                    } else {
                        CircularProgressIndicator(
                            color = colors.lavender,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                if (orderedScenes.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        orderedScenes.forEachIndexed { idx, sc ->
                            val prefix = if (project.isStaticGraphic) "Slide" else "Scene"
                            FilterChip(
                                selected = idx == safeSceneIdx,
                                onClick = { onSelectScene(idx) },
                                label = { Text("$prefix ${idx + 1}", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("export_scene_chip_$idx")
                            )
                        }
                    }
                }

                if (!project.isStaticGraphic && sceneDurationMs > 0L) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.1fs", uiState.previewTimeMs / 1000f),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkSlate
                        )
                        Slider(
                            value = uiState.previewTimeMs.coerceIn(0L, sceneDurationMs).toFloat(),
                            onValueChange = { onScrubTime(it.toLong()) },
                            valueRange = 0f..sceneDurationMs.toFloat().coerceAtLeast(100f),
                            colors = SliderDefaults.colors(
                                thumbColor = colors.lavender,
                                activeTrackColor = colors.lavender
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_media_time_slider")
                        )
                        Text(
                            text = String.format(Locale.US, "%.1fs", sceneDurationMs / 1000f),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkSlate
                        )
                    }
                }
            }
        }
    }

    @Composable
    fun ControlsColumn(modifier: Modifier = Modifier) {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (uiState.isExportingMedia) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.lavenderSoft,
                    border = BorderStroke(1.dp, colors.lavender.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_media_progress_card")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            uiState.mediaExportStatus.ifBlank { "Exporting..." },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.ink
                        )
                        LinearProgressIndicator(
                            progress = { uiState.mediaExportProgress },
                            color = colors.lavender,
                            trackColor = colors.surface,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Image Export Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceElevated,
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = null, tint = colors.coral, modifier = Modifier.size(18.dp))
                        Text(
                            "Export Image",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.ink
                        )
                    }

                    // Format chips
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Format", style = MaterialTheme.typography.labelSmall, color = colors.inkSlate)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ImageExportFormat.entries.forEach { fmt ->
                                FilterChip(
                                    selected = uiState.imageFormat == fmt,
                                    onClick = { onSelectFormat(fmt) },
                                    enabled = !uiState.isExportingMedia,
                                    label = { Text(fmt.label, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("export_format_${fmt.ext}")
                                )
                            }
                        }
                    }

                    // Resolution chips
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Resolution (${outW}×${outH}px)", style = MaterialTheme.typography.labelSmall, color = colors.inkSlate)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ExportResolutionPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = uiState.resolutionPreset == preset,
                                    onClick = { onSelectResolution(preset) },
                                    enabled = !uiState.isExportingMedia,
                                    label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("export_scale_${preset.name}")
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onSaveImage,
                            enabled = !uiState.isExportingMedia,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.coral,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_save_image_button")
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save ${uiState.imageFormat.shortLabel}", fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = onShareImage,
                            enabled = !uiState.isExportingMedia,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, colors.border),
                            modifier = Modifier.testTag("export_share_image_button")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share image", tint = colors.ink, modifier = Modifier.size(16.dp))
                        }
                    }

                    if (orderedScenes.size > 1) {
                        OutlinedButton(
                            onClick = onSaveAllSlidesZip,
                            enabled = !uiState.isExportingMedia,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, colors.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("export_save_all_slides_button")
                        ) {
                            Icon(Icons.Rounded.FolderZip, contentDescription = null, tint = colors.lavender, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Save All ${orderedScenes.size} ${if (project.isStaticGraphic) "Slides" else "Scenes"} (${uiState.imageFormat.shortLabel} ZIP)",
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Video (MP4) Export Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceElevated,
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Movie, contentDescription = null, tint = colors.lavender, modifier = Modifier.size(18.dp))
                            Text(
                                "Export Video (MP4)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.ink
                            )
                        }
                        Text(
                            text = String.format(
                                Locale.US,
                                "%.1fs · %s",
                                totalVideoMs / 1000f,
                                if (project.isStaticGraphic) "Slideshow" else "${project.fps.coerceIn(12, 30)} fps"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkSlate
                        )
                    }

                    if (project.isStaticGraphic) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Duration per slide", style = MaterialTheme.typography.labelSmall, color = colors.inkSlate)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(2, 3, 5).forEach { sec ->
                                    FilterChip(
                                        selected = uiState.staticSlideSeconds == sec,
                                        onClick = { onSelectSlideSeconds(sec) },
                                        enabled = !uiState.isExportingMedia,
                                        label = { Text("${sec}s", style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.testTag("export_slide_duration_${sec}s")
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            "Renders all ${orderedScenes.size} scene(s), layer cels, motion paths, morphs, particles, and camera moves into an H.264 MP4.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSlate
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onSaveVideo,
                            enabled = !uiState.isExportingMedia,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.lavender,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_save_video_button")
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save MP4 Video", fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = onShareVideo,
                            enabled = !uiState.isExportingMedia,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, colors.border),
                            modifier = Modifier.testTag("export_share_video_button")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share MP4 video", tint = colors.ink, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }

    if (isLandscapeSplit) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ControlsColumn(
                modifier = Modifier
                    .weight(0.48f)
                    .widthIn(min = 280.dp, max = 440.dp)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
            )
            PreviewCard(
                modifier = Modifier
                    .weight(0.52f)
                    .fillMaxHeight()
            )
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PreviewCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
            )
            ControlsColumn(modifier = Modifier.fillMaxWidth())
        }
    }
}
