package com.rebuild.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollToNodeAction
import com.rebuild.data.MemoryPersistence
import com.rebuild.data.RebuildRepository
import com.rebuild.domain.Action
import com.rebuild.domain.LoadingType
import com.rebuild.domain.Phase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Renders real screens of the app to PNG on the JVM, for design review and before/after comparison: a Galaxy A71-sized
 * phone in light, dark, 200% text and landscape. It only runs when REBUILD_SCREENS names an output folder, so the
 * normal test suite never writes files.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class ScreenshotHarness {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val out = System.getenv("REBUILD_SCREENS")?.let(::File)
    private val prefix = System.getenv("REBUILD_SCREENS_PREFIX").orEmpty()

    // Tuesday 20 October 2026, 18:30: Push is scheduled, and last Tuesday's Push gives "Last time".
    private val now = LocalDateTime.of(2026, 10, 20, 18, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val day = 24 * 60 * 60 * 1000L

    private val platform = object : PlatformActions {
        override val status = MutableStateFlow(PlatformStatus())
        override fun requestNotifications() = Unit
        override fun requestExactAlarms() = Unit
        override fun openBatterySettings() = Unit
        override fun exportBackup() = Unit
        override fun shareBackup() = Unit
        override fun chooseRestore() = Unit
        override val restAlert = MutableStateFlow(RestAlert())
        override fun setRestAlert(alert: RestAlert) { restAlert.value = alert }
        override val tips = MutableStateFlow(TipsState(enabled = false))
        override fun dismissTip(tip: Tip) { tips.value = tips.value.dismiss(tip) }
        override fun setTipsEnabled(enabled: Boolean) { tips.value = tips.value.setEnabled(enabled) }
        override fun resetTips() { tips.value = tips.value.reset() }
        override fun previewRestAlert() {
            if (restAlert.value.sound == RestSound.ALARM) alarmRingingSince.value = now
        }
        override fun stopRestAlarm() { alarmRingingSince.value = null }
        override val alarmRingingSince = MutableStateFlow<Long?>(null)
        override fun announceRestEnd(timerId: String, shortPause: Boolean) = Unit
    }

    @Before fun gate() = assumeTrue("Set REBUILD_SCREENS to render screens", out != null)

    @Test fun light() = tour("light")

    @Test fun dark() {
        RuntimeEnvironment.setQualifiers("+night")
        tour("dark")
    }

    @Test fun largeText() {
        RuntimeEnvironment.setQualifiers("+night")
        RuntimeEnvironment.setFontScale(2f)
        tour("large")
    }

    @Test fun landscape() {
        RuntimeEnvironment.setQualifiers("w914dp-h411dp-land-night")
        tour("land")
    }

    /**
     * The header as a page scrolls under it: each screen shot mid-drag at several distances, after the finger lifts,
     * deep in the page, mid-pull back and at the top again.
     */
    @Test fun headerScroll() = headerTour("light")

    @Test fun headerScrollDark() {
        RuntimeEnvironment.setQualifiers("+night")
        headerTour("dark")
    }

    @Test fun headerScrollLarge() {
        RuntimeEnvironment.setQualifiers("+night")
        RuntimeEnvironment.setFontScale(2f)
        headerTour("large")
    }

    private fun headerTour(mode: String) {
        val repo = runBlocking { seeded() }
        compose.setContent { RebuildApp(repo, platform, clock = { now }) }
        val p = "header-$mode"
        scrollFrames("$p-a-today")
        tap("History")
        scrollFrames("$p-b-history")
        tap("Push")
        scrollFrames("$p-c-detail")
        back()
        tap("More")
        scrollFrames("$p-d-more")
        tap("History")
        tapTag("history-tab-2")
        tapTag("body-weight-trend")
        compose.waitForIdle()
        scrollFrames("$p-e-bodyweight")
    }

    /** Drags the page up in steps (shot at each), lets go, flings deep, then drags back down to the top. */
    private fun scrollFrames(name: String) {
        compose.waitForIdle()
        shot("$name-0")
        val root = compose.onRoot()
        val slop = android.view.ViewConfiguration.get(compose.activity).scaledTouchSlop.toFloat()
        root.performTouchInput { down(Offset(centerX, height * 0.55f)); moveBy(Offset(0f, -slop - 1f)) }
        var at = 0f
        listOf(24, 56, 96).forEach { dp ->
            val px = dp * compose.density.density
            root.performTouchInput { moveBy(Offset(0f, -(px - at))) }
            at = px
            compose.waitForIdle()
            shot("$name-1-drag$dp")
        }
        // Hold still, then lift: no fling, so what shows is the header settling on its own.
        root.performTouchInput { repeat(6) { moveBy(Offset.Zero, delayMillis = 50) }; up() }
        compose.waitForIdle()
        shot("$name-2-lifted")
        root.performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.3f, durationMillis = 300) }
        compose.waitForIdle()
        shot("$name-3-deep")
        // A short pull toward the top: the header stays as it is until the body is back at its top.
        root.performTouchInput { down(Offset(centerX, height * 0.4f)); moveBy(Offset(0f, slop + 1f)) }
        root.performTouchInput { moveBy(Offset(0f, 40 * compose.density.density)) }
        compose.waitForIdle()
        shot("$name-4-pull")
        root.performTouchInput { repeat(6) { moveBy(Offset.Zero, delayMillis = 50) }; up() }
        repeat(3) { root.performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.85f, durationMillis = 250) } }
        compose.waitForIdle()
        shot("$name-5-top")
    }

    private fun tour(mode: String) {
        val repo = runBlocking { seeded() }
        compose.setContent { RebuildApp(repo, platform, clock = { now }) }
        shot("$mode-01-today")
        tap("History")
        shot("$mode-04-history")
        tap("Push")
        shot("$mode-05-history-detail")
        back()
        tap("Plan")
        shot("$mode-06-plan")
        tap("More")
        shot("$mode-07-more")
        tap("Today")
        runBlocking { startToday(repo) }
        compose.waitForIdle()
        shot("$mode-02-today-active")
        tap("Resume workout")
        shot("$mode-03-workout")
        restSkippedAndUndone(mode)
        compose.onNodeWithTag("exercise-picker").performScrollToNode(hasTestTag("exercise-chip-0"))
        tapTag("exercise-chip-0")
        shot("$mode-03c-workout-drop")
        tapTag("group-row")
        shot("$mode-03d-set-and-drop-editor")
        tapTag("group-done")
        tap("Finish")
        shot("$mode-08-finish-dialog")
        tapTag("confirm-button")
        compose.waitForIdle()
        shot("$mode-09-receipt")
        secondaryScreens(mode)
    }

    /** History's exercise chart, the routine library, the exercise library and the phase screen. */
    private fun secondaryScreens(mode: String) {
        if (compose.onAllNodes(hasText("Done") and hasClickAction()).fetchSemanticsNodes().isNotEmpty()) tap("Done")
        else back()
        tap("History")
        tap("Exercises")
        shot("$mode-09b-exercises")
        // The Muscle sort, where the list offers one; the same tour renders a list without it unchanged.
        if (compose.onAllNodes(hasText("Muscle") and hasClickAction()).fetchSemanticsNodes().isNotEmpty()) {
            tap("Muscle")
            shot("$mode-09c-exercises-muscle")
        }
        tap("Incline dumbbell press")
        shot("$mode-10-exercise-history")
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).onFirst()
            .performScrollTo().performTouchInput { click(Offset(width * 0.25f, centerY)) }
        compose.waitForIdle()
        shot("$mode-10b-exercise-history-touched")
        // The records, with what each recent record's rep count was four weeks ago: the list's third item.
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex)).onFirst().performScrollToIndex(2)
        compose.waitForIdle()
        shot("$mode-10c-exercise-history-records")
        back()
        tap("More")
        tap("Routines")
        shot("$mode-11-routines")
        back()
        tap("Exercises")
        shot("$mode-12-library")
        back()
        tap("Training phase")
        shot("$mode-13-phase")
        back()
        bodyScreens(mode)
        restAlertScreens(mode)
    }

    /** The rest alert settings, a rest's end mid-flash and mid-sweep, and a ringing alarm's Stop bar. */
    private fun restAlertScreens(mode: String) {
        tap("More")
        tapTag("more-rest-alert")
        tapTag("rest-sound-chime")
        tapTag("rest-visual-flash")
        shot("$mode-19-rest-alert")
        tryAlertPaused()
        compose.mainClock.advanceTimeBy(140)
        shot("$mode-20-rest-end-flash")
        resumeClock()
        tapTag("rest-visual-sweep")
        tryAlertPaused()
        compose.mainClock.advanceTimeBy(250)
        shot("$mode-21-rest-end-sweep-rising")
        compose.mainClock.advanceTimeBy(700)
        shot("$mode-22-rest-end-sweep-hold")
        resumeClock()
        tapTag("rest-sound-alarm")
        tapTag("rest-visual-none")
        tapTag("rest-alert-try")
        compose.mainClock.advanceTimeBy(7_000)
        shot("$mode-23-rest-alarm-bar")
        tapTag("rest-end-stop")
        platform.restAlert.value = RestAlert()
        back()
    }

    private fun bodyScreens(mode: String) {
        tap("History")
        tapTag("history-tab-2")
        compose.waitForIdle()
        shot("$mode-14-history-body")
        tapTag("body-weight-trend")
        compose.waitForIdle()
        shot("$mode-15-bodyweight")
        touchChart("trend-chart", 0.4f)
        shot("$mode-15b-bodyweight-touched")
        back()
        tapTag("body-site-WAIST")
        shot("$mode-16-waist")
        touchChart("trend-chart", 0.55f)
        shot("$mode-16b-waist-touched")
        back()
        tapTag("body-measurements")
        compose.waitForIdle()
        shot("$mode-17-measurements")
        tapTag("measure-this-week")
        compose.waitForIdle()
        shot("$mode-18-measure-form")
        back()
        back()
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    /** Touches a chart [fraction] of the way across, as a finger would, so the shot shows a selected point. */
    private fun touchChart(tag: String, fraction: Float) {
        val node = compose.onAllNodes(hasTestTag(tag)).onFirst()
        node.performScrollTo()
        scrollClearOfHeader(node.fetchSemanticsNode())
        node.performTouchInput { click(Offset(width * fraction, centerY)) }
        compose.waitForIdle()
    }

    /**
     * Presses "Try alert" and freezes time right there, so a shot can catch the alert mid-motion. The scroll to the
     * button happens first, with the clock running: a scroll animation can't finish on a paused clock, and waiting
     * for it would hang (as it did in landscape, where the button is below the fold).
     */
    private fun tryAlertPaused() {
        val node = compose.onAllNodes(hasTestTag("rest-alert-try")).onFirst()
        node.performScrollTo()
        scrollClearOfHeader(node.fetchSemanticsNode())
        compose.mainClock.autoAdvance = false
        node.performClick()
    }

    /** Lets the alert finish and time run normally again. */
    private fun resumeClock() {
        compose.mainClock.advanceTimeBy(6_000)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    /** Skip offers Undo for a few seconds; Undo brings the same rest back, so the tour goes on as before. */
    private fun restSkippedAndUndone(mode: String) {
        // Through semantics: injected touches don't reach the bars drawn over the layers under Robolectric.
        compose.onAllNodes(hasContentDescription("Skip rest")).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Undo")).fetchSemanticsNodes().isNotEmpty() }
        shot("$mode-03b-rest-skipped-undo")
        compose.onAllNodes(hasText("Undo")).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("rest-bar")).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    private fun tapTag(tag: String) {
        val node = compose.onAllNodes(hasTestTag(tag)).onFirst()
        runCatching { node.performScrollTo() }
        scrollClearOfHeader(node.fetchSemanticsNode())
        node.performClick()
        compose.waitForIdle()
    }

    /**
     * performScrollTo() lines a row up with the edges of its scroll area, which extend under the top header glass and
     * the floating bottom glass, where those panes take the tap. Scrolls the row on until it clears both.
     */
    private fun scrollClearOfHeader(node: SemanticsNode) {
        compose.waitForIdle()
        var delta = 0f
        val header = compose.onAllNodes(hasTestTag("screen-header")).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
        if (header != null) {
            val topOverlap = header.bottom - node.boundsInRoot.top
            if (topOverlap > 0f) delta = -topOverlap
        }
        val bottomGlass = compose.onAllNodes(hasTestTag("bottom-glass")).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
        if (bottomGlass != null && delta == 0f) {
            val bottomOverlap = node.boundsInRoot.bottom - bottomGlass.top
            if (bottomOverlap > 0f) delta = bottomOverlap
        }
        if (delta == 0f) return
        var scrollable: SemanticsNode? = node.parent
        while (scrollable != null && scrollable.config.getOrNull(SemanticsActions.ScrollBy) == null) scrollable = scrollable.parent
        val scrollBy = scrollable?.config?.getOrNull(SemanticsActions.ScrollBy)?.action ?: return
        compose.runOnIdle { scrollBy(0f, delta) }
        compose.waitForIdle()
    }

    private fun tap(text: String) {
        val matcher = hasText(text) and hasClickAction()
        if (compose.onAllNodes(matcher).fetchSemanticsNodes().isEmpty()) {
            // The innermost list: History's tab pager is a scrollable container around its pages' lists.
            compose.onAllNodes(hasScrollToNodeAction() and !hasTestTag("history-pager")).onFirst().performScrollToNode(matcher)
        }
        compose.onAllNodes(matcher).onFirst().performClick()
        compose.waitForIdle()
    }

    private suspend fun seeded(): RebuildRepository {
        val repo = RebuildRepository.fromPersistence(MemoryPersistence()) { now }
        repo.execute(Action.SelectPhase(Phase.BASELINE))
        // Ten weeks of the same routine with a three-week break, so history, its charts and "Last time" have real
        // numbers: loads and reps move between 8 and 12 the way a real double progression does. Each session lists
        // the first exercise's sets (kg per dumbbell × reps); the others follow 5 kg lighter per exercise.
        val pushes = listOf(
            70 to listOf(32.5 to 12, 32.5 to 11),
            63 to listOf(35.0 to 10, 32.5 to 12),
            56 to listOf(35.0 to 11, 35.0 to 9),
            49 to listOf(37.5 to 9, 35.0 to 10),
            28 to listOf(35.0 to 10, 35.0 to 9),
            21 to listOf(37.5 to 10, 37.5 to 8),
            14 to listOf(40.0 to 8, 37.5 to 9),
            7 to listOf(40.0 to 10, 40.0 to 9)
        )
        pushes.forEach { (daysAgo, sets) ->
            val start = now - daysAgo * day
            repo.execute(Action.StartWorkout("push", start))
            val past = requireNotNull(repo.state.value.activeWorkout)
            past.exercises.take(4).forEachIndexed { e, we ->
                repeat(we.targetSets ?: 2) { s ->
                    val (load, reps) = sets[s % sets.size]
                    val kg = if (we.exercise.loading == LoadingType.BODYWEIGHT) null else load - 5 * e
                    repo.execute(Action.SaveSet(past.id, we.id, "p$daysAgo-$e-$s", kg, reps, 2.0, false,
                        start + (e * 10 + s) * 60_000L))
                }
            }
            repo.execute(Action.FinishWorkout(start + 55 * 60_000L, countForWeek = true))
        }
        // Pull on other days, so History's exercise list has several muscles and recency to sort by, and a plank,
        // so it has a measured exercise too.
        listOf(38, 31, 24, 17, 10, 3).forEach { daysAgo ->
            val start = now - daysAgo * day
            repo.execute(Action.StartWorkout("pull", start))
            val past = requireNotNull(repo.state.value.activeWorkout)
            past.exercises.forEachIndexed { e, we ->
                repeat(we.targetSets ?: 2) { s ->
                    val kg = 46.25 - 7.5 * e - daysAgo / 7 * 1.25
                    repo.execute(Action.SaveSet(past.id, we.id, "q$daysAgo-$e-$s", kg, 9 - s, 2.0, false,
                        start + (e * 10 + s) * 60_000L))
                }
            }
            if (daysAgo <= 10) {
                repo.execute(Action.AddWorkoutExercise(past.id, "plank$daysAgo", "plank"))
                repo.execute(Action.SaveEffort(past.id, "plank$daysAgo", "pl$daysAgo", 75 - daysAgo, null, null,
                    start + 50 * 60_000L))
            }
            repo.execute(Action.FinishWorkout(start + 55 * 60_000L, countForWeek = true))
        }
        // Twelve weeks of weigh-ins three mornings a week, drifting down with daily noise, and weekly tape measures.
        val noise = listOf(0.4, -0.3, 0.1, 0.5, -0.2, 0.0, 0.3, -0.4, 0.2)
        (84 downTo 1).filter { it % 7 in setOf(1, 3, 6) }.forEachIndexed { i, daysAgo ->
            val at = now - daysAgo * day - 11 * 3_600_000L
            repo.execute(Action.LogBodyweight("bw$daysAgo", at, 85.0 - (84 - daysAgo) * 0.035 + noise[i % noise.size],
                com.rebuild.domain.MassUnit.KG))
        }
        repo.execute(Action.SetMeasurementSites(listOf(com.rebuild.domain.BodySite.WAIST, com.rebuild.domain.BodySite.CHEST,
            com.rebuild.domain.BodySite.NECK)))
        (8 downTo 1).forEach { w ->
            val at = now - (w * 7 - 5) * day - 10 * 3_600_000L
            val date = com.rebuild.domain.localDateOf(at).toString()
            repo.execute(Action.SaveMeasurements(listOf(
                com.rebuild.domain.BodyMeasurement("waist$w", at, date, com.rebuild.domain.BodySite.WAIST, 91.0 + w * 0.4,
                    com.rebuild.domain.LengthUnit.CM),
                com.rebuild.domain.BodyMeasurement("chest$w", at, date, com.rebuild.domain.BodySite.CHEST, 106.0 + (w % 2) * 0.5,
                    com.rebuild.domain.LengthUnit.CM),
                com.rebuild.domain.BodyMeasurement("neck$w", at, date, com.rebuild.domain.BodySite.NECK, 39.5 + w * 0.06,
                    com.rebuild.domain.LengthUnit.CM)
            )))
        }
        return repo
    }

    private suspend fun startToday(repo: RebuildRepository) {
        val start = now - 20 * 60_000L
        repo.execute(Action.StartWorkout("push", start))
        val today = requireNotNull(repo.state.value.activeWorkout)
        val first = today.exercises.first()
        repo.execute(Action.SaveSet(today.id, first.id, "warm", 20.0, 10, null, true, start + 60_000L))
        repo.execute(Action.SaveSet(today.id, first.id, "t1", 42.5, 10, 2.0, false, now - 30_000L))
        // Set 2 with a drop on it, the way "Add drop to set 2" logs it.
        repo.execute(Action.SaveSet(today.id, first.id, "t2", 42.5, 9, 1.0, false, now - 20_000L))
        repo.execute(Action.LogDrop(today.id, first.id, "g-drop", "t2d", 32.5, 7, 0.0, now - 10_000L))
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // Every window in z-order: the activity, then dialogs, sheets and menus, each dimming what's behind it.
        windows().forEach { view ->
            val params = view.layoutParams as? WindowManager.LayoutParams
            if (params != null && params.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) {
                canvas.drawColor(android.graphics.Color.argb((params.dimAmount * 255).toInt(), 0, 0, 0))
            }
            val at = IntArray(2).also { view.getLocationOnScreen(it) }
            canvas.save()
            canvas.translate(at[0].toFloat(), at[1].toFloat())
            view.draw(canvas)
            canvas.restore()
        }
        val dir = requireNotNull(out).apply { mkdirs() }
        File(dir, "$prefix$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Each shot is a full-screen bitmap; let it go now rather than at the end of a four-pass tour.
        bitmap.recycle()
    }

    @Suppress("UNCHECKED_CAST")
    private fun windows(): List<View> {
        val global = Class.forName("android.view.WindowManagerGlobal")
        val instance = global.getMethod("getInstance").invoke(null)
        val views = global.getDeclaredField("mViews").apply { isAccessible = true }.get(instance) as List<View>
        return views.filter { it.isShown && it.width > 0 }
    }
}
