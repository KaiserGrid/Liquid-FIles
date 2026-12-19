package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import com.example.data.cloud.CloudProvider
import com.example.data.cloud.GoogleDriveAuthManager
import com.example.data.local.SyncRuleEntity
import com.example.ui.components.LiquidCard
import com.example.ui.viewmodel.FileExplorerViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun CloudDriveScreen(viewModel: FileExplorerViewModel) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val drive by viewModel.driveState.collectAsState()
    val multiCloud by viewModel.multiCloudState.collectAsState()
    val syncRules by viewModel.syncRules.collectAsState()
    val transferQueue by viewModel.transferQueue.collectAsState()
    val pinnedFiles by viewModel.pinnedDriveFiles.collectAsState()
    val appSha1 = remember(context) { GoogleDriveAuthManager.getAppSha1Fingerprint(context) }

    var showSettingsDialog by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showSyncRulesDialog by remember { mutableStateOf(false) }
    var showQueueDialog by remember { mutableStateOf(false) }
    var showMultiCloudConfigDialog by remember { mutableStateOf(false) }
    var folderNameInput by remember { mutableStateOf("") }
    var clientIdInput by remember(drive.configuredClientId) { mutableStateOf(drive.configuredClientId) }
    var clientSecretInput by remember { mutableStateOf("") }
    var mcServerUrl by remember(multiCloud.activeProvider, multiCloud.serverUrl) { mutableStateOf(multiCloud.serverUrl) }
    var mcUsername by remember(multiCloud.activeProvider, multiCloud.username) { mutableStateOf(multiCloud.username) }
    var mcToken by remember(multiCloud.activeProvider, multiCloud.accessToken) { mutableStateOf(multiCloud.accessToken) }

    val authLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        if (activityResult.resultCode == Activity.RESULT_OK) {
            val parsed = GoogleDriveAuthManager.parseAuthorizationActivityResult(context, activityResult.data)
            if (!parsed.accessToken.isNullOrBlank()) {
                viewModel.onDriveTokenReceived(parsed.accessToken)
            } else {
                viewModel.onDriveAuthError(parsed.errorMessage ?: "Google Drive authorization failed.")
            }
        } else {
            viewModel.onDriveAuthError("Google Drive sign-in cancelled.")
        }
    }

    val uploadPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            if (multiCloud.activeProvider == CloudProvider.GOOGLE_DRIVE) {
                viewModel.uploadUriToDrive(uri)
            } else {
                viewModel.uploadUriToMultiCloud(uri)
            }
        }
    }

    val syncFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val label = DocumentFile.fromTreeUri(context, treeUri)?.name ?: "Local Folder"
            viewModel.addSyncRule(
                SyncRuleEntity(
                    id = UUID.randomUUID().toString(),
                    localFolderPath = treeUri.toString(),
                    driveFolderId = drive.currentFolderId,
                    driveFolderName = drive.breadcrumbs.lastOrNull()?.name ?: "My Drive",
                    direction = "TWO_WAY",
                    conflictPolicy = "KEEP_NEWEST",
                    wifiOnly = true,
                    chargingOnly = false,
                    lastStatus = "Scheduled ($label)"
                )
            )
        }
    }

    BackHandler(enabled = drive.isConnected && drive.breadcrumbs.size > 1) {
        viewModel.navigateDriveBack()
    }

    fun startBrowserPermissionPageAuth() {
        val cid = drive.configuredClientId.trim()
        if (cid.isEmpty()) {
            showSettingsDialog = true
            viewModel.onDriveAuthError("Enter your Google OAuth Client ID first to open the Google permission page.")
            return
        }
        val intent = GoogleDriveAuthManager.buildBrowserOAuthIntent(context, cid)
        if (intent == null) {
            viewModel.onDriveAuthError("Invalid OAuth Client ID.")
            return
        }
        runCatching {
            viewModel.setDriveBusy(true)
            context.startActivity(intent)
        }.onFailure { err ->
            viewModel.onDriveAuthError(err.localizedMessage ?: "No browser app found to open Google sign-in.")
        }
    }

    fun startQuickAndroidAuthorizeFlow() {
        scope.launch {
            viewModel.setDriveBusy(true)
            val result = GoogleDriveAuthManager.authorizeDrive(context)
            when {
                !result.accessToken.isNullOrBlank() -> viewModel.onDriveTokenReceived(result.accessToken)
                result.resolutionIntent != null -> {
                    viewModel.setDriveBusy(false)
                    runCatching {
                        authLauncher.launch(
                            IntentSenderRequest.Builder(result.resolutionIntent.intentSender).build()
                        )
                    }.onFailure { err ->
                        viewModel.onDriveAuthError(err.localizedMessage ?: "Unable to launch Google consent screen.")
                    }
                }
                else -> viewModel.onDriveAuthError(result.errorMessage ?: "Failed to authorize Google Drive.")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (drive.isConnected && drive.breadcrumbs.size > 1) {
                    IconButton(onClick = { viewModel.navigateDriveBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back folder")
                    }
                }
                Column {
                    Text(
                        text = multiCloud.activeProvider.displayName,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (multiCloud.activeProvider == CloudProvider.GOOGLE_DRIVE) {
                            drive.accountEmail ?: "Not connected"
                        } else {
                            if (multiCloud.accessToken.isNotBlank() || multiCloud.serverUrl.isNotBlank()) "Configured"
                            else "Tap settings to connect"
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.62f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(onClick = { showQueueDialog = true }) {
                    Icon(Icons.Default.CloudQueue, contentDescription = "Transfer Queue & Offline Pins", tint = MaterialTheme.colorScheme.primary)
                }
                if (multiCloud.activeProvider == CloudProvider.GOOGLE_DRIVE) {
                    IconButton(onClick = { showSyncRulesDialog = true }) {
                        Icon(Icons.Default.SyncAlt, contentDescription = "Sync Rules", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { showSettingsDialog = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Drive OAuth Settings", tint = MaterialTheme.colorScheme.primary)
                    }
                    if (drive.isConnected) {
                        IconButton(onClick = { viewModel.syncDriveNow() }) {
                            Icon(Icons.Default.Sync, contentDescription = "Sync Drive", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = {
                            scope.launch { GoogleDriveAuthManager.clearSignInState(context) }
                            viewModel.disconnectDrive()
                        }) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Disconnect", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                } else {
                    IconButton(onClick = { showMultiCloudConfigDialog = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Configure provider", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { viewModel.refreshMultiCloud() }) {
                        Icon(Icons.Default.Sync, contentDescription = "Refresh", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // Provider Switcher
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(CloudProvider.entries) { provider ->
                FilterChip(
                    selected = multiCloud.activeProvider == provider,
                    onClick = { viewModel.selectCloudProvider(provider) },
                    label = { Text(provider.displayName, fontSize = 12.sp) },
                    modifier = Modifier.testTag("cloud_provider_${provider.key}")
                )
            }
        }

        if (multiCloud.activeProvider != CloudProvider.GOOGLE_DRIVE) {
            // Multi-Cloud (OneDrive / Dropbox / Google Photos / Nextcloud & WebDAV)
            if (multiCloud.accessToken.isBlank() && multiCloud.serverUrl.isBlank()) {
                LiquidCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                        Text("Connect ${multiCloud.activeProvider.displayName}", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (multiCloud.activeProvider == CloudProvider.NEXTCLOUD) {
                                "Enter your Nextcloud or WebDAV server URL, username, and app password."
                            } else {
                                "Enter your OAuth access token to browse, open, and upload files."
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
                        )
                        Button(
                            onClick = { showMultiCloudConfigDialog = true },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Configure Credentials")
                        }
                    }
                }
            } else {
                if (multiCloud.isBusy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
                }
                multiCloud.errorMessage?.let { err ->
                    Text(err, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = multiCloud.currentFolder.ifBlank { "Root" },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = { uploadPickerLauncher.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Upload", fontSize = 12.sp)
                    }
                }
                if (multiCloud.files.isEmpty() && !multiCloud.isBusy) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No files found in this folder.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f))
                    }
                } else {
                    LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), modifier = Modifier.fillMaxSize()) {
                        items(multiCloud.files, key = { it.id }) { file ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.openMultiCloudItem(file) }
                                    .padding(horizontal = 4.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(getFileIcon(file), contentDescription = file.name, tint = getFileColor(file), modifier = Modifier.size(26.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(file.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(if (file.isDirectory) "Folder" else formatSize(file.size), fontSize = 11.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.58f))
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f))
                        }
                    }
                }
            }
        } else if (!drive.isConnected) {
            // Real Sign-In / Auth Onboarding Card
            LiquidCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                    }
                    Text("Connect Google Drive", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Sign in with Google OAuth to browse folders, upload files, download & open documents, and sync with Liquid Files. No sample files are used.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
                    )
                    drive.errorMessage?.let { err ->
                        Text(
                            text = err,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.08f))
                                .padding(10.dp)
                        )
                    }
                    Button(
                        onClick = { startBrowserPermissionPageAuth() },
                        enabled = !drive.isBusy,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("drive_connect_button")
                    ) {
                        if (drive.isBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Waiting for Google...")
                        } else {
                            Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Sign in with Google (Permission Page)")
                        }
                    }
                    if (drive.isBusy) {
                        TextButton(
                            onClick = { viewModel.onDriveAuthError("Sign-in cancelled.") },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Cancel Sign-In", fontSize = 12.sp)
                        }
                    }
                    OutlinedButton(
                        onClick = { startQuickAndroidAuthorizeFlow() },
                        enabled = !drive.isBusy,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("drive_quick_auth_button")
                    ) {
                        Text("Quick Android Account Auth", fontSize = 12.sp)
                    }
                    TextButton(
                        onClick = { showSettingsDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Configure OAuth Client ID & Redirect", fontSize = 12.sp)
                    }
                }
            }
        } else {
            // Quota & Sync Status Card
            LiquidCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val lastSyncText = if (drive.lastSyncMs > 0L) {
                                "Synced ${SimpleDateFormat("MMM d, hh:mm a", Locale.getDefault()).format(Date(drive.lastSyncMs))}"
                            } else "Ready to sync"
                            Text(lastSyncText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text(
                                text = if (drive.quotaLimitBytes > 0L) {
                                    "${formatSize(drive.quotaUsedBytes)} of ${formatSize(drive.quotaLimitBytes)} used"
                                } else "${formatSize(drive.quotaUsedBytes)} used",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconButton(onClick = { showCreateFolderDialog = true }) {
                                Icon(Icons.Default.CreateNewFolder, contentDescription = "New Folder", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { uploadPickerLauncher.launch(arrayOf("*/*")) }) {
                                Icon(Icons.Default.CloudUpload, contentDescription = "Upload file", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    if (drive.quotaLimitBytes > 0L) {
                        LinearProgressIndicator(
                            progress = { (drive.quotaUsedBytes.toFloat() / drive.quotaLimitBytes).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
                        )
                    }
                    if (drive.isBusy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
                    }
                }
            }

            // Search bar
            OutlinedTextField(
                value = drive.searchQuery,
                onValueChange = { viewModel.setDriveSearchQuery(it) },
                placeholder = { Text("Search Google Drive...", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Breadcrumb path
            Text(
                text = drive.breadcrumbs.joinToString(" › ") { it.name },
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            drive.errorMessage?.let { err ->
                Text(err, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            }

            // Drive Files Compact List
            if (drive.files.isEmpty() && !drive.isBusy) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "This Drive folder is empty.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(drive.files, key = { it.id }) { file ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (file.isDirectory) viewModel.openDriveFolder(file)
                                    else viewModel.downloadAndOpenDriveFile(file)
                                }
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = getFileIcon(file),
                                contentDescription = file.name,
                                tint = getFileColor(file),
                                modifier = Modifier.size(26.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.name,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (file.isDirectory) "Folder" else formatSize(file.size),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.58f)
                                )
                            }
                            if (!file.isDirectory) {
                                IconButton(onClick = { viewModel.pinDriveFileOffline(file) }) {
                                    Icon(
                                        Icons.Default.PushPin,
                                        contentDescription = "Pin offline",
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(onClick = { viewModel.downloadAndOpenDriveFile(file) }) {
                                    Icon(
                                        Icons.Default.CloudDownload,
                                        contentDescription = "Download and open",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f))
                    }
                }
            }
        }
    }

    if (showSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            title = { Text("Google Drive OAuth Setup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "1. Enable Google Drive API in Google Cloud Console.\n2. Create an Android OAuth client (with Package & SHA-1 below) and enable Custom URI Scheme redirect — OR enter your OAuth Client ID below to open Google's browser permission page directly.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                    )
                    OAuthCopyRow(label = "Package", value = context.packageName) {
                        clipboard.setText(AnnotatedString(context.packageName))
                        viewModel.showMessage("Copied package name")
                    }
                    OAuthCopyRow(label = "Redirect URI", value = GoogleDriveAuthManager.OAUTH_REDIRECT_URI) {
                        clipboard.setText(AnnotatedString(GoogleDriveAuthManager.OAUTH_REDIRECT_URI))
                        viewModel.showMessage("Copied redirect URI")
                    }
                    OAuthCopyRow(label = "APK SHA-1", value = appSha1) {
                        clipboard.setText(AnnotatedString(appSha1))
                        viewModel.showMessage("Copied APK SHA-1 fingerprint")
                    }
                    OutlinedTextField(
                        value = clientIdInput,
                        onValueChange = { clientIdInput = it },
                        label = { Text("Google OAuth Client ID") },
                        placeholder = { Text("xxxx.apps.googleusercontent.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = clientSecretInput,
                        onValueChange = { clientSecretInput = it },
                        label = { Text("Client Secret (Web clients only, optional)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveDriveClientId(
                        clientId = clientIdInput,
                        clientSecret = clientSecretInput.takeIf { it.isNotBlank() }
                    )
                    clientSecretInput = ""
                    showSettingsDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSettingsDialog = false }) { Text("Close") }
            }
        )
    }

    if (showCreateFolderDialog) {
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            title = { Text("New Drive Folder") },
            text = {
                OutlinedTextField(
                    value = folderNameInput,
                    onValueChange = { folderNameInput = it },
                    label = { Text("Folder name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    enabled = folderNameInput.isNotBlank(),
                    onClick = {
                        viewModel.createDriveFolder(folderNameInput.trim())
                        folderNameInput = ""
                        showCreateFolderDialog = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showMultiCloudConfigDialog) {
        val isNextcloud = multiCloud.activeProvider == CloudProvider.NEXTCLOUD
        AlertDialog(
            onDismissRequest = { showMultiCloudConfigDialog = false },
            title = { Text("${multiCloud.activeProvider.displayName} Settings") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isNextcloud) {
                        OutlinedTextField(
                            value = mcServerUrl,
                            onValueChange = { mcServerUrl = it },
                            label = { Text("Server / WebDAV URL") },
                            placeholder = { Text("https://cloud.example.com/remote.php/dav/files/user") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = mcUsername,
                            onValueChange = { mcUsername = it },
                            label = { Text("Username") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        value = mcToken,
                        onValueChange = { mcToken = it },
                        label = { Text(if (isNextcloud) "App Password" else "OAuth Access Token") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveMultiCloudCredentials(multiCloud.activeProvider, mcServerUrl, mcUsername, mcToken)
                    showMultiCloudConfigDialog = false
                }) { Text("Save & Connect") }
            },
            dismissButton = {
                TextButton(onClick = { showMultiCloudConfigDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showSyncRulesDialog) {
        AlertDialog(
            onDismissRequest = { showSyncRulesDialog = false },
            title = { Text("Two-Way Sync Rules") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Mirror local folders with the current Drive folder on Wi-Fi using WorkManager.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                    Button(onClick = { syncFolderPicker.launch(null) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Add Folder Sync Rule")
                    }
                    if (syncRules.isEmpty()) {
                        Text("No sync rules configured.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    } else {
                        syncRules.forEach { rule ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(rule.driveFolderName, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${rule.direction} · ${rule.conflictPolicy} · ${rule.lastStatus}", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { viewModel.deleteSyncRule(rule.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove rule", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSyncRulesDialog = false }) { Text("Close") } }
        )
    }

    if (showQueueDialog) {
        AlertDialog(
            onDismissRequest = { showQueueDialog = false },
            title = { Text("Offline Pins & Transfers") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Pinned Offline (${pinnedFiles.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    if (pinnedFiles.isEmpty()) {
                        Text("Tap the pin icon on any Drive file to cache it offline.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    } else {
                        pinnedFiles.take(6).forEach { pin ->
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pin.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(formatSize(pin.sizeBytes), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                                }
                                IconButton(onClick = { viewModel.unpinDriveFile(pin) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Unpin", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                    HorizontalDivider()
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Transfer Queue (${transferQueue.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        if (transferQueue.isNotEmpty()) {
                            TextButton(onClick = { viewModel.clearCompletedTransfers() }) { Text("Clear Done", fontSize = 11.sp) }
                        }
                    }
                    if (transferQueue.isEmpty()) {
                        Text("No active or recent transfers.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    } else {
                        transferQueue.take(6).forEach { q ->
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(q.fileName, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${q.direction} · ${q.status}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showQueueDialog = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun OAuthCopyRow(label: String, value: String, onCopy: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
            .clickable(onClick = onCopy)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(
                value,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            Icons.Default.ContentCopy,
            contentDescription = "Copy $label",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
    }
}
