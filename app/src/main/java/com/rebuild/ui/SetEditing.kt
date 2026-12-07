package com.rebuild.ui

import com.rebuild.R
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.rebuild.domain.takesLoad
import com.rebuild.domain.loadUnitOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.rebuild.domain.Action
import com.rebuild.domain.AppState
import com.rebuild.domain.Exercise
import com.rebuild.domain.LoadingType
import com.rebuild.domain.Measure
import com.rebuild.domain.LoadUnit
import com.rebuild.domain.Equipment
import com.rebuild.domain.MuscleGroup
import com.rebuild.domain.LoggedSet
import com.rebuild.domain.SwapGroup
import com.rebuild.domain.SwapGroupKind
import com.rebuild.domain.WorkEntry
import com.rebuild.domain.WorkoutExercise
import com.rebuild.domain.joinDropRefusal
import com.rebuild.domain.openGroup
import com.rebuild.domain.stages
import com.rebuild.domain.workEntries

internal data class SetInput(val kg: Double?, val reps: Int, val rir: Double?, val plates: Int? = null)
internal enum class SetField { KG, REPS, RIR }
internal sealed interface SetValidation {
    data class Valid(val input: SetInput) : SetValidation
    data class Invalid(val field: SetField, val message: String) : SetValidation
}

/** Returns the parsed set or a user-readable reason it can't be saved. */
internal fun validateSet(exercise: Exercise, kgText: String, repsText: String, rirText: String,
    unit: LoadUnit = LoadUnit.KG): SetValidation {
    val reps = repsText.trim().toIntOrNull()
    if (reps == null || reps < 1) return SetValidation.Invalid(SetField.REPS, "Enter the reps you completed (1 or more).")
    if (reps > MAX_REPS) return SetValidation.Invalid(SetField.REPS, "Reps look too high. Check the number.")
    // Bodyweight sets never carry kg; a weighted variant is a separate external-load exercise.
    val plates = if (unit == LoadUnit.PLATES) kgText.trim().toIntOrNull() else null
    if (unit == LoadUnit.PLATES && (!exercise.supportsPlates || plates == null || plates !in 1..1000)) {
        return SetValidation.Invalid(SetField.KG, "Enter whole plates per stack, from 1 to 1000, for a cable or stack machine.")
    }
    // The amount is in the unit chosen for this entry, kilograms or pounds, and is kept exactly as typed.
    val mass = unit != LoadUnit.PLATES
    val symbol = unit.massSymbol()
    val kg = if (exercise.loading == LoadingType.BODYWEIGHT || !mass) null else parseDecimal(kgText)
    if (mass && exercise.loading != LoadingType.BODYWEIGHT && kgText.isNotBlank() && kg == null) {
        return SetValidation.Invalid(SetField.KG, "Weight isn't a number.")
    }
    if (mass && kg == null && exercise.loading == LoadingType.EXTERNAL) {
        return SetValidation.Invalid(SetField.KG, "Enter the weight in $symbol${if (exercise.perDumbbell) " per dumbbell" else ""}.")
    }
    if (kg == null && exercise.loading == LoadingType.ASSISTANCE) {
        return SetValidation.Invalid(SetField.KG, "Enter the assistance in $symbol (0 if none).")
    }
    val max = if (unit == LoadUnit.LB) MAX_LB else MAX_KG
    if (kg != null && (!kg.isFinite() || kg < 0 || kg > max)) {
        return SetValidation.Invalid(SetField.KG, "Weight must be between 0 and ${"%,d".format(max.toInt())} $symbol.")
    }
    val rir = parseDecimal(rirText)
    if (rirText.isNotBlank() && (rir == null || !rir.isFinite() || rir < 0 || rir > 10)) {
        return SetValidation.Invalid(SetField.RIR, "Reps in reserve must be 0–10, or leave it blank.")
    }
    return SetValidation.Valid(SetInput(kg, reps, rir, plates))
}

/** kg / reps / RIR row shared by live logging and corrections. */
@Composable
internal fun SetFields(
    exercise: Exercise,
    kg: String,
    onKg: (String) -> Unit,
    reps: String,
    onReps: (String) -> Unit,
    rir: String,
    onRir: (String) -> Unit,
    onDone: () -> Unit,
    tagPrefix: String,
    failure: SetValidation.Invalid? = null,
    validationAttempt: Int = 0,
    showRirHint: Boolean = true,
    unit: LoadUnit = LoadUnit.KG,
    // Dialogs stack the fields to show the message inside the failing one; live entry keeps its row and
    // shows the same message once below it.
    stackOnError: Boolean = true,
    // The target, shown inside the empty fields, so it stays in view while the keyboard is open.
    repsHint: String? = null,
    rirHint: String? = null,
    /** The live entry shows its values as large numerals; dialogs keep body text. */
    prominent: Boolean = false
) {
    val valueStyle = if (prominent) MaterialTheme.typography.displaySmall.copy(fontSize = 28.sp, lineHeight = 32.sp)
    else MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum")
    if (exercise.loading == LoadingType.BODYWEIGHT) {
        Text(
            "Bodyweight exercise: no weight to enter.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    @Composable fun Fields(modifier: Modifier) {
        if (exercise.loading != LoadingType.BODYWEIGHT) {
            val symbol = unit.massSymbol()
            val label = when {
                unit == LoadUnit.PLATES -> "Plates"
                exercise.loading == LoadingType.ASSISTANCE -> "Assist $symbol"
                exercise.perDumbbell -> "$symbol/DB"
                else -> symbol
            }
            val mass = unit != LoadUnit.PLATES
            SetNumberField(kg, onKg, label, SetField.KG, failure, validationAttempt,
                modifier.testTag("$tagPrefix-${if (mass) "kg" else "plates"}"),
                decimal = mass, filterNumericInput = mass, showMessage = stackOnError, valueStyle = valueStyle, tile = prominent)
        }
        SetNumberField(reps, onReps, repsHint?.let { "Reps · $it" } ?: "Reps", SetField.REPS, failure, validationAttempt,
            modifier.testTag("$tagPrefix-reps"), decimal = false, showMessage = stackOnError, valueStyle = valueStyle, tile = prominent)
        SetNumberField(
            rir, onRir, rirHint?.let { "RIR · $it" } ?: "RIR", SetField.RIR, failure, validationAttempt, modifier.testTag("$tagPrefix-rir"),
            imeAction = ImeAction.Done, onDone = onDone, showMessage = stackOnError,
            valueStyle = valueStyle, tile = prominent
        )
    }
    if (failure != null && stackOnError) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Fields(Modifier.fillMaxWidth()) }
    } else {
        // Equal-height tiles, even when one label is longer.
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Fields(Modifier.weight(1f).then(if (prominent) Modifier.fillMaxHeight() else Modifier))
        }
    }
    // The failing field is focused and carries the error itself, so this visible copy is not a live region.
    if (failure != null && !stackOnError) Text(
        failure.message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(top = 4.dp)
    )
    if (showRirHint) Text("RIR optional", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SetNumberField(
    value: String, onValue: (String) -> Unit, label: String, field: SetField,
    failure: SetValidation.Invalid?, validationAttempt: Int, modifier: Modifier,
    decimal: Boolean = true, imeAction: ImeAction = ImeAction.Next, onDone: () -> Unit = {},
    filterNumericInput: Boolean = true, showMessage: Boolean = true, placeholder: String? = null,
    valueStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyLarge,
    tile: Boolean = false
) {
    val focus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    val bring = androidx.compose.runtime.remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val message = failure?.takeIf { it.field == field }?.message
    NumberField(value, onValue, label,
        modifier.focusRequester(focus).bringIntoViewRequester(bring),
        decimal = decimal, isError = message != null, supportingText = message?.takeIf { showMessage },
        imeAction = imeAction, onDone = onDone, filterNumericInput = filterNumericInput, errorSemantics = message,
        placeholder = placeholder, valueStyle = valueStyle, tile = tile)
    LaunchedEffect(validationAttempt) {
        if (message != null) {
            focus.requestFocus()
            bring.bringIntoView()
        }
    }
}

/**
 * Edit an existing set, or add a missing one ([set] == null) to a finished workout. With [groupId] it edits or
 * adds a stage of that drop or rest-pause set instead; with [targetSetId] it adds a drop onto that plain working set.
 * Stages are never warm-ups. Existing sets keep their original time, so corrections never start a rest timer.
 */
@Composable
internal fun SetEditDialog(
    env: AppEnv,
    workoutId: String,
    workoutExercise: WorkoutExercise,
    set: LoggedSet?,
    newSetTime: Long,
    newSetId: String? = null,
    groupId: String? = set?.groupId,
    targetSetId: String? = null,
    onDismiss: () -> Unit
) {
    // key() makes the saved draft specific to this set's current content, so a draft saved before a
    // background change is not restored over newer data after process recreation.
    val draftKey = set?.let { listOf(it.id, it.loadUnit, it.kg, it.lb, it.plates, it.reps, it.rir, it.warmup, it.groupId).joinToString("|") }
        ?: "${requireNotNull(newSetId)}|${workoutExercise.entryLoadUnit}|$groupId|$targetSetId"
    key(draftKey) {
        SetEditDialogContent(env, workoutId, workoutExercise, set, newSetTime, newSetId, groupId, targetSetId, onDismiss)
    }
}

@Composable
private fun SetEditDialogContent(
    env: AppEnv,
    workoutId: String,
    workoutExercise: WorkoutExercise,
    set: LoggedSet?,
    newSetTime: Long,
    newSetId: String?,
    groupId: String?,
    targetSetId: String?,
    onDismiss: () -> Unit
) {
    val exercise = workoutExercise.exercise
    val targetSet = targetSetId?.let { id -> workoutExercise.sets.find { it.id == id } }
    val group = groupId?.let { id -> workoutExercise.setGroups.find { it.id == id } }
    val stages = groupId?.let { workoutExercise.stages(it) }.orEmpty()
    val stageNumber = set?.let { stages.indexOf(it) + 1 }?.takeIf { it > 0 } ?: (stages.size + 1)
    // The first stage is the set itself; the ones after it are its drops (or mini-sets), numbered from 1.
    val stageName = group?.let { if (stageNumber == 1) "set" else "${it.method.stageNoun} ${stageNumber - 1}" }
    var unit by rememberSaveable {
        mutableStateOf(set?.loadUnit ?: targetSet?.loadUnit ?: stages.lastOrNull()?.loadUnit ?: workoutExercise.entryLoadUnit)
    }
    var kg by rememberSaveable { mutableStateOf(set?.loadValue?.let(::formatKg) ?: "") }
    var reps by rememberSaveable { mutableStateOf(set?.reps?.toString() ?: "") }
    var rir by rememberSaveable { mutableStateOf(set?.rir?.let(::formatKg) ?: "") }
    var warmup by rememberSaveable { mutableStateOf(set?.warmup ?: false) }
    val setId = set?.id ?: requireNotNull(newSetId)
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var addingDrop by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    var menu by remember { mutableStateOf(false) }
    var validation by remember { mutableStateOf<SetValidation.Invalid?>(null) }
    var validationAttempt by remember { mutableStateOf(0) }
    // A restored "add missed set" dialog whose set already committed is finished; saving again would overwrite it.
    val alreadyAdded = set == null && workoutExercise.sets.any { it.id == setId }
    // A stage whose set or target was deleted underneath has nothing left to belong to.
    val groupGone = (groupId != null && targetSetId == null && group == null) ||
        (targetSetId != null && targetSet == null)
    LaunchedEffect(alreadyAdded, groupGone) { if (alreadyAdded || groupGone) onDismiss() }
    if (alreadyAdded || groupGone) return

    addingDrop?.let { (dropGroupId, dropSetId) ->
        if (set != null) {
            SetEditDialog(
                env = env,
                workoutId = workoutId,
                workoutExercise = workoutExercise,
                set = null,
                newSetTime = newSetTime,
                newSetId = dropSetId,
                groupId = dropGroupId,
                targetSetId = set.id,
                onDismiss = {
                    addingDrop = null
                    onDismiss()
                }
            )
            return
        }
    }

    if (confirmDelete && set != null) {
        ConfirmDialog(
            title = if (stageName != null) "Delete $stageName?" else "Delete this set?",
            text = if (group != null) {
                "${setText(set, exercise)} will be removed from this ${methodPhrase(group.method)}. The other " +
                    "stages keep their values and times." + (if (stages.size == 1) " It is the only stage, so the set is removed." else "") +
                    " This can't be undone."
            } else "${setText(set, exercise)} will be removed from ${exercise.name}. This can't be undone.",
            confirmLabel = if (group != null && stageNumber > 1) "Delete ${group.method.stageNoun}" else "Delete set",
            destructive = true,
            busy = env.runner.looksBusy(),
            error = error,
            onDismiss = { confirmDelete = false },
            onConfirm = {
                env.runner.run(
                    Action.DeleteSet(workoutId, workoutExercise.id, set.id),
                    onError = { error = it }
                ) { onDismiss() }
            }
        )
        return
    }

    val addingDropToSingle = set == null && targetSet != null
    val addingDropStage = addingDropToSingle || (set == null && group?.method == com.rebuild.domain.SetMethod.DROP)
    val entries = workoutExercise.workEntries()
    val singleIndex = if (set != null && group == null && !set.warmup) {
        entries.indexOfFirst { it is WorkEntry.Single && it.set.id == set.id }
    } else -1
    val canAddDropHere = set != null && group == null && !set.warmup && exercise.takesLoad && workoutExercise.openGroup() == null
    val canJoinPrevious = set != null && group == null && !set.warmup && singleIndex > 0 &&
        workoutExercise.joinDropRefusal(null, set.id) == null
    val dropAnchor = when {
        addingDropToSingle -> targetSet
        set == null && group?.method == com.rebuild.domain.SetMethod.DROP -> stages.lastOrNull()
        else -> null
    }?.takeIf { it.loadValue != null || it.plates != null }
        ?.let { "Dropping from ${loadText(it.loadValue, it.loadUnit, it.plates, exercise)}" }

    fun save() {
        val parsed = validateSet(exercise, kg, reps, rir, unit)
        val input = when (parsed) {
            is SetValidation.Invalid -> { validation = parsed; validationAttempt++; return }
            is SetValidation.Valid -> parsed.input
        }
        validation = null
        error = null
        val action = if (set == null && groupId != null) {
            Action.AddStage(workoutId, workoutExercise.id, groupId, setId, input.kg, input.reps, input.rir, newSetTime,
                unit, input.plates, targetSetId = targetSetId)
        } else {
            Action.SaveSet(
                workoutId = workoutId,
                exerciseId = workoutExercise.id,
                setId = setId,
                kg = input.kg,
                reps = input.reps,
                rir = input.rir,
                warmup = warmup && groupId == null,
                now = set?.completedAt ?: newSetTime,
                loadUnit = unit,
                plates = input.plates
            )
        }
        env.runner.run(action, onError = { error = it }) { onDismiss() }
    }

    AdaptiveDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    when {
                        addingDropToSingle -> "Add a drop"
                        group != null && set == null -> "Add a ${group.method.stageNoun}"
                        group != null -> "Edit $stageName"
                        set == null -> "Add a missed set"
                        else -> "Edit set"
                    },
                    modifier = Modifier.weight(1f).padding(top = if (set != null) 6.dp else 0.dp)
                )
                if (set != null) Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp).testTag("set-edit-more")) {
                        RebuildIcon(R.drawable.ic_ellipsis_vertical, contentDescription = "More set actions",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (canAddDropHere) DropdownMenuItem(
                            text = {
                                Column(Modifier.padding(vertical = 4.dp)) {
                                    Text("Add a drop", style = MaterialTheme.typography.bodyLarge)
                                    Text("Lighter weight, part of this set", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            },
                            onClick = {
                                menu = false
                                addingDrop = newId() to newId()
                            },
                            enabled = !env.runner.busy,
                            modifier = Modifier.heightIn(min = 56.dp).testTag("set-edit-add-drop")
                        )
                        if (canJoinPrevious) DropdownMenuItem(
                            text = {
                                Column(Modifier.padding(vertical = 4.dp)) {
                                    Text("Move into set $singleIndex as a drop", style = MaterialTheme.typography.bodyLarge)
                                    Text("Merges set ${singleIndex + 1} into set $singleIndex; all values are kept",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            },
                            onClick = {
                                menu = false
                                error = null
                                env.runner.run(
                                    Action.JoinDropsToSet(workoutId, workoutExercise.id, newId(), setId = set.id),
                                    onError = { error = it }
                                ) { onDismiss() }
                            },
                            enabled = !env.runner.looksBusy(),
                            modifier = Modifier.heightIn(min = 56.dp).testTag("set-edit-join-drop")
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (group != null && stageNumber > 1) "Delete ${group.method.stageNoun}" else "Delete set",
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = { menu = false; confirmDelete = true },
                            enabled = !env.runner.busy,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("set-edit-delete")
                        )
                    }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${exercise.name} · ${loadingDescription(exercise, unit)}", style = MaterialTheme.typography.bodyMedium)
                if (dropAnchor != null) {
                    Text(dropAnchor, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (exercise.takesLoad && !addingDropStage) {
                    LoadUnitSelector(unit, exercise.loadUnitOptions(), enabled = !env.runner.busy) {
                        if (it != unit) { unit = it; kg = ""; validation = null }
                    }
                    if (unit == LoadUnit.PLATES) Text(PLATES_HELP, style = MaterialTheme.typography.bodySmall)
                }
                SetFields(exercise, kg, { kg = it }, reps, { reps = it }, rir, { rir = it }, ::save, "edit",
                    validation, validationAttempt, unit = unit)
                if (group == null && !addingDropToSingle) {
                    CheckRow("Warm-up set", warmup, { warmup = it })
                }
                ErrorText(error)
            }
        },
        confirmButton = { TextButton(onClick = ::save, enabled = !env.runner.looksBusy()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun CustomExerciseDialog(
    env: AppEnv,
    onDismiss: () -> Unit,
    measure: Measure? = null,
    /** The muscle of the exercise being replaced, so the new one is offered beside it in quick lists afterwards. */
    muscleHint: MuscleGroup = MuscleGroup.UNKNOWN,
    onCreated: (Exercise) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var chosenMeasure by rememberSaveable { mutableStateOf(measure ?: Measure.REPS) }
    val how = measure ?: chosenMeasure
    var loading by rememberSaveable { mutableStateOf(LoadingType.EXTERNAL) }
    var perDumbbell by rememberSaveable { mutableStateOf(false) }
    var equipment by rememberSaveable { mutableStateOf(Equipment.UNKNOWN) }
    var muscle by rememberSaveable {
        mutableStateOf(if (muscleHint == MuscleGroup.UNKNOWN && measure == Measure.CARDIO) MuscleGroup.FULL_BODY else muscleHint)
    }
    // Filled in by a choice above (Bodyweight loading, Cardio) rather than by the lifter, so undoing that choice
    // clears them again; one the lifter picked is never cleared behind their back.
    var autoEquipment by rememberSaveable { mutableStateOf(false) }
    var autoMuscle by rememberSaveable { mutableStateOf(false) }
    val id by rememberSaveable { mutableStateOf("custom-${newId()}") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    // Shown under the muscle and equipment rows, beside what is missing, rather than at the foot of the dialog.
    var metadataError by rememberSaveable { mutableStateOf<String?>(null) }
    var failedTries by remember { mutableIntStateOf(0) }
    val metadataBounds = remember { BringIntoViewRequester() }
    LaunchedEffect(failedTries) { if (failedTries > 0) metadataBounds.bringIntoView() }

    fun recheck() {
        if (metadataError != null) metadataError = metadataMissing(equipment, muscle)
    }

    fun chooseLoading(type: LoadingType) {
        loading = type
        if (type == LoadingType.BODYWEIGHT && equipment == Equipment.UNKNOWN) {
            equipment = Equipment.BODYWEIGHT
            autoEquipment = true
        } else if (type != LoadingType.BODYWEIGHT && autoEquipment) {
            equipment = Equipment.UNKNOWN
            autoEquipment = false
        }
        recheck()
    }

    fun chooseMeasure(type: Measure) {
        chosenMeasure = type
        // Cardio works the whole body, as every cardio exercise in the library does.
        if (type == Measure.CARDIO && muscle == MuscleGroup.UNKNOWN) {
            muscle = MuscleGroup.FULL_BODY
            autoMuscle = true
        } else if (type != Measure.CARDIO && autoMuscle) {
            muscle = MuscleGroup.UNKNOWN
            autoMuscle = false
        }
        recheck()
    }

    fun save() {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            error = "Give the exercise a name."
            return
        }
        error = null
        // Every exercise names its muscle and equipment, so it groups with and swaps beside similar ones.
        metadataMissing(equipment, muscle)?.let {
            metadataError = it
            failedTries++
            return
        }
        // Cardio never records a load, so it is saved as bodyweight.
        val loadedAs = if (how == Measure.CARDIO) LoadingType.BODYWEIGHT else loading
        val exercise = Exercise(id, trimmed, loadedAs, perDumbbell && loadedAs == LoadingType.EXTERNAL, custom = true,
            equipment = equipment, primaryMuscle = muscle, measure = how,
            // New exercises start in the lifting unit chosen in More; plates are a choice made per machine.
            preferredLoadUnit = env.state.liftingUnit.loadUnit)
        env.runner.run(Action.AddExercise(exercise), onError = { error = it }) { onCreated(exercise) }
    }

    AdaptiveDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom exercise") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InputField(
                    value = name,
                    onValueChange = { name = it },
                    label = "Name",
                    modifier = Modifier.fillMaxWidth()
                )
                Text("How is it measured?", style = MaterialTheme.typography.labelLarge)
                if (measure == null) {
                    Column(Modifier.selectableGroup().testTag("custom-measure")) {
                        RadioRow("Sets of reps", how == Measure.REPS, { chooseMeasure(Measure.REPS) },
                            supporting = "Reps with a load, like most strength exercises", index = 0, count = 4)
                        RadioRow("Timed sets", how == Measure.TIMED, { chooseMeasure(Measure.TIMED) },
                            supporting = "Holds such as a plank: each set's time, with a load if it has one", index = 1, count = 4)
                        RadioRow("Distance sets", how == Measure.DISTANCE, { chooseMeasure(Measure.DISTANCE) },
                            supporting = "Carries and sled pushes: each set's distance, with its time and load if wanted",
                            index = 2, count = 4)
                        RadioRow("Cardio", how == Measure.CARDIO, { chooseMeasure(Measure.CARDIO) },
                            supporting = "Running, cycling or rowing: time, distance or both, never a load", index = 3, count = 4)
                    }
                    Text("How it is measured can't change later, so its records keep their meaning.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text("${customMeasureTitle(measure)}, like the exercise it replaces.",
                        style = MaterialTheme.typography.bodyMedium)
                }
                // Muscle first: it decides which swaps offer this exercise, and arrives filled in from a plan slot.
                Column(Modifier.bringIntoViewRequester(metadataBounds)) {
                    EnumChoice("Primary muscle", muscleChoice(muscle), knownMuscles, { it.title },
                        Modifier.testTag("custom-muscle"), index = 0, count = 2,
                        unset = muscle == MuscleGroup.UNKNOWN, missing = metadataError != null) {
                        muscle = it
                        autoMuscle = false
                        recheck()
                    }
                    EnumChoice("Equipment", equipmentChoice(equipment), knownEquipment, { it.title },
                        Modifier.testTag("custom-equipment"), index = 1, count = 2,
                        unset = equipment == Equipment.UNKNOWN, missing = metadataError != null) {
                        equipment = it
                        autoEquipment = false
                        if (it != Equipment.DUMBBELL) perDumbbell = false
                        recheck()
                    }
                    if (metadataError != null) Spacer(Modifier.height(6.dp))
                    ErrorText(metadataError)
                }
                if (how == Measure.CARDIO) Text(
                    "Bodyweight for running or walking outdoors; Machine for a treadmill, bike or rower.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (how != Measure.CARDIO) {
                    Text("How is it loaded?", style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(top = 8.dp))
                    Column(Modifier.selectableGroup()) {
                        RadioRow("External weight", loading == LoadingType.EXTERNAL, { chooseLoading(LoadingType.EXTERNAL) },
                            supporting = "Kg, or plates for a cable or stack machine", index = 0, count = 3)
                        RadioRow("Bodyweight", loading == LoadingType.BODYWEIGHT, { chooseLoading(LoadingType.BODYWEIGHT) },
                            supporting = if (how == Measure.REPS) {
                                "Reps only; add a separate external exercise for weighted versions"
                            } else "No weight recorded; add a separate external exercise for weighted versions",
                            index = 1, count = 3)
                        RadioRow("Assisted", loading == LoadingType.ASSISTANCE, { chooseLoading(LoadingType.ASSISTANCE) },
                            supporting = "Log the assistance kg; less assistance is harder", index = 2, count = 3)
                    }
                    Text("Each loading type keeps its own history, so results stay comparable.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (how != Measure.CARDIO && loading == LoadingType.EXTERNAL && equipment == Equipment.DUMBBELL) CheckRow(
                    "kg per dumbbell", perDumbbell, { perDumbbell = it },
                    supporting = "Log the weight of one dumbbell"
                )
                if (how != Measure.CARDIO && loading == LoadingType.EXTERNAL && (equipment == Equipment.CABLE || equipment == Equipment.STACK_MACHINE)) Text(
                    "Cable and Stack machine can log plates per stack. Choose them only for a real pin-loaded stack.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ErrorText(error)
            }
        },
        confirmButton = { TextButton(onClick = ::save, enabled = !env.runner.looksBusy()) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/**
 * Shared editor for today's changes and saved plan changes: exercise choice, set count,
 * rest, and an explicit acknowledgement when going above the advisory upper.
 */
/**
 * Grouped radio list of swap suggestions plus "All exercises" and "New exercise" action rows, shared by
 * [TargetEditorFields] (Adjust today, Edit plan) and [PlanAdditionDialog].
 */
@Composable
internal fun SwapChoiceSection(
    env: AppEnv,
    options: List<Exercise>,
    swapGroups: List<SwapGroup>,
    currentId: String,
    selectedId: String,
    onSelect: (String) -> Unit,
    swapLocked: String? = null,
    measure: Measure = Measure.REPS,
    swapMuscle: MuscleGroup = MuscleGroup.UNKNOWN,
    exerciseLabel: String = "Exercise",
    marked: Set<String> = emptySet(),
    markedLabel: String = "in this workout",
    browseInitialMuscle: MuscleGroup? = null
) {
    var addingCustom by rememberSaveable { mutableStateOf(false) }
    var browsing by rememberSaveable { mutableStateOf(false) }
    var moreExpanded by rememberSaveable(currentId) { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    EditorSection(exerciseLabel)
    if (swapLocked != null) {
        Text(swapLocked, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    }
    if (swapGroups.isNotEmpty()) {
        val current = env.exercise(currentId)
        val inGroups = swapGroups.flatMap { it.suggestions }.map { it.exercise.id }.toSet()
        val selected = env.exercise(selectedId)
        val topRows = buildList {
            if (current != null && (current.measure == measure || current.id == selectedId)) add(current)
            if (selected != null && selected.id != currentId && selected.id !in inGroups) add(selected)
        }
        Column(Modifier.fillMaxWidth().selectableGroup()) {
            topRows.forEachIndexed { i, option ->
                RadioRow(
                    text = option.name,
                    supporting = listOfNotNull(
                        "Current".takeIf { option.id == currentId },
                        loadingShort(option).takeIf { it != "external" },
                        "custom".takeIf { option.custom }
                    ).joinToString(" · ").ifEmpty { null },
                    selected = option.id == selectedId,
                    locked = swapLocked != null,
                    enabled = swapLocked == null || option.id == selectedId,
                    index = i, count = topRows.size,
                    onClick = { onSelect(option.id) }
                )
            }
            if (swapLocked == null) {
                val hasHigherGroups = swapGroups.any { it.kind != SwapGroupKind.SAME_MUSCLE }
                swapGroups.forEach { group ->
                    val collapsible = group.kind == SwapGroupKind.SAME_MUSCLE && hasHigherGroups && group.suggestions.size > 4
                    if (collapsible) {
                        val selectedInGroup = group.suggestions.any { it.exercise.id == selectedId }
                        LaunchedEffect(selectedInGroup) { if (selectedInGroup) moreExpanded = true }
                        val expanded = moreExpanded
                        Row(
                            Modifier
                                .padding(top = 8.dp)
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(tonalFill())
                                .testTag("expand-more-muscle")
                                .clickable(role = Role.Button) { moreExpanded = !moreExpanded }
                                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${group.title} (${group.suggestions.size})",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = scheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Chevron(expanded, tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = expanded,
                            enter = com.rebuild.ui.theme.Motion.expand(),
                            exit = com.rebuild.ui.theme.Motion.collapse()
                        ) {
                            Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                                group.suggestions.forEachIndexed { i, suggestion ->
                                    RadioRow(
                                        text = suggestion.exercise.name,
                                        supporting = swapSuggestionSupporting(suggestion),
                                        selected = suggestion.exercise.id == selectedId,
                                        index = i, count = group.suggestions.size,
                                        onClick = { onSelect(suggestion.exercise.id) }
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            group.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 10.dp, bottom = 4.dp).semantics { heading() }
                        )
                        group.suggestions.forEachIndexed { i, suggestion ->
                            RadioRow(
                                text = suggestion.exercise.name,
                                supporting = swapSuggestionSupporting(suggestion),
                                selected = suggestion.exercise.id == selectedId,
                                index = i, count = group.suggestions.size,
                                onClick = { onSelect(suggestion.exercise.id) }
                            )
                        }
                    }
                }
            }
        }
    } else {
        // Only exercises measured the same way can take its place.
        val shown = (options + listOfNotNull(env.exercise(selectedId))).distinctBy { it.id }
            .filter { it.measure == measure || it.id == selectedId }
        // The choices as one grouped list (a radio group for screen readers), then the ways to every other exercise as a
        // group of their own, so neither reads as part of the other and the body holds no loose pills.
        // RadioRow draws its own 2 dp seam above each row after the first.
        Column(Modifier.fillMaxWidth().selectableGroup()) {
            shown.forEachIndexed { i, option ->
                RadioRow(
                    text = option.name,
                    // "external" is the ordinary case, so only a load that changes what gets logged is spelled out.
                    supporting = listOfNotNull(loadingShort(option).takeIf { it != "external" }, "custom".takeIf { option.custom })
                        .joinToString(" · ").ifEmpty { null },
                    selected = option.id == selectedId,
                    locked = swapLocked != null,
                    enabled = swapLocked == null || option.id == selectedId,
                    index = i, count = shown.size,
                    onClick = { onSelect(option.id) }
                )
            }
        }
    }
    if (swapLocked == null) {
        Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            EditorActionRow(R.drawable.ic_search, "All exercises", groupShape(0, 1), chevron = true) { browsing = true }
            EditorActionRow(R.drawable.ic_plus, "New exercise", groupShape(1, 1)) { addingCustom = true }
        }
    }
    if (addingCustom) {
        CustomExerciseDialog(env, onDismiss = { addingCustom = false }, measure = measure,
            muscleHint = swapMuscle.takeIf { it != MuscleGroup.UNKNOWN }
                ?: env.exercise(selectedId)?.primaryMuscle ?: MuscleGroup.UNKNOWN) {
            addingCustom = false
            onSelect(it.id)
        }
    }
    if (browsing) ExerciseLibraryPicker(
        env,
        onDismiss = { browsing = false },
        marked = marked,
        markedLabel = markedLabel,
        measure = measure,
        initialMuscle = browseInitialMuscle
    ) {
        browsing = false
        onSelect(it.id)
    }
}

@Composable
internal fun TargetEditorFields(
    env: AppEnv,
    options: List<Exercise>,
    selectedId: String,
    onSelect: (String) -> Unit,
    swapLocked: String?,
    sets: Int,
    onSets: (Int) -> Unit,
    rest: String,
    onRest: (String) -> Unit,
    baselineSets: Int?,
    upperSets: Int?,
    allowAboveCap: Boolean,
    onAllowAboveCap: (Boolean) -> Unit,
    measure: Measure = Measure.REPS,
    /** The muscle the quick swaps match on, so an exercise made here shows up among them next time. */
    swapMuscle: MuscleGroup = MuscleGroup.UNKNOWN,
    /** Grouped swap suggestions; when non-empty, replaces the flat [options] list with labelled groups. */
    swapGroups: List<SwapGroup> = emptyList(),
    /** The starting exercise being edited, kept visible so the user can return to it after tapping another option. */
    currentId: String = selectedId,
    /** Section heading for the exercise picker (e.g. a slot's own muscle label like "Side delts"). */
    exerciseLabel: String = "Exercise",
    marked: Set<String> = emptySet(),
    markedLabel: String = "in this workout"
) {
    val scheme = MaterialTheme.colorScheme
    SwapChoiceSection(
        env = env,
        options = options,
        swapGroups = swapGroups,
        currentId = currentId,
        selectedId = selectedId,
        onSelect = onSelect,
        swapLocked = swapLocked,
        measure = measure,
        swapMuscle = swapMuscle,
        exerciseLabel = exerciseLabel,
        marked = marked,
        markedLabel = markedLabel
    )
    Spacer(Modifier.height(8.dp))
    EditorSection(if (measure == Measure.CARDIO) "Rest" else "Sets and rest")
    val restLabel = if (measure == Measure.CARDIO) "Rest when you start one" else "Rest between sets"
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        // Cardio has a total time or distance instead of sets.
        val last = if (measure != Measure.CARDIO) 1 else 0
        if (measure != Measure.CARDIO) {
            SetsRow(
                when (measure) {
                    Measure.TIMED -> "Timed sets"
                    Measure.DISTANCE -> "Distance sets"
                    else -> "Working sets"
                },
                sets, onSets,
                note = baselineSets?.let { "Baseline $it" + (upperSets?.let { u -> " · up to $u is optional, not a target" } ?: "") },
                shape = groupShape(0, last)
            )
        }
        RestRow(rest, onRest, restLabel, groupShape(last, last), Modifier.testTag("exercise-rest"))
    }
    androidx.compose.animation.AnimatedVisibility(
        visible = upperSets != null && sets > upperSets,
        enter = com.rebuild.ui.theme.Motion.expand(),
        exit = com.rebuild.ui.theme.Motion.collapse()
    ) {
        // Advisory, not an error: a neutral note with the choice inside it, never the alarm red.
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tonalFill())
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(start = 16.dp, end = 16.dp, top = 14.dp)
        ) {
            Text("Above the advisory upper", style = MaterialTheme.typography.titleSmall, color = accentText())
            Text(
                "$sets sets is more than the optional upper of ${upperSets ?: 0}. More volume isn't needed for progress " +
                    "and adds fatigue.",
                style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
            CheckRow("I understand: allow $sets sets", allowAboveCap, onAllowAboveCap, modifier = Modifier.testTag("allow-above-cap"))
        }
    }
}

/** "Sets of reps", "Timed sets", "Distance sets" or "Cardio": how an exercise is measured, as the library says it. */
internal fun customMeasureTitle(measure: Measure): String = when (measure) {
    Measure.REPS -> "Sets of reps"
    Measure.TIMED -> "Timed sets"
    Measure.DISTANCE -> "Distance sets"
    Measure.CARDIO -> "Cardio"
}

internal fun parseRest(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in REST_SECONDS_RANGE }

/** Loads above this, with no history to compare against, are worth a second look before saving. */
private const val FIRST_LOAD_CEILING_KG = 250.0
private const val FIRST_LOAD_CEILING_LB = 550.0
private const val FIRST_LOAD_CEILING_PLATES = 30.0
/** Reps above this are rare enough to confirm. */
private const val UNLIKELY_REPS = 50

/**
 * A reason to double-check [input] before it is saved, or null when it looks ordinary. Compares the load with the
 * heaviest earlier set of the same exercise in the same unit: more than twice that is likely a typo. With no history, a
 * fixed ceiling stands in. Never blocks a save: the lifter confirms and it's kept as typed.
 */
internal fun unlikelySetReason(state: AppState, we: WorkoutExercise, input: SetInput): String? {
    val unit = we.entryLoadUnit
    val load = if (unit == LoadUnit.PLATES) input.plates?.toDouble() else input.kg
    val symbol = if (unit == LoadUnit.PLATES) "plates" else unit.massSymbol()
    if (load != null && load > 0 && we.exercise.loading != LoadingType.ASSISTANCE) {
        val earlier = state.workouts.asSequence()
            .flatMap { it.exercises.asSequence() }
            .filter { it.exercise.id == we.exercise.id }
            .flatMap { it.sets.asSequence() }
            .filter { it.loadUnit == unit && !it.warmup }
            .mapNotNull { it.loadValue }
            .maxOrNull()
        val shown = formatKg(load)
        if (earlier != null && earlier > 0 && load > earlier * 2) {
            return "$shown $symbol is more than twice your heaviest ${we.exercise.name} so far (${formatKg(earlier)} $symbol)."
        }
        val ceiling = when (unit) {
            LoadUnit.LB -> FIRST_LOAD_CEILING_LB
            LoadUnit.PLATES -> FIRST_LOAD_CEILING_PLATES
            else -> FIRST_LOAD_CEILING_KG
        } / if (we.exercise.perDumbbell) 2 else 1
        if (earlier == null && load > ceiling) return "$shown $symbol is a lot for ${we.exercise.name}."
    }
    if (input.reps > UNLIKELY_REPS) return "${input.reps} reps is a lot for one set."
    return null
}


/** A section heading inside an editor dialog: quiet, and a heading for screen readers. */
@Composable
private fun EditorSection(title: String) {
    Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { heading() })
}

/** The end of the exercise list: a way to another exercise, drawn as a row of the same group. */
@Composable
internal fun EditorActionRow(
    @androidx.annotation.DrawableRes icon: Int,
    label: String,
    shape: androidx.compose.ui.graphics.Shape,
    chevron: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape).background(tonalFill())
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RebuildIcon(icon, contentDescription = null, tint = accentText())
        Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = scheme.onSurface,
            modifier = Modifier.weight(1f).padding(start = 16.dp))
        if (chevron) RebuildIcon(R.drawable.ic_chevron_right, contentDescription = null, tint = scheme.onSurfaceVariant)
    }
}

/**
 * The set count as the row's loudest thing: a narrow bold numeral between two round buttons. Above 130% text the
 * buttons drop under the label, so the label and its note never squeeze into a sliver beside them.
 */
@Composable
private fun SetsRow(
    label: String,
    value: Int,
    onChange: (Int) -> Unit,
    note: String?,
    shape: androidx.compose.ui.graphics.Shape
) {
    val scheme = MaterialTheme.colorScheme
    val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    val counter: @Composable () -> Unit = { Counter(label, value, TARGET_SETS_RANGE, onChange) }
    Column(Modifier.fillMaxWidth().clip(shape).background(tonalFill()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (large) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
            counter()
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface, modifier = Modifier.weight(1f))
                counter()
            }
        }
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    }
}

/** Rest as a row of the group: its value trails, and a tap opens the same wheels the old field did. */
@Composable
private fun RestRow(
    seconds: String,
    onSeconds: (String) -> Unit,
    label: String,
    shape: androidx.compose.ui.graphics.Shape,
    modifier: Modifier = Modifier
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val value = seconds.trim().toIntOrNull()
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape).background(tonalFill())
            .clickable { picking = true }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = label
                stateDescription = value?.let { spokenDuration(it) } ?: "not set"
                onClick(label = "Choose time") { picking = true; true }
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val shown = value?.let { if (it == 0) "0:00" else formatRest(it) } ?: "Choose"
        val valueStyle = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum")
        // Above 130% text the time sits under its label, so the label isn't squeezed to a word a line beside it.
        if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
                Text(shown, style = valueStyle, color = accentText(), maxLines = 1, softWrap = false)
            }
        } else {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface, modifier = Modifier.weight(1f))
            Text(shown, style = valueStyle, color = accentText(), maxLines = 1, softWrap = false,
                modifier = Modifier.padding(start = 12.dp))
        }
        RebuildIcon(R.drawable.ic_chevron_right, contentDescription = null, tint = scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp))
    }
    if (picking) DurationPickerDialog(
        title = label, initialSeconds = value, maxSeconds = REST_SECONDS_RANGE.last, allowBlank = true,
        onDismiss = { picking = false },
        onPick = { picked -> onSeconds(picked?.toString() ?: ""); picking = false }
    )
}
