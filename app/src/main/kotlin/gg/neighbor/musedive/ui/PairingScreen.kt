// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import gg.neighbor.musedive.R
import gg.neighbor.musedive.core.pairing.PairingFile
import gg.neighbor.musedive.core.pairing.PairingStart
import gg.neighbor.musedive.pairing.BlePairingPeripheral
import gg.neighbor.musedive.pairing.PairingImport
import gg.neighbor.musedive.pairing.MacPairing
import gg.neighbor.musedive.pairing.PairingService
import gg.neighbor.musedive.museDive
import gg.neighbor.musedive.ui.theme.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch


@Composable
internal fun ManualPairing(onBack: () -> Unit, bluetoothOnly: Boolean = false) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var imported by remember { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        message = resources.getString(R.string.pair_checking)
        scope.launch {
            val result = PairingImport.import(context, uri)
            message = resources.getString(importText(result), (result as? PairingImport.Result.Paired)?.vmName ?: "")
            imported = uri.takeIf { result is PairingImport.Result.Paired }
        }
    }

    PageColumn {
        PageTop(stringResource(R.string.pair_title), onBack)
        if (showBluetoothPairing(bluetoothOnly) || bluetoothOnly) return@PageColumn
        SectionHeading("02", stringResource(R.string.pair_file_title))
        Text(stringResource(R.string.pair_file_body))
        Text(stringResource(R.string.pair_file_warning), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 12.dp))
        Key(fill = Signal.hero, onClick = { picker.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) }) {
            Text(stringResource(R.string.pair_import))
        }
        message?.let { Text(it, Modifier.padding(top = 12.dp)) }
        imported?.let { uri ->
            Text(stringResource(R.string.pair_delete_prompt))
            Key(onClick = {
                scope.launch {
                    val deleted = PairingImport.deleteSource(context, uri)
                    message = resources.getString(if (deleted) R.string.pair_deleted else R.string.pair_delete_failed)
                    imported = null
                }
            }) { Text(stringResource(R.string.pair_delete)) }
        }
    }
}

internal fun importText(result: PairingImport.Result) = when (result) {
    is PairingImport.Result.Paired -> R.string.pair_ok
    PairingImport.Result.Storage -> R.string.mac_storage
    PairingImport.Result.Unreadable -> R.string.pair_error_unreadable
    PairingImport.Result.AuthFailed -> R.string.pair_error_auth
    PairingImport.Result.NoNetwork -> R.string.pair_error_network
    is PairingImport.Result.Rejected -> when (result.reason) {
        PairingFile.Reason.TOO_LARGE -> R.string.pair_error_too_large
        PairingFile.Reason.NOT_JSON -> R.string.pair_error_not_json
        PairingFile.Reason.MISSING_FIELD -> R.string.pair_error_missing
        PairingFile.Reason.HOST_NOT_ALLOWED -> R.string.pair_error_host
    }
}

@Composable
private fun showBluetoothPairing(bluetoothOnly: Boolean): Boolean {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var useMac by remember { mutableStateOf(!bluetoothOnly) }
    var macJob by remember { mutableStateOf<Job?>(null) }
    var macState by remember { mutableStateOf<MacPairing.State?>(null) }
    val paired by context.museDive.pairing.paired.collectAsState()
    var token by remember { mutableStateOf("") }
    var peripheral by remember { mutableStateOf<BlePairingPeripheral?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) { onDispose { peripheral?.stop() } }
    val focus = LocalFocusManager.current
    fun start(afterRequest: Boolean, request: (Array<String>) -> Unit) {
        focus.clearFocus()
        val needed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT)
                .filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        } else emptyList()
        when (PairingStart.decide(token, needed.isEmpty(), afterRequest)) {
            PairingStart.INVALID -> problem = resources.getString(R.string.pair_ble_token_invalid)
            PairingStart.DENIED -> problem = resources.getString(R.string.pair_ble_permission)
            PairingStart.REQUEST -> request(needed.toTypedArray())
            PairingStart.START -> {
                problem = null
                peripheral?.stop()
                val next = BlePairingPeripheral(context, token.trim())
                peripheral = next
                try {
                    next.start()
                    if (next.state.value !is BlePairingPeripheral.State.Failed) token = ""
                } catch (_: SecurityException) {
                    next.stop()
                    problem = resources.getString(R.string.pair_ble_permission)
                }
            }
        }
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        start(afterRequest = true) {}
    }

    val status = macState
    if (status != null) {
        val text = when (status) {
            MacPairing.State.Waiting -> stringResource(R.string.mac_wait)
            MacPairing.State.Advertising -> stringResource(R.string.mac_ready)
            MacPairing.State.Checking -> stringResource(R.string.pair_checking)
            MacPairing.State.Failed -> stringResource(R.string.mac_failed)
            MacPairing.State.Rejected -> stringResource(R.string.pair_error_auth)
            is MacPairing.State.Offline -> stringResource(R.string.pair_error_network) + " (" + status.reason + ")"
            MacPairing.State.Storage -> stringResource(R.string.mac_storage)
            is MacPairing.State.Paired -> stringResource(R.string.pair_ok, status.vm)
        }
        Text(text)
        val running = status == MacPairing.State.Waiting || status == MacPairing.State.Advertising ||
            status == MacPairing.State.Checking
        if (status !is MacPairing.State.Paired) {
            Key(onClick = {
                macJob?.cancel()
                macState = null
            }) { Text(stringResource(if (running) R.string.pair_ble_stop else R.string.mac_retry)) }
        }
        return true
    }
    SectionHeading("01", stringResource(if (useMac) R.string.mac_title else R.string.pair_ble_title))
    val current = peripheral
    val state = current?.state?.collectAsState()?.value
    if (current == null || state is BlePairingPeripheral.State.Failed || state is BlePairingPeripheral.State.Idle) {
        Text(stringResource(if (useMac) R.string.mac_body else R.string.pair_ble_body))
        if (!bluetoothOnly) Key(onClick = {
            useMac = !useMac
            problem = null
        }) { Text(stringResource(if (useMac) R.string.mac_other else R.string.mac_title)) }
        if (useMac && paired) {
            Text(stringResource(R.string.mac_existing))
            return false
        }
        val sdkPage = "https://gadgets.muse.ai/settings/sdk-tokens"
        Key(onClick = {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, sdkPage.toUri()))
            } catch (_: ActivityNotFoundException) {
                problem = sdkPage
            }
        }) { Text(stringResource(R.string.pair_sdk_open)) }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        OutlinedTextField(
            value = token,
            onValueChange = { token = it; problem = null },
            label = { Text(stringResource(R.string.pair_ble_token)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        Key(fill = Signal.hero, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), onClick = {
            if (token.isBlank()) {
                // Read plain text only on explicit request. Never resolve clipboard URIs or retain unrelated text.
                val pasted = try {
                    val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                    PairingStart.pasted(clip?.takeIf { it.itemCount == 1 }?.getItemAt(0)?.text)
                } catch (_: SecurityException) {
                    null
                }
                if (pasted == null) {
                    problem = resources.getString(R.string.pair_ble_token_invalid)
                    return@Key
                }
                token = pasted
            }
            if (useMac) {
                val sdk = PairingStart.pasted(token)
                if (sdk == null) {
                    problem = resources.getString(R.string.pair_ble_token_invalid)
                    return@Key
                }
                focus.clearFocus()
                token = ""
                problem = null
                peripheral?.stop()
                peripheral = null
                macState = MacPairing.State.Waiting
                macJob = scope.launch {
                    val job = coroutineContext[Job]
                    try {
                        PairingService.duringSetup(context) {
                            MacPairing(context).run(sdk) { if (job?.isActive == true) macState = it }
                        }
                    } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
                        macState = MacPairing.State.Failed
                    } catch (cancel: kotlinx.coroutines.CancellationException) {
                        throw cancel
                    } catch (_: IllegalStateException) {
                        macState = MacPairing.State.Failed
                    } catch (_: SecurityException) {
                        macState = MacPairing.State.Failed
                    }
                }
            } else start(afterRequest = false) { permissions.launch(it) }
        }) {
            Text(stringResource(if (token.isBlank()) R.string.pair_ble_paste else if (useMac) R.string.mac_start else R.string.pair_ble_start))
        }
    } else if (state !is BlePairingPeripheral.State.Paired) {
        Key(modifier = Modifier.padding(top = 8.dp), onClick = { current.stop() }) { Text(stringResource(R.string.pair_ble_stop)) }
    }
    val line = when (state) {
        is BlePairingPeripheral.State.Advertising -> if (state.nameMatchesFilter) {
            stringResource(R.string.pair_ble_waiting)
        } else {
            stringResource(R.string.pair_ble_rename_hint)
        }
        BlePairingPeripheral.State.Connected -> stringResource(R.string.pair_ble_connected)
        is BlePairingPeripheral.State.Paired -> stringResource(R.string.pair_ok, state.vmName)
        is BlePairingPeripheral.State.Failed -> if (problem == null) stringResource(R.string.pair_ble_failed, state.reason) else null
        else -> null
    }
    line?.let { Text(it, Modifier.padding(top = 8.dp)) }
    return keepScreenOnDuringBlePairing(state)
}

// The phone waits for approval on a second device. Release on pause even if the
// screen stays composed, and preserve a pre-existing request from the host view.
@Composable
internal fun keepScreenOnDuringBlePairing(state: BlePairingPeripheral.State?): Boolean {
    if (state !is BlePairingPeripheral.State.Advertising && state !is BlePairingPeripheral.State.Connected) {
        return false
    }
    val view = LocalView.current
    LifecycleResumeEffect(view) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onPauseOrDispose { view.keepScreenOn = previous }
    }
    return true
}
