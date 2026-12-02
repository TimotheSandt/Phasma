package com.phasma.launcher.widgets.dsl

/**
 * Recursive descent parser of the widget DSL (T-76). Grammar: `docs/SDK_WIDGETS.md` §6.
 * A source is either `widget Name { config { … } view { … } }`, or `view { … }`, or the content
 * of a view directly. Blocks of the reference language not interpreted in v1 (`state`, `api`,
 * `animations`, `actions`) are refused with a clear message rather than ignored.
 */
class DslParser private constructor(
    private val tokens: List<Token>,
    private val limits: DslLimits,
    private var depth: Int,
) {
    private var pos = 0

    companion object {
        /** @throws DslException on the first lexical or syntax error. */
        fun parse(source: String, limits: DslLimits = DslLimits()): DslProgram =
            DslParser(DslLexer(source, limits).tokenize(), limits, 0).program()

        /** Parses one expression (tests, and string interpolations). */
        fun parseExpression(source: String, limits: DslLimits = DslLimits()): Expr {
            val parser = DslParser(DslLexer(source, limits).tokenize(), limits, 0)
            return parser.expression().also { parser.expect(TokenType.EOF, "fin de l'expression") }
        }

        private val UNSUPPORTED_BLOCKS = mapOf(
            "state" to "les données viennent des « fields » du fichier JSON : lisez-les avec data.<id>",
            "api" to "l'API se déclare dans le bloc « api » du fichier JSON",
            "animations" to "les animations ne sont pas encore prises en charge",
            "actions" to "les actions (onTap…) ne sont pas encore prises en charge",
        )
    }

    // ----- program and items -----

    private fun program(): DslProgram {
        val program = when {
            peekIdent("widget") -> widget()
            peekIdent("view") && peek(1).type == TokenType.LBRACE -> {
                advance()
                DslProgram(null, emptyList(), body())
            }
            else -> DslProgram(null, emptyList(), itemsUntil(TokenType.EOF))
        }
        expect(TokenType.EOF, "fin du widget")
        if (program.view.isEmpty()) throw DslException("la vue est vide", 1, 1)
        return program
    }

    private fun widget(): DslProgram {
        advance() // widget
        val name = expect(TokenType.IDENT, "nom du widget").text
        expect(TokenType.LBRACE, "« { » après le nom du widget")
        var config: List<Item.Prop> = emptyList()
        var view: List<Item>? = null
        while (peek().type != TokenType.RBRACE) {
            val block = expect(TokenType.IDENT, "nom de bloc (config ou view)")
            when (block.text) {
                "view" -> {
                    if (view != null) throw error(block, "bloc « view » en double")
                    view = body()
                }
                "config" -> config = body().map { item ->
                    item as? Item.Prop ?: throw DslException(
                        "le bloc « config » ne contient que des propriétés « nom: valeur »", item.at.line, item.at.column,
                    )
                }
                in UNSUPPORTED_BLOCKS -> throw error(
                    block, "le bloc « ${block.text} » n'est pas pris en charge en v1 : ${UNSUPPORTED_BLOCKS[block.text]}",
                )
                else -> throw error(block, "bloc inconnu « ${block.text} » (attendu : config ou view)")
            }
        }
        expect(TokenType.RBRACE, "« } » de fin du widget")
        return DslProgram(name, config, view ?: throw error(peek(), "bloc « view » manquant"))
    }

    private fun body(): List<Item> {
        val open = expect(TokenType.LBRACE, "« { »")
        enter(open)
        val items = itemsUntil(TokenType.RBRACE)
        expect(TokenType.RBRACE, "« } »")
        depth--
        return items
    }

    private fun itemsUntil(end: TokenType): List<Item> {
        val items = mutableListOf<Item>()
        while (peek().type != end && peek().type != TokenType.EOF) {
            items += item()
            if (peek().type == TokenType.COMMA) advance()
        }
        return items
    }

    private fun item(): Item {
        val token = peek()
        if (token.type != TokenType.IDENT) throw error(token, "élément ou propriété attendu, trouvé « ${token.text} »")
        return when {
            token.text == "if" -> ifItem()
            token.text == "for" -> forItem()
            peek(1).type == TokenType.COLON -> {
                advance(); advance()
                Item.Prop(token.text, expression(), token.pos())
            }
            else -> element()
        }
    }

    private fun element(): Item.Element {
        val name = advance()
        val args = if (peek().type == TokenType.LPAREN) arguments() else emptyList()
        val body = if (peek().type == TokenType.LBRACE) body() else emptyList()
        val modifiers = mutableListOf<Modifier>()
        while (peek().type == TokenType.DOT && peek(1).type == TokenType.IDENT) {
            advance()
            val modifier = advance()
            val modifierArgs = if (peek().type == TokenType.LPAREN) arguments() else emptyList()
            modifiers += Modifier(modifier.text, modifierArgs, modifier.pos())
        }
        return Item.Element(name.text, args, body, modifiers, name.pos())
    }

    private fun ifItem(): Item.If {
        val keyword = advance()
        val condition = expression()
        val then = body()
        val otherwise = when {
            !peekIdent("else") -> emptyList()
            peek(1).type == TokenType.IDENT && peek(1).text == "if" -> {
                advance()
                listOf(ifItem())
            }
            else -> {
                advance()
                body()
            }
        }
        return Item.If(condition, then, otherwise, keyword.pos())
    }

    private fun forItem(): Item.For {
        val keyword = advance()
        val indexName: String?
        val itemName: String
        if (peek().type == TokenType.LPAREN) {
            advance()
            indexName = expect(TokenType.IDENT, "nom de l'index").text
            expect(TokenType.COMMA, "« , » entre l'index et l'élément")
            itemName = expect(TokenType.IDENT, "nom de l'élément").text
            expect(TokenType.RPAREN, "« ) »")
        } else {
            indexName = null
            itemName = expect(TokenType.IDENT, "nom de la variable de boucle").text
        }
        val inKeyword = expect(TokenType.IDENT, "« in »")
        if (inKeyword.text != "in") throw error(inKeyword, "« in » attendu, trouvé « ${inKeyword.text} »")
        val iterable = expression()
        return Item.For(indexName, itemName, iterable, body(), keyword.pos())
    }

    private fun arguments(): List<Arg> {
        expect(TokenType.LPAREN, "« ( »")
        val args = mutableListOf<Arg>()
        while (peek().type != TokenType.RPAREN) {
            val name = if (peek().type == TokenType.IDENT && peek(1).type == TokenType.COLON) {
                advance().text.also { advance() }
            } else {
                null
            }
            args += Arg(name, expression())
            if (peek().type == TokenType.COMMA) advance() else break
        }
        expect(TokenType.RPAREN, "« ) » ou « , »")
        return args
    }

    // ----- expressions, by increasing precedence -----

    private fun expression(): Expr {
        enter(peek())
        val condition = binary(0)
        val result = if (peek().type == TokenType.QUESTION) {
            val question = advance()
            val ifTrue = expression()
            expect(TokenType.COLON, "« : » de l'opérateur « ? : »")
            Expr.Ternary(condition, ifTrue, expression(), question.pos())
        } else {
            condition
        }
        depth--
        return result
    }

    private val levels = listOf(
        setOf(TokenType.OR_OR),
        setOf(TokenType.AND_AND),
        setOf(TokenType.EQ_EQ, TokenType.BANG_EQ),
        setOf(TokenType.LT, TokenType.LT_EQ, TokenType.GT, TokenType.GT_EQ),
        setOf(TokenType.PLUS, TokenType.MINUS),
        setOf(TokenType.STAR, TokenType.SLASH, TokenType.PERCENT),
    )

    private fun binary(level: Int): Expr {
        if (level == levels.size) return unary()
        var left = binary(level + 1)
        var chained = 0
        while (peek().type in levels[level]) {
            val op = advance()
            // Each operator of a chain is one more level of the tree (`1 + 1 + …` is left-nested).
            enter(op)
            chained++
            left = Expr.Binary(op.type, left, binary(level + 1), op.pos())
        }
        depth -= chained
        return left
    }

    private fun unary(): Expr {
        val token = peek()
        if (token.type == TokenType.BANG || token.type == TokenType.MINUS) {
            advance()
            enter(token)
            return Expr.Unary(token.type, unary(), token.pos()).also { depth-- }
        }
        return postfix(primary())
    }

    private fun postfix(start: Expr): Expr {
        var expr = start
        var chained = 0
        while (true) {
            val token = peek()
            // Each link (`.a`, `[0]`, `(…)`) nests the expression one level deeper.
            if (token.type == TokenType.DOT || token.type == TokenType.LPAREN || token.type == TokenType.LBRACKET) {
                enter(token)
                chained++
            }
            expr = when (token.type) {
                TokenType.DOT -> {
                    advance()
                    Expr.Member(expr, expect(TokenType.IDENT, "nom après « . »").text, token.pos())
                }
                TokenType.LPAREN -> Expr.Call(expr, arguments(), token.pos())
                TokenType.LBRACKET -> {
                    advance()
                    val index = expression()
                    expect(TokenType.RBRACKET, "« ] »")
                    Expr.Index(expr, index, token.pos())
                }
                else -> {
                    depth -= chained
                    return expr
                }
            }
        }
    }

    private fun primary(): Expr {
        val token = advance()
        return when (token.type) {
            TokenType.NUMBER -> Expr.NumberLit(token.number, token.pos())
            TokenType.STRING -> Expr.StringLit(
                token.parts.map { part ->
                    when (part) {
                        is StringPart.Text -> Expr.StringLit.Part.Text(part.text)
                        is StringPart.Interpolation -> {
                            val inner = DslParser(part.tokens, limits, depth)
                            val expr = inner.expression()
                            inner.expect(TokenType.EOF, "« ) » de fin d'interpolation")
                            Expr.StringLit.Part.Value(expr)
                        }
                    }
                },
                token.pos(),
            )
            TokenType.IDENT -> when (token.text) {
                "true" -> Expr.BoolLit(true, token.pos())
                "false" -> Expr.BoolLit(false, token.pos())
                "null" -> Expr.NullLit(token.pos())
                else -> Expr.Name(token.text, token.pos())
            }
            TokenType.LPAREN -> expression().also { expect(TokenType.RPAREN, "« ) »") }
            TokenType.LBRACKET -> {
                val items = mutableListOf<Expr>()
                while (peek().type != TokenType.RBRACKET) {
                    items += expression()
                    if (peek().type == TokenType.COMMA) advance() else break
                }
                expect(TokenType.RBRACKET, "« ] » ou « , »")
                Expr.ArrayLit(items, token.pos())
            }
            else -> throw error(token, "valeur attendue, trouvé « ${token.text} »")
        }
    }

    // ----- helpers -----

    private fun enter(at: Token) {
        if (++depth > limits.maxNesting) throw error(at, "imbrication trop profonde (maximum ${limits.maxNesting})")
    }

    private fun peek(offset: Int = 0): Token = tokens[(pos + offset).coerceAtMost(tokens.lastIndex)]

    private fun peekIdent(text: String): Boolean = peek().type == TokenType.IDENT && peek().text == text

    private fun advance(): Token = peek().also { if (pos < tokens.lastIndex) pos++ }

    private fun expect(type: TokenType, what: String): Token {
        val token = peek()
        if (token.type != type) throw error(token, "$what attendu, trouvé « ${token.text} »")
        return advance()
    }

    private fun error(token: Token, reason: String) = DslException(reason, token.line, token.column)

    private fun Token.pos() = DslPos(line, column)
}
