package com.yasin.mycompress

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yasin.mycompress.diagnostics.CrashReporter
import com.yasin.mycompress.engine.autocompress.BatteryOptimizationHelper
import com.yasin.mycompress.ui.components.LaunchSquashSplash
import com.yasin.mycompress.ui.navigation.MyCompressNavHost
import com.yasin.mycompress.ui.theme.MyCompressTheme
import com.yasin.mycompress.ui.viewmodel.MyCompressViewModel
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: MyCompressViewModel by viewModels {
        (application as MyCompressApplication).viewModelFactory
    }

    private var pendingInstallApkPath: String? = null

    private val unknownSourcesSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val pending = pendingInstallApkPath
        if (pending != null) {
            pendingInstallApkPath = null
            if (canInstallPackagesCompat()) {
                launchSystemPackageInstaller(pending)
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
                        input.readBytes().toString(Charsets.UTF_8)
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
        enableEdgeToEdge()

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            MyCompressTheme(
                themeMode = uiState.settings.themeMode,
                accentPalette = uiState.settings.accentPalette
            ) {
                var showSplash by rememberSaveable { mutableStateOf(savedInstanceState == null) }

                Box(modifier = Modifier.fillMaxSize()) {
                    MyCompressNavHost(
                        viewModel = viewModel,
                        state = uiState,
                        onPickPhotosAndVideos = {
                            launchSafely("photo & video picker") {
                                pickVisualMediaLauncher.launch(
                                    PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageAndVideo
                                    )
                                )
                            }
                        },
                        onPickAnyFiles = {
                            launchSafely("file picker") {
                                openMultipleFilesLauncher.launch(arrayOf("*/*"))
                            }
                        },
                        onPickFolderForBatch = {
                            launchSafely("folder picker") {
                                openBatchFolderTreeLauncher.launch(null)
                            }
                        },
                        onPickAutoCompressFolder = {
                            launchSafely("folder picker") {
                                openAutoCompressFolderLauncher.launch(null)
                            }
                        },
                        onPickOutputBaseFolder = {
                            launchSafely("destination folder picker") {
                                openOutputBaseFolderLauncher.launch(null)
                            }
                        },
                        onOpenCompressedFolder = { customTreeUriStr, lastOutputFileUriStr ->
                            openCompressedDestinationFolderSafely(
                                customTreeUriStr = customTreeUriStr,
                                lastOutputFileUriStr = lastOutputFileUriStr,
                                label = uiState.settings.outputBaseLabel
                            )
                        },
                        onExportSettingsBackup = {
                            launchSafely("backup export") {
                                exportSettingsJsonLauncher.launch("my-compress-settings.json")
                            }
                        },
                        onImportSettingsBackup = {
                            launchSafely("backup import") {
                                importSettingsJsonLauncher.launch(
                                    arrayOf("application/json", "text/plain", "*/*")
                                )
                            }
                        },
                        onOpenCompressedFile = { uriStr, mimeType ->
                            openCompressedFileSafely(uriStr, mimeType)
                        },
                        onShareCompressedFile = { uriStr, mimeType ->
                            shareCompressedFileSafely(uriStr, mimeType)
                        },
                        onShareCrashLogs = { logText ->
                            shareCrashLogsSafely(logText)
                        },
                        onRequestBatteryOptimizationExemption = {
                            requestBatteryExemptionSafely()
                        },
                        onRequestNotificationPermissionIfNeeded = {
                            requestNotificationPermissionIfNeeded()
                        },
                        onLaunchDeleteConsent = { intentSender ->
                            runCatching {
                                mediaDeleteConsentLauncher.launch(
                                    IntentSenderRequest.Builder(intentSender).build()
                                )
                            }.onFailure { CrashReporter.recordNonFatal("deleteConsentLaunch", it) }
                        },
                        onInstallUpdateApk = { apkFilePath ->
                            installVerifiedUpdateApk(apkFilePath)
                        }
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

    override fun onResume() {
        super.onResume()
        viewModel.refreshStorageStats()
        viewModel.updateBatteryOptimizationStatus(
            BatteryOptimizationHelper.isIgnoringBatteryOptimizations(this)
        )
        val pending = pendingInstallApkPath
        if (pending != null && canInstallPackagesCompat()) {
            pendingInstallApkPath = null
            launchSystemPackageInstaller(pending)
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
        // 1. User-chosen SAF base folder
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

        // 2. Default public Download/Compressed directory via ExternalStorage DocumentsProvider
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

        // 3. Universal Android Downloads viewer (opens Download/ where Compressed/ sits)
        val openedDownloads = runCatching {
            startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
            true
        }.getOrDefault(false)
        if (openedDownloads) return

        // 4. Fallback: open most recent output file or show exact path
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

    private fun shareCrashLogsSafely(logText: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "My Compress v0.4.0 Diagnostic Crash Log")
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

    private fun installVerifiedUpdateApk(apkFilePath: String) {
        val apkFile = File(apkFilePath)
        if (!apkFile.exists() || !apkFile.isFile || apkFile.length() <= 0L) {
            viewModel.showUserMessage("Verified update file missing. Tap Update again.")
            return
        }

        if (!canInstallPackagesCompat()) {
            pendingInstallApkPath = apkFilePath
            val launchedScoped = runCatching {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:$packageName")
                )
                unknownSourcesSettingsLauncher.launch(intent)
                true
            }.getOrDefault(false)

            if (launchedScoped) {
                viewModel.showUserMessage("Allow installs from My Compress, then return.")
                return
            }

            val launchedGeneral = runCatching {
                unknownSourcesSettingsLauncher.launch(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                )
                true
            }.getOrDefault(false)

            if (launchedGeneral) {
                viewModel.showUserMessage("Allow installs from My Compress, then return.")
            } else {
                pendingInstallApkPath = null
                viewModel.showUserMessage("Enable 'Install unknown apps' for My Compress in Settings.")
            }
            return
        }

        launchSystemPackageInstaller(apkFilePath)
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
        val launchedDirect = runCatching {
            startActivity(BatteryOptimizationHelper.buildBatteryExemptionIntent(this))
            true
        }.getOrDefault(false)
        if (!launchedDirect) {
            runCatching {
                startActivity(BatteryOptimizationHelper.buildFallbackBatterySettingsIntent())
            }.onFailure {
                viewModel.showUserMessage("Open Settings → Battery → allow My Compress in background.")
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
}
