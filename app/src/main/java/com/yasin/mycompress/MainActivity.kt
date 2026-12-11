package com.yasin.mycompress

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.yasin.mycompress.ui.navigation.MyCompressNavHost
import com.yasin.mycompress.ui.theme.MyCompressTheme
import com.yasin.mycompress.ui.viewmodel.MyCompressViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: MyCompressViewModel by viewModels {
        (application as MyCompressApplication).viewModelFactory
    }

    /**
     * Multi-file SAF document picker: accepts unlimited photos, documents, AND 4K/any videos.
     */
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

    /**
     * Android Photo Picker (Android 13–15 native visual picker, zero storage permission prompt needed).
     * Allows both images and 4K/any videos so 4K videos are never blocked.
     */
    private val pickVisualMediaLauncher = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.onFilesPicked(uris)
        }
    }

    /**
     * SAF Folder Picker (OpenDocumentTree) for whole-folder batch compression.
     */
    private val openFolderTreeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { contentResolver.takePersistableUriPermission(treeUri, flags) }
            viewModel.onFolderPicked(treeUri)
        }
    }

    /**
     * Android 11–15+ MediaStore.createDeleteRequest system consent dialog launcher.
     */
    private val mediaDeleteConsentLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onSystemDeleteConsentResult(result.resultCode == Activity.RESULT_OK)
    }

    /**
     * Optional Android 13+ POST_NOTIFICATIONS runtime permission launcher.
     */
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Optional convenience permission; app runs 100% without it if declined */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            MyCompressTheme {
                MyCompressNavHost(
                    viewModel = viewModel,
                    onPickPhotosAndFiles = {
                        openMultipleFilesLauncher.launch(arrayOf("*/*"))
                    },
                    onPickPhotosOnly = {
                        pickVisualMediaLauncher.launch(
                            PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageAndVideo
                            )
                        )
                    },
                    onPickFolder = {
                        openFolderTreeLauncher.launch(null)
                    },
                    onRequestNotificationPermissionIfNeeded = {
                        requestNotificationPermissionIfNeeded()
                    },
                    onLaunchDeleteConsent = { intentSender ->
                        runCatching {
                            mediaDeleteConsentLauncher.launch(
                                IntentSenderRequest.Builder(intentSender).build()
                            )
                        }
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshStorageStats()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
