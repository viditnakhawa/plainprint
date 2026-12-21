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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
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

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importDocuments(uris)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            viewModel.importDocuments(listOf(uri))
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

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            NavHost(
                navController = navController,
                startDestination = Routes.HOME
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        state = state,
                        onOpenPrinters = { navController.navigate(Routes.PRINTERS) },
                        onRefreshStatus = { viewModel.refreshActivePrinterStatus() },
                        onOpenPrint = { navController.navigate(Routes.PRINT) },
                        onOpenScan = { navController.navigate(Routes.SCAN) },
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
                        onBack = { navController.popBackStack() },
                        onPickFiles = {
                            filePicker.launch(arrayOf("application/pdf", "image/*"))
                        },
                        onTakePhoto = {
                            val (file, uri) = viewModel.documents.createCameraCaptureUri()
                            pendingCameraFile = file
                            pendingCameraUri = uri
                            cameraLauncher.launch(uri)
                        },
                        onClearDocument = { viewModel.clearPrintDocument() },
                        onUpdateOptions = { viewModel.updatePrintOptions(it) },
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
                        onSavePdf = { viewModel.saveScansAsPdf() },
                        onSaveImages = { viewModel.saveScansAsImages() },
                        onSharePdf = { viewModel.shareScansAsPdf() },
                        onPrintScans = {
                            viewModel.printScannedPages {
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
