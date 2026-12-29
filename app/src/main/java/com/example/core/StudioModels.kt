package com.example.core

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class AspectRatioOption(
    val wireValue: String,
    val label: String,
    val subtitle: String,
    val width: Int,
    val height: Int
) {
    RATIO_16_9("RATIO_16_9", "16:9 Cinema", "1280 × 720 HD", 1280, 720),
    RATIO_9_16("RATIO_9_16", "9:16 Shorts", "720 × 1280 Vertical", 720, 1280);

    companion object {
        fun fromWire(value: String): AspectRatioOption =
            entries.firstOrNull { it.wireValue == value } ?: RATIO_16_9
    }
}

enum class ProjectStatus(val wireValue: String, val label: String) {
    DRAFT("DRAFT", "Draft"),
    ANALYZED("ANALYZED", "Storyboard Ready"),
    GENERATING("GENERATING", "Generating"),
    READY("READY", "Ready to Export"),
    EXPORTED("EXPORTED", "MP4 Ready"),
    ERROR("ERROR", "Needs Attention");

    companion object {
        fun fromWire(value: String): ProjectStatus =
            entries.firstOrNull { it.wireValue == value } ?: DRAFT
    }
}

enum class SceneVisualStatus(val wireValue: String, val label: String) {
    PENDING("PENDING", "Queued"),
    GENERATING("GENERATING", "Painting..."),
    READY("READY", "Ready"),
    ERROR("ERROR", "Retry Needed");

    companion object {
        fun fromWire(value: String): SceneVisualStatus =
            entries.firstOrNull { it.wireValue == value } ?: PENDING
    }
}

enum class AssetType(val wireValue: String, val label: String) {
    CHARACTER("CHARACTER", "Characters"),
    ENVIRONMENT("ENVIRONMENT", "Environments"),
    OBJECT("OBJECT", "Objects"),
    NATURE("NATURE", "Nature");

    companion object {
        fun fromWire(value: String): AssetType =
            entries.firstOrNull { it.wireValue == value } ?: ENVIRONMENT
    }
}

data class StoryLanguage(
    val code: String,
    val label: String,
    val nativeLabel: String,
    val ttsTag: String
)

val SUPPORTED_LANGUAGES = listOf(
    StoryLanguage("bn", "Bengali", "বাংলা", "bn-BD"),
    StoryLanguage("en", "English", "English", "en-US"),
    StoryLanguage("ja", "Japanese", "日本語", "ja-JP"),
    StoryLanguage("hi", "Hindi", "हिन्दी", "hi-IN"),
    StoryLanguage("es", "Spanish", "Español", "es-ES"),
    StoryLanguage("fr", "French", "Français", "fr-FR")
)

data class VoiceProfileOption(
    val id: String,
    val label: String,
    val pitch: Float,
    val rate: Float
)

val VOICE_PROFILES = listOf(
    VoiceProfileOption("warm_female", "Warm Narrator (Female)", 1.04f, 0.86f),
    VoiceProfileOption("calm_male", "Calm Storyteller (Male)", 0.86f, 0.85f),
    VoiceProfileOption("elderly_warm", "Gentle Elder", 0.78f, 0.78f),
    VoiceProfileOption("youthful", "Bright Youth", 1.18f, 0.92f)
)

data class AsmrMixSettings(
    val rainVolume: Float = 0.45f,
    val natureVolume: Float = 0.30f,
    val fireCookingVolume: Float = 0.22f,
    val musicPadVolume: Float = 0.20f,
    val narrationVolume: Float = 0.95f,
    val burnSubtitles: Boolean = true
)

@Keep
@IgnoreExtraProperties
data class StoryProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val script: String = "",
    val language: String = "en",
    val targetDurationMinutes: Long = 3L,
    val aspectRatio: String = AspectRatioOption.RATIO_16_9.wireValue,
    val status: String = ProjectStatus.DRAFT.wireValue,
    val visualMood: String = "",
    val musicMood: String = "",
    val voiceProfile: String = "Warm Narrator (Female)",
    val sceneCount: Long = 0L,
    val characterCount: Long = 0L,
    val environmentCount: Long = 0L,
    val totalDurationSec: Long = 0L,
    val exportedVideoPath: String = "",
    val exportedSrtPath: String = "",
    val errorMessage: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ScenePlan(
    @DocumentId val id: String = "",
    val sceneNumber: Long = 1L,
    val title: String = "",
    val description: String = "",
    val location: String = "",
    val characterNames: List<String> = emptyList(),
    val actions: String = "",
    val expression: String = "",
    val cameraAngle: String = "",
    val cameraMovement: String = "",
    val lighting: String = "",
    val durationSec: Long = 10L,
    val narration: String = "",
    val dialogue: String = "",
    val asmrSounds: List<String> = emptyList(),
    val transitionType: String = "Crossfade",
    val imagePrompt: String = "",
    val visualStatus: String = SceneVisualStatus.PENDING.wireValue,
    val localImagePath: String = "",
    val localAudioPath: String = "",
    val imageError: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReusableAsset(
    @DocumentId val id: String = "",
    val userId: String = "",
    val assetType: String = AssetType.ENVIRONMENT.wireValue,
    val name: String = "",
    val category: String = "",
    val summary: String = "",
    val details: String = "",
    val voiceProfile: String = "",
    val sourceLabel: String = "Original Studio AI",
    val licenseInfo: String = "Original user project asset",
    val localImagePath: String = "",
    val reusableFlag: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DailyQuota(
    @DocumentId val id: String = "",
    val userId: String = "",
    val dateKey: String = "",
    val generationsUsed: Long = 0L,
    val dailyLimit: Long = 1L,
    val timezone: String = "UTC",
    val lastProjectId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class StoryStarter(
    val id: String,
    val title: String,
    val languageCode: String,
    val durationMinutes: Int,
    val previewTag: String,
    val script: String
)

val STORY_STARTERS = listOf(
    StoryStarter(
        id = "starter_bn",
        title = "বৃষ্টির বিকেলে গ্রামের চা",
        languageCode = "bn",
        durationMinutes = 3,
        previewTag = "Bengali · Rainy Village",
        script = "সন্ধ্যা নামার আগেই গ্রামের আকাশ কালো মেঘে ঢেকে গেল। টিনের চালে ঝিরিঝিরি বৃষ্টি শুরু হতেই মাটির ঘরের জানালা খুলে বসলেন মায়া। উনুনে ফুটতে থাকা আদা চায়ের সুবাস ছড়িয়ে পড়ল পুরো রান্নাঘরে। দূরের বাঁশের সাঁকোর নিচে শান্ত নদী বয়ে চলেছে। একটি ছোট কাঠের নৌকা ঘাটে বাঁধা, আর জোনাকিরা ধীরে ধীরে বাঁশঝাড়ের পাশে আলো জ্বালাচ্ছে। মায়া দুই কাপ গরম চা হাতে নিয়ে বারান্দায় দাঁড়ালেন এবং নীরবে বৃষ্টির গান শুনতে লাগলেন।"
    ),
    StoryStarter(
        id = "starter_en",
        title = "Lantern Rain & Hot Tea",
        languageCode = "en",
        durationMinutes = 3,
        previewTag = "English · Cozy Cottage",
        script = "Soft twilight rain drifted across the green rice terrace as Hana lit the paper lantern beside her wooden doorway. Inside the warm kitchen, a clay kettle hummed over glowing embers while steam curled against the cool windowpane. A gentle calico cat curled onto a woven cushion near the table. Outside, crickets began singing along the wet stone path, and far down the valley, a quiet evening train whispered across the bridge."
    ),
    StoryStarter(
        id = "starter_ja",
        title = "雨上がりの小さな駅",
        languageCode = "ja",
        durationMinutes = 2,
        previewTag = "Japanese · Quiet Station",
        script = "夕暮れの雨がゆっくりと上がり、山の向こうから淡い金色の光が差し込んだ。小さな木造駅のベンチで、健太は温かいほうじ茶を飲みながら風鈴の音に耳を澄ませる。濡れたホームの先に、菜の花畑と穏やかな川が続いていた。やがて遠くから一両だけの電車が静かに近づき、優しい灯りを水たまりに映して止まった。"
    )
)

data class ExportItem(
    val projectId: String,
    val title: String,
    val videoPath: String,
    val srtPath: String,
    val fileSizeBytes: Long,
    val durationSec: Long,
    val resolutionLabel: String,
    val updatedAtMillis: Long
)

data class ProductionProgress(
    val stage: String = "",
    val detail: String = "",
    val fraction: Float = 0f,
    val isActive: Boolean = false
)
