package com.yasin.mycompress.diagnostics

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineExceptionHandler
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

data class DiagnosticBreadcrumb(
    val screen: String = "home",
    val action: String = "idle",
    val fileType: String = "-",
    val fileSizeBytes: Long = 0L
)

/**
 * Lightweight on-device crash & background-exception flight recorder.
 * Saves stack traces + live app state (screen, action, file type/size, device RAM) into
 * `filesDir/crash_logs/` so any fatal or non-fatal failure can be viewed and shared from Settings.
 */
object CrashReporter {

    private const val CRASH_DIR_NAME = "crash_logs"
    private const val MAX_LOG_FILES = 15

    private val breadcrumbRef = AtomicReference(DiagnosticBreadcrumb())

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var installed = false

    fun install(context: Context) {
        appContext = context.applicationContext
        if (installed) return
        synchronized(this) {
            if (installed) return
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    writeLogSync(
                        kind = "FATAL_CRASH",
                        threadName = thread.name,
                        throwable = throwable
                    )
                }
                previousHandler?.uncaughtException(thread, throwable)
            }
            installed = true
        }
    }

    fun updateScreen(screen: String) {
        breadcrumbRef.updateAndGet { it.copy(screen = screen) }
    }

    fun updateAction(action: String, fileType: String = "-", fileSizeBytes: Long = 0L) {
        breadcrumbRef.updateAndGet {
            it.copy(action = action, fileType = fileType, fileSizeBytes = fileSizeBytes)
        }
    }

    fun recordNonFatal(tag: String, throwable: Throwable) {
        runCatching {
            writeLogSync(
                kind = "HANDLED_ERROR ($tag)",
                threadName = Thread.currentThread().name,
                throwable = throwable
            )
        }
    }

    fun coroutineExceptionHandler(
        tag: String,
        onHandled: ((Throwable) -> Unit)? = null
    ): CoroutineExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        recordNonFatal(tag, throwable)
        onHandled?.invoke(throwable)
    }

    fun getLogCount(context: Context): Int {
        val dir = File(context.filesDir, CRASH_DIR_NAME)
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".log") }?.size ?: 0
    }

    fun readCombinedLogs(context: Context, maxChars: Int = 24_000): String {
        val dir = File(context.filesDir, CRASH_DIR_NAME)
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".log") }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
        if (files.isEmpty()) return ""

        val sb = StringBuilder()
        for (file in files) {
            val content = runCatching { file.readText() }.getOrDefault("")
            if (sb.length + content.length > maxChars) {
                sb.append(content.take((maxChars - sb.length).coerceAtLeast(0)))
                break
            }
            sb.append(content).append("\n")
        }
        return sb.toString().trim()
    }

    fun clearLogs(context: Context) {
        val dir = File(context.filesDir, CRASH_DIR_NAME)
        dir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    private fun writeLogSync(kind: String, threadName: String, throwable: Throwable) {
        val ctx = appContext ?: return
        val dir = File(ctx.filesDir, CRASH_DIR_NAME).apply { mkdirs() }

        val existing = dir.listFiles { f -> f.isFile && f.name.endsWith(".log") }
            ?.sortedBy { it.lastModified() }
            .orEmpty()
        if (existing.size >= MAX_LOG_FILES) {
            existing.take(existing.size - MAX_LOG_FILES + 1).forEach { runCatching { it.delete() } }
        }

        val now = Date()
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss_SSS", Locale.US).format(now)
        val humanTime = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(now)
        val crumb = breadcrumbRef.get()
        val runtime = Runtime.getRuntime()
        val usedHeapMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        val maxHeapMb = runtime.maxMemory() / (1024 * 1024)

        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))

        val report = buildString {
            appendLine("=== My Compressor v2.1.0 Diagnostic Log ===")
            appendLine("Type       : $kind")
            appendLine("Time       : $humanTime")
            appendLine("Device     : ${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Thread     : $threadName")
            appendLine("Screen     : ${crumb.screen}")
            appendLine("Action     : ${crumb.action}")
            appendLine("File       : type=${crumb.fileType}, size=${crumb.fileSizeBytes} B")
            appendLine("JVM Heap   : ${usedHeapMb} MB / ${maxHeapMb} MB")
            appendLine("Stacktrace :")
            appendLine(sw.toString())
            appendLine("=========================================")
        }

        val logFile = File(dir, "crash_$stamp.log")
        FileOutputStream(logFile).use { fos ->
            fos.write(report.toByteArray(Charsets.UTF_8))
            fos.flush()
            runCatching { fos.fd.sync() }
        }
    }
}
