package com.phasma.launcher.launcher.onboarding

import com.phasma.launcher.launcher.onboarding.OnboardingStep.DEFAULT_LAUNCHER
import com.phasma.launcher.launcher.onboarding.OnboardingStep.DEPTH_MODEL
import com.phasma.launcher.launcher.onboarding.OnboardingStep.OVERLAY
import com.phasma.launcher.launcher.onboarding.OnboardingStep.WIDGETS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-63: order, "Plus tard", resume, next step from what is granted. */
class OnboardingFlowTest {

    private fun step(screen: OnboardingScreen?) = (screen as OnboardingScreen.Step).step

    @Test
    fun `steps are asked in order launcher, overlay, widgets, depth model, without Device Admin`() {
        assertEquals(listOf(DEFAULT_LAUNCHER, OVERLAY, WIDGETS, DEPTH_MODEL), OnboardingFlow.ORDER)
    }

    @Test
    fun `first launch starts at the default launcher step, numbered 1 of 4`() {
        val screen = OnboardingFlow.screen(OnboardingProgress(), granted = emptySet()) as OnboardingScreen.Step
        assertEquals(DEFAULT_LAUNCHER, screen.step)
        assertEquals(0, screen.index)
        assertEquals(4, screen.count)
        assertFalse(screen.notGrantedOnReturn)
    }

    @Test
    fun `granting a step moves to the next one`() {
        assertEquals(OVERLAY, step(OnboardingFlow.screen(OnboardingProgress(), setOf(DEFAULT_LAUNCHER))))
        assertEquals(WIDGETS, step(OnboardingFlow.screen(OnboardingProgress(), setOf(DEFAULT_LAUNCHER, OVERLAY))))
        assertEquals(DEPTH_MODEL, step(OnboardingFlow.screen(OnboardingProgress(), setOf(DEFAULT_LAUNCHER, OVERLAY, WIDGETS))))
    }

    @Test
    fun `a step granted elsewhere is skipped, even out of order`() {
        assertEquals(DEFAULT_LAUNCHER, OnboardingFlow.currentStep(granted = setOf(OVERLAY, WIDGETS), postponed = emptySet()))
        assertEquals(DEPTH_MODEL, OnboardingFlow.currentStep(granted = setOf(DEFAULT_LAUNCHER, OVERLAY, WIDGETS), postponed = emptySet()))
    }

    @Test
    fun `plus tard moves on without granting`() {
        var progress = OnboardingFlow.postpone(OnboardingProgress(), DEFAULT_LAUNCHER)
        assertEquals(OVERLAY, step(OnboardingFlow.screen(progress, emptySet())))
        progress = OnboardingFlow.postpone(progress, OVERLAY)
        progress = OnboardingFlow.postpone(progress, WIDGETS)
        assertEquals(DEPTH_MODEL, step(OnboardingFlow.screen(progress, emptySet())))
    }

    @Test
    fun `every step granted or put off gives the summary with each status`() {
        val progress = OnboardingProgress(postponed = setOf(OVERLAY, DEPTH_MODEL))
        val summary = OnboardingFlow.screen(progress, setOf(DEFAULT_LAUNCHER, WIDGETS)) as OnboardingScreen.Summary
        assertEquals(
            mapOf(
                DEFAULT_LAUNCHER to StepStatus.GRANTED,
                OVERLAY to StepStatus.POSTPONED,
                WIDGETS to StepStatus.GRANTED,
                DEPTH_MODEL to StepStatus.POSTPONED,
            ),
            summary.statuses,
        )
    }

    @Test
    fun `a put off step granted later shows as granted`() {
        val progress = OnboardingProgress(postponed = OnboardingFlow.ORDER.toSet())
        val summary = OnboardingFlow.screen(progress, setOf(OVERLAY)) as OnboardingScreen.Summary
        assertEquals(StepStatus.GRANTED, summary.statuses[OVERLAY])
    }

    @Test
    fun `finished onboarding shows nothing, whatever is granted`() {
        val done = OnboardingFlow.finish(OnboardingProgress(postponed = setOf(OVERLAY)))
        assertTrue(done.completed)
        assertNull(OnboardingFlow.screen(done, emptySet()))
    }

    @Test
    fun `resume after a restart of the app comes back to the first step neither granted nor put off`() {
        // Stored progress only: the app was killed on the widgets step after putting off the overlay.
        val stored = OnboardingProgress(postponed = setOf(OVERLAY))
        assertEquals(WIDGETS, step(OnboardingFlow.screen(stored, setOf(DEFAULT_LAUNCHER))))
    }

    @Test
    fun `returning without the permission is reported on that step only`() {
        val back = OnboardingFlow.screen(OnboardingProgress(), emptySet(), attempted = DEFAULT_LAUNCHER) as OnboardingScreen.Step
        assertTrue(back.notGrantedOnReturn)
        // Granted on return: next step, nothing reported.
        val granted = OnboardingFlow.screen(OnboardingProgress(), setOf(DEFAULT_LAUNCHER), attempted = DEFAULT_LAUNCHER) as OnboardingScreen.Step
        assertEquals(OVERLAY, granted.step)
        assertFalse(granted.notGrantedOnReturn)
    }

    @Test
    fun `the depth model step reports its own download state, not a refused permission`() {
        val all = setOf(DEFAULT_LAUNCHER, OVERLAY, WIDGETS)
        val screen = OnboardingFlow.screen(OnboardingProgress(), all, attempted = DEPTH_MODEL) as OnboardingScreen.Step
        assertFalse(screen.notGrantedOnReturn)
    }

    @Test
    fun `review of the put off steps asks them again in order`() {
        val progress = OnboardingFlow.reviewPostponed(OnboardingProgress(postponed = setOf(OVERLAY, DEPTH_MODEL)))
        assertEquals(OVERLAY, step(OnboardingFlow.screen(progress, setOf(DEFAULT_LAUNCHER, WIDGETS))))
    }

    @Test
    fun `restart from the edit mode starts again from the first step not granted`() {
        val restarted = OnboardingFlow.restart()
        assertFalse(restarted.completed)
        assertTrue(restarted.postponed.isEmpty())
        assertEquals(WIDGETS, step(OnboardingFlow.screen(restarted, setOf(DEFAULT_LAUNCHER, OVERLAY))))
        // Everything granted: straight to the summary.
        assertTrue(OnboardingFlow.screen(restarted, OnboardingFlow.ORDER.toSet()) is OnboardingScreen.Summary)
    }
}
