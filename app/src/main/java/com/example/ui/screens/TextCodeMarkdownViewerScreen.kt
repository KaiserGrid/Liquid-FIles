package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FileItem
import com.example.data.text.SyntaxHighlighter
import com.example.data.text.TextDocumentHelper
import com.example.ui.components.LiquidCard
import kotlinx.coroutines.launch

@Composable
fun TextCodeMarkdownViewerScreen(
    file: FileItem,
    onBack: () -> Unit,
    onSaved: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isMarkdown = remember(file.name) { TextDocumentHelper.isMarkdown(file) }
    val extension = remember(file.name) { TextDocumentHelper.extensionOf(file.name) }

    var content by remember { mutableStateOf("") }
    var isEditable by remember { mutableStateOf(true) }
    var isLoading by remember { mutableStateOf(true) }

    var showRenderedMarkdown by remember(file.id) { mutableStateOf(isMarkdown) }
    var isSplitMarkdown by remember(file.id) { mutableStateOf(false) }
    var isEditMode by remember { mutableStateOf(false) }
    var showLineNumbers by remember { mutableStateOf(true) }
    var wordWrap by remember { mutableStateOf(false) }
    var fontSizeSp by remember { mutableFloatStateOf(13.5f) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeMatchIdx by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf<String?>(null) }

    BackHandler { onBack() }

    LaunchedEffect(file) {
        isLoading = true
        val (loaded, canEdit) = TextDocumentHelper.loadContent(context, file)
        content = loaded
        isEditable = canEdit
        isLoading = false
    }

    val matchOffsets = remember(content, searchQuery) {
        SyntaxHighlighter.findMatchOffsets(content, searchQuery)
    }
    val matchCount = matchOffsets.size
    LaunchedEffect(matchCount) {
        if (activeMatchIdx >= matchCount) activeMatchIdx = 0
    }
    val activeMatchStart = matchOffsets.getOrNull(activeMatchIdx) ?: -1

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
                    .testTag("text_viewer_back")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = buildString {
                        append(extension.uppercase().ifBlank { "TEXT" })
                        append(" · ")
                        append("${content.lines().size} lines")
                        if (isEditMode) append(" · Editing")
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(
                onClick = { showSearch = !showSearch },
                modifier = Modifier.testTag("text_viewer_search_toggle")
            ) {
                Icon(Icons.Default.Search, contentDescription = "Search in file", tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText(file.name, content))
                    statusText = "Copied content to clipboard"
                },
                modifier = Modifier.testTag("text_viewer_copy_all")
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Copy all", tint = MaterialTheme.colorScheme.primary)
            }
            if (isEditable) {
                IconButton(
                    onClick = {
                        if (isEditMode) {
                            scope.launch {
                                TextDocumentHelper.saveContent(context, file, content).onSuccess { savedFile ->
                                    isEditMode = false
                                    statusText = "Saved ${savedFile.name}"
                                    onSaved("Saved ${savedFile.name}")
                                }.onFailure { err ->
                                    statusText = "Save error: ${err.localizedMessage}"
                                }
                            }
                        } else {
                            isEditMode = true
                            showRenderedMarkdown = false
                        }
                    },
                    modifier = Modifier.testTag("text_viewer_edit_save")
                ) {
                    Icon(
                        imageVector = if (isEditMode) Icons.Default.Save else Icons.Default.Edit,
                        contentDescription = if (isEditMode) "Save file" else "Edit file",
                        tint = if (isEditMode) Color(0xFF4CAF50) else MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Toolbar Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isMarkdown && !isEditMode) {
                FilterChip(
                    selected = showRenderedMarkdown && !isSplitMarkdown,
                    onClick = { showRenderedMarkdown = true; isSplitMarkdown = false },
                    label = { Text("Rendered") },
                    leadingIcon = { Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("md_rendered_chip")
                )
                FilterChip(
                    selected = !showRenderedMarkdown && !isSplitMarkdown,
                    onClick = { showRenderedMarkdown = false; isSplitMarkdown = false },
                    label = { Text("Source") },
                    leadingIcon = { Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("md_source_chip")
                )
                FilterChip(
                    selected = isSplitMarkdown,
                    onClick = { isSplitMarkdown = !isSplitMarkdown; if (isSplitMarkdown) showRenderedMarkdown = false },
                    label = { Text("Split") },
                    leadingIcon = { Icon(Icons.Default.VerticalSplit, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("md_split_chip")
                )
            }
            if (!showRenderedMarkdown) {
                FilterChip(
                    selected = showLineNumbers,
                    onClick = { showLineNumbers = !showLineNumbers },
                    label = { Text("Lines") },
                    leadingIcon = { Icon(Icons.Default.FormatListNumbered, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
                FilterChip(
                    selected = wordWrap,
                    onClick = { wordWrap = !wordWrap },
                    label = { Text("Wrap") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.WrapText, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
            ) {
                IconButton(onClick = { fontSizeSp = (fontSizeSp - 1f).coerceAtLeast(11f) }) {
                    Icon(Icons.Default.Remove, contentDescription = "Decrease font size", modifier = Modifier.size(16.dp))
                }
                Text("${fontSizeSp.toInt()}sp", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                IconButton(onClick = { fontSizeSp = (fontSizeSp + 1f).coerceAtMost(22f) }) {
                    Icon(Icons.Default.Add, contentDescription = "Increase font size", modifier = Modifier.size(16.dp))
                }
            }
        }

        AnimatedVisibility(visible = showSearch) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it; activeMatchIdx = 0 },
                    label = {
                        Text(
                            when {
                                searchQuery.isBlank() -> "Find in file..."
                                matchCount == 0 -> "0 matches"
                                else -> "Match ${activeMatchIdx + 1} / $matchCount"
                            }
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("text_viewer_search_input")
                )
                IconButton(
                    onClick = {
                        if (matchCount > 0) activeMatchIdx = (activeMatchIdx - 1 + matchCount) % matchCount
                    },
                    enabled = matchCount > 0
                ) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous match")
                }
                IconButton(
                    onClick = {
                        if (matchCount > 0) activeMatchIdx = (activeMatchIdx + 1) % matchCount
                    },
                    enabled = matchCount > 0
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next match")
                }
            }
        }

        AnimatedVisibility(visible = statusText != null) {
            statusText?.let { msg ->
                Text(
                    text = msg,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        // Body Surface
        LiquidCard(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            cornerRadius = 20.dp
        ) {
            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (isEditMode) {
                BasicTextField(
                    value = content,
                    onValueChange = { content = it },
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * 1.45f).sp,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                        .testTag("text_viewer_editor")
                )
            } else if (isSplitMarkdown) {
                Row(modifier = Modifier.fillMaxSize()) {
                    BasicTextField(
                        value = content,
                        onValueChange = { content = it },
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = (fontSizeSp - 0.5f).sp,
                            lineHeight = (fontSizeSp * 1.4f).sp,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        RenderedMarkdownView(
                            markdown = content,
                            fontSizeSp = (fontSizeSp - 0.5f).coerceAtLeast(10f),
                            searchQuery = searchQuery,
                            onCopyCode = { code ->
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Code snippet", code))
                                statusText = "Copied code block"
                            }
                        )
                    }
                }
            } else if (showRenderedMarkdown) {
                RenderedMarkdownView(
                    markdown = content,
                    fontSizeSp = fontSizeSp,
                    searchQuery = searchQuery,
                    onCopyCode = { code ->
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("Code snippet", code))
                        statusText = "Copied code block"
                    }
                )
            } else {
                SyntaxHighlightedCodeView(
                    text = content,
                    fileName = file.name,
                    extension = extension,
                    fontSizeSp = fontSizeSp,
                    showLineNumbers = showLineNumbers,
                    wordWrap = wordWrap,
                    searchQuery = searchQuery,
                    activeMatchStart = activeMatchStart
                )
            }
        }
    }
}

@Composable
private fun SyntaxHighlightedCodeView(
    text: String,
    fileName: String,
    extension: String,
    fontSizeSp: Float,
    showLineNumbers: Boolean,
    wordWrap: Boolean,
    searchQuery: String,
    activeMatchStart: Int
) {
    val lines = remember(text) { text.split('\n') }
    val isDark = MaterialTheme.colorScheme.background.red < 0.1f
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    val fullHighlighted = remember(text, fileName, isDark, searchQuery, activeMatchStart) {
        SyntaxHighlighter.highlight(text, fileName, isDark, searchQuery, activeMatchStart)
    }

    val baseMod = Modifier
        .fillMaxSize()
        .verticalScroll(vScroll)
        .let { if (wordWrap) it else it.horizontalScroll(hScroll) }
        .padding(14.dp)

    Row(modifier = baseMod, verticalAlignment = Alignment.Top) {
        if (showLineNumbers) {
            val gutter = remember(lines.size) {
                (1..lines.size).joinToString("\n") { it.toString().padStart(3, ' ') }
            }
            Text(
                text = gutter,
                fontFamily = FontFamily.Monospace,
                fontSize = (fontSizeSp - 1f).sp,
                lineHeight = (fontSizeSp * 1.45f).sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.36f),
                modifier = Modifier.width(38.dp)
            )
        }
        Text(
            text = fullHighlighted,
            fontFamily = FontFamily.Monospace,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.45f).sp,
            color = MaterialTheme.colorScheme.onSurface,
            softWrap = wordWrap
        )
    }
}

private val codeKeywords = setOf(
    "fun", "val", "var", "class", "object", "interface", "package", "import", "return",
    "if", "else", "when", "for", "while", "suspend", "private", "public", "override",
    "def", "from", "async", "await", "const", "let", "function", "export", "true", "false",
    "null", "None", "SELECT", "FROM", "WHERE", "INSERT", "UPDATE", "DELETE", "try", "catch"
)

private fun highlightCodeLine(
    line: String,
    ext: String,
    isDark: Boolean,
    searchQuery: String
): AnnotatedString {
    val keywordColor = if (isDark) Color(0xFFB388FF) else Color(0xFF6A1B9A)
    val stringColor = if (isDark) Color(0xFF4CAF50) else Color(0xFF2E7D32)
    val commentColor = if (isDark) Color(0xFF64748B) else Color(0xFF78909C)
    val numberColor = if (isDark) Color(0xFFFFB74D) else Color(0xFFE65100)
    val keyColor = if (isDark) Color(0xFF00E5FF) else Color(0xFF0061F2)

    return buildAnnotatedString {
        append(line)

        val trimmed = line.trimStart()
        if (trimmed.startsWith("//") || trimmed.startsWith("#") || trimmed.startsWith("/*") || trimmed.startsWith("*")) {
            addStyle(SpanStyle(color = commentColor, fontStyle = FontStyle.Italic), 0, line.length)
        } else {
            // Strings
            Regex("\"([^\"\\\\]|\\\\.)*\"|'([^'\\\\]|\\\\.)*'").findAll(line).forEach { m ->
                addStyle(SpanStyle(color = stringColor), m.range.first, m.range.last + 1)
            }
            // JSON keys
            if (ext == "json") {
                Regex("\"[^\"]+\"(?=\\s*:)").findAll(line).forEach { m ->
                    addStyle(SpanStyle(color = keyColor, fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
                }
            }
            // Keywords
            Regex("\\b[A-Za-z_][A-Za-z0-9_]*\\b").findAll(line).forEach { m ->
                if (m.value in codeKeywords) {
                    addStyle(SpanStyle(color = keywordColor, fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
                }
            }
            // Numbers
            Regex("\\b\\d+(_\\d+)*(\\.\\d+)?[fFL]?\\b").findAll(line).forEach { m ->
                addStyle(SpanStyle(color = numberColor), m.range.first, m.range.last + 1)
            }
        }

        // In-file search highlight
        if (searchQuery.isNotBlank()) {
            Regex(Regex.escape(searchQuery), RegexOption.IGNORE_CASE).findAll(line).forEach { m ->
                addStyle(
                    SpanStyle(background = Color(0xFFFFD54F).copy(alpha = 0.5f), color = Color.Black),
                    m.range.first,
                    m.range.last + 1
                )
            }
        }
    }
}

@Composable
private fun RenderedMarkdownView(
    markdown: String,
    fontSizeSp: Float,
    searchQuery: String,
    onCopyCode: (String) -> Unit
) {
    val lines = remember(markdown) { markdown.split('\n') }
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val isDark = MaterialTheme.colorScheme.background.red < 0.1f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(18.dp)
            .testTag("markdown_rendered_view"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            when {
                trimmed.startsWith("```") -> {
                    val lang = trimmed.removePrefix("```").trim().ifBlank { "code" }
                    val codeLines = mutableListOf<String>()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        codeLines.add(lines[i])
                        i++
                    }
                    val codeBlock = codeLines.joinToString("\n")
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isDark) Color(0xFF0D111A) else Color(0xFFEEF2F8))
                            .border(1.dp, onSurface.copy(alpha = 0.1f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = lang.uppercase(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = primary
                            )
                            IconButton(
                                onClick = { onCopyCode(codeBlock) }
                            ) {
                                Icon(
                                    Icons.Default.ContentCopy,
                                    contentDescription = "Copy code",
                                    tint = primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        codeLines.forEach { cl ->
                            Text(
                                text = highlightCodeLine(cl, lang, isDark, searchQuery),
                                fontFamily = FontFamily.Monospace,
                                fontSize = (fontSizeSp - 0.5f).sp,
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            )
                        }
                    }
                }
                trimmed.startsWith("### ") -> {
                    Text(
                        text = parseInlineMarkdown(trimmed.removePrefix("### "), primary, searchQuery),
                        fontSize = (fontSizeSp + 4f).sp,
                        fontWeight = FontWeight.Bold,
                        color = onSurface
                    )
                }
                trimmed.startsWith("## ") -> {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = parseInlineMarkdown(trimmed.removePrefix("## "), primary, searchQuery),
                        fontSize = (fontSizeSp + 7f).sp,
                        fontWeight = FontWeight.Bold,
                        color = primary
                    )
                }
                trimmed.startsWith("# ") -> {
                    Text(
                        text = parseInlineMarkdown(trimmed.removePrefix("# "), primary, searchQuery),
                        fontSize = (fontSizeSp + 11f).sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = onSurface
                    )
                    HorizontalDivider(color = primary.copy(alpha = 0.25f))
                }
                trimmed == "---" || trimmed == "***" -> {
                    HorizontalDivider(color = onSurface.copy(alpha = 0.16f))
                }
                trimmed.startsWith("> ") -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(primary.copy(alpha = 0.08f))
                    ) {
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .height(42.dp)
                                .background(primary)
                        )
                        Text(
                            text = parseInlineMarkdown(trimmed.removePrefix("> "), primary, searchQuery),
                            fontSize = fontSizeSp.sp,
                            fontStyle = FontStyle.Italic,
                            color = onSurface.copy(alpha = 0.85f),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("•", color = primary, fontWeight = FontWeight.Bold, fontSize = fontSizeSp.sp)
                        Text(
                            text = parseInlineMarkdown(trimmed.drop(2), primary, searchQuery),
                            fontSize = fontSizeSp.sp,
                            color = onSurface,
                            lineHeight = (fontSizeSp * 1.45f).sp
                        )
                    }
                }
                trimmed.startsWith("|") && trimmed.endsWith("|") -> {
                    if (!trimmed.contains("---")) {
                        val cells = trimmed.trim('|').split('|').map { it.trim() }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(onSurface.copy(alpha = 0.05f))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            cells.forEach { cell ->
                                Text(
                                    text = parseInlineMarkdown(cell, primary, searchQuery),
                                    fontSize = (fontSizeSp - 0.5f).sp,
                                    color = onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
                trimmed.isNotEmpty() -> {
                    Text(
                        text = parseInlineMarkdown(trimmed, primary, searchQuery),
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * 1.5f).sp,
                        color = onSurface.copy(alpha = 0.92f)
                    )
                }
            }
            i++
        }
    }
}

private fun parseInlineMarkdown(
    input: String,
    accent: Color,
    searchQuery: String
): AnnotatedString {
    val sb = StringBuilder()
    val spans = mutableListOf<Triple<Int, Int, SpanStyle>>()

    var idx = 0
    while (idx < input.length) {
        when {
            input.startsWith("**", idx) -> {
                val end = input.indexOf("**", idx + 2)
                if (end > idx) {
                    val startOut = sb.length
                    sb.append(input.substring(idx + 2, end))
                    spans.add(Triple(startOut, sb.length, SpanStyle(fontWeight = FontWeight.Bold)))
                    idx = end + 2
                } else {
                    sb.append(input[idx++])
                }
            }
            input.startsWith("~~", idx) -> {
                val end = input.indexOf("~~", idx + 2)
                if (end > idx) {
                    val startOut = sb.length
                    sb.append(input.substring(idx + 2, end))
                    spans.add(Triple(startOut, sb.length, SpanStyle(textDecoration = TextDecoration.LineThrough)))
                    idx = end + 2
                } else {
                    sb.append(input[idx++])
                }
            }
            input[idx] == '`' -> {
                val end = input.indexOf('`', idx + 1)
                if (end > idx) {
                    val startOut = sb.length
                    sb.append(input.substring(idx + 1, end))
                    spans.add(
                        Triple(
                            startOut,
                            sb.length,
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = accent.copy(alpha = 0.16f),
                                color = accent
                            )
                        )
                    )
                    idx = end + 1
                } else {
                    sb.append(input[idx++])
                }
            }
            input[idx] == '*' -> {
                val end = input.indexOf('*', idx + 1)
                if (end > idx) {
                    val startOut = sb.length
                    sb.append(input.substring(idx + 1, end))
                    spans.add(Triple(startOut, sb.length, SpanStyle(fontStyle = FontStyle.Italic)))
                    idx = end + 1
                } else {
                    sb.append(input[idx++])
                }
            }
            input[idx] == '[' -> {
                val closeBracket = input.indexOf(']', idx + 1)
                if (closeBracket > idx && closeBracket + 1 < input.length && input[closeBracket + 1] == '(') {
                    val closeParen = input.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket) {
                        val startOut = sb.length
                        sb.append(input.substring(idx + 1, closeBracket))
                        spans.add(
                            Triple(
                                startOut,
                                sb.length,
                                SpanStyle(color = accent, textDecoration = TextDecoration.Underline, fontWeight = FontWeight.Medium)
                            )
                        )
                        idx = closeParen + 1
                    } else {
                        sb.append(input[idx++])
                    }
                } else {
                    sb.append(input[idx++])
                }
            }
            else -> sb.append(input[idx++])
        }
    }

    val finalStr = sb.toString()
    return buildAnnotatedString {
        append(finalStr)
        spans.forEach { (start, end, style) -> addStyle(style, start, end) }
        if (searchQuery.isNotBlank()) {
            Regex(Regex.escape(searchQuery), RegexOption.IGNORE_CASE).findAll(finalStr).forEach { m ->
                addStyle(
                    SpanStyle(background = Color(0xFFFFD54F).copy(alpha = 0.5f), color = Color.Black),
                    m.range.first,
                    m.range.last + 1
                )
            }
        }
    }
}
