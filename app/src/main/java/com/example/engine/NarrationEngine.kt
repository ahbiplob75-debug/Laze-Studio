package com.example.engine

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.core.SUPPORTED_LANGUAGES
import com.example.core.VOICE_PROFILES
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

class NarrationEngine(private val context: Context) {

    private var tts: TextToSpeech? = null
    @Volatile
    private var ready = false

    private suspend fun ensureInitialized(): TextToSpeech? = withContext(Dispatchers.Main) {
        if (ready && tts != null) return@withContext tts
        withTimeoutOrNull(5_000L) {
            suspendCancellableCoroutine { cont ->
                var engineRef: TextToSpeech? = null
                engineRef = TextToSpeech(context.applicationContext) { status ->
                    ready = (status == TextToSpeech.SUCCESS)
                    tts = engineRef
                    if (cont.isActive) {
                        cont.resume(if (ready) engineRef else null)
                    }
                }
            }
        }
    }

    private fun configureVoice(engine: TextToSpeech, languageCode: String, voiceProfileLabel: String) {
        val langTag = SUPPORTED_LANGUAGES.firstOrNull { it.code == languageCode }?.ttsTag ?: "en-US"
        val locale = Locale.forLanguageTag(langTag)
        val availability = engine.isLanguageAvailable(locale)
        if (availability >= TextToSpeech.LANG_AVAILABLE) {
            engine.language = locale
        } else {
            engine.language = Locale.US
        }
        val profile = VOICE_PROFILES.firstOrNull { it.label == voiceProfileLabel } ?: VOICE_PROFILES.first()
        engine.setPitch(profile.pitch)
        engine.setSpeechRate(profile.rate)
    }

    suspend fun speakPreview(
        text: String,
        languageCode: String,
        voiceProfileLabel: String
    ): Boolean {
        val engine = ensureInitialized() ?: return false
        return withContext(Dispatchers.Main) {
            configureVoice(engine, languageCode, voiceProfileLabel)
            val result = engine.speak(text.take(600), TextToSpeech.QUEUE_FLUSH, null, "preview_${UUID.randomUUID()}")
            result == TextToSpeech.SUCCESS
        }
    }

    fun stopPreview() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    suspend fun synthesizeToWav(
        text: String,
        languageCode: String,
        voiceProfileLabel: String,
        projectId: String,
        sceneNumber: Long
    ): File? = withContext(Dispatchers.IO) {
        if (text.isBlank()) return@withContext null
        val engine = ensureInitialized() ?: return@withContext null
        val dir = File(context.filesDir, "kaze_media/$projectId/narration").apply { mkdirs() }
        val outFile = File(dir, "scene_${sceneNumber}_voice.wav")
        val utteranceId = "nar_${projectId}_${sceneNumber}_${System.currentTimeMillis()}"

        val ok = withTimeoutOrNull(25_000L) {
            suspendCancellableCoroutine<Boolean> { cont ->
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) {
                        if (id == utteranceId && cont.isActive) cont.resume(true)
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        if (id == utteranceId && cont.isActive) cont.resume(false)
                    }
                    override fun onError(id: String?, errorCode: Int) {
                        if (id == utteranceId && cont.isActive) cont.resume(false)
                    }
                })
                configureVoice(engine, languageCode, voiceProfileLabel)
                val res = engine.synthesizeToFile(text.take(2000), Bundle(), outFile, utteranceId)
                if (res != TextToSpeech.SUCCESS && cont.isActive) cont.resume(false)
            }
        } ?: false

        if (ok && outFile.exists() && outFile.length() > 100) outFile else null
    }

    fun release() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        ready = false
    }
}
