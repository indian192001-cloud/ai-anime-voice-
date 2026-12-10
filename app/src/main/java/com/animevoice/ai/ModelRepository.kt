package com.animevoice.ai

import android.content.Context
import android.os.StatFs
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

/** The one model package this app uses (official sherpa-onnx release asset). */
object ModelSpec {
    const val NAME = "kokoro-multi-lang-v1_0"
    const val URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-multi-lang-v1_0.tar.bz2"

    /** Files sherpa-onnx needs for this package (see the official Kokoro docs). */
    val requiredFiles = listOf("model.onnx", "voices.bin", "tokens.txt", "lexicon-us-en.txt", "lexicon-zh.txt")
    const val ESPEAK_DIR = "espeak-ng-data"

    // The docs list model.onnx at 310 MB and voices.bin at 26 MB; use generous lower bounds.
    const val MIN_MODEL_BYTES = 200_000_000L
    const val MIN_VOICES_BYTES = 10_000_000L

    /** Free space needed for archive + extracted files (conservative estimate). */
    const val REQUIRED_FREE_BYTES = 1_200_000_000L
}

sealed interface ModelState {
    data object NotInstalled : ModelState
    data class Downloading(val bytes: Long, val total: Long, val bytesPerSecond: Long) : ModelState
    data class Extracting(val progress: Float) : ModelState
    data object Ready : ModelState
    data class Failed(val message: String) : ModelState
}

private class ModelException(message: String) : Exception(message)

/**
 * Downloads (resumable), extracts and stores the voice model on app-private storage so it is reused
 * on every launch without downloading again.
 */
class ModelRepository(context: Context) {
    private val baseDir: File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "voice-models").apply { mkdirs() }

    val modelDir = File(baseDir, ModelSpec.NAME)
    private val partFile = File(baseDir, "${ModelSpec.NAME}.tar.bz2.part")
    private val archiveFile = File(baseDir, "${ModelSpec.NAME}.tar.bz2")
    private val tempDir = File(baseDir, "${ModelSpec.NAME}.extracting")
    private val readyMarker = File(modelDir, ".ready")

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _state = MutableStateFlow<ModelState>(if (isInstalled()) ModelState.Ready else ModelState.NotInstalled)
    val state: StateFlow<ModelState> = _state.asStateFlow()

    fun isInstalled(): Boolean {
        if (!readyMarker.isFile) return false
        if (!File(modelDir, ModelSpec.ESPEAK_DIR).isDirectory) return false
        return ModelSpec.requiredFiles.all { File(modelDir, it).let { f -> f.isFile && f.length() > 0 } }
    }

    fun hasCompleteArchive(): Boolean = archiveFile.isFile && archiveFile.length() > 0

    /** Bytes of an interrupted download that will be resumed. */
    fun partialBytes(): Long = if (partFile.isFile) partFile.length() else 0L

    suspend fun install() = withContext(Dispatchers.IO) {
        try {
            if (!hasCompleteArchive()) {
                ensureFreeSpace()
                download()
            }
            extract()
            _state.value = ModelState.Ready
        } catch (e: CancellationException) {
            _state.value = ModelState.NotInstalled // partial download is kept for resume
            throw e
        } catch (e: Throwable) {
            _state.value = ModelState.Failed(describe(e))
        }
    }

    /** Removes the model and any partial downloads. Callers must close the TTS engine first. */
    fun delete() {
        modelDir.deleteRecursively()
        tempDir.deleteRecursively()
        partFile.delete()
        archiveFile.delete()
        _state.value = ModelState.NotInstalled
    }

    // ---------------------------------------------------------------- download

    private fun ensureFreeSpace() {
        val free = StatFs(baseDir.absolutePath).availableBytes
        val needed = ModelSpec.REQUIRED_FREE_BYTES - partialBytes()
        if (free < needed) {
            val gb = ModelSpec.REQUIRED_FREE_BYTES / 1_000_000_000.0
            throw ModelException("Not enough free storage. About %.1f GB is needed to download and unpack the voice model.".format(gb))
        }
    }

    private suspend fun download() {
        var attempt = 0
        while (true) {
            try {
                downloadOnce()
                return
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                if (e.message?.contains("No space left", ignoreCase = true) == true) throw e
                attempt++
                if (attempt >= 4) throw e
                delay(1500L * attempt) // next attempt resumes from the partial file
            }
        }
    }

    private suspend fun downloadOnce() {
        val existing = if (partFile.isFile) partFile.length() else 0L
        val request = Request.Builder()
            .url(ModelSpec.URL)
            .header("User-Agent", "AnimeVoiceAI/1.0")
            .apply { if (existing > 0) header("Range", "bytes=$existing-") }
            .build()

        val call = client.newCall(request)
        val handle = currentCoroutineContext().job.invokeOnCompletion { call.cancel() }
        try {
            call.execute().use { response ->
                if (response.code == 416) {
                    // Our partial file does not match the server's file: start over.
                    partFile.delete()
                    throw IOException("Restarting download")
                }
                if (!response.isSuccessful) {
                    throw ModelException("The download server returned HTTP ${response.code}. Please try again later.")
                }
                val body = response.body ?: throw IOException("Empty response from server")
                val resumed = response.code == 206 && existing > 0
                val startAt = if (resumed) existing else 0L
                val total = if (resumed) {
                    response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                        ?: (existing + body.contentLength())
                } else {
                    body.contentLength()
                }

                val startTime = SystemClock.elapsedRealtime()
                var lastEmit = 0L
                var done = startAt
                _state.value = ModelState.Downloading(done, total, 0)

                FileOutputStream(partFile, resumed).use { out ->
                    val input = body.byteStream()
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastEmit >= 150) {
                            lastEmit = now
                            val elapsed = (now - startTime).coerceAtLeast(1)
                            val speed = (done - startAt) * 1000 / elapsed
                            _state.value = ModelState.Downloading(done, total, speed)
                        }
                    }
                    out.flush()
                    out.fd.sync()
                }

                if (total > 0 && partFile.length() != total) {
                    throw IOException("Download ended early (${partFile.length()} of $total bytes)")
                }
                archiveFile.delete()
                if (!partFile.renameTo(archiveFile)) throw IOException("Could not finalize the downloaded file")
            }
        } finally {
            handle.dispose()
        }
    }

    // -------------------------------------------------------------- extraction

    private class CountingStream(input: InputStream) : FilterInputStream(input) {
        @Volatile var count = 0L
        override fun read(): Int {
            val r = super.read()
            if (r >= 0) count++
            return r
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val r = super.read(b, off, len)
            if (r > 0) count += r
            return r
        }
    }

    private suspend fun extract() {
        _state.value = ModelState.Extracting(0f)
        tempDir.deleteRecursively()
        if (!tempDir.mkdirs()) throw ModelException("Could not create a folder for the voice model.")
        val tempCanonical = tempDir.canonicalPath
        val archiveSize = archiveFile.length().coerceAtLeast(1)

        try {
            val counting = CountingStream(FileInputStream(archiveFile))
            var lastEmit = 0L
            BZip2CompressorInputStream(BufferedInputStream(counting, 256 * 1024), true).use { bz ->
                TarArchiveInputStream(bz).use { tar ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        @Suppress("DEPRECATION")
                        val entry = tar.nextTarEntry ?: break
                        if (entry.isSymbolicLink || entry.isLink) continue
                        // Drop the archive's top-level folder (kokoro-multi-lang-v1_0/).
                        val relative = entry.name.replace('\\', '/').trimStart('/').substringAfter('/', "")
                        if (relative.isEmpty()) continue
                        val target = File(tempDir, relative)
                        // Zip-slip protection.
                        if (!target.canonicalPath.startsWith(tempCanonical + File.separator)) {
                            throw ModelException("The voice archive contains an unsafe path.")
                        }
                        if (entry.isDirectory) {
                            target.mkdirs()
                            continue
                        }
                        target.parentFile?.mkdirs()
                        FileOutputStream(target).use { out ->
                            while (true) {
                                val n = tar.read(buffer)
                                if (n < 0) break
                                out.write(buffer, 0, n)
                                val now = SystemClock.elapsedRealtime()
                                if (now - lastEmit >= 150) {
                                    lastEmit = now
                                    _state.value = ModelState.Extracting((counting.count.toFloat() / archiveSize).coerceIn(0f, 1f))
                                    currentCoroutineContext().ensureActive()
                                }
                            }
                        }
                    }
                }
            }

            verifyExtracted(tempDir)
            modelDir.deleteRecursively()
            if (!tempDir.renameTo(modelDir)) throw ModelException("Could not move the voice model into place.")
            readyMarker.writeText(ModelSpec.NAME)
            archiveFile.delete()
        } catch (e: CancellationException) {
            tempDir.deleteRecursively()
            throw e
        } catch (e: Throwable) {
            tempDir.deleteRecursively()
            val corrupted = e is ModelException || (e is IOException && e.message?.contains("No space left", true) != true)
            if (corrupted) archiveFile.delete() // force a clean re-download on retry
            throw e
        }
    }

    private fun verifyExtracted(dir: File) {
        for (name in ModelSpec.requiredFiles) {
            val f = File(dir, name)
            if (!f.isFile || f.length() == 0L) throw ModelException("The voice model is incomplete ($name is missing). Please download it again.")
        }
        if (File(dir, "model.onnx").length() < ModelSpec.MIN_MODEL_BYTES) {
            throw ModelException("The voice model file looks truncated. Please download it again.")
        }
        if (File(dir, "voices.bin").length() < ModelSpec.MIN_VOICES_BYTES) {
            throw ModelException("The voice data file looks truncated. Please download it again.")
        }
        if (!File(dir, ModelSpec.ESPEAK_DIR).isDirectory) {
            throw ModelException("The pronunciation data is missing. Please download the model again.")
        }
    }

    private fun describe(e: Throwable): String = when {
        e is ModelException -> e.message ?: "Voice model setup failed."
        e is UnknownHostException || e is ConnectException ->
            "No internet connection. Connect once to finish the download; it will resume where it stopped."
        e is SocketTimeoutException ->
            "The connection timed out. Tap retry to resume the download."
        e is SSLException -> "A secure connection could not be made. Check your network and try again."
        e is IOException && e.message?.contains("No space left", true) == true ->
            "The device is out of storage space. Free some space and tap retry."
        e is IOException -> "Download or unpacking failed (${e.message ?: "I/O error"}). Tap retry."
        else -> "Something went wrong: ${e.message ?: e.javaClass.simpleName}"
    }
}
