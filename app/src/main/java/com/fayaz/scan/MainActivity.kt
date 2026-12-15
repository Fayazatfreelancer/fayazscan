package com.fayaz.scan

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.fayaz.scan.data.DocRepository
import com.fayaz.scan.ui.AppTheme
import com.fayaz.scan.ui.BusyOverlay
import com.fayaz.scan.ui.DocScreen
import com.fayaz.scan.ui.HomeScreen
import com.fayaz.scan.ui.PageScreen
import com.fayaz.scan.ui.TextScreen
import com.fayaz.scan.ui.Work
import com.fayaz.scan.ui.findActivity
import com.fayaz.scan.ui.onMain
import com.fayaz.scan.ui.toast
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = DocRepository(applicationContext)
        setContent {
            AppTheme { ScannerApp(repo) }
        }
    }
}

/**
 * Screens are kept in a simple back stack of routes:
 *   "home", "doc/<id>", "page/<id>/<index>", "text/<id>"
 */
@Composable
fun ScannerApp(repo: DocRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stack = rememberSaveable(
        saver = listSaver<SnapshotStateList<String>, String>(
            save = { it.toList() },
            restore = { it.toMutableStateList() },
        )
    ) { mutableStateListOf("home") }
    var version by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf<String?>(null) }
    var addTarget by rememberSaveable { mutableStateOf("") }

    val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }

    val work: Work = { label, block ->
        scope.launch {
            busy = label
            try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: Exception) {
                toast(context, e.message ?: "Something went wrong")
            } finally {
                busy = null
                version++
            }
        }
    }

    // Google's on-device document scanner: auto edge detection, crop,
    // perspective correction, filters, shadow/stain cleaning and gallery import.
    val scanner = remember {
        GmsDocumentScanning.getClient(
            GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true)
                .setPageLimit(100)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                .build()
        )
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val uris = GmsDocumentScanningResult.fromActivityResultIntent(res.data)
                ?.pages?.map { it.imageUri }.orEmpty()
            val target = addTarget
            if (uris.isNotEmpty()) {
                if (target.isEmpty()) {
                    work("Saving scan…") {
                        val id = repo.createDoc(uris)
                        onMain { stack.add("doc/$id") }
                    }
                } else {
                    work("Adding pages…") { repo.addPages(target, uris) }
                }
            }
        }
    }

    val startScan: (String) -> Unit = { target ->
        addTarget = target
        val activity = context.findActivity()
        if (activity == null) {
            toast(context, "Scanner could not start")
        } else {
            scanner.getStartScanIntent(activity)
                .addOnSuccessListener { sender ->
                    launcher.launch(IntentSenderRequest.Builder(sender).build())
                }
                .addOnFailureListener { e ->
                    toast(context, "Scanner unavailable: ${e.message ?: "please update Google Play services"}")
                }
        }
    }

    BackHandler(enabled = stack.size > 1) { back() }

    val route = stack.last()
    Box(Modifier.fillMaxSize()) {
        key(route) {
            when {
                route.startsWith("doc/") -> {
                    val id = route.removePrefix("doc/")
                    DocScreen(
                        repo = repo,
                        id = id,
                        version = version,
                        onBack = back,
                        onOpenPage = { i -> stack.add("page/$id/$i") },
                        onAddPages = { startScan(id) },
                        onExtractText = { stack.add("text/$id") },
                        work = work,
                    )
                }
                route.startsWith("page/") -> {
                    val parts = route.split("/")
                    PageScreen(
                        repo = repo,
                        id = parts[1],
                        startIndex = parts.getOrNull(2)?.toIntOrNull() ?: 0,
                        version = version,
                        onBack = back,
                        work = work,
                    )
                }
                route.startsWith("text/") -> {
                    TextScreen(repo = repo, id = route.removePrefix("text/"), onBack = back)
                }
                else -> {
                    HomeScreen(
                        repo = repo,
                        version = version,
                        onOpen = { id -> stack.add("doc/$id") },
                        onScan = { startScan("") },
                        work = work,
                    )
                }
            }
        }
        busy?.let { BusyOverlay(it) }
    }
}
