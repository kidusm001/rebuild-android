package com.rebuild.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performScrollTo

/**
 * Scrolls this node clear of both the top `screen-header` and the floating `bottom-glass` strip.
 * Compose's `performScrollTo()` reads the scrollable's inner coordinates (which intentionally reach behind both
 * frosted glass panes so scrolled rows glide beneath them), so a below-the-fold row can otherwise stop behind
 * `bottom-glass` where `OccludesThePageBeneath` absorbs clicks.
 */
internal fun SemanticsNodeInteraction.scrollClearOfChrome(rule: ComposeTestRule): SemanticsNodeInteraction {
    performScrollTo()
    return clearOfChrome(rule)
}

/** Ensures an already-composed node (e.g. after `LazyColumn.performScrollToNode`) sits clear of both glass strips. */
internal fun SemanticsNodeInteraction.clearOfChrome(rule: ComposeTestRule): SemanticsNodeInteraction {
    rule.waitForIdle()
    val node = fetchSemanticsNode()
    val header = rule.onAllNodes(hasTestTag("screen-header")).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
    val bottomGlass = rule.onAllNodes(hasTestTag("bottom-glass")).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
    val delta = when {
        header != null && node.boundsInRoot.top < header.bottom -> node.boundsInRoot.top - header.bottom - 16f
        bottomGlass != null && node.boundsInRoot.bottom > bottomGlass.top -> node.boundsInRoot.bottom - bottomGlass.top + 16f
        else -> 0f
    }
    if (delta != 0f) {
        var scrollable = node.parent
        while (scrollable != null && scrollable.config.getOrNull(SemanticsActions.ScrollBy) == null) {
            scrollable = scrollable.parent
        }
        val scrollBy = scrollable?.config?.getOrNull(SemanticsActions.ScrollBy)?.action
        if (scrollBy != null) {
            rule.runOnIdle { scrollBy(0f, delta) }
            rule.waitForIdle()
        }
    }
    return this
}
