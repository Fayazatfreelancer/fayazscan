@file:OptIn(ExperimentalMaterial3Api::class)

package com.fayaz.scan.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.fayaz.scan.data.DocRepository
import java.io.File

@Composable
fun PageScreen(
    repo: DocRepository,
    id: String,
    startIndex: Int,
    version: Int,
    onBack: () -> Unit,
    onEdit: (Int) -> Unit,
    work: Work,
) {
    val context = LocalContext.current
    val doc = remember(id, version) { repo.get(id) }
    if (doc == null || doc.pages.isEmpty()) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, doc.pages.lastIndex)) { doc.pages.size }
    val current = pager.currentPage.coerceIn(0, doc.pages.lastIndex)
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Color(0xFF121212),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF121212),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Page ${current + 1} of ${doc.pages.size}") },
                actions = {
                    IconButton(onClick = { onEdit(current) }) {
                        Icon(Icons.Filled.Tune, contentDescription = "Edit")
                    }
                    IconButton(onClick = { work("Rotating…") { repo.rotatePage(id, current) } }) {
                        Icon(Icons.Filled.RotateRight, contentDescription = "Rotate")
                    }
                    IconButton(onClick = {
                        work("Preparing…") {
                            val img = repo.exportPageImage(doc, current)
                            onMain { shareFile(context, img, "image/jpeg") }
                        }
                    }) {
                        Icon(Icons.Filled.Share, contentDescription = "Share page")
                    }
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More")
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("Move earlier") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null) },
                                enabled = current > 0,
                                onClick = {
                                    menu = false
                                    work("Moving…") {
                                        val to = repo.movePage(id, current, -1)
                                        onMain { pager.scrollToPage(to) }
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Move later") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                                enabled = current < doc.pages.lastIndex,
                                onClick = {
                                    menu = false
                                    work("Moving…") {
                                        val to = repo.movePage(id, current, 1)
                                        onMain { pager.scrollToPage(to) }
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Delete page") },
                                leadingIcon = { Icon(Icons.Filled.Delete, null) },
                                onClick = { menu = false; confirmDelete = true },
                            )
                        }
                    }
                },
            )
        },
    ) { pad ->
        HorizontalPager(
            state = pager,
            key = { i -> doc.pages.getOrNull(i)?.name ?: i },
            modifier = Modifier
                .padding(pad)
                .fillMaxSize(),
        ) { p ->
            doc.pages.getOrNull(p)?.let { ZoomableImage(it) }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete this page?",
            message = if (doc.pages.size == 1) "This is the only page, so the whole document will be deleted."
            else "Page ${current + 1} will be removed from the document.",
            confirmLabel = "Delete",
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                work("Deleting…") {
                    val left = repo.deletePage(id, current)
                    if (left == 0) repo.delete(id)
                }
            },
        )
    }
}

/** Double-tap to zoom in or out; drag to move around while zoomed. */
@Composable
private fun ZoomableImage(file: File) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val dragWhenZoomed = if (scale > 1f) {
        Modifier.pointerInput(Unit) {
            detectDragGestures { change, drag ->
                change.consume()
                offset += drag
            }
        }
    } else Modifier

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) {
                        scale = 1f
                        offset = Offset.Zero
                    } else {
                        scale = 2.5f
                    }
                })
            }
            .then(dragWhenZoomed),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = file,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}
