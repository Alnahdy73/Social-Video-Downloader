package com.smarttech.socialvideodownloader.python

import android.content.Context
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import com.smarttech.socialvideodownloader.domain.model.DownloadErrorCode
import com.smarttech.socialvideodownloader.domain.model.DownloadProgressUpdate
import com.smarttech.socialvideodownloader.domain.model.EngineStatus
import com.smarttech.socialvideodownloader.domain.model.ExtractionErrorCode
import com.smarttech.socialvideodownloader.domain.model.ExtractionResult
import com.smarttech.socialvideodownloader.downloader.engine.DownloadJsonParser
import com.smarttech.socialvideodownloader.downloader.engine.PythonDownloadOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.coroutines.resume

/**
 * Callback interface invoked directly from Chaquopy Python progress hooks.
 * Public Java-compatible signature ensures Chaquopy reflection finds onProgress cleanly.
 */
interface PythonProgressCallback {
    fun onProgress(jsonPayload: String)
}

/**
 * Thread-safe Kotlin bridge around the embedded Chaquopy Python extraction and download engines.
 *
 * Guarantees:
 * - Python is initialized strictly once using applicationContext (no Activity leaks).
 * - Extraction and downloads run off the main thread on Dispatchers.IO.
 * - Coroutine cancellation and explicit pause/cancel calls cooperatively notify Python.
 * - Never logs raw URLs, query parameters, cookies, or authentication headers.
 */
class PythonEngineManager(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val appContext: Context = context.applicationContext
    private val initLock = Any()
    private val controlExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "python-control-worker").apply { isDaemon = true }
    }

    @Volatile
    private var extractionModuleCache: PyObject? = null

    @Volatile
    private var downloadModuleCache: PyObject? = null

    private val activeDownloadTaskIds = ConcurrentHashMap.newKeySet<String>()

    private fun findOptionalBundledJsRuntimePath(): String? {
        val candidate = File(appContext.filesDir, "js_runtime/qjs")
        return if (candidate.isFile && candidate.canExecute()) candidate.absolutePath else null
    }

    private fun ensurePythonStarted(): Python {
        synchronized(initLock) {
            if (!Python.isStarted()) {
                Python.start(AndroidPlatform(appContext))
            }
            return Python.getInstance()
        }
    }

    private fun ensureExtractionModule(): PyObject {
        extractionModuleCache?.let { return it }
        synchronized(initLock) {
            extractionModuleCache?.let { return it }
            val module = ensurePythonStarted().getModule(EXTRACTION_MODULE_NAME)
            extractionModuleCache = module
            return module
        }
    }

    private fun ensureDownloadModule(): PyObject {
        downloadModuleCache?.let { return it }
        synchronized(initLock) {
            downloadModuleCache?.let { return it }
            val module = ensurePythonStarted().getModule(DOWNLOAD_MODULE_NAME)
            downloadModuleCache = module
            return module
        }
    }

    suspend fun getEngineStatus(): EngineStatus = withContext(ioDispatcher) {
        try {
            val module = ensureExtractionModule()
            val customJsPath = findOptionalBundledJsRuntimePath()
            val rawJson = module.callAttr("get_engine_status", customJsPath).toString()
            ExtractionJsonParser.parseEngineStatus(rawJson)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            EngineStatus(
                ytDlpAvailable = false,
                ytDlpInitError = e::class.java.simpleName
            )
        }
    }

    suspend fun extractVideoInfo(
        url: String,
        timeoutSeconds: Int = DEFAULT_TIMEOUT_SECONDS
    ): ExtractionResult = withContext(ioDispatcher) {
        ensureActive()

        val module = try {
            ensureExtractionModule()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            return@withContext ExtractionResult.Error(
                code = ExtractionErrorCode.PYTHON_INIT_FAILURE,
                technicalDetail = e::class.java.simpleName,
                retryable = false
            )
        }

        val requestId = UUID.randomUUID().toString()
        val customJsPath = findOptionalBundledJsRuntimePath()

        suspendCancellableCoroutine<ExtractionResult> { continuation ->
            continuation.invokeOnCancellation {
                runCatching {
                    controlExecutor.execute {
                        runCatching { module.callAttr("cancel_extraction", requestId) }
                    }
                }
            }

            try {
                val rawJson = module.callAttr(
                    "extract_video_info",
                    url,
                    timeoutSeconds,
                    requestId,
                    customJsPath
                ).toString()

                if (continuation.isActive) {
                    continuation.resume(ExtractionJsonParser.parseExtractionResponse(rawJson))
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                if (continuation.isActive) {
                    continuation.resume(
                        ExtractionResult.Error(
                            code = ExtractionErrorCode.EXTRACTION_FAILED,
                            technicalDetail = e::class.java.simpleName,
                            retryable = true
                        )
                    )
                }
            }
        }
    }

    suspend fun downloadMedia(
        url: String,
        formatExpression: String,
        taskDir: String,
        taskId: String,
        separateVideoId: String? = null,
        separateAudioId: String? = null,
        expectedTotalBytes: Long? = null,
        allowResume: Boolean = true,
        onProgress: (DownloadProgressUpdate) -> Unit
    ): PythonDownloadOutcome = withContext(ioDispatcher) {
        ensureActive()

        val module = try {
            ensureDownloadModule()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            return@withContext PythonDownloadOutcome.Failed(
                code = DownloadErrorCode.PYTHON_INIT_FAILURE,
                detail = e::class.java.simpleName,
                downloadedBytes = 0L,
                totalBytes = expectedTotalBytes,
                canResume = false
            )
        }

        if (!activeDownloadTaskIds.add(taskId)) {
            return@withContext PythonDownloadOutcome.Failed(
                code = DownloadErrorCode.DUPLICATE_TASK,
                detail = "Task is already active in download engine",
                downloadedBytes = 0L,
                totalBytes = expectedTotalBytes,
                canResume = false
            )
        }

        val customJsPath = findOptionalBundledJsRuntimePath()
        val callback = object : PythonProgressCallback {
            override fun onProgress(jsonPayload: String) {
                DownloadJsonParser.parseProgress(jsonPayload)?.let(onProgress)
            }
        }

        try {
            val rawJson = module.callAttr(
                "download_media",
                url,
                formatExpression,
                taskDir,
                taskId,
                callback,
                separateVideoId,
                separateAudioId,
                expectedTotalBytes,
                allowResume,
                customJsPath,
                25
            ).toString()
            DownloadJsonParser.parseOutcome(rawJson)
        } catch (ce: CancellationException) {
            cancelDownloadAsync(taskId)
            throw ce
        } catch (e: Throwable) {
            PythonDownloadOutcome.Failed(
                code = DownloadErrorCode.DOWNLOAD_FAILED,
                detail = e::class.java.simpleName,
                downloadedBytes = 0L,
                totalBytes = expectedTotalBytes,
                canResume = true
            )
        } finally {
            activeDownloadTaskIds.remove(taskId)
        }
    }

    fun pauseDownloadAsync(taskId: String) {
        controlExecutor.execute {
            runCatching { downloadModuleCache?.callAttr("pause_download", taskId) }
        }
    }

    fun cancelDownloadAsync(taskId: String) {
        controlExecutor.execute {
            runCatching { downloadModuleCache?.callAttr("cancel_download", taskId) }
        }
    }

    /**
     * Triggers Python cyclic GC and cache clearing ONLY if Python is already running.
     * Never initializes the Python interpreter during a low-memory callback.
     */
    fun trimMemoryAsync() {
        if (!Python.isStarted()) return
        controlExecutor.execute {
            runCatching { extractionModuleCache?.callAttr("trim_memory") }
        }
    }

    companion object {
        private const val EXTRACTION_MODULE_NAME = "downloader_engine"
        private const val DOWNLOAD_MODULE_NAME = "downloader_service"
        const val DEFAULT_TIMEOUT_SECONDS = 30
    }
}
