package com.rebuild.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import com.rebuild.ui.theme.Motion
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.navigationBarsPadding
import android.content.res.Configuration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.rebuild.R
import com.rebuild.domain.Action
import com.rebuild.domain.EntrySuggestion
import com.rebuild.domain.LoadUnit
import com.rebuild.domain.PrefillSource
import com.rebuild.domain.SetMethod
import com.rebuild.domain.WorkEntry
import com.rebuild.domain.Workout
import com.rebuild.domain.WorkoutExercise
import com.rebuild.domain.dropTarget
import com.rebuild.domain.lastStage
import com.rebuild.domain.openGroup
import com.rebuild.domain.stages
import com.rebuild.domain.workEntries
import kotlin.math.roundToInt

/** What the next entry in the dock will log. Mutually exclusive so invalid combinations cannot occur. */
internal enum class EntryMode { NORMAL, WARMUP, DROP, REST_PAUSE }

/**
 * The unsaved next set or stage. It is hoisted above the dock/inline placement so moving the entry never loses
 * typed values, and it is keyed by the exercise's saved sets and groups so a commit (or a restore) always starts a
 * fresh draft. [mode] applies to a new entry; an open group decides its own type.
 */
@Stable
internal class EntryDraft(
    kg: String,
    reps: String,
    rir: String,
    mode: EntryMode,
    pendingSetId: String,
    error: String?,
    extra: Boolean,
    pendingGroupId: String
) {
    var kg by mutableStateOf(kg)
    var reps by mutableStateOf(reps)
    var rir by mutableStateOf(rir)
    var mode by mutableStateOf(mode)
    /** Stable until this set is saved, so a retry after an error can't create a duplicate. */
    var pendingSetId by mutableStateOf(pendingSetId)
    var error by mutableStateOf(error)
    var extra by mutableStateOf(extra)
    /** Stable until a new drop or rest-pause set is saved, like [pendingSetId]. */
    var pendingGroupId by mutableStateOf(pendingGroupId)
    var validation by mutableStateOf<SetValidation.Invalid?>(null)
    var validationAttempt by mutableIntStateOf(0)

    /** Whether the fields still hold exactly what [suggestion] offered, i.e. nothing was typed over it. */
    fun shows(suggestion: EntrySuggestion?): Boolean =
        kg == suggestion.kgText() && reps == suggestion.repsText()

    fun fill(suggestion: EntrySuggestion?) {
        kg = suggestion.kgText()
        reps = suggestion.repsText()
    }

    companion object {
        private fun EntrySuggestion?.kgText() = this?.set?.loadValue?.let(::formatKg) ?: ""
        private fun EntrySuggestion?.repsText() = this?.takeIf { it.withReps }?.set?.reps?.toString() ?: ""

        /** Suggestions only fill the fields; nothing is saved without an explicit Log tap. */
        fun fresh(suggestion: EntrySuggestion?) = EntryDraft(
            kg = suggestion.kgText(),
            reps = suggestion.repsText(),
            rir = "",
            mode = EntryMode.NORMAL,
            pendingSetId = newId(),
            error = null,
            extra = false,
            pendingGroupId = newId()
        )

        val Saver: Saver<EntryDraft, Any> = listSaver(
            save = {
                listOf(it.kg, it.reps, it.rir, it.mode.name, it.pendingSetId, it.error ?: "", it.extra, it.pendingGroupId)
            },
            restore = {
                EntryDraft(
                    kg = it[0] as String,
                    reps = it[1] as String,
                    rir = it[2] as String,
                    mode = EntryMode.entries.find { m -> m.name == (it[3] as? String) } ?: EntryMode.NORMAL,
                    pendingSetId = it[4] as String,
                    error = (it[5] as String).ifEmpty { null },
                    extra = it[6] as Boolean,
                    pendingGroupId = (it.getOrNull(7) as? String)?.takeIf { id -> id.isNotEmpty() } ?: newId()
                )
            }
        )
    }
}

/**
 * The draft for [draftKey]. The key is folded into the saved-state key, so a draft saved before a background
 * commit is never restored over newer state after process recreation (rememberSaveable inputs alone aren't
 * checked on restore).
 */
@Composable
internal fun rememberEntryDraft(draftKey: String, suggestion: EntrySuggestion?): EntryDraft =
    confinedKey(draftKey) {
        rememberSaveable(saver = EntryDraft.Saver) {
            EntryDraft.fresh(suggestion)
        }
    }

/**
 * key() wrapped in a constant outer group. With Compose 1.8.0, a changed key() placed directly in a composable's
 * group and followed there by a changed remember left later content lambdas un-invalidated (seen as a workout
 * showing the previous exercise), so every changing key gets a group of its own.
 */
@Composable
internal inline fun <T> confinedKey(value: Any?, content: @Composable () -> T): T =
    key("confined-key") { key(value) { content() } }

/**
 * Where the fields' values came from, when that's worth saying; a normal set offered for a rest-pause stage or a
 * matching drop from last time says so. Last time's matching normal set sits in the ledger right above, so it goes unsaid.
 */
internal fun prefillText(suggestion: EntrySuggestion?, method: SetMethod?, dropping: Boolean = false): String? {
    suggestion ?: return null
    if (dropping) return if (suggestion.source == PrefillSource.LAST_TIME) "from last time" else null
    val normal = method != null && suggestion.set.groupId == null
    return when {
        suggestion.source == PrefillSource.LAST_TIME -> if (normal) "prefilled from last time's normal set" else null
        suggestion.withReps -> if (normal) "prefilled from today's last normal set" else "prefilled from this workout"
        else -> "load from the stage before"
    }
}

/** Short anchor shown in drop context ("from 30", "from 8") when the load field starts blank. */
internal fun dropAnchorHint(target: WorkEntry?): String? {
    val stage = target?.lastStage ?: return null
    val value = if (stage.loadUnit == LoadUnit.PLATES) stage.plates?.toString()
    else stage.loadValue?.let(::formatKg)
    return value?.let { "from $it" }
}

/**
 * Fields, contextual chip (Warm-up or Drop), set type and Log for the next set. While an open rest-pause set is in
 * progress the same fields log its next mini-set, and Finish set closes it. [offered] is what the fields were
 * prefilled with; [suggestionFor] gives the prefill for another entry mode. [viewportHeight] is the scroll viewport
 * that hosts it.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun EntryPanel(
    env: AppEnv,
    workout: Workout,
    we: WorkoutExercise,
    draft: EntryDraft,
    offered: EntrySuggestion?,
    suggestionFor: (EntryMode) -> EntrySuggestion?,
    viewportHeight: Int,
    onFocusChange: (Boolean) -> Unit,
    /** In the bottom-pinned dock, where growth above the Log row moves the fields, never Log set. */
    pinned: Boolean = true
) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val compactLandscape = compactLandscapeInput()
    val large = LocalDensity.current.fontScale > 1.3f
    val restTipActive = !compactLandscape && !large && env.state.restTimer?.let {
        it.workoutId == workout.id && shouldShowRestBarTip(env.state, env.tips, it.shortPause)
    } == true
    val showSetTip = !compactLandscape && !restTipActive && shouldShowSetEntryTip(env.state, env.tips)
    var setTipSeen by rememberSaveable { mutableStateOf(false) }
    if (showSetTip && !setTipSeen) setTipSeen = true
    else if (Tip.SET_ENTRY in env.tips.dismissed && setTipSeen) setTipSeen = false
    val open = we.openGroup()
    val stagesLogged = open?.let { we.stages(it.id).size } ?: 0
    val entries = we.workEntries()
    val dropTarget = we.dropTarget(we.entryLoadUnit)
    val dropOrdinal = dropTarget?.let { entries.indexOf(it) + 1 }
    val dropNumber = when (dropTarget) {
        is WorkEntry.Group -> dropTarget.stages.size
        is WorkEntry.Single -> 1
        null -> 1
    }
    val effectiveMode = if (open != null) EntryMode.NORMAL
    else if (draft.mode == EntryMode.DROP && dropTarget == null) EntryMode.NORMAL
    else draft.mode
    val dropping = effectiveMode == EntryMode.DROP && dropTarget != null
    val warmup = effectiveMode == EntryMode.WARMUP
    val ordinal = when {
        open != null -> entries.indexOfFirst { it is WorkEntry.Group && it.group.id == open.id } + 1
        dropping -> requireNotNull(dropOrdinal)
        else -> entries.size + 1
    }
    val method = when {
        open != null -> open.method
        effectiveMode == EntryMode.REST_PAUSE -> SetMethod.REST_PAUSE
        else -> null
    }
    // Beyond a target or optional goal; without either, no set is extra. A drop continues a set already counted.
    val extra = !dropping && (we.targetSets?.let { ordinal > it } ?: false)
    var entryFocused by remember { mutableStateOf(false) }
    var confirmingFinish by rememberSaveable { mutableStateOf(false) }
    var unlikelyReason by rememberSaveable { mutableStateOf<String?>(null) }
    val entryBounds = remember { BringIntoViewRequester() }
    // Relocate after the hosting viewport is measured; IME insets read in composition can precede the resize.
    LaunchedEffect(entryFocused, viewportHeight) {
        if (entryFocused && viewportHeight > 0 && draft.validation == null) entryBounds.bringIntoView()
    }
    DisposableEffect(Unit) { onDispose { onFocusChange(false) } }

    fun selectMode(next: EntryMode) {
        if (next == effectiveMode) return
        val currentOffered = suggestionFor(effectiveMode)
        if (draft.shows(currentOffered)) draft.fill(suggestionFor(next))
        draft.mode = next
        draft.validation = null
        draft.error = null
    }

    fun cancelExtra() {
        draft.extra = false
        if (draft.mode != EntryMode.NORMAL) selectMode(EntryMode.NORMAL)
    }

    fun log(confirmed: Boolean = false) {
        if (env.runner.busy) return
        val parsed = validateSet(we.exercise, draft.kg, draft.reps, draft.rir, we.entryLoadUnit)
        val input = when (parsed) {
            is SetValidation.Invalid -> {
                draft.validation = parsed
                draft.validationAttempt++
                return
            }
            is SetValidation.Valid -> parsed.input
        }
        draft.validation = null
        if (!confirmed) {
            val reason = unlikelySetReason(env.state, we, input)
            if (reason != null) {
                unlikelyReason = reason
                return
            }
        }
        unlikelyReason = null
        draft.error = null
        // A committed id must never be reused for a new set: that would overwrite the logged one.
        if (workout.exercises.any { e -> e.sets.any { it.id == draft.pendingSetId } }) draft.pendingSetId = newId()
        val action = if (dropping) {
            if (workout.exercises.any { e -> e.setGroups.any { it.id == draft.pendingGroupId } }) {
                draft.pendingGroupId = newId()
            }
            Action.LogDrop(workout.id, we.id, draft.pendingGroupId, draft.pendingSetId, input.kg, input.reps, input.rir,
                env.clock(), we.entryLoadUnit, input.plates)
        } else if (method == null) {
            Action.SaveSet(workout.id, we.id, draft.pendingSetId, input.kg, input.reps, input.rir, warmup,
                env.clock(), loadUnit = we.entryLoadUnit, plates = input.plates)
        } else {
            if (open == null && workout.exercises.any { e -> e.setGroups.any { it.id == draft.pendingGroupId } }) {
                draft.pendingGroupId = newId()
            }
            Action.LogStage(workout.id, we.id, open?.id ?: draft.pendingGroupId, method, draft.pendingSetId,
                input.kg, input.reps, input.rir, env.clock(), we.entryLoadUnit, input.plates)
        }
        val savedId = draft.pendingSetId
        val started = env.runner.run(action, onError = {
            env.runner.ticked(savedId)
            draft.error = it
        }, cooldownMs = ActionRunner.NEW_SET_COOLDOWN_MS, tag = LOG_SET_TAG, onSaved = {
            // Once a set is saved after the tip was shown, retire any active set-entry tip (including a re-enabled
            // one) immediately so it never lingers or stacks with the rest-bar tip that follows.
            if (setTipSeen && shouldShowSetEntryTip(env.state, env.tips)) env.platform.dismissTip(Tip.SET_ENTRY)
        })
        // A short tick confirms the set is saved without looking at the screen: felt as the set first shows (the
        // frame after the first one that draws it), not when the write returns, which can be before or after that
        // frame, nor after the double-tap cooldown.
        if (started) env.runner.tickWhenShown(savedId)
    }

    fun finishGroup() {
        val group = open ?: return
        confirmingFinish = false
        draft.error = null
        env.runner.run(Action.FinishGroup(workout.id, we.id, group.id, env.clock()), onError = { draft.error = it })
    }

    @Composable fun Fields(modifier: Modifier) {
        val showTargetHints = !large && !dropping && !warmup && open == null
        Column(modifier) {
            SetFields(we.exercise, draft.kg, { draft.kg = it }, draft.reps, { draft.reps = it }, draft.rir,
                { draft.rir = it }, { log() }, "entry", draft.validation, draft.validationAttempt, showRirHint = false,
                unit = we.entryLoadUnit, stackOnError = false,
                repsHint = if (showTargetHints && we.minReps != null && we.maxReps != null) "${we.minReps}–${we.maxReps}" else null,
                rirHint = we.targetRir?.takeIf { showTargetHints }?.toString(),
                // A short landscape window keeps compact fields so the whole entry fits above the keyboard.
                prominent = !landscape)
        }
    }

    @Composable fun LogButton(modifier: Modifier) {
        val logModifier = modifier.heightIn(min = 56.dp).testTag("log-set")
        val label = when {
            env.runner.looksBusy(LOG_SET_TAG) -> "Saving…"
            open != null -> "Add ${open.method.stageNoun}"
            dropping -> "Log drop"
            method != null -> "Log stage 1"
            warmup -> "Log warm-up"
            else -> "Log set"
        }
        // Extra sets stay available but are never styled as the expected next step; drops and open stages are.
        if (extra && open == null) {
            OutlinedButton(onClick = { log() }, enabled = !env.runner.looksBusy(), modifier = logModifier) { Text(label, maxLines = 1) }
        } else {
            Button(onClick = { log() }, enabled = !env.runner.looksBusy(), modifier = logModifier) { Text(label, maxLines = 1) }
        }
    }

    @Composable fun FinishSetButton(modifier: Modifier) {
        OutlinedButton(
            onClick = {
                // Typed values that were never added as a stage are not silently dropped.
                if (draft.reps.isNotBlank() && !draft.shows(offered)) confirmingFinish = true else finishGroup()
            },
            enabled = !env.runner.looksBusy(),
            modifier = modifier.heightIn(min = 56.dp).testTag("finish-group")
        ) { Text("Finish set", maxLines = 1) }
    }

    @Composable fun ShortPause() {
        SecondaryButton(
            onClick = { env.runner.run(Action.StartShortPause(workout.id, we.id, SHORT_PAUSE_SECONDS, env.clock()),
                onError = { draft.error = it }) },
            enabled = !env.runner.looksBusy(),
            icon = R.drawable.ic_rest,
            modifier = Modifier.testTag("short-pause")
        ) { Text("${SHORT_PAUSE_SECONDS} s pause") }
    }

    // Before Set 1, the left thumb chip is Warm-up; once a loaded working set can take a drop, it becomes a Drop
    // toggle chip (which is also its own exit) and Warm-up moves into the Type menu.
    val showDropChip = open == null && method == null && dropTarget != null && !warmup
    val showLeftChip = open == null && method == null
    val leftChip = @Composable { modifier: Modifier ->
        if (showDropChip) {
            val desc = if (dropping) "Cancel drop on set $ordinal" else "Add drop to set ${dropOrdinal ?: ordinal}"
            ToggleChip(
                label = "Drop",
                selected = dropping,
                onToggle = {
                    if (dropping) {
                        if (draft.extra) cancelExtra() else selectMode(EntryMode.NORMAL)
                    } else {
                        selectMode(EntryMode.DROP)
                    }
                },
                modifier = modifier.testTag("entry-drop").semantics { contentDescription = desc }
            )
        } else {
            WarmupChip(warmup, {
                selectMode(if (warmup) EntryMode.NORMAL else EntryMode.WARMUP)
            }, modifier)
        }
    }
    val typeButton = @Composable {
        if (open == null) SetTypeButton(
            mode = effectiveMode,
            enabled = !env.runner.looksBusy(),
            onSelect = ::selectMode,
            named = landscape,
            dropOnto = dropOrdinal,
            showWarmupInMenu = dropTarget != null
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!landscape) {
            EntryContext(we, ordinal, extra, effectiveMode, open != null, open?.method ?: method, stagesLogged,
                dropNumber, dropAnchorHint(dropTarget), offered, onCancelExtra = ::cancelExtra, typeButton = typeButton)
        }
        TipCard(
            tip = Tip.SET_ENTRY,
            visible = showSetTip,
            text = setEntryTipText(we.exercise, we.entryLoadUnit),
            onDismiss = { env.platform.dismissTip(Tip.SET_ENTRY) },
            // Rise above the dock in both themes: white on light stone, elevated charcoal on dark dock.
            containerColor = when {
                !pinned -> MaterialTheme.colorScheme.surfaceContainer
                MaterialTheme.colorScheme.surface.luminance() < 0.5f -> MaterialTheme.colorScheme.surfaceContainerHigh
                else -> MaterialTheme.colorScheme.surfaceContainerLowest
            }
        )
        if (large && !landscape && showLeftChip) leftChip(Modifier)
        // Kept in view while typing: the fields and Log only. Everything after it is a scroll away on a short window.
        Column(
            Modifier
                .onFocusChanged {
                    entryFocused = it.hasFocus
                    onFocusChange(it.hasFocus)
                }
                .focusGroup()
                .bringIntoViewRequester(entryBounds),
            verticalArrangement = Arrangement.spacedBy(if (landscape) 4.dp else 8.dp)
        ) {
            if (landscape) {
                Text(
                    "${we.exercise.name} · ${loadingDescription(we.exercise, we.entryLoadUnit)} · " + when {
                        warmup -> "warm-up"
                        dropping -> (if (dropNumber > 1) "drop $dropNumber on set $ordinal" else "drop on set $ordinal") +
                            (dropAnchorHint(dropTarget)?.let { " ($it)" } ?: "")
                        open != null -> "${open.method.title.lowercase()} set $ordinal, stage ${stagesLogged + 1}"
                        method != null -> "${method.title.lowercase()} set $ordinal, stage 1"
                        extra -> "extra set $ordinal"
                        else -> "set $ordinal"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().testTag("compact-entry-context")
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!large && showLeftChip) leftChip(Modifier)
                    Fields(Modifier.weight(3f))
                    LogButton(Modifier.weight(1f))
                }
            } else {
                // A message about the fields sits right under them. Pinned at the foot of the dock, it opens above the
                // Log row, so the fields rise with it and Log set stays put.
                Column {
                    Fields(Modifier.fillMaxWidth())
                    if (pinned) EntryError(draft.error)
                }
                when {
                    large -> LogButton(Modifier.fillMaxWidth())
                    open != null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FinishSetButton(Modifier)
                        LogButton(Modifier.weight(1f))
                    }
                    method != null -> LogButton(Modifier.fillMaxWidth())
                    else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        leftChip(Modifier)
                        LogButton(Modifier.weight(1f))
                    }
                }
            }
            // Inline (landscape, large text), the entry flows down from the top: below the Log row the line moves
            // nothing above it.
            if (!pinned || landscape) EntryError(draft.error)
        }
        if (landscape) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                typeButton()
                if (open != null) FinishSetButton(Modifier)
                if (open?.method == SetMethod.REST_PAUSE) ShortPause()
                if (large && showLeftChip) leftChip(Modifier)
                if (extra && open == null) {
                    SecondaryButton(onClick = ::cancelExtra,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("cancel-extra")) { Text("Cancel") }
                }
            }
        } else {
            if (large && open != null) FinishSetButton(Modifier.fillMaxWidth())
            if (open?.method == SetMethod.REST_PAUSE) ShortPause()
        }
    }

    unlikelyReason?.let { reason ->
        ConfirmDialog(
            title = "Check this set",
            text = "$reason Save it as typed, or go back and fix it.",
            confirmLabel = "Save as typed",
            busy = env.runner.looksBusy(),
            onDismiss = { unlikelyReason = null },
            onConfirm = { log(confirmed = true) }
        )
    }

    if (confirmingFinish && open != null) {
        ConfirmDialog(
            title = "Finish without these values?",
            text = "The values in the fields aren't logged. Finish the ${open.method.title.lowercase()} with its " +
                "${countLabel(stagesLogged, "logged stage")}, or cancel and tap Add ${open.method.stageNoun} first.",
            confirmLabel = "Finish set",
            busy = env.runner.looksBusy(),
            onDismiss = { confirmingFinish = false },
            onConfirm = ::finishGroup
        )
    }
}

/** The entry's error line, opening by Expand and closing by Collapse (with the message it last showed). */
@Composable
private fun EntryError(message: String?) {
    val last = remember { arrayOfNulls<String>(1) }
    if (message != null) last[0] = message
    AnimatedVisibility(message != null, enter = Motion.expand(), exit = Motion.collapse()) {
        Box(Modifier.padding(top = 8.dp)) { ErrorText(message ?: last[0]) }
    }
}

internal const val SHORT_PAUSE_SECONDS = 20

@Composable
private fun EntryContext(
    we: WorkoutExercise,
    ordinal: Int,
    extra: Boolean,
    mode: EntryMode,
    open: Boolean,
    method: SetMethod?,
    stagesLogged: Int,
    dropNumber: Int,
    dropAnchor: String?,
    offered: EntrySuggestion?,
    onCancelExtra: () -> Unit,
    typeButton: @Composable () -> Unit
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val setLabel = when {
        extra -> "Extra set $ordinal"
        we.targetSets == null -> "Set $ordinal"
        else -> "Set $ordinal of ${we.targetSets}"
    }
    val (title, detail) = when {
        mode == EntryMode.WARMUP -> "Warm-up" to null
        mode == EntryMode.DROP -> (if (dropNumber > 1) "Drop $dropNumber on set $ordinal" else "Drop on set $ordinal") to
            (prefillText(offered, null, dropping = true) ?: dropAnchor)
        open && method != null -> "$setLabel · ${method.title}" to "${countLabel(stagesLogged, "stage")} logged"
        method != null -> "$setLabel · ${method.title}" to prefillText(offered, method)
        extra -> setLabel to null
        else -> setLabel to prefillText(offered, null)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)) {
                    append(title)
                }
                if (detail != null) withStyle(SpanStyle(color = muted)) { append(" · $detail") }
            },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).testTag("entry-context")
        )
        if (extra && !open) {
            SecondaryButton(onClick = onCancelExtra,
                modifier = Modifier.heightIn(min = 48.dp).testTag("cancel-extra")) {
                Text("Cancel")
            }
        }
        typeButton()
    }
}

@Composable
private fun WarmupChip(selected: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) =
    ToggleChip("Warm-up", selected, onToggle, modifier.testTag("entry-warmup"))

@Composable
private fun ToggleChip(label: String, selected: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    TonalChip(
        selected = selected,
        onClick = onToggle,
        label = { Text(label, maxLines = 1) },
        leadingIcon = if (selected) {
            { RebuildIcon(R.drawable.ic_check, contentDescription = null, modifier = Modifier.size(18.dp)) }
        } else null,
        modifier = modifier.heightIn(min = 48.dp)
    )
}

/** Next's padding: a little narrower than a Button's default, so a long exercise name gets more of the pill. */
internal val NextButtonPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)

/**
 * The Next button's label. "Next: Seated cable row" on one centred line whenever it fits; otherwise a quieter "Next"
 * over the centred name, so a long name breaks in one known place rather than wrapping "Next: Overhead cable" /
 * "triceps extension" against the left edge. Either way it is read as one phrase, "Next: <name>".
 */
@Composable
internal fun NextExerciseLabel(name: String) {
    val oneLine = "Next: $name"
    Layout(
        content = {
            Text(oneLine, maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Next", style = MaterialTheme.typography.labelMedium,
                    color = LocalContentColor.current.copy(alpha = 0.8f), maxLines = 1)
                Text(name, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        },
        modifier = Modifier.clearAndSetSemantics { text = AnnotatedString(oneLine) }
    ) { (line, stacked), constraints ->
        // Measures just one of the two, so the label still answers the intrinsic queries its row makes.
        val fits = line.maxIntrinsicWidth(Constraints.Infinity) <= constraints.maxWidth
        val placeable = (if (fits) line else stacked).measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
}

/** Shown in place of the entry once today's target is logged: the next step is primary, extra sets stay possible. */
@Composable
internal fun TargetMetPanel(
    nextName: String?,
    onNext: (() -> Unit)?,
    onFinish: () -> Unit,
    finishEnabled: Boolean,
    message: String = "Target done",
    extraLabel: String = "Extra set",
    /** Short label ("Add drop") when the last set can take a drop; null hides it. */
    dropLabel: String? = null,
    /** Spoken description naming which set the drop joins ("Add a drop to set 2"). */
    dropDescription: String? = dropLabel,
    onDrop: () -> Unit = {},
    onExtra: () -> Unit
) {
    val large = LocalDensity.current.fontScale > 1.3f
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // A green status pill: a done target reads as a fact, not a celebration. It rises as the panel arrives; the
        // buttons below never move.
        Row(
            LocalDockRise.current.padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiaryContainer),
                contentAlignment = Alignment.Center) {
                RebuildIcon(R.drawable.ic_check, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(18.dp))
            }
            Text(
                message,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        @Composable fun Primary(modifier: Modifier) {
            if (onNext != null && nextName != null) {
                Button(onClick = onNext, contentPadding = NextButtonPadding,
                    modifier = modifier.heightIn(min = 60.dp).testTag("next-exercise")) {
                    NextExerciseLabel(nextName)
                }
            } else {
                Button(onClick = onFinish, enabled = finishEnabled,
                    modifier = modifier.heightIn(min = 56.dp).testTag("finish-from-entry")) {
                    Text("Finish workout")
                }
            }
        }
        @Composable fun Extra(modifier: Modifier) {
            // Quiet text actions: going further on this exercise never rivals Next.
            SecondaryButton(onClick = onExtra, modifier = modifier.heightIn(min = 48.dp).testTag("extra-set")) {
                Text(extraLabel, maxLines = 1)
            }
        }
        @Composable fun Drop(modifier: Modifier) {
            if (dropLabel != null) SecondaryButton(
                onClick = onDrop,
                modifier = modifier.heightIn(min = 48.dp).testTag("drop-set").semantics {
                    if (dropDescription != null) contentDescription = dropDescription
                }
            ) {
                Text(dropLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // The next step is the one wide action; going further on this exercise is a quieter second row.
        Primary(Modifier.fillMaxWidth())
        if (large) {
            Drop(Modifier.fillMaxWidth())
            Extra(Modifier.fillMaxWidth())
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Drop(Modifier.weight(1f))
                Extra(Modifier.weight(1f))
            }
        }
    }
}

/**
 * Shown in place of the entry mid-round in a superset or circuit, once this exercise's set is logged: the member up
 * next is the one wide action. Going further here stays one tap away (a drop on the set just logged, another set, or a
 * rest of this exercise's own), so nothing is ever blocked. It names the round, not a target: nothing is done yet.
 */
@Composable
internal fun NextInRoundPanel(
    /** "Superset · round 2 of 3" or similar, read first. */
    status: String,
    nextName: String,
    onNext: () -> Unit,
    dropLabel: String?,
    dropDescription: String?,
    onDrop: () -> Unit,
    onAnother: () -> Unit,
    onRest: (() -> Unit)?
) {
    val large = LocalDensity.current.fontScale > 1.3f
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            status,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = LocalDockRise.current.padding(vertical = 2.dp).semantics { liveRegion = LiveRegionMode.Polite }
                .testTag("round-status")
        )
        Button(onClick = onNext, contentPadding = NextButtonPadding,
            modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).testTag("next-in-round")) {
            NextExerciseLabel(nextName)
        }
        @Composable fun Drop(modifier: Modifier) {
            if (dropLabel != null) SecondaryButton(
                onClick = onDrop,
                modifier = modifier.heightIn(min = 48.dp).testTag("drop-set").semantics {
                    if (dropDescription != null) contentDescription = dropDescription
                }
            ) { Text(dropLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        @Composable fun Another(modifier: Modifier) {
            SecondaryButton(onClick = onAnother, modifier = modifier.heightIn(min = 48.dp).testTag("another-set")) {
                Text("Another set", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (large) {
            Drop(Modifier.fillMaxWidth())
            Another(Modifier.fillMaxWidth())
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Drop(Modifier.weight(1f))
                Another(Modifier.weight(1f))
            }
        }
        if (onRest != null) TextButton(onClick = onRest,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("start-rest-mid-round")) {
            Text("Start rest", maxLines = 1)
        }
    }
}

/**
 * The Rise of content arriving in the dock as its kind changes (Target done, Skipped, back to the entry): applied to
 * the line above the buttons, never to the buttons, so Next and Log set sit where they end from the first frame.
 */
internal val LocalDockRise = staticCompositionLocalOf<Modifier> { Modifier }

/**
 * Stacks [body] over [dock]. The dock is measured first, capped at [dockShare] of the height, and the body gets
 * exactly the rest. The share is read while measuring, so focus or keyboard changes only move the split.
 */
@Composable
internal fun DockedLayout(
    dockShare: () -> Float,
    modifier: Modifier = Modifier,
    body: @Composable () -> Unit,
    dock: @Composable () -> Unit
) {
    Layout(contents = listOf(body, dock), modifier = modifier) { (bodyMeasurables, dockMeasurables), constraints ->
        val height = constraints.maxHeight
        val cap = (height * dockShare().coerceIn(0f, 1f)).roundToInt()
        val docks = dockMeasurables.map { it.measure(constraints.copy(minHeight = 0, maxHeight = cap)) }
        val dockHeight = docks.maxOfOrNull { it.height } ?: 0
        val bodyHeight = (height - dockHeight).coerceAtLeast(0)
        val bodies = bodyMeasurables.map { it.measure(constraints.copy(minHeight = bodyHeight, maxHeight = bodyHeight)) }
        layout(constraints.maxWidth, height) {
            bodies.forEach { it.place(0, 0) }
            docks.forEach { it.place(0, height - dockHeight) }
        }
    }
}

/**
 * Bottom-pinned logging surface. It scrolls on its own if its content is ever taller than the height it is
 * given, so no control becomes unreachable, and it reports the viewport it gives its content for focus relocation.
 */
@Composable
internal fun LogDock(
    onFocusChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.(viewportHeight: Int) -> Unit
) {
    var viewport by remember { mutableIntStateOf(0) }
    // A sheet risen from the bottom edge: rounded top corners and tone, no rule above it.
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = modifier.fillMaxWidth().testTag("log-dock")
    ) {
        // The dock paints behind the gesture area in its own color; its controls stay above it.
        Column(Modifier.navigationBarsPadding()) {
            Column(
                Modifier
                    .readableWidth()
                    .onSizeChanged { viewport = it.height }
                    .onFocusChanged { onFocusChange(it.hasFocus) }
                    .focusGroup()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) { content(viewport) }
        }
    }
}

/** The tag Log set runs its save with, so only Log set says "Saving…" when a save is slow. */
internal const val LOG_SET_TAG = "log-set"
