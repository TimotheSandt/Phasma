package com.phasma.launcher.widgets.dsl

/** Position in the DSL source (1-based). */
data class DslPos(val line: Int, val column: Int)

/** Expressions of the DSL (T-76). */
sealed interface Expr {
    val at: DslPos

    data class NumberLit(val value: Double, override val at: DslPos) : Expr
    data class StringLit(val parts: List<Part>, override val at: DslPos) : Expr {
        sealed interface Part {
            data class Text(val text: String) : Part
            data class Value(val expr: Expr) : Part
        }
    }
    data class BoolLit(val value: Boolean, override val at: DslPos) : Expr
    data class NullLit(override val at: DslPos) : Expr
    data class ArrayLit(val items: List<Expr>, override val at: DslPos) : Expr
    data class Name(val name: String, override val at: DslPos) : Expr
    data class Member(val target: Expr, val name: String, override val at: DslPos) : Expr
    data class Index(val target: Expr, val index: Expr, override val at: DslPos) : Expr
    /** `f(args)` when [callee] is a [Name], `x.f(args)` (method or uniform call) when it is a [Member]. */
    data class Call(val callee: Expr, val args: List<Arg>, override val at: DslPos) : Expr
    data class Unary(val op: TokenType, val operand: Expr, override val at: DslPos) : Expr
    data class Binary(val op: TokenType, val left: Expr, val right: Expr, override val at: DslPos) : Expr
    data class Ternary(val condition: Expr, val ifTrue: Expr, val ifFalse: Expr, override val at: DslPos) : Expr
}

/** Argument of a call, component or modifier; [name] is null for a positional one. */
data class Arg(val name: String?, val value: Expr)

/** Content of a `view` block or of a component's `{ }`. */
sealed interface Item {
    val at: DslPos

    /** `name: value` inside a component body. */
    data class Prop(val name: String, val value: Expr, override val at: DslPos) : Item

    /**
     * Component (`Text("a") { color: red }.padding(4)`) or drawing command (`line(…)`, inside a
     * Canvas). Arguments, body properties and modifiers all set properties of the same name.
     */
    data class Element(
        val name: String,
        val args: List<Arg>,
        val body: List<Item>,
        val modifiers: List<Modifier>,
        override val at: DslPos,
    ) : Item

    data class If(val condition: Expr, val then: List<Item>, val otherwise: List<Item>, override val at: DslPos) : Item

    /** `for item in expr { }` or `for (index, item) in expr { }`. */
    data class For(
        val indexName: String?,
        val itemName: String,
        val iterable: Expr,
        val body: List<Item>,
        override val at: DslPos,
    ) : Item
}

/** `.name(args)` after a component. */
data class Modifier(val name: String, val args: List<Arg>, val at: DslPos)

/** A parsed widget: its optional `widget Name`, the `config` properties (kept, unused in v1) and the view. */
data class DslProgram(
    val name: String?,
    val config: List<Item.Prop>,
    val view: List<Item>,
)
