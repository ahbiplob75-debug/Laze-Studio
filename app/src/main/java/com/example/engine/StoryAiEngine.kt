package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.core.AspectRatioOption
import com.example.core.AssetType
import com.example.core.ReusableAsset
import com.example.core.SUPPORTED_LANGUAGES
import com.example.core.ScenePlan
import com.example.core.SceneVisualStatus
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

private const val TAG = "StoryAiEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

data class StoryAnalysisOutput(
    val title: String,
    val visualMood: String,
    val musicMood: String,
    val assets: List<ReusableAsset>,
    val scenes: List<ScenePlan>
)

class StoryAiEngine(private val context: Context) {

    private val storySchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Evocative short title for the animated story"),
            "visualMood" to Schema.string(description = "Cozy hand-painted visual lighting & weather style"),
            "musicMood" to Schema.string(description = "Relaxing background music mood description"),
            "characters" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(),
                        "roleCategory" to Schema.string(description = "e.g., Child, Young Woman, Elderly Man, Cat"),
                        "summary" to Schema.string(description = "Age, personality, and role"),
                        "details" to Schema.string(description = "Exact face, hairstyle, clothing, colors, accessories for strict consistency across all scenes"),
                        "voiceProfile" to Schema.string(description = "Recommended voice tone")
                    )
                )
            ),
            "environments" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(),
                        "category" to Schema.string(description = "Countryside, Urban, House Interior, Object, or Nature"),
                        "summary" to Schema.string(),
                        "details" to Schema.string(description = "Architecture, weather, colors, foreground props")
                    )
                )
            ),
            "scenes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "sceneNumber" to Schema.integer(),
                        "title" to Schema.string(),
                        "description" to Schema.string(),
                        "location" to Schema.string(),
                        "characterNames" to Schema.array(items = Schema.string()),
                        "actions" to Schema.string(),
                        "expression" to Schema.string(),
                        "cameraAngle" to Schema.string(),
                        "cameraMovement" to Schema.enumeration(
                            listOf("Slow Push In", "Slow Pull Out", "Gentle Pan Left", "Gentle Pan Right", "Soft Drift Up")
                        ),
                        "lighting" to Schema.string(),
                        "durationSec" to Schema.integer(description = "Scene clip duration in seconds (6 to 20)"),
                        "narration" to Schema.string(description = "Poetic natural narration in the requested language"),
                        "dialogue" to Schema.string(description = "Optional short spoken line in the requested language"),
                        "asmrSounds" to Schema.array(
                            items = Schema.string(),
                            description = "2 to 4 ambient cues e.g. Soft Rainfall, Pouring Tea, Birds Singing, River Flowing, Crickets, Fireplace Crackle, Footsteps, Train Distance, Wind Leaves"
                        ),
                        "transitionType" to Schema.enumeration(listOf("Crossfade", "Soft Dip to Warm Black", "Rain Wipe")),
                        "imagePrompt" to Schema.string(description = "Rich English prompt for hand-painted watercolor anime background & character consistency; never reference copyrighted movies")
                    ),
                    optionalProperties = listOf("dialogue")
                )
            )
        )
    )

    private fun buildStoryConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = storySchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryStoryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildStoryConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackStoryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildStoryConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun createImageModel(aspectRatio: AspectRatioOption): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(
                        if (aspectRatio == AspectRatioOption.RATIO_9_16) {
                            AspectRatio.PORTRAIT_9x16
                        } else {
                            AspectRatio.LANDSCAPE_16x9
                        }
                    )
                    .setImageSize(ImageSize.SIZE_1K)
                    .build()
            }
        )

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient failure; failing over to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun analyzeStory(
        script: String,
        languageCode: String,
        targetDurationMinutes: Int,
        voiceProfile: String,
        existingAssets: List<ReusableAsset>,
        userId: String,
        onStreamProgress: (Int) -> Unit = {}
    ): StoryAnalysisOutput = withContext(Dispatchers.IO) {
        val languageName = SUPPORTED_LANGUAGES.firstOrNull { it.code == languageCode }?.label ?: "English"
        val targetSceneCount = when {
            targetDurationMinutes <= 2 -> 5
            targetDurationMinutes <= 5 -> 7
            targetDurationMinutes <= 10 -> 10
            else -> 12
        }
        val reusableContext = if (existingAssets.isNotEmpty()) {
            existingAssets.filter { it.reusableFlag }.take(12)
                .joinToString("\n") { "- [${it.assetType}] ${it.name} (${it.category}): ${it.summary}" }
        } else {
            "None yet."
        }

        val prompt = """
            You are an expert animation director for a cozy, hand-painted Japanese animation-inspired ASMR video studio.
            Analyze the user's story below and build a cohesive, chronologically continuous storyboard.

            REQUIREMENTS:
            - Narration and dialogue MUST be written naturally in $languageName ($languageCode), faithfully preserving the story's plot and emotion.
            - Visual imagePrompts MUST be in English, describing original cozy hand-painted watercolor & gouache animation film frames with soft cinematic lighting, detailed foliage/weather/interiors, NO text, NO watermarks, and NO references to copyrighted movies or characters.
            - Preserve strict character consistency: repeat the exact face, hair, age, clothing, and color palette of every character inside every imagePrompt where they appear.
            - Generate exactly $targetSceneCount sequential scenes suitable for pacing toward a ${targetDurationMinutes}-minute video (6 to 20 seconds per scene clip; note longer projects repeat/extend calm ambient holds during export).
            - Reuse matching characters/environments from the user's existing library when appropriate.

            Existing reusable asset library:
            $reusableContext

            Default narrator voice profile: $voiceProfile

            USER STORY / SCRIPT:
            $script
        """.trimIndent()

        val rawJson = runWithFallback(primaryStoryModel, fallbackStoryModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val text = chunk.text
                if (!text.isNullOrEmpty()) {
                    buffer.append(text)
                    onStreamProgress(buffer.length)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("AI returned an empty storyboard response.")
        }

        parseStoryAnalysis(rawJson, userId, voiceProfile)
    }

    private fun parseStoryAnalysis(
        rawJson: String,
        userId: String,
        defaultVoiceProfile: String
    ): StoryAnalysisOutput {
        val root = JSONObject(rawJson)
        val title = root.optString("title", "Cozy Animated Story").trim().take(160)
        val visualMood = root.optString("visualMood", "Warm lantern light and soft hand-painted watercolor sky").take(400)
        val musicMood = root.optString("musicMood", "Gentle acoustic lullaby with warm ambience").take(200)

        val assets = mutableListOf<ReusableAsset>()
        val charsJson = root.optJSONArray("characters")
        if (charsJson != null) {
            for (i in 0 until minOf(charsJson.length(), 15)) {
                val obj = charsJson.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isBlank()) continue
                assets.add(
                    ReusableAsset(
                        userId = userId,
                        assetType = AssetType.CHARACTER.wireValue,
                        name = name.take(120),
                        category = obj.optString("roleCategory", "Character").take(80),
                        summary = obj.optString("summary").take(600),
                        details = obj.optString("details").take(2000),
                        voiceProfile = obj.optString("voiceProfile", defaultVoiceProfile).take(120),
                        sourceLabel = "Original Studio AI",
                        licenseInfo = "Original generated character design",
                        reusableFlag = true
                    )
                )
            }
        }

        val envsJson = root.optJSONArray("environments")
        if (envsJson != null) {
            for (i in 0 until minOf(envsJson.length(), 15)) {
                val obj = envsJson.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isBlank()) continue
                val cat = obj.optString("category", "Countryside").take(80)
                val type = when {
                    cat.contains("Object", ignoreCase = true) -> AssetType.OBJECT
                    cat.contains("Nature", ignoreCase = true) -> AssetType.NATURE
                    else -> AssetType.ENVIRONMENT
                }
                assets.add(
                    ReusableAsset(
                        userId = userId,
                        assetType = type.wireValue,
                        name = name.take(120),
                        category = cat,
                        summary = obj.optString("summary").take(600),
                        details = obj.optString("details").take(2000),
                        sourceLabel = "Original Studio AI",
                        licenseInfo = "Original generated environment reference",
                        reusableFlag = true
                    )
                )
            }
        }

        val scenes = mutableListOf<ScenePlan>()
        val scenesJson = root.optJSONArray("scenes")
        if (scenesJson != null) {
            for (i in 0 until minOf(scenesJson.length(), 40)) {
                val obj = scenesJson.optJSONObject(i) ?: continue
                val charsArr = obj.optJSONArray("characterNames")
                val charNames = buildList {
                    if (charsArr != null) {
                        for (j in 0 until minOf(charsArr.length(), 10)) {
                            charsArr.optString(j).takeIf { it.isNotBlank() }?.let(::add)
                        }
                    }
                }
                val asmrArr = obj.optJSONArray("asmrSounds")
                val asmrList = buildList {
                    if (asmrArr != null) {
                        for (j in 0 until minOf(asmrArr.length(), 10)) {
                            asmrArr.optString(j).takeIf { it.isNotBlank() }?.let(::add)
                        }
                    }
                }.ifEmpty { listOf("Soft Rainfall", "Gentle Wind") }

                scenes.add(
                    ScenePlan(
                        sceneNumber = (i + 1).toLong(),
                        title = obj.optString("title", "Scene ${i + 1}").take(160),
                        description = obj.optString("description").take(1500),
                        location = obj.optString("location", "Countryside").take(200),
                        characterNames = charNames,
                        actions = obj.optString("actions", "Quiet breathing and subtle motion").take(800),
                        expression = obj.optString("expression", "Calm and serene").take(200),
                        cameraAngle = obj.optString("cameraAngle", "Medium Wide").take(120),
                        cameraMovement = obj.optString("cameraMovement", "Slow Push In").take(120),
                        lighting = obj.optString("lighting", "Soft twilight glow").take(200),
                        durationSec = obj.optLong("durationSec", 10L).coerceIn(4L, 30L),
                        narration = obj.optString("narration").take(2500),
                        dialogue = obj.optString("dialogue", "").take(1500),
                        asmrSounds = asmrList,
                        transitionType = obj.optString("transitionType", "Crossfade").take(80),
                        imagePrompt = obj.optString("imagePrompt").take(2000),
                        visualStatus = SceneVisualStatus.PENDING.wireValue
                    )
                )
            }
        }

        if (scenes.isEmpty()) {
            throw IllegalStateException("AI did not return any storyboard scenes.")
        }

        return StoryAnalysisOutput(
            title = title,
            visualMood = visualMood,
            musicMood = musicMood,
            assets = assets,
            scenes = scenes
        )
    }

    suspend fun generateArtworkToFile(
        prompt: String,
        aspectRatio: AspectRatioOption,
        folderName: String,
        fileName: String
    ): File = withContext(Dispatchers.IO) {
        val model = createImageModel(aspectRatio)
        val styledPrompt = buildString {
            append("Original cozy hand-painted Japanese watercolor and gouache animation film still. ")
            append("Soft atmospheric cinematic lighting, expressive peaceful brushwork, crisp natural colors, ")
            append("no text, no letters, no watermark, no border, no copyrighted characters. ")
            append(prompt.trim())
        }

        val bitmap: Bitmap = withTimeout(IMAGE_TIMEOUT_MS) {
            val response = model.generateContent(styledPrompt)
            response.candidates.firstOrNull()
                ?.content?.parts
                ?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
                ?.image
                ?: throw IllegalStateException("No artwork was returned by gemini-nano-banana-2.1.")
        }

        val dir = File(context.filesDir, "kaze_media/$folderName").apply { mkdirs() }
        val outFile = File(dir, "$fileName.png")
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 92, stream)
        }
        outFile
    }
}
