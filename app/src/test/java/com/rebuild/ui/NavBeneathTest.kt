package com.rebuild.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the navigation bar sits beneath the layers during a move ([navBeneathWhile]). */
class NavBeneathTest {
    private var leaving = 1f
    private var backed = false

    private fun beneath(
        pop: Boolean = false,
        fade: Boolean = false,
        target: Boolean,
        leavingShows: Boolean?,
        peek: Boolean? = null,
        hasLeavingLayer: Boolean = true
    ) = navBeneathWhile(
        pop = pop, fade = fade, targetShowsNav = target, leavingShowsNav = leavingShows, peekShowsNav = peek,
        leavingAlpha = if (hasLeavingLayer) ({ leaving }) else null, barsBacked = { backed }
    )

    @Test fun aPopBackOntoTheBarEndsTheFrameTheScreenLeavingIsGone() {
        val condition = beneath(pop = true, target = true, leavingShows = false)
        assertTrue("beneath while the workout leaving still shows", condition())
        leaving = 0.01f
        assertTrue(condition())
        leaving = 0f
        assertFalse("above the layers once nothing covers it, not when the whole move settles", condition())
    }

    @Test fun aPopWaitsForAPinnedDocksOpaqueBarBackingToFade() {
        val condition = beneath(pop = true, target = true, leavingShows = false)
        leaving = 0f
        backed = true
        assertTrue("the rest bar's opaque backing still shows: the glass would drop behind it", condition())
        backed = false
        assertFalse(condition())
    }

    @Test fun aPushEitherWayKeepsItBeneathForTheWholeMove() {
        leaving = 0f
        assertTrue("onto the workout", beneath(target = false, leavingShows = true)())
        assertTrue("from a screen without it onto one with it, by push", beneath(target = true, leavingShows = false)())
    }

    @Test fun aPopOntoAScreenWithoutTheBarKeepsItBeneath() {
        leaving = 0f
        assertTrue(beneath(pop = true, target = false, leavingShows = true)())
    }

    @Test fun peersAndFadesNeverPutItBeneath() {
        assertFalse("a tab switch", beneath(fade = true, target = true, leavingShows = true)())
        assertFalse("the finished workout fading to Today", beneath(fade = true, target = true, leavingShows = false)())
        assertFalse("between two screens with the bar", beneath(pop = true, target = true, leavingShows = true)())
        assertFalse("nothing leaving", beneath(target = true, leavingShows = null, hasLeavingLayer = false)())
    }

    @Test fun aBackPreviewKeepsItBeneathWhileItShows() {
        leaving = 0f
        assertTrue("previewing Today under the workout", beneath(target = false, leavingShows = null, peek = true)())
        assertFalse("previewing between two screens with the bar", beneath(target = true, leavingShows = null, peek = true)())
    }
}
