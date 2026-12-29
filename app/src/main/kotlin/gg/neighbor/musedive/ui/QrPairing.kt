// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScanner
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import gg.neighbor.musedive.R
import gg.neighbor.musedive.museDive
import gg.neighbor.musedive.pairing.PairingImport
import gg.neighbor.musedive.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val QR_TAG = "QrPairing"
private const val MODULE_INSTALL_TIMEOUT_MS = 60_000L
private const val SDK_PAGE = "https://gadgets.muse.ai/settings/sdk-tokens"
private const val MUSE_PAIR_MAC_URL = "https://museearth.ai/download/muse-pair"
private const val MUSE_PAIR_WIN_URL = "https://museearth.ai/download/muse-pair-windows"
private const val MUSE_PAIR_MAC_PKG = "Muse-Pair-macOS.dmg"
private const val MUSE_PAIR_WIN_PKG = "Muse-Pair-Windows.zip"

@Composable
fun PairingScreen(onBack: () -> Unit) {
    var platform by rememberSaveable { mutableStateOf("") }
    var step by rememberSaveable { mutableIntStateOf(0) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun back() {
        if (busy) return
        when {
            step > 0 -> step--
            platform.isNotEmpty() -> platform = ""
            else -> onBack()
        }
    }
    BackHandler { back() }
    if (platform == "manual") {
        ManualPairing(::back)
        return
    }
    PageColumn {
        if (platform.isEmpty()) {
            PageTop(stringResource(R.string.pair_title), ::back)
            Module {
                Text(stringResource(R.string.qr_choose), style = MuseType.body)
                for (name in listOf("Mac", "Windows")) {
                    PairKey(name, { platform = name }, fill = Signal.hero)
                }
            }
            PairKey(stringResource(R.string.qr_other), { platform = "manual" })
            PairKey(stringResource(R.string.no_mac_title), { expanded = !expanded })
            if (expanded) {
                Module(Modifier.padding(top = Space.m)) {
                    Text(stringResource(R.string.no_mac_body), style = MuseType.note)
                }
            }
            return@PageColumn
        }
        PageTop(stringResource(R.string.pair_title), ::back) {
            Text("$platform · ${step + 1} / 3", style = MuseType.mono)
        }
        Row(
            Modifier.padding(vertical = Space.l),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            repeat(3) { i -> Lamp(if (i == step) Signal.hero else Signal.done, i <= step) }
        }
        val stepTitle = when (step) {
            0 -> R.string.qr_step_download
            1 -> R.string.qr_step_link
            else -> R.string.qr_step_scan
        }
        SectionHeading("0${step + 1}", stringResource(stepTitle), Modifier.padding(top = Space.xs))
        when (step) {
            0 -> {
                val context = LocalContext.current
                val isWindows = platform == "Windows"
                val url = if (isWindows) MUSE_PAIR_WIN_URL else MUSE_PAIR_MAC_URL
                val pkg = if (isWindows) MUSE_PAIR_WIN_PKG else MUSE_PAIR_MAC_PKG
                var copied by remember(platform) { mutableStateOf(false) }
                Module {
                    Text(stringResource(R.string.qr_download, platform, pkg), style = MuseType.body)
                    Text(url, style = MuseType.mono, color = LocalPalette.current.ink2, modifier = Modifier.padding(top = Space.xs))
                    Key(
                        stringResource(if (copied) R.string.qr_copied else R.string.qr_copy_link),
                        {
                            runCatching {
                                context.getSystemService(ClipboardManager::class.java)
                                    ?.setPrimaryClip(ClipData.newPlainText("Muse Pair", url))
                                copied = true
                            }
                        },
                        Modifier.fillMaxWidth().padding(top = Space.s),
                    )
                }
            }
            1 -> {
                val context = LocalContext.current
                var fallback by remember { mutableStateOf(false) }
                Module {
                    Text(stringResource(R.string.qr_link), style = MuseType.body)
                    ActionRow(stringResource(R.string.pair_sdk_open), {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SDK_PAGE))) }
                            .onFailure { fallback = true }
                    })
                    if (fallback) Text(SDK_PAGE, style = MuseType.mono, color = LocalPalette.current.ink2)
                }
            }
            2 -> ScanPairing(busy, { busy = it }, onBack)
        }
        if (step < 2) {
            Spacer(Modifier.height(Space.s))
            PairKey(stringResource(R.string.next), { step++ }, fill = Signal.hero)
        }
    }
}

@Composable
private fun ScanPairing(busy: Boolean, setBusy: (Boolean) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val paired by context.museDive.pairing.paired.collectAsState()
    var message by remember { mutableStateOf<String?>(null) }
    val failure = stringResource(R.string.qr_error)
    val localScan = rememberLauncherForActivityResult(ScanContract()) { scan ->
        val raw = scan.contents
        if (raw == null) {
            message = null
            setBusy(false)
        } else {
            setBusy(true)
            scope.launch {
                try {
                    message = context.getString(R.string.pair_checking)
                    val bytes = raw.toByteArray(Charsets.UTF_8)
                    val result = try {
                        PairingImport.importBytes(context, bytes, newOnly = true)
                    } finally {
                        bytes.fill(0)
                    }
                    message = context.getString(importText(result), (result as? PairingImport.Result.Paired)?.vmName ?: "")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    message = context.getString(R.string.qr_error_detail, e.javaClass.simpleName)
                } finally {
                    setBusy(false)
                }
            }
        }
    }
    if (paired && !busy) {
        Module {
            if (message != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    Lamp(Signal.done)
                    Text(message!!, style = MuseType.headline)
                }
            } else {
                Text(stringResource(R.string.mac_existing), style = MuseType.body)
            }
        }
        Spacer(Modifier.height(Space.s))
        PairKey(stringResource(R.string.next), onBack, fill = Signal.hero)
        return
    }
    Module {
        Text(stringResource(R.string.qr_scan_body), style = MuseType.body)
        Text(stringResource(R.string.qr_private), style = MuseType.small, color = LocalPalette.current.ink2)
        message?.let {
            Text(
                it,
                style = MuseType.note,
                color = if (busy) LocalPalette.current.ink else MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = Space.xs),
            )
        }
    }
    Spacer(Modifier.height(Space.s))
    PairKey(stringResource(R.string.qr_scan_local), {
        setBusy(true)
        message = null
        try {
            localScan.launch(ScanOptions()
                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setCaptureActivity(PrivateQrCaptureActivity::class.java)
                .setOrientationLocked(false)
                .setPrompt(context.getString(R.string.qr_scan))
                .setBeepEnabled(false)
                .setBarcodeImageEnabled(false))
        } catch (e: Exception) {
            setBusy(false)
            message = context.getString(R.string.qr_error_detail, e.javaClass.simpleName)
        }
    }, enabled = !busy, fill = Signal.hero)
    PairKey(stringResource(R.string.qr_scan_google), {
        setBusy(true)
        message = null
        scope.launch {
            try {
                val host: Context = activity ?: context
                val options = GmsBarcodeScannerOptions.Builder()
                    .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                    .enableAutoZoom()
                    .build()
                val scanner = GmsBarcodeScanning.getClient(host, options)
                val installFailure = ensureBarcodeModule(activity, host, scanner) {
                    message = context.getString(R.string.qr_downloading)
                }
                if (installFailure != null) {
                    Log.w(QR_TAG, "QR scanner module install failed: $installFailure")
                    message = context.getString(R.string.qr_error_detail, installFailure)
                    return@launch
                }
                message = null
                val barcode = scanner.startScan().awaitGms()
                val raw = barcode?.rawValue
                if (raw == null) {
                    Log.w(QR_TAG, "QR scanner completed without a QR payload")
                    message = failure
                    return@launch
                }
                message = context.getString(R.string.pair_checking)
                val result = PairingImport.importBytes(context, raw.toByteArray(Charsets.UTF_8), newOnly = true)
                message = context.getString(importText(result), (result as? PairingImport.Result.Paired)?.vmName ?: "")
            } catch (e: CancellationException) {
                message = null
                throw e
            } catch (e: Exception) {
                if (isScannerCancellation(e)) {
                    message = null
                    return@launch
                }
                Log.w(QR_TAG, "QR scanner failed", e)
                message = context.getString(R.string.qr_error_detail, scannerErrorReason(e))
            } finally {
                setBusy(false)
            }
        }
    }, enabled = !busy, fill = Signal.hero)
}

/**
 * Sideloaded APKs do not get Play Store's pre-install fetch for `barcode_ui`.
 * Checks availability first (zero-cost when already installed) and triggers an on-demand
 * ModuleInstall download when missing. Returns a safe error reason only when install explicitly fails.
 */
private suspend fun ensureBarcodeModule(
    activity: Activity?,
    context: Context,
    scanner: GmsBarcodeScanner,
    onDownloading: () -> Unit,
): String? {
    val client = if (activity != null) ModuleInstall.getClient(activity) else ModuleInstall.getClient(context)
    val available = try {
        val response = withTimeoutOrNull(10_000L) { client.areModulesAvailable(scanner).awaitGms() }
            ?: return "module-timeout"
        response.areModulesAvailable()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(QR_TAG, "Module availability check failed; trying direct scan", e)
        return null
    }
    if (available != false) return null

    onDownloading()
    val terminal = CompletableDeferred<ModuleInstallStatusUpdate>()
    val listener = InstallStatusListener { update ->
        when (update.installState) {
            InstallState.STATE_COMPLETED,
            InstallState.STATE_FAILED,
            InstallState.STATE_CANCELED,
            -> terminal.complete(update)
        }
    }
    try {
        val request = ModuleInstallRequest.newBuilder()
            .addApi(scanner)
            .setListener(listener)
            .build()
        val response = withTimeoutOrNull(15_000L) { client.installModules(request).awaitGms() }
            ?: return "module-timeout"
        if (response?.areModulesAlreadyInstalled() == true) return null
        val update = withTimeoutOrNull(MODULE_INSTALL_TIMEOUT_MS) { terminal.await() }
            ?: return "module-timeout"
        return when (update.installState) {
            InstallState.STATE_COMPLETED -> null
            InstallState.STATE_CANCELED -> "module-canceled"
            else -> "module-${update.errorCode}"
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(QR_TAG, "Module install request failed; trying direct scan", e)
        return null
    } finally {
        runCatching { client.unregisterListener(listener) }
    }
}

private suspend fun <T> Task<T>.awaitGms(): T? = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { task ->
        if (!cont.isActive) return@addOnCompleteListener
        when {
            task.isCanceled -> cont.cancel()
            task.isSuccessful -> cont.resume(task.result)
            else -> cont.resumeWithException(task.exception ?: IllegalStateException("GMS task failed"))
        }
    }
}

internal fun isScannerCancellation(error: Throwable): Boolean =
    error is MlKitException && error.errorCode == MlKitException.CODE_SCANNER_CANCELLED

internal fun scannerErrorReason(error: Throwable): String = when (error) {
    is MlKitException -> "MLKit ${error.errorCode}"
    is ApiException -> "GMS ${error.statusCode}"
    else -> error.javaClass.simpleName
}

@Composable
private fun PairKey(text: String, onClick: () -> Unit, fill: Color? = null, enabled: Boolean = true) {
    Key(text, onClick, Modifier.fillMaxWidth().padding(top = Space.l), fill, enabled, style = if (fill != null) MuseType.button else MuseType.keySmall)
}
