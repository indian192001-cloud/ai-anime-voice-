package com.animevoice.ai

import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import java.io.File

/**
 * Thin wrapper over sherpa-onnx OfflineTts configured for the Kokoro "kokoro-multi-lang-v1_0" package.
 * Everything is read from local files, so no network is needed once the model is on disk.
 */
class TtsEngine(modelDir: File) : AutoCloseable {
    private val lock = Any()
    private var tts: OfflineTts? = null

    val sampleRate: Int
    val numSpeakers: Int

    init {
        val dir = modelDir.absolutePath
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                kokoro = OfflineTtsKokoroModelConfig(
                    model = "$dir/model.onnx",
                    voices = "$dir/voices.bin",
                    tokens = "$dir/tokens.txt",
                    dataDir = "$dir/espeak-ng-data",
                    dictDir = "$dir/dict",
                    lexicon = "$dir/lexicon-us-en.txt,$dir/lexicon-zh.txt",
                ),
                numThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4),
                debug = false,
            ),
        )
        val engine = OfflineTts(config = config)
        tts = engine
        sampleRate = engine.sampleRate()
        numSpeakers = engine.numSpeakers()
    }

    /**
     * Generates speech with the plain (non-callback) generate call. sherpa-onnx's Kokoro has no pitch
     * control, so pitch is done by generating at speed/pitch and then resampling by pitch: the final
     * length follows [speed] and the pitch follows [pitch].
     */
    fun synthesize(
        text: String,
        speakerId: Int,
        speed: Float,
        pitch: Float,
        voiceId: String,
        voiceName: String,
    ): GeneratedClip = synchronized(lock) {
        val engine = tts ?: throw IllegalStateException("Voice engine is not loaded")
        require(speakerId in 0 until numSpeakers) { "Speaker $speakerId is not available in this model" }

        val generationSpeed = (speed / pitch).coerceIn(0.4f, 2.5f)
        val audio = engine.generate(text = text, sid = speakerId, speed = generationSpeed)
        val raw = audio.samples
        if (raw.isEmpty()) throw IllegalStateException("No audio was produced. Try different text.")

        val rate = if (audio.sampleRate > 0) audio.sampleRate else sampleRate
        val shifted = Pcm.resample(raw, pitch)
        GeneratedClip(
            pcm = Pcm.toPcm16(shifted, rate),
            sampleRate = rate,
            voiceId = voiceId,
            voiceName = voiceName,
            textPreview = text.trim().take(60),
        )
    }

    override fun close() {
        synchronized(lock) {
            tts?.release()
            tts = null
        }
    }
}
