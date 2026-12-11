package com.rebuild.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.rebuild.domain.Action
import com.rebuild.domain.AppState
import com.rebuild.domain.Phase
import com.rebuild.domain.PlannedExercise
import com.rebuild.domain.ScheduledRoutine
import com.rebuild.domain.measureOf
import com.rebuild.domain.planCircuitsFor
import com.rebuild.domain.plannedCircuits
import com.rebuild.domain.plannedExercises
import com.rebuild.domain.Circuit
import com.rebuild.domain.MAX_CIRCUIT_MEMBERS
import com.rebuild.domain.Measure
import com.rebuild.domain.Workout
import com.rebuild.domain.WorkoutExercise
import com.rebuild.domain.circuitNoun
import com.rebuild.domain.circuitOf
import com.rebuild.domain.currentRound
import com.rebuild.domain.hasGoal
import com.rebuild.domain.membersOf
import com.rebuild.domain.noun
import com.rebuild.domain.roundsDone
import com.rebuild.domain.roundsOf

private const val NBSP = " "

/** Exercises that can join [we] in a superset or circuit: in this workout, not cardio, not linked elsewhere. */
internal fun Workout.linkCandidates(we: WorkoutExercise): List<WorkoutExercise> {
    val own = circuitOf(we.id)
    return exercises.filter { other ->
        other.id != we.id && other.exercise.measure != Measure.CARDIO && circuitOf(other.id) == null &&
            (own == null || other.id !in own.memberIds)
    }
}

/** Whether [we] could be linked with anything in this workout at all (and isn't cardio). */
internal fun Workout.canLink(we: WorkoutExercise): Boolean =
    we.exercise.measure != Measure.CARDIO && linkCandidates(we).isNotEmpty() &&
        (circuitOf(we.id)?.memberIds?.size ?: 0) < MAX_CIRCUIT_MEMBERS

/**
 * The quiet line under an exercise's target in a superset or circuit: who it's with, the round, and the rest after
 * each round. Values never split from their words at large text.
 */
internal fun circuitLine(workout: Workout, we: WorkoutExercise): String? {
    val circuit = workout.circuitOf(we.id) ?: return null
    val others = workout.membersOf(circuit).filter { it.id != we.id }
    val with = if (circuit.memberIds.size == 2) "Superset with ${others.firstOrNull()?.exercise?.name ?: "—"}"
        else "Circuit of ${circuit.memberIds.size}"
    val round = if (workout.finishedAt != null) "${workout.roundsDone(circuit)}${NBSP}of$NBSP${workout.roundsOf(circuit)} rounds"
        else "Round$NBSP${workout.currentRound(circuit)}${NBSP}of$NBSP${workout.roundsOf(circuit)}"
    return "$with · $round · ${formatRest(circuit.roundRestSeconds).replace(" ", NBSP)} rest after each round"
}

/** Spoken with an exercise pill: ", superset with Row, round 2 of 3". */
internal fun circuitSpoken(workout: Workout, we: WorkoutExercise): String {
    val circuit = workout.circuitOf(we.id) ?: return ""
    val others = workout.membersOf(circuit).filter { it.id != we.id }.joinToString(" and ") { it.exercise.name }
    return ", ${circuit.noun.lowercase()} with $others, round ${workout.currentRound(circuit)} of ${workout.roundsOf(circuit)}"
}

/**
 * Links [we] with another exercise of [workout] (making or growing a superset or circuit), or edits the one it is in:
 * the rest after each round, another exercise to add, taking [we] out, or unlinking them all. Works on the live workout
 * and, as a correction, on a finished one, where nothing about rest ever changes. Nothing is preselected.
 */
@Composable
internal fun CircuitDialog(env: AppEnv, workout: Workout, we: WorkoutExercise, onDismiss: () -> Unit) {
    val circuit = workout.circuitOf(we.id)
    val candidates = workout.linkCandidates(we)
    var chosen by rememberSaveable(we.id) { mutableStateOf<String?>(null) }
    val defaultRest = circuit?.roundRestSeconds
        ?: (listOf(we) + candidates).maxOf { it.restSeconds }
    var restText by rememberSaveable(we.id) { mutableStateOf(defaultRest.toString()) }
    var error by rememberSaveable(we.id) { mutableStateOf<String?>(null) }
    val finished = workout.finishedAt != null
    val members = circuit?.let { workout.membersOf(it) }.orEmpty()
    val full = members.size >= MAX_CIRCUIT_MEMBERS
    val chosenEntry = candidates.find { it.id == chosen }
    val resultingCount = (if (circuit == null) 2 else members.size + (if (chosenEntry != null) 1 else 0))

    fun save() {
        error = null
        val rest = restText.trim().toIntOrNull()?.takeIf { it in REST_SECONDS_RANGE }
            ?: run { error = "Choose the rest after each round."; return }
        val action = when {
            circuit == null -> {
                val other = chosenEntry ?: run { error = "Choose the exercise to do back to back with it."; return }
                if (!other.hasGoal()) {
                    error = "Give ${other.exercise.name} a set goal first, so its rounds can be counted."
                    return
                }
                Action.LinkWorkoutExercises(workout.id, newId(), listOf(we.id, other.id), rest)
            }
            chosenEntry != null -> Action.LinkWorkoutExercises(workout.id, circuit.id,
                circuit.memberIds + chosenEntry.id, rest)
            rest != circuit.roundRestSeconds -> Action.SetCircuitRest(workout.id, circuit.id, rest)
            else -> { onDismiss(); return }
        }
        env.runner.run(action, onError = { error = it }, onSuccess = onDismiss)
    }

    AdaptiveDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (circuit == null) "Superset with…" else circuit.noun)
                Text(
                    if (circuit == null) we.exercise.name
                    else members.joinToString(" · ") { it.exercise.name },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Text(
                "Done back to back, resting after each round instead of after each exercise. " +
                    if (finished) "This corrects this workout only; what you logged stays as it is."
                    else "This workout only; your plan doesn't change.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!full && candidates.isNotEmpty()) {
                SectionHeader(if (circuit == null) "Do it with" else "Add another exercise")
                Column(Modifier.testTag("circuit-candidates")) {
                    candidates.forEachIndexed { index, other ->
                        RadioRow(
                            other.exercise.name,
                            selected = chosen == other.id,
                            onClick = { chosen = if (chosen == other.id) null else other.id },
                            supporting = if (!other.hasGoal()) "Needs a set goal first" else null,
                            index = index,
                            count = candidates.size,
                            modifier = Modifier.testTag("circuit-candidate-$index")
                        )
                    }
                }
                if (chosenEntry != null) {
                    val lastMember = (circuit?.memberIds ?: listOf(we.id)).maxOf { id ->
                        workout.exercises.indexOfFirst { it.id == id }
                    }
                    if (workout.exercises.indexOf(chosenEntry) != lastMember + 1) Text(
                        "${chosenEntry.exercise.name} moves next to ${workout.exercises[lastMember].exercise.name} " +
                            "in this workout.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("It becomes a ${circuitNoun(resultingCount).lowercase()}.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            DurationPickerField(restText, { restText = it }, "Rest after each round",
                Modifier.fillMaxWidth().testTag("circuit-rest"), allowBlank = false)
            ErrorText(error)
        },
        neutralButton = if (circuit == null) null else {
            {
                TextButton(onClick = {
                    error = null
                    env.runner.run(Action.UnlinkWorkoutExercise(workout.id, we.id), onError = { error = it },
                        onSuccess = onDismiss)
                }, enabled = !env.runner.looksBusy(), modifier = Modifier.testTag("circuit-take-out")) {
                    Text(if (members.size <= 2) "Unlink" else "Take out")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = ::save, enabled = !env.runner.looksBusy() && (circuit != null || chosen != null),
                modifier = Modifier.testTag("circuit-save")) { Text(if (circuit == null) "Link" else "Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("dialog-cancel")) { Text("Cancel") }
        }
    )
}

/** The member order of [circuit] in [workout], for labels. */
internal fun Circuit.memberNames(workout: Workout): String = workout.membersOf(this).joinToString(" · ") { it.exercise.name }

/**
 * The shared backing behind a superset's or circuit's pills in the exercise strip: one tonal band in
 * `surfaceContainerHighest` (never `secondaryContainer`, which means selection), running behind the members as they
 * sit together, with no border. Anything outside a circuit is drawn as it is.
 */
@Composable
internal fun CircuitBacking(order: List<String>, circuits: List<Circuit>, id: String, content: @Composable () -> Unit) {
    val members = circuits.firstOrNull { id in it.memberIds }?.memberIds
    if (members == null) {
        content()
        return
    }
    val at = order.indexOf(id)
    val joinedBefore = order.getOrNull(at - 1)?.let { it in members } == true
    val joinedAfter = order.getOrNull(at + 1)?.let { it in members } == true
    val color = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(Modifier.drawBehind {
        // Out to the strip's 8 dp gaps: half of one on a side shared with another member, 4 dp on the block's ends.
        val reach = 4.dp.toPx()
        val outer = 16.dp
        val shape = RoundedCornerShape(
            topStart = if (joinedBefore) 0.dp else outer, bottomStart = if (joinedBefore) 0.dp else outer,
            topEnd = if (joinedAfter) 0.dp else outer, bottomEnd = if (joinedAfter) 0.dp else outer
        )
        // Joined sides reach 1 dp further, so neighbouring halves overlap and no hairline shows between them.
        val overlap = 1.dp.toPx()
        val left = reach + if (joinedBefore) overlap else 0f
        val right = reach + if (joinedAfter) overlap else 0f
        val band = Size(size.width + left + right, size.height + 2 * reach)
        translate(-left, -reach) {
            drawOutline(shape.createOutline(band, layoutDirection, this), color)
        }
    }) { content() }
}

/** Planned exercises of [routine] that can join [slotId]'s superset or circuit: not cardio and not linked elsewhere. */
internal fun AppState.planLinkCandidates(routine: ScheduledRoutine, phase: Phase, slotId: String): List<PlannedExercise> {
    // Only circuits in use now hold their exercises; a dormant one (fewer than two planned) gives them up.
    val active = plannedCircuits(routine, phase)
    val own = active.firstOrNull { slotId in it.memberIds }
    return plannedExercises(routine, phase).filter { p ->
        p.slotId != slotId && measureOf(p.exerciseId) != Measure.CARDIO &&
            active.none { p.slotId in it.memberIds } && (own == null || p.slotId !in own.memberIds)
    }
}

/** The saved circuit [slotId] is in, when it is in use now (two or more of its members planned). */
internal fun AppState.activePlanCircuit(routine: ScheduledRoutine, phase: Phase, slotId: String): Circuit? {
    val active = plannedCircuits(routine, phase).firstOrNull { slotId in it.memberIds } ?: return null
    return planCircuitsFor(phase, routine.id).firstOrNull { it.id == active.id }
}

/**
 * The planned superset or circuit [slotId] is in, or a new one with another exercise of [routine]: for future
 * workouts of this phase only. Started workouts keep what they have. Nothing is preselected.
 */
@Composable
internal fun PlanCircuitDialog(env: AppEnv, phase: Phase, routine: ScheduledRoutine, slotId: String, onDismiss: () -> Unit) {
    val state = env.state
    val planned = state.plannedExercises(routine, phase)
    // A dormant circuit (fewer than two of its exercises planned now) isn't shown as one: linking starts afresh.
    val saved = state.activePlanCircuit(routine, phase, slotId)
    val members = saved?.memberIds.orEmpty().mapNotNull { id -> planned.find { it.slotId == id } }
    val self = planned.find { it.slotId == slotId }
    val candidates = state.planLinkCandidates(routine, phase, slotId)
    var chosen by rememberSaveable(slotId) { mutableStateOf<String?>(null) }
    val defaultRest = saved?.roundRestSeconds ?: (listOfNotNull(self) + candidates).maxOfOrNull { it.restSeconds } ?: 90
    var restText by rememberSaveable(slotId) { mutableStateOf(defaultRest.toString()) }
    var error by rememberSaveable(slotId) { mutableStateOf<String?>(null) }
    fun name(id: String) = env.exercise(id)?.name ?: id
    val full = (saved?.memberIds?.size ?: 1) >= MAX_CIRCUIT_MEMBERS

    fun save() {
        error = null
        val rest = restText.trim().toIntOrNull()?.takeIf { it in REST_SECONDS_RANGE }
            ?: run { error = "Choose the rest after each round."; return }
        val circuit = when {
            saved == null -> Circuit(newId(), listOf(slotId, chosen ?: run {
                error = "Choose the exercise to do back to back with it."
                return
            }), rest)
            else -> saved.copy(memberIds = saved.memberIds + listOfNotNull(chosen), roundRestSeconds = rest)
        }
        if (circuit == saved) { onDismiss(); return }
        env.runner.run(Action.SavePlanCircuit(phase, routine.id, circuit), onError = { error = it }, onSuccess = onDismiss)
    }

    fun takeOut() {
        error = null
        val circuit = saved ?: return
        val rest = circuit.memberIds - slotId
        // Fewer than two planned exercises left: the superset ends, rather than lingering half there.
        val action = if (rest.count { id -> planned.any { it.slotId == id } } < 2)
            Action.RemovePlanCircuit(phase, routine.id, circuit.id)
            else Action.SavePlanCircuit(phase, routine.id, circuit.copy(memberIds = rest))
        env.runner.run(action, onError = { error = it }, onSuccess = onDismiss)
    }

    AdaptiveDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (saved == null) "Superset with…" else circuitNoun(saved.memberIds.size))
                Text(
                    if (saved == null) self?.let { name(it.exerciseId) }.orEmpty()
                    else members.joinToString(" · ") { name(it.exerciseId) },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Text(
                "Done back to back in future ${phaseShort(phase)} workouts of ${routine.name}, resting after each round " +
                    "instead of after each exercise. Started workouts keep what they have.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!full && candidates.isNotEmpty()) {
                SectionHeader(if (saved == null) "Do it with" else "Add another exercise")
                Column(Modifier.testTag("plan-circuit-candidates")) {
                    candidates.forEachIndexed { index, other ->
                        RadioRow(
                            name(other.exerciseId),
                            selected = chosen == other.slotId,
                            onClick = { chosen = if (chosen == other.slotId) null else other.slotId },
                            index = index,
                            count = candidates.size,
                            modifier = Modifier.testTag("plan-circuit-candidate-$index")
                        )
                    }
                }
            }
            DurationPickerField(restText, { restText = it }, "Rest after each round",
                Modifier.fillMaxWidth().testTag("plan-circuit-rest"), allowBlank = false)
            ErrorText(error)
        },
        neutralButton = if (saved == null) null else {
            {
                TextButton(onClick = ::takeOut, enabled = !env.runner.looksBusy(),
                    modifier = Modifier.testTag("plan-circuit-take-out")) {
                    Text(if (saved.memberIds.size <= 2) "Unlink" else "Take out")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = ::save, enabled = !env.runner.looksBusy() && (saved != null || chosen != null),
                modifier = Modifier.testTag("plan-circuit-save")) { Text(if (saved == null) "Link" else "Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** "Superset · 2:00 rest after each round", the quiet header over a planned block. */
internal fun planCircuitHeader(circuit: Circuit): String =
    "${circuit.noun} · ${formatRest(circuit.roundRestSeconds).replace(" ", NBSP)} rest after each round"
