package com.yasin.mycompress

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.yasin.mycompress.diagnostics.CrashReporter
import com.yasin.mycompress.engine.autocompress.BatteryOptimizationHelper
import com.yasin.mycompress.engine.update.AppUpdateParser
import com.yasin.mycompress.ui.components.LaunchSquashSplash
import com.yasin.mycompress.ui.contract.AccentPalette
import com.yasin.mycompress.ui.contract.AppThemeMode
import com.yasin.mycompress.ui.contract.CompressSettings
import com.yasin.mycompress.ui.navigation.MyCompressNavHost
import com.yasin.mycompress.ui.theme.MyCompressTheme
import com.yasin.mycompress.ui.viewmodel.MyCompressViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Immutable
private data class ThemeUiSlice(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val accentArgb: Int = CompressSettings.DEFAULT_CUSTOM_PRIMARY_ARGB
)

class MainActivity : ComponentActivity() {

    private val viewModel: MyCompressViewModel by viewModels {
        (application as MyCompressApplication).viewModelFactory
    }

    private var pendingInstallApkPath: String? = null

    // Manifest SHA-256 for the pending APK, saved/restored with the path so
    // the cached file is re-verified before install even after rotation /
    // process death in the install-permission settings screen (P1-58).
    private var pendingInstallApkSha256: String? = null

    private val unknownSourcesSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val pending = pendingInstallApkPath
        if (pending != null) {
            val pendingSha256 = pendingInstallApkSha256
            clearPendingInstall()
            if (canInstallPackagesCompat()) {
                verifyAndLaunchInstaller(pending, pendingSha256)
            } else {
                viewModel.showUserMessage("Allow 'Install unknown apps' to install updates.")
            }
        }
    }

    private val openMultipleFilesLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            uris.forEach { uri ->
                runCatching { contentResolver.takePersistableUriPermission(uri, flags) }
            }
            viewModel.onFilesPicked(uris)
        }
    }

    private val pickVisualMediaLauncher = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.onFilesPicked(uris)
        }
    }

    private val openBatchFolderTreeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            takePersistableTreePermissionSafely(treeUri)
            viewModel.onFolderPicked(treeUri)
        }
    }

    private val openAutoCompressFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            takePersistableTreePermissionSafely(treeUri)
            viewModel.onAutoCompressFolderPicked(treeUri)
        }
    }

    private val openOutputBaseFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            takePersistableTreePermissionSafely(treeUri)
            viewModel.onOutputBaseFolderPicked(treeUri)
        }
    }

    private val exportSettingsJsonLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { destUri ->
        if (destUri != null) {
            viewModel.exportSettingsBackup { jsonText ->
                runCatching {
                    contentResolver.openOutputStream(destUri, "wt")?.use { out ->
                        out.write(jsonText.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } != null
                }.getOrDefault(false)
            }
        }
    }

    private val importSettingsJsonLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { srcUri ->
        if (srcUri != null) {
            viewModel.importSettingsBackup {
                runCatching {
                    contentResolver.openInputStream(srcUri)?.use { input ->
                        // Bounded read (P1-73): a settings backup is a few KB;
                        // never load an arbitrary picked file fully into RAM.
                        val limit = MAX_SETTINGS_BACKUP_BYTES
                        val buffer = ByteArray(8 * 1024)
                        val out = java.io.ByteArrayOutputStream()
                        var total = 0
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > limit) return@use null
                            out.write(buffer, 0, read)
                        }
                        out.toString(Charsets.UTF_8.name())
                    }
                }.getOrNull()
            }
        }
    }

    private val mediaDeleteConsentLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onSystemDeleteConsentResult(result.resultCode == Activity.RESULT_OK)
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* App runs 100% if declined */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Install path survives rotation/process death while the user is in
        // the "install unknown apps" settings screen (P1-73).
        pendingInstallApkPath =
            savedInstanceState?.getString(KEY_PENDING_INSTALL_APK_PATH)
        pendingInstallApkSha256 =
            savedInstanceState?.getString(KEY_PENDING_INSTALL_APK_SHA256)
        // Resume-scan throttle survives rotation via the companion and
        // process death via saved state (P1-74).
        val savedResumeWorkMs =
            savedInstanceState?.getLong(KEY_LAST_RESUME_WORK_ELAPSED_MS, 0L) ?: 0L
        if (savedResumeWorkMs > lastResumeWorkElapsedMs) {
            lastResumeWorkElapsedMs = savedResumeWorkMs
        }
        enableEdgeToEdge()

        setContent {
            // Isolate root composition strictly to theme fields so batch progress ticks,
            // storage refreshes, and slider drags NEVER recompose MainActivity or MyCompressTheme.
            val themeFlow = remember(viewModel) {
                viewModel.uiState
                    .map { s ->
                        ThemeUiSlice(
                            themeMode = s.settings.themeMode,
                            accentArgb = s.settings.effectiveAccentArgb
                        )
                    }
                    .distinctUntilChanged()
            }
            val initialSettings = viewModel.uiState.value.settings
            val themeSlice by themeFlow.collectAsStateWithLifecycle(
                initialValue = ThemeUiSlice(
                    themeMode = initialSettings.themeMode,
                    accentArgb = initialSettings.effectiveAccentArgb
                )
            )

            val onPickPhotosAndVideos = remember {
                {
                    launchSafely("photo & video picker") {
                        pickVisualMediaLauncher.launch(
                            PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageAndVideo
                            )
                        )
                    }
                }
            }
            val onPickAnyFiles = remember {
                {
                    launchSafely("file picker") {
                        openMultipleFilesLauncher.launch(arrayOf("*/*"))
                    }
                }
            }
            val onPickFolderForBatch = remember {
                {
                    launchSafely("folder picker") {
                        openBatchFolderTreeLauncher.launch(null)
                    }
                }
            }
            val onPickAutoCompressFolder = remember {
                {
                    launchSafely("folder picker") {
                        openAutoCompressFolderLauncher.launch(null)
                    }
                }
            }
            val onPickOutputBaseFolder = remember {
                {
                    launchSafely("destination folder picker") {
                        openOutputBaseFolderLauncher.launch(null)
                    }
                }
            }
            val onOpenCompressedFolder = remember {
                { customTreeUriStr: String?, lastOutputFileUriStr: String?, label: String ->
                    openCompressedDestinationFolderSafely(
                        customTreeUriStr = customTreeUriStr,
                        lastOutputFileUriStr = lastOutputFileUriStr,
                        label = label
                    )
                }
            }
            val onExportSettingsBackup = remember {
                {
                    launchSafely("backup export") {
                        exportSettingsJsonLauncher.launch("my-compressor-settings.json")
                    }
                }
            }
            val onImportSettingsBackup = remember {
                {
                    launchSafely("backup import") {
                        importSettingsJsonLauncher.launch(
                            arrayOf("application/json", "text/plain", "*/*")
                        )
                    }
                }
            }

            MyCompressTheme(
                themeMode = themeSlice.themeMode,
                accentPalette = AccentPalette.CUSTOM,
                customPrimaryArgb = themeSlice.accentArgb,
                useCustomSurfaceTint = false
            ) {
                var showSplash by rememberSaveable { mutableStateOf(savedInstanceState == null) }

                Box(modifier = Modifier.fillMaxSize()) {
                    // Home & NavHost mount immediately on Frame 1 behind the 1s splash overlay
                    MyCompressNavHost(
                        viewModel = viewModel,
                        onPickPhotosAndVideos = onPickPhotosAndVideos,
                        onPickAnyFiles = onPickAnyFiles,
                        onPickFolderForBatch = onPickFolderForBatch,
                        onPickAutoCompressFolder = onPickAutoCompressFolder,
                        onPickOutputBaseFolder = onPickOutputBaseFolder,
                        onOpenCompressedFolder = onOpenCompressedFolder,
                        onExportSettingsBackup = onExportSettingsBackup,
                        onImportSettingsBackup = onImportSettingsBackup,
                        onOpenCompressedFile = ::openCompressedFileSafely,
                        onShareCompressedFile = ::shareCompressedFileSafely,
                        onShareMultipleCompressedFiles = ::shareMultipleCompressedFilesSafely,
                        onShareCrashLogs = ::shareCrashLogsSafely,
                        onRequestBatteryOptimizationExemption = ::requestBatteryExemptionSafely,
                        onRequestNotificationPermissionIfNeeded = ::requestNotificationPermissionIfNeeded,
                        onLaunchDeleteConsent = { intentSender ->
                            runCatching {
                                mediaDeleteConsentLauncher.launch(
                                    IntentSenderRequest.Builder(intentSender).build()
                                )
                            }.onFailure { CrashReporter.recordNonFatal("deleteConsentLaunch", it) }
                        },
                        onInstallUpdateApk = ::installVerifiedUpdateApk
                    )

                    if (showSplash) {
                        LaunchSquashSplash(
                            onFinished = { showSplash = false }
                        )
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_PENDING_INSTALL_APK_PATH, pendingInstallApkPath)
        outState.putString(KEY_PENDING_INSTALL_APK_SHA256, pendingInstallApkSha256)
        outState.putLong(KEY_LAST_RESUME_WORK_ELAPSED_MS, lastResumeWorkElapsedMs)
    }

    override fun onResume() {
        super.onResume()
        // Throttle resume work (P1-74): returning from a picker/settings a
        // moment later must not re-scan every watched folder + refresh stats.
        // First resume always runs; after that at most once a minute. The
        // pending-install check below still runs on every resume.
        val nowElapsedMs = SystemClock.elapsedRealtime()
        // last > now means the saved stamp predates a reboot (elapsedRealtime
        // reset): treat as expired rather than suppressing scans.
        if (lastResumeWorkElapsedMs == 0L ||
            lastResumeWorkElapsedMs > nowElapsedMs ||
            nowElapsedMs - lastResumeWorkElapsedMs >= RESUME_WORK_THROTTLE_MS
        ) {
            lastResumeWorkElapsedMs = nowElapsedMs
            viewModel.refreshStorageStats()
            viewModel.runAutoCompressScanNow(silent = true)
            lifecycleScope.launch {
                val ignored = withContext(Dispatchers.Default) {
                    BatteryOptimizationHelper.isIgnoringBatteryOptimizations(this@MainActivity)
                }
                viewModel.updateBatteryOptimizationStatus(ignored)
            }
        }
        val pending = pendingInstallApkPath
        if (pending != null && canInstallPackagesCompat()) {
            val pendingSha256 = pendingInstallApkSha256
            clearPendingInstall()
            verifyAndLaunchInstaller(pending, pendingSha256)
        }
    }

    private fun takePersistableTreePermissionSafely(treeUri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { contentResolver.takePersistableUriPermission(treeUri, flags) }
    }

    private inline fun launchSafely(label: String, block: () -> Unit) {
        runCatching(block).onFailure { err ->
            CrashReporter.recordNonFatal("launch_$label", err)
            viewModel.showUserMessage("Could not open $label on this device.")
        }
    }

    /**
     * Opens the self-created `Compressed/` destination folder in the phone's File Manager
     * with multi-tier fallbacks for SAF custom folders, Android 10–15 DocumentsUI, and OEM Downloads viewers.
     */
    private fun openCompressedDestinationFolderSafely(
        customTreeUriStr: String?,
        lastOutputFileUriStr: String?,
        label: String
    ) {
        if (!customTreeUriStr.isNullOrBlank()) {
            val openedCustom = runCatching {
                val treeUri = Uri.parse(customTreeUriStr)
                val docUri = DocumentsContract.buildDocumentUriUsingTree(
                    treeUri,
                    DocumentsContract.getTreeDocumentId(treeUri)
                )
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(intent)
                true
            }.getOrDefault(false)
            if (openedCustom) return
        }

        val openedCompressedDir = runCatching {
            val dirUri = DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents",
                "primary:Download/Compressed"
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(dirUri, DocumentsContract.Document.MIME_TYPE_DIR)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
            true
        }.getOrDefault(false)
        if (openedCompressedDir) return

        val openedDownloads = runCatching {
            startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
            true
        }.getOrDefault(false)
        if (openedDownloads) return

        if (!lastOutputFileUriStr.isNullOrBlank()) {
            openCompressedFileSafely(lastOutputFileUriStr, "*/*")
        } else {
            viewModel.showUserMessage("Files are saved in $label")
        }
    }

    private fun openCompressedFileSafely(uriStr: String, mimeType: String) {
        runCatching {
            val uri = Uri.parse(uriStr)
            if (uri.scheme == "file") {
                viewModel.showUserMessage("Saved at ${uri.path}")
                return
            }
            val safeMime = mimeType.ifBlank { "*/*" }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, safeMime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Open compressed file"))
        }.onFailure { err ->
            CrashReporter.recordNonFatal("openCompressedFile", err)
            viewModel.showUserMessage("No app available to open this file type.")
        }
    }

    private fun shareCompressedFileSafely(uriStr: String, mimeType: String) {
        runCatching {
            val uri = Uri.parse(uriStr)
            if (uri.scheme == "file") {
                viewModel.showUserMessage("Saved at ${uri.path}")
                return
            }
            val safeMime = mimeType.ifBlank { "*/*" }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = safeMime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share compressed file"))
        }.onFailure { err ->
            CrashReporter.recordNonFatal("shareCompressedFile", err)
            viewModel.showUserMessage("Could not share file.")
        }
    }

    private fun shareMultipleCompressedFilesSafely(outputs: List<Pair<String, String>>) {
        if (outputs.isEmpty()) return
        if (outputs.size == 1) {
            val (u, m) = outputs.first()
            shareCompressedFileSafely(u, m)
            return
        }
        runCatching {
            val uris = ArrayList<Uri>(outputs.size)
            var commonPrefix: String? = null
            for ((uStr, mime) in outputs) {
                val u = Uri.parse(uStr)
                if (u.scheme == "file") continue
                uris.add(u)
                val prefix = mime.substringBefore('/', "*").ifBlank { "*" }
                commonPrefix = when (commonPrefix) {
                    null -> prefix
                    prefix -> prefix
                    else -> "*"
                }
            }
            if (uris.isEmpty()) {
                viewModel.showUserMessage("Saved in destination folder.")
                return
            }
            val resolvedMime = when (commonPrefix) {
                "image" -> "image/*"
                "video" -> "video/*"
                else -> "*/*"
            }
            val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = resolvedMime
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share ${uris.size} compressed files"))
        }.onFailure { err ->
            CrashReporter.recordNonFatal("shareMultipleFiles", err)
            viewModel.showUserMessage("Could not share files.")
        }
    }

    private fun shareCrashLogsSafely(logText: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "My Compressor v3.5.0 Diagnostic Crash Log")
                putExtra(Intent.EXTRA_TEXT, logText)
            }
            startActivity(Intent.createChooser(intent, "Share crash log"))
        }.onFailure {
            viewModel.showUserMessage("Could not open share sheet.")
        }
    }

    private fun canInstallPackagesCompat(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    private fun clearPendingInstall() {
        pendingInstallApkPath = null
        pendingInstallApkSha256 = null
    }

    /**
     * Re-verifies the cached APK's SHA-256 against the manifest digest
     * immediately before launching the installer; on any mismatch (or a
     * missing digest, e.g. state saved by an older version) the file is
     * deleted and never installed (P1-58).
     */
    private fun verifyAndLaunchInstaller(apkFilePath: String, expectedSha256: String?) {
        lifecycleScope.launch {
            val verified = withContext(Dispatchers.IO) {
                !expectedSha256.isNullOrBlank() &&
                    AppUpdateParser.isApkSha256Verified(File(apkFilePath), expectedSha256)
            }
            if (!verified) {
                withContext(Dispatchers.IO) {
                    runCatching { File(apkFilePath).delete() }
                }
                viewModel.showUserMessage(
                    "SHA-256 verification failed — file deleted. Tap Update again."
                )
                return@launch
            }
            launchSystemPackageInstaller(apkFilePath)
        }
    }

    private fun installVerifiedUpdateApk(apkFilePath: String, expectedSha256: String) {
        lifecycleScope.launch {
            val validApk = withContext(Dispatchers.IO) {
                AppUpdateParser.isApkSha256Verified(File(apkFilePath), expectedSha256)
            }
            if (!validApk) {
                withContext(Dispatchers.IO) {
                    runCatching { File(apkFilePath).delete() }
                }
                viewModel.showUserMessage(
                    "SHA-256 verification failed — file deleted. Tap Update again."
                )
                return@launch
            }

            if (!canInstallPackagesCompat()) {
                pendingInstallApkPath = apkFilePath
                pendingInstallApkSha256 = expectedSha256
                val launchedScoped = runCatching {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")
                    )
                    unknownSourcesSettingsLauncher.launch(intent)
                    true
                }.getOrDefault(false)

                if (launchedScoped) {
                    viewModel.showUserMessage("Allow installs from My Compressor, then return.")
                    return@launch
                }

                val launchedGeneral = runCatching {
                    unknownSourcesSettingsLauncher.launch(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                    )
                    true
                }.getOrDefault(false)

                if (launchedGeneral) {
                    viewModel.showUserMessage("Allow installs from My Compressor, then return.")
                } else {
                    clearPendingInstall()
                    viewModel.showUserMessage("Enable 'Install unknown apps' for My Compressor in Settings.")
                }
                return@launch
            }

            launchSystemPackageInstaller(apkFilePath)
        }
    }

    private fun launchSystemPackageInstaller(apkFilePath: String) {
        runCatching {
            val apkFile = File(apkFilePath)
            require(apkFile.exists() && apkFile.isFile) { "APK missing at $apkFilePath" }
            val contentUri = FileProvider.getUriForFile(
                this,
                "$packageName.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(installIntent)
        }.onFailure { err ->
            CrashReporter.recordNonFatal("launchSystemPackageInstaller", err)
            viewModel.showUserMessage("Could not launch Android package installer.")
        }
    }

    private fun requestBatteryExemptionSafely() {
        // Already unrestricted: the request dialog shows nothing, so open
        // the system list where it can be turned OFF. Otherwise show the
        // allow dialog to turn it ON.
        val pm = getSystemService(android.os.PowerManager::class.java)
        val alreadyIgnored = pm?.isIgnoringBatteryOptimizations(packageName) == true
        val launchedDirect = runCatching {
            startActivity(
                if (alreadyIgnored) {
                    BatteryOptimizationHelper.buildFallbackBatterySettingsIntent()
                } else {
                    BatteryOptimizationHelper.buildBatteryExemptionIntent(this)
                }
            )
            true
        }.getOrDefault(false)
        if (!launchedDirect) {
            runCatching {
                startActivity(BatteryOptimizationHelper.buildFallbackBatterySettingsIntent())
            }.onFailure {
                viewModel.showUserMessage("Open Settings → Battery → allow My Compressor in background.")
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                runCatching {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }

    private companion object {
        // Last onResume refresh/scan, for throttling (P1-74). Companion-held
        // so rotation (new Activity instance) cannot reset the throttle;
        // also mirrored into saved state for process death. 0 = never ran.
        @Volatile
        var lastResumeWorkElapsedMs: Long = 0L

        const val KEY_PENDING_INSTALL_APK_PATH = "pendingInstallApkPath"
        const val KEY_LAST_RESUME_WORK_ELAPSED_MS = "lastResumeWorkElapsedMs"
        const val KEY_PENDING_INSTALL_APK_SHA256 = "pendingInstallApkSha256"
        const val MAX_SETTINGS_BACKUP_BYTES = 1024 * 1024
        const val RESUME_WORK_THROTTLE_MS = 60_000L
    }
}
