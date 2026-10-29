package app.lawnchair.backup.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import app.lawnchair.backup.LawnchairBackup
import app.lawnchair.ui.preferences.LocalIsExpandedScreen
import app.lawnchair.ui.preferences.LocalNavController
import app.lawnchair.ui.preferences.components.NavigationActionPreference
import app.lawnchair.ui.preferences.components.controls.ClickablePreference
import app.lawnchair.ui.preferences.components.layout.PreferenceGroup
import app.lawnchair.ui.preferences.components.layout.PreferenceLayout
import app.lawnchair.ui.preferences.navigation.RestoreQrBackup
import app.lawnchair.ui.preferences.navigation.ScanQrTransfer
import app.lawnchair.ui.preferences.navigation.ShowQrTransfer
import app.lawnchair.util.openAppPermissionSettings
import com.android.launcher3.R
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun QrTransferPreference() {
    val navController = LocalNavController.current
    PreferenceLayout(
        label = stringResource(R.string.qr_transfer),
        backArrowVisible = !LocalIsExpandedScreen.current,
    ) {
        PreferenceGroup {
            NavigationActionPreference(
                label = stringResource(R.string.qr_show_code),
                subtitle = stringResource(R.string.qr_show_code_description),
                destination = ShowQrTransfer,
            )
            ClickablePreference(
                label = stringResource(R.string.qr_scan_code),
                subtitle = stringResource(R.string.qr_scan_code_description),
                onClick = { navController.navigate(ScanQrTransfer) },
            )
        }
    }
}

@Composable
fun ShowQrTransferScreen() {
    val context = LocalContext.current
    val backupViewModel: CreateBackupViewModel = viewModel()
    val screenshot by backupViewModel.screenshot.collectAsStateWithLifecycle()
    val screenshotDone by backupViewModel.screenshotDone.collectAsStateWithLifecycle()
    var permissionGranted by remember { mutableStateOf(hasLocalNetworkPermission(context)) }
    var sender by remember { mutableStateOf<WifiBackupSender?>(null) }
    var error by remember { mutableStateOf(false) }
    var permissionRejected by remember { mutableStateOf(false) }
    var transferComplete by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissionGranted = it
        permissionRejected = !it
    }

    LaunchedEffect(Unit) {
        if (!permissionGranted && isLocalNetworkPermissionRequired()) {
            permissionLauncher.launch(LOCAL_NETWORK_PERMISSION)
        } else {
            permissionGranted = true
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionGranted = hasLocalNetworkPermission(context)
                if (permissionGranted) permissionRejected = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(permissionGranted, screenshotDone) {
        if (!permissionGranted) return@LaunchedEffect
        if (!screenshotDone) return@LaunchedEffect
        runCatching {
            val backup = LawnchairBackup.createQrTransfer(context, screenshot)
            withContext(Dispatchers.IO) { WifiBackupSender(context, backup) }
        }.onSuccess { sender = it }
            .onFailure {
                Log.e("QrTransfer", "Could not prepare Wi-Fi settings transfer", it)
                error = true
            }
    }
    LaunchedEffect(sender) {
        val activeSender = sender ?: return@LaunchedEffect
        runCatching { activeSender.serveOnce() }
            .onSuccess { transferComplete = true }
            .onFailure {
                if (sender === activeSender) {
                    Log.e("QrTransfer", "Wi-Fi backup transfer failed", it)
                    error = true
                }
            }
    }
    DisposableEffect(sender) {
        onDispose { sender?.close() }
    }

    PreferenceLayout(
        label = stringResource(R.string.qr_show_code),
        backArrowVisible = !LocalIsExpandedScreen.current,
    ) {
        when {
            permissionRejected || !permissionGranted -> Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.wifi_permission_required))
                Button(onClick = { permissionLauncher.launch(LOCAL_NETWORK_PERMISSION) }) {
                    Text(stringResource(R.string.permission_try_again))
                }
                OutlinedButton(onClick = { context.openAppPermissionSettings() }) {
                    Text(stringResource(R.string.open_permission_settings))
                }
            }
            error -> Text(
                text = stringResource(if (permissionGranted) R.string.qr_prepare_error else R.string.wifi_permission_denied),
                modifier = Modifier.padding(24.dp),
                color = MaterialTheme.colorScheme.error,
            )
            sender == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            else -> {
                val qrBitmap = remember(sender) { QrTransferCodec.createQrBitmap(sender!!.pairing.toQrValue()) }
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                ) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.qr_code_description),
                        modifier = Modifier.size(280.dp),
                    )
                    Text(
                        text = stringResource(R.string.wifi_sender_hint, sender!!.pairing.host),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(if (transferComplete) R.string.wifi_transfer_complete else R.string.wifi_transfer_waiting),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}

@Composable
fun ScanQrTransferScreen() {
    val context = LocalContext.current
    val navController = LocalNavController.current
    val scanner = remember(context) { GmsBarcodeScanning.getClient(context) }
    val scope = rememberCoroutineScope()
    var permissionGranted by remember { mutableStateOf(hasScanPermissions(context)) }
    var scanInProgress by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        permissionGranted = results.values.all { it } && hasScanPermissions(context)
        if (!permissionGranted) status = permissionMessage(context)
        else status = null
    }

    fun requestMissingPermissions() {
        val requestedPermissions = buildList {
            if (context.checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                add(android.Manifest.permission.CAMERA)
            }
            if (!hasLocalNetworkPermission(context) && isLocalNetworkPermissionRequired()) {
                add(LOCAL_NETWORK_PERMISSION)
            }
        }.toTypedArray()
        if (requestedPermissions.isNotEmpty()) permissionLauncher.launch(requestedPermissions)
    }

    LaunchedEffect(Unit) {
        if (!permissionGranted) requestMissingPermissions()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionGranted = hasScanPermissions(context)
                if (permissionGranted) status = null
                else status = permissionMessage(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun scan() {
        if (scanInProgress || !permissionGranted) return
        scanInProgress = true
        scanner.startScan()
            .addOnSuccessListener { barcode ->
                val pairing = runCatching { WifiTransferPairing.parse(requireNotNull(barcode.rawValue)) }.getOrNull()
                if (pairing == null) {
                    status = context.getString(R.string.qr_invalid_frame)
                    scanInProgress = false
                    return@addOnSuccessListener
                }
                status = context.getString(R.string.wifi_transfer_receiving)
                scope.launch {
                    runCatching { receiveWifiBackup(pairing) }
                        .onSuccess { data ->
                            QrTransferStore.put(data)
                            navController.navigate(RestoreQrBackup)
                        }
                        .onFailure {
                            Log.e("QrTransfer", "Wi-Fi backup transfer failed", it)
                            status = context.getString(R.string.wifi_transfer_error)
                        }
                    scanInProgress = false
                }
            }
            .addOnCanceledListener { scanInProgress = false }
            .addOnFailureListener { failure ->
                Log.e("QrTransfer", "QR scan failed", failure)
                status = context.getString(R.string.qr_scan_error)
                scanInProgress = false
            }
    }

    PreferenceLayout(
        label = stringResource(R.string.qr_scan_code),
        backArrowVisible = !LocalIsExpandedScreen.current,
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            Text(
                text = stringResource(R.string.wifi_receiver_hint),
                style = MaterialTheme.typography.bodyLarge,
            )
            status?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Button(
                onClick = { if (permissionGranted) scan() else requestMissingPermissions() },
                enabled = !scanInProgress,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(if (permissionGranted) R.string.qr_scan_code else R.string.permission_try_again))
            }
            if (!permissionGranted) {
                OutlinedButton(
                    onClick = { context.openAppPermissionSettings() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.open_permission_settings)) }
            }
        }
    }
}

object QrTransferStore {
    private var pendingBackup: ByteArray? = null
    private var pendingProfileId: String? = null

    fun put(data: ByteArray, profileId: String? = null) {
        pendingBackup = data
        pendingProfileId = profileId
    }

    fun take(): ByteArray? = pendingBackup.also { pendingBackup = null }

    fun markProfileApplied(context: android.content.Context) {
        pendingProfileId?.let { app.lawnchair.backup.LauncherProfileAutoSwitcher.markActive(context, it) }
        pendingProfileId = null
    }

    fun clearProfileTarget() {
        pendingProfileId = null
    }
}

private fun hasScanPermissions(context: android.content.Context): Boolean =
    context.checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED &&
        hasLocalNetworkPermission(context)

private fun permissionMessage(context: android.content.Context): String {
    val missingCamera = context.checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED
    val missingNetwork = !hasLocalNetworkPermission(context)
    return context.getString(
        when {
            missingCamera && missingNetwork -> R.string.qr_camera_and_network_permission_required
            missingCamera -> R.string.qr_camera_permission_required
            else -> R.string.wifi_permission_required
        },
    )
}

private object QrTransferCodec {
    fun createQrBitmap(value: String): Bitmap {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 900, 900, hints)
        val pixels = IntArray(matrix.width * matrix.height) { index ->
            if (matrix[index % matrix.width, index / matrix.width]) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, matrix.width, 0, 0, matrix.width, matrix.height)
        }
    }
}
