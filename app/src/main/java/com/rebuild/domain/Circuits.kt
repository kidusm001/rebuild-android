package com.rebuild.domain

/** A superset or circuit links at most this many exercises. */
const val MAX_CIRCUIT_MEMBERS = 10

/** An owner (a workout or a routine) holds at most this many supersets and circuits. */
const val MAX_CIRCUITS = MAX_WORKOUT_EXERCISES / 2

/** "Superset" for two exercises, "Circuit" for more: the name follows the count, never a choice. */
fun circuitNoun(memberCount: Int): String = if (memberCount <= 2) "Superset" else "Circuit"

val Circuit.noun: String get() = circuitNoun(memberIds.size)

fun Workout.circuitOf(entryId: String): Circuit? = circuits.firstOrNull { entryId in it.memberIds }

/** The members this workout still holds, in the circuit's order. */
fun Workout.membersOf(circuit: Circuit): List<WorkoutExercise> =
    circuit.memberIds.mapNotNull { id -> exercises.find { it.id == id } }

/**
 * The work a member has actually performed, one turn per working set or effort: counted working sets (a finished drop
 * or rest-pause set once, an open one not yet) and every timed or distance effort, even one short of its minimum.
 * Warm-ups and drops added to a set never add a turn. The member's target still counts only what qualifies.
 */
fun WorkoutExercise.turns(): Int = performedCount()

/** Still taking part in the rotation: not skipped today, with a target or goal it hasn't reached. */
fun WorkoutExercise.inRotation(): Boolean = !skipped && hasGoal() && !goalReached()

/** The most rounds any member is planned for: the largest working-set target among them. */
fun Workout.roundCount(circuit: Circuit): Int = membersOf(circuit).filter { !it.skipped && it.hasGoal() }
    .maxOfOrNull { it.targetSets ?: 0 } ?: 0

/**
 * Rounds finished: round r is done once every member planned for at least r sets (and not skipped today) has had r
 * turns. Read from what was logged; nothing is stored, so corrections never leave it stale.
 */
fun Workout.roundsDone(circuit: Circuit): Int {
    val members = membersOf(circuit).filter { !it.skipped && it.hasGoal() }
    val count = roundCount(circuit)
    return (1..count).takeWhile { round ->
        members.filter { (it.targetSets ?: 0) >= round }.all { it.turns() >= round }
    }.size
}

/** The round under way, counting from 1; after the last round it stays on the last one. */
fun Workout.currentRound(circuit: Circuit): Int {
    val active = membersOf(circuit).filter { it.inRotation() }
    if (active.isEmpty()) return roundsDone(circuit).coerceAtLeast(1)
    return active.minOf { it.turns() } + 1
}

/** How many rounds to say there are: the planned count, or more while a member is still short of its goal. */
fun Workout.roundsOf(circuit: Circuit): Int = maxOf(roundCount(circuit), currentRound(circuit))

/**
 * Which member comes after [entryId] in its circuit: among the others still in rotation, the ones with the fewest
 * turns, taking the first after [entryId] in the circuit's order and wrapping round. Null when no other member is
 * still going, or [entryId] isn't in a circuit.
 */
fun Workout.nextInCircuit(entryId: String): WorkoutExercise? {
    val circuit = circuitOf(entryId) ?: return null
    val members = membersOf(circuit)
    val at = members.indexOfFirst { it.id == entryId }
    val others = (members.drop(at + 1) + members.take(at.coerceAtLeast(0))).filter { it.inRotation() }
    val fewest = others.minOfOrNull { it.turns() } ?: return null
    return others.first { it.turns() == fewest }
}

/**
 * Where Next goes from [entryId]: the next member of its circuit still in rotation, else the first exercise after the
 * circuit (or after [entryId] outside one) that isn't skipped today. Skipped exercises stay one tap away in the rail.
 */
fun Workout.nextFor(entryId: String): WorkoutExercise? {
    nextInCircuit(entryId)?.let { return it }
    val circuit = circuitOf(entryId)
    val last = if (circuit == null) exercises.indexOfFirst { it.id == entryId }
        else membersOf(circuit).maxOf { member -> exercises.indexOfFirst { it.id == member.id } }
    if (last < 0) return null
    return exercises.drop(last + 1).firstOrNull { !it.skipped }
}

/**
 * When the member's latest turn is the newest one in its circuit and another member is up next, the dock offers
 * that member instead of another set here: mid-round, or once the round is over and the rotation starts again.
 * Null while a set is in progress here, when nothing is logged yet, or this member is out of the rotation.
 */
fun Workout.upNextInRound(entryId: String): WorkoutExercise? {
    val circuit = circuitOf(entryId) ?: return null
    val member = exercises.find { it.id == entryId } ?: return null
    if (member.openGroup() != null || member.turns() == 0 || !member.inRotation()) return null
    val latest = membersOf(circuit).filter { it.turns() > 0 }.maxByOrNull { it.lastTurnAt() } ?: return null
    if (latest.id != member.id) return null
    return nextInCircuit(entryId)
}

/** When this entry last performed a turn: a working set, a finished drop or rest-pause set, or an effort. */
fun WorkoutExercise.lastTurnAt(): Long {
    val sets = workEntries().filter { it.counted }.maxOfOrNull { entry ->
        when (entry) {
            is WorkEntry.Single -> entry.set.completedAt
            is WorkEntry.Group -> entry.group.finishedAt ?: entry.stages.last().completedAt
        }
    } ?: Long.MIN_VALUE
    return maxOf(sets, efforts.maxOfOrNull { it.completedAt } ?: Long.MIN_VALUE)
}

/** How a turn just logged on a member affects rest. */
sealed interface CircuitRest {
    /** The member isn't in a circuit, or its turn was an extra beyond its goal: its own rest, as always. */
    data object Own : CircuitRest
    /** The round goes on with another member: no rest, and any running rest is over. */
    data object None : CircuitRest
    /** The round is over: the circuit's rest after each round. */
    data class Round(val circuit: Circuit) : CircuitRest
}

/**
 * The rest after a new turn on [entryId]. [before] is the workout as it was before the turn and [after] as it is with
 * it. A member still short of its goal before this turn ends the round only when no other member in rotation has fewer
 * turns than it now has.
 */
fun circuitRestAfterTurn(before: Workout, after: Workout, entryId: String): CircuitRest {
    val circuit = after.circuitOf(entryId) ?: return CircuitRest.Own
    val was = before.exercises.find { it.id == entryId } ?: return CircuitRest.Own
    if (!was.inRotation()) return CircuitRest.Own
    val member = after.exercises.find { it.id == entryId } ?: return CircuitRest.Own
    val behind = after.membersOf(circuit).any { it.id != entryId && it.inRotation() && it.turns() < member.turns() }
    return if (behind) CircuitRest.None else CircuitRest.Round(circuit)
}

/**
 * Members listed together: walking [items] in order, the first member of a circuit met brings every other member of it
 * (in the circuit's order) right after it. Everything else keeps its place. Used wherever a plan or routine order is
 * resolved, so an order saved before the circuit existed never splits it.
 */
fun <T> List<T>.withCircuitsTogether(circuits: List<List<String>>, id: (T) -> String): List<T> {
    if (circuits.isEmpty()) return this
    val byId = associateBy(id)
    val circuitOf = circuits.flatMap { members -> members.map { it to members } }.toMap()
    val placed = mutableSetOf<String>()
    val result = ArrayList<T>(size)
    for (item in this) {
        val key = id(item)
        if (key in placed) continue
        val members = circuitOf[key]
        if (members == null) {
            placed += key
            result += item
        } else {
            members.filter { it in byId && it !in placed }.forEach {
                placed += it
                result += byId.getValue(it)
            }
        }
    }
    return result
}

/** The circuits a routine or plan resolves to: members still present, at least two of them. */
fun List<Circuit>.resolvedAgainst(present: Set<String>): List<Circuit> = mapNotNull { circuit ->
    circuit.copy(memberIds = circuit.memberIds.filter { it in present })
        .takeIf { it.memberIds.size >= 2 }
}

/** The circuits saved for future workouts of [routineId] in [phase], before resolving against what is planned. */
fun AppState.planCircuitsFor(phase: Phase, routineId: String): List<Circuit> =
    planCircuits.filter { it.phase == phase && it.routineId == routineId }.map { it.circuit }

/** The circuits future workouts of [routine] in [phase] start with: members that are planned now, at least two. */
fun AppState.plannedCircuits(routine: ScheduledRoutine, phase: Phase): List<Circuit> {
    val planned = plannedExercises(routine, phase)
    val cardio = planned.filter { exercises.find { e -> e.id == it.exerciseId }?.measure == Measure.CARDIO }
        .map { it.slotId }.toSet()
    return planCircuitsFor(phase, routine.id).resolvedAgainst(planned.map { it.slotId }.toSet() - cardio)
}

/** Keeps a workout's circuits valid after its entries changed: members it still holds, dissolving ones left alone. */
fun Workout.prunedCircuits(): Workout {
    val ids = exercises.map { it.id }.toSet()
    val pruned = circuits.resolvedAgainst(ids)
    return if (pruned == circuits) this else copy(circuits = pruned)
}

/** The circuits in session order, each with its members' positions, for drawing blocks. */
fun Workout.circuitBlocks(): List<Pair<Circuit, IntRange>> = circuits.mapNotNull { circuit ->
    val positions = circuit.memberIds.map { id -> exercises.indexOfFirst { it.id == id } }.filter { it >= 0 }
    if (positions.size < 2) null else circuit to (positions.min()..positions.max())
}

/** What follows a rest in a superset or circuit: the member up next, its set, and the round it belongs to. */
data class RoundNext(val next: WorkoutExercise, val circuit: Circuit, val round: Int, val ofRounds: Int) {
    /** The set coming up on [next], counting from 1. */
    val nextSet: Int get() = next.turns() + 1
}

/**
 * What a rest in a superset or circuit leads to. After a round's rest it's the first member still owed the next
 * round; after a member's own rest mid-round, the next member owed this round (or the same one). Null outside a
 * circuit, for a short pause, or once every member is done, when the usual wording applies.
 */
fun Workout.roundNextAfterRest(timer: RestTimer): RoundNext? {
    if (timer.shortPause) return null
    val circuit = circuitOf(timer.exerciseId) ?: return null
    val active = membersOf(circuit).filter { it.inRotation() }
    if (active.isEmpty()) return null
    val fewest = active.minOf { it.turns() }
    val roundStart = active.first { it.turns() == fewest }
    val next = if (timer.circuitId == circuit.id) roundStart
        else nextInCircuit(timer.exerciseId) ?: exercises.find { it.id == timer.exerciseId }?.takeIf { it.inRotation() }
            ?: roundStart
    return RoundNext(next, circuit, currentRound(circuit), roundsOf(circuit))
}

/** How long the rest [timer] was set for: its circuit's rest after a round, or its exercise's own. */
fun Workout.restLengthSeconds(timer: RestTimer): Int? =
    timer.circuitId?.let { id -> circuits.find { it.id == id }?.roundRestSeconds }
        ?: exercises.find { it.id == timer.exerciseId }?.restSeconds

/**
 * [ids] with the item at [from] moved to [to], keeping each of [circuits] together: a member moves only among its
 * own circuit's members, and anything else that would land inside a circuit goes to its near edge.
 */
fun movedKeepingCircuits(ids: List<String>, circuits: List<List<String>>, from: Int, to: Int): List<String> {
    val moving = ids[from]
    val own = circuits.firstOrNull { moving in it }
    val rest = ids.toMutableList().apply { removeAt(from) }
    var at = to.coerceIn(0, rest.size)
    if (own != null) {
        val span = rest.indices.filter { rest[it] in own }
        if (span.isNotEmpty()) at = at.coerceIn(span.first(), span.last() + 1)
    } else {
        val inside = circuits.firstOrNull { c -> at in 1..rest.lastIndex && rest[at - 1] in c && rest[at] in c }
        if (inside != null) {
            val span = rest.indices.filter { rest[it] in inside }
            at = if (to > from) span.last() + 1 else span.first()
        }
    }
    return rest.apply { add(at, moving) }
}

/** [ids] with [block] moved whole to [toPosition] among the blocks and unlinked items. */
fun movedBlock(ids: List<String>, circuits: List<List<String>>, block: List<String>, toPosition: Int): List<String> {
    val units = mutableListOf<List<String>>()
    for (id in ids) {
        val circuit = circuits.firstOrNull { id in it }
        if (circuit == null) units += listOf(id)
        else if (units.none { id in it }) units += ids.filter { it in circuit }
    }
    val from = units.indexOfFirst { unit -> block.any { it in unit } }
    if (from < 0) return ids
    val unit = units.removeAt(from)
    units.add(toPosition.coerceIn(0, units.size), unit)
    return units.flatten()
}


/** Mid-round in a superset or circuit: the member up next after the latest turn logged in any of them. */
internal fun Workout.midRoundNext(): WorkoutExercise? {
    val latest = circuits.flatMap { membersOf(it) }.filter { it.turns() > 0 }.maxByOrNull { it.lastTurnAt() }
        ?: return null
    return upNextInRound(latest.id)
}
