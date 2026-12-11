package com.rebuild.ui

import com.rebuild.domain.circuitOf
import com.rebuild.domain.noun
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.zIndex
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextAlign
import androidx.activity.compose.BackHandler
import com.rebuild.ui.theme.Motion
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TabPosition
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.rebuild.ui.theme.Numerals
import com.rebuild.ui.theme.SignalAmber
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.rebuild.R
import com.rebuild.domain.Action
import com.rebuild.domain.Effort
import com.rebuild.domain.Exercise
import com.rebuild.domain.LoadUnit
import com.rebuild.domain.LoadingType
import com.rebuild.domain.LoggedSet
import com.rebuild.domain.MAX_ROUTINES
import com.rebuild.domain.Measure
import com.rebuild.domain.WorkEntry
import com.rebuild.domain.Workout
import com.rebuild.domain.WorkoutExercise
import com.rebuild.domain.asksPerLeg
import com.rebuild.domain.followUps
import com.rebuild.domain.limitUserText
import com.rebuild.domain.mainSet
import com.rebuild.domain.measured
import com.rebuild.domain.openGroup
import com.rebuild.domain.repRecords
import com.rebuild.domain.recordSets
import com.rebuild.domain.repComparisons
import com.rebuild.domain.localDateOf
import com.rebuild.domain.warmupSetCount
import com.rebuild.domain.workEntries
import com.rebuild.domain.workingCount
import com.rebuild.domain.workingSetCount
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.launch

internal data class Identity(val id: String, val loading: LoadingType, val perDumbbell: Boolean)

internal fun Exercise.identity() = Identity(id, loading, perDumbbell)

@Composable
internal fun HistoryScreen(
    env: AppEnv,
    onNavigate: (String) -> Unit,
    onOpenToday: () -> Unit = { onNavigate(com.rebuild.ui.Tab.HOME.route) }
) {
    // The tabs are pages: swipe left or right between them, or tap a tab. The pager keeps the page across visits.
    val pager = rememberPagerState { HISTORY_TABS.size }
    val scope = rememberCoroutineScope()
    val finished = env.state.workouts.filter { it.finishedAt != null }.sortedByDescending { it.startedAt }
    ScreenScaffold(title = "History") {
        val tab = pager.currentPage
        val tabs = @Composable { style: androidx.compose.ui.text.TextStyle ->
            val selected = MaterialTheme.colorScheme.onSecondaryContainer
            val unselected = MaterialTheme.colorScheme.onSurfaceVariant
            HISTORY_TABS.forEachIndexed { i, label ->
                PillTab(selected = tab == i, onClick = { scope.launch { pager.animateScrollToPage(i, animationSpec = Motion.pageSpec()) } }, label = label,
                    selectedContentColor = selected, unselectedContentColor = unselected,
                    style = style, labelPadding = 8.dp, modifier = Modifier.testTag("history-tab-$i"))
            }
        }
        // The indicator slides with the finger, between the page it leaves and the one it's heading to.
        val indicatorColor = MaterialTheme.colorScheme.secondaryContainer
        val indicator = @Composable { positions: List<TabPosition> ->
            if (positions.isNotEmpty()) {
                val fraction = pager.currentPageOffsetFraction
                val from = positions[pager.currentPage.coerceIn(positions.indices)]
                val to = positions.getOrNull(pager.currentPage + if (fraction > 0) 1 else -1) ?: from
                // A pill behind the label, inside a tonal track: a segmented control, not an underline.
                Box(
                    Modifier.fillMaxSize().wrapContentSize(Alignment.CenterStart)
                        .offset(x = lerp(from.left, to.left, abs(fraction)))
                        .width(lerp(from.width, to.width, abs(fraction)))
                        .fillMaxHeight()
                        .padding(4.dp)
                        .zIndex(-1f)
                        .clip(CircleShape)
                        .background(indicatorColor)
                )
            }
        }
        // All three tabs always show: at large text the labels step down together to fit their thirds, rather than
        // the row scrolling a tab half out of view.
        val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
        BoxWithConstraints(Modifier.readableWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
            val style = fittedTabStyle(HISTORY_TABS, constraints.maxWidth, padding = 8.dp)
            TabRow(selectedTabIndex = tab, modifier = Modifier.fillMaxWidth().clip(CircleShape), indicator = indicator,
                divider = {}, containerColor = trackColor) { tabs(style) }
        }
        // A horizontal drag on a chart reads the chart; anywhere else on a page it turns the page.
        // Every page stays composed, so a tap two tabs over moves through a built page instead of stalling on it.
        val parentBottom = LocalBottomInset.current
        val pagerBottom = rememberUnderBottom()
        val pageInsets = remember(parentBottom) { List(HISTORY_TABS.size) { BottomInset { parentBottom?.height ?: 0 } } }
        val pagerFade = remember(pager, pageInsets) {
            {
                val cur = pager.currentPage.coerceIn(pageInsets.indices)
                val frac = pager.currentPageOffsetFraction
                val a = pageInsets[cur].fadeFraction()
                if (frac == 0f) a else {
                    val next = (cur + if (frac > 0f) 1 else -1).coerceIn(pageInsets.indices)
                    val b = pageInsets[next].fadeFraction()
                    a + (b - a) * abs(frac).coerceIn(0f, 1f)
                }
            }
        }
        BindBottomFade(pagerBottom, LocalBottomPageActive.current, pagerFade)
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth().reachUnderBottom(pagerBottom).testTag("history-pager"), key = { it },
            beyondViewportPageCount = HISTORY_TABS.size - 1, verticalAlignment = Alignment.Top) { page ->
            androidx.compose.runtime.CompositionLocalProvider(
                LocalBottomInset provides pageInsets[page],
                LocalBottomReached provides true,
                LocalBottomPageActive provides true
            ) {
                Column(Modifier.fillMaxSize()) {
                    when {
                        page == 2 -> BodyOverview(env, onWeight = { onNavigate(Routes.BODYWEIGHT) },
                            onMeasurements = { onNavigate(Routes.MEASUREMENTS) }, onMeasure = { onNavigate(Routes.MEASURE) },
                            onSite = { onNavigate(Routes.site(it)) })
                        finished.isEmpty() -> NoFinishedWorkouts(onOpenToday)
                        page == 0 -> WorkoutsPage(env, finished, onNavigate)
                        else -> ExercisesPage(env, finished, onNavigate)
                    }
                }
            }
        }
    }
}

private val HISTORY_TABS = listOf("Workouts", "Exercises", "Body")

@Composable
private fun ColumnScope.NoFinishedWorkouts(onOpenToday: () -> Unit) {
    val scroll = rememberScrollState()
    val under = rememberUnderHeader()
    val underBottom = rememberUnderBottom()
    val bottomActive = LocalBottomPageActive.current
    BindBottomFade(underBottom, bottomActive, rememberScrollBottomFade(scroll))
    // Centred in the upper part of the page, with an icon, so the empty page reads as intentional.
    ProvideUnderHeaderBringIntoView(under, underBottom) { inside ->
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padUnderBottom(underBottom)
                .padding(horizontal = 32.dp, vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            inside {
                Box(Modifier.size(80.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center) {
                    RebuildIcon(R.drawable.ic_history, contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(36.dp))
                }
                Text("No finished workouts yet", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(
                    "Finish a workout from Today and its sets, notes and exercise charts appear here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Button(onClick = onOpenToday, modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) { Text("Go to Today") }
            }
        }
    }
}

@Composable
private fun ColumnScope.WorkoutsPage(env: AppEnv, finished: List<Workout>, onNavigate: (String) -> Unit) {
    LazyBody(spacing = 0.dp, modifier = Modifier.testTag("history-workouts")) {
        item(key = "calendar") {
            ChartCard(Modifier.padding(bottom = 12.dp)) { WorkoutCalendar(env, onOpen = { onNavigate(Routes.workoutDetail(it.id)) }) }
        }
        item(key = "muscles") { ChartCard(Modifier.padding(bottom = 12.dp)) { WeeklyMuscleSets(env) } }
        historyMonths(finished).forEach { (month, workouts) ->
            item(key = "month/$month") {
                SectionHeader(month, Modifier.padding(top = 8.dp, bottom = 4.dp))
            }
            itemsIndexed(workouts, key = { _, w -> w.id }) { i, workout ->
                Box(Modifier.groupedRow(i, workouts.lastIndex)) {
                    HistoryWorkoutRow(workout) { onNavigate(Routes.workoutDetail(workout.id)) }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.ExercisesPage(env: AppEnv, finished: List<Workout>, onNavigate: (String) -> Unit) {
    val summaries = remember(finished) { exerciseSummaries(finished) }
    // A name listed twice (say, a press logged per dumbbell and as a total) adds its loading so the rows differ.
    val repeatedNames = remember(summaries) {
        summaries.groupingBy { it.exercise.name }.eachCount().filterValues { it > 1 }.keys
    }
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(ExerciseSort.RECENT) }
    val groups = arrangeExercises(summaries, sort, query)
    val now = env.clock()
    LazyBody(spacing = 0.dp) {
        item(key = "search") {
            // A filled pill search field, not an outlined form box.
            androidx.compose.material3.TextField(
                query, { query = it },
                placeholder = { Text("Search your exercises") },
                leadingIcon = { RebuildIcon(R.drawable.ic_search, contentDescription = null) },
                singleLine = true,
                shape = CircleShape,
                colors = androidx.compose.material3.TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                // The sort chips' 48 dp touch area below adds its own 8 dp, so the visible gaps above and below them match.
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp).semantics { contentDescription = "Search your exercises" }
                    .testTag("history-exercise-search")
            )
        }
        item(key = "sort") {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExerciseSort.entries.forEach { option ->
                    TonalChip(
                        selected = sort == option,
                        onClick = { sort = option },
                        label = { Text(option.label) },
                        modifier = Modifier.semantics { contentDescription = option.spoken }.testTag("history-sort-${option.name}")
                    )
                }
            }
        }
        if (groups.isEmpty()) item(key = "none") {
            Text("No exercise matches \"${query.trim()}\".", modifier = Modifier.padding(vertical = 12.dp))
        }
        groups.forEach { group ->
            group.header?.let { header ->
                item(key = "muscle/$header") { SectionHeader(header, Modifier.padding(top = 8.dp, bottom = 4.dp)) }
            }
            itemsIndexed(group.rows, key = { _, row -> Routes.exerciseHistory(row.exercise) }) { i, row ->
                Box(Modifier.groupedRow(i, group.rows.lastIndex)) {
                    HistoryExerciseRow(row, now, showLoading = row.exercise.name in repeatedNames) {
                        onNavigate(Routes.exerciseHistory(row.exercise))
                    }
                }
            }
        }
    }
}

/**
 * One exercise in History's list: its name, the latest session's top set (or latest effort) in condensed numerals with
 * its date, then the session count. Spoken as one sentence: "Lat pulldown, last 46.25 kilograms times 9 on
 * 10 November, 19 sessions". No arrow or colour says whether it went up or down.
 */
@Composable
private fun HistoryExerciseRow(row: ExerciseSummary, now: Long, showLoading: Boolean, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val loading = if (showLoading) loadingShort(row.exercise) else null
    val count = countLabel(row.sessions, "session")
    val label = buildString {
        append(row.exercise.name)
        loading?.let { append(", $it") }
        append(", last ")
        row.latestSpoken?.let { append("$it on ") }
        append(spokenDate(row.lastAt, now))
        append(", $count")
    }
    val nbsp = ' '
    val line = buildAnnotatedString {
        row.latest?.let { append(it.replace(' ', nbsp)) } ?: withStyle(SpanStyle(color = muted)) { append("Last") }
        withStyle(SpanStyle(color = muted, fontFamily = MaterialTheme.typography.bodyMedium.fontFamily,
            fontSize = MaterialTheme.typography.bodyMedium.fontSize, fontWeight = FontWeight.Normal)) {
            append(if (row.latest != null) "  ·  " else " ")
            append(shortDate(row.lastAt, now).replace(' ', nbsp))
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            // On the clickable node itself, so even a sliver of the row at a scroll edge is named in full.
            .semantics { contentDescription = label }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(row.exercise.name, style = MaterialTheme.typography.bodyLarge)
            Text(line, style = MaterialTheme.typography.titleMedium.copy(fontFamily = Numerals, fontFeatureSettings = "tnum"))
            Text(listOfNotNull(count, loading).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = muted)
        }
        Chevron()
    }
}

/** Finished workouts (newest first) grouped under their calendar month, e.g. "September 2026". */
internal fun historyMonths(finished: List<Workout>): List<Pair<String, List<Workout>>> {
    val format = DateTimeFormatter.ofPattern("LLLL yyyy", Locale.getDefault())
    return finished.groupBy { YearMonth.from(Instant.ofEpochMilli(it.startedAt).atZone(ZoneId.systemDefault())) }
        .map { (month, workouts) -> format.format(month) to workouts }
}

@Composable
private fun HistoryWorkoutRow(workout: Workout, onClick: () -> Unit) {
    val date = Instant.ofEpochMilli(workout.startedAt).atZone(ZoneId.systemDefault())
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clickable(onClick = onClick)
            // Its own name, kept even when the row is scrolled to a sliver and its texts are clipped away.
            .semantics { contentDescription = "${workout.name}, ${formatDate(workout.startedAt)}" }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        DayBlock(date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), "${date.dayOfMonth}",
            formatDate(workout.startedAt))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(workout.name, style = MaterialTheme.typography.titleMedium)
            Text(
                (if (workout.extra) "Outside the plan" else phaseShort(workout.phase)) +
                    " · ${setsSummary(workout)}",
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (workout.notes.isNotBlank()) Text(
                workout.notes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Chevron()
    }
}

/** Trailing mark of a row that opens another screen; decorative, since the row carries the words. */
@Composable
private fun Chevron() {
    RebuildIcon(R.drawable.ic_chevron_right, contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
}

@Composable
internal fun WorkoutDetailScreen(env: AppEnv, workout: Workout, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    var editingExercise by rememberSaveable(workout.id) { mutableStateOf<String?>(null) }
    var editingSet by rememberSaveable(workout.id) { mutableStateOf<String?>(null) }
    var addingSetId by rememberSaveable(workout.id) { mutableStateOf<String?>(null) }
    var editingEffort by rememberSaveable(workout.id) { mutableStateOf<String?>(null) }
    var addingEffortId by rememberSaveable(workout.id) { mutableStateOf<String?>(null) }
    var groupExercise by rememberSaveable(workout.id) { mutableStateOf<String?>(null) }
    var groupId by rememberSaveable(workout.id) { mutableStateOf<String?>(null) }
    var addingExercise by rememberSaveable(workout.id) { mutableStateOf(false) }
    var askingPerLeg by rememberSaveable(workout.id) { mutableStateOf<String?>(null) }
    var removingEntry by rememberSaveable(workout.id) { mutableStateOf<String?>(null) }
    var linkingEntry by rememberSaveable(workout.id) { mutableStateOf<String?>(null) }
    var notice by rememberSaveable(workout.id) { mutableStateOf<String?>(null) }
    // An exercise to bring into view: one picked again, or one just added once it appears.
    var revealEntry by rememberSaveable(workout.id) { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(revealEntry, workout.exercises.map { it.id }) {
        val index = workout.exercises.indexOfFirst { it.id == revealEntry }
        if (index >= 0) {
            // The summary and the note come first.
            listState.animateScrollToItem(index + 2)
            revealEntry = null
        }
    }
    fun addForgotten(exerciseId: String, perLeg: Boolean?) {
        val entryId = newId()
        notice = null
        env.runner.run(Action.AddWorkoutExercise(workout.id, entryId, exerciseId, perLeg), onError = { notice = it }) {
            revealEntry = entryId
            // The point of adding it here is to log what was done, so its first set or effort opens right away.
            if (env.exercise(exerciseId)?.measured == true) addingEffortId = newId() else addingSetId = newId()
            editingExercise = entryId
            editingSet = null
            editingEffort = null
        }
    }
    val drafts = rememberNoteDrafts(workout.id)
    val dirtyNotes = drafts.dirty(workout)
    // Route to open after the unsaved-notes question, or LEAVE_BACK_ROUTE to go back.
    var leaving by rememberSaveable(workout.id) { mutableStateOf<String?>(null) }
    fun leave(target: String) {
        when {
            dirtyNotes.isNotEmpty() -> leaving = target
            target == LEAVE_BACK_ROUTE -> onBack()
            else -> onNavigate(target)
        }
    }
    BackHandler(enabled = dirtyNotes.isNotEmpty() && leaving == null) { leaving = LEAVE_BACK_ROUTE }
    ScreenScaffold(title = workout.name, subtitle = formatDate(workout.startedAt), onBack = { leave(LEAVE_BACK_ROUTE) }) {
        LazyBody(state = listState) {
            item(key = "summary") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Column(Modifier.semantics(mergeDescendants = true) {}) {
                        // An extra workout says it is outside the plan in its week line below.
                        if (!workout.extra) Text(workout.phase.title, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            formatTime(workout.startedAt) + (workout.finishedAt?.let { "–${formatTime(it)}" } ?: "") +
                                " · ${setsSummary(workout)}",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    // Duration, working sets and exercises at a glance.
                    val minutes = workout.finishedAt?.let { ((it - workout.startedAt) / 60_000).toInt() }
                    val working = workout.exercises.sumOf { it.workingCount() }
                    StatTiles(Modifier.padding(vertical = 8.dp)) { tile ->
                        if (minutes != null) StatTile("$minutes", "Minutes", tile, spoken = "$minutes minutes")
                        StatTile("$working", "Working sets", tile, emphasized = true,
                            spoken = "$working working sets")
                        StatTile("${workout.exercises.size}", "Exercises", tile,
                            spoken = "${workout.exercises.size} exercises")
                    }
                    WeekCredit(env, workout)
                    // A finished workout can seed a library routine; the workout itself never changes.
                    if (workout.finishedAt != null && workout.exercises.isNotEmpty()) {
                        val full = env.state.routines.size >= MAX_ROUTINES
                        SecondaryButton(onClick = { leave(Routes.routineFrom(workout.id)) },
                            enabled = !full && !env.runner.busy, icon = R.drawable.ic_library,
                            modifier = Modifier.testTag("save-as-routine")) { Text("Save as routine") }
                        if (full) Text(
                            "Library full at $MAX_ROUTINES routines. Delete one to save another.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            item(key = "workout-note") { WorkoutNote(env, workout, drafts) }
            items(workout.exercises, key = { "exercise/${it.id}" }) { we ->
                val measured = we.exercise.measured
                var noteOpen by rememberSaveable(we.id) { mutableStateOf(false) }
                // A superset or circuit opens with one quiet header: who, the rounds done, the rest after each.
                workout.circuitOf(we.id)?.takeIf { it.memberIds.first() == we.id }?.let { circuit ->
                    Text(
                        circuitLine(workout, we)?.let { line ->
                            "${circuit.noun} · " + line.substringAfter(" · ")
                        }.orEmpty(),
                        style = MaterialTheme.typography.labelLarge,
                        color = accentText(),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp)
                            .clickable(enabled = !env.runner.busy, role = Role.Button,
                                onClickLabel = "${circuit.noun} options") { linkingEntry = we.id }
                            .wrapContentHeight(Alignment.CenterVertically)
                            .testTag("history-circuit-${circuit.id}")
                    )
                }
                // Each exercise is a card: header, its sets, its note.
                ChartCard(Modifier.padding(top = 4.dp)) {
                    HistoryExerciseHeader(
                        workout, we,
                        busy = env.runner.busy,
                        onOpenHistory = { leave(Routes.exerciseHistory(we.exercise)) },
                        onAddMissed = {
                            if (measured) {
                                addingEffortId = newId()
                                editingEffort = null
                            } else {
                                addingSetId = newId()
                                editingSet = null
                            }
                            editingExercise = we.id
                        },
                        onAddNote = { noteOpen = true },
                        circuitLabel = workout.circuitOf(we.id)?.let { "${it.noun} options" }
                            ?: "Superset with…".takeIf { workout.canLink(we) },
                        onCircuit = { linkingEntry = we.id },
                        // Only exercises added to this workout can be taken out; planned ones keep their target.
                        onRemove = if (we.optional && workout.exercises.size > 1) {
                            { removingEntry = we.id }
                        } else null
                    )
                    if (measured) {
                        HistoryEffortTable(we, onEdit = {
                            addingEffortId = null
                            editingExercise = we.id
                            editingEffort = it.id
                        })
                    } else {
                        HistorySetTable(we, onEdit = {
                            addingSetId = null
                            editingExercise = we.id
                            editingSet = it.id
                        }, onGroup = {
                            groupExercise = we.id
                            groupId = it
                        })
                    }
                    HistoryExerciseNote(env, workout.id, we, drafts, noteOpen) { noteOpen = it }
                }
            }
            item(key = "add-exercise") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 8.dp)) {
                    notice?.let { NoticeLine(it) { notice = null } }
                    SecondaryButton(
                        onClick = { addingExercise = true },
                        enabled = !env.runner.busy,
                        icon = R.drawable.ic_plus,
                        modifier = Modifier.fillMaxWidth().testTag("history-add-exercise")
                    ) { Text("Add forgotten exercise", modifier = Modifier.weight(1f)) }
                    if (!workout.extra) Text(
                        "Never changes the plan or this workout's week.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
    if (addingExercise) ExerciseLibraryPicker(
        env,
        onDismiss = { addingExercise = false },
        title = "Add forgotten exercise",
        marked = workout.exercises.map { it.exercise.id }.toSet()
    ) { exercise ->
        addingExercise = false
        val existing = workout.exercises.find { it.exercise.id == exercise.id }
        when {
            existing != null -> {
                notice = "${existing.exercise.name} is already in this workout. " +
                    "Add its missed ${effortNoun(existing.exercise.measure)}s there."
                revealEntry = existing.id
            }
            env.state.asksPerLeg(exercise) -> askingPerLeg = exercise.id
            else -> addForgotten(exercise.id, null)
        }
    }
    askingPerLeg?.let { id ->
        PerLegQuestionDialog(env.exercise(id)?.name ?: id, onDismiss = { askingPerLeg = null }) { perLeg ->
            askingPerLeg = null
            addForgotten(id, perLeg)
        }
    }
    workout.exercises.find { it.id == removingEntry }?.let { entry ->
        RemoveEntryDialog(env, workout, entry, onDismiss = { removingEntry = null })
    }
    // A correction of this workout only: nothing logged changes, and no rest starts or stops.
    workout.exercises.find { it.id == linkingEntry }?.let { entry ->
        CircuitDialog(env, workout, entry, onDismiss = { linkingEntry = null })
    }
    val target = leaving
    if (target != null) {
        UnsavedNotesDialog(
            env, workout, drafts, dirtyNotes,
            onKeepEditing = { leaving = null },
            onProceed = {
                leaving = null
                if (target == LEAVE_BACK_ROUTE) onBack() else onNavigate(target)
            }
        )
    }
    val groupOwner = workout.exercises.find { it.id == groupExercise }
    val openedGroup = groupId
    if (groupOwner != null && openedGroup != null) {
        GroupDialog(env, workout, groupOwner, openedGroup, onDismiss = { groupExercise = null; groupId = null })
    }
    val we = workout.exercises.find { it.id == editingExercise }
    if (we != null && !we.exercise.measured && (editingSet != null || addingSetId != null)) {
        val set = we.sets.find { it.id == editingSet }
        if (set != null || addingSetId != null) {
            SetEditDialog(
                env, workout.id, we, set,
                newSetTime = workout.finishedAt ?: env.clock(),
                newSetId = addingSetId,
                onDismiss = { editingSet = null; editingExercise = null; addingSetId = null }
            )
        }
    }
    if (we != null && we.exercise.measured && (editingEffort != null || addingEffortId != null)) {
        val effort = we.efforts.find { it.id == editingEffort }
        if (effort != null || addingEffortId != null) {
            // A correction: it never starts a rest or the stopwatch, and a missed effort is dated with the workout.
            EffortEditDialog(
                env, workout.id, we, effort,
                newEffortTime = workout.finishedAt ?: env.clock(),
                newEffortId = addingEffortId,
                onDismiss = { editingEffort = null; editingExercise = null; addingEffortId = null }
            )
        }
    }
}

/**
 * An exercise's header in a finished workout: tapping it opens the exercise's history. Corrections that add to it
 * (a missed set or effort, a note) and taking an added exercise out sit in its options menu.
 */
@Composable
private fun HistoryExerciseHeader(
    workout: Workout,
    we: WorkoutExercise,
    busy: Boolean,
    onOpenHistory: () -> Unit,
    onAddMissed: () -> Unit,
    onAddNote: () -> Unit,
    onRemove: (() -> Unit)?,
    circuitLabel: String? = null,
    onCircuit: () -> Unit = {}
) {
    val name = we.exercise.name
    val loading = recordedLoadingDescription(we)
    val target = historyTargetText(workout, we)
    var menu by rememberSaveable(we.id) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = 56.dp)
                .clickable(onClickLabel = "Open exercise history", onClick = onOpenHistory)
                .clearAndSetSemantics {
                    heading()
                    contentDescription = "$name, $loading, $target"
                }
                .testTag("history-exercise-${we.id}")
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OrderBadge(workout.exercises.indexOf(we) + 1, met = we.goalMet())
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                Text(loading, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(target, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // At large text the name needs the room; the whole header still opens the history.
            if (LocalDensity.current.fontScale <= 1.3f) Chevron()
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.testTag("history-options-${we.id}")) {
                RebuildIcon(R.drawable.ic_ellipsis_vertical, contentDescription = "Options for $name",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                val missed = "Add missed ${effortNoun(we.exercise.measure)}"
                DropdownMenuItem(
                    text = { Text(missed) },
                    onClick = { menu = false; onAddMissed() },
                    enabled = !busy,
                    leadingIcon = { RebuildIcon(R.drawable.ic_plus, contentDescription = null) },
                    modifier = Modifier.semantics { contentDescription = "$missed for $name" }
                )
                if (we.notes.isBlank()) DropdownMenuItem(
                    text = { Text("Add exercise note") },
                    onClick = { menu = false; onAddNote() },
                    leadingIcon = { RebuildIcon(R.drawable.ic_notebook_pen, contentDescription = null) },
                    modifier = Modifier.testTag("edit-exercise-note")
                        .semantics { contentDescription = "Add exercise note for $name" }
                )
                if (circuitLabel != null) DropdownMenuItem(
                    text = { Text(circuitLabel) },
                    onClick = { menu = false; onCircuit() },
                    enabled = !busy,
                    leadingIcon = { RebuildIcon(R.drawable.ic_plus, contentDescription = null) },
                    modifier = Modifier.testTag("history-circuit-${we.id}")
                        .semantics { contentDescription = "$circuitLabel, $name" }
                )
                if (onRemove != null) DropdownMenuItem(
                    text = { Text("Remove from this workout") },
                    onClick = { menu = false; onRemove() },
                    enabled = !busy,
                    leadingIcon = { RebuildIcon(R.drawable.ic_x, contentDescription = null) },
                    modifier = Modifier.testTag("history-remove-${we.id}")
                        .semantics { contentDescription = "Remove $name from this workout" }
                )
            }
        }
    }
}

/**
 * A finished exercise's note: shown only when there is one, with its own Edit. The field opens from the options
 * menu's Add exercise note, from Edit, or while a draft is unsaved; it saves and cancels like the workout's note.
 */
@Composable
private fun HistoryExerciseNote(
    env: AppEnv,
    workoutId: String,
    we: WorkoutExercise,
    drafts: NoteDrafts,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit
) {
    val note = drafts.text(we.id, we.notes)
    var error by rememberSaveable(we.id) { mutableStateOf<String?>(null) }
    val focus = remember(we.id) { FocusRequester() }
    if (!open && note == we.notes) {
        if (note.isBlank()) return
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(top = 4.dp).semantics(mergeDescendants = true) {}) {
                Text("Note", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(note, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("exercise-note-content"))
            }
            IconButton(onClick = { onOpenChange(true) }, modifier = Modifier.testTag("edit-exercise-note")) {
                RebuildIcon(R.drawable.ic_pencil, contentDescription = "Edit exercise note for ${we.exercise.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        InputField(
            value = note,
            onValueChange = {
                onOpenChange(true)
                drafts.edit(we.id, we.notes, limitUserText(it, MAX_NOTE_CHARS))
            },
            label = "Exercise note",
            singleLine = false,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .testTag("exercise-note")
        )
        LaunchedEffect(open) { if (open) focus.requestFocus() }
        ErrorText(error)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton(
                onClick = {
                    error = null
                    env.runner.run(Action.ExerciseNote(workoutId, we.id, note), onError = { error = it }) {
                        drafts.clear(we.id)
                        onOpenChange(false)
                    }
                },
                enabled = note != we.notes && !env.runner.looksBusy()
            ) { Text("Save note") }
            SecondaryButton(
                onClick = { drafts.clear(we.id); error = null; onOpenChange(false) },
                enabled = !env.runner.busy
            ) { Text("Cancel note edit") }
        }
    }
}

/** Read-first workout note: saved text with Add/Edit; the field opens on request or while a draft is unsaved. */
@Composable
private fun WorkoutNote(env: AppEnv, workout: Workout, drafts: NoteDrafts) {
    val note = drafts.text(WORKOUT_NOTE_KEY, workout.notes)
    var error by rememberSaveable(workout.id) { mutableStateOf<String?>(null) }
    var open by rememberSaveable(workout.id) { mutableStateOf(false) }
    var focusPending by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    fun startEditing() {
        open = true
        focusPending = true
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (open || note != workout.notes) {
            InputField(
                value = note,
                onValueChange = { drafts.edit(WORKOUT_NOTE_KEY, workout.notes, limitUserText(it, MAX_NOTE_CHARS)) },
                label = "Workout note",
                singleLine = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .testTag("workout-note")
            )
            ErrorText(error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(
                    onClick = {
                        error = null
                        env.runner.run(Action.WorkoutNote(workout.id, note), onError = { error = it }) {
                            drafts.clear(WORKOUT_NOTE_KEY)
                            open = false
                        }
                    },
                    enabled = note != workout.notes && !env.runner.looksBusy()
                ) { Text("Save note") }
                SecondaryButton(
                    onClick = {
                        drafts.clear(WORKOUT_NOTE_KEY)
                        error = null
                        open = false
                    },
                    enabled = !env.runner.busy
                ) { Text("Cancel") }
            }
            LaunchedEffect(focusPending) {
                if (focusPending) {
                    focus.requestFocus()
                    focusPending = false
                }
            }
        } else if (workout.notes.isNotBlank()) {
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text("Workout note", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(workout.notes, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("workout-note-text"))
            }
            SecondaryButton(onClick = { startEditing() }, icon = R.drawable.ic_pencil) { Text("Edit workout note") }
        } else {
            SecondaryButton(onClick = { startEditing() }, icon = R.drawable.ic_notebook_pen) { Text("Add workout note") }
        }
    }
}

private fun workingSetsLabel(count: Int) = "$count working ${if (count == 1) "set" else "sets"}"

/**
 * "3 working sets". A workout with only warm-ups also says how many, so its saved work never looks empty. Timed,
 * distance and cardio work is counted on its own ("3 working sets, 2 timed sets, 1 cardio effort"), never as sets.
 */
private fun setsSummary(workout: Workout): String {
    val working = workout.workingSetCount()
    val warmups = workout.warmupSetCount()
    val efforts = effortCounts(workout)
    if (efforts.isNotEmpty()) {
        return (listOfNotNull(working.takeIf { it > 0 }?.let(::workingSetsLabel)) + efforts).joinToString(", ")
    }
    return workingSetsLabel(working) + if (working == 0 && warmups > 0) ", ${countLabel(warmups, "warm-up set")}" else ""
}

/**
 * A finished exercise's sets in the order logged, styled like the workout ledger: W or the working-set number,
 * the load in the unit that set was recorded in, then RIR. A drop or rest-pause set is one numbered row with its
 * stages. Every row opens its correction.
 */
@Composable
private fun HistorySetTable(we: WorkoutExercise, onEdit: (LoggedSet) -> Unit, onGroup: (String) -> Unit) {
    val workingDone = we.workingCount()
    val warmups = we.sets.count { it.warmup }
    val inProgress = we.openGroup() != null
    Text(
        "Working sets: $workingDone" + (we.targetSets?.let { " of $it" } ?: "") +
            (if (inProgress) " · 1 in progress" else "") +
            if (warmups > 0) " · $warmups warm-up (not counted)" else "",
        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
        modifier = Modifier.testTag("working-count")
    )
    if (we.upperSets != null && workingDone > we.upperSets) {
        Text(
            "Above the advisory upper of ${we.upperSets}.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
    }
    if (we.sets.isEmpty()) {
        Text("No sets logged yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val entries = we.workEntries()
    val groupEntries = entries.filterIsInstance<WorkEntry.Group>().associateBy { it.group.id }
    Column {
        var workingIndex = 0
        var first = true
        we.sets.forEach { set ->
            val group = set.groupId?.let(groupEntries::get)
            // A group is one row, at the position of its first stage.
            if (group != null && group.stages.first().id != set.id) return@forEach
            first = false
            if (!set.warmup) workingIndex++
            val label = if (set.warmup) "Warm-up" else "Set $workingIndex"
            val extra = !set.warmup && we.targetSets?.let { workingIndex > it } == true
            if (group != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(onClickLabel = "Edit $label") { onGroup(group.group.id) }
                        .semantics(mergeDescendants = true) {
                            contentDescription = groupDescription(label, group, we.exercise) + if (extra) " Extra set." else ""
                        }
                        .testTag("group-row")
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("$workingIndex", style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(28.dp).clearAndSetSemantics { hideFromAccessibility() })
                    SetWithFollowUps(group, we.exercise, muted = false, modifier = Modifier.weight(1f),
                        note = if (extra) " · extra" else "")
                    LoggedRowEditMark()
                }
                return@forEach
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable(onClickLabel = "Edit $label") { onEdit(set) }
                    .semantics(mergeDescendants = true) { contentDescription = "$label: ${setText(set, we.exercise).spokenUnits()}" }
                    .testTag("set-row")
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    if (set.warmup) "W" else "$workingIndex",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(28.dp).clearAndSetSemantics { hideFromAccessibility() }
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        loadRepsText(set, we.exercise),
                        style = if (set.warmup) MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum") else ledgerValueStyle(),
                        fontWeight = if (set.warmup) FontWeight.Normal else FontWeight.Bold,
                        color = if (set.warmup) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        rirShort(set) + if (set.warmup) " · warm-up" else if (extra) " · extra" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LoggedRowEditMark()
            }
        }
    }
}

/** Lazy screen body with the same padding as [ScrollBody], for long lists without nested scrolling. */
@Composable
internal fun ColumnScope.LazyBody(
    spacing: Dp = 12.dp,
    state: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit
) {
    val under = rememberUnderHeader()
    val underBottom = rememberUnderBottom()
    val bottomReached = LocalBottomReached.current
    val bottomActive = LocalBottomPageActive.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    under.scrolled = remember(state) { { state.canScrollBackward } }
    BindBottomFade(underBottom, bottomActive, rememberLazyBottomFade(state))
    ProvideUnderHeaderBringIntoView(under, underBottom) { inside -> LazyColumn(
        modifier
            .weight(1f)
            .yieldsToFixedControls()
            .reachUnderHeader(under)
            .then(if (bottomReached) Modifier else Modifier.reachUnderBottom(underBottom))
            .readableWidth(),
        state = state,
        contentPadding = remember(under, underBottom, density) {
            UnderHeaderPadding(PaddingValues(horizontal = 20.dp, vertical = 8.dp), under, density, underBottom)
        },
        verticalArrangement = Arrangement.spacedBy(spacing)
    ) { InsideScope(this, inside).content() } }
}

private const val LEAVE_BACK_ROUTE = "__back__"

/** One finished session of an exercise in one unit: its working entries in logged order, warm-ups excluded. */
internal data class HistorySession(val workout: Workout, val entries: List<WorkEntry>, val perLeg: Boolean = false) {
    /** Each working set's main set, the values the charts plot; a drop is part of its set and never plotted itself. */
    val sets: List<LoggedSet> get() = entries.filter { it.counted }.map { it.mainSet }
    /** Sets with drops or rest-pause stages, listed with every stage below the charts. */
    val groups: List<WorkEntry.Group> get() = entries.filterIsInstance<WorkEntry.Group>()
}

internal fun historySessions(workouts: List<Workout>, identity: Identity, unit: LoadUnit): List<HistorySession> =
    workouts.filter { it.finishedAt != null }.sortedBy { it.startedAt }.flatMap { workout ->
        workout.exercises.filter { it.exercise.identity() == identity }
            .map { HistorySession(workout, it.workEntries().filter { entry -> entry.unit == unit }, it.perLeg) }
    }.filter { it.entries.isNotEmpty() }

private fun entryText(entry: WorkEntry, exercise: Exercise): String = when (entry) {
    is WorkEntry.Single -> setText(entry.set, exercise)
    is WorkEntry.Group -> groupText(entry, exercise)
}

@Composable
internal fun ExerciseHistoryScreen(
    env: AppEnv,
    exerciseId: String,
    loading: LoadingType,
    perDumbbell: Boolean,
    onBack: () -> Unit,
    onOpenWorkout: (String) -> Unit = {}
) {
    val identity = Identity(exerciseId, loading, perDumbbell)
    val exercise = env.state.workouts.asSequence().flatMap { it.exercises.asSequence() }
        .map { it.exercise }.lastOrNull { it.identity() == identity }
        ?: env.exercise(exerciseId)?.takeIf { it.identity() == identity }
        ?: Exercise(exerciseId, exerciseId, loading, perDumbbell)
    // An exercise's measure never changes, so its history is either sets of reps or efforts, never both.
    if (exercise.measured) {
        MeasuredExerciseHistory(env, identity, exercise, onBack)
        return
    }
    val recordedUnits = env.state.workouts.filter { it.finishedAt != null }
        .flatMap { it.exercises }.filter { it.exercise.identity() == identity }
        .flatMap { it.workEntries() }.filter { it.counted }.map { it.unit }.distinct()
    var unit by rememberSaveable(identity) { mutableStateOf(recordedUnits.singleOrNull() ?: LoadUnit.KG) }
    val sessions = historySessions(env.state.workouts, identity, unit)

    ScreenScaffold(title = exercise.name, subtitle = loadingDescription(exercise, unit), onBack = onBack) {
        // Each unit is its own series; the choice appears only when more than one was recorded.
        if (recordedUnits.size > 1) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                LoadUnitSelector(unit, recordedUnits.sortedBy { it.ordinal }) { unit = it }
            }
        }
        LazyBody {
            if (sessions.isEmpty()) {
                item(key = "empty") { Text("No working sets logged yet.") }
                return@LazyBody
            }
            item(key = "latest") {
                val latest = sessions.last()
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .semantics(mergeDescendants = true) {}
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Latest · ${formatDate(latest.workout.startedAt)}", style = MaterialTheme.typography.labelLarge,
                            color = accentText(), modifier = Modifier.weight(1f))
                        Text(countLabel(sessions.size, "workout"), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    latest.entries.forEach { HistoryEntryLines(it, exercise, prominent = true) }
                }
            }
            // Stages aren't separate sets, so charts plot normal working sets only; groups are listed below.
            val charted = sessions.filter { it.sets.isNotEmpty() }
            val perLeg = charted.map { it.perLeg }
            val perLegNote = when {
                perLeg.all { it } -> " (per leg)"
                perLeg.any { it } -> " (per leg in ${perLeg.count { it }} of ${perLeg.size} sessions)"
                else -> ""
            }
            // Loaded sets are read through the top set chart and the records (same reps, then and now); without a load
            // (bodyweight, or assisted, where heaviest means nothing) the reps themselves are the chart.
            val loaded = recordSets(env.state.workouts, unit) { it.exercise.identity() == identity }
            // Heaviest only means hardest for an external load: assisted sets (where more help is easier) and bodyweight
            // get the reps chart instead, as Records leave them out too.
            if (loaded.isNotEmpty()) item(key = "top-set-chart") { TopSetChart(charted, unit, exercise, localDateOf(env.clock())) }
            if (loaded.isEmpty() && charted.isNotEmpty()) item(key = "reps-chart") {
                SetChart(
                    "Reps$perLegNote",
                    charted.map { s -> s.sets.map { it.reps.toDouble() } },
                    charted.map { it.workout.startedAt },
                    readFormat = { countLabel(it.toInt(), "rep") }
                )
            }
            val records = repRecords(env.state.workouts, unit) { it.exercise.identity() == identity }
            // Each record set in the last four weeks says what that rep count stood at before: progress at the same reps,
            // in words, with no estimate and no chart to learn.
            val fourWeeksAgo = repComparisons(loaded, localDateOf(env.clock()).minusWeeks(4)).associateBy { it.reps }
            if (records.isNotEmpty()) item(key = "records") {
                RecordsSection(records, unit, exercise, was = { recordWas(it, fourWeeksAgo[it.reps], exercise) }) {
                    onOpenWorkout(it.id)
                }
            }
            item(key = "sessions-header") { SectionHeader("All sessions") }
            // When only some sessions counted reps per leg, each of those says so; reps are never converted.
            val mixedPerLeg = sessions.any { it.perLeg } && !sessions.all { it.perLeg }
            itemsIndexed(sessions.asReversed()) { i, s ->
                // Large text has no room for the date beside the sets: it goes above them, and the sets get the full width.
                val stacked = LocalDensity.current.fontScale > 1.3f
                // Merged on the card itself, so a sliver of its edge still reads as the session.
                Column(Modifier.groupedRow(i, sessions.lastIndex).semantics(mergeDescendants = true) {}) {
                    val date = @Composable { modifier: Modifier ->
                        Text(formatDate(s.workout.startedAt), style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
                    }
                    val sets = @Composable { modifier: Modifier ->
                        Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            s.entries.forEach { HistoryEntryLines(it, exercise, prominent = false) }
                            if (mixedPerLeg && s.perLeg) {
                                Text("Reps per leg", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (stacked) Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        date(Modifier)
                        sets(Modifier.fillMaxWidth())
                    } else Row(
                        Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        date(Modifier.weight(0.8f))
                        sets(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * One working set as history shows it: the load and reps in numerals, its RIR as a quiet tag at the end instead of
 * "@ 0 RIR" inline, and each drop or pause on its own indented line beneath, so a set with drops reads as one set.
 * Spoken as the full line ("72.5 kg × 6 @ 0 RIR, drop 64 kg × 3 @ 0 RIR").
 */
@Composable
private fun HistoryEntryLines(entry: WorkEntry, exercise: Exercise, prominent: Boolean) {
    val (main, after, method) = when (entry) {
        is WorkEntry.Single -> Triple(entry.set, emptyList(), null)
        is WorkEntry.Group -> Triple(entry.mainSet, entry.followUps, entry.group.method)
    }
    val valueStyle = if (prominent) ledgerValueStyle()
        else MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum")
    val followStyle = if (prominent) MaterialTheme.typography.titleMedium.copy(fontFamily = Numerals, fontFeatureSettings = "tnum")
        else MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = accentText()
    val stacked = LocalDensity.current.fontScale > 1.3f
    Column(
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = entryText(entry, exercise).spokenUnits() },
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // One line, shrinking a little if it must: "32.5 kg/DB × 7" never breaks apart at its "×".
            FitText(loadRepsText(main, exercise), style = valueStyle, modifier = Modifier.weight(1f))
            RirTag(main)
        }
        after.forEach { stage ->
            val followLine = buildAnnotatedString {
                withStyle(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold)) {
                    append("↳ ${followUpLabel(requireNotNull(method))} ")
                }
                append(followUpText(stage, main, exercise))
            }
            if (stacked) {
                Column(Modifier.padding(top = 2.dp)) {
                    FitText(followLine, style = followStyle)
                    if (stage.rir != null) Text(rirShort(stage), style = MaterialTheme.typography.bodySmall,
                        color = muted, modifier = Modifier.padding(start = 14.dp))
                }
            } else {
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    FitText(followLine, style = followStyle, modifier = Modifier.weight(1f))
                    RirTag(stage)
                }
            }
        }
        if (entry is WorkEntry.Group && entry.open) {
            Text("In progress", style = MaterialTheme.typography.labelMedium, color = muted)
        }
    }
}

@Composable
private fun RirTag(set: LoggedSet) {
    val rir = set.rir ?: return
    Text("${formatKg(rir)} RIR", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp))
}

/** One plotted load in its unit: "5 plates", "42.5 kg/DB", "95 lb". */
internal fun chartLoadText(value: Double, unit: LoadUnit, exercise: Exercise): String = when {
    unit == LoadUnit.PLATES -> countLabel(value.toInt(), "plate")
    exercise.perDumbbell -> "${formatKg(value)} ${unit.massSymbol()}/DB"
    else -> "${formatKg(value)} ${unit.massSymbol()}"
}

/** "Weight · kg per dumbbell", "Load · plates per stack": a load chart's title in the unit it plots. */
internal fun loadChartTitle(exercise: Exercise, unit: LoadUnit): String {
    val symbol = unit.massSymbol()
    val kgUnit = if (unit == LoadUnit.PLATES) "plates per stack" else when (exercise.loading) {
        LoadingType.EXTERNAL -> if (exercise.perDumbbell) "$symbol per dumbbell" else symbol
        LoadingType.BODYWEIGHT -> symbol
        LoadingType.ASSISTANCE -> "assistance $symbol (lower is harder)"
    }
    return "${if (unit == LoadUnit.PLATES) "Load" else "Weight"} · $kgUnit"
}

/**
 * Dots for every logged value, one column per session, labelled with [format]. Text list below is the equivalent.
 * Touching it selects a session: a guide marks its column and the readout above lists what was done that day.
 */
@Composable
internal fun SetChart(
    title: String,
    sessions: List<List<Double>>,
    dates: List<Long>,
    format: (Double) -> String = ::formatKg,
    modifier: Modifier = Modifier,
    /** The readout's form of a value, with its unit ("42.5 kg/DB", "12 reps"); the axis keeps [format]. */
    readFormat: (Double) -> String = format
) {
    val values = sessions.flatten()
    if (values.isEmpty()) return
    val firstDate = dates.first()
    val lastDate = dates.last()
    val min = values.min()
    val max = values.max()
    val flat = max <= min
    val span = if (flat) 1.0 else max - min
    val color = accentText()
    // The wash under the line belongs with the line: full signal amber, not the softened dark fill.
    val fill = SignalAmber
    val faint = MaterialTheme.colorScheme.onSurfaceVariant
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLowest
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    val guide = MaterialTheme.colorScheme.outline
    val describe = "$title chart: ${sessions.size} sessions, values from ${format(min)} to " +
        "${format(max)}, ${formatDate(firstDate)} to ${formatDate(lastDate)}. Latest session: ${sessions.last().joinToString { format(it) }}."
    // Taller with larger text so scaled axis labels keep their room beside the plot.
    val chartHeight = 160.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.25f)
    val axisStyle = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    // The plot is inset by half a label's line height, so each axis label is centred on its gridline.
    val density = LocalDensity.current
    val inset = with(density) { axisStyle.lineHeight.toDp() } / 2
    val selection = rememberChartSelection(sessions to dates)
    val drawIn = rememberDrawIn(sessions to dates)
    val shown = selection.value ?: sessions.lastIndex
    val readValue = sessionText(sessions[shown], readFormat)
    val readDetail = "${formatDate(dates[shown])} · ${countLabel(sessions[shown].size, "set")}"
    val xs = remember(sessions.size, inset) {
        { width: Int ->
            val pad = with(density) { inset.toPx() }
            val w = width - pad * 2
            List(sessions.size) { i -> pad + if (sessions.size > 1) w / (sessions.size - 1) * i else w / 2 }
        }
    }
    ChartCard(modifier) {
        Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        ChartReadout(readValue, readDetail, touched = selection.value != null || sessions.size < 2)
        Row {
            Column(
                Modifier
                    .height(chartHeight)
                    .padding(end = 8.dp)
                    .clearAndSetSemantics { hideFromAccessibility() },
                verticalArrangement = if (flat) Arrangement.Center else Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text(format(max), style = axisStyle, color = axisColor)
                // A midline label only when it is a value someone could log, never "9.5 reps".
                val mid = (min + max) / 2.0
                if (!flat && mid == kotlin.math.round(mid)) Text(format(mid), style = axisStyle, color = axisColor)
                else if (!flat) Text("", style = axisStyle)
                if (!flat) Text(format(min), style = axisStyle, color = axisColor)
            }
            Canvas(
                Modifier
                    .weight(1f)
                    .height(chartHeight)
                    .chartSemantics(describe, sessions.size, selection.value, "$readValue, $readDetail") { selection.value = it }
                    .chartTouch(sessions.size, xs) { selection.value = it }
                    .then(drawIn.modifier)
                    .testTag("set-chart-plot")
            ) {
                val pad = inset.toPx()
                val h = size.height - pad * 2
                val w = size.width - pad * 2
                listOf(0f, 0.5f, 1f).forEach { f ->
                    val y = pad + h * f
                    drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                }
                val step = if (sessions.size > 1) w / (sessions.size - 1) else 0f
                fun xOf(i: Int) = pad + if (sessions.size > 1) step * i else w / 2
                fun yOf(v: Double) = pad + if (flat) h / 2 else h * (1f - ((v - min) / span).toFloat())
                selection.value?.let { i -> drawLine(guide, Offset(xOf(i), 0f), Offset(xOf(i), size.height), strokeWidth = 1.dp.toPx()) }
                // Each session's other sets are faint dots; its best set carries a smooth line with a soft wash beneath.
                drawnIn(drawIn.fraction(touched = selection.value != null)) {
                    sessions.forEachIndexed { i, set ->
                        val top = set.maxOrNull()
                        set.forEach { v -> if (v != top) drawCircle(faint.copy(alpha = 0.45f), radius = 3.dp.toPx(), center = Offset(xOf(i), yOf(v))) }
                    }
                    val tops = sessions.mapIndexedNotNull { i, set -> set.maxOrNull()?.let { Offset(xOf(i), yOf(it)) } }
                    if (tops.size > 1) {
                        // Straight segments: sets are discrete, and a curve would invent values between sessions.
                        fun line() = Path().apply { moveTo(tops.first().x, tops.first().y); tops.drop(1).forEach { lineTo(it.x, it.y) } }
                        val area = line().apply { lineTo(tops.last().x, size.height); lineTo(tops.first().x, size.height); close() }
                        drawPath(area, Brush.verticalGradient(listOf(fill.copy(alpha = 0.35f), fill.copy(alpha = 0f))))
                        drawPath(line(), color, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                    tops.forEach { drawCircle(color, radius = 2.5.dp.toPx(), center = it) }
                    val at = selection.value ?: sessions.lastIndex
                    tops.getOrNull(at)?.let { c ->
                        drawCircle(cardColor, radius = 7.dp.toPx(), center = c)
                        drawCircle(color, radius = 7.dp.toPx(), center = c, style = Stroke(width = 3.dp.toPx()))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "From ${formatDate(firstDate)} to ${formatDate(lastDate)}" }, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDate(firstDate), style = axisStyle, color = axisColor)
            if (sessions.size > 1) Text(formatDate(lastDate), style = axisStyle, color = axisColor)
        }
    }
}
