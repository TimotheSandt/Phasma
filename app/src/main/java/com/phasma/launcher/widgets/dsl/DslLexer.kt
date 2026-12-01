package com.phasma.launcher.widgets.dsl

enum class TokenType {
    IDENT, NUMBER, STRING,
    LPAREN, RPAREN, LBRACE, RBRACE, LBRACKET, RBRACKET,
    COMMA, COLON, DOT, QUESTION,
    PLUS, MINUS, STAR, SLASH, PERCENT,
    BANG, EQ_EQ, BANG_EQ, LT, LT_EQ, GT, GT_EQ, AND_AND, OR_OR,
    EOF,
}

/** Piece of a string literal: plain text, or the tokens of a `\(expression)` (ending with EOF). */
sealed interface StringPart {
    data class Text(val text: String) : StringPart
    data class Interpolation(val tokens: List<Token>) : StringPart
}

/** [number] is set for NUMBER, [parts] for STRING. [line] and [column] are 1-based. */
data class Token(
    val type: TokenType,
    val text: String,
    val line: Int,
    val column: Int,
    val number: Double = 0.0,
    val parts: List<StringPart> = emptyList(),
)

/**
 * Turns DSL source into tokens (T-76). Keywords (`widget`, `view`, `if`, `for`…) are IDENT
 * tokens, told apart by the parser. Comments: `// …` and `/* … */`. Strings are double-quoted,
 * on one line, with the escapes `\n \t \" \\` and Swift-like interpolation `\(expression)`.
 */
class DslLexer(private val source: String, private val limits: DslLimits = DslLimits()) {

    private var pos = 0
    private var line = 1
    private var column = 1
    private var count = 0
    private var interpolationDepth = 0

    fun tokenize(): List<Token> {
        if (source.length > limits.maxSourceChars) {
            throw DslException(
                "source trop longue (${source.length} caractères, maximum ${limits.maxSourceChars})", 1, 1,
            )
        }
        return lexUntil(insideInterpolation = false, openLine = 1, openColumn = 1)
    }

    private fun lexUntil(insideInterpolation: Boolean, openLine: Int, openColumn: Int): List<Token> {
        val out = mutableListOf<Token>()
        var parens = 0
        while (true) {
            skipTrivia()
            if (pos >= source.length) {
                if (insideInterpolation) throw DslException("interpolation \\( non fermée", openLine, openColumn)
                out += Token(TokenType.EOF, "fin du texte", line, column)
                return out
            }
            val c = source[pos]
            if (insideInterpolation && c == ')' && parens == 0) {
                out += Token(TokenType.EOF, ")", line, column)
                advance()
                return out
            }
            val token = next()
            if (insideInterpolation) {
                if (token.type == TokenType.LPAREN) parens++
                if (token.type == TokenType.RPAREN) parens--
            }
            if (++count > limits.maxTokens) {
                throw DslException("trop de symboles (maximum ${limits.maxTokens})", token.line, token.column)
            }
            out += token
        }
    }

    private fun skipTrivia() {
        while (pos < source.length) {
            val c = source[pos]
            when {
                c.isWhitespace() -> advance()
                c == '/' && peekChar(1) == '/' -> while (pos < source.length && source[pos] != '\n') advance()
                c == '/' && peekChar(1) == '*' -> {
                    val startLine = line
                    val startColumn = column
                    advance(); advance()
                    while (pos < source.length && !(source[pos] == '*' && peekChar(1) == '/')) advance()
                    if (pos >= source.length) throw DslException("commentaire /* non fermé", startLine, startColumn)
                    advance(); advance()
                }
                else -> return
            }
        }
    }

    private fun next(): Token {
        val startLine = line
        val startColumn = column
        val c = source[pos]
        fun single(type: TokenType): Token {
            advance()
            return Token(type, c.toString(), startLine, startColumn)
        }
        fun double(type: TokenType, text: String): Token {
            advance(); advance()
            return Token(type, text, startLine, startColumn)
        }
        return when {
            c.isLetter() || c == '_' -> {
                val start = pos
                while (pos < source.length && (source[pos].isLetterOrDigit() || source[pos] == '_')) advance()
                Token(TokenType.IDENT, source.substring(start, pos), startLine, startColumn)
            }
            c in '0'..'9' -> number(startLine, startColumn)
            c == '"' -> string(startLine, startColumn)
            c == '(' -> single(TokenType.LPAREN)
            c == ')' -> single(TokenType.RPAREN)
            c == '{' -> single(TokenType.LBRACE)
            c == '}' -> single(TokenType.RBRACE)
            c == '[' -> single(TokenType.LBRACKET)
            c == ']' -> single(TokenType.RBRACKET)
            c == ',' -> single(TokenType.COMMA)
            c == ':' -> single(TokenType.COLON)
            c == '.' -> single(TokenType.DOT)
            c == '?' -> single(TokenType.QUESTION)
            c == '+' -> single(TokenType.PLUS)
            c == '-' -> single(TokenType.MINUS)
            c == '*' -> single(TokenType.STAR)
            c == '/' -> single(TokenType.SLASH)
            c == '%' -> single(TokenType.PERCENT)
            c == '=' && peekChar(1) == '=' -> double(TokenType.EQ_EQ, "==")
            c == '!' && peekChar(1) == '=' -> double(TokenType.BANG_EQ, "!=")
            c == '!' -> single(TokenType.BANG)
            c == '<' && peekChar(1) == '=' -> double(TokenType.LT_EQ, "<=")
            c == '<' -> single(TokenType.LT)
            c == '>' && peekChar(1) == '=' -> double(TokenType.GT_EQ, ">=")
            c == '>' -> single(TokenType.GT)
            c == '&' && peekChar(1) == '&' -> double(TokenType.AND_AND, "&&")
            c == '|' && peekChar(1) == '|' -> double(TokenType.OR_OR, "||")
            c == '=' -> throw DslException("« = » inconnu : utilisez « : » pour une propriété, « == » pour comparer", startLine, startColumn)
            else -> throw DslException("caractère inattendu « $c »", startLine, startColumn)
        }
    }

    private fun number(startLine: Int, startColumn: Int): Token {
        val start = pos
        while (pos < source.length && source[pos] in '0'..'9') advance()
        if (pos < source.length && source[pos] == '.' && peekChar(1)?.let { it in '0'..'9' } == true) {
            advance()
            while (pos < source.length && source[pos] in '0'..'9') advance()
        }
        val text = source.substring(start, pos)
        return Token(TokenType.NUMBER, text, startLine, startColumn, number = text.toDouble())
    }

    private fun string(startLine: Int, startColumn: Int): Token {
        val start = pos
        advance() // opening quote
        val parts = mutableListOf<StringPart>()
        val text = StringBuilder()
        while (true) {
            if (pos >= source.length || source[pos] == '\n') {
                throw DslException("chaîne non fermée (il manque « \" »)", startLine, startColumn)
            }
            val c = source[pos]
            if (c == '"') {
                advance()
                break
            }
            if (c != '\\') {
                text.append(c)
                advance()
                continue
            }
            val escapeLine = line
            val escapeColumn = column
            advance()
            when (val e = peekChar(0)) {
                'n' -> text.append('\n')
                't' -> text.append('\t')
                '"' -> text.append('"')
                '\\' -> text.append('\\')
                '(' -> {
                    advance()
                    if (text.isNotEmpty()) {
                        parts += StringPart.Text(text.toString())
                        text.clear()
                    }
                    if (++interpolationDepth > MAX_INTERPOLATION_DEPTH) {
                        throw DslException("interpolations trop imbriquées", escapeLine, escapeColumn)
                    }
                    val tokens = lexUntil(insideInterpolation = true, openLine = escapeLine, openColumn = escapeColumn)
                    interpolationDepth--
                    if (tokens.size == 1) throw DslException("interpolation \\( ) vide", escapeLine, escapeColumn)
                    parts += StringPart.Interpolation(tokens)
                    continue
                }
                null -> throw DslException("chaîne non fermée (il manque « \" »)", startLine, startColumn)
                else -> throw DslException("échappement inconnu « \\$e »", escapeLine, escapeColumn)
            }
            advance()
        }
        if (text.isNotEmpty() || parts.isEmpty()) parts += StringPart.Text(text.toString())
        return Token(TokenType.STRING, source.substring(start, pos), startLine, startColumn, parts = parts)
    }

    private fun peekChar(offset: Int): Char? = source.getOrNull(pos + offset)

    private fun advance() {
        if (source[pos] == '\n') {
            line++
            column = 1
        } else {
            column++
        }
        pos++
    }

    private companion object {
        const val MAX_INTERPOLATION_DEPTH = 4
    }
}
