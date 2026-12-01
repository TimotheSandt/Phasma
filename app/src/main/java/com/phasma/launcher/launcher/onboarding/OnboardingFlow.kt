package com.phasma.launcher.launcher.onboarding

/**
 * Steps of the onboarding (T-63), in the order they are asked. Device Admin is not asked: nothing
 * uses `lockNow()` yet and the lock screen does not need it (docs/QUESTIONS.md Q-32).
 */
enum class OnboardingStep {
    /** PHASMA chosen as the default home app. */
    DEFAULT_LAUNCHER,

    /** SYSTEM_ALERT_WINDOW ("Afficher par-dessus les autres apps"). */
    OVERLAY,

    /** PHASMA allowed to bind an Android widget (at least one bound by its host). */
    WIDGETS,

    /** MiDaS depth model downloaded (66 Mo, explicit consent). */
    DEPTH_MODEL,
}

/** What is persisted (DataStore, [OnboardingSettings]): done for good, and the steps put off. */
data class OnboardingProgress(
    val completed: Boolean = false,
    val postponed: Set<OnboardingStep> = emptySet(),
)

/** Status of a step on the summary screen. */
enum class StepStatus { GRANTED, POSTPONED, PENDING }

/** What the onboarding shows; null from [OnboardingFlow.screen] = nothing (finished). */
sealed interface OnboardingScreen {
    /**
     * Step [step], number [index] (from 0) of [count]. [notGrantedOnReturn]: the user tried the
     * step's action and came back without the permission (the step says so and offers again).
     */
    data class Step(
        val step: OnboardingStep,
        val index: Int,
        val count: Int,
        val notGrantedOnReturn: Boolean,
    ) : OnboardingScreen

    /** Every step is granted or put off: status of each, then "Terminer". */
    data class Summary(val statuses: Map<OnboardingStep, StepStatus>) : OnboardingScreen
}

/**
 * Pure rules of the onboarding (T-63). The current step is the first one, in [ORDER], that is
 * neither granted (checked again each time the user comes back) nor put off ("Plus tard"). So the
 * flow resumes where it stopped after the app is killed, skips what was granted elsewhere, and a
 * permission granted outside the onboarding is never asked again.
 */
object OnboardingFlow {

    val ORDER: List<OnboardingStep> = OnboardingStep.entries

    /** First step to ask, or null when every step is granted or put off. */
    fun currentStep(granted: Set<OnboardingStep>, postponed: Set<OnboardingStep>): OnboardingStep? =
        ORDER.firstOrNull { it !in granted && it !in postponed }

    /**
     * Screen to show for [progress] and the steps [granted] right now. [attempted] is the step whose
     * action the user last started in this session (null if none): when it is still the current
     * step, the permission was not granted. The depth model step has its own progress and errors.
     */
    fun screen(
        progress: OnboardingProgress,
        granted: Set<OnboardingStep>,
        attempted: OnboardingStep? = null,
    ): OnboardingScreen? {
        if (progress.completed) return null
        val step = currentStep(granted, progress.postponed)
            ?: return OnboardingScreen.Summary(ORDER.associateWith { status(it, granted, progress.postponed) })
        return OnboardingScreen.Step(
            step = step,
            index = ORDER.indexOf(step),
            count = ORDER.size,
            notGrantedOnReturn = attempted == step && step != OnboardingStep.DEPTH_MODEL,
        )
    }

    fun status(step: OnboardingStep, granted: Set<OnboardingStep>, postponed: Set<OnboardingStep>): StepStatus =
        when (step) {
            in granted -> StepStatus.GRANTED
            in postponed -> StepStatus.POSTPONED
            else -> StepStatus.PENDING
        }

    /** "Plus tard" on [step]: the next step comes. */
    fun postpone(progress: OnboardingProgress, step: OnboardingStep): OnboardingProgress =
        progress.copy(postponed = progress.postponed + step)

    /** "Revoir les étapes reportées" on the summary: the steps put off are asked again, in order. */
    fun reviewPostponed(progress: OnboardingProgress): OnboardingProgress = progress.copy(postponed = emptySet())

    /** "Terminer": the onboarding is no longer shown at start. */
    fun finish(progress: OnboardingProgress): OnboardingProgress = progress.copy(completed = true)

    /** Relaunched from the edit mode: from the first step not granted, nothing put off. */
    fun restart(): OnboardingProgress = OnboardingProgress()
}
