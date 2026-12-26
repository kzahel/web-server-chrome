package app.ok200.android

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import app.ok200.android.ui.ServerScreen
import app.ok200.android.ui.theme.Ok200Theme
import app.ok200.android.viewmodel.ServerViewModel

private const val TAG = "MainActivity"

class MainActivity : AppCompatActivity() {

    private val viewModel: ServerViewModel by viewModels()

    private val allFilesAccessLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        // User returned from system settings — check if permission was granted
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val granted = Environment.isExternalStorageManager()
            viewModel.setAllFilesAccess(granted)
            Log.i(TAG, "All files access: $granted")
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.updateNotificationPermission(granted)
        if (!granted) {
            Log.i(TAG, "Notification permission denied")
        }
    }

    private val notificationSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        // User returned from notification settings — resolve the requested mode/action.
        viewModel.completeNotificationRequest()
    }

    private val folderPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            // Take persistent permission so we can access this folder across restarts
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            contentResolver.takePersistableUriPermission(uri, flags)

            // Extract a friendly display name
            val displayName = uri.lastPathSegment?.substringAfterLast(':') ?: uri.toString()
            viewModel.setRootUri(uri, displayName)
            Log.i(TAG, "Folder selected: $displayName ($uri)")
        }
    }

    override fun onResume() {
        super.onResume()
        val app = ok200ApplicationOrNull()
        if (app == null) {
            finish()
            return
        }
        app.refreshLocalization()
        viewModel.refreshSystemState()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The view model needs the product application, absent in a backup/restore process.
        if (ok200ApplicationOrNull() == null) {
            Log.w(TAG, "Closing: restricted application process")
            finish()
            return
        }
        enableEdgeToEdge()

        setContent {
            Ok200Theme {
                Scaffold { innerPadding ->
                    ServerScreen(
                        viewModel = viewModel,
                        onPickFolder = { folderPickerLauncher.launch(null) },
                        onRequestAllFilesAccess = { requestAllFilesAccess() },
                        onRequestNotificationPermission = { requestNotificationPermission() },
                        onOpenBatterySettings = {
                            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        },
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }

    private fun requestNotificationPermission() {
        val runtimePermissionMissing =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED

        if (runtimePermissionMissing) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            }
            notificationSettingsLauncher.launch(intent)
        }
    }

    private fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (Environment.isExternalStorageManager()) {
                // Android owns revocation; open the same settings page.
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                allFilesAccessLauncher.launch(intent)
            } else {
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                allFilesAccessLauncher.launch(intent)
            }
        }
    }
}
