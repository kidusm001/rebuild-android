package com.rebuild.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.IconButton
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.rebuild.R
import com.rebuild.domain.Action
import com.rebuild.domain.Exercise
import com.rebuild.domain.LoadUnit
import com.rebuild.domain.LoadingType
import com.rebuild.domain.LoggedSet
import com.rebuild.domain.MAX_GROUP_STAGES
import com.rebuild.domain.RoutinePlacement
import com.rebuild.domain.SetMethod
import com.rebuild.domain.WorkEntry
import com.rebuild.domain.Workout
import com.rebuild.domain.WorkoutExercise
import com.rebuild.domain.completesRoutine
import com.rebuild.domain.followUps
import com.rebuild.domain.hasWorkingEffort
import com.rebuild.domain.joinDropRefusal
import com.rebuild.domain.mainSet
import com.rebuild.domain.occurrenceOf
import com.rebuild.domain.scheduledRoutine
import com.rebuild.domain.stages
import com.rebuild.domain.takesLoad
import com.rebuild.domain.weekStart
import com.rebuild.domain.workEntries
import com.rebuild.ui.theme.Motion
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What a stage after the set itself is called: "Drop", or "Pause" for a rest-pause. */
internal fun followUpLabel(method: SetMethod): String = when (method) {
    SetMethod.DROP -> "Drop"
    SetMethod.REST_PAUSE -> "Pause"
}

/** Lowercase noun phrase for a grouped set in prose: "drop set" or "rest-pause set". */
internal fun methodPhrase(method: SetMethod): String = when (method) {
    SetMethod.DROP -> "drop set"
    SetMethod.REST_PAUSE -> "rest-pause set"
}

/**
 * A drop in its set's row: "32.5 × 7", the unit implied by the set right above it, since a drop uses its set's unit.
 * A stage a correction moved to another unit, or a plate stack, keeps its unit spelled out.
 */
internal fun followUpText(stage: LoggedSet, main: LoggedSet, exercise: Exercise): String =
    if (stage.loadUnit == main.loadUnit && stage.loadUnit != LoadUnit.PLATES && stage.amount != null &&
        exercise.loading == LoadingType.EXTERNAL) "${formatKg(stage.amount!!)} ×\u00A0${stage.reps}"
    else loadRepsText(stage, exercise)

/**
 * "20 kg × 10 @ 1 RIR, drop 15 kg × 8, drop 10 kg × 6": the set as any set reads, then what was added to it, every
 * stage in the unit it was logged in.
 */
internal fun groupText(group: WorkEntry.Group, exercise: Exercise): String =
    setText(group.mainSet, exercise) +
        group.followUps.joinToString("") { ", ${followUpLabel(group.group.method).lowercase()} ${setText(it, exercise)}" } +
        if (group.open) " (in progress)" else ""

/** Spoken form: one set, then its drops as part of it, never a run of separate sets. */
internal fun groupDescription(label: String, group: WorkEntry.Group, exercise: Exercise): String {
    val noun = followUpLabel(group.group.method).lowercase()
    val after = group.followUps
    return "$label: ${setText(group.mainSet, exercise).spokenUnits()}" +
        (if (after.isEmpty()) "" else ", with ${countLabel(after.size, noun)}: " +
            after.joinToString("; ") { setText(it, exercise).spokenUnits() }) +
        (if (group.open) ". In progress" else "") + "."
}

internal fun methodHelp(method: SetMethod?): String = when (method) {
    null -> "One set, logged once"
    SetMethod.DROP -> "Lower the load and keep going"
    SetMethod.REST_PAUSE -> "Pause briefly, then more reps"
}

private val weekDayFormat: DateTimeFormatter get() = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())

/** "Mon 21 Sep". */
internal fun shortDate(date: LocalDate): String = weekDayFormat.format(date)

/** "week of Mon 21 Sep". */
internal fun weekOf(start: LocalDate): String = "week of ${shortDate(start)}"

/**
 * A set with drops (or rest-pause stages): the set itself first, exactly as a normal set reads (load × reps, then RIR),
 * then each drop beneath it after a "↳", so it reads as part of that set and never as a set of its own. [muted] is the
 * previous-workout style. The caller provides the spoken description.
 */
@Composable
internal fun SetWithFollowUps(
    group: WorkEntry.Group,
    exercise: Exercise,
    muted: Boolean,
    modifier: Modifier = Modifier,
    note: String = "",
    addingDrop: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val main = group.mainSet
    val valueStyle = if (muted) MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum") else ledgerValueStyle()
    val accent = accentText()
    Column(modifier) {
        FitText(loadRepsText(main, exercise), style = valueStyle,
            fontWeight = if (muted) FontWeight.Normal else FontWeight.Bold,
            color = if (muted) colors.onSurfaceVariant else colors.onSurface)
        Text(rirShort(main) + note + if (group.open) " · in progress" else "",
            style = MaterialTheme.typography.bodySmall,
            color = if (group.open && !muted) accent else colors.onSurfaceVariant)
        group.followUps.forEach { stage ->
            // Laid out like the set above it: the value, then its RIR beneath, indented after the "↳".
            Column(Modifier.padding(top = 4.dp).testTag("follow-up")) {
                FitText(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = if (muted) colors.onSurfaceVariant else accent, fontWeight = FontWeight.SemiBold)) {
                            append("↳ ${followUpLabel(group.group.method)} ")
                        }
                        append(followUpText(stage, main, exercise))
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = if (muted) FontWeight.Normal else FontWeight.Medium,
                    color = if (muted) colors.onSurfaceVariant else colors.onSurface
                )
                if (stage.rir != null) Text(rirShort(stage), style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 14.dp))
            }
        }
        AnimatedVisibility(
            visible = addingDrop && !muted,
            enter = Motion.expand(Alignment.Top),
            exit = Motion.collapse(Alignment.Top)
        ) {
            PendingDropLine(Modifier.padding(top = 4.dp))
        }
    }
}

/** Quiet placeholder line inside the set row that will receive the drop currently being entered. */
@Composable
internal fun PendingDropLine(modifier: Modifier = Modifier) {
    val accent = accentText()
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold)) { append("↳ Drop") }
            withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) { append("  —") }
        },
        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
        modifier = modifier.testTag("pending-drop-line")
    )
}

/**
 * Today's set with drops, in the ledger or a finished workout: one row like any other set (pencil and all) that opens
 * the set and its drops for editing.
 */
@Composable
internal fun GroupRow(
    group: WorkEntry.Group,
    label: String,
    exercise: Exercise,
    extra: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    addingDrop: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    val ringColor = accentText()
    // The same row as a single set: card tone, rounded, pencil in a circle. An open set adds an AA-contrast accent ring.
    Row(
        modifier
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(colors.surfaceContainerLowest)
            .then(if (group.open) Modifier.border(2.dp, ringColor, shape) else Modifier)
            .clickable(onClickLabel = "Edit $label") { onOpen() }
            .semantics(mergeDescendants = true) {
                contentDescription = groupDescription(label, group, exercise) +
                    (if (extra) " Extra set." else "") +
                    if (addingDrop) " Adding a drop." else ""
            }
            .testTag("group-row")
            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        // A gap before the pencil: the value fits (or shrinks) beside it, never under it.
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SetWithFollowUps(group, exercise, muted = false, modifier = Modifier.weight(1f),
            note = if (extra) " · extra" else "", addingDrop = addingDrop)
        LoggedRowEditMark()
    }
}

/**
 * Normal, warm-up, drop onto the set just logged, or rest-pause for the next entry. Stays muted in every mode so
 * the dock's primary Log button remains the sole amber action, and never duplicates the context title beside it.
 */
@Composable
internal fun SetTypeButton(
    mode: EntryMode,
    enabled: Boolean,
    onSelect: (EntryMode) -> Unit,
    named: Boolean = false,
    /** The set a drop would join right now ("set 2"), or null when there is none; offered first in the menu. */
    dropOnto: Int? = null,
    /** Warm-up lives in the menu once working sets have started and the left chip has become Drop. */
    showWarmupInMenu: Boolean = false
) {
    var expanded by remember { mutableStateOf(false) }
    val current = when {
        mode == EntryMode.DROP && dropOnto != null -> "Drop on set $dropOnto"
        mode == EntryMode.WARMUP -> "Warm-up"
        mode == EntryMode.REST_PAUSE -> SetMethod.REST_PAUSE.title
        else -> "Normal"
    }
    Box {
        TextButton(
            onClick = { expanded = true },
            enabled = enabled,
            // Quiet in every mode: Log … is the sole amber control in the dock.
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("set-type")
                .semantics {
                    contentDescription = "Set type: $current"
                    role = Role.DropdownList
                }
        ) {
            Text(if (named) "Set type: $current" else "Type", maxLines = 1)
            Spacer(Modifier.width(4.dp))
            RebuildIcon(R.drawable.ic_chevron_down, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            // The common case after a heavy set: keep going lighter as part of that same set.
            if (dropOnto != null) {
                DropdownMenuItem(
                    text = {
                        Column(Modifier.padding(vertical = 4.dp)) {
                            Text("Drop on set $dropOnto", style = MaterialTheme.typography.bodyLarge)
                            Text("Lighter weight, part of set $dropOnto", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    leadingIcon = {
                        if (mode == EntryMode.DROP) RebuildIcon(R.drawable.ic_check, contentDescription = "Selected")
                        else Spacer(Modifier.size(24.dp))
                    },
                    onClick = {
                        expanded = false
                        onSelect(EntryMode.DROP)
                    },
                    modifier = Modifier.heightIn(min = 56.dp).testTag("set-type-add-drop")
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            DropdownMenuItem(
                text = {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text("Normal set", style = MaterialTheme.typography.bodyLarge)
                        Text(methodHelp(null), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                leadingIcon = {
                    if (mode == EntryMode.NORMAL) RebuildIcon(R.drawable.ic_check, contentDescription = "Selected")
                    else Spacer(Modifier.size(24.dp))
                },
                onClick = {
                    expanded = false
                    onSelect(EntryMode.NORMAL)
                },
                modifier = Modifier.heightIn(min = 56.dp).testTag("set-type-normal")
            )
            DropdownMenuItem(
                text = {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text("Rest-pause set", style = MaterialTheme.typography.bodyLarge)
                        Text(methodHelp(SetMethod.REST_PAUSE), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                leadingIcon = {
                    if (mode == EntryMode.REST_PAUSE) RebuildIcon(R.drawable.ic_check, contentDescription = "Selected")
                    else Spacer(Modifier.size(24.dp))
                },
                onClick = {
                    expanded = false
                    onSelect(EntryMode.REST_PAUSE)
                },
                modifier = Modifier.heightIn(min = 56.dp).testTag("set-type-rest_pause")
            )
            if (showWarmupInMenu) {
                DropdownMenuItem(
                    text = {
                        Column(Modifier.padding(vertical = 4.dp)) {
                            Text("Warm-up set", style = MaterialTheme.typography.bodyLarge)
                            Text("Not counted toward working sets", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    leadingIcon = {
                        if (mode == EntryMode.WARMUP) RebuildIcon(R.drawable.ic_check, contentDescription = "Selected")
                        else Spacer(Modifier.size(24.dp))
                    },
                    onClick = {
                        expanded = false
                        onSelect(EntryMode.WARMUP)
                    },
                    modifier = Modifier.heightIn(min = 56.dp).testTag("set-type-warmup")
                )
            }
        }
    }
}

/**
 * Shown in place of another exercise's entry while a drop or rest-pause set is open: new sets start after it,
 * so the way back to it, or closing it with the stages already logged, is one tap.
 */
@Composable
internal fun OpenGroupElsewhere(env: AppEnv, workout: Workout, other: WorkoutExercise, onGo: () -> Unit) {
    val group = other.setGroups.first { it.finishedAt == null }
    val stages = other.stages(group.id).size
    var error by rememberSaveable(group.id) { mutableStateOf<String?>(null) }
    Column(Modifier.testTag("open-group-elsewhere"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "A ${methodPhrase(group.method)} on ${other.exercise.name} is in progress with " +
                "${countLabel(stages, "stage")} logged. Finish it before logging here.",
            style = MaterialTheme.typography.bodyMedium
        )
        Button(onClick = onGo, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("go-to-open-group")) {
            Text("Go to ${other.exercise.name}", maxLines = 2)
        }
        OutlinedButton(
            onClick = {
                error = null
                env.runner.run(Action.FinishGroup(workout.id, other.id, group.id, env.clock()), onError = { error = it })
            },
            enabled = !env.runner.looksBusy(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("finish-open-group")
        ) { Text("Finish that set") }
        ErrorText(error)
    }
}

/**
 * One drop or rest-pause set: every stage as logged, each correctable on its own, a missed stage, its type,
 * Finish set (active workout only) and deleting the whole set. Only Finish set can start a rest.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GroupDialog(env: AppEnv, workout: Workout, we: WorkoutExercise, groupId: String, onDismiss: () -> Unit) {
    val entries = we.workEntries()
    val index = entries.indexOfFirst { it is WorkEntry.Group && it.group.id == groupId }
    val entry = entries.getOrNull(index) as? WorkEntry.Group
    // Deleted or replaced underneath (last stage deleted, a restore): nothing is left to show.
    LaunchedEffect(entry == null) { if (entry == null) onDismiss() }
    if (entry == null) return
    val group = entry.group
    val exercise = we.exercise
    val live = env.state.activeWorkoutId == workout.id && workout.finishedAt == null
    var editingStage by rememberSaveable(groupId) { mutableStateOf<String?>(null) }
    var addingStageId by rememberSaveable(groupId) { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable(groupId) { mutableStateOf(false) }
    var error by rememberSaveable(groupId) { mutableStateOf<String?>(null) }

    val stage = entry.stages.find { it.id == editingStage }
    if (stage != null || addingStageId != null) {
        SetEditDialog(
            env, workout.id, we, stage,
            newSetTime = if (live) env.clock() else workout.finishedAt ?: env.clock(),
            newSetId = addingStageId,
            groupId = groupId,
            onDismiss = { editingStage = null; addingStageId = null }
        )
        return
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete this ${methodPhrase(group.method)}?",
            text = "${groupText(entry, exercise)} will be removed from ${exercise.name}, all " +
                "${countLabel(entry.stages.size, "stage")}. Other sets keep their values and times. This can't be undone.",
            confirmLabel = "Delete set",
            destructive = true,
            busy = env.runner.looksBusy(),
            error = error,
            onDismiss = { confirmDelete = false },
            onConfirm = {
                error = null
                env.runner.run(Action.DeleteGroup(workout.id, we.id, groupId), onError = { error = it }) {
                    confirmDelete = false
                    onDismiss()
                }
            }
        )
        return
    }

    val noun = followUpLabel(group.method)
    val stageNoun = group.method.stageNoun
    val joinable = we.joinDropRefusal(groupId) == null
    val otherMethod = if (group.method == SetMethod.DROP) SetMethod.REST_PAUSE else SetMethod.DROP
    val canSwitchMethod = otherMethod != SetMethod.DROP || exercise.takesLoad
    val finishable = live && group.finishedAt == null
    var menu by remember { mutableStateOf(false) }

    // The dialog's job is the set and its drops: reading them, fixing one, adding a forgotten one. Structural
    // changes (joining onto the set before, switching type, deleting) live in the title's more menu, keeping the body calm.
    AdaptiveDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.Top) {
                Text("Set ${index + 1} and its ${stageNoun}s", modifier = Modifier.weight(1f).padding(top = 6.dp))
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp).testTag("group-more")) {
                        RebuildIcon(R.drawable.ic_ellipsis_vertical, contentDescription = "More set actions",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (joinable) DropdownMenuItem(
                            text = {
                                Column(Modifier.padding(vertical = 4.dp)) {
                                    Text("Move into set $index as drops", style = MaterialTheme.typography.bodyLarge)
                                    Text("Merges set ${index + 1} into set $index; all values are kept",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            },
                            onClick = {
                                menu = false
                                error = null
                                env.runner.run(Action.JoinDropsToSet(workout.id, we.id, groupId), onError = { error = it }) {
                                    onDismiss()
                                }
                            },
                            enabled = !env.runner.looksBusy(),
                            modifier = Modifier.heightIn(min = 56.dp).testTag("join-drops")
                        )
                        if (canSwitchMethod) DropdownMenuItem(
                            text = {
                                Column(Modifier.padding(vertical = 4.dp)) {
                                    Text("Change to ${otherMethod.title.lowercase()}", style = MaterialTheme.typography.bodyLarge)
                                    Text(methodHelp(otherMethod), style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            },
                            onClick = {
                                menu = false
                                error = null
                                env.runner.run(Action.SetGroupMethod(workout.id, we.id, groupId, otherMethod),
                                    onError = { error = it })
                            },
                            enabled = !env.runner.busy,
                            modifier = Modifier.heightIn(min = 56.dp).testTag("group-method-${otherMethod.name.lowercase()}")
                        )
                        DropdownMenuItem(
                            text = { Text("Delete set", color = MaterialTheme.colorScheme.error) },
                            onClick = { menu = false; confirmDelete = true },
                            enabled = !env.runner.busy,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("group-delete")
                        )
                    }
                }
            }
        },
        text = {
            // Said here as in the ledger, so an open set never reads as a finished one.
            if (group.finishedAt == null) Text("In progress", style = MaterialTheme.typography.labelLarge,
                color = accentText(), modifier = Modifier.testTag("group-in-progress"))
            // One grouped list, separated by tone: the set, then its drops (or pauses) numbered from 1.
            Column(Modifier.testTag("group-stages"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                entry.stages.forEachIndexed { i, set ->
                    val name = if (i == 0) "Set" else "$noun $i"
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(groupShape(i, entry.stages.lastIndex))
                            .background(tonalFill())
                            .clickable(onClickLabel = "Edit ${name.lowercase()}") { editingStage = set.id }
                            .semantics(mergeDescendants = true) {
                                contentDescription = "$name: ${setText(set, exercise).spokenUnits()}"
                            }
                            .testTag("stage-row")
                            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(if (i == 0) "Set" else "↳ $name", style = MaterialTheme.typography.labelLarge,
                                color = if (i == 0) MaterialTheme.colorScheme.onSurfaceVariant else accentText())
                            // The value never breaks inside itself: if load × reps and the RIR don't fit on one line,
                            // the RIR moves down whole.
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                                itemVerticalAlignment = Alignment.CenterVertically) {
                                // A non-breaking space keeps "× 9" whole, so large text breaks before it, not inside it.
                                Text(loadRepsText(set, exercise).replace(" × ", " ×\u00A0"), style = ledgerValueStyle(),
                                    fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                Text(rirShort(set), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                            }
                        }
                        LoggedRowEditMark()
                    }
                }
            }
            if (entry.stages.size < MAX_GROUP_STAGES) {
                SecondaryButton(onClick = { addingStageId = newId() }, enabled = !env.runner.busy,
                    icon = R.drawable.ic_plus, modifier = Modifier.fillMaxWidth().testTag("add-missed-stage")) {
                    Text("Add a $stageNoun")
                }
            } else {
                Text("This set has the most it can hold: itself and ${MAX_GROUP_STAGES - 1} more.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ErrorText(error)
        },
        // One amber action in thumb reach: Finish set while the set is still going, otherwise Done.
        confirmButton = {
            if (finishable) TextButton(
                onClick = {
                    error = null
                    env.runner.run(Action.FinishGroup(workout.id, we.id, groupId, env.clock()), onError = { error = it }) {
                        onDismiss()
                    }
                },
                enabled = !env.runner.looksBusy(),
                modifier = Modifier.testTag("group-finish")
            ) { Text("Finish set") }
            else TextButton(onClick = onDismiss, modifier = Modifier.testTag("group-done")) { Text("Done") }
        },
        dismissButton = {
            if (finishable) TextButton(onClick = onDismiss, modifier = Modifier.testTag("group-done")) { Text("Close") }
        }
    )
}

/**
 * Whether a finished workout counts for its week. Meeting every saved target counts by itself; a partial workout
 * with real working sets, on any of its exercises, counts only by explicit choice, and an empty one can't count.
 * An extra workout is outside the plan and never counts.
 */
@Composable
internal fun WeekCredit(env: AppEnv, workout: Workout) {
    if (workout.finishedAt == null) return
    var error by rememberSaveable(workout.id) { mutableStateOf<String?>(null) }
    val week = weekOf(workout.weekStart())
    val offWeek = !workout.extra && env.state.scheduledRoutine(workout.phase, workout.templateId) == null
    // A scheduled copy taken off the week never comes back, so new credit for it could never show.
    val retired = (env.state.occurrenceOf(workout) as? RoutinePlacement)?.removedFromPlan == true
    Column(Modifier.testTag("week-credit"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (offWeek) Text(
            "${workout.name} is no longer on the ${phaseShort(workout.phase)} week",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("week-credit-off-week")
        )
        when {
            workout.extra -> Text(
                "Outside the plan",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            workout.completesRoutine() -> Text(
                when {
                    !offWeek -> "Every target met · counts for its $week"
                    retired -> "Every target met"
                    else -> "Every target met · counts again if ${workout.name} goes back on the week"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            retired && !workout.countedForWeek -> Unit
            workout.hasWorkingEffort() -> {
                CheckRow(
                    "Count toward the $week",
                    workout.countedForWeek,
                    { counted ->
                        error = null
                        env.runner.run(Action.SetWeekCredit(workout.id, counted), onError = { error = it })
                    },
                    enabled = !env.runner.looksBusy(),
                    supporting = "Partial: not every target was met",
                    modifier = Modifier.testTag("week-credit-toggle")
                )
                ErrorText(error)
            }
            else -> Text(
                "No working sets logged",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
