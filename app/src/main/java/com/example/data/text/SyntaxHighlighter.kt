package com.example.data.text

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import java.util.Locale

/**
 * Lightweight token-level syntax highlighter for Kotlin, Java, Python, JS/TS,
 * JSON, XML/HTML, SQL, YAML, TOML, CSS, and Shell files.
 */
object SyntaxHighlighter {

    private val commonKeywords = setOf(
        "fun", "val", "var", "class", "object", "interface", "enum", "sealed", "data",
        "override", "private", "public", "protected", "internal", "suspend", "inline",
        "return", "if", "else", "when", "for", "while", "do", "try", "catch", "finally",
        "import", "package", "def", "from", "as", "async", "await", "function", "const",
        "let", "export", "default", "new", "switch", "case", "break", "continue", "true",
        "false", "null", "None", "True", "False", "select", "from", "where", "insert",
        "into", "update", "delete", "create", "table", "index", "join", "on", "order",
        "by", "group", "and", "or", "not", "in", "is", "lambda", "with", "yield", "fn",
        "pub", "struct", "impl", "void", "int", "long", "double", "float", "boolean", "string"
    )

    private val tokenRegex = Regex(
        """(//[^\n]*|#[^\n]*|/\*[\s\S]*?\*/)|("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')|(\b\d+(?:\.\d+)?\b)|(\b[A-Za-z_][A-Za-z0-9_]*\b)|(</?[A-Za-z0-9:_-]+|/?>)|(@[A-Za-z_][A-Za-z0-9_]*)"""
    )

    fun highlight(
        code: String,
        fileName: String,
        isDark: Boolean,
        searchQuery: String = "",
        activeMatchStart: Int = -1
    ): AnnotatedString {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        val kwColor = if (isDark) Color(0xFFCC99FF) else Color(0xFF7B1FA2)
        val strColor = if (isDark) Color(0xFF9CCC65) else Color(0xFF2E7D32)
        val commentColor = if (isDark) Color(0xFF78909C) else Color(0xFF607D8B)
        val numColor = if (isDark) Color(0xFFFFB74D) else Color(0xFFE65100)
        val tagColor = if (isDark) Color(0xFF4FC3F7) else Color(0xFF0277BD)
        val annoColor = if (isDark) Color(0xFFFFD54F) else Color(0xFF8D6E63)
        val baseColor = if (isDark) Color(0xFFE6ECF2) else Color(0xFF1F2933)
        val matchBg = if (isDark) Color(0x66FFD54F) else Color(0x99FFEE58)
        val activeBg = Color(0xCCFF7043)

        val limited = if (code.length > 120_000) code.substring(0, 120_000) else code
        val isMarkup = ext in setOf("xml", "html", "htm", "svg")
        val hashCommentLang = ext in setOf("py", "sh", "yaml", "yml", "toml", "ini", "cfg", "rb")

        return buildAnnotatedString {
            append(limited)
            addStyle(SpanStyle(color = baseColor), 0, limited.length)

            tokenRegex.findAll(limited).forEach { m ->
                val range = m.range
                when {
                    m.groups[1] != null -> {
                        val txt = m.value
                        if (txt.startsWith("#") && !hashCommentLang) return@forEach
                        addStyle(SpanStyle(color = commentColor), range.first, range.last + 1)
                    }
                    m.groups[2] != null -> {
                        addStyle(SpanStyle(color = strColor), range.first, range.last + 1)
                    }
                    m.groups[3] != null -> {
                        addStyle(SpanStyle(color = numColor), range.first, range.last + 1)
                    }
                    m.groups[4] != null -> {
                        val word = m.value
                        if (word in commonKeywords || word.lowercase(Locale.US) in setOf("select", "where", "create", "table", "insert", "delete")) {
                            addStyle(
                                SpanStyle(color = kwColor, fontWeight = FontWeight.SemiBold),
                                range.first,
                                range.last + 1
                            )
                        }
                    }
                    m.groups[5] != null && isMarkup -> {
                        addStyle(SpanStyle(color = tagColor, fontWeight = FontWeight.SemiBold), range.first, range.last + 1)
                    }
                    m.groups[6] != null -> {
                        addStyle(SpanStyle(color = annoColor), range.first, range.last + 1)
                    }
                }
            }

            if (searchQuery.isNotEmpty()) {
                val qLower = searchQuery.lowercase(Locale.getDefault())
                val cLower = limited.lowercase(Locale.getDefault())
                var idx = cLower.indexOf(qLower, 0)
                while (idx >= 0) {
                    val end = (idx + qLower.length).coerceAtMost(limited.length)
                    val bg = if (idx == activeMatchStart) activeBg else matchBg
                    addStyle(SpanStyle(background = bg, color = Color.Black), idx, end)
                    idx = cLower.indexOf(qLower, end)
                }
            }
        }
    }

    fun findMatchOffsets(text: String, query: String): List<Int> {
        if (query.isEmpty()) return emptyList()
        val offsets = mutableListOf<Int>()
        val qLower = query.lowercase(Locale.getDefault())
        val tLower = text.lowercase(Locale.getDefault())
        var idx = tLower.indexOf(qLower, 0)
        while (idx >= 0 && offsets.size < 2000) {
            offsets.add(idx)
            idx = tLower.indexOf(qLower, idx + qLower.length)
        }
        return offsets
    }
}
