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
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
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

    // P2-86: a single report (deep-recursion stack traces can be huge) and
    // any single log read are hard-capped so neither writing nor reading
    // diagnostics can OOM or jank the app it is supposed to be debugging.
    private const val MAX_REPORT_CHARS = 64 * 1024
    private const val MAX_READ_BYTES_PER_FILE = 128 * 1024

    private val breadcrumbRef = AtomicReference(DiagnosticBreadcrumb())

    /**
     * P2-86: non-fatal reports are written (incl. fsync) on this dedicated
     * thread, never on the caller's thread — recordNonFatal() is called
     * from UI/main paths too. Only the fatal-crash handler writes
     * synchronously, because the process is about to die and an async
     * write would be lost.
     */
    @Volatile
    private var writerThread: Thread? = null

    private val writerExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "crash-reporter-writer").apply {
            isDaemon = true
            writerThread = this
        }
    }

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
        // Capture caller state now; the write itself (mkdirs, prune,
        // write, fsync) runs on the writer thread, off the main thread.
        val threadName = Thread.currentThread().name
        val crumb = breadcrumbRef.get()
        runCatching {
            writerExecutor.execute {
                runCatching {
                    writeLogSync(
                        kind = "HANDLED_ERROR ($tag)",
                        threadName = threadName,
                        throwable = throwable,
                        crumb = crumb
                    )
                }
            }
        }
    }

    /**
     * Waits (bounded) for queued non-fatal writes so log readers/clearers
     * observe a deterministic state. No-op on the writer thread itself.
     */
    private fun flushPendingWrites() {
        if (Thread.currentThread() === writerThread) return
        runCatching {
            writerExecutor.submit(Runnable { }).get(2, TimeUnit.SECONDS)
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
        flushPendingWrites()
        val dir = File(context.filesDir, CRASH_DIR_NAME)
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".log") }?.size ?: 0
    }

    fun readCombinedLogs(context: Context, maxChars: Int = 24_000): String {
        flushPendingWrites()
        val dir = File(context.filesDir, CRASH_DIR_NAME)
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".log") }
            ?.sortedByDescending { it.lastModified() }
            ?.take(MAX_LOG_FILES)
            .orEmpty()
        if (files.isEmpty() || maxChars <= 0) return ""

        val sb = StringBuilder()
        for (file in files) {
            val remainingChars = maxChars - sb.length
            if (remainingChars <= 0) break
            // P2-86: bounded read — never readText() a whole (possibly
            // huge/corrupt) log file into memory just to cap it after.
            // UTF-8 uses at most 4 bytes/char; cap bytes at 2x the chars
            // still needed and at MAX_READ_BYTES_PER_FILE either way.
            val maxBytes = minOf(
                MAX_READ_BYTES_PER_FILE.toLong(),
                remainingChars.toLong() * 2L
            ).toInt().coerceAtLeast(1)
            val content = runCatching { readBoundedUtf8(file, maxBytes) }
                .getOrDefault("")
            if (content.length >= remainingChars) {
                sb.append(content.take(remainingChars))
                break
            }
            sb.append(content).append("\n")
        }
        return sb.toString().trim()
    }

    private fun readBoundedUtf8(file: File, maxBytes: Int): String {
        file.inputStream().use { input ->
            val buffer = ByteArray(maxBytes)
            var total = 0
            while (total < maxBytes) {
                val read = input.read(buffer, total, maxBytes - total)
                if (read < 0) break
                total += read
            }
            // A multi-byte char split at the cap decodes as U+FFFD at the
            // tail — acceptable for a truncated diagnostic log.
            return String(buffer, 0, total, Charsets.UTF_8)
        }
    }

    fun clearLogs(context: Context) {
        // Flush first so a queued write cannot recreate a log after clear.
        flushPendingWrites()
        val dir = File(context.filesDir, CRASH_DIR_NAME)
        dir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    private fun writeLogSync(
        kind: String,
        threadName: String,
        throwable: Throwable,
        crumb: DiagnosticBreadcrumb = breadcrumbRef.get()
    ) {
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
        val runtime = Runtime.getRuntime()
        val usedHeapMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        val maxHeapMb = runtime.maxMemory() / (1024 * 1024)

        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))

        val report = buildString {
            appendLine("=== My Compressor v3.4.0 Diagnostic Log ===")
            appendLine("Type       : $kind")
            appendLine("Time       : $humanTime")
            appendLine("Device     : ${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Thread     : $threadName")
            appendLine("Screen     : ${crumb.screen}")
            appendLine("Action     : ${crumb.action}")
            appendLine("File       : type=${crumb.fileType}, size=${crumb.fileSizeBytes} B")
            appendLine("JVM Heap   : ${usedHeapMb} MB / ${maxHeapMb} MB")
            appendLine("Stacktrace :")
            // P2-86: cap the trace itself so one pathological throwable
            // cannot produce an unbounded log file.
            val trace = sw.toString()
            if (trace.length > MAX_REPORT_CHARS) {
                appendLine(trace.take(MAX_REPORT_CHARS))
                appendLine("... [stacktrace truncated at $MAX_REPORT_CHARS chars]")
            } else {
                appendLine(trace)
            }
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
