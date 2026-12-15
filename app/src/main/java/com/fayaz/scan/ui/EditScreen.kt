@file:OptIn(ExperimentalMaterial3Api::class)

package com.fayaz.scan.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.fayaz.scan.data.DocRepository
import com.fayaz.scan.data.Filter
import com.fayaz.scan.data.ImageTools
import com.fayaz.scan.data.P
import com.fayaz.scan.data.SignMark
import com.fayaz.scan.data.Stroke
import com.fayaz.scan.data.TextMark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

enum class EditTool(val label: String, val icon: ImageVector) {
    FILTER("Filters", Icons.Filled.Tune),
    CROP("Crop", Icons.Filled.Crop),
    DRAW("Draw", Icons.Filled.Brush),
    TEXT("Text", Icons.Filled.TextFields),
    SIGN("Sign", Icons.Filled.Gesture),
}

private val InkColors = listOf(
    Color(0xFF000000),
    Color(0xFF1E40AF),
    Color(0xFFDC2626),
    Color(0xFF15803D),
    Color(0xFFFACC15),
)

private val FullCrop = Rect(0f, 0f, 1f, 1f)
private val EditorBg = Color(0xFF1A1A1A)

@Composable
fun EditScreen(repo: DocRepository, id: String, index: Int, startTool: String?, onBack: () -> Unit, work: Work) {
    var base by remember { mutableStateOf<Bitmap?>(null) }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    var filter by remember { mutableStateOf(Filter.ORIGINAL) }
    var tool by remember { mutableStateOf(EditTool.entries.firstOrNull { it.name.equals(startTool, true) } ?: EditTool.FILTER) }

    val strokes = remember { mutableStateListOf<Stroke>() }
    val current = remember { mutableStateListOf<P>() }
    val texts = remember { mutableStateListOf<TextMark>() }
    var sign by remember { mutableStateOf<SignMark?>(null) }
    var signBmp by remember { mutableStateOf<Bitmap?>(null) }
    var crop by remember { mutableStateOf(FullCrop) }

    var ink by remember { mutableStateOf(InkColors[1]) }
    var highlighter by remember { mutableStateOf(false) }
    var thick by remember { mutableStateOf(false) }
    var selectedText by remember { mutableIntStateOf(-1) }

    var box by remember { mutableStateOf(IntSize.Zero) }
    var addText by remember { mutableStateOf(false) }
    var pickSign by remember { mutableStateOf(tool == EditTool.SIGN) }
    var drawSign by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var signRefresh by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        base = withContext(Dispatchers.IO) { repo.loadPage(id, index, 1600) }
        if (base == null) onBack()
    }
    LaunchedEffect(base, filter) {
        val b = base ?: return@LaunchedEffect
        preview = withContext(Dispatchers.Default) { ImageTools.applyFilter(b, filter).asImageBitmap() }
    }

    val changed = filter != Filter.ORIGINAL || strokes.isNotEmpty() || texts.isNotEmpty() || sign != null || crop != FullCrop
    BackHandler { if (changed) confirmDiscard = true else onBack() }

    // Where the page sits inside the editing area, in pixels.
    fun imageRect(): Rect {
        val b = base ?: return Rect.Zero
        val pad = 24f
        val s = min((box.width - 2 * pad) / b.width, (box.height - 2 * pad) / b.height).coerceAtLeast(0.01f)
        val w = b.width * s
        val h = b.height * s
        return Rect(Offset((box.width - w) / 2f, (box.height - h) / 2f), Size(w, h))
    }

    fun norm(o: Offset): P {
        val r = imageRect()
        return P(((o.x - r.left) / r.width).coerceIn(0f, 1f), ((o.y - r.top) / r.height).coerceIn(0f, 1f))
    }

    val save: () -> Unit = {
        val f = filter
        val st = strokes.toList()
        val tx = texts.toList()
        val sg = sign
        val sb = signBmp
        val c = crop
        work("Saving page…") {
            val full = repo.loadPage(id, index, 3000) ?: error("Page not found")
            val edited = ImageTools.applyFilter(full, f)
            full.recycle()
            ImageTools.drawMarks(android.graphics.Canvas(edited), edited.width.toFloat(), edited.height.toFloat(), st, tx, sg, sb)
            val out = ImageTools.crop(edited, RectF(c.left, c.top, c.right, c.bottom))
            repo.replacePage(id, index, out)
            onMain { onBack() }
        }
    }

    Scaffold(
        containerColor = EditorBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = EditorBg,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White,
                ),
                navigationIcon = {
                    IconButton(onClick = { if (changed) confirmDiscard = true else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                title = { Text("Edit page ${index + 1}") },
                actions = {
                    Button(onClick = save, enabled = changed && base != null, modifier = Modifier.padding(end = 8.dp)) { Text("Save") }
                },
            )
        },
        bottomBar = {
            Column(
                Modifier
                    .background(Color(0xFF242424))
                    .navigationBarsPadding()
            ) {
                // options for the chosen tool
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    when (tool) {
                        EditTool.FILTER -> LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(Filter.entries) { f ->
                                FilterChip(
                                    selected = filter == f,
                                    onClick = { filter = f },
                                    label = { Text(f.label) },
                                    colors = darkChip(),
                                )
                            }
                        }
                        EditTool.CROP -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Drag the corners or the box", color = Color.White, modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = { crop = FullCrop }) { Text("Reset", color = Color.White) }
                        }
                        EditTool.DRAW -> Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(selected = !highlighter, onClick = { highlighter = false }, label = { Text("Pen") }, colors = darkChip())
                            FilterChip(selected = highlighter, onClick = { highlighter = true; if (ink == InkColors[0]) ink = InkColors[4] }, label = { Text("Highlighter") }, colors = darkChip())
                            FilterChip(selected = thick, onClick = { thick = !thick }, label = { Text("Thick") }, colors = darkChip())
                            InkPicker(ink) { ink = it }
                            IconButton(onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }, enabled = strokes.isNotEmpty()) {
                                Icon(Icons.Filled.Undo, "Undo", tint = if (strokes.isNotEmpty()) Color.White else Color.Gray)
                            }
                        }
                        EditTool.TEXT -> Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Button(onClick = { addText = true }) {
                                Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add text")
                            }
                            val sel = texts.getOrNull(selectedText)
                            if (sel != null) {
                                InkPicker(Color(sel.color)) { c -> texts[selectedText] = sel.copy(color = c.toArgbInt()) }
                                IconButton(onClick = { texts[selectedText] = sel.copy(size = (sel.size / 1.2f).coerceAtLeast(0.015f)) }) { Icon(Icons.Filled.Remove, "Smaller", tint = Color.White) }
                                IconButton(onClick = { texts[selectedText] = sel.copy(size = (sel.size * 1.2f).coerceAtMost(0.3f)) }) { Icon(Icons.Filled.Add, "Bigger", tint = Color.White) }
                                IconButton(onClick = { texts.removeAt(selectedText); selectedText = -1 }) { Icon(Icons.Filled.Delete, "Delete text", tint = Color.White) }
                            } else if (texts.isNotEmpty()) {
                                Text("Drag a text to move it", color = Color.White)
                            }
                        }
                        EditTool.SIGN -> Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Button(onClick = { pickSign = true }) { Text(if (sign == null) "Add signature" else "Change") }
                            sign?.let { s ->
                                IconButton(onClick = { sign = s.copy(width = (s.width / 1.15f).coerceAtLeast(0.08f)) }) { Icon(Icons.Filled.Remove, "Smaller", tint = Color.White) }
                                IconButton(onClick = { sign = s.copy(width = (s.width * 1.15f).coerceAtMost(0.95f)) }) { Icon(Icons.Filled.Add, "Bigger", tint = Color.White) }
                                IconButton(onClick = { sign = null; signBmp = null }) { Icon(Icons.Filled.Delete, "Remove signature", tint = Color.White) }
                                Text("Drag to place", color = Color.White)
                            }
                        }
                    }
                }
                // tool tabs
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                    EditTool.entries.forEach { t ->
                        val on = t == tool
                        Column(
                            Modifier
                                .weight(1f)
                                .clickable { tool = t; if (t == EditTool.SIGN && sign == null) pickSign = true }
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(t.icon, t.label, tint = if (on) MaterialTheme.colorScheme.primary else Color(0xFFCCCCCC))
                            Text(t.label, style = MaterialTheme.typography.labelSmall, color = if (on) MaterialTheme.colorScheme.primary else Color(0xFFCCCCCC))
                        }
                    }
                }
            }
        },
    ) { pad ->
        Box(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .onSizeChanged { box = it }
                .pointerInput(tool) {
                    var cropHandle = -1 // 0..3 corners, 4 = move box
                    var dragText = -1
                    detectDragGestures(
                        onDragStart = { o ->
                            when (tool) {
                                EditTool.DRAW -> {
                                    current.clear()
                                    current.add(norm(o))
                                }
                                EditTool.CROP -> {
                                    val r = imageRect()
                                    val corners = listOf(
                                        Offset(r.left + crop.left * r.width, r.top + crop.top * r.height),
                                        Offset(r.left + crop.right * r.width, r.top + crop.top * r.height),
                                        Offset(r.left + crop.left * r.width, r.top + crop.bottom * r.height),
                                        Offset(r.left + crop.right * r.width, r.top + crop.bottom * r.height),
                                    )
                                    val near = corners.indexOfFirst { (it - o).getDistance() < 80f }
                                    val p = norm(o)
                                    cropHandle = when {
                                        near >= 0 -> near
                                        p.x in crop.left..crop.right && p.y in crop.top..crop.bottom -> 4
                                        else -> -1
                                    }
                                }
                                EditTool.TEXT -> {
                                    val r = imageRect()
                                    val p = norm(o)
                                    dragText = texts.indices.reversed().firstOrNull { i ->
                                        val b = ImageTools.textBounds(texts[i], r.width, r.height)
                                        p.x in (b.left - 0.03f)..(b.right + 0.03f) && p.y in (b.top - 0.03f)..(b.bottom + 0.03f)
                                    } ?: -1
                                    if (dragText >= 0) selectedText = dragText
                                }
                                else -> Unit
                            }
                        },
                        onDrag = { change, d ->
                            change.consume()
                            val r = imageRect()
                            if (r.width <= 0f) return@detectDragGestures
                            val dx = d.x / r.width
                            val dy = d.y / r.height
                            when (tool) {
                                EditTool.DRAW -> current.add(norm(change.position))
                                EditTool.CROP -> {
                                    val c = crop
                                    val minS = 0.08f
                                    crop = when (cropHandle) {
                                        0 -> Rect((c.left + dx).coerceIn(0f, c.right - minS), (c.top + dy).coerceIn(0f, c.bottom - minS), c.right, c.bottom)
                                        1 -> Rect(c.left, (c.top + dy).coerceIn(0f, c.bottom - minS), (c.right + dx).coerceIn(c.left + minS, 1f), c.bottom)
                                        2 -> Rect((c.left + dx).coerceIn(0f, c.right - minS), c.top, c.right, (c.bottom + dy).coerceIn(c.top + minS, 1f))
                                        3 -> Rect(c.left, c.top, (c.right + dx).coerceIn(c.left + minS, 1f), (c.bottom + dy).coerceIn(c.top + minS, 1f))
                                        4 -> {
                                            val mx = dx.coerceIn(-c.left, 1f - c.right)
                                            val my = dy.coerceIn(-c.top, 1f - c.bottom)
                                            Rect(c.left + mx, c.top + my, c.right + mx, c.bottom + my)
                                        }
                                        else -> c
                                    }
                                }
                                EditTool.TEXT -> if (dragText in texts.indices) {
                                    val t = texts[dragText]
                                    texts[dragText] = t.copy(x = (t.x + dx).coerceIn(0f, 0.98f), y = (t.y + dy).coerceIn(0.02f, 1f))
                                }
                                EditTool.SIGN -> sign?.let { s ->
                                    sign = s.copy(x = (s.x + dx).coerceIn(0f, 1f), y = (s.y + dy).coerceIn(0f, 1f))
                                }
                                else -> Unit
                            }
                        },
                        onDragEnd = {
                            if (tool == EditTool.DRAW && current.isNotEmpty()) {
                                strokes.add(Stroke(current.toList(), ink.toArgbInt(), if (highlighter) (if (thick) 0.05f else 0.03f) else (if (thick) 0.012f else 0.005f), highlighter))
                                current.clear()
                            }
                            cropHandle = -1
                            dragText = -1
                        },
                        onDragCancel = { current.clear() },
                    )
                },
        ) {
            val img = preview
            if (img == null) {
                Text("Loading…", color = Color.White, modifier = Modifier.align(Alignment.Center))
            } else {
                Canvas(Modifier.fillMaxSize()) {
                    val r = imageRect()
                    drawImage(
                        image = img,
                        dstOffset = IntOffset(r.left.toInt(), r.top.toInt()),
                        dstSize = IntSize(r.width.toInt().coerceAtLeast(1), r.height.toInt().coerceAtLeast(1)),
                    )
                    val live = if (current.isNotEmpty()) {
                        listOf(Stroke(current.toList(), ink.toArgbInt(), if (highlighter) (if (thick) 0.05f else 0.03f) else (if (thick) 0.012f else 0.005f), highlighter))
                    } else emptyList()
                    drawIntoCanvas { c ->
                        val nc = c.nativeCanvas
                        nc.save()
                        nc.translate(r.left, r.top)
                        nc.clipRect(0f, 0f, r.width, r.height)
                        ImageTools.drawMarks(nc, r.width, r.height, strokes + live, texts.toList(), sign, signBmp)
                        nc.restore()
                    }
                    if (tool == EditTool.TEXT) {
                        texts.getOrNull(selectedText)?.let { t ->
                            val b = ImageTools.textBounds(t, r.width, r.height)
                            drawRect(
                                Color(0xFF60A5FA),
                                topLeft = Offset(r.left + b.left * r.width - 6, r.top + b.top * r.height - 6),
                                size = Size((b.right - b.left) * r.width + 12, (b.bottom - b.top) * r.height + 12),
                                style = DrawStroke(width = 3f),
                            )
                        }
                    }
                    if (tool == EditTool.SIGN) {
                        val s = sign
                        val sb = signBmp
                        if (s != null && sb != null) {
                            val sw = s.width * r.width
                            val sh = sw * sb.height / sb.width
                            drawRect(
                                Color(0xFF60A5FA),
                                topLeft = Offset(r.left + s.x * r.width - sw / 2 - 6, r.top + s.y * r.height - sh / 2 - 6),
                                size = Size(sw + 12, sh + 12),
                                style = DrawStroke(width = 3f),
                            )
                        }
                    }
                    if (tool == EditTool.CROP || crop != FullCrop) {
                        val l = r.left + crop.left * r.width
                        val t = r.top + crop.top * r.height
                        val rr = r.left + crop.right * r.width
                        val b = r.top + crop.bottom * r.height
                        val dim = Color.Black.copy(alpha = if (tool == EditTool.CROP) 0.6f else 0.75f)
                        drawRect(dim, Offset(r.left, r.top), Size(r.width, t - r.top))
                        drawRect(dim, Offset(r.left, b), Size(r.width, r.bottom - b))
                        drawRect(dim, Offset(r.left, t), Size(l - r.left, b - t))
                        drawRect(dim, Offset(rr, t), Size(r.right - rr, b - t))
                        if (tool == EditTool.CROP) {
                            drawRect(Color.White, Offset(l, t), Size(rr - l, b - t), style = DrawStroke(width = 3f))
                            listOf(Offset(l, t), Offset(rr, t), Offset(l, b), Offset(rr, b)).forEach {
                                drawCircle(Color(0xFF2563EB), radius = 22f, center = it)
                                drawCircle(Color.White, radius = 22f, center = it, style = DrawStroke(width = 4f))
                            }
                        }
                    }
                }
            }
        }
    }

    if (addText) {
        var value by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addText = false },
            title = { Text("Add text") },
            text = {
                OutlinedTextField(value = value, onValueChange = { value = it }, minLines = 2, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TextButton(enabled = value.isNotBlank(), onClick = {
                    addText = false
                    texts.add(TextMark(value.trim(), 0.1f, 0.5f, 0.045f, InkColors[0].toArgbInt()))
                    selectedText = texts.lastIndex
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { addText = false }) { Text("Cancel") } },
        )
    }

    if (pickSign) {
        val saved = remember(signRefresh) { repo.signatures() }
        AlertDialog(
            onDismissRequest = { pickSign = false },
            title = { Text("Choose a signature") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (saved.isEmpty()) Text("You haven't saved a signature yet.")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(saved, key = { it.name }) { f ->
                            Box(
                                Modifier
                                    .size(width = 140.dp, height = 80.dp)
                                    .background(Color.White, RoundedCornerShape(10.dp))
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                                    .clickable {
                                        pickSign = false
                                        signBmp = BitmapFactory.decodeFile(f.path)
                                        sign = SignMark(f.path, 0.7f, 0.86f, 0.32f)
                                        tool = EditTool.SIGN
                                    }
                                    .padding(8.dp),
                            ) {
                                AsyncImage(model = f, contentDescription = "Signature", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickSign = false; drawSign = true }) { Text("Draw new") } },
            dismissButton = { TextButton(onClick = { pickSign = false }) { Text("Cancel") } },
        )
    }

    if (drawSign) {
        SignaturePadDialog(onDismiss = { drawSign = false }, onSave = { bmp ->
            drawSign = false
            work("Saving signature…") {
                val f = repo.saveSignature(bmp)
                onMain {
                    signRefresh++
                    signBmp = bmp
                    sign = SignMark(f.path, 0.7f, 0.86f, 0.32f)
                    tool = EditTool.SIGN
                }
            }
        })
    }

    if (confirmDiscard) {
        ConfirmDialog(
            title = "Discard changes?",
            message = "Your edits to this page haven't been saved.",
            confirmLabel = "Discard",
            onDismiss = { confirmDiscard = false },
            onConfirm = { confirmDiscard = false; onBack() },
        )
    }
}

@Composable
private fun InkPicker(selected: Color, onPick: (Color) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        InkColors.forEach { c ->
            Box(
                Modifier
                    .size(26.dp)
                    .background(c, CircleShape)
                    .border(if (c == selected) 3.dp else 1.dp, if (c == selected) Color.White else Color(0xFF666666), CircleShape)
                    .clickable { onPick(c) },
            )
        }
    }
}

@Composable
private fun darkChip() = FilterChipDefaults.filterChipColors(
    labelColor = Color.White,
    selectedContainerColor = MaterialTheme.colorScheme.primary,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
)

private fun Color.toArgbInt(): Int = android.graphics.Color.argb(
    (alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt(),
)
