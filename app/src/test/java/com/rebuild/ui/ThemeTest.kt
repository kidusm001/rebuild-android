package com.rebuild.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.rebuild.ui.theme.Dark
import com.rebuild.ui.theme.Light
import com.rebuild.ui.theme.SignalAmber
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {
    @Test
    fun allExplicitDarkRolesMatchTheInkAndEmberAnchor() {
        val actual = with(Dark) {
            listOf(primary, onPrimary, primaryContainer, onPrimaryContainer,
                secondary, onSecondary, secondaryContainer, onSecondaryContainer,
                tertiary, onTertiary, tertiaryContainer, onTertiaryContainer,
                error, onError, errorContainer, onErrorContainer,
                background, onBackground, surface, onSurface, surfaceVariant, onSurfaceVariant,
                surfaceContainerLowest, surfaceContainerLow, surfaceContainer, surfaceContainerHigh,
                surfaceContainerHighest, outline, outlineVariant)
        }
        val expected = listOf("FFB94A", "2A1800", "EBA42A", "231500",
            "D4C5AC", "392F1E", "4A3410", "FFDFA3", "9FD6A6", "0F3A1C", "1F4027", "C8EBCB",
            "FFB4A9", "680003", "5C1D18", "FFDAD5", "0F0E0D", "EDE6DD", "0F0E0D", "EDE6DD",
            "34302C", "CFC5B7", "1D1B19", "171514", "221F1D", "2A2724", "34302C", "958B7E", "3C3833")
        assertEquals(expected.map { (0xFF000000L or it.toLong(16)).toInt() }, actual.map { it.toArgb() })
    }

    @Test
    fun onlyDarkFillsSoftenWhileAmberTextAndChartsKeepFullSignalAmber() {
        assertEquals(0xFFFFB224.toInt(), SignalAmber.toArgb())
        // Fills: softened on dark, full signal amber on light.
        assertEquals(0xFFEBA42A.toInt(), Dark.primaryContainer.toArgb())
        assertEquals(SignalAmber, Light.primaryContainer)
        // Amber as text, lines and chart marks: full signal amber on dark, amber-ink on light.
        assertEquals(SignalAmber, accentTextFor(Dark))
        assertEquals(0xFF6B4E0E.toInt(), accentTextFor(Light).toArgb())
        with(Dark) {
            listOf(surface, surfaceContainerLowest, surfaceContainerLow, surfaceContainer,
                surfaceContainerHigh, surfaceContainerHighest).forEach { contrast(accentTextFor(Dark), it, 4.5) }
        }
    }

    @Test
    fun lightActiveTextFocusSelectionAndErrorPairsMeetContrastThresholds() {
        with(Light) {
            listOf(surface, surfaceContainerLowest, surfaceContainerLow, surfaceContainer,
                surfaceContainerHigh, surfaceContainerHighest).forEach { base ->
                listOf(onSurface, onSurfaceVariant, primary, secondary, error).forEach {
                    contrast(it, base, 4.5)
                }
                contrast(outline, base, 3.0)
                contrast(secondary, base, 3.0)
            }
            listOf(onPrimary to primary, onPrimaryContainer to primaryContainer,
                onSecondaryContainer to secondaryContainer, onTertiaryContainer to tertiaryContainer,
                onErrorContainer to errorContainer, onError to error).forEach { (text, base) ->
                contrast(text, base, 4.5)
            }
        }
    }

    @Test
    fun darkActiveTextAndContainerPairsMeetContrastThresholds() {
        with(Dark) {
            listOf(surface, surfaceContainerLowest, surfaceContainerLow, surfaceContainer,
                surfaceContainerHigh, surfaceContainerHighest).forEach { base ->
                listOf(onSurface, onSurfaceVariant, primary, error).forEach { contrast(it, base, 4.5) }
                contrast(outline, base, 3.0)
            }
            listOf(onPrimary to primary, onPrimaryContainer to primaryContainer,
                onSecondaryContainer to secondaryContainer, onTertiaryContainer to tertiaryContainer,
                onErrorContainer to errorContainer, onError to error).forEach { (text, base) ->
                contrast(text, base, 4.5)
            }
        }
    }

    @Test
    fun quietSecondaryActionsRemainReadableInBothThemes() {
        listOf(Light, Dark).forEach {
            contrast(it.onSurfaceVariant, it.surface, 4.5)
            contrast(it.onSurfaceVariant, it.secondaryContainer, 4.5)
        }
    }

    @Test
    fun widgetSurfaceAndAccentPairsMeetContrastThresholds() {
        // Light widget: a white card (surfaceContainerLowest) with surfaceContainer number badges.
        with(Light) {
            contrast(onSurface, surfaceContainerLowest, 4.5)
            contrast(onSurfaceVariant, surfaceContainerLowest, 4.5)
            contrast(accentTextFor(Light), surfaceContainerLowest, 4.5)
            contrast(onSurface, surfaceContainer, 4.5)
            contrast(onSurfaceVariant, surfaceContainerLowest, 3.0) // done badge outline
            contrast(onPrimaryContainer, primaryContainer, 4.5)
            contrast(onPrimaryContainer, SignalAmber, 4.5)
        }
        // Dark widget: a raised card (surfaceContainerLowest) with surfaceContainerHighest number badges.
        with(Dark) {
            contrast(onSurface, surfaceContainerLowest, 4.5)
            contrast(onSurfaceVariant, surfaceContainerLowest, 4.5)
            contrast(accentTextFor(Dark), surfaceContainerLowest, 4.5)
            contrast(onSurface, surfaceContainerHighest, 4.5)
            contrast(onSurfaceVariant, surfaceContainerLowest, 3.0)
            contrast(onPrimaryContainer, primaryContainer, 4.5)
            contrast(onPrimaryContainer, SignalAmber, 4.5)
        }
    }

    @Test
    fun floatingInstrumentCardPairsMeetContrastThresholds() {
        listOf(Light, Dark).forEach { scheme ->
            // Neutral floating instrument cards (SkippedRestBar, StopwatchBar).
            val neutralCard = floatingCardFillFor(scheme)
            val neutralPill = floatingCardPillFillFor(scheme).compositeOver(neutralCard)
            contrast(scheme.onSurface, neutralCard, 4.5)
            contrast(scheme.onSurfaceVariant, neutralCard, 4.5)
            contrast(accentTextFor(scheme), neutralCard, 4.5)
            contrast(scheme.onSurface, neutralPill, 4.5)

            // Active warm-ember RestBar & RestPip instrument deck.
            val restCard = restCardFillFor(scheme)
            val restMuted = restCardMutedInkFor(scheme).compositeOver(restCard)
            val restAddFill = restAddPillFillFor(scheme).compositeOver(restCard)
            val restSkipFill = restSkipPillFillFor(scheme).compositeOver(restCard)
            contrast(restCardInkFor(scheme), restCard, 4.5)
            contrast(restMuted, restCard, 4.5)
            contrast(accentTextFor(scheme), restCard, 4.5)
            contrast(restAddPillContentFor(scheme), restAddFill, 4.5)
            contrast(restSkipPillContentFor(scheme), restSkipFill, 4.5)
            // 4 dp progress rail graphical contrast (>= 3.0:1 against the card face).
            contrast(restRailFillFor(scheme), restCard, 3.0)

            // RestEndTakeover "Rest over" / "Pause over" normal-size label over primaryContainer.
            val takeoverLabel = scheme.onPrimaryContainer.copy(alpha = TAKEOVER_LABEL_ALPHA)
                .compositeOver(scheme.primaryContainer)
            contrast(takeoverLabel, scheme.primaryContainer, 4.5)
        }
    }

    private fun contrast(text: Color, base: Color, minimum: Double) {
        val a = text.luminance().toDouble()
        val b = base.luminance().toDouble()
        val ratio = (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
        assertTrue("Contrast $ratio below $minimum for ${text.toArgb()} / ${base.toArgb()}", ratio >= minimum)
    }
}
