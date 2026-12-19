package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FileItem
import com.example.data.pdf.PdfToolsEngine
import com.example.data.pdf.SignaturePosition
import com.example.ui.components.LiquidCard
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun PdfViewerScreen(
    initialFile: FileItem,
    availablePdfs: List<FileItem>,
    onBack: () -> Unit,
    onPdfCreated: (FileItem, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine = remember(context) { PdfToolsEngine(context) }

    var activeItem by remember(initialFile.id) { mutableStateOf(initialFile) }
    var activeLocalFile by remember { mutableStateOf<File?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var currentPageIndex by remember { mutableIntStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var isProcessing by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var zoomScale by remember { mutableFloatStateOf(1f) }

    var showMergeDialog by remember { mutableStateOf(false) }
    var showSplitDialog by remember { mutableStateOf(false) }
    var showSignDialog by remember { mutableStateOf(false) }

    BackHandler { onBack() }

    LaunchedEffect(activeItem) {
        isLoading = true
        val file = engine.ensureReadablePdf(activeItem)
        activeLocalFile = file
        val count = engine.getPageCount(file)
        pageCount = count
        currentPageIndex = 0
        pageBitmap = if (count > 0) engine.renderPage(file, 0) else null
        isLoading = false
    }

    LaunchedEffect(activeLocalFile, currentPageIndex) {
        val f = activeLocalFile ?: return@LaunchedEffect
        if (pageCount > 0 && currentPageIndex in 0 until pageCount) {
            isLoading = true
            pageBitmap = engine.renderPage(f, currentPageIndex)
            isLoading = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .testTag("pdf_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeItem.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = if (pageCount > 0) "Page ${currentPageIndex + 1} of $pageCount · PDF Suite" else "Loading PDF...",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(
                onClick = { zoomScale = if (zoomScale > 1.1f) 1f else 1.75f },
                modifier = Modifier.testTag("pdf_zoom_toggle")
            ) {
                Icon(
                    imageVector = if (zoomScale > 1.1f) Icons.Default.ZoomOut else Icons.Default.ZoomIn,
                    contentDescription = "Toggle Zoom",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        // Built-in PDF Tools Toolbar (Merge, Split, Sign)
        LiquidCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 18.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                PdfToolChip(
                    icon = Icons.AutoMirrored.Filled.MergeType,
                    label = "Merge",
                    accent = Color(0xFF00E5FF),
                    enabled = activeLocalFile != null && !isProcessing,
                    testTag = "pdf_merge_button",
                    onClick = { showMergeDialog = true }
                )
                PdfToolChip(
                    icon = Icons.AutoMirrored.Filled.CallSplit,
                    label = "Split",
                    accent = Color(0xFFB388FF),
                    enabled = activeLocalFile != null && pageCount > 0 && !isProcessing,
                    testTag = "pdf_split_button",
                    onClick = { showSplitDialog = true }
                )
                PdfToolChip(
                    icon = Icons.Default.Draw,
                    label = "Sign",
                    accent = Color(0xFFFF4081),
                    enabled = activeLocalFile != null && pageCount > 0 && !isProcessing,
                    testTag = "pdf_sign_button",
                    onClick = { showSignDialog = true }
                )
            }
        }

        AnimatedVisibility(visible = statusBanner != null) {
            statusBanner?.let { msg ->
                Text(
                    text = msg,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        // Rendered Page Viewport
        LiquidCard(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            cornerRadius = 20.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isLoading || isProcessing -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Text(
                                text = if (isProcessing) "Processing PDF..." else "Rendering page ${currentPageIndex + 1}...",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                            )
                        }
                    }
                    pageBitmap != null -> {
                        val bmp = pageBitmap!!
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "PDF page ${currentPageIndex + 1}",
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(bmp.width.toFloat() / bmp.height.coerceAtLeast(1))
                                    .graphicsLayer {
                                        scaleX = zoomScale
                                        scaleY = zoomScale
                                    }
                                    .shadow(8.dp, RoundedCornerShape(8.dp))
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.White)
                                    .testTag("pdf_page_image")
                            )
                        }
                    }
                    else -> {
                        Text(
                            text = "Could not render this PDF document.",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        // Page Navigation Footer
        if (pageCount > 1) {
            LiquidCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { if (currentPageIndex > 0) currentPageIndex-- },
                        enabled = currentPageIndex > 0,
                        modifier = Modifier.testTag("pdf_prev_page")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous page")
                    }
                    Text(
                        text = "Page ${currentPageIndex + 1} / $pageCount",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(
                        onClick = { if (currentPageIndex < pageCount - 1) currentPageIndex++ },
                        enabled = currentPageIndex < pageCount - 1,
                        modifier = Modifier.testTag("pdf_next_page")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next page")
                    }
                }
            }
        }
    }

    // Merge PDF Dialog
    if (showMergeDialog) {
        MergePdfDialog(
            currentItem = activeItem,
            otherPdfs = availablePdfs.filter { it.id != activeItem.id },
            onDismiss = { showMergeDialog = false },
            onConfirmMerge = { selectedItems, outName ->
                showMergeDialog = false
                val src = activeLocalFile ?: return@MergePdfDialog
                scope.launch {
                    isProcessing = true
                    val filesToMerge = buildList {
                        add(src)
                        selectedItems.forEach { add(engine.ensureReadablePdf(it)) }
                    }
                    engine.mergePdfs(filesToMerge, outName).onSuccess { merged ->
                        isProcessing = false
                        activeItem = merged
                        statusBanner = "Merged into ${merged.name}"
                        onPdfCreated(merged, "Merged ${filesToMerge.size} PDFs into ${merged.name}")
                    }.onFailure { err ->
                        isProcessing = false
                        statusBanner = "Merge failed: ${err.localizedMessage}"
                    }
                }
            }
        )
    }

    // Split PDF Dialog
    if (showSplitDialog) {
        SplitPdfDialog(
            totalPages = pageCount,
            currentPageOneBased = currentPageIndex + 1,
            defaultName = "${activeItem.name.substringBeforeLast('.')}_split",
            onDismiss = { showSplitDialog = false },
            onConfirmSplit = { fromPage, toPage, outName ->
                showSplitDialog = false
                val src = activeLocalFile ?: return@SplitPdfDialog
                scope.launch {
                    isProcessing = true
                    engine.splitPdf(src, fromPage, toPage, outName).onSuccess { split ->
                        isProcessing = false
                        activeItem = split
                        statusBanner = "Extracted pages $fromPage–$toPage into ${split.name}"
                        onPdfCreated(split, "Created split PDF ${split.name}")
                    }.onFailure { err ->
                        isProcessing = false
                        statusBanner = "Split failed: ${err.localizedMessage}"
                    }
                }
            }
        )
    }

    // Sign PDF Dialog
    if (showSignDialog) {
        SignPdfDialog(
            pageNumber = currentPageIndex + 1,
            onDismiss = { showSignDialog = false },
            onConfirmSign = { sigBitmap, position ->
                showSignDialog = false
                val src = activeLocalFile ?: return@SignPdfDialog
                scope.launch {
                    isProcessing = true
                    engine.signPdfPage(src, currentPageIndex, sigBitmap, position).onSuccess { signed ->
                        isProcessing = false
                        activeItem = signed
                        statusBanner = "Signed page ${currentPageIndex + 1} → ${signed.name}"
                        onPdfCreated(signed, "Saved signed PDF ${signed.name}")
                    }.onFailure { err ->
                        isProcessing = false
                        statusBanner = "Signing failed: ${err.localizedMessage}"
                    }
                }
            }
        )
    }
}

@Composable
private fun PdfToolChip(
    icon: ImageVector,
    label: String,
    accent: Color,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val alpha = if (enabled) 1f else 0.4f
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.14f * alpha))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = accent.copy(alpha = alpha), modifier = Modifier.size(18.dp))
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
        )
    }
}

@Composable
private fun MergePdfDialog(
    currentItem: FileItem,
    otherPdfs: List<FileItem>,
    onDismiss: () -> Unit,
    onConfirmMerge: (List<FileItem>, String) -> Unit
) {
    val selected = remember { mutableStateListOf<FileItem>() }
    var outputName by remember { mutableStateOf("Merged_${currentItem.name.substringBeforeLast('.')}") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Merge PDFs", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Base: ${currentItem.name}\nPick one or more PDFs to append:",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                )
                if (otherPdfs.isEmpty()) {
                    Text(
                        text = "No other PDFs found. You can also append a duplicate of this PDF for testing.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (currentItem in selected) selected.remove(currentItem) else selected.add(currentItem)
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = currentItem in selected, onCheckedChange = {
                            if (it) selected.add(currentItem) else selected.remove(currentItem)
                        })
                        Text(currentItem.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    LazyColumn(modifier = Modifier.height(160.dp)) {
                        items(otherPdfs, key = { it.id }) { item ->
                            val checked = item in selected
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (checked) selected.remove(item) else selected.add(item)
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = checked, onCheckedChange = {
                                    if (it) selected.add(item) else selected.remove(item)
                                })
                                Text(
                                    text = item.name,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = outputName,
                    onValueChange = { outputName = it },
                    label = { Text("Output file name") },
                    suffix = { Text(".pdf") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmMerge(selected.toList(), outputName) },
                enabled = selected.isNotEmpty() && outputName.isNotBlank(),
                modifier = Modifier.testTag("pdf_merge_confirm")
            ) {
                Text("Merge (${selected.size + 1})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun SplitPdfDialog(
    totalPages: Int,
    currentPageOneBased: Int,
    defaultName: String,
    onDismiss: () -> Unit,
    onConfirmSplit: (Int, Int, String) -> Unit
) {
    var fromText by remember { mutableStateOf(currentPageOneBased.toString()) }
    var toText by remember { mutableStateOf(currentPageOneBased.toString()) }
    var outName by remember { mutableStateOf(defaultName) }

    val fromPage = fromText.toIntOrNull()?.coerceIn(1, totalPages) ?: 1
    val toPage = toText.toIntOrNull()?.coerceIn(fromPage, totalPages) ?: fromPage

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Split / Extract Pages", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Document has $totalPages page(s). Select the page range to extract into a new PDF.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = fromText,
                        onValueChange = { fromText = it.filter(Char::isDigit) },
                        label = { Text("From") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = toText,
                        onValueChange = { toText = it.filter(Char::isDigit) },
                        label = { Text("To") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = outName,
                    onValueChange = { outName = it },
                    label = { Text("Output file name") },
                    suffix = { Text(".pdf") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmSplit(fromPage, toPage, outName) },
                enabled = outName.isNotBlank(),
                modifier = Modifier.testTag("pdf_split_confirm")
            ) {
                Text("Extract ($fromPage–$toPage)")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun SignPdfDialog(
    pageNumber: Int,
    onDismiss: () -> Unit,
    onConfirmSign: (Bitmap, SignaturePosition) -> Unit
) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasSize by remember { mutableStateOf(IntSize(600, 260)) }
    var selectedColor by remember { mutableStateOf(Color(0xFF0F172A)) }
    var selectedPosition by remember { mutableStateOf(SignaturePosition.BOTTOM_RIGHT) }

    val colorOptions = listOf(
        Color(0xFF0F172A),
        Color(0xFF0061F2),
        Color(0xFFD32F2F),
        Color(0xFF00ACC1)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sign Page $pageNumber", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Draw your signature inside the box below:",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White)
                        .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { start -> currentStroke = listOf(start) },
                                onDrag = { change, _ ->
                                    change.consume()
                                    currentStroke = currentStroke + change.position
                                },
                                onDragEnd = {
                                    if (currentStroke.isNotEmpty()) {
                                        strokes.add(currentStroke)
                                        currentStroke = emptyList()
                                    }
                                }
                            )
                        }
                        .testTag("pdf_signature_pad")
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val allStrokes = strokes + listOf(currentStroke)
                        allStrokes.forEach { pts ->
                            if (pts.size > 1) {
                                val path = androidx.compose.ui.graphics.Path().apply {
                                    moveTo(pts.first().x, pts.first().y)
                                    for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                                }
                                drawPath(
                                    path = path,
                                    color = selectedColor,
                                    style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }
                    }
                    if (strokes.isEmpty() && currentStroke.isEmpty()) {
                        Text(
                            text = "Sign here",
                            color = Color(0xFF94A3B8),
                            fontSize = 14.sp,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }

                // Color picker + Clear
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        colorOptions.forEach { c ->
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(c)
                                    .border(
                                        width = if (c == selectedColor) 2.5.dp else 0.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = CircleShape
                                    )
                                    .clickable { selectedColor = c }
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { strokes.clear(); currentStroke = emptyList() }
                    ) {
                        Icon(Icons.Default.Clear, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clear", fontSize = 12.sp)
                    }
                }

                // Placement selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SignaturePosition.entries.forEach { pos ->
                        FilterChip(
                            selected = selectedPosition == pos,
                            onClick = { selectedPosition = pos },
                            label = { Text(pos.label.substringAfter(" "), fontSize = 11.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val bmp = renderSignatureBitmap(
                        strokes = strokes.toList(),
                        width = canvasSize.width.coerceAtLeast(300),
                        height = canvasSize.height.coerceAtLeast(150),
                        colorArgb = selectedColor.toArgb()
                    )
                    onConfirmSign(bmp, selectedPosition)
                },
                enabled = strokes.isNotEmpty(),
                modifier = Modifier.testTag("pdf_sign_confirm")
            ) {
                Text("Apply Signature")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun renderSignatureBitmap(
    strokes: List<List<Offset>>,
    width: Int,
    height: Int,
    colorArgb: Int
): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorArgb
        style = Paint.Style.STROKE
        strokeWidth = 7f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    strokes.forEach { pts ->
        if (pts.size > 1) {
            val path = Path().apply {
                moveTo(pts.first().x, pts.first().y)
                for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
            }
            canvas.drawPath(path, paint)
        }
    }
    return bmp
}
