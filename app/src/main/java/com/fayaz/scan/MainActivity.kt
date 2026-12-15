package com.fayaz.scan

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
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
import com.fayaz.scan.data.Prefs
import com.fayaz.scan.ui.AppActions
import com.fayaz.scan.ui.AppTheme
import com.fayaz.scan.ui.BusyOverlay
import com.fayaz.scan.ui.DocScreen
import com.fayaz.scan.ui.EditScreen
import com.fayaz.scan.ui.FolderScreen
import com.fayaz.scan.ui.MainScreen
import com.fayaz.scan.ui.PageScreen
import com.fayaz.scan.ui.PickDocsScreen
import com.fayaz.scan.ui.QrResultDialog
import com.fayaz.scan.ui.SignaturesScreen
import com.fayaz.scan.ui.TextScreen
import com.fayaz.scan.ui.Work
import com.fayaz.scan.ui.findActivity
import com.fayaz.scan.ui.onMain
import com.fayaz.scan.ui.shareFiles
import com.fayaz.scan.ui.toast
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PDFBoxResourceLoader.init(applicationContext)
        val repo = DocRepository(applicationContext)
        val prefs = Prefs(applicationContext)
        setContent {
            AppTheme { ScannerApp(repo, prefs) }
        }
    }
}

/**
 * Screens are kept in a simple back stack of routes:
 *   "main", "folder/<name>", "doc/<id>[/export]", "page/<id>/<index>",
 *   "edit/<id>/<index>[/<tool>]", "text/<id>", "pick/<action>", "signatures"
 *
 * Scan modes: "new", "folder:<name>", "add:<id>", "id", "book", "ocr"
 */
@Composable
fun ScannerApp(repo: DocRepository, prefs: Prefs) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stack = rememberSaveable(
        saver = listSaver<SnapshotStateList<String>, String>(
            save = { it.toList() },
            restore = { it.toMutableStateList() },
        )
    ) { mutableStateListOf("main") }
    var version by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf<String?>(null) }
    var scanMode by rememberSaveable { mutableStateOf("new") }
    var importFolder by rememberSaveable { mutableStateOf("") }
    var qr by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    val nav: (String) -> Unit = { stack.add(it) }
    val replace: (String) -> Unit = { r -> if (stack.size > 1) stack[stack.lastIndex] = r else stack.add(r) }

    val work: Work = { label, block ->
        scope.launch {
            busy = label
            try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: Throwable) {
                toast(context, e.message ?: "Something went wrong")
            } finally {
                busy = null
                version++
            }
        }
    }

    // Google's on-device document scanner: auto edge detection, crop,
    // perspective correction, filters, shadow/stain cleaning and gallery import.
    fun scannerClient(pageLimit: Int) = GmsDocumentScanning.getClient(
        GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(pageLimit)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
    )

    val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uris = GmsDocumentScanningResult.fromActivityResultIntent(res.data)?.pages?.map { it.imageUri }.orEmpty()
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val mode = scanMode
        when {
            mode.startsWith("add:") -> work("Adding pages…") { repo.addPages(mode.removePrefix("add:"), uris) }
            mode == "id" -> work("Making ID card page…") {
                val id = repo.createIdCard(uris)
                onMain { nav("doc/$id") }
            }
            mode == "book" -> work("Splitting book pages…") {
                val id = repo.createBook(uris)
                onMain { nav("doc/$id") }
            }
            mode == "ocr" -> work("Saving…") {
                val id = repo.createDoc(uris)
                onMain { nav("text/$id") }
            }
            else -> work("Saving scan…") {
                val id = repo.createDoc(uris, folder = mode.removePrefix("folder:").takeIf { mode.startsWith("folder:") } ?: "")
                onMain { nav("doc/$id") }
            }
        }
    }

    val startScan: (String) -> Unit = { mode ->
        scanMode = mode
        val activity = context.findActivity()
        if (activity == null) {
            toast(context, "Scanner could not start")
        } else {
            if (mode == "id") toast(context, "Scan the front, then the back of the card")
            if (mode == "book") toast(context, "Photograph the open book flat; each photo is split into two pages")
            scannerClient(if (mode == "id") 2 else 100).getStartScanIntent(activity)
                .addOnSuccessListener { sender -> scanLauncher.launch(IntentSenderRequest.Builder(sender).build()) }
                .addOnFailureListener { e ->
                    toast(context, "Scanner unavailable: ${e.message ?: "please update Google Play services"}")
                }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { uris ->
        if (uris.isNotEmpty()) {
            val folder = importFolder
            work("Importing ${uris.size} photo${if (uris.size == 1) "" else "s"}…") {
                val id = repo.importImages(uris, folder)
                onMain { nav("doc/$id") }
            }
        }
    }

    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val folder = importFolder
            work("Importing PDF…") {
                val id = repo.importPdf(uri, folder)
                onMain { nav("doc/$id") }
            }
        }
    }

    val actions = AppActions(
        scan = startScan,
        importImages = { folder ->
            importFolder = folder
            galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        importPdf = { folder ->
            importFolder = folder
            pdfLauncher.launch(arrayOf("application/pdf"))
        },
        scanQr = {
            GmsBarcodeScanning.getClient(context).startScan()
                .addOnSuccessListener { b -> qr = (b.rawValue ?: b.displayValue ?: "") to (b.valueType == Barcode.TYPE_URL) }
                .addOnFailureListener { e -> toast(context, "QR scanner unavailable: ${e.message ?: "please update Google Play services"}") }
        },
        nav = nav,
        back = back,
        replace = replace,
    )

    BackHandler(enabled = stack.size > 1) { back() }

    val route = stack.last()
    val parts = route.split("/")
    Box(Modifier.fillMaxSize()) {
        key(route) {
            when (parts[0]) {
                "doc" -> DocScreen(
                    repo = repo,
                    prefs = prefs,
                    id = parts[1],
                    version = version,
                    autoExport = parts.getOrNull(2) == "export",
                    onBack = back,
                    onOpenPage = { i -> nav("page/${parts[1]}/$i") },
                    onEditPage = { i, tool -> nav("edit/${parts[1]}/$i" + (tool?.let { "/$it" } ?: "")) },
                    onAddPages = { startScan("add:${parts[1]}") },
                    onExtractText = { nav("text/${parts[1]}") },
                    work = work,
                )
                "page" -> PageScreen(
                    repo = repo,
                    id = parts[1],
                    startIndex = parts.getOrNull(2)?.toIntOrNull() ?: 0,
                    version = version,
                    onBack = back,
                    onEdit = { i -> nav("edit/${parts[1]}/$i") },
                    work = work,
                )
                "edit" -> EditScreen(
                    repo = repo,
                    id = parts[1],
                    index = parts.getOrNull(2)?.toIntOrNull() ?: 0,
                    startTool = parts.getOrNull(3),
                    onBack = back,
                    work = work,
                )
                "text" -> TextScreen(repo = repo, id = parts[1], onBack = back)
                "folder" -> FolderScreen(
                    repo = repo,
                    prefs = prefs,
                    folder = Uri.decode(route.removePrefix("folder/")),
                    version = version,
                    actions = actions,
                    work = work,
                )
                "pick" -> {
                    val action = parts.getOrNull(1) ?: ""
                    PickDocsScreen(repo, action, version, onBack = back) { ids ->
                        val first = ids.firstOrNull() ?: return@PickDocsScreen
                        when (action) {
                            "merge" -> work("Merging…") {
                                val id = repo.merge(ids)
                                onMain { replace("doc/$id") }
                            }
                            "jpg" -> work("Saving images…") {
                                val doc = repo.get(first) ?: error("Document not found")
                                val where = repo.saveImagesToGallery(doc)
                                onMain { toast(context, "Saved to $where"); back() }
                            }
                            "images" -> work("Preparing images…") {
                                val doc = repo.get(first) ?: error("Document not found")
                                val files = repo.exportAllImages(doc)
                                onMain { back(); shareFiles(context, files, "image/jpeg") }
                            }
                            "sign" -> {
                                val last = (repo.get(first)?.pages?.size ?: 1) - 1
                                replace("edit/$first/${last.coerceAtLeast(0)}/sign")
                            }
                            else -> replace("doc/$first/export")
                        }
                    }
                }
                "signatures" -> SignaturesScreen(repo, onBack = back, work = work)
                else -> MainScreen(repo, prefs, version, actions, work)
            }
        }
        qr?.let { (value, isUrl) -> QrResultDialog(value, isUrl) { qr = null } }
        busy?.let { BusyOverlay(it) }
    }
}
