package com.rebuild.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.rebuild.R
import com.rebuild.ui.theme.RebuildTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A finger never lands perfectly still: a tap is a press, a few pixels of drift, and a lift. Header controls must take
 * such taps (the header covering the page once swallowed the drift, so Back, Finish and More showed their press and did
 * nothing), while a tap on the header's empty space still never reaches a row scrolled beneath it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h914dp-xxhdpi")
class HeaderTapTest {
    @get:Rule val compose = createComposeRule()

    private var backs = 0
    private var actions = 0
    private var rowTaps = 0
    private var menus = 0

    private fun screen() = compose.setContent {
        RebuildTheme {
            ScreenScaffold(
                title = "Lower A",
                onBack = { backs++ },
                collapsesOnScroll = false,
                actions = {
                    SecondaryButton(onClick = { actions++ }, modifier = Modifier.testTag("header-action")) { Text("Finish") }
                    // The workout's overflow menu button, as it's built there.
                    IconButton(onClick = { menus++ }) {
                        RebuildIcon(R.drawable.ic_ellipsis_vertical, contentDescription = "More workout actions")
                    }
                }
            ) {
                Text("Body")
            }
        }
    }

    /** Press, drift [drift] px sideways and down over a few move events, then lift: a real finger's tap. */
    private fun fingerTap(tag: String? = null, description: String? = null, drift: Float = 12f) {
        val node = if (tag != null) compose.onNodeWithTag(tag) else compose.onNodeWithContentDescription(description!!)
        node.performTouchInput {
            down(center)
            moveBy(Offset(drift / 3, drift / 6))
            moveBy(Offset(drift / 3, drift / 6))
            moveBy(Offset(drift / 3, 0f))
            up()
        }
        compose.waitForIdle()
    }

    @Test fun headerBackTakesAFingerTapThatDrifts() {
        screen()
        fingerTap(description = "Back")
        assertEquals(1, backs)
    }

    @Test fun headerActionTakesAFingerTapThatDrifts() {
        screen()
        fingerTap(tag = "header-action")
        assertEquals(1, actions)
    }

    @Test fun headerMenuButtonTakesAFingerTapThatDrifts() {
        screen()
        fingerTap(description = "More workout actions")
        assertEquals(1, menus)
    }

    @Test fun tapOnTheHeadersEmptySpaceNeverReachesTheRowBeneath() {
        compose.setContent {
            Box {
                // The page row, under the header's empty space as when the page has scrolled beneath it.
                Box(Modifier.fillMaxWidth().height(200.dp).testTag("row-beneath").clickable { rowTaps++ })
                Box(Modifier.fillMaxWidth().height(100.dp).then(CoversThePageBeneath).testTag("header-space"))
            }
        }
        fingerTap(tag = "header-space")
        compose.onNodeWithTag("header-space").performTouchInput { click(center) }
        compose.waitForIdle()
        assertEquals(0, rowTaps)
        // Below the header the row still takes taps.
        compose.onNodeWithTag("row-beneath").performTouchInput { click(Offset(centerX, 150.dp.toPx())) }
        compose.waitForIdle()
        assertEquals(1, rowTaps)
    }
}
