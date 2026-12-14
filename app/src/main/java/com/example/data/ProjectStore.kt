package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.FramePilotProject
import com.example.domain.model.ProjectType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt

private val Context.studioDataStore by preferencesDataStore(name = "framepilot_prefs")

data class ProjectSummary(
    val id: String,
    val name: String,
    val projectType: ProjectType = ProjectType.ANIMATION,
    val aspectRatioLabel: String,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val fps: Int,
    val sceneCount: Int,
    val totalFrames: Int,
    val totalDurationMs: Long,
    val updatedAtIso: String,
    val previewProject: FramePilotProject
)

data class ImportedVideoAsset(
    val videoUri: String,
    val posterImageUri: String?,
    val durationMs: Long
)

class ProjectStore(private val context: Context) {
    private val projectsDir: File
        get() = File(context.filesDir, "projects").apply {
            mkdirs()
            knownProjectRoots.add(absolutePath)
        }

    companion object {
        private val ioMutex = Mutex()
        private val pendingIoOps = AtomicInteger(0)
        private val storeEpoch = java.util.concurrent.atomic.AtomicLong(0L)
        private val knownProjectRoots = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        private const val SAMPLE_MARKER_FILE = ".sample_v5_butterfly"

        suspend fun awaitIdle() {
            while (pendingIoOps.get() > 0) {
                delay(5)
            }
            ioMutex.withLock { }
        }

        fun currentEpoch(): Long = storeEpoch.get()

        suspend fun clearAllProjects(context: Context) {
            storeEpoch.incrementAndGet()
            awaitIdle()
            withContext(Dispatchers.IO) {
                ioMutex.withLock {
                    storeEpoch.incrementAndGet()
                    val roots = buildSet {
                        add(File(context.filesDir, "projects").absolutePath)
                        synchronized(knownProjectRoots) { addAll(knownProjectRoots) }
                    }
                    roots.forEach { path ->
                        File(path).deleteRecursively()
                    }
                }
            }
        }
    }

    private suspend inline fun <T> runIoLocked(crossinline block: suspend () -> T): T {
        pendingIoOps.incrementAndGet()
        try {
            return withContext(Dispatchers.IO) {
                ioMutex.withLock {
                    coroutineContext.ensureActive()
                    block()
                }
            }
        } finally {
            pendingIoOps.decrementAndGet()
        }
    }

    private val tutorialCompletedKey = booleanPreferencesKey("tutorial_completed")
    private val advancedModeKey = booleanPreferencesKey("advanced_mode_default")

    val tutorialCompletedFlow: Flow<Boolean> = context.studioDataStore.data.map { prefs ->
        prefs[tutorialCompletedKey] ?: false
    }

    val advancedModeFlow: Flow<Boolean> = context.studioDataStore.data.map { prefs ->
        prefs[advancedModeKey] ?: false
    }

    suspend fun setTutorialCompleted(completed: Boolean) {
        context.studioDataStore.edit { it[tutorialCompletedKey] = completed }
    }

    suspend fun setAdvancedModeDefault(advanced: Boolean) {
        context.studioDataStore.edit { it[advancedModeKey] = advanced }
    }

    suspend fun ensureSeededAndList(): List<ProjectSummary> = runIoLocked {
        val marker = File(projectsDir, SAMPLE_MARKER_FILE)
        if (!marker.exists()) {
            File(projectsDir, "sample-graduation-reel").takeIf { it.exists() }?.deleteRecursively()
            writeAtomic(SampleProjects.createParkButterflySample())
            marker.writeText("3", Charsets.UTF_8)
        }
        readAllSummariesUnlocked()
    }

    suspend fun listProjects(): List<ProjectSummary> = runIoLocked {
        readAllSummariesUnlocked()
    }

    private fun readAllSummariesUnlocked(): List<ProjectSummary> {
        val dirs = projectsDir.listFiles { f -> f.isDirectory }?.toList().orEmpty()
        return dirs.mapNotNull { dir ->
            val file = File(dir, "project.json")
            if (!file.exists()) return@mapNotNull null
            runCatching {
                val project = ProjectSerializer.fromJson(file.readText(Charsets.UTF_8))
                ProjectSummary(
                    id = project.id,
                    name = project.name,
                    projectType = project.projectType,
                    aspectRatioLabel = project.aspectRatioLabel,
                    canvasWidth = project.canvasWidth,
                    canvasHeight = project.canvasHeight,
                    fps = project.fps,
                    sceneCount = project.scenes.size,
                    totalFrames = project.scenes.sumOf { it.frames.size },
                    totalDurationMs = project.totalDurationMs,
                    updatedAtIso = project.updatedAtIso,
                    previewProject = project
                )
            }.getOrNull()
        }.sortedByDescending { it.updatedAtIso }
    }

    suspend fun loadProject(projectId: String): FramePilotProject? = runIoLocked {
        val file = File(File(projectsDir, projectId), "project.json")
        if (!file.exists()) return@runIoLocked null
        runCatching { ProjectSerializer.fromJson(file.readText(Charsets.UTF_8)) }.getOrNull()
    }

    suspend fun saveProject(project: FramePilotProject): FramePilotProject {
        val callEpoch = storeEpoch.get()
        return runIoLocked {
            if (callEpoch != storeEpoch.get()) {
                return@runIoLocked project
            }
            val stamped = project.copy(updatedAtIso = java.time.Instant.now().toString())
            writeAtomic(stamped)
            stamped
        }
    }

    /**
     * Copies and safely normalizes a user-picked image into the project's local assets directory
     * so canvas rendering and project reopening work reliably even after temporary Picker URI grants expire.
     */
    suspend fun importBackgroundImage(projectId: String, sourceUri: Uri): String? = runIoLocked {
        runCatching {
            val assetsDir = File(File(projectsDir, projectId), "assets").apply { mkdirs() }
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, boundsOpts)
            }
            val srcW = boundsOpts.outWidth
            val srcH = boundsOpts.outHeight
            if (srcW <= 0 || srcH <= 0) {
                return@runCatching sourceUri.toString()
            }

            val maxDim = 2048
            var sampleSize = 1
            while (max(srcW / sampleSize, srcH / sampleSize) > maxDim) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return@runCatching sourceUri.toString()

            val rotationDeg = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                runCatching {
                    val exif = ExifInterface(input)
                    when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                }.getOrDefault(0f)
            } ?: 0f

            val rotated = if (rotationDeg != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDeg) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            val longest = max(rotated.width, rotated.height)
            val finalBitmap = if (longest > maxDim) {
                val scale = maxDim.toFloat() / longest.toFloat()
                Bitmap.createScaledBitmap(
                    rotated,
                    (rotated.width * scale).roundToInt().coerceAtLeast(1),
                    (rotated.height * scale).roundToInt().coerceAtLeast(1),
                    true
                ).also {
                    if (it !== rotated) rotated.recycle()
                }
            } else {
                rotated
            }

            val isPng = finalBitmap.hasAlpha()
            val ext = if (isPng) "png" else "jpg"
            val destFile = File(assetsDir, "backdrop_${UUID.randomUUID().toString().take(8)}.$ext")
            FileOutputStream(destFile).use { fos ->
                finalBitmap.compress(
                    if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,
                    if (isPng) 100 else 92,
                    fos
                )
            }
            finalBitmap.recycle()
            destFile.toURI().toString()
        }.getOrNull()
    }

    /**
     * Copies a user-picked video into the project's local assets directory and extracts its
     * duration + a poster frame JPEG so thumbnails, static slides, and scrub fallbacks work offline.
     */
    suspend fun importBackgroundVideo(projectId: String, sourceUri: Uri): ImportedVideoAsset? = runIoLocked {
        runCatching {
            val assetsDir = File(File(projectsDir, projectId), "assets").apply { mkdirs() }
            val mimeType = runCatching { context.contentResolver.getType(sourceUri) }.getOrNull()
            val ext = MimeTypeMap.getSingleton()
                .getExtensionFromMimeType(mimeType)
                ?.lowercase()
                ?.takeIf { it.matches(Regex("[a-z0-9]{2,5}")) }
                ?: "mp4"

            val destVideoFile = File(assetsDir, "backdrop_vid_${UUID.randomUUID().toString().take(8)}.$ext")
            val copiedBytes = runCatching {
                context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    FileOutputStream(destVideoFile).use { output ->
                        input.copyTo(output)
                    }
                    true
                } ?: false
            }.getOrDefault(false)

            val savedVideoUri = if (copiedBytes && destVideoFile.exists() && destVideoFile.length() > 0L) {
                destVideoFile.toURI().toString()
            } else {
                runCatching { destVideoFile.delete() }
                sourceUri.toString()
            }

            var durationMs = 0L
            var posterImageUri: String? = null
            val retriever = MediaMetadataRetriever()
            try {
                val dataSourceReady = if (copiedBytes && destVideoFile.exists() && destVideoFile.length() > 0L) {
                    runCatching {
                        retriever.setDataSource(destVideoFile.absolutePath)
                        true
                    }.getOrDefault(false)
                } else {
                    runCatching {
                        retriever.setDataSource(context, sourceUri)
                        true
                    }.getOrDefault(false)
                }

                if (dataSourceReady) {
                    durationMs = runCatching {
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull()
                            ?.coerceAtLeast(0L)
                            ?: 0L
                    }.getOrDefault(0L)

                    val rawPoster = runCatching {
                        retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            ?: retriever.getFrameAtTime(-1L)
                    }.getOrNull()

                    if (rawPoster != null) {
                        val longest = max(rawPoster.width, rawPoster.height)
                        val maxDim = 1920
                        val scaledPoster = if (longest > maxDim) {
                            val scale = maxDim.toFloat() / longest.toFloat()
                            Bitmap.createScaledBitmap(
                                rawPoster,
                                (rawPoster.width * scale).roundToInt().coerceAtLeast(1),
                                (rawPoster.height * scale).roundToInt().coerceAtLeast(1),
                                true
                            ).also {
                                if (it !== rawPoster) rawPoster.recycle()
                            }
                        } else {
                            rawPoster
                        }

                        val posterFile = File(assetsDir, "backdrop_poster_${UUID.randomUUID().toString().take(8)}.jpg")
                        FileOutputStream(posterFile).use { fos ->
                            scaledPoster.compress(Bitmap.CompressFormat.JPEG, 90, fos)
                        }
                        scaledPoster.recycle()
                        posterImageUri = posterFile.toURI().toString()
                    }
                }
            } finally {
                runCatching { retriever.release() }
            }

            ImportedVideoAsset(
                videoUri = savedVideoUri,
                posterImageUri = posterImageUri,
                durationMs = durationMs
            )
        }.getOrNull()
    }

    suspend fun duplicateProject(projectId: String): FramePilotProject? = runIoLocked {
        val origDir = File(projectsDir, projectId)
        val file = File(origDir, "project.json")
        if (!file.exists()) return@runIoLocked null
        val original = ProjectSerializer.fromJson(file.readText(Charsets.UTF_8))
        val now = java.time.Instant.now().toString()
        val newId = UUID.randomUUID().toString()
        val origAssets = File(origDir, "assets")
        if (origAssets.exists() && origAssets.isDirectory) {
            val newAssets = File(File(projectsDir, newId), "assets")
            origAssets.copyRecursively(newAssets, overwrite = true)
        }
        val remappedScenes = original.scenes.map { sc ->
            val imgUri = sc.background.imageUri
            val vidUri = sc.background.videoUri
            val newImg = if (!imgUri.isNullOrBlank() && imgUri.contains(projectId)) {
                imgUri.replace(projectId, newId)
            } else imgUri
            val newVid = if (!vidUri.isNullOrBlank() && vidUri.contains(projectId)) {
                vidUri.replace(projectId, newId)
            } else vidUri
            if (newImg != imgUri || newVid != vidUri) {
                sc.copy(background = sc.background.copy(imageUri = newImg, videoUri = newVid))
            } else sc
        }
        val copy = original.copy(
            id = newId,
            name = "${original.name} (Copy)",
            createdAtIso = now,
            updatedAtIso = now,
            scenes = remappedScenes
        )
        writeAtomic(copy)
        copy
    }

    suspend fun renameProject(projectId: String, newName: String): Boolean = runIoLocked {
        val file = File(File(projectsDir, projectId), "project.json")
        if (!file.exists()) return@runIoLocked false
        val proj = ProjectSerializer.fromJson(file.readText(Charsets.UTF_8))
        val updated = proj.copy(
            name = newName.trim().ifBlank { proj.name },
            updatedAtIso = java.time.Instant.now().toString()
        )
        writeAtomic(updated)
        true
    }

    suspend fun deleteProject(projectId: String): Boolean = runIoLocked {
        val dir = File(projectsDir, projectId)
        if (dir.exists()) dir.deleteRecursively() else false
    }

    private fun writeAtomic(project: FramePilotProject) {
        val dir = File(projectsDir, project.id).apply { mkdirs() }
        val target = File(dir, "project.json")
        val tmp = File(dir, "project.json.tmp")
        val json = ProjectSerializer.toJson(project)
        tmp.writeText(json, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(json, Charsets.UTF_8)
            tmp.delete()
        }
    }
}
