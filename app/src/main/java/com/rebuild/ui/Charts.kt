package com.rebuild.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.Canvas
import com.rebuild.ui.theme.MotionCrossfade
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.flow.first
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalInspectionMode
import com.rebuild.ui.theme.Motion
import com.rebuild.ui.theme.animationsOff
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import com.rebuild.ui.theme.SignalAmber
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** A value on a day, in the unit the chart shows. */
data class ChartPoint(val date: LocalDate, val value: Double)

/** How far back a progress chart looks. All starts at the first record. */
enum class ChartRange(val label: String, val months: Long?) {
    M1("1M", 1), M3("3M", 3), M6("6M", 6), Y1("1Y", 12), ALL("All", null);

    fun start(today: LocalDate, first: LocalDate): LocalDate =
        months?.let { today.minusMonths(it) }?.takeIf { it > first } ?: first
}

/**
 * The five ranges as slim pills sharing the row's width. Their labels share one size, stepped down together when even
 * one wouldn't fit its fifth (large text on a narrow phone), so none is ever cut off and they still match. Each pill
 * takes a 48 dp tap and reads as one choice of five.
 */
@Composable
internal fun RangeChips(selected: ChartRange, onSelect: (ChartRange) -> Unit, modifier: Modifier = Modifier) {
    val gap = 6.dp
    val ranges = ChartRange.entries
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val gaps = with(LocalDensity.current) { (gap * (ranges.size - 1)).roundToPx() }
        val style = fittedTabStyle(ranges.map { it.label }, constraints.maxWidth - gaps, padding = 4.dp,
            base = MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            ranges.forEach { range ->
                val chosen = range == selected
                Box(
                    Modifier.weight(1f).heightIn(min = 48.dp)
                        .selectable(chosen, interactionSource = null, indication = com.rebuild.ui.theme.FocusHighlight,
                            role = Role.RadioButton) {
                            onSelect(range)
                        }
                        .testTag("range-${range.name}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(range.label, style = style, maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
                        color = if (chosen) colors.onSecondaryContainer else colors.onSurface,
                        modifier = Modifier.fillMaxWidth().clip(CircleShape)
                            .background(if (chosen) colors.secondaryContainer else tonalFill())
                            .padding(horizontal = 4.dp, vertical = 6.dp))
                }
            }
        }
    }
}

/** Round axis ticks around [min]..[max], so the labels are values a person could read off a scale. */
internal fun niceTicks(min: Double, max: Double, count: Int = 3): List<Double> {
    if (max <= min) return listOf(min)
    val raw = (max - min) / (count - 1)
    val magnitude = 10.0.pow(floor(log10(raw)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * magnitude }.first { it >= raw }
    val low = floor(min / step) * step
    val high = ceil(max / step) * step
    return generateSequence(low) { it + step }.takeWhile { it <= high + step / 2 }.toList()
}

/**
 * Touching a chart: a press or a horizontal drag selects the point nearest the finger, with a light tick each time the
 * selection moves to another point. Vertical drags are left to the list the chart sits in. [xs] gives each point's x in
 * the chart's own pixels for its current size.
 */
internal fun Modifier.chartTouch(count: Int, xs: (width: Int) -> List<Float>, onSelect: (Int) -> Unit): Modifier =
    if (count == 0) this else pointerInput(count, xs) {
        fun nearest(x: Float): Int = xs(size.width).withIndex().minBy { abs(it.value - x) }.index
        coroutineScope {
            // Undispatched, so both detectors are listening before the touch that started this block is delivered:
            // the block only starts on a chart's first touch, and dispatched detectors would miss that touch.
            launch(start = CoroutineStart.UNDISPATCHED) { detectTapGestures(onPress = { onSelect(nearest(it.x)) }) }
            launch(start = CoroutineStart.UNDISPATCHED) {
                detectHorizontalDragGestures(onDragStart = { onSelect(nearest(it.x)) }) { change, _ ->
                    change.consume()
                    onSelect(nearest(change.position.x))
                }
            }
        }
    }

/**
 * The chart's selected point, and a tick when it changes. Null until the chart is touched; reset whenever [key] (the
 * range or the data) changes, so a selection never points at a point that has gone.
 */
@Composable
internal fun rememberChartSelection(key: Any): MutableState<Int?> {
    val haptics = LocalHapticFeedback.current
    val selected = remember(key) { mutableStateOf<Int?>(null) }
    return remember(selected) {
        object : MutableState<Int?> by selected {
            override var value: Int?
                get() = selected.value
                set(v) {
                    if (v != selected.value && v != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                    selected.value = v
                }
        }
    }
}

/**
 * What the chart reads out: the touched point, or the latest one before anything is touched, with a small "Touch to
 * read" until then. Its height is the same either way, so touching never moves the chart.
 */
@Composable
internal fun ChartReadout(value: String, detail: String, touched: Boolean, modifier: Modifier = Modifier) {
    // The chart itself announces this as its state, so screen readers don't hear it twice.
    Column(modifier.fillMaxWidth().semantics { hideFromAccessibility() }.testTag("chart-readout")) {
        // The hint sits beside the value only, so the detail under them has the card's full width.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(value, style = MaterialTheme.typography.displaySmall.copy(fontSize = 28.sp, lineHeight = 32.sp), maxLines = 1,
                modifier = Modifier.weight(1f))
            if (!touched) Text("Touch to read", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 10.dp, vertical = 4.dp))
        }
        // Large text gives the detail a second line rather than cutting it off, and always keeps both lines so
        // a shorter detail on touch never moves the chart.
        val lines = if (LocalDensity.current.fontScale > 1.3f) 2 else 1
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            minLines = lines, maxLines = lines, overflow = TextOverflow.Ellipsis)
    }
}

/** A session's values in order, equal neighbours grouped: "27.5 kg/DB × 2 · 25 kg/DB". */
internal fun sessionText(values: List<Double>, format: (Double) -> String): String {
    val runs = mutableListOf<Pair<Double, Int>>()
    values.forEach { v -> if (runs.lastOrNull()?.first == v) runs[runs.lastIndex] = v to runs.last().second + 1 else runs += v to 1 }
    return runs.joinToString(" · ") { (v, n) -> format(v) + if (n > 1) " × $n" else "" }
}

/**
 * Screen readers step through a chart like a slider: swiping up or down moves the selection one point and reads it.
 * The summary [description] is still spoken first.
 */
internal fun Modifier.chartSemantics(description: String, count: Int, selected: Int?, readout: String,
    onSelect: (Int) -> Unit): Modifier = semantics {
    contentDescription = description
    // Even a single point says what it is: the readout above the chart is hidden from screen readers.
    stateDescription = readout
    if (count > 1) {
        val at = selected ?: (count - 1)
        progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..(count - 1).toFloat(), steps = (count - 2).coerceAtLeast(0))
        setProgress { target -> onSelect(target.roundToInt().coerceIn(0, count - 1)); true }
    }
}

/**
 * A progress chart over dates. [raw] readings are small hollow dots; [line] segments are a solid line with filled
 * points (a gap in the data breaks it, nothing is drawn across it). Shape, not color alone, tells them apart, and the
 * list under every chart is its text equivalent; screen readers hear [description] once.
 *
 * Touching it selects the nearest point of the line (or of the raw readings when there is no line): a guide and a ring
 * mark it, and [readout] says what it is above the chart.
 */
@Composable
internal fun TrendChart(
    raw: List<ChartPoint>,
    line: List<List<ChartPoint>>,
    from: LocalDate,
    to: LocalDate,
    format: (Double) -> String,
    description: String,
    modifier: Modifier = Modifier,
    unitLabel: String? = null,
    readout: ((ChartPoint) -> Pair<String, String>)? = null
) {
    val values = raw.map { it.value } + line.flatten().map { it.value }
    if (values.isEmpty()) return
    val ticks = niceTicks(values.min(), values.max())
    val low = ticks.first()
    val high = ticks.last()
    val span = (high - low).takeIf { it > 0 } ?: 1.0
    val days = (to.toEpochDay() - from.toEpochDay()).coerceAtLeast(1)
    val colors = MaterialTheme.colorScheme
    val stroke = accentText()
    // The wash under the line belongs with the line: full signal amber, not the softened dark fill.
    val fill = SignalAmber
    val cardColor = colors.surfaceContainerLowest
    val axisStyle = MaterialTheme.typography.labelSmall
    val chartHeight = 180.dp
    val density = LocalDensity.current
    val inset = with(density) { axisStyle.lineHeight.toDp() } / 2
    val points = line.flatten().ifEmpty { raw }.sortedBy { it.date }
    val selection = rememberChartSelection(Triple(raw, line, from))
    val shownPoint = points.getOrNull(selection.value ?: points.lastIndex)
    val read = shownPoint?.let { readout?.invoke(it) }
    val xs = remember(points, from, days, inset) {
        { width: Int ->
            val pad = with(density) { inset.toPx() }
            points.map { pad + (width - pad * 2) * ((it.date.toEpochDay() - from.toEpochDay()).toFloat() / days) }
        }
    }
    ChartCard(modifier) {
        // With a single point there is nothing else to read, so no "Touch to read".
        if (read != null) ChartReadout(read.first, read.second, touched = selection.value != null || points.size < 2)
        if (unitLabel != null) Text(unitLabel, style = axisStyle, color = colors.onSurfaceVariant,
            modifier = Modifier.width(40.dp).clearAndSetSemantics { hideFromAccessibility() }, textAlign = TextAlign.End)
        Row {
            Column(
                Modifier.height(chartHeight).width(48.dp).padding(end = 8.dp).clearAndSetSemantics { hideFromAccessibility() },
                verticalArrangement = if (ticks.size > 1) Arrangement.SpaceBetween else Arrangement.Center,
                horizontalAlignment = Alignment.End
            ) {
                ticks.asReversed().forEach { Text(format(it), style = axisStyle, color = colors.onSurfaceVariant, maxLines = 1) }
            }
            // A new range or new data redraws the chart: the drawings crossfade on the card. Touch selection is instant.
            MotionCrossfade(Triple(raw, line, from), modifier = Modifier.weight(1f), label = "chart") { (shownRaw, shownLine, start) ->
                val shownDays = (to.toEpochDay() - start.toEpochDay()).coerceAtLeast(1)
                val marked = shownPoint.takeIf { selection.value != null && start == from }
                val drawIn = rememberDrawIn(Triple(shownRaw, shownLine, start))
                Canvas(Modifier.fillMaxWidth().height(chartHeight)
                    .chartSemantics(description, points.size, selection.value, read?.let { "${it.first}, ${it.second}" } ?: "") {
                        selection.value = it
                    }
                    .chartTouch(points.size, xs) { selection.value = it }
                    .then(drawIn.modifier)
                    .testTag("trend-chart")) {
                    val pad = inset.toPx()
                    val h = size.height - pad * 2
                    val w = size.width - pad * 2
                    fun x(d: LocalDate) = pad + w * ((d.toEpochDay() - start.toEpochDay()).toFloat() / shownDays)
                    fun y(v: Double) = pad + h * (1f - ((v - low) / span).toFloat())
                    ticks.forEach { t ->
                        drawLine(colors.outlineVariant.copy(alpha = 0.7f), Offset(0f, y(t)), Offset(size.width, y(t)),
                            strokeWidth = 1.dp.toPx())
                    }
                    if (marked != null) drawLine(colors.outline, Offset(x(marked.date), 0f), Offset(x(marked.date), size.height),
                        strokeWidth = 1.dp.toPx())
                    drawnIn(drawIn.fraction(touched = selection.value != null)) {
                        shownRaw.forEach { p ->
                            drawCircle(colors.onSurfaceVariant.copy(alpha = 0.55f), radius = 3.dp.toPx(), center = Offset(x(p.date), y(p.value)),
                                style = Stroke(width = 1.5.dp.toPx()))
                        }
                        shownLine.forEach { segment ->
                            val pts = segment.map { Offset(x(it.date), y(it.value)) }
                            if (pts.size > 1) {
                                val line = smoothPath(pts)
                                // A soft amber wash under the line, fading to the card.
                                val area = smoothPath(pts).apply { lineTo(pts.last().x, size.height); lineTo(pts.first().x, size.height); close() }
                                drawPath(area, Brush.verticalGradient(listOf(fill.copy(alpha = 0.35f), fill.copy(alpha = 0f))))
                                drawPath(line, stroke, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                            pts.forEach { drawCircle(stroke, radius = 2.5.dp.toPx(), center = it) }
                        }
                        val ring = marked ?: points.lastOrNull()?.takeIf { start == from }
                        if (ring != null) {
                            val c = Offset(x(ring.date), y(ring.value))
                            drawCircle(cardColor, radius = 7.dp.toPx(), center = c)
                            drawCircle(stroke, radius = 7.dp.toPx(), center = c, style = Stroke(width = 3.dp.toPx()))
                        }
                    }
                }
            }
        }
        // The same start, middle and end dates as the exercise chart: no year when the range sits in one year, and
        // no middle date at large text, where it would run into the ends.
        DateAxis(from, to, days, today = to, start = 48.dp)
    }
}

/**
 * How much of a chart's line is drawn, 0 to 1, and the modifier that tells it when the chart can be seen. A chart draws
 * itself in, left to right by Draw in, once [Motion.DrawInSeen] of it is on the screen in front (a kept tab
 * built in the background, a pager page off to the side, or a card below the fold waits until it is seen), and again
 * whenever [key] (its data or range) changes. Once started it runs to the end even if the chart scrolls partly away, so a
 * half-drawn line never stays on screen. It draws once per [key]: a chart scrolled out of a list and back, or rebuilt
 * after rotation, is already whole. With animations off (or in a preview) it is whole from the first frame.
 */
internal class DrawIn(private val drawn: Animatable<Float, *>, private val seen: MutableState<Boolean>) {
    /** The fraction to draw. A touched chart is shown whole, so a selected point is never ahead of the line. */
    fun fraction(touched: Boolean): Float = if (touched) 1f else drawn.value
    /**
     * Goes on the chart's canvas: the drawing starts once enough of it is in the window. Measured in the layout pass
     * from its clipped bounds (a pager page off to the side or a card past the fold is clipped away), so it has no
     * timer that could hold the line back.
     */
    val modifier: Modifier = Modifier.onGloballyPositioned { c ->
        val area = c.size.width.toFloat() * c.size.height
        // In a window too short to hold half of a tall chart, half of what the window can hold is enough.
        val window = c.findRootCoordinates().size.let { it.width.toFloat() * it.height }
        val needed = Motion.DrawInSeen * minOf(area, window)
        val shown = c.boundsInWindow().let { area > 0f && it.width * it.height >= needed }
        if (seen.value != shown) seen.value = shown
    }
}

@Composable
internal fun rememberDrawIn(key: Any?): DrawIn {
    val whole = animationsOff() || LocalInspectionMode.current
    // Saved with the chart, so a list item scrolled back into view (or a rotation) doesn't draw it in again.
    val done = rememberSaveable(key) { mutableStateOf(whole) }
    val drawn = remember(key) { Animatable(if (done.value) 1f else 0f) }
    val seen = remember { mutableStateOf(false) }
    val active = rememberUpdatedState(LocalLayerActive.current)
    // Visibility and the layer only decide when it starts; neither recomposes the chart nor stops it part way.
    LaunchedEffect(drawn) {
        if (drawn.value >= 1f) return@LaunchedEffect
        snapshotFlow { active.value && seen.value }.first { it }
        drawn.animateTo(1f, Motion.drawInSpec())
        done.value = true
    }
    return remember(drawn) { DrawIn(drawn, seen) }
}

/**
 * Draws [block] revealed up to [fraction] of the chart's width, so a line and its marks appear as if drawn. Marks that
 * stick out of the canvas (a ring at the top or the end, a label) are only cut on the right, and the reveal runs a ring's
 * width past the edge so the latest ring is whole before the clip goes.
 */
/** How far past the right edge the reveal ends: wider than the latest ring (7 dp and half its stroke) sticks out. */
internal val DrawInOvershoot = 12.dp

internal inline fun DrawScope.drawnIn(fraction: Float, crossinline block: DrawScope.() -> Unit) {
    when {
        fraction <= 0f -> Unit
        fraction >= 1f -> block()
        else -> {
            val far = size.maxDimension
            val right = (size.width + DrawInOvershoot.toPx()) * fraction
            clipRect(left = -far, top = -far, right = right, bottom = size.height + far) { block() }
        }
    }
}

/** A legend in words and shape: "○ Weigh-ins  ● Weekly average". */
@Composable
internal fun ChartLegend(vararg items: Pair<String, Boolean>) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.clearAndSetSemantics { hideFromAccessibility() }) {
        items.forEach { (label, filled) ->
            Text((if (filled) "● " else "○ ") + label, style = MaterialTheme.typography.labelMedium,
                color = if (filled) accentText() else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private val shortDate = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy")
internal fun dayMonthYear(date: LocalDate): String = shortDate.format(date)

/** A smooth line through [pts] (monotone-ish cubic: control points at the horizontal midpoints, so it never overshoots in x). */
internal fun smoothPath(pts: List<Offset>): Path = Path().apply {
    moveTo(pts.first().x, pts.first().y)
    for (i in 1 until pts.size) {
        val a = pts[i - 1]; val b = pts[i]; val mx = (a.x + b.x) / 2
        cubicTo(mx, a.y, mx, b.y, b.x, b.y)
    }
}

/** Charts sit in a card: the same tone as the rest of the app's content cards. */
@Composable
internal fun ChartCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerLowest)
        .padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}
