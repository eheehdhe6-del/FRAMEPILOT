package com.example.ui.export

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.PackageExporter
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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
            // Top bar
            Surface(
                color = colors.surface,
                border = BorderStroke(0.5.dp, colors.border)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("export_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = colors.ink)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("OpenCode Package Export", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                        Text(
                            if (proj.isStaticGraphic) {
                                "${pkg.files.size} files · Static Deck (${proj.scenes.size} slide(s) · ${proj.canvasWidth}×${proj.canvasHeight}px)"
                            } else {
                                "${pkg.files.size} structured files · Text-only AI ready"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSlate
                        )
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
