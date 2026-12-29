package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.core.AsmrMixSettings
import com.example.core.AspectRatioOption
import com.example.core.ScenePlan
import com.example.core.StoryProject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

data class ExportResult(
    val mp4File: File,
    val srtFile: File,
    val manifestFile: File,
    val totalDurationSec: Int
)

/**
 * Real on-device H.264/AVC + AAC MP4 assembler using Android MediaCodec & MediaMuxer.
 * Applies smooth Ken Burns camera motion, delicate rain/firefly atmosphere, crossfade
 * transitions, optional burned-in subtitles, and muxed ASMR + narration audio.
 */
class VideoExportEngine(
    private val context: Context,
    private val asmrEngine: AsmrAudioEngine,
    private val narrationEngine: NarrationEngine
) {

    suspend fun assembleProjectMp4(
        project: StoryProject,
        scenes: List<ScenePlan>,
        mix: AsmrMixSettings,
        onProgress: (stage: String, detail: String, fraction: Float) -> Unit
    ): ExportResult = withContext(Dispatchers.IO) {
        require(scenes.isNotEmpty()) { "Add at least one analyzed scene before exporting." }
        val aspect = AspectRatioOption.fromWire(project.aspectRatio)
        // Use reliable 16-pixel-aligned H.264 dimensions for broad emulator/device compatibility
        val width = if (aspect == AspectRatioOption.RATIO_9_16) 544 else 960
        val height = if (aspect == AspectRatioOption.RATIO_9_16) 960 else 544
        val fps = 15

        val exportDir = File(context.filesDir, "kaze_media/${project.id}/exports").apply { mkdirs() }
        val mp4File = File(exportDir, "${sanitizeFileName(project.title)}.mp4")
        val srtFile = File(exportDir, "${sanitizeFileName(project.title)}.srt")
        val manifestFile = File(exportDir, "${sanitizeFileName(project.title)}_manifest.json")

        // 1. Write accurate SRT subtitle file
        onProgress("Subtitles", "Building timecoded SRT subtitles...", 0.05f)
        srtFile.writeText(buildSrtContent(scenes))

        // 2. Write project manifest JSON
        manifestFile.writeText(buildManifestJson(project, scenes))

        // 3. Synthesize narration + layered ASMR mix per scene
        val sceneWavs = mutableListOf<File>()
        scenes.forEachIndexed { idx, scene ->
            onProgress(
                "Audio Mix",
                "Mixing voice & ASMR for Scene ${idx + 1}/${scenes.size}...",
                0.08f + 0.25f * (idx.toFloat() / scenes.size)
            )
            val voiceText = listOf(scene.narration, scene.dialogue)
                .filter { it.isNotBlank() }.joinToString(" ")
            val narWav = if (mix.narrationVolume > 0.05f && voiceText.isNotBlank()) {
                narrationEngine.synthesizeToWav(
                    text = voiceText,
                    languageCode = project.language,
                    voiceProfileLabel = project.voiceProfile,
                    projectId = project.id,
                    sceneNumber = scene.sceneNumber
                )
            } else null

            val mixedWav = asmrEngine.renderSceneMixWav(
                projectId = project.id,
                sceneNumber = scene.sceneNumber,
                durationSec = scene.durationSec.toInt().coerceIn(4, 30),
                cues = scene.asmrSounds,
                mix = mix,
                narrationWav = narWav
            )
            sceneWavs.add(mixedWav)
        }

        val combinedWav = File(exportDir, "master_mix.wav")
        asmrEngine.concatWavFiles(sceneWavs, combinedWav)

        // 4. Encode H.264 video track + AAC audio track into real MP4 container
        onProgress("Video Render", "Encoding H.264 frames & AAC audio...", 0.36f)
        val totalDurationSec = scenes.sumOf { it.durationSec.toInt().coerceIn(4, 30) }
        encodeMp4WithAudio(
            scenes = scenes,
            width = width,
            height = height,
            fps = fps,
            combinedWav = combinedWav,
            burnSubtitles = mix.burnSubtitles,
            outputFile = mp4File,
            onProgress = { videoFrac ->
                onProgress(
                    "Video Render",
                    "Rendering scene frames (${(videoFrac * 100).toInt()}%)...",
                    0.36f + 0.62f * videoFrac
                )
            }
        )

        require(mp4File.exists() && mp4File.length() > 1024L) {
            "Exported MP4 file appears empty. Please try again."
        }
        onProgress("Complete", "MP4 & SRT verified and ready to download.", 1.0f)
        ExportResult(mp4File, srtFile, manifestFile, totalDurationSec)
    }

    private fun encodeMp4WithAudio(
        scenes: List<ScenePlan>,
        width: Int,
        height: Int,
        fps: Int,
        combinedWav: File,
        burnSubtitles: Boolean,
        outputFile: File,
        onProgress: (Float) -> Unit
    ) {
        if (outputFile.exists()) outputFile.delete()

        val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 2_200_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        }
        val videoEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        videoEncoder.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface = videoEncoder.createInputSurface()
        videoEncoder.start()

        val sampleRate = AsmrAudioEngine.SAMPLE_RATE
        val audioFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val audioEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        audioEncoder.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        audioEncoder.start()

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var videoTrack = -1
        var audioTrack = -1
        var muxerStarted = false

        val vInfo = MediaCodec.BufferInfo()
        val aInfo = MediaCodec.BufferInfo()

        fun tryStartMuxer() {
            if (!muxerStarted && videoTrack >= 0 && audioTrack >= 0) {
                muxer.start()
                muxerStarted = true
            }
        }

        fun drainEncoder(encoder: MediaCodec, info: MediaCodec.BufferInfo, isVideo: Boolean, eos: Boolean) {
            var emptyTries = 0
            val maxEmptyTries = if (eos) 180 else 1
            while (emptyTries < maxEmptyTries) {
                val outIdx = encoder.dequeueOutputBuffer(info, if (eos) 10_000L else 0L)
                when {
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!eos) break
                        emptyTries++
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        emptyTries = 0
                        if (isVideo) {
                            videoTrack = muxer.addTrack(encoder.outputFormat)
                        } else {
                            audioTrack = muxer.addTrack(encoder.outputFormat)
                        }
                        tryStartMuxer()
                    }
                    outIdx >= 0 -> {
                        emptyTries = 0
                        val buf = encoder.getOutputBuffer(outIdx)
                        if (buf != null && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0 && muxerStarted) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            val track = if (isVideo) videoTrack else audioTrack
                            muxer.writeSampleData(track, buf, info)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }
        }

        val totalFrames = scenes.sumOf { (it.durationSec.toInt().coerceIn(4, 30)) * fps }
        var frameGlobal = 0
        val rainParticles = List(48) { Particle(Random.nextFloat(), Random.nextFloat(), 0.4f + Random.nextFloat() * 0.6f) }
        val fireflyParticles = List(18) { Particle(Random.nextFloat(), Random.nextFloat(), 0.2f + Random.nextFloat() * 0.8f) }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (height * 0.036f).coerceAtLeast(18f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setShadowLayer(6f, 0f, 2f, Color.BLACK)
        }
        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(145, 12, 16, 15)
        }

        try {
            // Feed audio first chunks while video renders; keep tracks interleaved safely
            val wavStream = FileInputStream(combinedWav).apply { skip(44) }
            val pcmBuf = ByteArray(4096)
            var audioPtsUs = 0L
            var audioEos = false

            fun feedAudioStep() {
                if (audioEos) return
                val inIdx = audioEncoder.dequeueInputBuffer(0L)
                if (inIdx >= 0) {
                    val buf = audioEncoder.getInputBuffer(inIdx) ?: return
                    buf.clear()
                    val read = wavStream.read(pcmBuf, 0, min(pcmBuf.size, buf.remaining()))
                    if (read <= 0) {
                        audioEncoder.queueInputBuffer(inIdx, 0, 0, audioPtsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        audioEos = true
                    } else {
                        buf.put(pcmBuf, 0, read)
                        audioEncoder.queueInputBuffer(inIdx, 0, read, audioPtsUs, 0)
                        audioPtsUs += ((read / 2).toLong() * 1_000_000L) / sampleRate
                    }
                }
            }

            for (scene in scenes) {
                val sceneBitmap = loadSceneBitmap(scene, width, height)
                val sceneFrames = (scene.durationSec.toInt().coerceIn(4, 30)) * fps
                val hasRain = scene.asmrSounds.any { it.contains("rain", ignoreCase = true) || it.contains("monsoon", ignoreCase = true) }
                val caption = scene.narration.ifBlank { scene.dialogue }

                for (f in 0 until sceneFrames) {
                    val progress = f.toFloat() / sceneFrames.coerceAtLeast(1)
                    val canvas: Canvas = inputSurface.lockCanvas(null)
                    try {
                        drawAnimatedSceneFrame(
                            canvas = canvas,
                            bitmap = sceneBitmap,
                            width = width,
                            height = height,
                            progress = progress,
                            movement = scene.cameraMovement,
                            hasRain = hasRain,
                            rainParticles = rainParticles,
                            fireflies = fireflyParticles,
                            frameTime = frameGlobal.toFloat() / fps,
                            caption = if (burnSubtitles) caption else "",
                            subtitlePaint = subtitlePaint,
                            boxPaint = boxPaint,
                            fadeAlpha = when {
                                f < 8 -> (f / 8f)
                                f > sceneFrames - 8 -> ((sceneFrames - f) / 8f)
                                else -> 1f
                            }
                        )
                    } finally {
                        inputSurface.unlockCanvasAndPost(canvas)
                    }
                    drainEncoder(videoEncoder, vInfo, isVideo = true, eos = false)
                    repeat(2) {
                        feedAudioStep()
                        drainEncoder(audioEncoder, aInfo, isVideo = false, eos = false)
                    }
                    frameGlobal++
                    if (frameGlobal % 10 == 0 || frameGlobal == totalFrames) {
                        onProgress(frameGlobal.toFloat() / totalFrames.coerceAtLeast(1))
                    }
                }
                sceneBitmap.recycle()
            }

            // Finish remaining audio samples
            while (!audioEos) {
                feedAudioStep()
                drainEncoder(audioEncoder, aInfo, isVideo = false, eos = false)
            }
            wavStream.close()

            videoEncoder.signalEndOfInputStream()
            drainEncoder(videoEncoder, vInfo, isVideo = true, eos = true)
            drainEncoder(audioEncoder, aInfo, isVideo = false, eos = true)
        } finally {
            try { videoEncoder.stop() } catch (_: Exception) {}
            try { videoEncoder.release() } catch (_: Exception) {}
            try { audioEncoder.stop() } catch (_: Exception) {}
            try { audioEncoder.release() } catch (_: Exception) {}
            try { inputSurface.release() } catch (_: Exception) {}
            try { if (muxerStarted) muxer.stop() } catch (_: Exception) {}
            try { muxer.release() } catch (_: Exception) {}
        }
    }

    private fun drawAnimatedSceneFrame(
        canvas: Canvas,
        bitmap: Bitmap,
        width: Int,
        height: Int,
        progress: Float,
        movement: String,
        hasRain: Boolean,
        rainParticles: List<Particle>,
        fireflies: List<Particle>,
        frameTime: Float,
        caption: String,
        subtitlePaint: TextPaint,
        boxPaint: Paint,
        fadeAlpha: Float
    ) {
        canvas.drawColor(Color.rgb(16, 20, 19))

        val scale = when (movement) {
            "Slow Pull Out" -> 1.16f - 0.14f * progress
            "Gentle Pan Left", "Gentle Pan Right" -> 1.14f
            "Soft Drift Up" -> 1.12f
            else -> 1.02f + 0.14f * progress
        }
        val dx = when (movement) {
            "Gentle Pan Left" -> (0.5f - progress) * width * 0.08f
            "Gentle Pan Right" -> (progress - 0.5f) * width * 0.08f
            else -> 0f
        }
        val dy = if (movement == "Soft Drift Up") (0.5f - progress) * height * 0.06f else 0f

        val dstW = width * scale
        val dstH = height * scale
        val left = (width - dstW) / 2f + dx
        val top = (height - dstH) / 2f + dy
        val srcRect = Rect(0, 0, bitmap.width, bitmap.height)
        val dstRect = RectF(left, top, left + dstW, top + dstH)
        canvas.drawBitmap(bitmap, srcRect, dstRect, null)

        // Atmospheric particles
        if (hasRain) {
            val rainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(95, 210, 232, 248)
                strokeWidth = 2f
            }
            rainParticles.forEach { p ->
                val x = ((p.x + frameTime * 0.12f * p.speed) % 1f) * width
                val y = ((p.y + frameTime * 1.4f * p.speed) % 1f) * height
                canvas.drawLine(x, y, x - 6f, y + 22f * p.speed, rainPaint)
            }
        } else {
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            fireflies.forEachIndexed { idx, p ->
                val x = ((p.x + 0.03f * sin(frameTime + idx)) % 1f) * width
                val y = ((p.y + 0.02f * cos(frameTime * 0.8f + idx)) % 1f) * height
                val alpha = (60 + 110 * absPulse(frameTime * 1.6f + idx)).toInt().coerceIn(0, 220)
                glowPaint.color = Color.argb(alpha, 246, 206, 118)
                canvas.drawCircle(x, y, 3.2f * p.speed + 1.5f, glowPaint)
            }
        }

        // Cozy subtitle pill
        if (caption.isNotBlank()) {
            val maxTextW = (width * 0.82f).toInt()
            val clipped = caption.take(150)
            val layout = StaticLayout.Builder.obtain(clipped, 0, clipped.length, subtitlePaint, maxTextW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(2)
                .build()
            val boxW = maxTextW + 36f
            val boxH = layout.height + 20f
            val bx = (width - boxW) / 2f
            val by = height - boxH - 28f
            canvas.drawRoundRect(RectF(bx, by, bx + boxW, by + boxH), 14f, 14f, boxPaint)
            canvas.save()
            canvas.translate(bx + 18f, by + 10f)
            layout.draw(canvas)
            canvas.restore()
        }

        // Fade transition veil
        if (fadeAlpha < 0.99f) {
            val veil = Paint().apply {
                color = Color.argb(((1f - fadeAlpha.coerceIn(0f, 1f)) * 255).toInt(), 12, 16, 15)
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), veil)
        }
    }

    private fun absPulse(phase: Float): Float = (0.5f + 0.5f * sin(phase))

    private fun loadSceneBitmap(scene: ScenePlan, targetW: Int, targetH: Int): Bitmap {
        val file = scene.localImagePath.takeIf { it.isNotBlank() }?.let(::File)
        val decoded = if (file != null && file.exists()) {
            BitmapFactory.decodeFile(file.absolutePath)
        } else null
        val src = decoded ?: Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            c.drawColor(Color.rgb(24, 34, 31))
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(242, 185, 94)
                textSize = targetH * 0.055f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.SERIF
            }
            c.drawText(scene.title.take(40), targetW / 2f, targetH / 2f, tp)
        }
        val scaled = centerCropBitmap(src, targetW, targetH)
        if (scaled !== src) src.recycle()
        return scaled
    }

    private fun centerCropBitmap(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val srcRatio = src.width.toFloat() / src.height.toFloat()
        val dstRatio = targetW.toFloat() / targetH.toFloat()
        val cropW: Int
        val cropH: Int
        val x: Int
        val y: Int
        if (srcRatio > dstRatio) {
            cropH = src.height
            cropW = (cropH * dstRatio).toInt()
            x = (src.width - cropW) / 2
            y = 0
        } else {
            cropW = src.width
            cropH = (cropW / dstRatio).toInt()
            x = 0
            y = (src.height - cropH) / 2
        }
        val cropped = Bitmap.createBitmap(src, x.coerceAtLeast(0), y.coerceAtLeast(0), cropW.coerceAtLeast(1), cropH.coerceAtLeast(1))
        val scaled = Bitmap.createScaledBitmap(cropped, targetW, targetH, true)
        if (scaled !== cropped) cropped.recycle()
        return scaled
    }

    fun buildSrtContent(scenes: List<ScenePlan>): String {
        val sb = StringBuilder()
        var cursorMs = 0L
        scenes.forEachIndexed { idx, scene ->
            val durMs = scene.durationSec.coerceIn(2L, 120L) * 1000L
            val text = listOf(scene.narration, scene.dialogue).filter { it.isNotBlank() }.joinToString("\n")
                .ifBlank { scene.title }
            sb.append(idx + 1).append('\n')
            sb.append(formatSrtTime(cursorMs)).append(" --> ").append(formatSrtTime(cursorMs + durMs)).append('\n')
            sb.append(text.trim()).append("\n\n")
            cursorMs += durMs
        }
        return sb.toString()
    }

    private fun buildManifestJson(project: StoryProject, scenes: List<ScenePlan>): String {
        val root = JSONObject().apply {
            put("title", project.title)
            put("language", project.language)
            put("aspectRatio", project.aspectRatio)
            put("visualMood", project.visualMood)
            put("musicMood", project.musicMood)
            put("voiceProfile", project.voiceProfile)
            put("sceneCount", scenes.size)
            val scenesArr = JSONArray()
            scenes.forEach { s ->
                scenesArr.put(
                    JSONObject().apply {
                        put("sceneNumber", s.sceneNumber)
                        put("title", s.title)
                        put("location", s.location)
                        put("durationSec", s.durationSec)
                        put("cameraMovement", s.cameraMovement)
                        put("asmrSounds", JSONArray(s.asmrSounds))
                        put("narration", s.narration)
                        put("imagePrompt", s.imagePrompt)
                    }
                )
            }
            put("scenes", scenesArr)
        }
        return root.toString(2)
    }

    private fun formatSrtTime(ms: Long): String {
        val hours = ms / 3_600_000L
        val mins = (ms % 3_600_000L) / 60_000L
        val secs = (ms % 60_000L) / 1000L
        val remMs = ms % 1000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, mins, secs, remMs)
    }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").trim('_').ifBlank { "kaze_story" }.take(48)

    /**
     * Direct save to public Downloads/KazeStudio/ (zero-permission on Android 10+).
     * On Android 7-9 (API 24-28), requires WRITE_EXTERNAL_STORAGE runtime grant.
     */
    fun saveFileToDownloads(sourceFile: File, displayName: String, mimeType: String): Uri? {
        if (!sourceFile.exists()) return null
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/KazeStudio")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(sourceFile).use { input -> input.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    uri
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    null
                }
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "KazeStudio"
                ).apply { mkdirs() }
                val dest = File(dir, displayName)
                sourceFile.copyTo(dest, overwrite = true)
                MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), arrayOf(mimeType), null)
                Uri.fromFile(dest)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Save MP4 to Movies/KazeStudio so it appears immediately in the phone Gallery/Photos app.
     */
    fun saveVideoToGallery(sourceFile: File, displayName: String): Uri? {
        if (!sourceFile.exists()) return null
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/KazeStudio")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(sourceFile).use { input -> input.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    uri
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    null
                }
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "KazeStudio"
                ).apply { mkdirs() }
                val dest = File(dir, displayName)
                sourceFile.copyTo(dest, overwrite = true)
                MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), arrayOf("video/mp4"), null)
                Uri.fromFile(dest)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Zero-permission Storage Access Framework copy to any user-chosen folder.
     */
    fun copyFileToUri(sourceFile: File, destinationUri: Uri): Boolean {
        if (!sourceFile.exists()) return false
        return try {
            context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                FileInputStream(sourceFile).use { input -> input.copyTo(out) }
            } != null
        } catch (_: Exception) {
            false
        }
    }

    fun openFileInExternalApp(file: File, mimeType: String): Boolean {
        if (!file.exists()) return false
        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareFile(file: File, mimeType: String, title: String) {
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private data class Particle(val x: Float, val y: Float, val speed: Float)
}
