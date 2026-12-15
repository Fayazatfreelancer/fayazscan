@file:OptIn(ExperimentalMaterial3Api::class)

package com.fayaz.scan.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.fayaz.scan.data.DocRepository
import com.fayaz.scan.data.ImageTools
import com.fayaz.scan.data.Prefs
import com.fayaz.scan.data.ScanDoc
import java.io.File

// ---------- one folder ----------

@Composable
fun FolderScreen(repo: DocRepository, prefs: Prefs, folder: String, version: Int, actions: AppActions, work: Work) {
    val m = rememberDocManager()
    val all = folder.isEmpty()
    val docs = remember(version) { prefs.sorted(repo.listDocs().filter { all || it.folder == folder }) }
    BackHandler(enabled = m.selected.isNotEmpty()) { m.selected = emptySet() }
    Scaffold(
        topBar = {
            if (m.selected.isNotEmpty()) {
                DocSelectionBar(m, repo, prefs, actions, work)
            } else {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = actions.back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                    title = { Text(if (all) "All documents" else folder) },
                    actions = {
                        IconButton(onClick = { actions.importImages(folder) }) { Icon(Icons.Filled.PhotoLibrary, "Import photos") }
                    },
                )
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { actions.scan(if (all) "new" else "folder:$folder") },
                icon = { Icon(Icons.Filled.CameraAlt, null) },
                text = { Text("Scan") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { pad ->
        if (docs.isEmpty()) {
            EmptyHint(
                "This folder is empty",
                "Tap Scan to add a document here, or move documents in from their ⋮ menu.",
                Modifier.padding(pad),
            )
        } else {
            DocList(
                docs = docs,
                grid = prefs.grid,
                selected = m.selected,
                cb = docCallbacks(m, repo, prefs, actions, work),
                modifier = Modifier
                    .padding(pad)
                    .fillMaxSize(),
            )
        }
    }
    DocManagerDialogs(m, repo, work)
}

// ---------- choose documents for a tool ----------

@Composable
fun PickDocsScreen(repo: DocRepository, action: String, version: Int, onBack: () -> Unit, onDone: (List<String>) -> Unit) {
    val docs = remember(version) { repo.listDocs() }
    val multi = action == "merge"
    val picked = remember { mutableStateListOf<String>() }
    val title = when (action) {
        "merge" -> "Choose documents to merge"
        "jpg" -> "Save which document as JPG?"
        "images" -> "Share which document as images?"
        "sign" -> "Sign which document?"
        else -> "Choose a document"
    }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text(title) },
            )
        },
        bottomBar = {
            if (multi) {
                Surface(shadowElevation = 8.dp) {
                    Button(
                        onClick = { onDone(picked.toList()) },
                        enabled = picked.size >= 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    ) {
                        Text(if (picked.size < 2) "Pick at least 2 (in order)" else "Merge ${picked.size} documents")
                    }
                }
            }
        },
    ) { pad ->
        if (docs.isEmpty()) {
            EmptyHint("No documents yet", "Scan or import a document first.", Modifier.padding(pad))
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .padding(pad)
                    .fillMaxSize(),
            ) {
                items(docs, key = { it.id }) { d ->
                    PickRow(d, picked.indexOf(d.id).takeIf { it >= 0 }?.plus(1), multi) {
                        if (!multi) onDone(listOf(d.id))
                        else if (d.id in picked) picked.remove(d.id) else picked.add(d.id)
                    }
                }
            }
        }
    }
}

@Composable
private fun PickRow(doc: ScanDoc, order: Int?, multi: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (order != null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            PageThumb(doc.thumb, Modifier.size(width = 48.dp, height = 62.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(doc.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text(
                    "${DocRepository.formatDate(doc.created)} • ${doc.pages.size} pages",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (multi) {
                if (order != null) {
                    Box(
                        Modifier
                            .size(28.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Text("$order", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold) }
                } else {
                    Icon(Icons.Filled.RadioButtonUnchecked, null, tint = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}

// ---------- signatures ----------

@Composable
fun SignaturesScreen(repo: DocRepository, onBack: () -> Unit, work: Work) {
    var refresh by remember { mutableStateOf(0) }
    val signs = remember(refresh) { repo.signatures() }
    var pad by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<File?>(null) }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("My signatures") },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { pad = true },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("New signature") },
            )
        },
    ) { p ->
        if (signs.isEmpty()) {
            EmptyHint("No signatures yet", "Draw your signature once, then add it to any page from Edit → Sign.", Modifier.padding(p))
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(p),
            ) {
                items(signs, key = { it.name }) { f ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = f,
                                contentDescription = "Signature",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(90.dp)
                                    .padding(12.dp),
                            )
                            IconButton(onClick = { toDelete = f }) { Icon(Icons.Filled.Delete, "Delete", tint = Color(0xFF444444)) }
                        }
                    }
                }
            }
        }
    }
    if (pad) {
        SignaturePadDialog(onDismiss = { pad = false }, onSave = { bmp ->
            pad = false
            work("Saving signature…") {
                repo.saveSignature(bmp)
                onMain { refresh++ }
            }
        })
    }
    toDelete?.let { f ->
        ConfirmDialog("Delete signature?", "It will be removed from this phone.", "Delete", { toDelete = null }) {
            toDelete = null
            repo.deleteSignature(f)
            refresh++
        }
    }
}

/** A white pad to draw a signature with a finger. Saved with a transparent background. */
@Composable
fun SignaturePadDialog(onDismiss: () -> Unit, onSave: (Bitmap) -> Unit) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    val current = remember { mutableStateListOf<Offset>() }
    var color by remember { mutableStateOf(Color(0xFF0B1F66)) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val penPx = with(density) { 3.5.dp.toPx() }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Draw your signature", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .background(Color.White, RoundedCornerShape(12.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        .onSizeChanged { size = it }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { o -> current.clear(); current.add(o) },
                                onDrag = { change, _ -> change.consume(); current.add(change.position) },
                                onDragEnd = { strokes.add(current.toList()); current.clear() },
                                onDragCancel = { current.clear() },
                            )
                        },
                ) {
                    if (strokes.isEmpty() && current.isEmpty()) {
                        Text("Sign here", color = Color(0xFFBBBBBB), modifier = Modifier.align(Alignment.Center))
                    }
                    Canvas(Modifier.fillMaxSize()) {
                        (strokes + listOf(current.toList())).forEach { pts ->
                            if (pts.isNotEmpty()) {
                                val path = Path().apply {
                                    moveTo(pts[0].x, pts[0].y)
                                    pts.drop(1).forEach { lineTo(it.x, it.y) }
                                }
                                drawPath(path, color, style = Stroke(width = penPx, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(Color(0xFF0B1F66), Color.Black, Color(0xFFB91C1C)).forEach { c ->
                        Box(
                            Modifier
                                .size(30.dp)
                                .background(c, CircleShape)
                                .border(if (c == color) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                .clickable { color = c },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = { strokes.clear(); current.clear() }) { Text("Clear") }
                }
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(
                        enabled = strokes.isNotEmpty() && size.width > 0,
                        onClick = {
                            val bmp = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
                            val canvas = android.graphics.Canvas(bmp)
                            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                this.color = color.toArgb()
                                style = android.graphics.Paint.Style.STROKE
                                strokeWidth = penPx
                                strokeCap = android.graphics.Paint.Cap.ROUND
                                strokeJoin = android.graphics.Paint.Join.ROUND
                            }
                            strokes.forEach { pts ->
                                if (pts.isEmpty()) return@forEach
                                val p = android.graphics.Path()
                                p.moveTo(pts[0].x, pts[0].y)
                                if (pts.size == 1) p.lineTo(pts[0].x + 0.5f, pts[0].y)
                                pts.drop(1).forEach { p.lineTo(it.x, it.y) }
                                canvas.drawPath(p, paint)
                            }
                            onSave(ImageTools.trimTransparent(bmp))
                        },
                    ) { Text("Save") }
                }
            }
        }
    }
}

// ---------- QR result ----------

@Composable
fun QrResultDialog(value: String, isUrl: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("QR / barcode") },
        text = { SelectionContainer { Text(value.ifBlank { "(empty)" }, style = MaterialTheme.typography.bodyLarge) } },
        confirmButton = {
            if (isUrl) {
                TextButton(onClick = {
                    onDismiss()
                    try {
                        context.startActivity(
                            android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(value))
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (e: Exception) {
                        toast(context, "No app can open this link")
                    }
                }) { Text("Open link") }
            } else {
                TextButton(onClick = { onDismiss(); shareText(context, value) }) { Text("Share") }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                clipboard.setText(AnnotatedString(value))
                toast(context, "Copied")
                onDismiss()
            }) { Text("Copy") }
        },
    )
}
