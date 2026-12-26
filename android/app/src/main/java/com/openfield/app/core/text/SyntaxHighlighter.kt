package com.openfield.app.core.text

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight

/**
 * Fast, lightweight syntax highlighter for on-device code rendering in Compose.
 * Supports Kotlin, Java, Python, SQL, JSON, JavaScript/TypeScript, C/C++, Bash, YAML, and XML.
 */
object SyntaxHighlighter {

    private val KEYWORD_COLOR = Color(0xFF38BDF8)   // Sky blue
    private val STRING_COLOR = Color(0xFF4ADE80)    // Emerald green
    private val NUMBER_COLOR = Color(0xFFFBBF24)    // Amber
    private val COMMENT_COLOR = Color(0xFF64748B)   // Slate gray
    private val TYPE_COLOR = Color(0xFFC084FC)      // Purple
    private val OPERATOR_COLOR = Color(0xFFF472B6)  // Pink
    private val ANNOTATION_COLOR = Color(0xFFA78BFA)// Violet
    private val DEFAULT_TEXT_COLOR = Color(0xFFE2E8F0) // Light slate

    private val EXACT_KEYWORDS = setOf(
        // Kotlin & Java
        "fun", "val", "var", "class", "object", "interface", "package", "import",
        "return", "if", "else", "when", "for", "while", "do", "break", "continue",
        "try", "catch", "finally", "throw", "null", "true", "false", "this", "super",
        "public", "private", "protected", "internal", "override", "open", "abstract",
        "sealed", "data", "enum", "suspend", "inline", "const", "companion", "lateinit",
        "by", "get", "set", "vararg", "tailrec", "operator", "infix", "typealias",
        "reified", "actual", "expect", "static", "void", "int", "boolean", "float",
        "double", "char", "long", "short", "byte", "new", "instanceof", "assert", "is", "in", "as",
        // Python
        "def", "from", "elif", "except", "lambda", "with", "yield", "pass",
        "async", "await", "self", "None", "True", "False", "raise", "del", "global", "nonlocal", "not", "and", "or",
        // JS / TS
        "let", "function", "export", "default", "typeof", "undefined", "switch", "case",
        // Shell / Bash
        "echo", "grep", "cat", "chmod", "curl", "sudo", "apt", "mkdir", "cd", "rm", "fi", "then", "done", "esac"
    )

    private val SQL_KEYWORDS = setOf(
        "select", "from", "where", "insert", "into", "values", "update", "set",
        "delete", "join", "inner", "left", "right", "outer", "group", "by",
        "order", "having", "limit", "create", "table", "drop", "alter", "primary",
        "key", "foreign", "references", "not", "and", "or", "in", "like", "distinct",
        "count", "sum", "avg", "min", "max", "desc", "asc", "as", "on", "union", "case", "when", "then", "else", "end"
    )

    private val HASH_COMMENT_LANGS = setOf("python", "py", "bash", "sh", "shell", "zsh", "yaml", "yml", "toml", "ruby", "rb", "perl", "r", "dockerfile", "makefile", "ini")
    private val SQL_LANGS = setOf("sql", "sqlite", "postgres", "postgresql", "mysql")
    private val C_FAMILY_LANGS = setOf("kotlin", "kt", "java", "js", "javascript", "ts", "typescript", "c", "cpp", "c++", "cs", "csharp", "go", "rust", "swift", "css", "scss", "json")

    fun highlight(code: String, language: String? = null): AnnotatedString {
        if (code.isBlank()) return AnnotatedString(code)
        if (code.length > 20_000) return AnnotatedString(code)

        val lang = language?.lowercase()?.trim()
        val isJson = lang == "json" || (lang == null && code.trim().startsWith("{") && code.trim().endsWith("}"))
        val isSql = lang in SQL_LANGS
        val allowHashComments = when {
            lang in HASH_COMMENT_LANGS -> true
            lang in C_FAMILY_LANGS || isSql -> false
            else -> false
        }

        return buildAnnotatedString {
            var idx = 0
            val len = code.length
            var inBlockComment = false
            var inTripleQuote: String? = null
            val defaultBuf = StringBuilder()

            fun flushDefault() {
                if (defaultBuf.isNotEmpty()) {
                    pushStyle(SpanStyle(color = DEFAULT_TEXT_COLOR))
                    append(defaultBuf.toString())
                    pop()
                    defaultBuf.clear()
                }
            }

            while (idx < len) {
                if (inBlockComment) {
                    flushDefault()
                    val endIdx = code.indexOf("*/", idx)
                    if (endIdx < 0) {
                        pushStyle(SpanStyle(color = COMMENT_COLOR, fontStyle = FontStyle.Italic))
                        append(code.substring(idx))
                        pop()
                        return@buildAnnotatedString
                    }
                    pushStyle(SpanStyle(color = COMMENT_COLOR, fontStyle = FontStyle.Italic))
                    append(code.substring(idx, endIdx + 2))
                    pop()
                    idx = endIdx + 2
                    inBlockComment = false
                    continue
                }

                if (inTripleQuote != null) {
                    flushDefault()
                    val delim = inTripleQuote
                    val endIdx = code.indexOf(delim, idx)
                    if (endIdx < 0) {
                        pushStyle(SpanStyle(color = STRING_COLOR))
                        append(code.substring(idx))
                        pop()
                        return@buildAnnotatedString
                    }
                    pushStyle(SpanStyle(color = STRING_COLOR))
                    append(code.substring(idx, endIdx + 3))
                    pop()
                    idx = endIdx + 3
                    inTripleQuote = null
                    continue
                }

                val ch = code[idx]
                val next = code.getOrNull(idx + 1)

                // 1. Multi-line block comment (/* ... */)
                if (ch == '/' && next == '*' && !isJson) {
                    flushDefault()
                    inBlockComment = true
                    pushStyle(SpanStyle(color = COMMENT_COLOR, fontStyle = FontStyle.Italic))
                    append("/*")
                    pop()
                    idx += 2
                    continue
                }

                // 2. Line comments (//, -- in SQL, or # in hash-comment languages)
                val isSlashComment = ch == '/' && next == '/' && !isJson
                val isDashComment = ch == '-' && next == '-' && isSql
                val isHashComment = ch == '#' && allowHashComments
                if (isSlashComment || isDashComment || isHashComment) {
                    flushDefault()
                    val nl = code.indexOf('\n', idx)
                    val end = if (nl < 0) len else nl
                    pushStyle(SpanStyle(color = COMMENT_COLOR, fontStyle = FontStyle.Italic))
                    append(code.substring(idx, end))
                    pop()
                    idx = end
                    continue
                }

                // 3. Triple-quoted strings ("""...""" or '''...''')
                if ((ch == '"' || ch == '\'') && next == ch && code.getOrNull(idx + 2) == ch) {
                    flushDefault()
                    val delim = if (ch == '"') "\"\"\"" else "'''"
                    inTripleQuote = delim
                    pushStyle(SpanStyle(color = STRING_COLOR))
                    append(delim)
                    pop()
                    idx += 3
                    continue
                }

                // 4. Single-line string literals ("..." or '...')
                if (ch == '"' || ch == '\'') {
                    flushDefault()
                    val quote = ch
                    val start = idx
                    idx++
                    while (idx < len && code[idx] != quote && code[idx] != '\n') {
                        if (code[idx] == '\\' && idx + 1 < len) idx += 2 else idx++
                    }
                    if (idx < len && code[idx] == quote) idx++
                    val str = code.substring(start, idx)
                    val after = code.indexOfFirstNonSpace(idx)
                    val isJsonKey = isJson && after < len && code[after] == ':'
                    pushStyle(SpanStyle(color = if (isJsonKey) KEYWORD_COLOR else STRING_COLOR))
                    append(str)
                    pop()
                    continue
                }

                // 5. Annotations (@Composable, @Entity, @OptIn)
                if (ch == '@' && next != null && (next.isLetter() || next == '_')) {
                    flushDefault()
                    val start = idx
                    idx++
                    while (idx < len && (code[idx].isLetterOrDigit() || code[idx] == '_')) idx++
                    pushStyle(SpanStyle(color = ANNOTATION_COLOR, fontWeight = FontWeight.Medium))
                    append(code.substring(start, idx))
                    pop()
                    continue
                }

                // 6. Numbers (hex only with 0x/0X prefix)
                if (ch.isDigit()) {
                    flushDefault()
                    val start = idx
                    val isHex = ch == '0' && (next == 'x' || next == 'X')
                    if (isHex) {
                        idx += 2
                        while (idx < len && (code[idx].isDigit() || code[idx] in 'a'..'f' || code[idx] in 'A'..'F' || code[idx] == '_')) idx++
                    } else {
                        while (idx < len && (code[idx].isDigit() || code[idx] == '.' || code[idx] == '_')) idx++
                        if (idx < len && code[idx] in "fFdDlL") idx++
                    }
                    pushStyle(SpanStyle(color = NUMBER_COLOR))
                    append(code.substring(start, idx))
                    pop()
                    continue
                }

                // 7. Identifiers / Keywords / Types
                if (ch.isLetter() || ch == '_') {
                    flushDefault()
                    val start = idx
                    while (idx < len && (code[idx].isLetterOrDigit() || code[idx] == '_')) idx++
                    val word = code.substring(start, idx)
                    val isKeyword = if (isSql) {
                        word.lowercase() in SQL_KEYWORDS
                    } else {
                        word in EXACT_KEYWORDS
                    }
                    when {
                        isKeyword -> {
                            pushStyle(SpanStyle(color = KEYWORD_COLOR, fontWeight = FontWeight.SemiBold))
                            append(word)
                            pop()
                        }
                        word.first().isUpperCase() -> {
                            pushStyle(SpanStyle(color = TYPE_COLOR))
                            append(word)
                            pop()
                        }
                        else -> defaultBuf.append(word)
                    }
                    continue
                }

                // 8. Operators & punctuation
                if ("{}[](),;:=+-*/%&|^!<>?".contains(ch)) {
                    flushDefault()
                    pushStyle(SpanStyle(color = OPERATOR_COLOR))
                    append(ch)
                    pop()
                    idx++
                    continue
                }

                defaultBuf.append(ch)
                idx++
            }
            flushDefault()
        }
    }

    private fun String.indexOfFirstNonSpace(from: Int): Int {
        var i = from
        while (i < length && (this[i] == ' ' || this[i] == '\t')) i++
        return i
    }
}
