package com.phasma.launcher.widgets.dsl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DslLexerTest {

    private fun types(source: String) = DslLexer(source).tokenize().map { it.type }

    @Test
    fun `symbols, names, numbers and operators`() {
        assertEquals(
            listOf(
                TokenType.IDENT, TokenType.LPAREN, TokenType.IDENT, TokenType.COLON, TokenType.NUMBER,
                TokenType.RPAREN, TokenType.LBRACE, TokenType.RBRACE, TokenType.DOT, TokenType.IDENT, TokenType.EOF,
            ),
            types("VStack(spacing: 8) {}.padding"),
        )
        assertEquals(
            listOf(
                TokenType.EQ_EQ, TokenType.BANG_EQ, TokenType.LT_EQ, TokenType.GT_EQ, TokenType.LT, TokenType.GT,
                TokenType.AND_AND, TokenType.OR_OR, TokenType.BANG, TokenType.QUESTION, TokenType.PERCENT, TokenType.EOF,
            ),
            types("== != <= >= < > && || ! ? %"),
        )
    }

    @Test
    fun `numbers keep their value and a dot after an integer is a member access`() {
        val tokens = DslLexer("0.75 12 3.x").tokenize()
        assertEquals(0.75, tokens[0].number, 0.0)
        assertEquals(12.0, tokens[1].number, 0.0)
        assertEquals(listOf(TokenType.NUMBER, TokenType.DOT, TokenType.IDENT), tokens.drop(2).take(3).map { it.type })
    }

    @Test
    fun `positions are 1-based lines and columns`() {
        val tokens = DslLexer("Text\n  (\"a\")").tokenize()
        assertEquals(1 to 1, tokens[0].line to tokens[0].column)
        assertEquals(2 to 3, tokens[1].line to tokens[1].column)
        assertEquals(2 to 4, tokens[2].line to tokens[2].column)
    }

    @Test
    fun `comments are skipped`() {
        assertEquals(listOf(TokenType.IDENT, TokenType.IDENT, TokenType.EOF), types("a // note\n/* bloc\n sur deux lignes */ b"))
    }

    @Test
    fun `strings handle escapes and interpolations`() {
        val token = DslLexer("\"Tour \\(data.lap + 1) \\\"ok\\\"\\n\"").tokenize().first()
        assertEquals(TokenType.STRING, token.type)
        assertEquals(3, token.parts.size)
        assertEquals(StringPart.Text("Tour "), token.parts[0])
        val inner = (token.parts[1] as StringPart.Interpolation).tokens.map { it.type }
        assertEquals(
            listOf(TokenType.IDENT, TokenType.DOT, TokenType.IDENT, TokenType.PLUS, TokenType.NUMBER, TokenType.EOF),
            inner,
        )
        assertEquals(StringPart.Text(" \"ok\"\n"), token.parts[2])
    }

    @Test
    fun `interpolation may contain parentheses and strings`() {
        val token = DslLexer("\"\\(format(x, 1)) \\(\"a)\")\"").tokenize().first()
        assertEquals(3, token.parts.size)
        assertTrue(token.parts[0] is StringPart.Interpolation)
        assertTrue(token.parts[2] is StringPart.Interpolation)
    }

    @Test
    fun `errors give line and column`() {
        val unclosed = assertThrows(DslException::class.java) { DslLexer("Text(\n  \"abc)").tokenize() }
        assertEquals(2 to 3, unclosed.line to unclosed.column)
        assertTrue(unclosed.message!!.startsWith("ligne 2, colonne 3 : chaîne non fermée"))

        val unknown = assertThrows(DslException::class.java) { DslLexer("a\n  # b").tokenize() }
        assertEquals(2 to 3, unknown.line to unknown.column)

        val single = assertThrows(DslException::class.java) { DslLexer("x = 1").tokenize() }
        assertTrue(single.reason.contains("« : »"))

        assertThrows(DslException::class.java) { DslLexer("\"\\q\"").tokenize() }
        assertThrows(DslException::class.java) { DslLexer("\"\\(a\"").tokenize() }
        assertThrows(DslException::class.java) { DslLexer("/* sans fin").tokenize() }
    }

    @Test
    fun `source and token limits`() {
        val limits = DslLimits(maxSourceChars = 10, maxTokens = 3)
        assertThrows(DslException::class.java) { DslLexer("a".repeat(11), limits).tokenize() }
        assertThrows(DslException::class.java) { DslLexer("a b c d", limits).tokenize() }
        assertEquals(4, DslLexer("a b c", limits).tokenize().size) // 3 + EOF
    }

    @Test
    fun `nested interpolations are bounded`() {
        var source = "x"
        repeat(6) { source = "\"\\($source)\"" }
        val error = assertThrows(DslException::class.java) { DslLexer(source).tokenize() }
        assertTrue(error.reason.contains("imbriquées"))
    }
}
