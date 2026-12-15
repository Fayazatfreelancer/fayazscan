@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package com.fayaz.scan.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fayaz.scan.data.DocRepository
import com.fayaz.scan.data.PageSize
import com.fayaz.scan.data.PdfOptions
import com.fayaz.scan.data.Quality
import com.fayaz.scan.data.ScanDoc

/** What the document list can ask its screen to do. */
class DocCallbacks(
    val open: (ScanDoc) -> Unit,
    val toggleSelect: (ScanDoc) -> Unit,
    val share: (ScanDoc) -> Unit,
    val rename: (ScanDoc) -> Unit,
    val move: (ScanDoc) -> Unit,
    val delete: (ScanDoc) -> Unit,
)

/** Documents as a list or a grid. Long-press starts selecting. */
@Composable
fun DocList(
    docs: List<ScanDoc>,
    grid: Boolean,
    selected: Set<String>,
    cb: DocCallbacks,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
) {
    val selecting = selected.isNotEmpty()
    val tap: (ScanDoc) -> Unit = { if (selecting) cb.toggleSelect(it) else cb.open(it) }
    if (grid) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = modifier,
        ) {
            if (header != null) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { header() }
            items(docs, key = { it.id }) { d ->
                DocGridCard(d, d.id in selected, selecting, { tap(d) }, { cb.toggleSelect(d) }, cb)
            }
        }
    } else {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = modifier,
        ) {
            if (header != null) item { header() }
            items(docs, key = { it.id }) { d ->
                DocRowCard(d, d.id in selected, selecting, { tap(d) }, { cb.toggleSelect(d) }, cb)
            }
        }
    }
}

private fun pagesLabel(n: Int) = "$n page${if (n == 1) "" else "s"}"

@Composable
private fun DocRowCard(
    doc: ScanDoc,
    isSelected: Boolean,
    selecting: Boolean,
    onTap: () -> Unit,
    onLong: () -> Unit,
    cb: DocCallbacks,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onTap, onLongClick = onLong),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            PageThumb(doc.thumb, Modifier.size(width = 60.dp, height = 78.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(doc.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(
                    DocRepository.formatDate(doc.created),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Badge(pagesLabel(doc.pages.size))
                    if (doc.folder.isNotEmpty()) {
                        Spacer(Modifier.width(6.dp))
                        Badge(doc.folder, icon = true)
                    }
                }
            }
            if (selecting) {
                SelectMark(isSelected)
            } else {
                IconButton(onClick = { cb.share(doc) }) { Icon(Icons.Filled.Share, "Share", tint = MaterialTheme.colorScheme.primary) }
                DocMenu(doc, cb)
            }
        }
    }
}

@Composable
private fun DocGridCard(
    doc: ScanDoc,
    isSelected: Boolean,
    selecting: Boolean,
    onTap: () -> Unit,
    onLong: () -> Unit,
    cb: DocCallbacks,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onTap, onLongClick = onLong),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Box {
            PageThumb(
                doc.thumb,
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.78f)
                    .padding(8.dp),
            )
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(14.dp)
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text("${doc.pages.size}", color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.labelSmall)
            }
            if (selecting) Box(Modifier.align(Alignment.TopEnd).padding(10.dp)) { SelectMark(isSelected) }
        }
        Row(Modifier.padding(start = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(doc.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    DocRepository.formatDate(doc.created),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            if (!selecting) DocMenu(doc, cb)
        }
    }
}

@Composable
private fun Badge(text: String, icon: Boolean = false) {
    Row(
        Modifier
            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon) {
            Icon(Icons.Filled.Folder, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.width(3.dp))
        }
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1)
    }
}

@Composable
private fun SelectMark(on: Boolean) {
    Icon(
        if (on) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
        contentDescription = if (on) "Selected" else "Not selected",
        tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        modifier = Modifier.padding(8.dp),
    )
}

@Composable
private fun DocMenu(doc: ScanDoc, cb: DocCallbacks) {
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Filled.Edit, null) }, onClick = { menu = false; cb.rename(doc) })
            DropdownMenuItem(text = { Text("Share PDF") }, leadingIcon = { Icon(Icons.Filled.Share, null) }, onClick = { menu = false; cb.share(doc) })
            DropdownMenuItem(text = { Text("Move to folder") }, leadingIcon = { Icon(Icons.Filled.DriveFileMove, null) }, onClick = { menu = false; cb.move(doc) })
            DropdownMenuItem(text = { Text("Select") }, leadingIcon = { Icon(Icons.Filled.CheckCircle, null) }, onClick = { menu = false; cb.toggleSelect(doc) })
            DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Filled.Delete, null) }, onClick = { menu = false; cb.delete(doc) })
        }
    }
}

/** Top bar shown while documents are selected. */
@Composable
fun SelectionBar(
    count: Int,
    onClose: () -> Unit,
    onShare: () -> Unit,
    onMove: () -> Unit,
    onMerge: () -> Unit,
    onDelete: () -> Unit,
) {
    TopAppBar(
        navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Cancel") } },
        title = { Text("$count selected") },
        actions = {
            IconButton(onClick = onShare) { Icon(Icons.Filled.Share, "Share") }
            IconButton(onClick = onMove) { Icon(Icons.Filled.DriveFileMove, "Move") }
            if (count >= 2) IconButton(onClick = onMerge) { Icon(Icons.Filled.CallMerge, "Merge") }
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Delete") }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            navigationIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            actionIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    )
}

/** Lets the user pick a folder, the main list, or type a new folder name. */
@Composable
fun FolderPickerDialog(folders: List<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to") },
        text = {
            Column(Modifier.heightIn(max = 420.dp)) {
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    item { FolderOption(Icons.Filled.Home, "Main list (no folder)") { onPick("") } }
                    items(folders) { f -> FolderOption(Icons.Filled.Folder, f) { onPick(f) } }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New folder") },
                    leadingIcon = { Icon(Icons.Filled.CreateNewFolder, null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = newName.isNotBlank(), onClick = { onPick(newName.trim()) }) { Text("Create & move") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun FolderOption(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** PDF settings: page size, quality, watermark and password. */
@Composable
fun ExportDialog(
    initial: PdfOptions,
    onDismiss: () -> Unit,
    onShare: (PdfOptions) -> Unit,
    onSave: (PdfOptions) -> Unit,
) {
    var size by remember { mutableStateOf(initial.pageSize) }
    var quality by remember { mutableStateOf(initial.quality) }
    var watermark by remember { mutableStateOf(initial.watermark) }
    var password by remember { mutableStateOf(initial.password) }
    val options = PdfOptions(size, quality, watermark.trim(), password)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("PDF options") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Page size", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PageSize.entries.forEach { p -> FilterChip(selected = size == p, onClick = { size = p }, label = { Text(p.label) }) }
                }
                Text("Quality", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Quality.entries.forEach { q -> FilterChip(selected = quality == q, onClick = { quality = q }, label = { Text(q.label) }) }
                }
                OutlinedTextField(
                    value = watermark,
                    onValueChange = { watermark = it },
                    label = { Text("Watermark text (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("PDF password (optional)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (password.isNotEmpty()) {
                    Text(
                        "Anyone opening this PDF will need the password. Keep it somewhere safe.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onShare(options) }) { Text("Share") } },
        dismissButton = { TextButton(onClick = { onSave(options) }) { Text("Save to phone") } },
    )
}

/** A rounded tile used on the Tools tab and the home quick actions. */
@Composable
fun ToolTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(52.dp)
                .background(tint.copy(alpha = 0.14f), RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
fun EmptyHint(title: String, message: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}
