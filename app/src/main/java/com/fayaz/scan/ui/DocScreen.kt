@file:OptIn(ExperimentalMaterial3Api::class)

package com.fayaz.scan.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fayaz.scan.data.DocRepository

@Composable
fun DocScreen(
    repo: DocRepository,
    id: String,
    version: Int,
    onBack: () -> Unit,
    onOpenPage: (Int) -> Unit,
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

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(doc.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${doc.pages.size} page${if (doc.pages.size == 1) "" else "s"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { rename = true }) { Icon(Icons.Filled.Edit, "Rename") }
                    IconButton(onClick = { delete = true }) { Icon(Icons.Filled.Delete, "Delete") }
                },
            )
        },
        bottomBar = {
            BottomAppBar {
                ActionItem(Icons.Filled.AddAPhoto, "Add pages", onAddPages)
                ActionItem(Icons.Filled.Share, "Share PDF") {
                    work("Preparing PDF…") {
                        val pdf = repo.buildPdf(doc)
                        onMain { shareFile(context, pdf, "application/pdf") }
                    }
                }
                ActionItem(Icons.Filled.Download, "Save PDF") {
                    work("Saving PDF…") {
                        val where = repo.saveToDownloads(doc)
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
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    PageThumb(
                        f,
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.72f)
                            .clickable { onOpenPage(i) },
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("${i + 1}", style = MaterialTheme.typography.labelMedium)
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
