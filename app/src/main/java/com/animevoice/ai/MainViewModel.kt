package com.animevoice.ai

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface EngineStatus {
    data object Unloaded : EngineStatus
    data object Loading : EngineStatus
    data class Ready(val sampleRate: Int) : EngineStatus
    data class Failed(val message: String) : EngineStatus
}

sealed interface GenState {
    data object Idle : GenState
    data class Running(val seconds: Float) : GenState
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    companion object {
        const val MAX_CHARS = 1000
        const val SPEED_MIN = 0.7f
        const val SPEED_MAX = 1.4f
        const val PITCH_MIN = 0.8f
        const val PITCH_MAX = 1.25f
    }

    private val repo = ModelRepository(app)
    val modelState: StateFlow<ModelState> = repo.state

    private val _engineStatus = MutableStateFlow<EngineStatus>(EngineStatus.Unloaded)
    val engineStatus: StateFlow<EngineStatus> = _engineStatus.asStateFlow()

    private val _genState = MutableStateFlow<GenState>(GenState.Idle)
    val genState: StateFlow<GenState> = _genState.asStateFlow()

    private val _clip = MutableStateFlow<GeneratedClip?>(null)
    val clip: StateFlow<GeneratedClip?> = _clip.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val player = AudioPlayer(viewModelScope)

    var selected by mutableStateOf(VoicePreset.presets.first())
        private set
    var text by mutableStateOf(VoicePreset.presets.first().sampleLine)
        private set
    var speed by mutableFloatStateOf(VoicePreset.presets.first().defaultSpeed)
        private set
    var pitch by mutableFloatStateOf(VoicePreset.presets.first().defaultPitch)
        private set

    @Volatile private var engine: TtsEngine? = null
    private var downloadJob: Job? = null
    private var generationJob: Job? = null

    init {
        if (repo.isInstalled()) loadEngine()
    }

    private fun say(message: String) {
        _events.tryEmit(message)
    }

    // ------------------------------------------------------------- inputs

    fun selectPreset(preset: VoicePreset) {
        val previousSample = selected.sampleLine
        selected = preset
        speed = preset.defaultSpeed
        pitch = preset.defaultPitch
        if (text.isBlank() || text == previousSample) text = preset.sampleLine
    }

    fun onTextChange(value: String) { text = value.take(MAX_CHARS) }
    fun onSpeedChange(value: Float) { speed = value.coerceIn(SPEED_MIN, SPEED_MAX) }
    fun onPitchChange(value: Float) { pitch = value.coerceIn(PITCH_MIN, PITCH_MAX) }
    fun resetTuning() { speed = selected.defaultSpeed; pitch = selected.defaultPitch }

    // ------------------------------------------------------------- model

    fun isMetered(): Boolean = NetworkUtils.isMetered(getApplication())

    fun startDownload() {
        if (downloadJob?.isActive == true) return
        if (!repo.hasCompleteArchive() && !NetworkUtils.isOnline(getApplication())) {
            say("No internet connection. Connect once to download the voice model.")
            return
        }
        downloadJob = viewModelScope.launch {
            repo.install()
            if (repo.state.value is ModelState.Ready) loadEngine()
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
    }

    fun retryEngine() {
        _engineStatus.value = EngineStatus.Unloaded
        loadEngine()
    }

    fun deleteModel() {
        downloadJob?.cancel()
        generationJob?.cancel()
        player.stop()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                engine?.close()
                engine = null
                repo.delete()
            }
            _engineStatus.value = EngineStatus.Unloaded
            _clip.value = null
            _genState.value = GenState.Idle
            say("Voice model removed.")
        }
    }

    private fun loadEngine() {
        if (engine != null || _engineStatus.value is EngineStatus.Loading) return
        _engineStatus.value = EngineStatus.Loading
        viewModelScope.launch {
            _engineStatus.value = withContext(Dispatchers.Default) {
                try {
                    val created = TtsEngine(repo.modelDir)
                    engine = created
                    EngineStatus.Ready(created.sampleRate)
                } catch (t: Throwable) {
                    EngineStatus.Failed(describeEngineError(t))
                }
            }
        }
    }

    private fun describeEngineError(t: Throwable): String = when (t) {
        is UnsatisfiedLinkError ->
            "The native speech library could not be loaded. This app supports arm64-v8a devices only."
        is OutOfMemoryError -> "Not enough memory to load the voice model. Close other apps and retry."
        is IllegalArgumentException ->
            "The voice model could not be loaded. The files may be damaged; try removing and downloading it again."
        else -> t.message ?: "The voice engine failed to start."
    }

    // ------------------------------------------------------------- generation

    fun generate() {
        if (generationJob?.isActive == true) return
        val currentEngine = engine
        if (currentEngine == null || _engineStatus.value !is EngineStatus.Ready) {
            say("The voice engine isn't ready yet.")
            return
        }
        val script = text.trim()
        if (script.isEmpty()) { say("Type some dialogue first."); return }
        if (script.none { it.isLetterOrDigit() }) { say("Add some words to speak - punctuation alone can't be voiced."); return }

        val preset = selected
        val speedValue = speed
        val pitchValue = pitch
        player.stop()
        _genState.value = GenState.Running(0f)

        generationJob = viewModelScope.launch {
            val started = SystemClock.elapsedRealtime()
            val ticker = launch {
                while (isActive) {
                    _genState.value = GenState.Running((SystemClock.elapsedRealtime() - started) / 1000f)
                    delay(250)
                }
            }
            try {
                val work = async(Dispatchers.Default) {
                    currentEngine.synthesize(
                        text = script,
                        speakerId = preset.speakerId,
                        speed = speedValue,
                        pitch = pitchValue,
                        voiceId = preset.id,
                        voiceName = preset.name,
                    )
                }
                val result = work.await()
                ticker.cancel()
                _clip.value = result
                _genState.value = GenState.Idle
                try {
                    player.play(result)
                } catch (e: Exception) {
                    say("Audio was generated but could not be played: ${e.message}")
                }
            } catch (e: CancellationException) {
                ticker.cancel()
                _genState.value = GenState.Idle
                say("Generation cancelled.")
                throw e
            } catch (t: Throwable) {
                ticker.cancel()
                _genState.value = GenState.Idle
                say("Generation failed: ${t.message ?: t.javaClass.simpleName}")
            }
        }
    }

    fun cancelGeneration() {
        generationJob?.cancel()
    }

    // ------------------------------------------------------------- playback / export

    fun togglePlayback() {
        val current = _clip.value ?: return
        try {
            when (player.state.value) {
                AudioPlayer.State.Idle -> player.play(current)
                AudioPlayer.State.Playing -> player.pause()
                AudioPlayer.State.Paused -> player.resume()
            }
        } catch (e: Exception) {
            say("Playback failed: ${e.message}")
        }
    }

    fun stopPlayback() = player.stop()

    fun suggestedFileName(): String {
        val voice = _clip.value?.voiceId ?: "voice"
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "animevoice_${voice}_$stamp.wav"
    }

    fun exportWav(uri: Uri) {
        val current = _clip.value ?: run { say("Generate some audio first."); return }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val stream = getApplication<Application>().contentResolver.openOutputStream(uri, "w")
                    ?: throw IOException("Could not open the destination file")
                stream.use { WavWriter.write(it, current.pcm, current.sampleRate) }
                say("WAV exported.")
            } catch (e: Exception) {
                say("Export failed: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    override fun onCleared() {
        player.release()
        generationJob?.cancel()
        // close() waits for any in-flight native generation (it stops quickly once cancelled).
        engine?.close()
        engine = null
        super.onCleared()
    }
}
