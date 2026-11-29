package com.rebuild.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.rebuild.data.MemoryPersistence
import com.rebuild.data.RebuildRepository
import com.rebuild.domain.Phase
import com.rebuild.domain.RestTimer
import com.rebuild.ui.theme.Motion
import com.rebuild.ui.theme.RebuildTheme
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * The floating bottom bar, compact rail, and floating timer/alarm bars stay compact, keep 48 dp touch targets on every
 * control, fit every label and countdown on one line at 200% text on a narrow 360 dp phone, react to runtime font-scale
 * updates, handle short split-screen rail heights, and mirror cleanly in RTL.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NavBarTest {
    @get:Rule val compose = createComposeRule()

    private fun layoutOf(label: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().config
            .getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.single()
    }

    private fun testEnv(now: Long = 1_700_000_000_000L, platformStatus: PlatformStatus = PlatformStatus()): AppEnv {
        val repo = runBlocking {
            RebuildRepository.fromPersistence(MemoryPersistence()) { now }.also {
                it.execute(com.rebuild.domain.Action.SelectPhase(Phase.BASELINE))
            }
        }
        val platform = object : PlatformActions {
            override val status = MutableStateFlow(platformStatus)
            override fun requestNotifications() = Unit
            override fun requestExactAlarms() = Unit
            override fun openBatterySettings() = Unit
            override fun exportBackup() = Unit
            override fun shareBackup() = Unit
            override fun chooseRestore() = Unit
            override val restAlert = MutableStateFlow(RestAlert())
            override fun setRestAlert(alert: RestAlert) = Unit
            override val tips = MutableStateFlow(TipsState(enabled = false))
            override fun dismissTip(tip: Tip) = Unit
            override fun setTipsEnabled(enabled: Boolean) = Unit
            override fun resetTips() = Unit
            override fun previewRestAlert() = Unit
            override fun stopRestAlarm() = Unit
            override val alarmRingingSince = MutableStateFlow<Long?>(null)
            override fun announceRestEnd(timerId: String, shortPause: Boolean) = Unit
        }
        return AppEnv(repo.state.value, platformStatus, platform, ActionRunner(repo), clock = { now },
            monotonic = { com.rebuild.domain.Monotonic(1, "boot", 0L) })
    }

    @Test
    fun bottomBarIsCompactAndEveryTabKeeps48dpTouchTargetOn360dpPhone() {
        compose.setContent {
            RebuildTheme {
                Box(Modifier.width(360.dp)) {
                    var selected by remember { mutableStateOf(Tab.HOME) }
                    RebuildNavBar(selected = selected, onSelect = { selected = it })
                }
            }
        }
        val density = compose.density.density
        val capsule = compose.onNodeWithTag("bottom-nav").fetchSemanticsNode().boundsInRoot
        val capsuleDp = capsule.height / density
        assertTrue("Floating capsule should be compact (< 64 dp), was $capsuleDp dp", capsuleDp < 64f)
        assertTrue("Floating capsule must still hold 48 dp targets, was $capsuleDp dp", capsuleDp >= 48f)

        Tab.entries.forEach { tab ->
            val node = compose.onNodeWithTag("nav-tab-${tab.route}").fetchSemanticsNode()
            assertEquals(Role.Tab, node.config.getOrNull(SemanticsProperties.Role))
            val touchW = node.touchBoundsInRoot.width / density
            val touchH = node.touchBoundsInRoot.height / density
            assertTrue("${tab.label} width $touchW dp < 48 dp", touchW >= 47.5f)
            assertTrue("${tab.label} height $touchH dp < 48 dp", touchH >= 47.5f)
        }

        compose.onNodeWithTag("nav-tab-${Tab.HOME.route}").assertIsSelected()
        compose.onNodeWithText("Plan").performClick()
        compose.onNodeWithTag("nav-tab-${Tab.PLAN.route}").assertIsSelected()
        compose.onNodeWithTag("nav-tab-${Tab.HOME.route}").assertIsNotSelected()
    }

    @Test
    fun atDoubleTextOn360dpPhoneEveryNavLabelFitsOnOneLineAndMatchesSize() {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                RebuildTheme(darkTheme = true) {
                    Box(Modifier.width(360.dp)) {
                        RebuildNavBar(selected = Tab.HISTORY, onSelect = {})
                    }
                }
            }
        }
        val sizes = Tab.entries.map { tab ->
            val layout = layoutOf(tab.label)
            assertEquals("${tab.label} stays on one line", 1, layout.lineCount)
            val ink = layout.multiParagraph.intrinsics.maxIntrinsicWidth
            assertTrue("${tab.label} fits across ($ink > ${layout.size.width})", ink <= layout.size.width + 1f)
            assertTrue("${tab.label} fits vertically", layout.getLineBottom(0) <= layout.size.height + 0.5f)
            assertFalse("${tab.label} not clipped vertically", layout.didOverflowHeight)
            layout.layoutInput.style.fontSize.value
        }
        assertEquals("all four labels step down together", 1, sizes.toSet().size)
    }

    @Test
    fun runtimeFontScaleChangeRecomputesFittedTabStyle() {
        val scale = mutableFloatStateOf(1f)
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, scale.floatValue)) {
                RebuildTheme {
                    Box(Modifier.width(360.dp)) {
                        RebuildNavBar(selected = Tab.HOME, onSelect = {})
                    }
                }
            }
        }
        val normalSp = layoutOf("History").layoutInput.style.fontSize.value
        scale.floatValue = 2f
        compose.waitForIdle()
        val largeLayout = layoutOf("History")
        assertEquals("History stays on one line after runtime font scale change", 1, largeLayout.lineCount)
        assertTrue("History fits across after runtime change",
            largeLayout.multiParagraph.intrinsics.maxIntrinsicWidth <= largeLayout.size.width + 1f)
        assertTrue("Font size stepped down for 2x scale", largeLayout.layoutInput.style.fontSize.value < normalSp)
    }

    @Test
    fun bottomBarMirrorsInRtl() {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                RebuildTheme {
                    Box(Modifier.width(411.dp)) {
                        RebuildNavBar(selected = Tab.HOME, onSelect = {})
                    }
                }
            }
        }
        val today = compose.onNodeWithTag("nav-tab-${Tab.HOME.route}").fetchSemanticsNode().boundsInRoot
        val more = compose.onNodeWithTag("nav-tab-${Tab.MORE.route}").fetchSemanticsNode().boundsInRoot
        assertTrue("Today sits on the right in RTL (${today.left} vs ${more.right})", today.left >= more.right - 1f)
    }

    @Test
    fun compactRailKeeps48dpTargetsAndFitsDoubleTextAndShortHeight() {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                RebuildTheme(darkTheme = true) {
                    // Ultra-short split-screen height (< 268 dp) verifies scroll fallback without squeezing targets.
                    Box(Modifier.height(220.dp)) {
                        RebuildNavRail(selected = Tab.PLAN, onSelect = {})
                    }
                }
            }
        }
        val density = compose.density.density
        val rail = compose.onNodeWithTag("nav-rail").fetchSemanticsNode().boundsInRoot
        assertTrue("Compact rail should be under 80 dp wide, was ${rail.width / density} dp", rail.width / density < 80f)
        Tab.entries.forEach { tab ->
            val node = compose.onNodeWithTag("nav-tab-${tab.route}").fetchSemanticsNode()
            assertTrue("${tab.label} rail natural height >= 48 dp (${node.size.height / density})",
                node.size.height / density >= 47.5f)
            assertTrue("${tab.label} rail width >= 48 dp (${node.size.width / density})",
                node.size.width / density >= 47.5f)
            val layout = layoutOf(tab.label)
            assertEquals("${tab.label} rail label on one line", 1, layout.lineCount)
            assertTrue("${tab.label} rail label fits across", layout.multiParagraph.intrinsics.maxIntrinsicWidth <= layout.size.width + 1f)
        }
    }

    @Test
    fun floatingRestBarCountdownNeverClipsAt200PercentTextOn360dpPhone() {
        val now = 1_700_000_000_000L
        val env = testEnv(now, PlatformStatus(notificationsAllowed = false))
        val timer = RestTimer("t1", "w1", "e1", now + 600_000L) // 10:00 (widest typical countdown)
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                RebuildTheme(darkTheme = true) {
                    Box(Modifier.width(360.dp)) {
                        RestBar(env, timer, aboveNavBar = true)
                    }
                }
            }
        }
        val layout = layoutOf("Rest 10:00")
        assertEquals("Countdown stays on one line", 1, layout.lineCount)
        assertTrue("Countdown never clips horizontally (${layout.multiParagraph.intrinsics.maxIntrinsicWidth} vs ${layout.size.width})",
            layout.multiParagraph.intrinsics.maxIntrinsicWidth <= layout.size.width + 1f)
        assertFalse("Countdown never clips vertically", layout.didOverflowHeight)
        // Alert limitations stay visually rendered and spoken even at 200% font scale.
        compose.onNodeWithContentDescription("Rest 10:00, alerts off", useUnmergedTree = true).assertExists()
        val limitationBounds = compose.onNodeWithTag("rest-limitation", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertTrue("Alert limitation caption has visible width", limitationBounds.width > 0f)
        assertTrue("Alert limitation caption has visible height", limitationBounds.height > 0f)
        assertNonOverlappingTargets("Add 30 seconds", "Skip rest", "Rest options")
    }

    @Test
    fun floatingRestAlarmBarFitsAt200PercentTextOn360dpPhone() {
        val now = 1_700_000_000_000L
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                RebuildTheme(darkTheme = true) {
                    Box(Modifier.width(360.dp)) {
                        RestAlarmBar(since = now - 299_000L, clock = { now }, onStop = {}, aboveNavBar = true)
                    }
                }
            }
        }
        val layout = layoutOf("Rest over +4:59")
        assertEquals("Alarm overtime stays on one line", 1, layout.lineCount)
        assertTrue("Alarm overtime never clips horizontally (${layout.multiParagraph.intrinsics.maxIntrinsicWidth} vs ${layout.size.width})",
            layout.multiParagraph.intrinsics.maxIntrinsicWidth <= layout.size.width + 1f)
        assertFalse("Alarm overtime never clips vertically", layout.didOverflowHeight)
        assertNonOverlappingTargets("Stop alarm")
    }

    @Test
    fun floatingSkippedRestBarAndStopwatchBarMeetTargetsAndFitAt200PercentTextOn360dpPhone() {
        val now = 1_700_000_000_000L
        val env = testEnv(now)
        val timer = RestTimer("t1", "w1", "e1", now + 60_000L, shortPause = true)
        val watch = com.rebuild.domain.Stopwatch(
            id = "sw1",
            workoutId = "w1",
            exerciseId = "e1",
            elapsedMs = 45_000L,
            runningSince = 0L,
            boot = 1,
            session = "s1",
            stopped = false,
            needsConfirmation = false,
            startedAt = now - 45_000L,
            step = 1
        )
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                RebuildTheme(darkTheme = true) {
                    androidx.compose.foundation.layout.Column(Modifier.width(360.dp)) {
                        SkippedRestBar(env, timer, aboveNavBar = true)
                        StopwatchBar(env, watch, onOpen = {}, aboveNavBar = false)
                    }
                }
            }
        }
        val layout = layoutOf("Pause skipped")
        assertEquals("Skipped label stays on one line", 1, layout.lineCount)
        assertTrue("Skipped label never clips horizontally (${layout.multiParagraph.intrinsics.maxIntrinsicWidth} vs ${layout.size.width})",
            layout.multiParagraph.intrinsics.maxIntrinsicWidth <= layout.size.width + 1f)
        assertNonOverlappingTargets("Undo skip, bring the pause back", "Dismiss")
        val density = compose.density.density
        val pause = compose.onNodeWithTag("bar-pause-stopwatch").fetchSemanticsNode().boundsInRoot
        val open = compose.onNodeWithTag("bar-open-workout").fetchSemanticsNode().boundsInRoot
        assertTrue("Pause stopwatch height >= 48 dp (${pause.height / density})", pause.height / density >= 47.5f)
        assertTrue("Pause stopwatch width >= 48 dp (${pause.width / density})", pause.width / density >= 47.5f)
        assertTrue("Open height >= 48 dp (${open.height / density})", open.height / density >= 47.5f)
        assertTrue("Pause and Open never overlap (${pause.right} vs ${open.left})", pause.right <= open.left + 1f)
    }

    private fun assertNonOverlappingTargets(vararg descriptions: String) {
        val density = compose.density.density
        val boxes = descriptions.map { desc ->
            desc to compose.onNodeWithContentDescription(desc).fetchSemanticsNode().boundsInRoot
        }
        boxes.forEach { (desc, box) ->
            assertTrue("$desc height >= 48 dp (${box.height / density})", box.height / density >= 47.5f)
            assertTrue("$desc width >= 48 dp (${box.width / density})", box.width / density >= 47.5f)
        }
        boxes.zipWithNext().forEach { (a, b) ->
            assertTrue("${a.first} overlaps ${b.first} (${a.second.right} vs ${b.second.left})",
                a.second.right <= b.second.left + 1f)
        }
    }

    @Test
    fun restOptionsModalExposesStepButtonsSetTimeAndAlertsAt48dp() {
        val now = 1_700_000_000_000L
        val env = testEnv(now)
        val timer = RestTimer("t1", "w1", "e1", now + 90_000L)
        compose.setContent {
            RebuildTheme {
                Box(Modifier.width(400.dp)) {
                    RestBar(env, timer, aboveNavBar = true)
                }
            }
        }
        compose.onNodeWithContentDescription("Rest options").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Rest options").assertExists()
        compose.onNodeWithText("−30 s").assertExists()
        compose.onNodeWithText("Set time").assertExists()
        compose.onNodeWithText("Rest alerts on time").assertExists()
        val density = compose.density.density
        listOf("rest-options-minus-30", "rest-options-plus-30").forEach { tag ->
            val box = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertTrue("$tag height >= 48 dp (${box.height / density})", box.height / density >= 47.5f)
        }
        val setTimeBox = compose.onNodeWithText("Set time").fetchSemanticsNode().boundsInRoot
        assertTrue("Set time row height >= 48 dp (${setTimeBox.height / density})", setTimeBox.height / density >= 47.5f)
    }

    @Test
    fun draggingHighlightAcrossNavBarCommitsOnlyReleasedTab() {
        val selectedEvents = mutableListOf<Tab>()
        compose.setContent {
            RebuildTheme {
                Box(Modifier.width(400.dp)) {
                    var selected by remember { mutableStateOf(Tab.HOME) }
                    RebuildNavBar(selected = selected, onSelect = {
                        selectedEvents += it
                        selected = it
                    })
                }
            }
        }
        compose.onNodeWithTag("bottom-nav").performTouchInput {
            val y = centerY
            down(Offset(width * 0.125f, y))
            advanceEventTime(160)
            // Scrub across History and Plan all the way to More.
            moveTo(Offset(width * 0.375f, y), delayMillis = 40)
            moveTo(Offset(width * 0.625f, y), delayMillis = 40)
            moveTo(Offset(width * 0.875f, y), delayMillis = 40)
            up()
        }
        compose.waitForIdle()
        assertEquals("Only the final highlighted tab commits on release", listOf(Tab.MORE), selectedEvents)
        compose.onNodeWithTag("nav-tab-${Tab.MORE.route}").assertIsSelected()
    }

    @Test
    fun draggingVerticallyOffNavBarCancelsSelection() {
        val selectedEvents = mutableListOf<Tab>()
        compose.setContent {
            RebuildTheme {
                Box(Modifier.width(400.dp)) {
                    var selected by remember { mutableStateOf(Tab.HOME) }
                    RebuildNavBar(selected = selected, onSelect = {
                        selectedEvents += it
                        selected = it
                    })
                }
            }
        }
        compose.onNodeWithTag("bottom-nav").performTouchInput {
            val y = centerY
            down(Offset(width * 0.125f, y))
            moveTo(Offset(width * 0.625f, y), delayMillis = 50)
            // Drag far upward off-axis (> 88 dp) before lifting: cancels back to Today.
            moveTo(Offset(width * 0.625f, y - 140.dp.toPx()), delayMillis = 50)
            up()
        }
        compose.waitForIdle()
        assertTrue("Cancelling off-axis never commits another tab", selectedEvents.isEmpty())
        compose.onNodeWithTag("nav-tab-${Tab.HOME.route}").assertIsSelected()
    }

    @Test
    fun draggingHighlightInRtlMirrorsDirection() {
        val selectedEvents = mutableListOf<Tab>()
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                RebuildTheme {
                    Box(Modifier.width(400.dp)) {
                        var selected by remember { mutableStateOf(Tab.HOME) }
                        RebuildNavBar(selected = selected, onSelect = {
                            selectedEvents += it
                            selected = it
                        })
                    }
                }
            }
        }
        compose.onNodeWithTag("bottom-nav").performTouchInput {
            val y = centerY
            // In RTL, Today sits on the far right (0.875); dragging left to 0.375 lands on Plan (index 2).
            down(Offset(width * 0.875f, y))
            moveTo(Offset(width * 0.375f, y), delayMillis = 80)
            up()
        }
        compose.waitForIdle()
        assertEquals("RTL leftward drag from Today lands on Plan", listOf(Tab.PLAN), selectedEvents)
        compose.onNodeWithTag("nav-tab-${Tab.PLAN.route}").assertIsSelected()
    }

    @Test
    fun draggingHighlightRespectsInertAndCancelsOnPointerCancel() {
        val selectedEvents = mutableListOf<Tab>()
        var inert by mutableStateOf(true)
        compose.setContent {
            RebuildTheme {
                Box(Modifier.width(400.dp).then(if (inert) INERT else Modifier)) {
                    var selected by remember { mutableStateOf(Tab.HOME) }
                    RebuildNavBar(selected = selected, onSelect = {
                        selectedEvents += it
                        selected = it
                    })
                }
            }
        }
        // While INERT covers the nav bar (transitions / predictive back), dragging must not scrub or commit.
        compose.onNodeWithTag("bottom-nav", useUnmergedTree = true).performTouchInput {
            val y = centerY
            down(Offset(width * 0.125f, y))
            moveTo(Offset(width * 0.875f, y), delayMillis = 60)
            up()
        }
        compose.waitForIdle()
        assertTrue("INERT must block nav bar scrubbing", selectedEvents.isEmpty())

        // With INERT cleared, a system cancel mid-scrub must cancel back to Today instead of committing.
        inert = false
        compose.waitForIdle()
        compose.onNodeWithTag("bottom-nav").performTouchInput {
            val y = centerY
            down(Offset(width * 0.125f, y))
            moveTo(Offset(width * 0.875f, y), delayMillis = 60)
            cancel()
        }
        compose.waitForIdle()
        assertTrue("Pointer cancel mid-scrub must never commit another tab", selectedEvents.isEmpty())
        compose.onNodeWithTag("nav-tab-${Tab.HOME.route}").assertIsSelected()
    }

    @Test
    fun fourDigitRestCountdownNeverClipsAt130PercentTextOn360dpPhone() {
        val now = 1_700_000_000_000L
        val env = testEnv(now)
        val timer = RestTimer("t1", "w1", "e1", now + 600_000L) // 10:00 in two-line portrait mode (1.3f <= 1.3f)
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 1.3f)) {
                RebuildTheme {
                    Box(Modifier.width(360.dp)) {
                        RestBar(env, timer, aboveNavBar = true)
                    }
                }
            }
        }
        val layout = layoutOf("10:00")
        assertEquals("4-digit countdown stays on one line", 1, layout.lineCount)
        assertTrue("4-digit countdown never clips horizontally (${layout.multiParagraph.intrinsics.maxIntrinsicWidth} vs ${layout.size.width})",
            layout.multiParagraph.intrinsics.maxIntrinsicWidth <= layout.size.width + 1f)
        assertNonOverlappingTargets("Add 30 seconds", "Skip rest", "Rest options")
    }

    @Test
    fun navHighlightPillIsCompactAtRestExpandsWhileDraggingAndShrinksOnTargetTab() {
        val rowW = 360f
        val rowH = 50f
        val slotW = rowW / 4f
        val rest0 = computeNavPillRect(
            rowWidth = rowW, rowHeight = rowH, count = 4, visualSlot = 0f,
            expand = 0f, stretch = 0f, restVerticalInsetPx = 3f, dragVerticalBloomPx = 6f, capsuleInsetPx = 4f
        )
        val dragged = computeNavPillRect(
            rowWidth = rowW, rowHeight = rowH, count = 4, visualSlot = 1.4f,
            expand = 1f, stretch = 0.04f, restVerticalInsetPx = 3f, dragVerticalBloomPx = 6f, capsuleInsetPx = 4f
        )
        val settled2 = computeNavPillRect(
            rowWidth = rowW, rowHeight = rowH, count = 4, visualSlot = 2f,
            expand = 0f, stretch = 0f, restVerticalInsetPx = 3f, dragVerticalBloomPx = 6f, capsuleInsetPx = 4f
        )
        assertTrue("Resting pill is narrower than a full slot (${rest0.width} vs $slotW)", rest0.width < slotW * 0.9f)
        assertTrue("Resting pill is shorter than the inner row (${rest0.height} vs $rowH)", rest0.height < rowH)
        assertTrue("Resting pill stays inside row horizontal bounds", rest0.left >= 0f && rest0.left + rest0.width <= rowW)
        assertTrue("Dragged pill grows noticeably wider (${dragged.width} vs ${rest0.width})", dragged.width > rest0.width * 1.25f)
        assertTrue("Dragged pill grows noticeably taller (${dragged.height} vs ${rest0.height})", dragged.height > rest0.height * 1.25f)
        assertEquals("Settled pill on another tab returns to resting width", rest0.width, settled2.width, 0.01f)
        assertEquals("Settled pill on another tab returns to resting height", rest0.height, settled2.height, 0.01f)
        assertTrue("Settled pill moved to the target slot", settled2.left > rest0.left + slotW)
    }

    @Test
    fun navPillSquashAndStretchConservesVisualAreaUnderVelocity() {
        val rowW = 360f
        val rowH = 50f
        val stationary = computeNavPillRect(
            rowWidth = rowW, rowHeight = rowH, count = 4, visualSlot = 1.5f,
            expand = 1f, stretch = 0f, restVerticalInsetPx = 3f, dragVerticalBloomPx = 7f, capsuleInsetPx = 4f
        )
        val fastStretch = computeVelocityStretch(velocitySlotsPerSec = 24f)
        val streaking = computeNavPillRect(
            rowWidth = rowW, rowHeight = rowH, count = 4, visualSlot = 1.5f,
            expand = 1f, stretch = fastStretch, restVerticalInsetPx = 3f, dragVerticalBloomPx = 7f, capsuleInsetPx = 4f
        )
        assertEquals("Zero velocity produces zero stretch", 0f, computeVelocityStretch(0f), 0.0001f)
        assertTrue("Fast drag widens the pill (${streaking.width} vs ${stationary.width})", streaking.width > stationary.width)
        assertTrue("Fast drag subtly thins the pill height (${streaking.height} vs ${stationary.height})", streaking.height < stationary.height)
        val areaRatio = (streaking.width * streaking.height) / (stationary.width * stationary.height)
        assertTrue("Squash-and-stretch roughly conserves visual area (ratio=$areaRatio)", areaRatio in 0.96f..1.04f)
    }

    @Test
    fun navPillTapFlightSwellsMidFlightAndReturnsToZeroOnArrival() {
        assertEquals("No swell for zero-distance move", 0f, computeTapFlightExpand(1f, 1f, 1f), 0.0001f)
        assertEquals("Zero swell at launch", 0f, computeTapFlightExpand(0f, 3f, 0f), 0.0001f)
        assertEquals("Zero swell on arrival", 0f, computeTapFlightExpand(0f, 3f, 3f), 0.0001f)
        val oneSlotMid = computeTapFlightExpand(0f, 1f, 0.5f)
        val threeSlotMid = computeTapFlightExpand(0f, 3f, 1.5f)
        assertTrue("1-slot tap swells noticeably mid-flight ($oneSlotMid)", oneSlotMid > 0.45f)
        assertTrue("3-slot cross-bar tap swells fuller than 1-slot hop ($threeSlotMid vs $oneSlotMid)", threeSlotMid > oneSlotMid)
        assertEquals("Overshoot past target stays cleanly at 0", 0f, computeTapFlightExpand(0f, 2f, 2.05f), 0.0001f)
    }

    @Test
    fun interruptedTapFlightCarriesSwellWithoutPopping() {
        val carry = computeTapFlightExpand(0f, 3f, 1.5f)
        assertEquals("Carry 0 is the plain bell", computeTapFlightExpand(1f, 0f, 0.5f), carriedTapFlightExpand(1f, 0f, 0.5f, 0f), 0.0001f)
        assertEquals("New flight starts at the swell it inherited", carry, carriedTapFlightExpand(1.5f, 0f, 1.5f, carry), 0.0001f)
        var previous = carriedTapFlightExpand(1.5f, 0f, 1.5f, carry)
        var slot = 1.5f
        while (slot > 0f) {
            slot = (slot - 0.05f).coerceAtLeast(0f)
            val next = carriedTapFlightExpand(1.5f, 0f, slot, carry)
            assertTrue("Swell changes smoothly across the interruption ($previous -> $next)", abs(next - previous) < 0.1f)
            previous = next
        }
        assertEquals("Carried swell is gone on arrival", 0f, previous, 0.0001f)
    }

    @Test
    fun navLensNeverExceedsLiftScale() {
        assertTrue(computeNavLensScale(tabIndex = 1, indicatorSlot = 1f, expand = 1.15f) <= Motion.LiftScale + 0.0001f)
    }

    @Test
    fun navLensMagnifiesOnlyUnderExpandedPillAndSettlesToUnityAtRest() {
        for (i in 0..3) {
            assertEquals("Resting tab $i stays at 1.0x", 1f, computeNavLensScale(i, 1f, expand = 0f), 0.0001f)
        }
        val centered = computeNavLensScale(tabIndex = 1, indicatorSlot = 1f, expand = 1f)
        val halfwayA = computeNavLensScale(tabIndex = 0, indicatorSlot = 0.5f, expand = 1f)
        val halfwayB = computeNavLensScale(tabIndex = 1, indicatorSlot = 0.5f, expand = 1f)
        val distant = computeNavLensScale(tabIndex = 3, indicatorSlot = 1f, expand = 1f)
        assertEquals("Centered tab under expanded lens reaches 1.06x", 1.06f, centered, 0.001f)
        assertEquals("Adjacent tabs equidistant from lens magnify equally", halfwayA, halfwayB, 0.001f)
        assertTrue("Halfway magnification sits cleanly between 1.0x and 1.06x ($halfwayA)", halfwayA > 1.01f && halfwayA < 1.05f)
        assertEquals("Distant tab remains unscaled", 1f, distant, 0.0001f)
    }

    @Test
    fun quickTouchDownAndImmediateDragOrTapOnSelectedTabWorksWithoutDelay() {
        val selectedEvents = mutableListOf<Tab>()
        compose.setContent {
            RebuildTheme {
                Box(Modifier.width(400.dp)) {
                    var selected by remember { mutableStateOf(Tab.HOME) }
                    RebuildNavBar(selected = selected, onSelect = {
                        selectedEvents += it
                        selected = it
                    })
                }
            }
        }
        // Brief tap on the already-selected tab blooms and settles without switching away from Today.
        compose.onNodeWithTag("bottom-nav").performTouchInput {
            val y = centerY
            down(Offset(width * 0.125f, y))
            advanceEventTime(40)
            up()
        }
        compose.waitForIdle()
        assertTrue("Brief tap on Today never switches to another tab", selectedEvents.all { it == Tab.HOME })
        compose.onNodeWithTag("nav-tab-${Tab.HOME.route}").assertIsSelected()
        selectedEvents.clear()

        // Immediate drag (0 ms hold delay) from Today to Plan commits Plan cleanly.
        compose.onNodeWithTag("bottom-nav").performTouchInput {
            val y = centerY
            down(Offset(width * 0.125f, y))
            moveTo(Offset(width * 0.625f, y), delayMillis = 30)
            up()
        }
        compose.waitForIdle()
        assertEquals(listOf(Tab.PLAN), selectedEvents)
        compose.onNodeWithTag("nav-tab-${Tab.PLAN.route}").assertIsSelected()

        // Direct cross-bar tap back to Today runs tap-flight swell and settles cleanly.
        compose.onNodeWithText("Today").performClick()
        compose.waitForIdle()
        assertEquals(listOf(Tab.PLAN, Tab.HOME), selectedEvents)
        compose.onNodeWithTag("nav-tab-${Tab.HOME.route}").assertIsSelected()
    }
    @Test
    fun slowTapsOnNeighbouringAndSelectedTabsAreNeverSwallowed() {
        val selectedEvents = mutableListOf<Tab>()
        compose.setContent {
            RebuildTheme {
                Box(Modifier.width(400.dp)) {
                    var selected by remember { mutableStateOf(Tab.HOME) }
                    RebuildNavBar(selected = selected, onSelect = {
                        selectedEvents += it
                        selected = it
                    })
                }
            }
        }
        fun slowTap(fraction: Float) {
            compose.onNodeWithTag("bottom-nav").performTouchInput { down(Offset(width * fraction, centerY)) }
            compose.mainClock.advanceTimeBy(220)
            compose.onNodeWithTag("bottom-nav").performTouchInput {
                advanceEventTime(220)
                up()
            }
            compose.waitForIdle()
        }
        // Just inside History, next to the resting Today pill: an ordinary tap, never a grab.
        slowTap(0.30f)
        assertEquals(listOf(Tab.HISTORY), selectedEvents)
        compose.onNodeWithTag("nav-tab-${Tab.HISTORY.route}").assertIsSelected()
        selectedEvents.clear()

        // A slow (past the hold haptic, short of a long press) re-tap of the selected tab still reaches onSelect.
        slowTap(0.375f)
        assertEquals(listOf(Tab.HISTORY), selectedEvents)
    }

    /**
     * Mean x of the pixels drawn in exactly the pill's colour, as a fraction of the bar's width. Drawn by hand from the
     * view so it works with the clock paused (a capture would wait for frames, letting the pill catch up).
     */
    private fun pillCentre(view: android.view.View, fill: Color): Float {
        val bounds = compose.onNodeWithTag("bottom-nav").fetchSemanticsNode().boundsInRoot
        val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        val target = fill.toArgb()
        var sum = 0.0
        var n = 0
        for (y in bounds.top.toInt() until bounds.bottom.toInt()) for (x in bounds.left.toInt() until bounds.right.toInt()) {
            if (bitmap.getPixel(x, y) == target) {
                sum += x - bounds.left
                n++
            }
        }
        assertTrue("pill drawn", n > 0)
        return (sum / n / bounds.width).toFloat()
    }

    @Test
    fun heldPillStaysUnderAFingerMovingEveryFrame() {
        var fill = Color.Unspecified
        lateinit var view: android.view.View
        compose.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            RebuildTheme {
                fill = MaterialTheme.colorScheme.secondaryContainer
                Box(Modifier.width(400.dp)) {
                    var selected by remember { mutableStateOf(Tab.HOME) }
                    RebuildNavBar(selected = selected, onSelect = { selected = it })
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        // A real drag: one move per frame, from Today's centre (0.125) steadily across to Plan's (0.625).
        compose.onNodeWithTag("bottom-nav").performTouchInput { down(Offset(width * 0.125f, centerY)) }
        compose.mainClock.advanceTimeByFrame()
        val steps = 20
        for (i in 1..steps) {
            compose.onNodeWithTag("bottom-nav").performTouchInput {
                moveTo(Offset(width * (0.125f + 0.5f * i / steps), centerY), delayMillis = 16)
            }
            compose.mainClock.advanceTimeByFrame()
        }
        compose.mainClock.advanceTimeByFrame()
        val centre = pillCentre(view, fill)
        // Within a fifth of a tab of the finger while it is still moving, not left behind near where it started.
        assertTrue("pill at $centre, finger at 0.625", abs(centre - 0.625f) < 0.05f)
        compose.onNodeWithTag("bottom-nav").performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithTag("nav-tab-${Tab.PLAN.route}").assertIsSelected()
    }
}
