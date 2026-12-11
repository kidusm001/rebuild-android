# Plan: circuits and supersets

Status: **implemented** on `feat/circuits-supersets` (see *As built* at the end). Earlier status: **reviewed;
decisions made**. An independent review against the code found 4 blockers, 9 major and 9 minor
issues, and all of them are folded in below (see *Review log*). The user answered every open question (see
*Decisions*). Nothing is implemented.

## Goal

Let a lifter build and run **linked exercises**: two exercises done back to back (a superset), or three or more in
rotation (a circuit). They rest after each **round**, not after each exercise. Everything else stays as it is now:
each exercise keeps its own sets, targets, ledger, Last time, records and charts.

One concept covers both. A group of two is called a **superset** and a group of three or more a **circuit**. The
label comes from the member count, so the user never picks a type. In code the group is a `Circuit`.

## Principles this has to respect

- **Data safety.** The schema change is additive (version 8 → 9), and every new field has a default. Older snapshots
  and backups open unchanged. Logged sets don't change, so charts, records, prefill and receipts need no migration.
  Every commit runs `SnapshotCodec.encode → validate` on the whole state (`RebuildRepository`), and so does every
  launch (`StateMigrations.apply`). So **every validation rule must hold after every existing action**, and the v9 rules
  are set once, leniently, in slice 1 and never tightened later (see *Validation*).
- **Today vs plan.** A group made during a workout lives only in that workout. A group in the plan or a routine is
  copied into a workout when it starts. Later plan edits never reach a started workout.
- **Completed means performed.** Rounds are counted from what was actually logged. An exercise skipped today drops out
  of the rotation and keeps its target.
- **Calm, explicit.** The screen never moves to another exercise without a tap, and logging is never blocked.
- **No new palette roles.** At most one new Phosphor Bold glyph (a link mark), recorded in `docs/icons.md` and
  `IconAssetsTest`.

## How the app works today (what this builds on)

- `Workout.exercises` is the session order. Each `WorkoutExercise` has its own `restSeconds`, `targetSets`, `sets`,
  `setGroups` (drop and rest-pause) and `efforts` (timed, distance and cardio).
- **Rest-start sites in `StateChanges`:** `SaveSet` (new, non-warm-up), `FinishGroup`, `LogDrop` (restarts rest),
  `SaveEffort` (new timed or distance effort; never cardio), `StartRest` (cardio only today, in the reducer),
  `StartShortPause` (a short-pause timer that `validate` allows only while its rest-pause set is open), and
  `RestoreRest` (Undo skip). `logStage` clears rest, and `FinishWorkout` and `DiscardWorkout` clear it.
- **Rest readers:** `RestBar` (the rail total is the timer exercise's `restSeconds`), `platform/RestContext.kt`
  (takeover and notifications) and `domain/Widget.kt` (`widgetRestAbout` duplicates RestContext's logic, and the
  widget marks `timer.exerciseId` as current). `RestAlarmScheduler` follows `state.restTimer`.
- **The workout screen:** `focusedId`. Next comes from `Workout.nextAfter(index)` and is used by the Target done,
  measured-met and Skipped panels. The dock state is `DockKind`, computed from target and draft. The strip supports
  hold-and-drag reorder (`dragSlot` → `MoveWorkoutExercise` on drop), and the entry is inline in landscape and above
  130% text.
- **Plans:**
  - Original routines are `WorkoutTemplate.slots` plus `PlanAddition`s, ordered by `PlanOrder`, and resolved by
    `plannedExercises`.
  - Library routines are `CustomRoutine.exercises`, where `exerciseId` is unique per routine.
  - A scheduled copy (`RoutinePlacement`) stores its exercises as `PlanAddition`s.
  - `takeOff` *deletes* a copy no workout refers to.
  - `replaceCopy` drops the copy's `planOrders`.
  - `libraryDiffers` compares only name and exercises.
  - Save as routine (`routineDraftFrom`) keeps duplicate exercises under a draft `key`.
- **Codec:** fields are gated by key name anywhere in the JSON tree, per version.

## User flows

### Building a group in the plan

Plan rows have no options menu: a tap opens the slot or addition edit sheet. Library routine editor rows have Move up,
Move down and Remove icon buttons with an inline Undo.

- **Plan tab** (original routines and scheduled copies): the exercise edit sheet gains a grouped row, **Superset with
  next exercise**. It appears only when there is a next exercise that is not cardio and not already grouped, and this
  exercise is not cardio either. On a grouped exercise the sheet shows **Rest after each round** (the duration wheels),
  **Add next exercise** (which makes it a circuit), **Remove from superset/circuit** and **Unlink**.
- **Library routine editor**: between two adjacent, linkable rows there is a 48 dp **link toggle** row ("Link Bench
  press and Row"). When linked, the two rows join into one grouped block with a quiet header ("Superset · rest 2:00
  after each round"), and tapping the header opens rest, unlink and remove. Undo after Remove brings the row back
  *with* its group. Above 130% font scale the toggle stacks like the other row buttons.
- A group is drawn as one grouped block (4 dp where rows meet, 2 dp gaps) under its header, in both places.
- The default round rest is the longest member `restSeconds`.
- **Reorder** (Plan's reorder dialog and the routine editor): a block moves as one row, and its members move only
  within it. A member's Move button at the block's edge is disabled with a reason in its label.
- Plan groups apply to future workouts of this routine in this phase only. Weekly totals don't change.
- **Library routines and copies:** Add to a weekly plan copies the groups into the copy. `libraryDiffers` is extended
  to compare groups, so Update from library is offered when only the groups differ, and it replaces them. Save as
  routine keeps the workout's groups, keyed by draft `key` while editing and mapped to `exerciseId` on save. A group
  left with fewer than 2 rows after cleanup dissolves.

### Grouping during a workout (planned or extra; today only)

- An exercise pill's hold menu and the exercise's options gain **Superset with…**. It opens a dialog of radio rows, one
  per other non-cardio, ungrouped exercise in this workout, with nothing preselected, then the round rest. Confirming is
  **one action** (`LinkWorkoutExercises`): it reorders the chosen exercise to sit right after this one *and* links them
  in a single commit, so validation never sees a half-done state.
- On a grouped exercise, the same menu offers **Remove from superset/circuit** and **Unlink**.
- An optional exercise without a set goal is asked for its working sets first, using the existing `askingSets`
  question. While it is grouped, its goal can't be cleared: `SetEntryGoal` and `EditToday` refuse, saying "Remove it
  from the superset first".
### Editing groups in History (a finished workout)

The user asked for this in v1. A finished workout's detail lets you fix how exercises were grouped. You can link two
exercises that were done as a superset but logged apart, add one to a group, remove one from a group, unlink a group,
or correct the round rest.

- Each exercise card's existing correction menu gains **Superset with…**, **Remove from superset/circuit** and
  **Unlink**, using the same dialogs as a live workout. A group's header in History has its own menu with Rest after each
  round and Unlink.
- Linking in History may move the chosen exercise so it sits next to the other one. The dialog says so ("Row moves
  after Bench press in this workout"). That is the only order change, and logged sets, times and comparisons stay as
  they are.
- No rest timer is ever started, cleared or changed by a History edit. The actions take the workout ID, and the
  `restAfter` and `restTimer` effects apply only to the active workout.
- Cardio still can't join, and an optional exercise without a set goal is asked for its working sets as it is linked.
- History edits change only that workout, never the plan or a routine. Week credit, `countedForWeek` and the receipt's
  per-exercise lines are unaffected. Only the History header's "rounds done" changes.

### Running a group

With A and B in a superset of 3 rounds:

1. **Strip.** A and B sit together on one shared backing in `surfaceContainerHighest`, which is deliberately not
   `secondaryContainer` (that means selection). There's no border, and `ThemeTest` checks the pill-on-backing pair.
   Pills keep their numbers and checks, and each one's spoken label adds ", superset with B, round 1 of 3". **Drag
   reorder treats a block as one slot**: a pill outside the block skips over it, and a member can only move within it.
   The reducer enforces this too, and `DragSlotTest` gets block cases.
2. **Header.** A quiet line under the target reads "Superset with B · Round 1 of 3 · 2:00 rest after each round", with
   non-breaking spaces so values never split at 200% text. A circuit's line reads "Circuit of 4 · Round 2 of 3".
3. **Log A's set.** The set saves, with the same tick. **No rest starts, and any running rest is cleared** (see
   *Rest*). The dock becomes **Next in round** (a new `DockKind.NEXT_IN_ROUND`):
   - the primary pill reads "Next: B" (the same fitting rules as Next)
   - **Add drop**, quiet, when A's set can take one
   - **Log another set**, quiet. It uses its own draft flag, not `draft.extra`, so logging is never blocked.
   - **Start rest**, quiet. It uses the existing wording and starts A's own rest (decision 4).
4. **Tap Next: B.** The strip moves to B by the normal lateral transition, and B's entry is prefilled from Last time.
5. **Log B's set (it ends the round).** The round rest starts, and B's dock shows Next in round with "Next: A ·
   round 2". The rest bar, PiP, notifications and takeover all name what's next: "Set 2 of 3 · A · Round 2".
   - **Motion.** Going from B to A *wraps* the rotation, which is forward in time. It enters from the right, like Next,
     even though A is to the left in the strip. This is a deliberate exception to "sideways means sequence", flagged
     for motion-critic review.
6. When every member is at its target, the last member shows the existing **Target done**. Its Next goes to the first
   exercise after the block (or Finish workout).

`NEXT_IN_ROUND` is derived only from saved state, so it survives rotation, process death and moving the entry between
dock and inline. It shows when the most recent performed turn in this group belongs to this exercise, the rotation
points to another member, and this exercise has no open set. The same panel shape is used for a measured member, in
place of `MEASURED_ENTRY` and `MEASURED_MET`, and for inline placement (landscape, more than 130% text).

**Next everywhere** comes from one domain function, `Workout.nextFor(entryId)`. It replaces the `nextAfter(index)`
call sites in the Target done, measured-met and Skipped panels. Outside a group it equals `nextAfter`. Inside one it
follows the rotation, then the first exercise after the block.

### Rotation rules (pure, `domain/Circuits.kt`)

For a group G:

- **Active members:** not skipped today, have a goal, and are below it.
- **A member's turns:** the work it has actually performed. That is counted working sets (`workingCount()`), or for a
  timed or distance member *every* logged effort (`efforts.size`), even one short of its minimum. That matches
  `SaveEffort` starting rest for every effort today. The goal and checkmark still use `qualifyingCount()` (open
  question 3).
- Warm-ups never count. An open drop or rest-pause set counts once it is finished. A drop added to a set doesn't add a
  turn.
- **Round count:** the largest member target. **Current round:** min(turns of active members) + 1, capped at the
  round count.
- **After member M performs a turn and has t turns:**
  - **Next in round:** the first active member after M in group order with turns < t. If none, the first active member
    before M with turns < t (for a lifter who went out of order).
  - If there is none at all, the **round is over**: the round rest starts, and Next is the first active member in group
    order.
- A member at its target drops out (uneven set counts). With one active member left, it's straight sets and rests the
  round rest between them (decision 2).
- **Rounds done**, for History and the receipt: min(turns) over non-skipped members that have a goal, capped at the round
  count, written "2 of 3 rounds". Extra sets beyond a target don't add rounds.
- The rules never block logging. Tapping any pill and logging there is always allowed.

### Rest

There is one pure helper, `restAfter(state, workout, entry, kind, now)`, where `kind` is new turn, drop or finished
group. It replaces the inline `RestTimer(…)` in `SaveSet`, `FinishGroup`, `LogDrop` and `SaveEffort`. Outside a group
it returns exactly what each action does today. Inside a group:

- **A turn that doesn't end the round:** `restTimer = null`. Any rest is cleared, including a short pause and a
  previous round's rest that is still counting. This matches `logStage`, which already clears rest. It also keeps the
  short-pause validation rule safe when `FinishGroup` closes a rest-pause member.
- **A turn that ends the round:** a new `RestTimer` with `circuitId = G.id`, lasting `G.roundRestSeconds`.
- **A drop (`LogDrop`):** if the running timer is G's round rest *and* its `exerciseId` is this member (the drop
  follows the set that ended the round), the round rest restarts from now. Otherwise rest is left as it is (and it is
  already cleared mid-round).
- **`StartRest`** is loosened so it allows a group member as well as cardio, but only while no open set or stopwatch
  runs (the same checks as now). It starts the member's own `restSeconds`, with `circuitId = null`.
- **`StartShortPause`, `RestoreRest`, `FinishWorkout`, `DiscardWorkout`, the alarm scheduler and PiP:** unchanged.
  They follow `restTimer`.

`RestTimer` gains `circuitId: String? = null`, gated at v9. It tells a round rest apart from a member's own rest. The
`RestBar` rail total and the Options sheet use `G.roundRestSeconds` when it is set. One shared `domain` function,
`nextAfterRest(state, timer)`, returns the **next exercise's** name and set, which in a group isn't the rested
exercise, plus `round` and `ofRounds`. `RestContext` and `widgetRestAbout` both use it, which removes their duplicate
logic, and the widget's current-row mark follows it. The words change in notifications, but the `RemoteViews` layouts
don't.

### Edge cases

| Case | Behavior |
| --- | --- |
| Skip a member today | It leaves the rotation and keeps its target and logged work. `nextFor` passes it. Undo skip returns it at its own turn count. With one active member left, it runs as straight sets. |
| Uneven set counts (A 4, B 3) | Round 4 is A alone with the round rest. The header says "Round 4 of 4 · B done". |
| Switch exercise (`EditToday` substitution) | The entry ID is kept, so membership is kept. A cardio replacement can't be chosen while grouped. |
| Reorder inside the group | Reorder dialog and drag, within the block only. |
| Reorder the session | Blocks move as one unit (`MoveCircuit`), and `MoveWorkoutExercise` skips over or clamps inside blocks. |
| Remove an exercise (live **or from History**) | `RemoveWorkoutExercise` prunes it from its group on any workout, and a group left with fewer than 2 members dissolves. Logged sets go with it, behind the existing confirmation. |
| Add an exercise from History | It's appended, as today, and then it can be linked like any other exercise (see *Editing groups in History*). |
| Drop set in a group | See *Rest*. Add drop is on the Next-in-round panel. |
| Rest-pause in a group | An open set still blocks logging elsewhere. Finishing it is the member's turn and clears any short pause. |
| Timed or distance member | Allowed. Every effort is a turn, and the stopwatch rules are unchanged. |
| Cardio | It can't join a group (the UI hides the option and the reducer refuses). |
| Extra set beyond target | Allowed. The member is no longer active, so the round doesn't move. It starts the member's own rest, as now. |
| Optional member's goal cleared | Refused while grouped. |
| Partial finish | `FinishWorkout` is unchanged. The receipt and History show rounds done. |
| Plan change after start | It never reaches the started workout. |
| Plan member removed or set aside by gear | The group keeps the ID and is dormant while fewer than 2 members are planned. |
| Copy taken off the week, replaced, moved with replace, or re-saved | `takeOff` and `replaceCopy` prune that copy's `planCircuits` (as `replaceCopy` drops `planOrders`), and `replaceCopy` writes the new ones. |
| Plan members not adjacent (an older `PlanOrder`) | At `StartWorkout` they're pulled together at the first member's position. Plan draws them the same way. |
| Same routine scheduled or started twice | Every copy gets fresh circuit IDs (`newId()`). IDs are unique only within their owner. |
| Resume or process death | `resumeExercise()` prefers the rotation's next member mid-round. All of it is derived, so nothing extra is persisted. |

### History, receipts, Today, widget

- **History detail:** the grouped exercises' cards sit together under one quiet header, "Superset · 3 rounds" or
  "Circuit of 4 · 2 of 3 rounds". Each set table is unchanged.
- **Exercise history, charts, records, Last time, prefill:** unchanged.
- **Receipt:** per-exercise lines are unchanged. Whether to add "· 1 superset" to the summary is a design call in
  slice 5.
- **Today card:** members appear as consecutive rows under a small "Superset" label.
- **Widget:** no new rows or layouts in v1. Only the rest wording comes from `nextAfterRest`.
- **Backup/restore:** same codec and envelope. 0.8.0 and older refuse version 9 backups with "Update Rebuild", and the
  release notes for the **first** v9 release say so, even though slices 1 and 2 change nothing on screen.

## Data model and schema (version 9)

```kotlin
/** Exercises done back to back, resting after each round. Members in order; 2–10 of them. */
@Serializable
data class Circuit(val id: String, val memberIds: List<String>, val roundRestSeconds: Int)

/** A routine's circuit in one phase's future workouts; members are plan slot or plan addition IDs. */
@Serializable
data class PlanCircuit(val phase: Phase, val routineId: String, val circuit: Circuit)
```

| Where | New field (defaulted) | Members are |
| --- | --- | --- |
| `Workout` | `circuits: List<Circuit> = emptyList()` | `WorkoutExercise.id`s |
| `CustomRoutine` | `circuits: List<Circuit> = emptyList()` | `exerciseId`s |
| `AppState` | `planCircuits: List<PlanCircuit> = emptyList()` | slot or addition IDs |
| `RestTimer` | `circuitId: String? = null` | the workout circuit a round rest belongs to |

`SCHEMA_VERSION` becomes 9, and the `versionNineFields` are `circuits`, `planCircuits`, `memberIds`,
`roundRestSeconds`, `circuit` and `circuitId`. The review confirmed that none of these keys is used today, and that
reusing `id`, `phase` and `routineId` inside the new objects passes the existing type checks. JSON type checks:
`circuits` and `planCircuits` are arrays of objects, `memberIds` is an array of strings, `roundRestSeconds` is a whole
number, and `circuitId` is text or null.

### Validation (locked in slice 1, lenient on purpose)

- **Workout circuits:**
  - 2–10 distinct members, each an existing entry of *that* workout.
  - Each entry is in at most one circuit, and no member is cardio.
  - The ID is valid and unique **within the workout**, and the rest is in range.
  - Contiguity is **not** validated. The reducer keeps blocks together, and every reader pulls members together the
    same way plan resolution does. A slip in contiguity can never make a commit or a launch fail.
- **Routine circuits:** the same rules over the routine's `exerciseId`s, unique within the routine.
- **Plan circuits:** a valid ID and `routineId` shape only (like `planOrders`), at most one circuit per member ID per
  (phase, routine), and the rest in range. Members don't have to resolve, and the routine doesn't have to exist
  (pruning keeps things tidy, but validation doesn't rely on it).
- **`RestTimer.circuitId`:** null, or a circuit of the active workout.
- For `schemaVersion < 9`, all new lists are empty and `circuitId` is null.
- **Limits:** at most `MAX_WORKOUT_EXERCISES / 2` circuits per workout or routine, and `planCircuits` capped like
  `planAdditions`.

No migration is needed. Decoding fills the defaults, and `StateMigrations.apply` stamps 9.

### New and changed actions

- `LinkWorkoutExercises(workoutId, circuitId, memberIds, roundRestSeconds)` reorders and links in one commit, and also
  extends an existing group.
- `UnlinkWorkoutExercise(workoutId, entryId)` and `DissolveCircuit(workoutId, circuitId)`.
- `SetCircuitRest(workoutId, circuitId, seconds)`.
- Linking, unlinking, dissolving and setting the round rest work on the active workout **and** on a finished one (a
  History correction). On a finished workout they never touch `restTimer`. Repeating the same request changes nothing.
- `MoveCircuit(workoutId, circuitId, toIndex)` works on the active workout only, like `MoveWorkoutExercise`.
- `MoveWorkoutExercise` is block-aware. `RemoveWorkoutExercise` prunes and dissolves on any workout. `SetEntryGoal` and
  `EditToday` refuse to clear the goal of a grouped member or turn it into cardio.
- `SavePlanCircuit(phase, routineId, circuit)` and `RemovePlanCircuit(...)`. Saving also writes a `PlanOrder` that makes
  the members adjacent, in the same commit.
- `SaveRoutine` and `SavePlacement` take `circuits` (defaulted). `ScheduleRoutine` and `replaceCopy` map them to the new
  or kept addition IDs with fresh circuit IDs. `takeOff` and `replaceCopy` prune.
- `StartWorkout` and `StartExtraWorkout` copy the resolved circuits with fresh IDs and map them to the new entry IDs.
- `StartRest` allows group members. `SaveSet`, `FinishGroup`, `LogDrop` and `SaveEffort` go through `restAfter`.

The domain helpers (`domain/Circuits.kt`) are pure: `plannedCircuits`, `circuitOf`, `turns`, `circuitStep`,
`roundsDone`, `nextFor`, `restAfter` and `nextAfterRest`.

## Test strategy

- **JVM unit tests:**
  - `CircuitRotationTest`: every row of the edge-case table, including out-of-order logging, skip and undo, uneven
    counts, extra sets, warm-ups, drop and rest-pause, short efforts, and one member left.
  - `CircuitRestTest`:
    - `restAfter` per action.
    - Rest-pause → short pause → `FinishGroup` mid-round saves.
    - A stale round rest is cleared.
    - The drop-restart rule.
    - `StartRest` on a member.
    - A workout without groups gives the same reducer output as today. The comparison normalises the UUID-based timer
      IDs (or injects an ID source).
  - `CircuitPlanTest`: reorder, slot removal and restore, gear change, schedule twice, take off, replace, move with
    replace, update from library, Save as routine with duplicates, and `StartWorkout` mapping.
  - `CircuitSnapshotCodecTest`: gating (a v8 document with any v9 key is refused), type checks, every validation rule,
    round-trip, and `UpgradeFromPreviousTest` from v8 and v6. Also an upgrade from a **v9 snapshot that holds
    groups**, kept as a fixture for every later release.
  - **Property test:** random sequences of valid actions (with and without groups) always pass `validate` after each
    step. This is the guard against a rule a later slice could break.
  - `RestContextTest` and `WidgetModelTest`: round wording, the next set coming from another exercise, and ungrouped
    wording unchanged.
  - `DragSlotTest`: block-as-one-slot cases.
  - `CircuitHistoryEditTest`: link, unlink, remove and change rest on a finished workout. Each one keeps every logged
    set, time, week credit and `restTimer` exactly as it was (with an active workout running at the same time), and a
    repeated request changes nothing.
- **Robolectric screenshots** (`ScreenshotHarness`): the strip backing, Next in round (docked and inline), the round
  header, the plan block, the routine editor link toggle, History detail and the link dialog. Each in light, dark, 200%
  text and landscape, and correct with animator scale 0.
- **Emulator** (`verify-rebuild`, AVD `rebuild_api34`):
  - a 2×3 superset with a drop in round 2 and a plank circuit with one short hold
  - background during a round rest (PiP and notification words)
  - a partial finish, then History
  - install over 0.8.0 with seeded data and confirm everything is kept
- **TalkBack labels** on the pills, block headers and panel.

## Implementation slices (each its own PR)

1. **Schema v9 + domain core.** All new fields, gating, the **final, lenient** validation rules, pruning in
   `takeOff`, `replaceCopy` and `RemoveWorkoutExercise`, `domain/Circuits.kt`, upgrade fixtures and the property test.
   There is no UI. Run `blast-radius` (`SnapshotCodec`, `StateChanges`).
2. **Rest and what's next.** `restAfter`, `RestTimer.circuitId` handling, the `StartRest` change, `nextAfterRest`,
   `nextFor`, RestContext and widget wording, and the rest-bar rail total. Tested through the reducer. Run
   `blast-radius` (notifications, `RemoteViews` text).
3. **Live grouping.** Link and unlink, the link dialog, the strip backing and block drag, the header,
   `NEXT_IN_ROUND` (dock, inline, measured), and `nextFor` wired in. This is the first slice the user can use (planned
   and extra workouts).
4. **Plan and routines.** Edit-sheet rows, the routine editor link toggle, the reorder dialogs, schedule, update and
   Save as routine mapping, `libraryDiffers`, and `StartWorkout` copying.
5. **History, receipt, Today.** Block headers, rounds done, and **editing groups in History** (link, unlink, remove,
   round rest), with tests showing that a History edit never touches rest or week credit.
6. **Optional:** save today's group to the plan (an explicit checkbox in the link dialog, like `EditToday.saveToPlan`).

Slices 1 and 2 can ship together. Their release notes must say that backups from that version need it or newer.

## Decisions (answered by the user, 11 Dec 2026)

1. **Next, not auto-advance.** After logging A, the dock shows "Next: B". Add drop and Log another set stay one tap
   away.
2. **Rest with one exercise left** (uneven sets): it uses the group's round rest.
3. **A short timed or distance effort** (a plank under its minimum) counts as that exercise's turn in the round. It still
   doesn't count toward the target.
4. **Rest mid-round:** yes, as a quiet Start rest under Next. It uses that exercise's own rest and doesn't end the
   round.
5. **No transition timer** between exercises for now.
6. **Time-based circuits (EMOM/AMRAP): wanted later.** They're out of scope here. Track them as a follow-up feature
   after slice 5. The `Circuit` record can take a defaulted mode field then, as another additive schema change.
7. **Editing groups from History is in v1.** See *Editing groups in History* and slice 5.

## Review log

An independent agent reviewed the first draft against the code; it was given only the plan and the repository. Its
findings and how they were resolved:

- **Blockers:**
  - A kept short pause fails validation after `FinishGroup`, so mid-round turns now always clear rest.
  - Plan circuits pointed at deleted copies, so they are pruned in `takeOff` and `replaceCopy`, and validation is by
    shape only.
  - Strip drag broke contiguity, so drag is block-aware, linking is one action, and contiguity isn't validated.
  - Circuit ID scope was undefined, so IDs are fresh on every copy and unique per owner.
- **Major:**
  - `StartRest` is cardio-only, so it's loosened explicitly.
  - Stale round rests ringing mid-round: cleared.
  - The rail total came from the member's rest, so `RestTimer.circuitId` was added.
  - Short timed efforts stalled rounds, so turns count performed efforts.
  - The Next-in-round panel was undefined and blocked logging, so it is now `DockKind.NEXT_IN_ROUND` with Log another
    set, the measured case and inline placement.
  - Next was wired to `nextAfter` in several panels, so there is now one `nextFor`.
  - The drop rule was undefined, so there is an exact rule.
  - Removing an exercise in History has to prune its group, so it does, on any workout.
  - Widget and takeover wording assumed the rested exercise comes next, so `nextAfterRest` returns the next member.
  - Validation tightened after release could brick the app, so the rules are locked in slice 1, with a property test
    and a v9 fixture.
- **Minor:**
  - The real entry points are edit sheets and editor rows.
  - `libraryDiffers` is extended.
  - Save as routine keys groups by draft key.
  - Clearing a member's goal is refused.
  - "Rounds done" is defined.
  - No widget layout change.
  - Wrap motion direction, the backing colour role, non-breaking spaces, and the icon tests are specified.
  - The "byte-identical" test normalises IDs.
  - The release-note warning about backups is added.

## As built (where the implementation differs from this plan)

- **Contiguity.** The reducer keeps every circuit together (drag, hold-menu moves, reorder dialog and link all go
  through `movedKeepingCircuits`), and validation never checks it, as planned. Readers draw a block's backing only
  where members sit together.
- **`RestTimer.circuitId`.** It's validated by shape only (any ID or null), not "a circuit of the active workout".
  Unlinking a circuit while its round rest runs turns that rest into a plain one, and the rest bar falls back to
  the exercise's own length.
- **Icons.** No new glyph. "Superset with…" and the superset's options use the existing `ic_plus`.
- **Routine editor.** The plan's link toggle between every pair of rows would have doubled the list's height. Instead,
  there's one "Superset or circuit" button under the list. It opens a dialog of checkbox rows with the round rest, and
  each block's quiet header reopens it.
- **Plan tab.** The link lives in each exercise's edit dialog ("Superset with…" or "Superset options…"), and a quiet
  header row over each block reopens it. Members move within the block in Plan's reorder.
  `MovePlannedCircuit` exists in the reducer but has no UI yet.
- **Next in round.** It's `DockKind.NEXT_IN_ROUND` with Add drop, "Another set" and a quiet "Start rest" (hidden
  once a rest is running). Once the round is over it reads "Round N of M done" with Next to the round's first member.
- **Receipt and widget rows.** Unchanged. Only the widget's rest wording follows the rotation.
- **Not done yet:**
  - The routine detail screen doesn't mark supersets.
  - The Robolectric screenshot tour has no circuit states yet.
  - Saving a group made during a workout to the plan (slice 6).

## Continue from here (handoff)

Everything for this feature is on the branch `feat/circuits-supersets`, which is open as PR #100
(https://github.com/kidusm001/rebuild-android/pull/100). Nothing is left uncommitted or only on one machine.

### Pick it up on another machine

```bash
git fetch origin
git switch feat/circuits-supersets
git pull
```

- The build needs JDK 21 (Gradle 8.13 can't run on Java 25) and an Android SDK. Point to them with `JAVA_HOME` and
  `ANDROID_HOME`, or set `sdk.dir` in a `local.properties` file, which is gitignored and never committed.
- For live checks, the `verify-rebuild` skill expects an AVD named `rebuild_api34`. On the machine this was built on,
  the API 34 image is called `rebuild34`, so prefix its commands with `AVD=rebuild34`.
- Evidence (screenshots and recordings) lives outside the repo in `/tmp/rebuild-verify` and isn't carried over. The
  PR's screenshots are already uploaded to the `pr-screenshots` branch.

### Where it stands

- **Done:**
  - Slices 1–5, as described under *As built*.
  - 650+ JVM tests and lint pass. `CircuitTest` covers rotation, rest, moves, plan, routine and History corrections,
    the codec, upgrades from v8 and v6, a randomized test that data always saves, and a test that a user without
    circuits sees no change.
  - Installing over 0.8.0 on the emulator kept the stored data identical, apart from the new defaulted fields.
  - Checked live: the workout flow, Plan, History, 200% text, landscape with dark theme, and TalkBack labels (read from
    the accessibility tree).
- **Also done:**
  - All 177 device tests pass on API 34 (`scripts/test-emulator.sh emulator-5554`). The pill-actions test now expects
    "Superset with…".
  - Blast-radius check. Its key fact, that users without circuits see no change, is proven by
    `CircuitTest.withoutCircuitsEverythingBehavesAsBefore`. An independent critic found one real bug (a planned
    superset stuck after an exercise left the plan) and two minor ones; all are fixed and tested.
- **Before merging:**
  - CI green.
  - Greptile's review approved, with every comment answered.
  - Release notes say that backups from this version need it or newer. Don't bump `versionName` unless asked.
- **Still open:**
  - Slice 6: saving a group made during a workout to the plan.
  - Supersets aren't marked on the routine detail screen.
  - The Robolectric screenshot tour has no circuit states.
  - `MovePlannedCircuit` has no UI yet.
  - EMOM/AMRAP circuits, wanted as a later feature.
