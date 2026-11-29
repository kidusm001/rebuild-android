package com.rebuild.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rebuild.ui.theme.FocusHighlight
import com.rebuild.ui.theme.Motion
import com.rebuild.ui.theme.animationsOff
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

private val NAV_CAPSULE_MIN_HEIGHT = 58.dp
private val NAV_CAPSULE_INSET = 4.dp
private val NAV_ICON_SIZE = 24.dp
private val NAV_RAIL_WIDTH = 74.dp
private val NAV_RAIL_ITEM_HEIGHT = 56.dp
private val NAV_RAIL_ITEM_GAP = 4.dp
private const val NAV_HOLD_HAPTIC_MS = 120L
private val NAV_SCRUB_CANCEL_DISTANCE = 88.dp
private const val NAV_PILL_REST_WIDTH_FRACTION = 0.80f
private const val NAV_PILL_DRAG_WIDTH_FRACTION = 1.12f
private val NAV_PILL_REST_VERTICAL_INSET = 3.dp
private val NAV_PILL_DRAG_VERTICAL_BLOOM = 7.dp
private const val NAV_PILL_TAP_FLIGHT_BASE_EXPAND = 0.56f
private const val NAV_PILL_TAP_FLIGHT_EXTRA_PER_SLOT = 0.11f
private const val NAV_SCRUB_MAX_STRETCH = 0.12f
private const val NAV_STRETCH_HALF_SPEED = 12f
private const val NAV_PILL_SQUASH_FACTOR = 0.88f
private const val NAV_LENS_FALLOFF_SLOTS = 0.85f
private const val NAV_RUBBER_FACTOR = 0.14f
private const val NAV_RUBBER_LIMIT = 0.10f
/** How fast (1/s) the held pill eases toward the finger when it has ground to make up; ~90% within 100 ms. */
private const val NAV_SCRUB_CATCH_UP_RATE = 22f
/** Within this many slots of the finger the held pill locks to it. */
private const val NAV_SCRUB_LOCK_DISTANCE = 0.02f
/** How fast (1/s) the stretch follows the pill's speed, so it eases off when the finger rests. */
private const val NAV_SCRUB_VELOCITY_RATE = 30f
private val TAB_LABELS = Tab.entries.map { it.label }

internal data class NavPillRect(val left: Float, val top: Float, val width: Float, val height: Float)

/**
 * Computes the floating highlight pill bounds inside the inner nav row: compact at rest (`expand = 0`), swelling
 * larger while touched, dragged, or flying between tabs (`expand > 0`), stretching horizontally while proportionally
 * thinning vertically at high velocity (volume-conserving droplet squash-and-stretch), and shrinking back down as it
 * settles onto the newly highlighted tab.
 */
internal fun computeNavPillRect(
    rowWidth: Float,
    rowHeight: Float,
    count: Int,
    visualSlot: Float,
    expand: Float,
    stretch: Float,
    restVerticalInsetPx: Float,
    dragVerticalBloomPx: Float,
    capsuleInsetPx: Float
): NavPillRect {
    val slotWidth = rowWidth / count
    val maxWidth = rowWidth + capsuleInsetPx * 2f
    val restW = slotWidth * NAV_PILL_REST_WIDTH_FRACTION
    val dragW = (slotWidth * NAV_PILL_DRAG_WIDTH_FRACTION).coerceAtMost(maxWidth)
    val baseW = (restW + (dragW - restW) * expand).coerceIn(restW * 0.9f, maxWidth)

    val restH = (rowHeight - restVerticalInsetPx * 2f).coerceAtLeast(rowHeight * 0.82f)
    val dragH = rowHeight + dragVerticalBloomPx * 2f
    val baseH = (restH + (dragH - restH) * expand).coerceAtLeast(restH * 0.9f)

    val safeStretch = stretch.coerceIn(0f, NAV_SCRUB_MAX_STRETCH)
    val pillW = (baseW * (1f + safeStretch)).coerceAtMost(maxWidth)
    val actualStretch = if (baseW > 0f) ((pillW / baseW) - 1f).coerceAtLeast(0f) else 0f
    val pillH = (baseH / (1f + actualStretch * NAV_PILL_SQUASH_FACTOR)).coerceAtLeast(restH * 0.88f)

    val outerBloom = (dragVerticalBloomPx - capsuleInsetPx).coerceAtLeast(0f)
    val edgeOverhang = (capsuleInsetPx + outerBloom) * expand.coerceIn(0f, 1.15f)
    val cx = (visualSlot + 0.5f) * slotWidth
    val left = (cx - pillW / 2f).coerceIn(-edgeOverhang, rowWidth - pillW + edgeOverhang)
    val top = (rowHeight - pillH) / 2f
    return NavPillRect(left = left, top = top, width = pillW, height = pillH)
}

/**
 * Bell-shaped mid-flight swell for direct tab taps: starts at 0 on launch, peaks smoothly near the midpoint (scaling
 * higher for wider cross-bar hops), and eases back to 0 as the pill settles onto the target tab.
 */
internal fun computeTapFlightExpand(
    startSlot: Float,
    targetSlot: Float,
    currentSlot: Float
): Float {
    val span = targetSlot - startSlot
    val dist = abs(span)
    if (dist < 0.05f) return 0f
    val progress = ((currentSlot - startSlot) / span).coerceIn(0f, 1f)
    val baseScale = dist.coerceIn(0f, 1f)
    val peak = (NAV_PILL_TAP_FLIGHT_BASE_EXPAND * baseScale +
        (dist - 1f).coerceIn(0f, 2f) * NAV_PILL_TAP_FLIGHT_EXTRA_PER_SLOT)
        .coerceIn(0f, 0.85f)
    return (sin(PI * progress).toFloat() * peak).coerceAtLeast(0f)
}

/**
 * Tap-flight swell that stays continuous when a flight is interrupted: the swell carried over from the previous
 * flight ([carry]) eases out linearly across the new flight while the new bell rises, so the pill never drops a frame.
 */
internal fun carriedTapFlightExpand(
    startSlot: Float,
    targetSlot: Float,
    currentSlot: Float,
    carry: Float
): Float {
    val bell = computeTapFlightExpand(startSlot, targetSlot, currentSlot)
    if (carry <= 0f) return bell
    val span = targetSlot - startSlot
    val progress = if (abs(span) < 0.05f) 1f else ((currentSlot - startSlot) / span).coerceIn(0f, 1f)
    return maxOf(bell, carry.coerceIn(0f, 1f) * (1f - progress))
}

/** Maps live pill velocity (in slots/sec) to a smooth, asymptotically bounded horizontal stretch fraction. */
internal fun computeVelocityStretch(velocitySlotsPerSec: Float): Float {
    val speed = abs(velocitySlotsPerSec)
    if (speed <= 0.01f) return 0f
    return (NAV_SCRUB_MAX_STRETCH * (speed / (speed + NAV_STRETCH_HALF_SPEED)))
        .coerceIn(0f, NAV_SCRUB_MAX_STRETCH)
}

/**
 * Subtle optical magnification (`1.0×` → `1.06×`) of a tab's icon and label as the expanded pill glides over it,
 * settling cleanly back to `1.0×` at rest (`expand = 0`) or away from the lens.
 */
internal fun computeNavLensScale(
    tabIndex: Int,
    indicatorSlot: Float,
    expand: Float,
    maxMagnification: Float = Motion.LiftScale
): Float {
    val clampedExpand = expand.coerceIn(0f, 1f)
    if (clampedExpand <= 0f) return 1f
    val proximity = (1f - abs(indicatorSlot - tabIndex) / NAV_LENS_FALLOFF_SLOTS).coerceIn(0f, 1f)
    val smooth = proximity * proximity * (3f - 2f * proximity)
    return 1f + (maxMagnification - 1f) * smooth * clampedExpand
}

/** Shared horizontal gutter from the actual container width so 360 dp phones, split-screen, and tests align identically. */
internal fun floatingChromeInset(availableWidth: Dp): Dp = if (availableWidth >= 390.dp) 20.dp else 12.dp

/**
 * Compact floating capsule navigation dock for phones, built strictly in Rebuild's borderless Ink + Ember tonal
 * language (matching History's segmented track and PillChoice): a `surfaceContainerHigh` capsule aligned to the card
 * gutter with a sliding `secondaryContainer` pill wrapping the active icon and label.
 *
 * Supports both direct taps and iOS-style hold-and-drag scrubbing: press and drag the highlight pill across the bar
 * to scrub live with weighted spring tracking, discrete haptic ticks on tab boundaries, elastic edge resistance, and
 * release-to-commit onto whichever tab is highlighted when the finger lifts (dragging far vertically off-axis cancels).
 */
@Composable
internal fun RebuildNavBar(
    selected: Tab,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val trackFill = scheme.surfaceContainerHigh
    val pillFill = scheme.secondaryContainer
    val count = Tab.entries.size
    val selectedIndex = Tab.entries.indexOf(selected).coerceAtLeast(0)
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val haptics = LocalHapticFeedback.current
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val animOff = animationsOff()
    val scope = rememberCoroutineScope()

    val indicatorSlot = remember { Animatable(selectedIndex.toFloat()) }
    var lastSettledTarget by remember { mutableIntStateOf(selectedIndex) }
    var holding by remember { mutableStateOf(false) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubCancelled by remember { mutableStateOf(false) }
    var hoveredIndex by remember { mutableIntStateOf(selectedIndex) }
    var flightActive by remember { mutableStateOf(false) }
    var flightStartSlot by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var flightTargetSlot by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    // Generation guard: an interrupted flight's `finally` must not clear the swell of the flight replacing it.
    val flightGeneration = remember { intArrayOf(0) }
    // Swell the pill already had when a flight was interrupted; decays across the new flight so height never pops.
    var flightCarryExpand by remember { mutableFloatStateOf(0f) }
    // While a scrub is held the pill is driven frame by frame from the finger (see the follower in the gesture), not
    // by restarting an animation on every move: a restarted animation sits still on its first frame, so with a move
    // arriving every frame the pill would trail the finger and only catch up once it stopped.
    var following by remember { mutableStateOf(false) }
    var followSlot by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var followVelocity by remember { mutableFloatStateOf(0f) }
    fun shownSlot(): Float = if (following) followSlot else indicatorSlot.value

    LaunchedEffect(selectedIndex, scrubbing, animOff) {
        if (!scrubbing) {
            hoveredIndex = selectedIndex
            if (selectedIndex != lastSettledTarget) {
                val target = selectedIndex.toFloat()
                lastSettledTarget = selectedIndex
                if (animOff) {
                    flightActive = false
                    indicatorSlot.snapTo(target)
                } else {
                    val generation = ++flightGeneration[0]
                    flightCarryExpand = if (flightActive) {
                        carriedTapFlightExpand(flightStartSlot, flightTargetSlot, indicatorSlot.value, flightCarryExpand)
                    } else 0f
                    flightStartSlot = indicatorSlot.value
                    flightTargetSlot = target
                    flightActive = true
                    try {
                        indicatorSlot.animateTo(target, Motion.scrubSettle())
                    } finally {
                        if (flightGeneration[0] == generation) flightActive = false
                    }
                }
            }
        }
    }

    val pillExpanded = (holding || scrubbing) && !scrubCancelled
    val heldExpand by animateFloatAsState(
        targetValue = if (!animOff && pillExpanded) 1f else 0f,
        // Bloom with a lively spring; collapse critically damped so release never dips below rest.
        animationSpec = if (pillExpanded) Motion.scrubLift() else Motion.settle(),
        label = "nav-pill-expand"
    )

    // Evaluated in draw/graphicsLayer phases so tap-flight swell, velocity stretch, and lens scale never recompose.
    fun currentExpand(): Float {
        if (animOff) return 0f
        val tapExpand = if (flightActive) {
            carriedTapFlightExpand(flightStartSlot, flightTargetSlot, shownSlot(), flightCarryExpand)
        } else 0f
        return maxOf(heldExpand, tapExpand)
    }

    val baseLabelStyle = MaterialTheme.typography.labelSmall.copy(
        fontSize = 11.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.2.sp
    )

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .semantics { isTraversalGroup = true }
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
        contentAlignment = Alignment.Center
    ) {
        val sideInset = floatingChromeInset(maxWidth)
        BoxWithConstraints(
            Modifier
                .widthIn(max = MAX_CONTENT_WIDTH)
                .fillMaxWidth()
                .padding(horizontal = sideInset)
                .padding(top = NAV_BAR_TOP_GAP, bottom = 10.dp)
                .background(trackFill, CircleShape)
                .testTag("bottom-nav")
        ) {
            val density = LocalDensity.current
            val insetPx = with(density) { (NAV_CAPSULE_INSET * 2).roundToPx() }
            val labelStyle = fittedTabStyle(
                labels = TAB_LABELS,
                width = (constraints.maxWidth - insetPx).coerceAtLeast(1),
                padding = 9.dp,
                base = baseLabelStyle
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .heightIn(min = NAV_CAPSULE_MIN_HEIGHT)
                    .padding(NAV_CAPSULE_INSET)
                    .selectableGroup()
                    .pointerInput(count, isRtl, animOff) {
                        val maxSlot = (count - 1).toFloat()
                        val cancelSlopPx = NAV_SCRUB_CANCEL_DISTANCE.toPx()
                        fun logicalSlotFor(x: Float): Float {
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val slotW = w / count
                            val visual = (x / slotW) - 0.5f
                            return if (isRtl) maxSlot - visual else visual
                        }

                        fun rubberBand(raw: Float): Float = when {
                            raw < 0f -> (raw * NAV_RUBBER_FACTOR).coerceAtLeast(-NAV_RUBBER_LIMIT)
                            raw > maxSlot -> maxSlot + ((raw - maxSlot) * NAV_RUBBER_FACTOR).coerceAtMost(NAV_RUBBER_LIMIT)
                            else -> raw
                        }

                        awaitEachGesture {
                            // Require unconsumed down so INERT (transitions, predictive back) blocks scrubbing too.
                            val down = awaitFirstDown(requireUnconsumed = true, pass = PointerEventPass.Initial)
                            val pointerId = down.id
                            val downPos = down.position
                            val startSelected = currentSelectedIndex
                            val downSlot = logicalSlotFor(downPos.x)
                            // Only grab when the finger lands on the selected tab *and* the pill is resting there, so a
                            // touch on a neighbouring tab or a moving pill is always an ordinary tap.
                            val grabbedSelected = downSlot.roundToInt().coerceIn(0, count - 1) == startSelected &&
                                abs(downSlot - indicatorSlot.value) <= 0.5f
                            val grabOffset = if (grabbedSelected) (indicatorSlot.value - downSlot).coerceIn(-0.45f, 0.45f) else 0f
                            val slop = viewConfiguration.touchSlop
                            val velocityTracker = VelocityTracker()
                            velocityTracker.addPosition(down.uptimeMillis, downPos)

                            var didHoldHaptic = false
                            var didScrub = false
                            var cancelledVertical = false
                            var lastHovered = startSelected
                            var followJob: Job? = null
                            if (grabbedSelected) {
                                // Bloom immediately on touch-down (0 ms) like iOS 26's liquid lens.
                                holding = true
                            }
                            val holdHapticJob = if (grabbedSelected) {
                                scope.launch {
                                    kotlinx.coroutines.delay(NAV_HOLD_HAPTIC_MS)
                                    didHoldHaptic = true
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            } else null

                            // Where the finger puts the pill, and whether it's off-axis (heading home to the start tab).
                            var fingerSlot = indicatorSlot.value
                            var returning = false
                            // Easing toward the finger rather than sitting under it: a scrub begun away from the pill,
                            // or coming back on-axis after a cancel. Locks to the finger once it has caught up.
                            var catchingUp = false

                            fun follow(target: Float, offAxis: Boolean) {
                                if (returning && !offAxis) catchingUp = true
                                returning = offAxis
                                fingerSlot = target
                                if (followJob != null) return
                                catchingUp = catchingUp || abs(target - indicatorSlot.value) > NAV_SCRUB_LOCK_DISTANCE
                                followSlot = indicatorSlot.value
                                followVelocity = 0f
                                following = true
                                // One loop for the whole scrub, never restarted per move.
                                followJob = scope.launch {
                                    var lastNanos = -1L
                                    while (true) withFrameNanos { now ->
                                        val dt = if (lastNanos < 0) 0f
                                            else ((now - lastNanos) / 1_000_000_000f).coerceAtMost(0.05f)
                                        lastNanos = now
                                        val from = followSlot
                                        val goal = if (returning) startSelected.toFloat() else fingerSlot
                                        val next = when {
                                            animOff -> goal
                                            !returning && !catchingUp -> goal
                                            else -> {
                                                val eased = from + (goal - from) *
                                                    (1f - exp(-dt * NAV_SCRUB_CATCH_UP_RATE))
                                                if (!returning && abs(goal - eased) < NAV_SCRUB_LOCK_DISTANCE) {
                                                    catchingUp = false
                                                    goal
                                                } else eased
                                            }
                                        }
                                        if (dt > 0f) {
                                            // Smoothed, so the stretch relaxes once the finger rests instead of popping.
                                            val raw = (next - from) / dt
                                            followVelocity += (raw - followVelocity) *
                                                (1f - exp(-dt * NAV_SCRUB_VELOCITY_RATE))
                                        }
                                        followSlot = next
                                    }
                                }
                            }

                            var released = false
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                    if (!change.pressed) {
                                        // ACTION_CANCEL dispatches an already-consumed up; never commit on cancel.
                                        released = !change.isConsumed
                                        // Suppress the click only after a real scrub or a long, deliberate hold;
                                        // a slow re-tap of the selected tab still reaches `onSelect`.
                                        val heldLong = change.uptimeMillis - down.uptimeMillis >=
                                            viewConfiguration.longPressTimeoutMillis
                                        if (released && (didScrub || (didHoldHaptic && heldLong))) {
                                            event.changes.forEach { it.consume() }
                                        }
                                        break
                                    }
                                    if (change.isConsumed) break
                                    val pos = change.position
                                    val dx = pos.x - downPos.x
                                    val dy = pos.y - downPos.y
                                    velocityTracker.addPosition(change.uptimeMillis, pos)

                                    if (!didScrub) {
                                        val straightUpAbort = if (grabbedSelected) {
                                            abs(dy) > cancelSlopPx || (abs(dy) > slop * 2.5f && abs(dy) > abs(dx) * 2f)
                                        } else {
                                            abs(dy) > slop && abs(dy) > abs(dx)
                                        }
                                        if (straightUpAbort) {
                                            // Vertical scroll intent or straight-up cancel: abort hold cleanly.
                                            break
                                        }
                                        if (abs(dx) > slop) {
                                            holdHapticJob?.cancel()
                                            didScrub = true
                                            scrubbing = true
                                            val entryHovered = (logicalSlotFor(pos.x) + grabOffset)
                                                .roundToInt().coerceIn(0, count - 1)
                                            lastHovered = entryHovered
                                            hoveredIndex = entryHovered
                                            holding = true
                                            if (!didHoldHaptic) {
                                                didHoldHaptic = true
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        }
                                    }

                                    if (didScrub) {
                                        // Consume all pointers during an active scrub so a second finger can't click a tab.
                                        event.changes.forEach { it.consume() }
                                        val offAxis = abs(dy) > cancelSlopPx
                                        cancelledVertical = offAxis
                                        scrubCancelled = offAxis
                                        if (offAxis) {
                                            if (lastHovered != startSelected) {
                                                lastHovered = startSelected
                                                hoveredIndex = startSelected
                                            }
                                            follow(startSelected.toFloat(), offAxis = true)
                                        } else {
                                            val rawSlot = logicalSlotFor(pos.x) + grabOffset
                                            val banded = rubberBand(rawSlot)
                                            val nextHovered = rawSlot.roundToInt().coerceIn(0, count - 1)
                                            if (nextHovered != lastHovered) {
                                                lastHovered = nextHovered
                                                hoveredIndex = nextHovered
                                                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                            }
                                            follow(banded, offAxis = false)
                                        }
                                    }
                                }
                            } finally {
                                holdHapticJob?.cancel()
                                followJob?.cancel()
                                holding = false
                                scrubCancelled = false
                                if (didScrub) {
                                    val commitIndex = if (released && !cancelledVertical) lastHovered else startSelected
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val slotW = w / count
                                    val rawVelX = velocityTracker.calculateVelocity().x
                                    val logicalVelSlots = ((if (isRtl) -rawVelX else rawVelX) / slotW).coerceIn(-12f, 12f)
                                    lastSettledTarget = commitIndex
                                    hoveredIndex = commitIndex
                                    scrubbing = false
                                    if (commitIndex != startSelected) {
                                        currentOnSelect(Tab.entries[commitIndex])
                                    }
                                    val releasedAt = followSlot
                                    scope.launch {
                                        // The settle starts exactly where the pill was drawn, then takes over drawing.
                                        // Drawing goes back to the settle even if the snap is interrupted, so the pill
                                        // can never stay frozen at the drag's last position.
                                        try {
                                            indicatorSlot.snapTo(releasedAt)
                                        } finally {
                                            following = false
                                            followVelocity = 0f
                                        }
                                        if (animOff) indicatorSlot.snapTo(commitIndex.toFloat())
                                        else indicatorSlot.animateTo(
                                            targetValue = commitIndex.toFloat(),
                                            animationSpec = Motion.scrubSettle(),
                                            initialVelocity = if (released && !cancelledVertical) logicalVelSlots else 0f
                                        )
                                    }
                                }
                            }
                        }
                    }
                    .drawBehind {
                        val slot = shownSlot()
                        val visualSlot = if (layoutDirection == LayoutDirection.Rtl) (count - 1) - slot else slot
                        val expand = currentExpand()
                        // `velocity` isn't snapshot state; reading `isRunning` guarantees a redraw back to rest.
                        val stretch = when {
                            animOff || scrubCancelled -> 0f
                            following -> computeVelocityStretch(followVelocity)
                            !indicatorSlot.isRunning -> 0f
                            else -> computeVelocityStretch(indicatorSlot.velocity)
                        }
                        val rect = computeNavPillRect(
                            rowWidth = size.width,
                            rowHeight = size.height,
                            count = count,
                            visualSlot = visualSlot,
                            expand = expand,
                            stretch = stretch,
                            restVerticalInsetPx = NAV_PILL_REST_VERTICAL_INSET.toPx(),
                            dragVerticalBloomPx = NAV_PILL_DRAG_VERTICAL_BLOOM.toPx(),
                            capsuleInsetPx = NAV_CAPSULE_INSET.toPx()
                        )
                        drawRoundRect(
                            color = pillFill,
                            topLeft = Offset(rect.left, rect.top),
                            size = Size(rect.width, rect.height),
                            cornerRadius = CornerRadius(rect.height / 2f)
                        )
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Tab.entries.forEachIndexed { index, tab ->
                    val highlighted = if (scrubbing) index == hoveredIndex else tab == selected
                    NavItem(
                        tab = tab,
                        selected = tab == selected,
                        highlighted = highlighted,
                        suppressPress = scrubbing || holding,
                        lensScale = { computeNavLensScale(index, shownSlot(), currentExpand()) },
                        onClick = { onSelect(tab) },
                        labelStyle = labelStyle,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 50.dp)
                            .testTag("nav-tab-${tab.route}")
                    )
                }
            }
        }
    }
}

/**
 * Compact borderless navigation rail for wide windows (landscape phones and tablets), respecting display cutouts and
 * scrolling cleanly in ultra-short split-screen heights so the sliding pill never misaligns.
 */
@Composable
internal fun RebuildNavRail(
    selected: Tab,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val pillFill = scheme.secondaryContainer
    val selectedIndex = Tab.entries.indexOf(selected).coerceAtLeast(0)
    val indicatorSlot by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = Motion.moveWithinSpec(),
        label = "nav-rail-indicator"
    )
    val baseLabelStyle = MaterialTheme.typography.labelSmall.copy(
        fontSize = 11.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.2.sp
    )
    val count = Tab.entries.size

    Box(
        modifier
            .fillMaxHeight()
            .semantics { isTraversalGroup = true }
            .background(scheme.surfaceContainer)
            // Protect against left-edge display cutouts without letting IME shrink or jump the rail.
            .windowInsetsPadding(
                WindowInsets.systemBars.union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)
            )
            .width(NAV_RAIL_WIDTH)
            .padding(horizontal = 6.dp, vertical = 8.dp)
            .testTag("nav-rail"),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            // Fit all 4 labels inside one rail cell width so 200% text never clips horizontally.
            val labelStyle = fittedTabStyle(
                labels = TAB_LABELS,
                width = (constraints.maxWidth * count).coerceAtLeast(1),
                padding = 4.dp,
                base = baseLabelStyle
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .selectableGroup()
                    .drawBehind {
                        val gapPx = NAV_RAIL_ITEM_GAP.toPx()
                        val itemH = (size.height - gapPx * (count - 1)) / count
                        val top = indicatorSlot * (itemH + gapPx)
                        drawRoundRect(
                            color = pillFill,
                            topLeft = Offset(0f, top),
                            size = Size(size.width, itemH),
                            cornerRadius = CornerRadius(minOf(size.width, itemH) / 2f)
                        )
                    },
                verticalArrangement = Arrangement.spacedBy(NAV_RAIL_ITEM_GAP),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Tab.entries.forEach { tab ->
                    NavItem(
                        tab = tab,
                        selected = tab == selected,
                        onClick = { onSelect(tab) },
                        labelStyle = labelStyle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = NAV_RAIL_ITEM_HEIGHT)
                            .clip(CircleShape)
                            .testTag("nav-tab-${tab.route}")
                    )
                }
            }
        }
    }
}

@Composable
private fun NavItem(
    tab: Tab,
    selected: Boolean,
    onClick: () -> Unit,
    labelStyle: TextStyle,
    modifier: Modifier = Modifier,
    highlighted: Boolean = selected,
    suppressPress: Boolean = false,
    lensScale: () -> Float = { 1f }
) {
    val scheme = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && !selected && !suppressPress) Motion.PressScale else 1f,
        animationSpec = Motion.press(),
        label = "nav-press"
    )
    val tint by animateColorAsState(
        targetValue = if (highlighted) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
        animationSpec = Motion.colourSpec(),
        label = "nav-tint"
    )

    Column(
        modifier
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.Tab,
                interactionSource = interactions,
                indication = FocusHighlight
            )
            .padding(horizontal = 4.dp, vertical = 5.dp)
            .graphicsLayer {
                val scale = pressScale * lensScale()
                scaleX = scale
                scaleY = scale
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
    ) {
        RebuildIcon(
            icon = tab.icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(NAV_ICON_SIZE)
        )
        Text(
            text = tab.label,
            style = labelStyle,
            color = tint,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center
        )
    }
}
