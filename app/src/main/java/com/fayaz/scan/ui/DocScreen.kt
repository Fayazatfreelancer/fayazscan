@file:OptIn(ExperimentalMaterial3Api::class)

package com.fayaz.scan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fayaz.scan.data.DocRepository
import com.fayaz.scan.data.Prefs

@Composable
fun DocScreen(
    repo: DocRepository,
    prefs: Prefs,
    id: String,
    version: Int,
    autoExport: Boolean,
    onBack: () -> Unit,
    onOpenPage: (Int) -> Unit,
    onEditPage: (Int, String?) -> Unit,
    onAddPages: () -> Unit,
    onExtractText: () -> Unit,
    work: Work,
) {
    val context = LocalContext.current
    val doc = remember(id, version) { repo.get(id) }
    if (doc == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var move by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var export by rememberSaveable { mutableStateOf(autoExport) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = {
                    Column(Modifier.clickable { rename = true }) {
                        Text(doc.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${doc.pages.size} page${if (doc.pages.size == 1) "" else "s"}" + if (doc.folder.isNotEmpty()) " • ${doc.folder}" else "",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { rename = true }) { Icon(Icons.Filled.Edit, "Rename") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("PDF options (watermark, password)") },
                                leadingIcon = { Icon(Icons.Filled.Settings, null) },
                                onClick = { menu = false; export = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Sign") },
                                leadingIcon = { Icon(Icons.Filled.Gesture, null) },
                                onClick = { menu = false; onEditPage(doc.pages.lastIndex.coerceAtLeast(0), "sign") },
                            )
                            DropdownMenuItem(
                                text = { Text("Save as JPG to gallery") },
                                leadingIcon = { Icon(Icons.Filled.Image, null) },
                                onClick = {
                                    menu = false
                                    work("Saving images…") {
                                        val where = repo.saveImagesToGallery(doc)
                                        onMain { toast(context, "Saved to $where") }
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Share as images") },
                                leadingIcon = { Icon(Icons.Filled.Collections, null) },
                                onClick = {
                                    menu = false
                                    work("Preparing images…") {
                                        val files = repo.exportAllImages(doc)
                                        onMain { shareFiles(context, files, "image/jpeg") }
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Move to folder") },
                                leadingIcon = { Icon(Icons.Filled.DriveFileMove, null) },
                                onClick = { menu = false; move = true },
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Delete document") },
                                leadingIcon = { Icon(Icons.Filled.Delete, null) },
                                onClick = { menu = false; delete = true },
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            BottomAppBar {
                ActionItem(Icons.Filled.AddAPhoto, "Add pages", onAddPages)
                ActionItem(Icons.Filled.Tune, "Edit") { onEditPage(0, null) }
                ActionItem(Icons.Filled.Share, "Share") {
                    work("Preparing PDF…") {
                        val pdf = repo.buildPdf(doc, prefs.pdfOptions())
                        onMain { shareFile(context, pdf, "application/pdf") }
                    }
                }
                ActionItem(Icons.Filled.Download, "Save PDF") {
                    work("Saving PDF…") {
                        val where = repo.saveToDownloads(doc, prefs.pdfOptions())
                        onMain { toast(context, "Saved to $where") }
                    }
                }
                ActionItem(Icons.Filled.TextFields, "Get text", onExtractText)
            }
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .padding(pad)
                .fillMaxSize(),
        ) {
            itemsIndexed(doc.pages, key = { _, f -> f.name }) { i, f ->
                Box {
                    PageThumb(
                        f,
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.72f)
                            .clickable { onOpenPage(i) },
                    )
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(8.dp)
                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                    ) {
                        Text("${i + 1}", color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }

    if (rename) {
        RenameDialog(
            initial = doc.name,
            onDismiss = { rename = false },
            onConfirm = { name ->
                rename = false
                work("Renaming…") { repo.rename(id, name) }
            },
        )
    }
    if (move) {
        val folders = remember { repo.folders() }
        FolderPickerDialog(folders, onDismiss = { move = false }, onPick = { f ->
            move = false
            work("Moving…") { repo.moveToFolder(listOf(id), f) }
        })
    }
    if (export) {
        ExportDialog(
            initial = prefs.pdfOptions(),
            onDismiss = { export = false },
            onShare = { opts ->
                export = false
                work("Preparing PDF…") {
                    val pdf = repo.buildPdf(doc, opts)
                    onMain { shareFile(context, pdf, "application/pdf") }
                }
            },
            onSave = { opts ->
                export = false
                work("Saving PDF…") {
                    val where = repo.saveToDownloads(doc, opts)
                    onMain { toast(context, "Saved to $where") }
                }
            },
        )
    }
    if (delete) {
        ConfirmDialog(
            title = "Delete document?",
            message = "\"${doc.name}\" will be removed from this phone.",
            confirmLabel = "Delete",
            onDismiss = { delete = false },
            onConfirm = {
                delete = false
                work("Deleting…") { repo.delete(id) }
            },
        )
    }
}
