package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.data.security.VaultManager

@Composable
fun AppLockOverlay(
    verifyPin: (String) -> Boolean,
    onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        if (activity != null && VaultManager.canAuthenticateBiometric(context)) {
            VaultManager.showBiometricPrompt(
                activity = activity,
                title = "Liquid Files Locked",
                subtitle = "Unlock to continue",
                onSuccess = onUnlocked,
                onError = { error = it }
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    Icons.Default.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.app_lock_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 8) pin = it; error = null },
                    label = { Text("Enter PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    isError = error != null,
                    modifier = Modifier.fillMaxWidth().testTag("app_lock_pin_input")
                )
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = {
                        if (verifyPin(pin)) onUnlocked() else error = "Incorrect PIN."
                    },
                    modifier = Modifier.fillMaxWidth().testTag("app_lock_unlock_button")
                ) {
                    Icon(Icons.Default.LockOpen, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Unlock")
                }
                if (activity != null && VaultManager.canAuthenticateBiometric(context)) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            VaultManager.showBiometricPrompt(
                                activity = activity,
                                title = "Liquid Files Locked",
                                subtitle = "Unlock to continue",
                                onSuccess = onUnlocked,
                                onError = { error = it }
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Use Biometrics")
                    }
                }
            }
        }
    }
}

@Composable
fun SecurityAndSyncSettingsDialog(
    appLockEnabled: Boolean,
    appLockTimeoutMs: Long,
    hasAppPin: Boolean,
    indexTextContentEnabled: Boolean,
    backgroundSyncEnabled: Boolean,
    onToggleAppLock: (Boolean) -> Unit,
    onTimeoutChange: (Long) -> Unit,
    onSetPin: (String) -> Unit,
    onToggleIndexText: (Boolean) -> Unit,
    onToggleBackgroundSync: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var newPin by remember { mutableStateOf("") }
    var pinSaved by remember { mutableStateOf(false) }

    val timeouts = listOf(
        0L to "Immediate",
        60_000L to "1 min",
        300_000L to "5 min"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Security & Indexing") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("App Lock", fontWeight = FontWeight.SemiBold)
                        Text("Require fingerprint or PIN on resume", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = appLockEnabled, onCheckedChange = onToggleAppLock)
                }

                if (appLockEnabled) {
                    Text("Auto-lock timeout", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        timeouts.forEach { (ms, label) ->
                            FilterChip(
                                selected = appLockTimeoutMs == ms,
                                onClick = { onTimeoutChange(ms) },
                                label = { Text(label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 8) newPin = it; pinSaved = false },
                        label = { Text(if (hasAppPin) "Change PIN (4–8 digits)" else "Set PIN (4–8 digits)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (newPin.length >= 4) {
                                onSetPin(newPin)
                                newPin = ""
                                pinSaved = true
                            }
                        },
                        enabled = newPin.length >= 4
                    ) {
                        Text(if (pinSaved) "PIN Saved" else "Save PIN")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Background Delta Sync", fontWeight = FontWeight.SemiBold)
                        Text("Hourly WorkManager SQLite refresh", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = backgroundSyncEnabled, onCheckedChange = onToggleBackgroundSync)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Index Text Content (FTS)", fontWeight = FontWeight.SemiBold)
                        Text("Search inside .txt, .md, and code files", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = indexTextContentEnabled, onCheckedChange = onToggleIndexText)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
