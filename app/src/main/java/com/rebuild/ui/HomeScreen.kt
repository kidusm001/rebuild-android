package com.rebuild.ui

import com.rebuild.domain.circuitOf
import com.rebuild.domain.noun
import com.rebuild.domain.plannedCircuits
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.remember
import androidx.compose.material3.IconButton
import androidx.compose.ui.platform.LocalContext
import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import com.rebuild.ui.theme.Motion
import com.rebuild.ui.theme.MotionCrossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import com.rebuild.ui.theme.FadeInOver
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rebuild.R
import com.rebuild.domain.Action
import com.rebuild.domain.Measure
import com.rebuild.domain.Phase
import com.rebuild.domain.scheduledRoutines
import com.rebuild.domain.RoutineStatus
import com.rebuild.domain.RoutineWeek
import com.rebuild.domain.TodayKind
import com.rebuild.domain.WeekChecklist
import com.rebuild.domain.Workout
import com.rebuild.domain.WorkoutExercise
import com.rebuild.domain.ScheduledRoutine
import com.rebuild.domain.backupDue
import com.rebuild.domain.localDateOf
import com.rebuild.domain.measureOf
import com.rebuild.domain.openGroup
import com.rebuild.domain.plannedExercises
import com.rebuild.domain.scheduledRoutine
import com.rebuild.domain.startLocalDate
import com.rebuild.domain.todayPlan
import com.rebuild.domain.weekChecklist
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Session cards list this many exercises; the rest wait behind "+N more". */
private const val SESSION_PREVIEW = 4

private val dayMonthFormat: DateTimeFormatter get() = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())

@Composable
internal fun HomeScreen(
    env: AppEnv,
    onOpenWorkout: () -> Unit,
    onNavigate: (String) -> Unit,
    /** Marks a start in flight, so the workout opens in the composition its state arrives in (see Navigator). */
    onStarting: (Boolean) -> Unit = {}
) {
    val state = env.state
    val phase = state.phase ?: return
    val now = env.clock()
    val today = weekdayOf(now)
    val date = localDateOf(now)
    val checklist = state.weekChecklist(date) ?: return
    val active = state.activeWorkout
    var startError by rememberSaveable { mutableStateOf<String?>(null) }
    // A start in flight: if it shows the busy look, Today keeps it while it is the layer leaving under the workout
    // (inert, frozen), so it never looks idle with an enabled Start while the workout comes in.
    var starting by remember { mutableStateOf(false) }
    var holdBusy by remember { mutableStateOf(false) }
    val busyNow = env.runner.looksBusy()
    if (starting && busyNow && !holdBusy) SideEffect { holdBusy = true }
    val layerActive = LocalLayerActive.current
    // The composition Today comes back on screen in (a pop, a tab switch, under a receipt): what changed while it was
    // hidden is simply there, as it would be on any screen opened fresh, not replayed as a change.
    val wasActive = remember { booleanArrayOf(layerActive) }
    val returning = layerActive && !wasActive[0]
    SideEffect { wasActive[0] = layerActive }
    // Back on screen (the workout left, or the start failed), Today is itself again.
    LaunchedEffect(layerActive) { if (layerActive) { starting = false; holdBusy = false } }
    fun failed(message: String) {
        startError = message
        starting = false
        holdBusy = false
        onStarting(false)
    }
    fun start(template: ScheduledRoutine) {
        startError = null
        if (env.runner.run(Action.StartWorkout(template.id, env.clock()), onError = ::failed)) {
            starting = true
            onStarting(true)
        }
    }

    fun startExtra() {
        startError = null
        if (env.runner.run(Action.StartExtraWorkout(env.clock()), onError = ::failed)) {
            starting = true
            onStarting(true)
        }
    }

    val heroes = remember { mutableStateMapOf<String, @Composable () -> Unit>() }
    var shownHero by remember { mutableStateOf("") }
    CompositionLocalProvider(LocalBusyHeld provides holdBusy) {
    ScreenScaffold(title = weekdayName(today), subtitle = "${dayMonthFormat.format(date)} · ${phaseShort(phase)}") {
        ScrollBody {
            // Sections sit 24dp apart: 16 here plus the section header's own 8 above its title.
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // The hero card is replaced in place by Fade in over (the old card stays opaque underneath while the
                // new one fades in on top) and its height changes by Expand or Collapse, so what's below moves
                // instead of jumping: on Start (hidden by the push), Discard, Finish and a new day.
                fun hero(key: String, card: @Composable () -> Unit): String {
                    heroes[key] = card
                    return key
                }
                val plan = if (active == null) state.todayPlan(date, checklist) else null
                val scheduled = plan?.scheduled
                val suggested = plan?.suggested
                // A day can hold several routines; each keeps its own Start in the week below.
                val todays = checklist.routines.filter { it.template.weekday == today }
                var featured: String? = null
                val heroKey = when {
                    active != null -> hero("active:${active.id}") { ActiveSessionCard(env, active, onResume = onOpenWorkout) }
                    plan == null -> hero("none") { }
                    plan.kind == TodayKind.SCHEDULED && scheduled != null -> {
                        featured = scheduled.id
                        // The header already names the day, so the card needs no "Scheduled for" line.
                        hero("scheduled:${scheduled.id}") {
                            ScheduledSessionCard(
                                env, scheduled, phase, reason = null, "start-scheduled",
                                status = checklist.statusOf(scheduled.id), onStart = { start(scheduled) }
                            )
                        }
                    }
                    plan.kind == TodayKind.NEXT_UNFINISHED && scheduled != null && suggested != null -> {
                        featured = suggested.id
                        hero("next:${suggested.id}") {
                            ScheduledSessionCard(
                                env, suggested, phase,
                                (if (todays.size > 1) "${weekdayName(today)}'s routines are" else "${scheduled.name} is") +
                                    " done this week · next unfinished",
                                "start-suggested", status = checklist.statusOf(suggested.id), onStart = { start(suggested) }
                            )
                        }
                    }
                    plan.kind == TodayKind.WEEK_COMPLETE -> hero("week-complete") {
                        NoteCard(
                            "Week complete",
                            "All ${checklist.routines.size} workouts done this week.",
                            Modifier.testTag("week-complete")
                        )
                    }
                    // A split started after its last day this week: its first workout, offered, never required.
                    plan.kind == TodayKind.REST && checklist.routines.isEmpty() && suggested != null -> {
                        featured = suggested.id
                        hero("first:${suggested.id}") {
                            ScheduledSessionCard(
                                env, suggested, phase,
                                "Your plan's first workout · optional today, or wait for ${weekdayName(suggested.weekday)}",
                                "start-suggested", status = checklist.statusOf(suggested.id), onStart = { start(suggested) }
                            )
                        }
                    }
                    plan.kind == TodayKind.NEXT_UNFINISHED && scheduled != null -> hero("done-this-week") {
                        NoteCard("Done this week", (if (todays.size > 1) "${weekdayName(today)}'s routines are"
                            else "${scheduled.name} is") + " already done this week.")
                    }
                    else -> hero("rest-day") {
                        NoteCard(
                            "Rest day",
                            "Nothing scheduled for ${weekdayName(today)}."
                        )
                    }
                }
                SideEffect { heroes.keys.retainAll(setOf(heroKey, shownHero)); shownHero = heroKey }
                FadeInOver(heroKey, instant = returning, label = "today-hero") { key -> heroes[key]?.invoke() }
                // The sections below come in another order with a workout in progress. Changing between the two (a
                // finish or a discard here) crossfades them while their height follows the hero's, by Expand or
                // Collapse, instead of jumping; the copy leaving is inert.
                AnimatedContent(active != null, transitionSpec = {
                    if (returning) EnterTransition.None togetherWith ExitTransition.None using null
                    else Motion.crossfade() using Motion.expandOrCollapse()
                },
                    label = "today-sections") { activeLayout ->
                Column(
                    Modifier.then(if (transition.targetState == EnterExitState.PostExit) INERT else Modifier),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                if (activeLayout) {
                    TodayNotices(env, now, onNavigate)
                    BackupAfterThreeTip(env, onNavigate)
                    BodySection(env, onNavigate)
                    WeekChecklistSection(env, checklist, date, featured = null, onStart = null)
                } else if (plan != null) {
                    val alsoToday = todays.filter { it.template.id != featured }
                    if (plan.kind == TodayKind.SCHEDULED && alsoToday.isNotEmpty()) Text(
                        "Also on ${weekdayName(today)}: " + alsoToday.joinToString { "${it.template.name} (${statusWord(it.status)})" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("also-today")
                    )
                    ErrorText(startError)
                    TodayNotices(env, now, onNavigate)
                    BackupAfterThreeTip(env, onNavigate)
                    WeekChecklistSection(env, checklist, date, featured = featured, onStart = ::start)
                    BodySection(env, onNavigate)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader("Outside the plan")
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedButton(
                                onClick = ::startExtra,
                                enabled = !env.runner.looksBusy(),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("start-empty")
                            ) {
                                RebuildIcon(R.drawable.ic_plus, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Start empty workout")
                            }
                            SecondaryButton(onClick = { onNavigate(Routes.ROUTINES) }, icon = R.drawable.ic_library,
                                modifier = Modifier.testTag("open-routines")) {
                                Text(if (state.routines.isEmpty()) "Your routines" else "Start one of your routines")
                            }
                        }
                    }
                }
                }
                }
            }
        }
    }
    }
}

@Composable
private fun SessionSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth(),
        content = content
    )
}

@Composable
internal fun PlayLabel(text: String) {
    RebuildIcon(R.drawable.ic_play, contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(8.dp))
    Text(text)
}

@Composable
private fun NoteCard(title: String, text: String, modifier: Modifier = Modifier) {
    SessionSurface(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A session card's title block: an optional state or reason line, the routine's name, then one summary line. */
@Composable
private fun SessionTitle(eyebrow: String?, name: String, summary: String, eyebrowState: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (eyebrow != null) Text(
            eyebrow,
            style = MaterialTheme.typography.labelLarge,
            // State reads in the amber family in both themes: amber-ink on light, amber on dark.
            color = if (!eyebrowState) MaterialTheme.colorScheme.onSurfaceVariant else accentText()
        )
        Text(name, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
        Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * The first [SESSION_PREVIEW] exercise rows, then a "+N more" action that reveals the rest in place. Hidden rows are
 * absent for screen readers too; the action names how many exercises it shows.
 */
@Composable
private fun <T> PreviewRows(items: List<T>, key: String, row: @Composable (index: Int, item: T) -> Unit) {
    var expanded by rememberSaveable(key) { mutableStateOf(false) }
    val hidden = items.size - SESSION_PREVIEW
    Column {
        items.take(SESSION_PREVIEW).forEachIndexed { i, item -> row(i, item) }
        if (hidden > 0) {
            AnimatedVisibility(visible = expanded, enter = Motion.expand(), exit = Motion.collapse()) {
                Column { items.drop(SESSION_PREVIEW).forEachIndexed { i, item -> row(SESSION_PREVIEW + i, item) } }
            }
            MoreRowsToggle(expanded, hidden) { expanded = !expanded }
        }
    }
}

/** Sits in the rows' own columns: a chevron under the order badges, the label under the names. */
@Composable
private fun MoreRowsToggle(expanded: Boolean, hidden: Int, onToggle: () -> Unit) {
    val spoken = if (expanded) "Show fewer exercises" else "Show ${countLabel(hidden, "more exercise")}"
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("session-more")
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onToggle)
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.widthIn(min = 24.dp), contentAlignment = Alignment.Center) {
            Chevron(expanded, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        MotionCrossfade(expanded, label = "more-rows-label") { open ->
            Text(
                if (open) "Show fewer" else "+$hidden more",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** The workout Today offers: why it is offered when that isn't today's schedule, one Start, and its exercises. */
@Composable
private fun ScheduledSessionCard(
    env: AppEnv,
    template: ScheduledRoutine,
    phase: Phase,
    reason: String?,
    tag: String,
    status: RoutineStatus?,
    onStart: () -> Unit
) {
    val targets = env.state.plannedExercises(template, phase)
    val hasReps = targets.any { env.state.measureOf(it.exerciseId) == Measure.REPS }
    SessionSurface {
        // The "+N more" row carries its own 48dp of air, so the card closes tighter below it.
        val bottom = if (targets.size > SESSION_PREVIEW) 4.dp else 16.dp
        Column(Modifier.padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = bottom + 4.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SessionTitle(
                reason, template.name,
                (plannedSummary(env.state, targets) + if (hasReps) " · about ${phase.targetRir} RIR" else "").keepSeparators()
            )
            if (status == RoutineStatus.PARTIAL) Text(
                "Partial ${template.name} this week · not counted",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onStart,
                enabled = !env.runner.looksBusy(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .testTag(tag)
            ) { PlayLabel("Start ${template.name}") }
            if (targets.isNotEmpty()) {
                val circuits = env.state.plannedCircuits(template, phase)
                PreviewRows(targets, key = "planned-${template.id}") { i, target ->
                    val linked = circuits.firstOrNull { target.slotId in it.memberIds }?.noun
                    val name = env.exercise(target.exerciseId)?.name ?: target.exerciseId
                    val measure = env.state.measureOf(target.exerciseId)
                    val short = shortTarget(measure, target.sets, target.minReps, target.maxReps, target.perLeg, target.goal)
                    val spoken = spokenTarget(measure, target.sets, target.minReps, target.maxReps, target.perLeg, target.goal)
                    SessionRow(
                        badge = { OrderBadge(i + 1) },
                        name = {
                            Column {
                                Text(name, style = MaterialTheme.typography.bodyLarge)
                                if (linked != null) LinkedLabel(linked)
                            }
                        },
                        value = short,
                        spoken = "Exercise ${i + 1}: $name" + (linked?.let { ", in a ${it.lowercase()}" } ?: "") +
                            (spoken?.let { ", $it" } ?: "")
                    )
                }
            }
        }
    }
}

/**
 * Backup and rest-alert notices, one compact row each and only when they apply. Each opens the same remedy the full
 * sections did: the backup screen, or the platform setting behind the first rest-alert limitation.
 */
@Composable
private fun TodayNotices(env: AppEnv, now: Long, onNavigate: (String) -> Unit) {
    val state = env.state
    val status = env.status
    // While the third-workout backup tip is visible, hold back the generic 7-day backup row so Today never shows two
    // backup prompts at once (and a 2-day lifter whose third workout falls past day 7 still sees the tip).
    val backupDue = state.backupDue(now) && !shouldShowBackupTip(state, env.tips)
    val alert: Triple<String, String, () -> Unit>? = when {
        !status.notificationsAllowed ->
            Triple("Notifications off · rest alerts can't appear", "Allow notifications") { env.platform.requestNotifications() }
        !status.exactAlarmsAllowed ->
            Triple("Exact alarms off · rest alerts may be late", "Allow exact alarms") { env.platform.requestExactAlarms() }
        status.batteryRestricted ->
            Triple("Battery restricted · rest alerts may be late", "Battery settings") { env.platform.openBatterySettings() }
        else -> null
    }
    // The rest bar repeats a limitation while resting, so this notice can be put away until the limitation changes.
    val prefs = LocalContext.current.getSharedPreferences(NOTICE_PREFS, Context.MODE_PRIVATE)
    var dismissedAlert by remember { mutableStateOf(prefs.getString(DISMISSED_ALERT_KEY, null)) }
    val shownAlert = alert?.takeIf { it.first != dismissedAlert }
    if (!backupDue && shownAlert == null) return
    TonalCard(color = MaterialTheme.colorScheme.surfaceContainer) { Column(Modifier.padding(start = 16.dp, end = 4.dp,
        top = 4.dp, bottom = 4.dp).testTag("today-notices")) {
        if (backupDue) NoticeRow(
            R.drawable.ic_archive_restore,
            state.lastBackupAt?.let { "Last backup ${shortDate(localDateOf(it))} · changes since" }
                ?: "Not backed up · only on this phone",
            action = "Back up now",
            modifier = Modifier.testTag("notice-backup")
        ) { onNavigate(Routes.BACKUP) }
        if (backupDue && shownAlert != null) HorizontalDivider()
        if (shownAlert != null) Row(verticalAlignment = Alignment.CenterVertically) {
            NoticeRow(
                R.drawable.ic_rest, shownAlert.first, action = shownAlert.second,
                modifier = Modifier.weight(1f).testTag("notice-rest-alerts"), onClick = shownAlert.third
            )
            IconButton(
                onClick = {
                    prefs.edit().putString(DISMISSED_ALERT_KEY, shownAlert.first).apply()
                    dismissedAlert = shownAlert.first
                },
                modifier = Modifier.size(48.dp).testTag("dismiss-rest-alerts")
            ) {
                RebuildIcon(R.drawable.ic_x, contentDescription = "Hide this notice",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
    } }
}

@Composable
private fun BackupAfterThreeTip(env: AppEnv, onNavigate: (String) -> Unit) {
    val finished = env.state.workouts.count { it.finishedAt != null }
    TipCard(
        tip = Tip.BACKUP_AFTER_THREE,
        visible = shouldShowBackupTip(env.state, env.tips),
        text = "You've logged ${countLabel(finished, "workout")}. Rebuild stays offline on this phone — export a backup file to keep a copy safe.",
        onDismiss = { env.platform.dismissTip(Tip.BACKUP_AFTER_THREE) },
        // Match Today's session cards so the tonal Back up pill stands out cleanly in both themes.
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        actionLabel = "Back up",
        onAction = { onNavigate(Routes.BACKUP) }
    )
}

@Composable
private fun NoticeRow(
    @DrawableRes icon: Int,
    text: String,
    action: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = "$text. $action"
                role = Role.Button
            }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RebuildIcon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        RebuildIcon(R.drawable.ic_chevron_right, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

private const val NOTICE_PREFS = "today_notices"
private const val DISMISSED_ALERT_KEY = "dismissed_rest_alert"

/** A wrapped summary line never starts with a separator dot: each dot stays with the word before it. */
private fun String.keepSeparators(): String = replace(" · ", "\u00A0· ")

private fun statusWord(status: RoutineStatus): String = when (status) {
    RoutineStatus.DONE -> "done"
    RoutineStatus.IN_PROGRESS -> "in progress"
    RoutineStatus.PARTIAL -> "partial"
    RoutineStatus.NOT_DONE -> "not done"
}

private fun routineStatusText(routine: RoutineWeek): String = when (routine.status) {
    RoutineStatus.DONE -> "Done · " + (routine.doneBy?.let { shortDate(it.startLocalDate()) } ?: "this week")
    RoutineStatus.IN_PROGRESS -> "In progress"
    RoutineStatus.PARTIAL -> "Partial · not counted"
    RoutineStatus.NOT_DONE -> "Not done"
}

/**
 * This week's checklist for the current phase, Monday to Sunday, derived from finished workouts. A workout done on
 * any day ticks that workout; the schedule doesn't shift. [featured] already has its Start on the card above, and
 * without [onStart] (a workout in progress) the list is read-only.
 */
@Composable
private fun WeekChecklistSection(
    env: AppEnv,
    checklist: WeekChecklist,
    today: LocalDate,
    featured: String?,
    onStart: ((ScheduledRoutine) -> Unit)?
) {
    val done = checklist.done
    val total = checklist.routines.size
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                SectionHeader("This week", Modifier.weight(1f).alignByBaseline())
                // A week with nothing left to ask for (a split started after its last day) has no count to show.
                if (total > 0) Text(
                    "$done of $total",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .alignByBaseline()
                        .semantics { contentDescription = "Done $done of $total" }
                        .testTag("week-progress")
                )
            }
            Text(
                "${shortDate(checklist.start)} – ${shortDate(checklist.end)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            splitStartNote(env.state, checklist, today)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp)
                    .testTag("week-split-start"))
            }
        }
        Column(Modifier.testTag("week-checklist"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            checklist.routines.forEachIndexed { i, routine ->
                val last = checklist.routines.lastIndex
                val template = routine.template
                val isDone = routine.status == RoutineStatus.DONE
                val week = checklist.routines.map { it.template }
                val day = occurrenceDay(template, week)
                ListRow(
                    headline = template.name,
                    supporting = routineStatusText(routine) + occurrenceOrdinal(template, week).let { if (it == null) "" else " · $it" },
                    leading = {
                        DayBlock(weekdayName(template.weekday, TextStyle.SHORT), null, weekdayName(template.weekday),
                            emphasized = template.weekday == today.dayOfWeek.value)
                    },
                    // A workout from the split before keeps its credit but can't be started again from here.
                    trailing = if (onStart == null || template.id == featured ||
                        (template is com.rebuild.domain.WorkoutTemplate && template.splitId != env.state.activeSplitId)) null else {
                        {
                            SecondaryButton(
                                onClick = { onStart(template) },
                                enabled = !env.runner.looksBusy(),
                                modifier = Modifier.semantics {
                                    contentDescription = "${if (isDone) "Repeat" else "Start"} ${template.name} ($day)"
                                }
                            ) { Text(if (isDone) "Repeat" else "Start") }
                        }
                    },
                    // One grouped list: rounded ends, tight inner corners, 2 dp gaps instead of dividers.
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest, groupShape(i, last))
                        .padding(horizontal = 16.dp)
                        .testTag("week-row-${template.id}")
                )
            }
        }
        if (checklist.other.isNotEmpty()) {
            Text(
                "Also this week, not on this phase's checklist: " +
                    checklist.other.joinToString { "${it.name} (${shortDate(it.startLocalDate())})" } + ".",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (checklist.extras.isNotEmpty()) {
            Text(
                "Outside the plan: ${countLabel(checklist.extras.size, "extra workout")} (" +
                    checklist.extras.joinToString { shortDate(it.startLocalDate()) } + ") · not counted",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("week-extras")
            )
        }
    }
}

/**
 * The workout in progress on one surface: status and Resume first, then every exercise's working sets against its
 * target (warm-ups never count) with the one Resume opens marked, then Finish and Discard.
 */
@Composable
private fun ActiveSessionCard(env: AppEnv, workout: Workout, onResume: () -> Unit) {
    var finishing by rememberSaveable(workout.id) { mutableStateOf(false) }
    var discarding by rememberSaveable(workout.id) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val resumeAt = opensAt(env.state, workout)
    val watch = env.state.stopwatch?.takeIf { it.workoutId == workout.id }
    SessionSurface(Modifier.testTag("active-banner")) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SessionTitle(
                "In progress · started ${formatTime(workout.startedAt)}",
                workout.name,
                ((if (workout.extra) "Outside the plan" else phaseShort(workout.phase)) + " · ${workoutLoggedText(workout)}").keepSeparators(),
                eyebrowState = true
            )
            if (workout.exercises.size > 1) {
                val doneCount = workout.exercises.count { it.goalMet() }
                SessionTrack(
                    workout.exercises.map {
                        when {
                            it.goalMet() -> TrackState.DONE
                            it.id == resumeAt?.id -> TrackState.CURRENT
                            else -> TrackState.PENDING
                        }
                    },
                    description = "$doneCount of ${workout.exercises.size} exercises done",
                    modifier = Modifier.testTag("session-track")
                )
            }
            if (!workout.extra && env.state.scheduledRoutine(workout.phase, workout.templateId) == null) Text(
                OFF_WEEK_NOTE,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.testTag("off-week-note")
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onResume,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                ) { PlayLabel("Resume workout") }
                val openSet = resumeAt?.openGroup()
                val watchHere = watch?.takeIf { it.exerciseId == resumeAt?.id }
                // Which exercise Resume opens is the highlighted row below; this line is only for what's mid-way there.
                if (resumeAt != null && (openSet != null || watchHere != null)) {
                    Text(
                        "Opens ${resumeAt.exercise.name}" +
                            (openSet?.let { " · ${it.method.title.lowercase()} in progress" } ?: "") +
                            (watchHere?.let { " · stopwatch ${stopwatchStatus(it)}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterHorizontally).testTag("opens-line")
                    )
                }
            }
            if (workout.exercises.isNotEmpty()) {
                PreviewRows(workout.exercises, key = "active-${workout.id}") { i, we ->
                    SessionExerciseRow(i, workout.exercises.size, we, opensHere = we.id == resumeAt?.id,
                        linked = workout.circuitOf(we.id)?.noun)
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SecondaryButton(onClick = { finishing = true }, enabled = !env.runner.looksBusy(), icon = R.drawable.ic_check) {
                    Text("Finish")
                }
                // Discard sits at the far edge, so a thumb aimed at Finish never lands on it; quiet red text.
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { discarding = true },
                    enabled = !env.runner.looksBusy(),
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Discard") }
            }
        }
    }
    if (finishing) FinishWorkoutDialog(env, workout, onDismiss = { finishing = false }, onFinished = { finishing = false },
        onDiscard = { finishing = false; discarding = true })
    if (discarding) DiscardWorkoutDialog(env, workout, onDismiss = { discarding = false }, onDiscarded = { discarding = false })
}

/** Read-only progress line matching the workout's exercise rail. */
@Composable
private fun SessionExerciseRow(index: Int, count: Int, we: WorkoutExercise, opensHere: Boolean, linked: String? = null) {
    val met = we.goalMet()
    SessionRow(
        badge = { OrderBadge(index + 1, met = met, emphasized = opensHere) },
        name = {
            Column {
                Text(
                    we.exercise.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (opensHere) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (met && !opensHere) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                )
                if (linked != null) LinkedLabel(linked)
            }
        },
        value = if (we.showsSkipped()) "Skipped" else we.progressText(),
        spoken = "Exercise ${index + 1} of $count: ${we.exercise.name}, " + (linked?.let { "in a ${it.lowercase()}, " } ?: "") +
            we.progressDescription() + if (opensHere) ", Resume opens this exercise" else ""
    )
}

/**
 * One exercise line in a session card, spoken whole: badge, name, and its target or progress at the end. Above 130%
 * font scale the value moves under the name, so long names keep the width instead of wrapping word by word.
 */
@Composable
private fun SessionRow(badge: @Composable () -> Unit, name: @Composable () -> Unit, value: String?, spoken: String) {
    val stacked = LocalDensity.current.fontScale > 1.3f
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clearAndSetSemantics { contentDescription = spoken }
            .padding(vertical = if (stacked) 4.dp else 0.dp),
        verticalAlignment = if (stacked) Alignment.Top else Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        badge()
        Column(Modifier.weight(1f)) {
            name()
            if (stacked && value != null) Text(value, style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!stacked && value != null) Text(value, style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BodySection(env: AppEnv, onNavigate: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeader("Body")
        TodayBodyRows(env, onWeight = { onNavigate(Routes.BODYWEIGHT) }, onMeasure = { onNavigate(Routes.MEASURE) })
    }
}

/**
 * In the week a split started, the workouts it schedules before that day aren't asked for; this says so, so a
 * short first week never reads as one already behind: "Your plan starts today. Full body A is on Mondays, from next
 * week."
 */
internal fun splitStartNote(state: com.rebuild.domain.AppState, checklist: WeekChecklist, today: LocalDate): String? {
    val since = state.split?.since?.let(LocalDate::parse) ?: return null
    if (since < checklist.start || since > checklist.end) return null
    val phase = state.phase ?: return null
    val listed = checklist.routines.map { it.template.id }.toSet()
    val later = state.scheduledRoutines(phase).filter { it.weekday < since.dayOfWeek.value && it.id !in listed }
    if (later.isEmpty()) return null
    val start = if (since == today) "Your plan starts today." else "Your plan started ${weekdayName(since.dayOfWeek.value)}."
    val rest = if (later.size == 1) "${later.single().name} is on ${weekdayName(later.single().weekday)}s, from next week."
        else later.joinToString(", ") { it.name }.let { names ->
            val i = names.lastIndexOf(", "); (if (i < 0) names else names.substring(0, i) + " and " + names.substring(i + 2)) +
                " start next week."
        }
    return "$start $rest"
}

/** The quiet word under an exercise done back to back with others: "Superset" or "Circuit". */
@Composable
private fun LinkedLabel(noun: String) {
    Text(noun, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clearAndSetSemantics {})
}
