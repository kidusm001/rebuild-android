package com.rebuild.ui

import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.junit4.ComposeTestRule

/**
 * Keyboard show/hide budget for device tests. A cold Gboard on CI's software-rendered API 33 emulator can take well
 * over 5 s to settle, especially in landscape, while the same suite passes in seconds on a local AVD.
 */
internal const val IME_SETTLE_TIMEOUT_MS = 20_000L

/** Waits until the keyboard has finished sliding in, reporting the inset values if it never settles. */
internal fun ComposeTestRule.awaitImeSettled(imeBottom: () -> Int, imeTarget: () -> Int) =
    awaitIme({ "Keyboard never settled: ime=${imeBottom()} target=${imeTarget()}" }) {
        imeBottom() > 0 && imeBottom() == imeTarget()
    }

/** Waits until the keyboard starts to show. */
internal fun ComposeTestRule.awaitImeShown(imeBottom: () -> Int) =
    awaitIme({ "Keyboard never showed: ime=${imeBottom()}" }) { imeBottom() > 0 }

/** Waits until the keyboard has fully hidden. */
internal fun ComposeTestRule.awaitImeHidden(imeBottom: () -> Int) =
    awaitIme({ "Keyboard never hid: ime=${imeBottom()}" }) { imeBottom() == 0 }

private fun ComposeTestRule.awaitIme(message: () -> String, condition: () -> Boolean) {
    try {
        waitUntil(IME_SETTLE_TIMEOUT_MS, condition)
    } catch (e: ComposeTimeoutException) {
        throw AssertionError(message(), e)
    }
}
