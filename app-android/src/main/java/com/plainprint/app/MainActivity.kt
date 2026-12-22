package com.plainprint.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.plainprint.app.ui.screens.EditorScreen
import com.plainprint.app.ui.screens.HomeScreen
import com.plainprint.app.ui.screens.PrintScreen
import com.plainprint.app.ui.screens.PrinterSetupScreen
import com.plainprint.app.ui.screens.ScanScreen
import com.plainprint.app.ui.theme.PlainPrintTheme
import java.io.File

private object Routes {
    const val HOME = "home"
    const val PRINTERS = "printers"
    const val PRINT = "print"
    const val SCAN = "scan"
    const val EDITOR = "editor"
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingShareIntent(intent)

        setContent {
            PlainPrintTheme {
                PlainPrintApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingShareIntent(intent)
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        if (intent == null) return
        val uris = when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri = getParcelableExtraCompat<Uri>(intent, Intent.EXTRA_STREAM)
                if (uri != null) listOf(uri) else emptyList()
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                getParcelableArrayListExtraCompat<Uri>(intent, Intent.EXTRA_STREAM).orEmpty()
            }
            else -> emptyList()
        }
        if (uris.isNotEmpty()) {
            viewModel.importDocuments(uris, openPrintScreen = true)
        }
    }

    @Suppress("DEPRECATION")
    private inline fun <reified T : android.os.Parcelable> getParcelableExtraCompat(
        intent: Intent,
        key: String
    ): T? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, T::class.java)
        } else {
            intent.getParcelableExtra(key)
        }

    @Suppress("DEPRECATION")
    private inline fun <reified T : android.os.Parcelable> getParcelableArrayListExtraCompat(
        intent: Intent,
        key: String
    ): ArrayList<T>? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(key, T::class.java)
        } else {
            intent.getParcelableArrayListExtra(key)
        }
}

@Composable
private fun PlainPrintApp(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pickerTargetIsEditor by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            if (pickerTargetIsEditor) {
                val append = state.editorPages.isNotEmpty()
                viewModel.openEditorFromUris(uris, append = append)
            } else {
                viewModel.importDocuments(uris)
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            if (pickerTargetIsEditor) {
                val append = state.editorPages.isNotEmpty()
                viewModel.openEditorFromUris(listOf(uri), append = append)
            } else {
                viewModel.importDocuments(listOf(uri))
            }
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.setScanFolder(treeUri)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.openPrintEvents.collect {
            navController.navigate(Routes.PRINT) {
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    state.pendingCertApproval?.let { cert ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { viewModel.dismissPendingCertificate() },
            title = {
                androidx.compose.material3.Text(
                    if (cert.isFingerprintChanged) "Certificate Changed" else "Trust Printer Certificate?"
                )
            },
            text = {
                androidx.compose.foundation.layout.Column(
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
                ) {
                    androidx.compose.material3.Text(
                        if (cert.isFingerprintChanged) {
                            "${cert.host} presented a DIFFERENT self-signed certificate than the one you previously approved. Only continue if you reset or updated the printer."
                        } else {
                            "${cert.host}:${cert.port} uses a self-signed certificate on your local network. PlainPrint will pin this fingerprint only for this printer."
                        }
                    )
                    androidx.compose.material3.Text(
                        "SHA-256: ${cert.sha256Fingerprint}",
                        style = androidx.compose.material3.MaterialTheme.typography.labelSmall
                    )
                    if (!cert.previousFingerprint.isNullOrBlank()) {
                        androidx.compose.material3.Text(
                            "Previous: ${cert.previousFingerprint}",
                            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = { viewModel.approvePendingCertificate() }
                ) {
                    androidx.compose.material3.Text(
                        if (cert.isFingerprintChanged) "Trust New" else "Trust Printer"
                    )
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { viewModel.dismissPendingCertificate() }
                ) {
                    androidx.compose.material3.Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = CircleShape
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                enterTransition = {
                    slideInHorizontally(initialOffsetX = { it / 6 }, animationSpec = tween(280)) +
                        fadeIn(animationSpec = tween(240)) +
                        scaleIn(initialScale = 0.96f, animationSpec = tween(280))
                },
                exitTransition = {
                    slideOutHorizontally(targetOffsetX = { -it / 10 }, animationSpec = tween(240)) +
                        fadeOut(animationSpec = tween(180))
                },
                popEnterTransition = {
                    slideInHorizontally(initialOffsetX = { -it / 10 }, animationSpec = tween(260)) +
                        fadeIn(animationSpec = tween(240)) +
                        scaleIn(initialScale = 0.97f, animationSpec = tween(260))
                },
                popExitTransition = {
                    slideOutHorizontally(targetOffsetX = { it / 6 }, animationSpec = tween(240)) +
                        fadeOut(animationSpec = tween(180))
                }
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        state = state,
                        onOpenPrinters = { navController.navigate(Routes.PRINTERS) },
                        onRefreshStatus = { viewModel.refreshActivePrinterStatus() },
                        onOpenPrint = { navController.navigate(Routes.PRINT) },
                        onOpenScan = { navController.navigate(Routes.SCAN) },
                        onOpenEditor = { navController.navigate(Routes.EDITOR) },
                        onOpenRecent = { item ->
                            item.localUri?.let { rawUri ->
                                runCatching { Uri.parse(rawUri) }.getOrNull()?.let { uri ->
                                    viewModel.importDocuments(listOf(uri), openPrintScreen = true)
                                }
                            }
                        }
                    )
                }

                composable(Routes.PRINTERS) {
                    PrinterSetupScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onStartDiscovery = { viewModel.startDiscovery() },
                        onStopDiscovery = { viewModel.stopDiscovery() },
                        onSelectPrinter = { viewModel.selectPrinter(it) },
                        onRemovePrinter = { viewModel.removePrinter(it) },
                        onProbeManualIp = { ip, onDone ->
                            viewModel.probeAndAddManualIp(ip, onDone)
                        }
                    )
                }

                composable(Routes.PRINT) {
                    PrintScreen(
                        state = state,
                        documents = viewModel.documents,
                        onBack = { navController.popBackStack() },
                        onOpenPrinters = { navController.navigate(Routes.PRINTERS) },
                        onPickFiles = {
                            pickerTargetIsEditor = false
                            filePicker.launch(arrayOf("application/pdf", "image/*"))
                        },
                        onTakePhoto = {
                            pickerTargetIsEditor = false
                            val (file, uri) = viewModel.documents.createCameraCaptureUri()
                            pendingCameraFile = file
                            pendingCameraUri = uri
                            cameraLauncher.launch(uri)
                        },
                        onEditDocument = {
                            viewModel.openEditorFromPrintDocument {
                                navController.navigate(Routes.EDITOR) {
                                    launchSingleTop = true
                                }
                            }
                        },
                        onUpdateOptions = { viewModel.updatePrintOptions(it) },
                        onTogglePageIncluded = { viewModel.togglePrintPageIncluded(it) },
                        onSetPageSelection = { viewModel.setPrintPageSelection(it) },
                        onRefreshPrinter = { viewModel.refreshActivePrinterStatus() },
                        onPrint = { viewModel.submitPrintJob() },
                        onCancelJob = { viewModel.cancelActivePrintJob() }
                    )
                }

                composable(Routes.SCAN) {
                    ScanScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onLoadCapabilities = { viewModel.loadScannerCapabilities() },
                        onUpdateOptions = { viewModel.updateScanOptions(it) },
                        onStartScan = { append -> viewModel.startScan(append) },
                        onCancelScan = { viewModel.cancelScan() },
                        onRotatePage = { viewModel.rotateScannedPage(it) },
                        onRemovePage = { viewModel.removeScannedPage(it) },
                        onClearPages = { viewModel.clearScannedPages() },
                        onPickSaveFolder = { folderPicker.launch(null) },
                        onResetSaveFolder = { viewModel.setScanFolder(null) },
                        onSaveScans = { viewModel.saveScans(it) },
                        onShareScans = { viewModel.shareScans(it) },
                        onOpenSavedScan = { viewModel.openLastSavedScan() },
                        onPrintScans = {
                            viewModel.printScannedPages {
                                navController.navigate(Routes.PRINT) {
                                    launchSingleTop = true
                                }
                            }
                        },
                        onEditScans = {
                            viewModel.openEditorFromScannedPages {
                                navController.navigate(Routes.EDITOR) {
                                    launchSingleTop = true
                                }
                            }
                        }
                    )
                }

                composable(Routes.EDITOR) {
                    EditorScreen(
                        state = state,
                        editorEngine = viewModel.editorEngine,
                        onBack = { navController.popBackStack() },
                        onAddFiles = {
                            pickerTargetIsEditor = true
                            filePicker.launch(arrayOf("application/pdf", "image/*"))
                        },
                        onTakePhoto = {
                            pickerTargetIsEditor = true
                            val (file, uri) = viewModel.documents.createCameraCaptureUri()
                            pendingCameraFile = file
                            pendingCameraUri = uri
                            cameraLauncher.launch(uri)
                        },
                        onSelectPage = { viewModel.selectEditorPage(it) },
                        onMovePage = { from, to -> viewModel.moveEditorPage(from, to) },
                        onDuplicatePage = { viewModel.duplicateEditorPage(it) },
                        onDeletePage = { viewModel.deleteEditorPage(it) },
                        onRotatePage = { viewModel.rotateSelectedEditorPage() },
                        onUpdateCrop = { viewModel.updateSelectedPageCrop(it) },
                        onAutoTrim = { viewModel.autoTrimSelectedPage() },
                        onUpdateFilter = { viewModel.updateSelectedPageFilter(it) },
                        onApplyFilterAll = { viewModel.applyFilterToAllPages(it) },
                        onUpdateTone = { b, c -> viewModel.updateSelectedPageTone(b, c) },
                        onResetPageAdjustments = { viewModel.resetSelectedPageAdjustments() },
                        onAddRedaction = { viewModel.addRedactionBox(it) },
                        onAddTextStamp = { viewModel.addTextStamp(it) },
                        onAddSignature = { strokes, saveDefault ->
                            viewModel.addSignatureToSelectedPage(strokes, saveDefault)
                        },
                        onStampSavedSignature = { viewModel.stampSavedSignature() },
                        onMoveAnnotation = { id, dx, dy -> viewModel.moveAnnotation(id, dx, dy) },
                        onDeleteAnnotation = { viewModel.deleteAnnotation(it) },
                        onUpdateLayout = { viewModel.updateEditorLayout(it) },
                        onUpdatePrintOptions = { viewModel.updatePrintOptions(it) },
                        onToggleSheetPreview = { viewModel.setEditorSheetPreviewMode(it) },
                        onSelectSheetIndex = { viewModel.selectEditorSheetIndex(it) },
                        onSavePdf = { viewModel.exportEditorToDownloadsPdf() },
                        onSharePdf = { viewModel.shareEditorPdf() },
                        onPrintPrepared = {
                            viewModel.applyEditorToPrint {
                                navController.navigate(Routes.PRINT) {
                                    launchSingleTop = true
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}
