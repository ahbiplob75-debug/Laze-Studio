package com.example.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.core.AsmrMixSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Procedural DSP ASMR soundscape synthesizer and real-time WAV audio mixer.
 * Generates original copyright-free ambient layers (rain, wind/leaves, river flow,
 * crickets, fireplace crackle, soft pentatonic warm pad) and mixes them cleanly with
 * narration WAV files at 44.1 kHz / 16-bit mono PCM.
 */
class AsmrAudioEngine(private val context: Context) {

    companion object {
        const val SAMPLE_RATE = 44100
    }

    @Volatile
    private var previewRunning = false
    private var previewThread: Thread? = null
    private var activeTrack: AudioTrack? = null

    fun startLivePreview(mix: AsmrMixSettings, cues: List<String> = emptyList()) {
        stopLivePreview()
        previewRunning = true
        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        activeTrack = track
        track.play()

        val state = SynthState(cues)
        previewThread = Thread {
            val chunkSize = 2048
            val pcm = ShortArray(chunkSize)
            var frameIndex = 0L
            while (previewRunning) {
                for (i in 0 until chunkSize) {
                    val sample = state.nextSample(frameIndex++, mix)
                    pcm[i] = (sample.coerceIn(-0.98f, 0.98f) * 32767f).toInt().toShort()
                }
                if (previewRunning) {
                    try {
                        track.write(pcm, 0, chunkSize)
                    } catch (_: Exception) {
                        break
                    }
                }
            }
            try {
                track.stop()
                track.release()
            } catch (_: Exception) {
            }
        }.apply {
            isDaemon = true
            name = "KazeAsmrPreview"
            start()
        }
    }

    fun stopLivePreview() {
        previewRunning = false
        try {
            previewThread?.join(250)
        } catch (_: Exception) {
        }
        previewThread = null
        activeTrack = null
    }

    suspend fun renderSceneMixWav(
        projectId: String,
        sceneNumber: Long,
        durationSec: Int,
        cues: List<String>,
        mix: AsmrMixSettings,
        narrationWav: File?
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "kaze_media/$projectId/audio").apply { mkdirs() }
        val outFile = File(dir, "scene_${sceneNumber}_mix.wav")
        val totalSamples = (durationSec.coerceIn(2, 60)) * SAMPLE_RATE
        val narrationSamples = narrationWav?.takeIf { it.exists() && it.length() > 44 }
            ?.let { readWavMonoResampled(it, SAMPLE_RATE) }

        val state = SynthState(cues)
        val fadeSamples = (SAMPLE_RATE * 0.45f).toInt()
        val hasSpeech = narrationSamples != null && narrationSamples.isNotEmpty()
        val duckFactor = if (hasSpeech) 0.58f else 1.0f

        FileOutputStream(outFile).use { fos ->
            val dos = DataOutputStream(fos)
            writeWavHeader(dos, totalSamples * 2, SAMPLE_RATE, 1, 16)
            val byteBuf = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN)

            for (i in 0 until totalSamples) {
                val amb = state.nextSample(i.toLong(), mix) * duckFactor
                val speech = if (narrationSamples != null && i >= SAMPLE_RATE / 3) {
                    val sIdx = i - SAMPLE_RATE / 3
                    if (sIdx < narrationSamples.size) {
                        narrationSamples[sIdx] * mix.narrationVolume
                    } else 0f
                } else 0f

                val envIn = if (i < fadeSamples) i.toFloat() / fadeSamples else 1f
                val envOut = if (i > totalSamples - fadeSamples) {
                    (totalSamples - i).toFloat() / fadeSamples
                } else 1f
                val mixed = ((amb + speech) * envIn * envOut).coerceIn(-0.96f, 0.96f)
                byteBuf.putShort((mixed * 32767f).toInt().toShort())
                if (!byteBuf.hasRemaining()) {
                    dos.write(byteBuf.array())
                    byteBuf.clear()
                }
            }
            if (byteBuf.position() > 0) {
                dos.write(byteBuf.array(), 0, byteBuf.position())
            }
            dos.flush()
        }
        outFile
    }

    suspend fun concatWavFiles(wavFiles: List<File>, outputFile: File): File =
        withContext(Dispatchers.IO) {
            val valid = wavFiles.filter { it.exists() && it.length() > 44 }
            var totalDataBytes = 0
            FileOutputStream(outputFile).use { fos ->
                val dos = DataOutputStream(fos)
                writeWavHeader(dos, 0, SAMPLE_RATE, 1, 16)
                val buf = ByteArray(8192)
                for (wav in valid) {
                    FileInputStream(wav).use { fis ->
                        fis.skip(44)
                        while (true) {
                            val n = fis.read(buf)
                            if (n <= 0) break
                            dos.write(buf, 0, n)
                            totalDataBytes += n
                        }
                    }
                }
                dos.flush()
            }
            RandomAccessFile(outputFile, "rw").use { raf ->
                raf.seek(4)
                raf.write(intToLittleEndian(36 + totalDataBytes))
                raf.seek(40)
                raf.write(intToLittleEndian(totalDataBytes))
            }
            outputFile
        }

    private fun readWavMonoResampled(file: File, targetRate: Int): FloatArray? = try {
        val bytes = file.readBytes()
        if (bytes.size < 44) null else {
            val header = ByteBuffer.wrap(bytes, 0, 44).order(ByteOrder.LITTLE_ENDIAN)
            val channels = header.getShort(22).toInt().coerceAtLeast(1)
            val srcRate = header.getInt(24).coerceAtLeast(8000)
            val bits = header.getShort(34).toInt().coerceAtLeast(8)
            var dataOffset = 12
            var dataSize = bytes.size - 44
            while (dataOffset + 8 < bytes.size) {
                val id = String(bytes, dataOffset, 4, Charsets.US_ASCII)
                val chunkLen = ByteBuffer.wrap(bytes, dataOffset + 4, 4)
                    .order(ByteOrder.LITTLE_ENDIAN).int
                if (id == "data") {
                    dataOffset += 8
                    dataSize = min(chunkLen, bytes.size - dataOffset)
                    break
                }
                dataOffset += 8 + chunkLen
            }
            val bytesPerSample = (bits / 8).coerceAtLeast(1)
            val frameBytes = bytesPerSample * channels
            val srcFrames = (dataSize / frameBytes).coerceAtLeast(0)
            val src = FloatArray(srcFrames)
            for (i in 0 until srcFrames) {
                val pos = dataOffset + i * frameBytes
                src[i] = if (bytesPerSample == 2 && pos + 1 < bytes.size) {
                    val s = ((bytes[pos + 1].toInt() shl 8) or (bytes[pos].toInt() and 0xFF)).toShort()
                    s / 32768f
                } else {
                    ((bytes[pos].toInt() and 0xFF) - 128) / 128f
                }
            }
            if (srcRate == targetRate || src.isEmpty()) {
                src
            } else {
                val ratio = srcRate.toDouble() / targetRate.toDouble()
                val outLen = (src.size / ratio).toInt()
                FloatArray(outLen) { i ->
                    val idx = (i * ratio).toInt().coerceIn(0, src.lastIndex)
                    src[idx]
                }
            }
        }
    } catch (_: Exception) {
        null
    }

    private fun writeWavHeader(
        out: DataOutputStream,
        dataLength: Int,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ) {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        out.writeBytes("RIFF")
        out.write(intToLittleEndian(36 + dataLength))
        out.writeBytes("WAVE")
        out.writeBytes("fmt ")
        out.write(intToLittleEndian(16))
        out.write(shortToLittleEndian(1)) // PCM
        out.write(shortToLittleEndian(channels.toShort()))
        out.write(intToLittleEndian(sampleRate))
        out.write(intToLittleEndian(byteRate))
        out.write(shortToLittleEndian(blockAlign.toShort()))
        out.write(shortToLittleEndian(bitsPerSample.toShort()))
        out.writeBytes("data")
        out.write(intToLittleEndian(dataLength))
    }

    private fun intToLittleEndian(v: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()

    private fun shortToLittleEndian(v: Short): ByteArray =
        ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v).array()

    private class SynthState(cues: List<String>) {
        private val joined = cues.joinToString(" ").lowercase()
        private val hasRain = joined.isEmpty() || "rain" in joined || "monsoon" in joined || "water" in joined || "drip" in joined
        private val hasNature = joined.isEmpty() || "wind" in joined || "bird" in joined || "leaf" in joined || "river" in joined || "cricket" in joined || "night" in joined
        private val hasFire = "tea" in joined || "cook" in joined || "fire" in joined || "boil" in joined || "kettle" in joined || "fry" in joined || "chop" in joined
        private val rng = Random(42)

        private var lpRain = 0f
        private var lpPink0 = 0f
        private var lpPink1 = 0f
        private var windFilter = 0f
        private var crackleEnv = 0f
        private var dropletEnv = 0f
        private val chordFreqs = doubleArrayOf(220.0, 261.63, 329.63, 392.0) // Am7 warm cozy pad

        fun nextSample(frame: Long, mix: AsmrMixSettings): Float {
            val t = frame.toDouble() / SAMPLE_RATE.toDouble()
            val white = rng.nextFloat() * 2f - 1f

            // Soft pink/filtered rain + occasional delicate droplet tap
            lpPink0 = 0.996f * lpPink0 + 0.045f * white
            lpPink1 = 0.92f * lpPink1 + 0.08f * lpPink0
            lpRain = 0.78f * lpRain + 0.22f * white
            if (rng.nextFloat() < 0.00055f) dropletEnv = 0.35f + rng.nextFloat() * 0.35f
            dropletEnv *= 0.992f
            val rainSig = (lpPink1 * 1.15f + lpRain * 0.14f + sin(t * 2.0 * PI * 1400.0).toFloat() * dropletEnv * 0.08f) *
                (if (hasRain) mix.rainVolume else mix.rainVolume * 0.35f)

            // Wind & gentle night crickets
            val breezeMod = (0.45 + 0.55 * sin(t * 0.35) * cos(t * 0.17)).toFloat()
            windFilter = 0.975f * windFilter + 0.025f * lpPink0
            val cricketGate = if (sin(t * 2.0 * PI * 2.2) > 0.65 && sin(t * 2.0 * PI * 0.35) > -0.1) 1f else 0f
            val cricket = sin(t * 2.0 * PI * 4120.0).toFloat() * cricketGate * 0.015f
            val natureSig = (windFilter * breezeMod * 1.4f + cricket) *
                (if (hasNature) mix.natureVolume else mix.natureVolume * 0.45f)

            // Hearth crackle / tea kettle warm simmer
            if (rng.nextFloat() < 0.0008f) crackleEnv = 0.5f + rng.nextFloat() * 0.5f
            crackleEnv *= 0.972f
            val hearthSig = (white * crackleEnv * 0.38f + lpPink0 * 0.25f) *
                (if (hasFire) mix.fireCookingVolume else mix.fireCookingVolume * 0.25f)

            // Warm soft pentatonic pad (breathing swell)
            var pad = 0f
            val swell = (0.65 + 0.35 * sin(t * 0.42)).toFloat()
            for (k in chordFreqs.indices) {
                val detune = chordFreqs[k] * (1.0 + 0.002 * sin(t * 0.25 + k))
                pad += sin(2.0 * PI * detune * t).toFloat() * 0.10f
            }
            val musicSig = pad * swell * mix.musicPadVolume

            return (rainSig + natureSig + hearthSig + musicSig) * 0.55f
        }
    }
}
