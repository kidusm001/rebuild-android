package com.rebuild.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.Modifier
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.geometry.Offset
import com.rebuild.domain.Exercise
import com.rebuild.domain.LoadUnit
import com.rebuild.domain.LoggedSet
import com.rebuild.domain.Phase
import com.rebuild.domain.Workout
import com.rebuild.domain.WorkoutExercise
import com.rebuild.ui.theme.Motion
import com.rebuild.ui.theme.RebuildTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/**
 * Line charts draw themselves in, left to right: part way through Draw in the right of the plot holds only gridlines,
 * and once it ends the line reaches the latest point. Set REBUILD_SCREENS to also save the frames.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChartDrawInTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val press = Exercise("press", "Press")
    private val today = LocalDate.parse("2026-11-10")

    private fun session(date: String, load: Double, name: String = "Push"): HistorySession {
        val set = LoggedSet("s$date", load, 8, null, false, 0)
        val entry = WorkoutExercise("e$date", null, press, 2, null, null, 8, 12, null, 90, sets = listOf(set))
        val workout = Workout("w$date", null, name, Phase.BASELINE, 0, 1, exercises = listOf(entry), startDate = date)
        return historySessions(listOf(workout), press.identity(), LoadUnit.KG).single()
    }

    /** Pixels in the right fifth of [tag]'s drawing that aren't the card or a gridline's grey. */
    private fun inkOnTheRight(tag: String, frame: String): Int {
        // Drawn straight from the window: a capture would wait on a clock this test holds still.
        compose.mainClock.advanceTimeByFrame()
        val root = compose.activity.window.decorView
        val whole = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(whole))
        val box = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
        val bitmap = Bitmap.createBitmap(whole, box.left.toInt(), box.top.toInt(), box.width.toInt(), box.height.toInt())
        System.getenv("REBUILD_SCREENS")?.let { dir ->
            File(dir).mkdirs()
            File(dir, "draw-in-$tag-$frame.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val card = bitmap.getPixel(1, 1)
        var ink = 0
        for (x in bitmap.width * 4 / 5 until bitmap.width) for (y in 0 until bitmap.height) {
            val p = bitmap.getPixel(x, y)
            if (p == card) continue
            val r = (p shr 16) and 0xff; val g = (p shr 8) and 0xff; val b = p and 0xff
            // Amber line, wash, dots and ring are warm; gridlines are grey.
            if (r - b > 40) ink++
        }
        return ink
    }

    private fun assertDrawsIn(tag: String) {
        compose.mainClock.advanceTimeBy(Motion.Draw / 3L)
        val early = inkOnTheRight(tag, "early")
        compose.mainClock.advanceTimeBy(Motion.Draw.toLong())
        val done = inkOnTheRight(tag, "done")
        assertTrue("$tag: early $early, done $done", early * 10 < done)
    }

    @Test fun theHeaviestSetChartDrawsIn() {
        val sessions = listOf(session("2026-10-18", 40.0), session("2026-10-25", 45.0), session("2026-11-01", 50.0))
        compose.mainClock.autoAdvance = false
        compose.setContent { RebuildTheme { TopSetChart(sessions, LoadUnit.KG, press, today) } }
        assertDrawsIn("top-set-chart")
    }

    @Test fun theBodyTrendChartDrawsIn() {
        val line = listOf(listOf(
            ChartPoint(LocalDate.parse("2026-09-01"), 82.0),
            ChartPoint(LocalDate.parse("2026-10-01"), 81.0),
            ChartPoint(LocalDate.parse("2026-11-10"), 80.0)))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            RebuildTheme {
                Column {
                    TrendChart(emptyList(), line, LocalDate.parse("2026-09-01"), today, { oneDecimal(it) }, "Bodyweight")
                }
            }
        }
        assertDrawsIn("trend-chart")
    }

    @Test fun withAnimationsRemovedTheChartIsWholeFromItsFirstFrame() {
        android.provider.Settings.Global.putFloat(compose.activity.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val sessions = listOf(session("2026-10-18", 40.0), session("2026-10-25", 45.0), session("2026-11-01", 50.0))
        compose.mainClock.autoAdvance = false
        compose.setContent { RebuildTheme { TopSetChart(sessions, LoadUnit.KG, press, today) } }
        val first = inkOnTheRight("top-set-chart", "scale0-first")
        compose.mainClock.advanceTimeBy(Motion.Draw * 2L)
        assertTrue("first $first", first > 0 && first == inkOnTheRight("top-set-chart", "scale0-done"))
    }

    @Test fun splittingByWorkoutDoesNotDrawTheChartInAgain() {
        val sessions = listOf(session("2026-10-18", 60.0, "Lower A"), session("2026-10-20", 50.0, "Lower B"),
            session("2026-10-25", 62.5, "Lower A"), session("2026-10-27", 52.5, "Lower B"), session("2026-11-01", 65.0, "Lower A"))
        compose.mainClock.autoAdvance = false
        compose.setContent { RebuildTheme { TopSetChart(sessions, LoadUnit.KG, press, today) } }
        compose.mainClock.advanceTimeBy(Motion.Draw * 2L)
        compose.onNodeWithTag("split-by-workout").performClick()
        compose.mainClock.advanceTimeBy(Motion.Draw / 3L)
        assertTrue("split shows the whole chart", inkOnTheRight("top-set-chart", "split") > 0)
    }

    @Test fun theSetChartDrawsIn() {
        val days = listOf("2026-10-18", "2026-10-25", "2026-11-01").map { LocalDate.parse(it).toEpochDay() * 86_400_000L }
        compose.mainClock.autoAdvance = false
        compose.setContent { RebuildTheme { SetChart("Reps", listOf(listOf(8.0, 7.0), listOf(9.0, 8.0), listOf(10.0, 9.0)), days) } }
        assertDrawsIn("set-chart-plot")
    }

    private val weights = listOf(listOf(
        ChartPoint(LocalDate.parse("2026-09-01"), 82.0),
        ChartPoint(LocalDate.parse("2026-10-01"), 81.0),
        ChartPoint(LocalDate.parse("2026-11-10"), 80.0)))

    @Test fun leftToItsClockTheChartEndsWhole() {
        // The clock runs on its own and the check waits for idle, as the screenshot tour does.
        compose.setContent {
            RebuildTheme { Column { TrendChart(emptyList(), weights, LocalDate.parse("2026-09-01"), today, { oneDecimal(it) }, "Bodyweight") } }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        assertTrue(inkOnTheRight("trend-chart", "idle") > 0)
    }

    private var pagerRef: PagerState? = null

    @Test fun aChartOnAPageOffToTheSideWaitsUntilThePageIsShown() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            RebuildTheme {
                val pages = rememberPagerState { 2 }
                pagerRef = pages
                // The page beside is composed and laid out, as History's are, but clipped out of the window.
                HorizontalPager(pages, beyondViewportPageCount = 1) { page ->
                    if (page == 1) Column { TrendChart(emptyList(), weights, LocalDate.parse("2026-09-01"), today, { oneDecimal(it) }, "Bodyweight") }
                    else Box(Modifier.fillMaxSize())
                }
            }
        }
        compose.mainClock.advanceTimeBy(Motion.Draw * 3L)
        compose.runOnUiThread { pagerRef!!.requestScrollToPage(1) }
        assertDrawsIn("trend-chart")
    }

    @Test fun aRestoredChartIsWholeAtOnce() {
        // Rotation, or a list item scrolled back into view: the chart has drawn in before, so it isn't drawn in again.
        val restore = StateRestorationTester(compose)
        compose.mainClock.autoAdvance = false
        restore.setContent {
            RebuildTheme { Column { TrendChart(emptyList(), weights, LocalDate.parse("2026-09-01"), today, { oneDecimal(it) }, "Bodyweight") } }
        }
        compose.mainClock.advanceTimeBy(Motion.Draw * 2L)
        restore.emulateSavedInstanceStateRestore()
        assertTrue("whole after restore", inkOnTheRight("trend-chart", "restored") > 0)
    }

    @Test fun touchingAChartMidDrawShowsItWhole() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            RebuildTheme { Column { TrendChart(emptyList(), weights, LocalDate.parse("2026-09-01"), today, { oneDecimal(it) }, "Bodyweight") } }
        }
        compose.mainClock.advanceTimeBy(Motion.Draw / 4L)
        compose.onNodeWithTag("trend-chart").performTouchInput { down(Offset(left + 4f, centerY)); up() }
        assertTrue("whole once touched", inkOnTheRight("trend-chart", "touched") > 0)
    }
}
