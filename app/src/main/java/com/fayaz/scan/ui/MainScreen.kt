@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.fayaz.scan.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.BrandingWatermark
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fayaz.scan.R
import com.fayaz.scan.data.DocRepository
import com.fayaz.scan.data.PageSize
import com.fayaz.scan.data.Prefs
import com.fayaz.scan.data.Quality
import com.fayaz.scan.data.ScanDoc
import com.fayaz.scan.data.SortOrder

/** Everything screens can ask the app to do (scan, import, navigate). */
class AppActions(
    val scan: (mode: String) -> Unit,
    val importImages: (folder: String) -> Unit,
    val importPdf: (folder: String) -> Unit,
    val scanQr: () -> Unit,
    val nav: (route: String) -> Unit,
    val back: () -> Unit,
    val replace: (route: String) -> Unit,
)

fun folderRoute(name: String) = "folder/" + Uri.encode(name)

// ---------- shared document actions (selection, rename, move, delete) ----------

class DocManager {
    var selected by mutableStateOf(setOf<String>())
    var renameDoc by mutableStateOf<ScanDoc?>(null)
    var moveIds by mutableStateOf<Set<String>?>(null)
    var deleteIds by mutableStateOf<Set<String>?>(null)

    fun toggle(id: String) {
        selected = if (id in selected) selected - id else selected + id
    }
}

@Composable
fun rememberDocManager() = remember { DocManager() }

@Composable
fun docCallbacks(m: DocManager, repo: DocRepository, prefs: Prefs, actions: AppActions, work: Work): DocCallbacks {
    val context = LocalContext.current
    return DocCallbacks(
        open = { actions.nav("doc/${it.id}") },
        toggleSelect = { m.toggle(it.id) },
        share = { d ->
            work("Preparing PDF…") {
                val pdf = repo.buildPdf(d, prefs.pdfOptions())
                onMain { shareFile(context, pdf, "application/pdf") }
            }
        },
        rename = { m.renameDoc = it },
        move = { m.moveIds = setOf(it.id) },
        delete = { m.deleteIds = setOf(it.id) },
    )
}

@Composable
fun DocSelectionBar(m: DocManager, repo: DocRepository, prefs: Prefs, actions: AppActions, work: Work) {
    val context = LocalContext.current
    SelectionBar(
        count = m.selected.size,
        onClose = { m.selected = emptySet() },
        onShare = {
            val ids = m.selected.toList()
            work("Preparing PDFs…") {
                val files = ids.mapNotNull { repo.get(it) }.map { repo.buildPdf(it, prefs.pdfOptions()) }
                onMain { shareFiles(context, files, "application/pdf") }
            }
        },
        onMove = { m.moveIds = m.selected },
        onMerge = {
            val ids = m.selected.toList()
            work("Merging…") {
                val id = repo.merge(ids)
                onMain {
                    m.selected = emptySet()
                    actions.nav("doc/$id")
                }
            }
        },
        onDelete = { m.deleteIds = m.selected },
    )
}

@Composable
fun DocManagerDialogs(m: DocManager, repo: DocRepository, work: Work) {
    m.renameDoc?.let { d ->
        RenameDialog(
            initial = d.name,
            onDismiss = { m.renameDoc = null },
            onConfirm = { name ->
                m.renameDoc = null
                work("Renaming…") { repo.rename(d.id, name) }
            },
        )
    }
    m.moveIds?.let { ids ->
        val folders = remember { repo.folders() }
        FolderPickerDialog(
            folders = folders,
            onDismiss = { m.moveIds = null },
            onPick = { f ->
                m.moveIds = null
                m.selected = emptySet()
                work("Moving…") { repo.moveToFolder(ids, f) }
            },
        )
    }
    m.deleteIds?.let { ids ->
        ConfirmDialog(
            title = if (ids.size == 1) "Delete document?" else "Delete ${ids.size} documents?",
            message = "They will be removed from this phone. This can't be undone.",
            confirmLabel = "Delete",
            onDismiss = { m.deleteIds = null },
            onConfirm = {
                m.deleteIds = null
                m.selected = emptySet()
                work("Deleting…") { ids.forEach { repo.delete(it) } }
            },
        )
    }
}

// ---------- main screen with bottom tabs ----------

@Composable
fun MainScreen(repo: DocRepository, prefs: Prefs, version: Int, actions: AppActions, work: Work) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val m = rememberDocManager()
    BackHandler(enabled = m.selected.isNotEmpty()) { m.selected = emptySet() }
    BackHandler(enabled = m.selected.isEmpty() && tab != 0) { tab = 0 }

    Scaffold(
        topBar = {
            if (m.selected.isNotEmpty()) {
                DocSelectionBar(m, repo, prefs, actions, work)
            } else {
                TopAppBar(
                    title = {
                        Text(
                            when (tab) {
                                1 -> "Files"
                                2 -> "Tools"
                                3 -> "Me"
                                else -> stringResource(R.string.app_name)
                            },
                            fontWeight = FontWeight.Bold,
                            color = if (tab == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    actions = {
                        IconButton(onClick = actions.scanQr) { Icon(Icons.Filled.QrCodeScanner, "Scan QR code") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            }
        },
        bottomBar = { MainBottomBar(tab, onTab = { tab = it; m.selected = emptySet() }, onScan = { actions.scan("new") }) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        Box(
            Modifier
                .padding(pad)
                .fillMaxSize()
        ) {
            when (tab) {
                1 -> FilesTab(repo, version, actions, work)
                2 -> ToolsTab(actions)
                3 -> MeTab(prefs, actions)
                else -> HomeTab(repo, prefs, version, actions, m, work, onAllTools = { tab = 2 })
            }
        }
    }
    DocManagerDialogs(m, repo, work)
}

@Composable
private fun MainBottomBar(tab: Int, onTab: (Int) -> Unit, onScan: () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shadowElevation = 10.dp,
        ) {
            Row(
                Modifier
                    .navigationBarsPadding()
                    .height(62.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NavItem(Icons.Filled.Home, "Home", tab == 0, Modifier.weight(1f)) { onTab(0) }
                NavItem(Icons.Filled.Folder, "Files", tab == 1, Modifier.weight(1f)) { onTab(1) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(30.dp))
                    Text("Scan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
                NavItem(Icons.Filled.Apps, "Tools", tab == 2, Modifier.weight(1f)) { onTab(2) }
                NavItem(Icons.Filled.Person, "Me", tab == 3, Modifier.weight(1f)) { onTab(3) }
            }
        }
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .size(62.dp)
                .shadow(8.dp, CircleShape)
                .background(MaterialTheme.colorScheme.primary, CircleShape)
                .clickable(onClick = onScan),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.CameraAlt, "Scan", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(30.dp))
        }
    }
}

@Composable
private fun NavItem(icon: ImageVector, label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, tint = color)
        Text(label, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

// ---------- Home ----------

@Composable
private fun HomeTab(
    repo: DocRepository,
    prefs: Prefs,
    version: Int,
    actions: AppActions,
    m: DocManager,
    work: Work,
    onAllTools: () -> Unit,
) {
    val docs = remember(version) { repo.listDocs() }
    var query by rememberSaveable { mutableStateOf("") }
    var grid by remember { mutableStateOf(prefs.grid) }
    var sort by remember { mutableStateOf(prefs.sort) }
    var sortMenu by remember { mutableStateOf(false) }
    val filtered = if (query.isBlank()) docs else docs.filter { it.name.contains(query.trim(), ignoreCase = true) }
    val shown = remember(filtered, sort) {
        when (sort) {
            SortOrder.NEWEST -> filtered.sortedByDescending { it.created }
            SortOrder.OLDEST -> filtered.sortedBy { it.created }
            SortOrder.NAME -> filtered.sortedBy { it.name.lowercase() }
        }
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            placeholder = { Text("Search documents") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
        )
        DocList(
            docs = shown,
            grid = grid,
            selected = m.selected,
            cb = docCallbacks(m, repo, prefs, actions, work),
            modifier = Modifier.weight(1f),
            header = {
                Column {
                    if (query.isBlank()) QuickActions(actions, onAllTools)
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (query.isBlank()) "Recent documents" else "Results",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        Box {
                            IconButton(onClick = { sortMenu = true }) { Icon(Icons.Filled.Sort, "Sort") }
                            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                SortOrder.entries.forEach { s ->
                                    DropdownMenuItem(
                                        text = { Text(s.label, fontWeight = if (s == sort) FontWeight.Bold else FontWeight.Normal) },
                                        onClick = { sortMenu = false; sort = s; prefs.sort = s },
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { grid = !grid; prefs.grid = grid }) {
                            Icon(if (grid) Icons.Filled.ViewList else Icons.Filled.GridView, if (grid) "List view" else "Grid view")
                        }
                    }
                    if (shown.isEmpty()) {
                        Text(
                            if (docs.isEmpty()) "No scans yet. Tap the camera button to scan your first document."
                            else "No documents match \"$query\"",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 32.dp, horizontal = 8.dp),
                        )
                    }
                }
            },
        )
    }
}

@Composable
private fun QuickActions(actions: AppActions, onAllTools: () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
            ToolTile(Icons.Filled.PhotoLibrary, "Import\nphotos", Color(0xFF16A34A), Modifier.weight(1f)) { actions.importImages("") }
            ToolTile(Icons.Filled.Badge, "ID card", Color(0xFFEA580C), Modifier.weight(1f)) { actions.scan("id") }
            ToolTile(Icons.Filled.TextFields, "Photo\nto text", Color(0xFF7C3AED), Modifier.weight(1f)) { actions.scan("ocr") }
            ToolTile(Icons.Filled.PictureAsPdf, "Import\nPDF", Color(0xFFDC2626), Modifier.weight(1f)) { actions.importPdf("") }
            ToolTile(Icons.Filled.Apps, "All\ntools", MaterialTheme.colorScheme.primary, Modifier.weight(1f), onAllTools)
        }
    }
}

// ---------- Files ----------

@Composable
private fun FilesTab(repo: DocRepository, version: Int, actions: AppActions, work: Work) {
    val docs = remember(version) { repo.listDocs() }
    val folders = remember(version) { repo.folders() }
    var create by remember { mutableStateOf(false) }
    var renameFolder by remember { mutableStateOf<String?>(null) }
    var deleteFolder by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Folders", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = { create = true }) {
                    Icon(Icons.Filled.CreateNewFolder, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New folder")
                }
            }
        }
        item {
            FolderCard("All documents", docs.size, Icons.Filled.Home, onClick = { actions.nav(folderRoute("")) }, onRename = null, onDelete = null)
        }
        items(folders, key = { it }) { f ->
            FolderCard(
                name = f,
                count = docs.count { it.folder == f },
                icon = Icons.Filled.Folder,
                onClick = { actions.nav(folderRoute(f)) },
                onRename = { renameFolder = f },
                onDelete = { deleteFolder = f },
            )
        }
        if (folders.isEmpty()) {
            item {
                Text(
                    "Create folders to keep receipts, IDs, notes and work papers apart. Move documents into a folder from their ⋮ menu, or long-press to select several.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(8.dp),
                )
            }
        }
    }

    if (create) {
        RenameDialog(initial = "", title = "New folder", onDismiss = { create = false }, onConfirm = { name ->
            create = false
            work("Creating folder…") { repo.createFolder(name) }
        })
    }
    renameFolder?.let { f ->
        RenameDialog(initial = f, title = "Rename folder", onDismiss = { renameFolder = null }, onConfirm = { name ->
            renameFolder = null
            work("Renaming…") { repo.renameFolder(f, name) }
        })
    }
    deleteFolder?.let { f ->
        ConfirmDialog(
            title = "Delete folder \"$f\"?",
            message = "The folder is removed. Its documents are kept and move back to the main list.",
            confirmLabel = "Delete folder",
            onDismiss = { deleteFolder = null },
            onConfirm = {
                deleteFolder = null
                work("Deleting folder…") { repo.deleteFolder(f) }
            },
        )
    }
}

@Composable
private fun FolderCard(
    name: String,
    count: Int,
    icon: ImageVector,
    onClick: () -> Unit,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    var menu by remember { mutableStateOf(false) }
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$count document${if (count == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (onRename != null && onDelete != null) {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Filled.Edit, null) }, onClick = { menu = false; onRename() })
                        DropdownMenuItem(text = { Text("Delete folder") }, leadingIcon = { Icon(Icons.Filled.Delete, null) }, onClick = { menu = false; onDelete() })
                    }
                }
            }
        }
    }
}

// ---------- Tools ----------

private class Tool(val icon: ImageVector, val label: String, val color: Color, val run: () -> Unit)

@Composable
private fun ToolsTab(actions: AppActions) {
    val sections = listOf(
        "Scan" to listOf(
            Tool(Icons.Filled.DocumentScanner, "Scan\ndocument", Color(0xFF2563EB)) { actions.scan("new") },
            Tool(Icons.Filled.Badge, "ID card", Color(0xFFEA580C)) { actions.scan("id") },
            Tool(Icons.Filled.MenuBook, "Book\n(2 pages)", Color(0xFF0891B2)) { actions.scan("book") },
            Tool(Icons.Filled.QrCodeScanner, "QR code", Color(0xFF0F766E)) { actions.scanQr() },
            Tool(Icons.Filled.TextFields, "Photo\nto text", Color(0xFF7C3AED)) { actions.scan("ocr") },
        ),
        "Import" to listOf(
            Tool(Icons.Filled.PhotoLibrary, "Import\nphotos", Color(0xFF16A34A)) { actions.importImages("") },
            Tool(Icons.Filled.PictureAsPdf, "Import\nPDF", Color(0xFFDC2626)) { actions.importPdf("") },
        ),
        "PDF tools" to listOf(
            Tool(Icons.Filled.CallMerge, "Merge\ndocuments", Color(0xFF2563EB)) { actions.nav("pick/merge") },
            Tool(Icons.Filled.Image, "PDF to JPG", Color(0xFF16A34A)) { actions.nav("pick/jpg") },
            Tool(Icons.Filled.Gesture, "Sign", Color(0xFF1E40AF)) { actions.nav("pick/sign") },
            Tool(Icons.Filled.BrandingWatermark, "Watermark", Color(0xFF9333EA)) { actions.nav("pick/export") },
            Tool(Icons.Filled.Lock, "Lock PDF\n(password)", Color(0xFFB91C1C)) { actions.nav("pick/export") },
            Tool(Icons.Filled.Collections, "Share as\nimages", Color(0xFF0891B2)) { actions.nav("pick/images") },
            Tool(Icons.Filled.Edit, "My\nsignatures", Color(0xFF475569)) { actions.nav("signatures") },
        ),
    )
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 120.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        sections.forEach { (title, tools) ->
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 6.dp, top = 16.dp, bottom = 4.dp),
                )
            }
            tools.forEach { t -> item { ToolTile(t.icon, t.label, t.color, onClick = t.run) } }
        }
    }
}

// ---------- Me / settings ----------

@Composable
private fun MeTab(prefs: Prefs, actions: AppActions) {
    val context = LocalContext.current
    var size by remember { mutableStateOf(prefs.pageSize) }
    var quality by remember { mutableStateOf(prefs.quality) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_foreground),
                        contentDescription = "FN Scan logo",
                        modifier = Modifier
                            .size(72.dp)
                            .background(Color.White.copy(alpha = 0.15f), RoundedCornerShape(18.dp)),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                        Text(
                            "www.Freelancingnetwork.org",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimary,
                            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                            modifier = Modifier.clickable { openWebsite(context) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.tagline), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.height(8.dp))
                Text(
                    "by FN Developers · No ads · No account · No tracking. Your scans stay on this phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                )
            }
        }
        SettingsCard("Default PDF page size") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PageSize.entries.forEach { p -> FilterChip(selected = size == p, onClick = { size = p; prefs.pageSize = p }, label = { Text(p.label) }) }
            }
        }
        SettingsCard("Default PDF quality") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Quality.entries.forEach { q -> FilterChip(selected = quality == q, onClick = { quality = q; prefs.quality = q }, label = { Text(q.label) }) }
            }
        }
        SettingsCard("Signatures") {
            FilledTonalButton(onClick = { actions.nav("signatures") }) {
                Icon(Icons.Filled.Gesture, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Manage my signatures")
            }
        }
        SettingsCard("About") {
            Text("Version 2.0", style = MaterialTheme.typography.bodyMedium)
            Text("Developed by FN Developers", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "www.Freelancingnetwork.org",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                modifier = Modifier.clickable { openWebsite(context) },
            )
            Text(
                "Scanning uses Google's on-device document scanner (part of Google Play services). Text reading and QR scanning also run on the phone, with no internet needed.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

private fun openWebsite(context: android.content.Context) {
    try {
        context.startActivity(
            android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse("https://www.freelancingnetwork.org"))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Exception) {
        toast(context, "No browser found")
    }
}
