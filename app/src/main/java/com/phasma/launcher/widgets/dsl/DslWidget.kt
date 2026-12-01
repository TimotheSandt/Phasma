package com.phasma.launcher.widgets.dsl

/** What the card of a DSL widget draws: the evaluated tree, or an error message (never a crash). */
sealed interface DslView {
    data class Rendered(val root: DslNode) : DslView
    data class Error(val message: String) : DslView
}

/**
 * Entry point of the widget DSL interpreter (T-76, `docs/QUESTIONS.md` Q-35): parses the `dsl`
 * text of a widget file and evaluates it against the field values of its last polling, on the
 * device, without any compilation step. Pure Kotlin, no Android dependency.
 */
object DslWidget {

    fun render(
        source: String,
        values: Map<String, String?>,
        fieldIds: Set<String>,
        compact: Boolean = false,
        limits: DslLimits = DslLimits(),
        checkCancelled: () -> Unit = {},
    ): DslView = try {
        val program = DslParser.parse(source, limits)
        DslView.Rendered(DslEvaluator(values, fieldIds, limits, compact).render(program))
    } catch (e: DslException) {
        DslView.Error(e.message.orEmpty())
    } catch (e: StackOverflowError) {
        // Not expected (nesting is bounded): kept so that a widget can never crash the launcher.
        DslView.Error("widget trop complexe")
    } catch (e: RuntimeException) {
        DslView.Error("erreur interne du DSL : ${e.message ?: e.javaClass.simpleName}")
    }
}
