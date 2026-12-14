package com.example.ui.library

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.PackageImporter
import com.example.data.ProjectStore
import com.example.data.ProjectSummary
import com.example.data.SampleProjects
import com.example.domain.model.AspectRatioPreset
import com.example.domain.model.BackgroundType
import com.example.domain.model.ProjectType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryUiState(
    val projects: List<ProjectSummary> = emptyList(),
    val isLoading: Boolean = true,
    val statusMessage: String? = null
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val store = ProjectStore(application)

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val list = store.ensureSeededAndList()
            _uiState.update { it.copy(projects = list, isLoading = false) }
        }
    }

    fun createProject(
        name: String,
        projectType: ProjectType = ProjectType.ANIMATION,
        preset: AspectRatioPreset,
        customWidth: Int,
        customHeight: Int,
        fps: Int,
        startTutorial: Boolean,
        creativeBrief: String = "",
        initialImageUri: Uri? = null,
        initialVideoUri: Uri? = null,
        onCreated: (String) -> Unit
    ) {
        viewModelScope.launch {
            val w = if (preset == AspectRatioPreset.CUSTOM) customWidth.coerceIn(256, 4096) else preset.width
            val h = if (preset == AspectRatioPreset.CUSTOM) customHeight.coerceIn(256, 4096) else preset.height
            val baseProj = SampleProjects.createBlankProject(
                name = name,
                width = w,
                height = h,
                aspectLabel = if (preset == AspectRatioPreset.CUSTOM) "${w}×${h}" else preset.shortCode,
                fps = fps,
                projectType = projectType,
                creativeBrief = creativeBrief
            ).let { p ->
                if (projectType == ProjectType.STATIC_GRAPHIC) {
                    p.copy(tutorialCompleted = true)
                } else {
                    p.copy(tutorialCompleted = !startTutorial)
                }
            }

            val videoAsset = if (initialVideoUri != null) {
                store.importBackgroundVideo(baseProj.id, initialVideoUri)
            } else null
            val copiedImageUri = if (videoAsset == null && initialImageUri != null) {
                store.importBackgroundImage(baseProj.id, initialImageUri)
            } else null

            val finalProj = when {
                videoAsset != null -> {
                    val durMs = if (projectType == ProjectType.ANIMATION && videoAsset.durationMs > 0L) {
                        videoAsset.durationMs.coerceIn(1000L, 60000L)
                    } else null
                    baseProj.copy(
                        scenes = baseProj.scenes.mapIndexed { idx, sc ->
                            if (idx == 0) {
                                sc.copy(
                                    durationMs = durMs ?: sc.durationMs,
                                    background = sc.background.copy(
                                        type = BackgroundType.VIDEO,
                                        videoUri = videoAsset.videoUri,
                                        imageUri = videoAsset.posterImageUri,
                                        videoDurationMs = videoAsset.durationMs,
                                        environmentDescription = sc.background.environmentDescription.ifBlank {
                                            "Imported reference video for layout, timing, and markup"
                                        }
                                    )
                                )
                            } else sc
                        }
                    )
                }
                !copiedImageUri.isNullOrBlank() -> {
                    baseProj.copy(
                        scenes = baseProj.scenes.mapIndexed { idx, sc ->
                            if (idx == 0) {
                                sc.copy(
                                    background = sc.background.copy(
                                        type = BackgroundType.IMAGE,
                                        imageUri = copiedImageUri,
                                        environmentDescription = sc.background.environmentDescription.ifBlank {
                                            "Imported base image / photo for layout and markup"
                                        }
                                    )
                                )
                            } else sc
                        }
                    )
                }
                else -> baseProj
            }

            store.saveProject(finalProj)
            if (projectType == ProjectType.ANIMATION) {
                store.setTutorialCompleted(!startTutorial)
            }
            refresh()
            onCreated(finalProj.id)
        }
    }

    fun duplicateProject(projectId: String) {
        viewModelScope.launch {
            store.duplicateProject(projectId)
            refresh()
            _uiState.update { it.copy(statusMessage = "Project duplicated") }
        }
    }

    fun renameProject(projectId: String, newName: String) {
        viewModelScope.launch {
            store.renameProject(projectId, newName)
            refresh()
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            store.deleteProject(projectId)
            refresh()
            _uiState.update { it.copy(statusMessage = "Project deleted") }
        }
    }

    fun loadSampleButterflyReel(onReady: (String) -> Unit) {
        viewModelScope.launch {
            val sample = SampleProjects.createParkButterflySample()
            store.saveProject(sample)
            refresh()
            onReady(sample.id)
        }
    }

    fun importPackageBytes(bytes: ByteArray, onImported: (String) -> Unit) {
        viewModelScope.launch {
            runCatching {
                val res = PackageImporter.importBytes(bytes, assignNewId = true)
                store.saveProject(res.project)
                refresh()
                _uiState.update {
                    it.copy(statusMessage = "Imported ${res.project.name} (${res.sourceFormat})")
                }
                onImported(res.project.id)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(statusMessage = "Import failed: ${err.message ?: "invalid file"}")
                }
            }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}
