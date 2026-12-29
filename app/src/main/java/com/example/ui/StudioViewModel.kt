package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AsmrMixSettings
import com.example.core.AspectRatioOption
import com.example.core.DailyQuota
import com.example.core.ProductionProgress
import com.example.core.ProjectStatus
import com.example.core.ReusableAsset
import com.example.core.ScenePlan
import com.example.core.SceneVisualStatus
import com.example.core.StoryProject
import com.example.core.UiState
import com.example.data.StudioRepository
import com.example.engine.AsmrAudioEngine
import com.example.engine.NarrationEngine
import com.example.engine.StoryAiEngine
import com.example.engine.VideoExportEngine
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

private const val TAG = "StudioViewModel"

enum class StudioTab {
    STUDIO, CREATE, PRODUCE, LIBRARY, EXPORTS
}

data class StudioToast(
    val message: String,
    val isError: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class StudioViewModel(
    private val repository: StudioRepository,
    private val aiEngine: StoryAiEngine,
    private val asmrEngine: AsmrAudioEngine,
    private val narrationEngine: NarrationEngine,
    private val exportEngine: VideoExportEngine,
    val currentUserId: String
) : ViewModel() {

    private val _selectedTab = MutableStateFlow(StudioTab.STUDIO)
    val selectedTab: StateFlow<StudioTab> = _selectedTab.asStateFlow()

    private val _selectedProjectId = MutableStateFlow<String?>(null)
    val selectedProjectId: StateFlow<String?> = _selectedProjectId.asStateFlow()

    private val _asmrMix = MutableStateFlow(AsmrMixSettings())
    val asmrMix: StateFlow<AsmrMixSettings> = _asmrMix.asStateFlow()

    private val _isPreviewingAsmr = MutableStateFlow(false)
    val isPreviewingAsmr: StateFlow<Boolean> = _isPreviewingAsmr.asStateFlow()

    private val _productionProgress = MutableStateFlow(ProductionProgress())
    val productionProgress: StateFlow<ProductionProgress> = _productionProgress.asStateFlow()

    private val _savedLocations = MutableStateFlow<Map<String, String>>(emptyMap())
    val savedLocations: StateFlow<Map<String, String>> = _savedLocations.asStateFlow()

    private val _toast = MutableStateFlow<StudioToast?>(null)
    val toast: StateFlow<StudioToast?> = _toast.asStateFlow()

    private val _draftScript = MutableStateFlow("")
    val draftScript: StateFlow<String> = _draftScript.asStateFlow()

    private val _draftLanguage = MutableStateFlow("en")
    val draftLanguage: StateFlow<String> = _draftLanguage.asStateFlow()

    private val _draftDurationMinutes = MutableStateFlow(3)
    val draftDurationMinutes: StateFlow<Int> = _draftDurationMinutes.asStateFlow()

    private val _draftAspectRatio = MutableStateFlow(AspectRatioOption.RATIO_16_9)
    val draftAspectRatio: StateFlow<AspectRatioOption> = _draftAspectRatio.asStateFlow()

    private val _draftVoiceProfile = MutableStateFlow("Warm Narrator (Female)")
    val draftVoiceProfile: StateFlow<String> = _draftVoiceProfile.asStateFlow()

    val projectsState: StateFlow<UiState<List<StoryProject>>> = repository.observeProjects(currentUserId)
        .map<List<StoryProject>, UiState<List<StoryProject>>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            emit(UiState.Error((fsErr ?: error).message ?: "Failed to load projects."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    val scenesState: StateFlow<UiState<List<ScenePlan>>> = _selectedProjectId
        .flatMapLatest { projId ->
            if (projId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeScenes(currentUserId, projId)
                    .map<List<ScenePlan>, UiState<List<ScenePlan>>> { UiState.Success(it) }
                    .catch { error ->
                        val fsErr = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsErr == null && error is CancellationException) throw error
                        emit(UiState.Error((fsErr ?: error).message ?: "Failed to load scenes."))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Success(emptyList())
        )

    val assetsState: StateFlow<UiState<List<ReusableAsset>>> = repository.observeAssets(currentUserId)
        .map<List<ReusableAsset>, UiState<List<ReusableAsset>>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            emit(UiState.Error((fsErr ?: error).message ?: "Failed to load asset library."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    val todayQuota: StateFlow<DailyQuota?> = repository.observeTodayQuota(currentUserId)
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            Log.w(TAG, "Failed to observe quota", fsErr ?: error)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = null
        )

    fun selectTab(tab: StudioTab) {
        _selectedTab.value = tab
    }

    fun openProject(projectId: String) {
        _selectedProjectId.value = projectId
        _selectedTab.value = StudioTab.PRODUCE
    }

    fun clearToast() {
        _toast.value = null
    }

    fun showToast(message: String, isError: Boolean = false) {
        _toast.value = StudioToast(message, isError)
    }

    fun updateDraftScript(script: String) {
        _draftScript.value = script.take(40000)
    }

    fun updateDraftLanguage(code: String) {
        _draftLanguage.value = code
    }

    fun updateDraftDuration(minutes: Int) {
        _draftDurationMinutes.value = minutes.coerceIn(1, 20)
    }

    fun updateDraftAspectRatio(ratio: AspectRatioOption) {
        _draftAspectRatio.value = ratio
    }

    fun updateDraftVoiceProfile(profile: String) {
        _draftVoiceProfile.value = profile
    }

    fun updateAsmrMix(mix: AsmrMixSettings) {
        _asmrMix.value = mix
        if (_isPreviewingAsmr.value) {
            asmrEngine.startLivePreview(mix)
        }
    }

    fun toggleAsmrPreview(cues: List<String> = emptyList()) {
        if (_isPreviewingAsmr.value) {
            asmrEngine.stopLivePreview()
            _isPreviewingAsmr.value = false
        } else {
            asmrEngine.startLivePreview(_asmrMix.value, cues)
            _isPreviewingAsmr.value = true
        }
    }

    fun previewSceneVoice(text: String, languageCode: String, voiceProfile: String) {
        viewModelScope.launch {
            val ok = narrationEngine.speakPreview(text, languageCode, voiceProfile)
            if (!ok) {
                showToast("Device TTS voice unavailable for this language.", isError = true)
            }
        }
    }

    fun stopVoicePreview() {
        narrationEngine.stopPreview()
    }

    fun analyzeAndCreateProject() {
        val script = _draftScript.value.trim()
        if (script.length < 15) {
            showToast("Please paste a story or script (at least 15 characters).", isError = true)
            return
        }
        val quotaUsed = todayQuota.value?.generationsUsed ?: 0L
        if (quotaUsed >= 1L) {
            showToast("Daily free generation used (1/1 today UTC). You can still edit, regenerate individual scenes, or export existing projects.", isError = true)
            return
        }
        if (_productionProgress.value.isActive) return

        viewModelScope.launch {
            _productionProgress.value = ProductionProgress(
                stage = "AI Story Analysis",
                detail = "Reading story, detecting characters, environments & ASMR cues...",
                fraction = 0.2f,
                isActive = true
            )
            try {
                val existingAssets = (assetsState.value as? UiState.Success)?.data ?: emptyList()
                val analysis = aiEngine.analyzeStory(
                    script = script,
                    languageCode = _draftLanguage.value,
                    targetDurationMinutes = _draftDurationMinutes.value,
                    voiceProfile = _draftVoiceProfile.value,
                    existingAssets = existingAssets,
                    userId = currentUserId,
                    onStreamProgress = { chars ->
                        _productionProgress.value = ProductionProgress(
                            stage = "AI Story Analysis",
                            detail = "Structuring storyboard ($chars chars streamed)...",
                            fraction = (0.2f + (chars / 6000f).coerceAtMost(0.55f)),
                            isActive = true
                        )
                    }
                )

                _productionProgress.value = ProductionProgress(
                    stage = "Saving Project",
                    detail = "Storing ${analysis.scenes.size} scenes & ${analysis.assets.size} reusable assets...",
                    fraction = 0.85f,
                    isActive = true
                )

                val project = StoryProject(
                    userId = currentUserId,
                    title = analysis.title,
                    script = script,
                    language = _draftLanguage.value,
                    targetDurationMinutes = _draftDurationMinutes.value.toLong(),
                    aspectRatio = _draftAspectRatio.value.wireValue,
                    status = ProjectStatus.ANALYZED.wireValue,
                    visualMood = analysis.visualMood,
                    musicMood = analysis.musicMood,
                    voiceProfile = _draftVoiceProfile.value
                )

                val createRes = repository.createProjectWithScenes(project, analysis.scenes, analysis.assets)
                createRes.onSuccess { projectId ->
                    repository.recordDailyQuotaUsage(projectId)
                    _selectedProjectId.value = projectId
                    _selectedTab.value = StudioTab.PRODUCE
                    _draftScript.value = ""
                    showToast("Storyboard ready! ${analysis.scenes.size} scenes & ${analysis.assets.size} assets created.")
                }.onFailure { e ->
                    showToast(e.localizedMessage ?: "Failed to save storyboard to cloud.", isError = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Story analysis failed", e)
                showToast(e.localizedMessage ?: "Story analysis failed. Check connection or try again.", isError = true)
            } finally {
                _productionProgress.value = ProductionProgress()
            }
        }
    }

    fun generateSingleSceneArtwork(project: StoryProject, scene: ScenePlan) {
        if (_productionProgress.value.isActive) {
            showToast("Another production task is currently running.")
            return
        }
        viewModelScope.launch {
            _productionProgress.value = ProductionProgress(
                stage = "Painting Scene ${scene.sceneNumber}",
                detail = "Generating hand-painted artwork (may take 30–60s)...",
                fraction = 0.35f,
                isActive = true
            )
            repository.updateSceneFields(
                project.id,
                scene.id,
                mapOf("visualStatus" to SceneVisualStatus.GENERATING.wireValue, "imageError" to "")
            )
            try {
                val aspect = AspectRatioOption.fromWire(project.aspectRatio)
                val prompt = buildString {
                    append(scene.imagePrompt)
                    if (project.visualMood.isNotBlank()) append(". Visual mood: ").append(project.visualMood)
                    if (scene.lighting.isNotBlank()) append(". Lighting: ").append(scene.lighting)
                }
                val file = aiEngine.generateArtworkToFile(
                    prompt = prompt,
                    aspectRatio = aspect,
                    folderName = project.id,
                    fileName = "scene_${scene.sceneNumber}_${System.currentTimeMillis()}"
                )
                repository.updateSceneFields(
                    project.id,
                    scene.id,
                    mapOf(
                        "visualStatus" to SceneVisualStatus.READY.wireValue,
                        "localImagePath" to file.absolutePath,
                        "imageError" to ""
                    )
                )
                repository.updateProjectFields(project.id, mapOf("status" to ProjectStatus.READY.wireValue))
                showToast("Scene ${scene.sceneNumber} artwork painted and saved.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Scene artwork generation failed", e)
                val err = e.localizedMessage ?: "Artwork generation failed."
                repository.updateSceneFields(
                    project.id,
                    scene.id,
                    mapOf(
                        "visualStatus" to SceneVisualStatus.ERROR.wireValue,
                        "imageError" to err.take(900)
                    )
                )
                showToast("Scene ${scene.sceneNumber}: $err", isError = true)
            } finally {
                _productionProgress.value = ProductionProgress()
            }
        }
    }

    fun generateAllPendingScenes(project: StoryProject, scenes: List<ScenePlan>) {
        if (_productionProgress.value.isActive) return
        val targets = scenes.filter { it.visualStatus != SceneVisualStatus.READY.wireValue || it.localImagePath.isBlank() }
        if (targets.isEmpty()) {
            showToast("All scenes already have artwork ready.")
            return
        }
        viewModelScope.launch {
            var completed = 0
            val aspect = AspectRatioOption.fromWire(project.aspectRatio)
            for ((index, scene) in targets.withIndex()) {
                _productionProgress.value = ProductionProgress(
                    stage = "Batch Painting (${index + 1}/${targets.size})",
                    detail = "Scene ${scene.sceneNumber}: ${scene.title} (30–60s each)...",
                    fraction = index.toFloat() / targets.size.coerceAtLeast(1),
                    isActive = true
                )
                repository.updateSceneFields(
                    project.id,
                    scene.id,
                    mapOf("visualStatus" to SceneVisualStatus.GENERATING.wireValue, "imageError" to "")
                )
                try {
                    val file = aiEngine.generateArtworkToFile(
                        prompt = "${scene.imagePrompt}. Lighting: ${scene.lighting}",
                        aspectRatio = aspect,
                        folderName = project.id,
                        fileName = "scene_${scene.sceneNumber}_${System.currentTimeMillis()}"
                    )
                    repository.updateSceneFields(
                        project.id,
                        scene.id,
                        mapOf(
                            "visualStatus" to SceneVisualStatus.READY.wireValue,
                            "localImagePath" to file.absolutePath,
                            "imageError" to ""
                        )
                    )
                    completed++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Batch scene failed at scene ${scene.sceneNumber}", e)
                    val err = e.localizedMessage ?: "Generation stopped."
                    repository.updateSceneFields(
                        project.id,
                        scene.id,
                        mapOf(
                            "visualStatus" to SceneVisualStatus.ERROR.wireValue,
                            "imageError" to err.take(900)
                        )
                    )
                    showToast("Paused at Scene ${scene.sceneNumber}: $err", isError = true)
                    break
                }
            }
            if (completed > 0) {
                repository.updateProjectFields(project.id, mapOf("status" to ProjectStatus.READY.wireValue))
                showToast("Painted $completed scene(s). Progress saved safely.")
            }
            _productionProgress.value = ProductionProgress()
        }
    }

    fun generateAssetReferenceImage(asset: ReusableAsset) {
        if (_productionProgress.value.isActive) return
        viewModelScope.launch {
            _productionProgress.value = ProductionProgress(
                stage = "Asset Reference",
                detail = "Generating ${asset.name} reference sheet (30–60s)...",
                fraction = 0.4f,
                isActive = true
            )
            try {
                val aspect = if (asset.assetType == "CHARACTER") AspectRatioOption.RATIO_9_16 else AspectRatioOption.RATIO_16_9
                val file = aiEngine.generateArtworkToFile(
                    prompt = "${asset.name}, ${asset.category}. ${asset.summary}. ${asset.details}",
                    aspectRatio = aspect,
                    folderName = "assets",
                    fileName = "asset_${asset.id}_${System.currentTimeMillis()}"
                )
                repository.updateAssetFields(asset.id, mapOf("localImagePath" to file.absolutePath))
                showToast("Reference artwork saved for ${asset.name}.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Asset artwork failed", e)
                showToast(e.localizedMessage ?: "Could not generate reference image.", isError = true)
            } finally {
                _productionProgress.value = ProductionProgress()
            }
        }
    }

    fun updateSceneDetails(
        projectId: String,
        sceneId: String,
        narration: String,
        durationSec: Long,
        dialogue: String
    ) {
        viewModelScope.launch {
            val res = repository.updateSceneFields(
                projectId,
                sceneId,
                mapOf(
                    "narration" to narration.take(2500),
                    "durationSec" to durationSec.coerceIn(4L, 60L),
                    "dialogue" to dialogue.take(1500)
                )
            )
            res.onSuccess { showToast("Scene updated.") }
                .onFailure { showToast(it.localizedMessage ?: "Update failed.", isError = true) }
        }
    }

    fun exportProjectVideo(project: StoryProject, scenes: List<ScenePlan>) {
        if (_productionProgress.value.isActive) return
        if (scenes.isEmpty()) {
            showToast("No scenes available to render.", isError = true)
            return
        }
        viewModelScope.launch {
            _productionProgress.value = ProductionProgress(
                stage = "Preparing Render",
                detail = "Starting H.264/AAC assembly...",
                fraction = 0.04f,
                isActive = true
            )
            try {
                val result = exportEngine.assembleProjectMp4(
                    project = project,
                    scenes = scenes,
                    mix = _asmrMix.value
                ) { stage, detail, frac ->
                    _productionProgress.value = ProductionProgress(
                        stage = stage,
                        detail = detail,
                        fraction = frac,
                        isActive = true
                    )
                }
                repository.updateProjectFields(
                    project.id,
                    mapOf(
                        "status" to ProjectStatus.EXPORTED.wireValue,
                        "exportedVideoPath" to result.mp4File.absolutePath,
                        "exportedSrtPath" to result.srtFile.absolutePath,
                        "totalDurationSec" to result.totalDurationSec.toLong().coerceIn(0L, 1800L)
                    )
                )
                // Automatically save verified outputs to Downloads & Gallery on Android 10+
                val savedNote = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    val dlUri = exportEngine.saveFileToDownloads(result.mp4File, result.mp4File.name, "video/mp4")
                    val galUri = exportEngine.saveVideoToGallery(result.mp4File, result.mp4File.name)
                    exportEngine.saveFileToDownloads(result.srtFile, result.srtFile.name, "application/x-subrip")
                    when {
                        dlUri != null && galUri != null -> "Saved to Downloads & Gallery"
                        dlUri != null -> "Saved to Downloads/KazeStudio"
                        galUri != null -> "Saved to Gallery/KazeStudio"
                        else -> ""
                    }
                } else ""
                if (savedNote.isNotBlank()) {
                    _savedLocations.value = _savedLocations.value + (project.id to savedNote)
                }
                _selectedTab.value = StudioTab.EXPORTS
                showToast(
                    if (savedNote.isNotBlank()) {
                        "MP4 ready! $savedNote (${result.mp4File.name})."
                    } else {
                        "MP4 & SRT assembled! Tap Save MP4 to download directly to your phone."
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "MP4 export failed", e)
                showToast(e.localizedMessage ?: "MP4 rendering failed.", isError = true)
            } finally {
                _productionProgress.value = ProductionProgress()
            }
        }
    }

    fun downloadProjectMp4(project: StoryProject) {
        val file = File(project.exportedVideoPath)
        if (!file.exists()) {
            showToast("MP4 file not found on device. Re-render from Produce tab.", isError = true)
            return
        }
        val dlUri = exportEngine.saveFileToDownloads(file, file.name, "video/mp4")
        val galUri = exportEngine.saveVideoToGallery(file, file.name)
        when {
            dlUri != null && galUri != null -> {
                _savedLocations.value = _savedLocations.value + (project.id to "Saved to Downloads & Gallery")
                showToast("Saved directly to Downloads/KazeStudio & Gallery!")
            }
            dlUri != null -> {
                _savedLocations.value = _savedLocations.value + (project.id to "Saved to Downloads/KazeStudio")
                showToast("Saved directly to Downloads/KazeStudio/${file.name}")
            }
            galUri != null -> {
                _savedLocations.value = _savedLocations.value + (project.id to "Saved to Gallery/KazeStudio")
                showToast("Saved directly to Gallery (Movies/KazeStudio/${file.name})")
            }
            else -> {
                showToast("Direct save unavailable. Try 'Save As...' to pick a folder.", isError = true)
            }
        }
    }

    fun saveProjectMp4ToUri(project: StoryProject, destinationUri: android.net.Uri) {
        val file = File(project.exportedVideoPath)
        if (!file.exists()) {
            showToast("MP4 file not found on device.", isError = true)
            return
        }
        val ok = exportEngine.copyFileToUri(file, destinationUri)
        if (ok) {
            _savedLocations.value = _savedLocations.value + (project.id to "Saved to chosen folder")
            showToast("Video saved to your selected folder!")
        } else {
            showToast("Could not write to selected folder.", isError = true)
        }
    }

    fun openProjectMp4(project: StoryProject) {
        val file = File(project.exportedVideoPath)
        if (!file.exists()) {
            showToast("MP4 file not found on device.", isError = true)
            return
        }
        val ok = exportEngine.openFileInExternalApp(file, "video/mp4")
        if (!ok) {
            showToast("No video player app found. Use Share or Save As.", isError = true)
        }
    }

    fun downloadProjectSrt(project: StoryProject) {
        val file = File(project.exportedSrtPath)
        if (!file.exists()) {
            showToast("SRT file not found. Re-render from Produce tab.", isError = true)
            return
        }
        val uri = exportEngine.saveFileToDownloads(file, file.name, "application/x-subrip")
        if (uri != null) {
            showToast("Saved directly to Downloads/KazeStudio/${file.name}")
        } else {
            showToast("Could not save SRT to Downloads.", isError = true)
        }
    }

    fun shareProjectFile(path: String, mimeType: String, title: String) {
        val file = File(path)
        if (!file.exists()) {
            showToast("File unavailable on device.", isError = true)
            return
        }
        exportEngine.shareFile(file, mimeType, title)
    }

    fun toggleAssetReusable(asset: ReusableAsset) {
        viewModelScope.launch {
            repository.updateAssetFields(asset.id, mapOf("reusableFlag" to !asset.reusableFlag))
        }
    }

    fun deleteAsset(asset: ReusableAsset) {
        viewModelScope.launch {
            repository.deleteAsset(asset.id)
                .onSuccess { showToast("Removed ${asset.name} from library.") }
                .onFailure { showToast(it.localizedMessage ?: "Delete failed.", isError = true) }
        }
    }

    fun deleteProject(project: StoryProject) {
        viewModelScope.launch {
            if (_selectedProjectId.value == project.id) _selectedProjectId.value = null
            repository.deleteProject(project.id)
                .onSuccess { showToast("Deleted ${project.title}.") }
                .onFailure { showToast(it.localizedMessage ?: "Delete failed.", isError = true) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        asmrEngine.stopLivePreview()
        narrationEngine.release()
    }
}
