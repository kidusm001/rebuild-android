package com.rebuild.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag as semanticsTestTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rebuild.R
import com.rebuild.domain.Action
import com.rebuild.domain.RestTimer
import com.rebuild.domain.restLengthSeconds
import com.rebuild.ui.theme.Motion
import com.rebuild.ui.theme.Numerals
import kotlinx.coroutines.delay

/**
 * Shared floating-card container for the bottom shared bars (rest, skipped rest, alarm, stopwatch): centered at
 * [MAX_CONTENT_WIDTH] on wide/landscape windows and aligned to [floatingChromeInset] on phones so every bar shares
 * one `20 dp` card silhouette and grid across the workout and every tab screen.
 */
@Composable
internal fun FloatingBarSlot(
    aboveNavBar: Boolean = false,
    content: @Composable () -> Unit
) {
    // RebuildNavBar already carries NAV_BAR_TOP_GAP (6 dp), so 2 dp here yields an exact 8 dp visual stack gap.
    val bottomGap = if (aboveNavBar) 2.dp else 10.dp
    BoxWithConstraints(
        Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        val sideInset = floatingChromeInset(maxWidth)
        Box(
            Modifier
                .widthIn(max = MAX_CONTENT_WIDTH)
                .fillMaxWidth()
                .padding(start = sideInset, end = sideInset, bottom = bottomGap)
        ) { content() }
    }
}

/**
 * Displays the single persisted rest countdown as a warm Ink + Ember instrument deck (`secondaryContainer`: sunlit
 * amber-cream in light, warm ember-bronze in dark) with zero drop shadow, large condensed numerals, a 4 dp inset
 * pill-capped ember progress rail clear of the 20 dp corners, and two unmistakable tactile pill buttons (lifted tonal
 * `+30 s` keycap + deep ink `Skip` keycap) so `Log set` / `Resume workout` stay the sole signal-amber CTAs.
 */
@Composable
internal fun RestBar(
    env: AppEnv,
    timer: RestTimer,
    aboveNavBar: Boolean = false,
    onCardBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {}
) {
    var now by remember { mutableLongStateOf(env.clock()) }
    LaunchedEffect(timer.id, timer.deadline) {
        while (true) {
            now = env.clock()
            val remainder = (timer.deadline - now) % 1000
            delay(if (remainder in 1..999) remainder else 1000)
        }
    }
    val remainingMs = (timer.deadline - now).coerceAtLeast(0)
    val remaining = ((remainingMs + 999) / 1000).toInt()
    val we = env.state.workouts.find { it.id == timer.workoutId }?.exercises?.find { it.id == timer.exerciseId }
    // A short pause inside a rest-pause set isn't the rest between sets, so it has no rest progress.
    val pause = timer.shortPause
    // A round's rest in a superset or circuit runs for the round's time, not the exercise's own.
    val total = env.state.workouts.find { it.id == timer.workoutId }?.restLengthSeconds(timer)?.takeIf { it > 0 && !pause }
    var editing by rememberSaveable(timer.id) { mutableStateOf(false) }
    var barHeight by remember { mutableIntStateOf(0) }
    val window = barWindow()
    val undoWindow = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        ActionRunner.UNDO_SKIP_MS, containsIcons = false, containsText = true, containsControls = true
    ) ?: ActionRunner.UNDO_SKIP_MS
    var options by rememberSaveable(timer.id) { mutableStateOf(false) }
    val largeText = LocalDensity.current.fontScale > 1.3f
    val compact = compactLandscapeInput() || shortLandscapeWindow() || largeText

    fun adjust(deltaMs: Long) {
        env.runner.run(restChange(timer, timer.deadline + deltaMs, env.clock()))
    }

    val cardFill = restCardFill()
    val cardInk = restCardInk()
    val mutedInk = restCardMutedInk()
    val addFill = restAddPillFill()
    val addInk = restAddPillContent()
    val skipFill = restSkipPillFill()
    val skipInk = restSkipPillContent()
    val railFill = restRailFill()
    val trackColor = restRailTrack()
    val progress = if (total != null && remaining > 0) (remainingMs / (total * 1000f)).coerceIn(0f, 1f) else 0f
    // Each second the rail steps in place; a jump from +30 s, −30 s or a new time moves smoothly within the bar.
    val line = remember(timer.id) { Animatable(progress) }
    var lineDeadline by remember(timer.id) { mutableLongStateOf(timer.deadline) }
    LaunchedEffect(progress) {
        if (timer.deadline != lineDeadline) {
            lineDeadline = timer.deadline
            line.animateTo(progress, Motion.moveWithinSpec())
        } else {
            line.snapTo(progress)
        }
    }
    val limitation = when {
        !env.status.notificationsAllowed -> "alerts off"
        !env.status.exactAlarmsAllowed -> "alerts may be late"
        env.status.batteryRestricted -> "battery limits alerts"
        else -> null
    }
    val showRestTip = !compact && remaining > 0 && shouldShowRestBarTip(env.state, env.tips, pause)
    // Remember when this rest showed the tip so it retires once this first rest ends or is skipped, instead of
    // repeating on every subsequent rest of the first workout.
    var tipSeenOnTimer by rememberSaveable(timer.id) { mutableStateOf(false) }
    if (showRestTip && !tipSeenOnTimer) tipSeenOnTimer = true
    LaunchedEffect(timer.id, remaining) {
        if (tipSeenOnTimer && remaining == 0) env.platform.dismissTip(Tip.REST_BAR)
    }
    val latestEnv by rememberUpdatedState(env)
    DisposableEffect(timer.id) {
        onDispose {
            if (tipSeenOnTimer && latestEnv.state.restTimer?.id != timer.id) {
                latestEnv.platform.dismissTip(Tip.REST_BAR)
            }
        }
    }
    val rowStart = when {
        compact && largeText -> 12.dp
        compact -> 16.dp
        else -> 20.dp
    }
    val hasProgressRail = total != null
    FloatingBarSlot(aboveNavBar = aboveNavBar) {
        Surface(
            color = cardFill,
            contentColor = cardInk,
            shape = MaterialTheme.shapes.medium,
            shadowElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { barHeight = it.height }
                .onGloballyPositioned { onCardBounds(it.boundsInRoot()) }
                .testTag("rest-bar")
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = rowStart,
                            end = if (compact && largeText) 2.dp else 4.dp,
                            top = if (compact) 6.dp else 10.dp,
                            bottom = when {
                                hasProgressRail && compact -> 5.dp
                                hasProgressRail -> 9.dp
                                compact -> 6.dp
                                else -> 10.dp
                            }
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compact && largeText) 4.dp else 6.dp)
                ) {
                    // The countdown is the undisputed hero of the card, readable across the gym floor.
                    Column(
                        Modifier
                            .weight(1f)
                            .testTag("rest-status")
                            .semantics(mergeDescendants = true) { if (remaining == 0) liveRegion = LiveRegionMode.Polite }
                    ) {
                        val word = if (pause) "Pause" else "Rest"
                        val note = limitation?.let { " · $it" } ?: ""
                        val time = if (remaining > 0) formatRest(remaining) else "Done"
                        if (compact) {
                            if (largeText) {
                                FitText(
                                    text = "$word $time",
                                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = Numerals),
                                    color = cardInk,
                                    minScale = 0.35f,
                                    modifier = Modifier.fillMaxWidth().semantics {
                                        contentDescription = "$word $time" + (limitation?.let { ", $it" } ?: "")
                                    }
                                )
                                if (limitation != null) {
                                    Text(
                                        limitation,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal),
                                        color = mutedInk,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.clearAndSetSemantics { semanticsTestTag = "rest-limitation" }
                                    )
                                }
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "$word $time",
                                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = Numerals),
                                        color = cardInk,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.semantics {
                                            contentDescription = "$word $time" + (limitation?.let { ", $it" } ?: "")
                                        }
                                    )
                                    if (note.isNotEmpty()) Text(
                                        note, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Normal),
                                        color = mutedInk,
                                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false).clearAndSetSemantics {}
                                    )
                                }
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    word,
                                    style = instrumentEyebrowStyle(),
                                    color = accentText(),
                                    maxLines = 1,
                                    softWrap = false
                                )
                                if (note.isNotEmpty()) Text(
                                    note,
                                    style = instrumentEyebrowStyle(),
                                    color = mutedInk,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                            FitText(
                                text = time,
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontSize = 40.sp,
                                    lineHeight = 40.sp,
                                    letterSpacing = (-0.8).sp
                                ),
                                color = cardInk,
                                minScale = 0.6f,
                                modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                            )
                        }
                    }
                    // Tactile raised pill button for +30 s (+10 s during a short pause): unmistakable physical keycap beside Skip.
                    val stepSeconds = if (pause) 10 else 30
                    if (remaining > 0) {
                        FilledTonalButton(
                            onClick = { adjust(stepSeconds * 1000L) },
                            enabled = !env.runner.looksBusy(),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = addFill,
                                contentColor = addInk
                            ),
                            contentPadding = PaddingValues(horizontal = if (compact && largeText) 8.dp else if (compact) 11.dp else 13.dp),
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .heightIn(min = 48.dp)
                                .semantics { contentDescription = "Add $stepSeconds seconds" }
                        ) {
                            Text(
                                if (compact) "+$stepSeconds" else "+$stepSeconds s",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    // High-contrast ink/bone tactile pill for Skip: unmistakable button, never competing with Log set.
                    FilledTonalButton(
                        onClick = {
                            val heldHeight = barHeight
                            if (tipSeenOnTimer) env.platform.dismissTip(Tip.REST_BAR)
                            val skipped = timer.takeIf { it.deadline - env.clock() > UNDO_MIN_LEFT_MS }
                            env.runner.run(Action.SkipRest, onSaved = {
                                if (skipped != null) env.runner.offerUndoSkip(skipped, undoWindow, heldHeight, window)
                            })
                        },
                        enabled = !env.runner.looksBusy(),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = skipFill,
                            contentColor = skipInk
                        ),
                        contentPadding = PaddingValues(horizontal = if (compact && largeText) 10.dp else if (compact) 12.dp else 15.dp),
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .heightIn(min = 48.dp)
                            .semantics {
                                val noun = if (pause) "pause" else "rest"
                                contentDescription = if (remaining > 0) "Skip $noun" else "Dismiss $noun"
                            }
                    ) { Text(if (remaining > 0) "Skip" else "Dismiss", maxLines = 1, softWrap = false) }
                    IconButton(onClick = { options = true }, modifier = Modifier.size(48.dp)) {
                        RebuildIcon(
                            R.drawable.ic_ellipsis_vertical,
                            contentDescription = if (pause) "Pause options" else "Rest options",
                            tint = mutedInk
                        )
                    }
                }
                if (hasProgressRail) {
                    // Chunky 4 dp inset pill-capped progress rail clear of the 20 dp corners (matching SessionTrack).
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(
                                start = rowStart,
                                end = if (compact && largeText) 12.dp else if (compact) 16.dp else 20.dp,
                                bottom = if (showRestTip) 8.dp else if (compact) 7.dp else 10.dp
                            )
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(trackColor)
                            .drawBehind {
                                if (remaining > 0 && line.value > 0f) {
                                    val r = size.height / 2f
                                    drawRoundRect(
                                        railFill,
                                        size = Size(size.width * line.value.coerceIn(0f, 1f), size.height),
                                        cornerRadius = CornerRadius(r, r)
                                    )
                                }
                            }
                    )
                }
                RestBarTip(
                    visible = showRestTip,
                    onDismiss = { env.platform.dismissTip(Tip.REST_BAR) }
                )
            }
        }
    }

    if (options) RestOptionsDialog(
        env = env,
        pause = pause,
        remaining = remaining,
        progress = if (hasProgressRail && remaining > 0) line.value.coerceIn(0f, 1f) else null,
        exerciseName = we?.exercise?.name,
        onAdjust = ::adjust,
        onSetTime = { options = false; editing = true },
        onDismiss = { options = false }
    )

    if (editing) {
        // The platform's minute and second wheels; 0:00 ends the rest.
        DurationPickerDialog(
            title = if (pause) "Pause time remaining" else "Rest time remaining",
            initialSeconds = remaining,
            maxSeconds = REST_SECONDS_RANGE.last,
            allowBlank = false,
            onDismiss = { editing = false },
            onPick = { picked ->
                val now = env.clock()
                env.runner.run(restChange(timer, now + (picked ?: 0) * 1000L, now)) { editing = false }
            }
        )
    }
}

/**
 * Revamped Rest / Pause options modal: live warm-ember countdown hero card (matching [RestBar]), twin tactile
 * `−30 s` / `+30 s` step pills, a grouped `Set time` row, and a clean Alerts status section.
 */
@Composable
private fun RestOptionsDialog(
    env: AppEnv,
    pause: Boolean,
    remaining: Int,
    progress: Float?,
    exerciseName: String?,
    onAdjust: (Long) -> Unit,
    onSetTime: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val cardFill = floatingCardFill()
    val largeText = LocalDensity.current.fontScale > 1.3f
    val hasIssues = !env.status.notificationsAllowed || !env.status.exactAlarmsAllowed || env.status.batteryRestricted
    val busy = env.runner.looksBusy()
    AdaptiveDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (pause) "Pause options" else "Rest options") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Live ember instrument readout card echoing the active rest bar.
                val emberFill = restCardFill()
                val emberInk = restCardInk()
                val emberMuted = restCardMutedInk()
                val railFill = restRailFill()
                val trackColor = restRailTrack()
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .background(emberFill)
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                        .semantics(mergeDescendants = true) {},
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            when {
                                exerciseName != null && pause -> "Short pause · $exerciseName"
                                exerciseName != null -> "After $exerciseName"
                                remaining > 0 -> if (pause) "Pause remaining" else "Rest remaining"
                                else -> if (pause) "Pause over" else "Rest is complete."
                            },
                            style = instrumentEyebrowStyle(),
                            color = emberMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        FitText(
                            text = if (remaining > 0) formatRest(remaining) else "Done",
                            style = MaterialTheme.typography.displayMedium.copy(
                                fontSize = 46.sp,
                                lineHeight = 46.sp,
                                letterSpacing = (-1.0).sp
                            ),
                            color = emberInk,
                            minScale = 0.45f,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (progress != null) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(trackColor)
                                .drawBehind {
                                    if (progress > 0f) {
                                        val r = size.height / 2f
                                        drawRoundRect(
                                            railFill,
                                            size = Size(size.width * progress, size.height),
                                            cornerRadius = CornerRadius(r, r)
                                        )
                                    }
                                }
                        )
                    }
                }

                if (remaining > 0) {
                    // Twin tactile −30 s / +30 s step pills; stack full-width at large text so labels never squeeze.
                    @Composable
                    fun StepButton(label: String, description: String, tag: String, deltaMs: Long, modifier: Modifier) {
                        FilledTonalButton(
                            onClick = { onAdjust(deltaMs) },
                            enabled = !busy,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = cardFill,
                                contentColor = colors.onSurface
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = modifier.heightIn(min = 48.dp).testTag(tag)
                                .semantics { contentDescription = description }
                        ) {
                            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                        }
                    }
                    val stepSeconds = if (pause) 10 else 30
                    val stepMs = stepSeconds * 1000L
                    if (largeText) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            StepButton("−$stepSeconds s", "Subtract $stepSeconds seconds", "rest-options-minus-30", -stepMs, Modifier.fillMaxWidth())
                            StepButton("+$stepSeconds s", "Add $stepSeconds seconds", "rest-options-plus-30", stepMs, Modifier.fillMaxWidth())
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StepButton("−$stepSeconds s", "Subtract $stepSeconds seconds", "rest-options-minus-30", -stepMs, Modifier.weight(1f))
                            StepButton("+$stepSeconds s", "Add $stepSeconds seconds", "rest-options-plus-30", stepMs, Modifier.weight(1f))
                        }
                    }

                    // Grouped tonal action row for picking an exact time on the minute/second wheels.
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .background(cardFill)
                            .clickable(role = Role.Button, onClick = onSetTime)
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .semantics(mergeDescendants = true) {},
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(floatingCardPillFill()),
                            contentAlignment = Alignment.Center
                        ) {
                            RebuildIcon(
                                R.drawable.ic_rest,
                                contentDescription = null,
                                tint = colors.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Set time", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                            Text(
                                "Pick exact minutes and seconds",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        RebuildIcon(
                            R.drawable.ic_chevron_right,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Clean Alerts section: reassuring status pill when healthy, actionable cards when restricted.
                Text(
                    "Alerts",
                    style = instrumentEyebrowStyle(),
                    color = accentText(),
                    modifier = Modifier.padding(top = 4.dp)
                )
                if (!hasIssues) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .background(cardFill)
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .semantics(mergeDescendants = true) {},
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(colors.tertiaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            RebuildIcon(
                                R.drawable.ic_check,
                                contentDescription = null,
                                tint = colors.onTertiaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            "Rest alerts on time",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface
                        )
                    }
                } else {
                    PlatformLimitations(
                        env.status,
                        env.platform,
                        showAllClear = false,
                        cardColor = cardFill,
                        buttonColor = floatingCardPillFill()
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

/** What the rest bar's height depends on: the window's size and orientation and the text scale. */
@Composable
internal fun barWindow(): String = LocalConfiguration.current.let {
    "${it.orientation}:${it.screenWidthDp}x${it.screenHeightDp}@${it.fontScale}"
}

/** Below this much time left, a skip just ends the rest: Undo would bring back a rest that's already over. */
private const val UNDO_MIN_LEFT_MS = 5_000L

/**
 * The rest bar a moment after Skip: the same `20 dp` instrument card, exact same height and `start = 20 dp` baseline
 * (so nothing shifts), showing a calm "Skipped" title where the countdown was, a tonal Undo pill in Skip's thumb slot,
 * and a quiet trailing dismiss icon in Options' slot.
 */
@Composable
internal fun SkippedRestBar(
    env: AppEnv,
    timer: RestTimer,
    minHeight: Dp = 0.dp,
    aboveNavBar: Boolean = false,
    floatingOverPage: Boolean = aboveNavBar
) {
    val colors = MaterialTheme.colorScheme
    val cardFill = floatingCardFill()
    val pillFill = floatingCardPillFill()
    val largeText = LocalDensity.current.fontScale > 1.3f
    val compact = compactLandscapeInput() || shortLandscapeWindow() || largeText
    val word = if (timer.shortPause) "Pause" else "Rest"
    FloatingBarSlot(aboveNavBar = aboveNavBar) {
        Surface(
            color = cardFill,
            contentColor = colors.onSurface,
            shape = MaterialTheme.shapes.medium,
            shadowElevation = floatingCardElevation(floatingOverPage),
            // At least as tall as the bar it replaced (which may have carried a tip), so nothing above it moves.
            modifier = Modifier.fillMaxWidth().heightIn(min = minHeight).testTag("rest-skipped")
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight)
                    .padding(
                        start = when {
                            compact && largeText -> 12.dp
                            compact -> 16.dp
                            else -> 20.dp
                        },
                        end = if (compact && largeText) 2.dp else 4.dp,
                        top = if (compact) 6.dp else 12.dp,
                        bottom = if (compact) 6.dp else 12.dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                    if (compact) {
                        FitText(
                            "$word skipped",
                            style = MaterialTheme.typography.titleLarge,
                            minScale = 0.35f,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            word,
                            style = instrumentEyebrowStyle(),
                            color = accentText(),
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            "Skipped",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
                FilledTonalButton(
                    onClick = {
                        env.runner.run(Action.RestoreRest(timer, env.clock()), onSaved = { env.runner.endUndoSkip() })
                    },
                    enabled = !env.runner.looksBusy(),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = pillFill,
                        contentColor = colors.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = if (compact && largeText) 10.dp else if (compact) 12.dp else 16.dp),
                    modifier = Modifier.heightIn(min = 48.dp).semantics {
                        contentDescription = if (timer.shortPause) "Undo skip, bring the pause back"
                            else "Undo skip, bring the rest back"
                    }
                ) { Text("Undo", maxLines = 1, softWrap = false) }
                // Quiet dismiss action in Options' slot: keeps Undo under Skip's thumb without leaving a dead void.
                IconButton(
                    onClick = { env.runner.endUndoSkip() },
                    modifier = Modifier.size(48.dp)
                ) {
                    RebuildIcon(
                        R.drawable.ic_x,
                        contentDescription = "Dismiss",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * A new deadline that is already due skips the rest; otherwise it stays at least a second out,
 * so the platform never has to schedule an alert in the past.
 */
internal fun restChange(timer: RestTimer, deadline: Long, now: Long): Action =
    if (deadline <= now) Action.SkipRest else Action.AdjustRest(timer.id, maxOf(deadline, now + 1_000))

/**
 * The rest countdown alone, for the small picture-in-picture window shown while Rebuild is in the background.
 * Like [RestBar] it only derives the remaining time from the saved deadline.
 */
@Composable
internal fun RestPip(timer: RestTimer?, clock: () -> Long, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(clock()) }
    LaunchedEffect(timer?.id, timer?.deadline) {
        while (timer != null) {
            now = clock()
            val remainder = (timer.deadline - now) % 1000
            delay(if (remainder in 1..999) remainder else 1000)
        }
    }
    val remaining = timer?.let { (((it.deadline - now).coerceAtLeast(0) + 999) / 1000).toInt() } ?: 0
    // The warm ember rest card's own tone, accent label, and numerals, so PiP reads as the exact same countdown.
    Surface(
        color = restCardFill(),
        contentColor = restCardInk(),
        modifier = modifier.fillMaxSize().testTag("rest-pip")
    ) {
        BoxWithConstraints(
            Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            val tight = maxHeight < 100.dp || LocalDensity.current.fontScale > 1.3f
            val timeStyle = if (tight) MaterialTheme.typography.displaySmall else MaterialTheme.typography.displayMedium
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.semantics(mergeDescendants = true) {
                    if (remaining == 0) liveRegion = LiveRegionMode.Polite
                }
            ) {
                Text(
                    if (timer?.shortPause == true) "Pause" else "Rest",
                    style = instrumentEyebrowStyle(),
                    color = accentText(),
                    maxLines = 1,
                    softWrap = false
                )
                FitText(
                    if (remaining > 0) formatRest(remaining) else "Done",
                    style = timeStyle,
                    minScale = 0.35f
                )
            }
        }
    }
}
