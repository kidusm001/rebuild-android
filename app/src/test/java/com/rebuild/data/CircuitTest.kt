package com.rebuild.data

import com.rebuild.domain.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

/** Supersets and circuits: what they record, how rounds turn and rest, and how they stay safe to save and open. */
class CircuitTest {
    private fun RebuildRepository.active() = requireNotNull(state.value.activeWorkout)
    private fun RebuildRepository.ex(index: Int) = active().exercises[index]

    private suspend fun RebuildRepository.link(vararg indexes: Int, id: String = "c1", rest: Int = 120) {
        val workout = active()
        execute(Action.LinkWorkoutExercises(workout.id, id, indexes.map { workout.exercises[it].id }, rest))
    }

    private suspend fun RebuildRepository.logOn(entryId: String, id: String, now: Long, warmup: Boolean = false) {
        val workout = active()
        val entry = workout.exercises.first { it.id == entryId }
        log(workout, entry, id = id, now = now, warmup = warmup)
    }

    @Test fun linkingMovesTheChosenExerciseNextToTheFirstAndRecordsTheCircuit() = runTest {
        val repo = repository()
        val workout = repo.start()
        val a = workout.exercises[0].id
        val c = workout.exercises[2].id
        repo.execute(Action.LinkWorkoutExercises(workout.id, "c1", listOf(a, c), 120))
        val linked = repo.active()
        assertEquals(listOf(a, c), linked.exercises.take(2).map { it.id })
        assertEquals(listOf(Circuit("c1", listOf(a, c), 120)), linked.circuits)
        assertEquals("every other exercise keeps its order",
            workout.exercises.map { it.id }.filterNot { it == c }.drop(1), linked.exercises.drop(2).map { it.id })
        // Repeating it changes nothing.
        val before = repo.state.value
        repo.execute(Action.LinkWorkoutExercises(workout.id, "c1", listOf(a, c), 120))
        assertEquals(before, repo.state.value)
    }

    @Test fun aRoundRestsOnlyAfterItsLastExercise() = runTest {
        val repo = repository()
        repo.start()
        repo.link(0, 1, rest = 150)
        val (a, b) = repo.active().exercises.take(2).map { it.id }

        repo.logOn(a, "a1", now = 2000)
        assertNull("mid-round: no rest", repo.state.value.restTimer)
        assertEquals(b, repo.active().upNextInRound(a)?.id)
        assertEquals(b, repo.active().nextFor(a)?.id)

        repo.logOn(b, "b1", now = 3000)
        val rest = requireNotNull(repo.state.value.restTimer)
        assertEquals(3000L + 150_000L, rest.deadline)
        assertEquals("c1", rest.circuitId)
        assertEquals(b, rest.exerciseId)
        assertEquals(a, repo.active().upNextInRound(b)?.id)
        assertEquals(1, repo.active().roundsDone(repo.active().circuits.single()))
        assertEquals(2, repo.active().currentRound(repo.active().circuits.single()))

        repo.logOn(a, "a2", now = 100_000)
        assertNull("starting the next round ends the round rest", repo.state.value.restTimer)
    }

    @Test fun warmUpsNeitherTurnTheRoundNorRest() = runTest {
        val repo = repository()
        repo.start()
        repo.link(0, 1)
        val a = repo.ex(0).id
        repo.logOn(a, "w", now = 1500, warmup = true)
        assertNull(repo.state.value.restTimer)
        assertEquals(0, repo.ex(0).turns())
        assertNull(repo.active().upNextInRound(a))
    }

    @Test fun outOfOrderLoggingStillEndsTheRoundOnce() = runTest {
        val repo = repository()
        repo.start()
        repo.link(0, 1, 2)
        val (a, b, c) = repo.active().exercises.take(3).map { it.id }
        repo.logOn(b, "b1", now = 2000)
        assertNull(repo.state.value.restTimer)
        assertEquals("the next one after B still owed this round", c, repo.active().upNextInRound(b)?.id)
        repo.logOn(a, "a1", now = 3000)
        assertNull(repo.state.value.restTimer)
        repo.logOn(c, "c1", now = 4000)
        assertEquals("c1", repo.state.value.restTimer?.circuitId)
    }

    @Test fun unevenTargetsFinishWithTheLongerExerciseAloneOnTheRoundRest() = runTest {
        val repo = repository()
        val workout = repo.start()
        val a = workout.exercises[0]
        val b = workout.exercises[1]
        // B asks for one set fewer than A today.
        repo.execute(Action.EditToday(b.id, b.exercise.id, (a.targetSets!! - 1).coerceAtLeast(1), b.restSeconds))
        repo.link(0, 1, rest = 90)
        var now = 2000L
        val targetA = repo.ex(0).targetSets!!
        repeat(targetA) { round ->
            repo.logOn(a.id, "a$round", now = now++)
            if (repo.ex(1).inRotation()) repo.logOn(b.id, "b$round", now = now++)
            val timer = repo.state.value.restTimer
            if (round < targetA - 1) assertEquals("c1", timer?.circuitId)
        }
        val circuit = repo.active().circuits.single()
        assertEquals(targetA, repo.active().roundCount(circuit))
        assertEquals(targetA, repo.active().roundsDone(circuit))
    }

    @Test fun aSkippedExerciseLeavesTheRotationAndTheOtherRunsAsStraightSets() = runTest {
        val repo = repository()
        repo.start()
        repo.link(0, 1, rest = 100)
        val (a, b) = repo.active().exercises.take(2).map { it.id }
        repo.execute(Action.SetSkipped(repo.active().id, b, true))
        repo.logOn(a, "a1", now = 2000)
        assertEquals("c1", repo.state.value.restTimer?.circuitId)
        assertEquals(2000L + 100_000L, repo.state.value.restTimer?.deadline)
        repo.execute(Action.SetSkipped(repo.active().id, b, false))
        assertEquals("back at its own turn count", b, repo.active().nextInCircuit(a)?.id)
    }

    @Test fun anExtraSetBeyondTheTargetRestsOnItsOwn() = runTest {
        val repo = repository()
        val workout = repo.start()
        repo.execute(Action.EditToday(workout.exercises[0].id, workout.exercises[0].exercise.id, 1,
            workout.exercises[0].restSeconds))
        repo.execute(Action.EditToday(workout.exercises[1].id, workout.exercises[1].exercise.id, 1,
            workout.exercises[1].restSeconds))
        repo.link(0, 1)
        val (a, b) = repo.active().exercises.take(2).map { it.id }
        repo.logOn(a, "a1", now = 2000)
        repo.logOn(b, "b1", now = 3000)
        repo.logOn(a, "a-extra", now = 4000)
        val timer = requireNotNull(repo.state.value.restTimer)
        assertNull(timer.circuitId)
        assertEquals(4000L + repo.ex(0).restSeconds * 1000L, timer.deadline)
    }

    @Test fun aRestPauseMemberFinishedMidRoundClearsItsShortPauseAndSaves() = runTest {
        val repo = repository()
        repo.start()
        repo.link(0, 1)
        val workout = repo.active()
        val a = workout.exercises[0].id
        repo.execute(Action.LogStage(workout.id, a, "rp", SetMethod.REST_PAUSE, "s1", 20.0, 8, null, 2000))
        repo.execute(Action.StartShortPause(workout.id, a, 20, 2100))
        assertTrue(repo.state.value.restTimer!!.shortPause)
        repo.execute(Action.LogStage(workout.id, a, "rp", SetMethod.REST_PAUSE, "s2", 20.0, 3, null, 2200))
        repo.execute(Action.StartShortPause(workout.id, a, 20, 2300))
        repo.execute(Action.FinishGroup(workout.id, a, "rp", 2400))
        assertNull("finishing it mid-round leaves no rest at all", repo.state.value.restTimer)
        assertEquals(1, repo.ex(0).turns())
    }

    @Test fun aDropRestartsOnlyTheRestOfTheSetItFollows() = runTest {
        val repo = repository()
        repo.start()
        repo.link(0, 1, rest = 120)
        val workout = repo.active()
        val (a, b) = workout.exercises.take(2).map { it.id }
        repo.logOn(a, "a1", now = 2000)
        repo.execute(Action.LogDrop(workout.id, a, "d", "a1-drop", 15.0, 6, null, 2100))
        assertNull("mid-round a drop starts no rest", repo.state.value.restTimer)
        assertEquals(1, repo.ex(0).turns())
        repo.logOn(b, "b1", now = 3000)
        repo.execute(Action.LogDrop(workout.id, b, "d2", "b1-drop", 15.0, 6, null, 3500))
        val timer = requireNotNull(repo.state.value.restTimer)
        assertEquals("c1", timer.circuitId)
        assertEquals(3500L + 120_000L, timer.deadline)
    }

    @Test fun startRestMidRoundIsTheExercisesOwn() = runTest {
        val repo = repository()
        repo.start()
        repo.link(0, 1)
        val a = repo.ex(0)
        repo.logOn(a.id, "a1", now = 2000)
        repo.execute(Action.StartRest("r", repo.active().id, a.id, 2100))
        assertEquals(2100L + a.restSeconds * 1000L, repo.state.value.restTimer?.deadline)
        assertNull(repo.state.value.restTimer?.circuitId)
    }

    @Test fun movesKeepACircuitTogether() = runTest {
        val repo = repository()
        repo.start()
        repo.link(1, 2)
        val ids = repo.active().exercises.map { it.id }
        val workout = repo.active()
        // Dragging the first exercise between the two members lands it after the block.
        repo.execute(Action.MoveWorkoutExercise(workout.id, ids[0], 1))
        assertEquals(listOf(ids[1], ids[2], ids[0]), repo.active().exercises.take(3).map { it.id })
        // A member can't leave its block by moving.
        repo.execute(Action.MoveWorkoutExercise(workout.id, ids[1], 2))
        val order = repo.active().exercises.map { it.id }
        assertEquals(listOf(ids[2], ids[1], ids[0]), order.take(3))
        assertEquals("members are listed in the order they're done", listOf(ids[2], ids[1]),
            repo.active().circuits.single().memberIds)
        repo.execute(Action.MoveCircuit(workout.id, "c1", 1))
        assertEquals(listOf(ids[0], ids[2], ids[1]), repo.active().exercises.take(3).map { it.id })
    }

    @Test fun unlinkingAndRemovingDissolveACircuitLeftWithOneExercise() = runTest {
        val repo = repository()
        val workout = repo.start()
        repo.execute(Action.AddWorkoutExercise(workout.id, "extra", "row-db", sets = 3))
        val extra = repo.active().exercises.indexOfFirst { it.id == "extra" }
        repo.link(0, extra)
        assertEquals(1, repo.active().circuits.size)
        repo.execute(Action.RemoveWorkoutExercise(workout.id, "extra", 0))
        assertTrue(repo.active().circuits.isEmpty())

        repo.link(0, 1, 2, id = "c2")
        repo.execute(Action.UnlinkWorkoutExercise(workout.id, repo.ex(1).id))
        assertEquals(2, repo.active().circuits.single().memberIds.size)
        assertEquals("the unlinked exercise sits after the block", repo.active().circuits.single().memberIds,
            repo.active().exercises.take(2).map { it.id })
    }

    @Test fun cardioAndOpenEndedExercisesCantBeLinked() = runTest {
        val repo = repository()
        val workout = repo.start()
        repo.execute(Action.AddWorkoutExercise(workout.id, "open", "row-db"))
        failure("set goal") {
            repo.execute(Action.LinkWorkoutExercises(workout.id, "c", listOf(workout.exercises[0].id, "open"), 60))
        }
        val cardio = repo.state.value.exercises.first { it.measure == Measure.CARDIO }
        repo.execute(Action.AddWorkoutExercise(workout.id, "cardio", cardio.id))
        failure("cardio") {
            repo.execute(Action.LinkWorkoutExercises(workout.id, "c", listOf(workout.exercises[0].id, "cardio"), 60))
        }
        repo.execute(Action.SetEntryGoal(workout.id, "open", 3, null, null, 60, false))
        repo.execute(Action.LinkWorkoutExercises(workout.id, "c", listOf(workout.exercises[0].id, "open"), 60))
        failure("set goal") { repo.execute(Action.SetEntryGoal(workout.id, "open", null, null, null, 60, false)) }
    }

    @Test fun aFinishedWorkoutsGroupsCanBeCorrectedWithoutTouchingRestOrRecords() = runTest {
        val repo = repository()
        val workout = repo.start()
        repo.log(id = "s1", now = 2000)
        repo.execute(Action.FinishWorkout(5000))
        val finished = repo.state.value.workouts.single()
        repo.start(template = "pull")
        repo.log(id = "live", now = 6000)
        val liveRest = repo.state.value.restTimer
        assertNotNull(liveRest)

        val (a, b) = finished.exercises.take(2).map { it.id }
        repo.execute(Action.LinkWorkoutExercises(finished.id, "h1", listOf(a, b), 90))
        repo.execute(Action.SetCircuitRest(finished.id, "h1", 60))
        val corrected = repo.state.value.workouts.first { it.id == finished.id }
        assertEquals(Circuit("h1", listOf(a, b), 60), corrected.circuits.single())
        assertEquals(finished.exercises.flatMap { it.sets }, corrected.exercises.flatMap { it.sets })
        assertEquals(finished.countedForWeek, corrected.countedForWeek)
        assertEquals(liveRest, repo.state.value.restTimer)
        repo.execute(Action.DissolveCircuit(finished.id, "h1"))
        assertTrue(repo.state.value.workouts.first { it.id == finished.id }.circuits.isEmpty())
        assertEquals(liveRest, repo.state.value.restTimer)
        assertEquals(workout.id, finished.id)
    }

    @Test fun aPlannedCircuitStartsWithEveryWorkoutUnderFreshIds() = runTest {
        val repo = repository()
        repo.execute(Action.SelectPhase(Phase.BASELINE))
        val planned = repo.state.value.plannedExercises(repo.state.value.templates.first { it.id == "push" },
            Phase.BASELINE)
        val first = planned[0].slotId
        val third = planned[2].slotId
        repo.execute(Action.SavePlanCircuit(Phase.BASELINE, "push", Circuit("p1", listOf(first, third), 120)))
        val after = repo.state.value.plannedExercises(repo.state.value.templates.first { it.id == "push" },
            Phase.BASELINE)
        assertEquals("members are listed together", listOf(first, third), after.take(2).map { it.slotId })

        val one = repo.start()
        assertEquals(listOf(one.exercises[0].id, one.exercises[1].id), one.circuits.single().memberIds)
        assertNotEquals("p1", one.circuits.single().id)
        repo.execute(Action.FinishWorkout(5000))
        val two = repo.start()
        assertNotEquals(one.circuits.single().id, two.circuits.single().id)
    }

    @Test fun takingACopyOffTheWeekDropsItsPlannedCircuits() = runTest {
        val repo = repository()
        repo.execute(Action.SelectPhase(Phase.BASELINE))
        val ids = repo.state.value.exercises.filter { it.measure == Measure.REPS }.take(2).map { it.id }
        val exercises = ids.map { RoutineExercise(it, 3, 8, 12, 90, false) }
        repo.execute(Action.SaveRoutine("r1", "Arms", exercises, listOf(Circuit("rc", ids, 100))))
        repo.execute(Action.ScheduleRoutine("copy", Phase.BASELINE, 7, "r1", alongside = true))
        val copy = repo.state.value.placements.single()
        assertEquals(1, repo.state.value.planCircuits.count { it.routineId == copy.id })
        assertFalse(repo.state.value.libraryDiffers(copy))
        repo.execute(Action.SaveRoutine("r1", "Arms", exercises, emptyList()))
        assertTrue("only the circuits differ", repo.state.value.libraryDiffers(copy))
        repo.execute(Action.UpdatePlacementFromRoutine(copy.id))
        assertTrue(repo.state.value.planCircuits.none { it.routineId == copy.id })
        repo.execute(Action.SaveRoutine("r1", "Arms", exercises, listOf(Circuit("rc", ids, 100))))
        repo.execute(Action.UpdatePlacementFromRoutine(copy.id))
        repo.execute(Action.RemoveFromWeeklyPlan(Phase.BASELINE, copy.id))
        assertTrue(repo.state.value.planCircuits.isEmpty())
    }

    @Test fun anExtraWorkoutFromARoutineStartsWithItsCircuits() = runTest {
        val repo = repository()
        repo.execute(Action.SelectPhase(Phase.BASELINE))
        val ids = repo.state.value.exercises.filter { it.measure == Measure.REPS }.take(3).map { it.id }
        repo.execute(Action.SaveRoutine("r1", "Arms", ids.map { RoutineExercise(it, 3, 8, 12, 90, false) },
            listOf(Circuit("rc", listOf(ids[0], ids[2]), 100))))
        repo.execute(Action.StartExtraWorkout(1000, routineId = "r1"))
        val workout = repo.active()
        assertEquals(listOf(ids[0], ids[2], ids[1]), workout.exercises.map { it.exercise.id })
        assertEquals(workout.exercises.take(2).map { it.id }, workout.circuits.single().memberIds)
    }

    @Test fun circuitsRoundTripAndOlderVersionsCantCarryThem() = runTest {
        val repo = repository()
        repo.start()
        repo.link(0, 1)
        repo.logOn(repo.ex(0).id, "a1", now = 2000)
        repo.logOn(repo.ex(1).id, "b1", now = 3000)
        val state = repo.state.value
        assertNotNull(state.restTimer?.circuitId)
        val encoded = SnapshotCodec.encode(state)
        assertEquals(state, SnapshotCodec.decode(encoded))
        failure("version-nine") { SnapshotCodec.decode(relabelled(encoded, 9, 8)) }
    }

    @Test fun aVersionEightSnapshotOpensUnchangedWithNoCircuits() = runTest {
        val repo = repository()
        repo.start()
        repo.log(id = "s1", now = 2000)
        repo.execute(Action.FinishWorkout(5000))
        val saved = repo.state.value
        val store = MemoryPersistence(v8Json(saved))
        val opened = repository(store).state.value
        assertEquals(saved, opened)
        assertEquals(9, opened.schemaVersion)
        assertEquals(saved.revision, opened.revision)
    }

    @Test fun malformedCircuitsAreRefused() = runTest {
        val repo = repository()
        repo.start()
        repo.link(0, 1)
        val state = repo.state.value
        val workout = state.activeWorkout!!
        fun with(circuits: List<Circuit>) = state.copy(workouts = state.workouts.map {
            if (it.id == workout.id) it.copy(circuits = circuits) else it
        })
        val a = workout.exercises[0].id
        val b = workout.exercises[1].id
        failure("2–10") { SnapshotCodec.validate(with(listOf(Circuit("x", listOf(a), 60)))) }
        failure("missing") { SnapshotCodec.validate(with(listOf(Circuit("x", listOf(a, "nope"), 60)))) }
        failure("only one") {
            SnapshotCodec.validate(with(listOf(Circuit("x", listOf(a, b), 60), Circuit("y", listOf(b, workout.exercises[2].id), 60))))
        }
        failure("Rest") { SnapshotCodec.validate(with(listOf(Circuit("x", listOf(a, b), 0)))) }
        // Members out of place are still valid: readers pull them together, so no order can stop data saving.
        SnapshotCodec.validate(with(listOf(Circuit("x", listOf(a, workout.exercises.last().id), 60))))
    }

    @Test fun manyRandomActionsAlwaysLeaveSavableData() = runTest {
        val random = java.util.Random(7)
        repeat(20) { run ->
            val repo = repository()
            repo.start()
            var now = 2000L
            repeat(60) { step ->
                val workout = repo.active()
                val entries = workout.exercises
                val pick = entries[random.nextInt(entries.size)]
                runCatching {
                    when (random.nextInt(9)) {
                        0 -> repo.execute(Action.LinkWorkoutExercises(workout.id, "c${random.nextInt(3)}",
                            entries.shuffled(random).take(2 + random.nextInt(2)).map { it.id }, 60 + random.nextInt(60)))
                        1 -> repo.execute(Action.UnlinkWorkoutExercise(workout.id, pick.id))
                        2 -> repo.execute(Action.MoveWorkoutExercise(workout.id, pick.id, random.nextInt(entries.size)))
                        3 -> workout.circuits.randomOrNull()?.let {
                            repo.execute(Action.MoveCircuit(workout.id, it.id, random.nextInt(entries.size)))
                        }
                        4 -> repo.execute(Action.SetSkipped(workout.id, pick.id, !pick.skipped))
                        5 -> repo.execute(Action.LogDrop(workout.id, pick.id, "g$run-$step", "d$run-$step", 10.0, 5,
                            null, now++))
                        6 -> repo.execute(Action.StartRest("r$run-$step", workout.id, pick.id, now++))
                        else -> repo.log(workout, pick, id = "s$run-$step", now = now++)
                    }
                }
                SnapshotCodec.validate(repo.state.value)
                val circuits = repo.active().circuits
                repo.active().circuitBlocks().forEach { (circuit, span) ->
                    assertEquals("circuit ${circuit.id} stays together", circuit.memberIds.size, span.count())
                }
                assertTrue(circuits.all { it.memberIds.size >= 2 })
            }
        }
    }

    /**
     * The fact this feature is safe because of: with no superset or circuit anywhere, every rest, move, order, resume and
     * rest wording is exactly what 0.8.0 produced.
     */
    @Test fun withoutCircuitsEverythingBehavesAsBefore() = runTest {
        val repo = repository()
        val workout = repo.start()
        fun rest() = requireNotNull(repo.state.value.restTimer)
        val a = workout.exercises[0]
        // A working set rests the exercise's own time.
        repo.log(workout, a, id = "s1", now = 2000)
        assertEquals(2000L + a.restSeconds * 1000L, rest().deadline)
        assertNull(rest().circuitId)
        val context = requireNotNull(com.rebuild.platform.restContext(repo.state.value, rest()))
        assertEquals("Next: set 2 of ${a.targetSets}", context.next)
        assertEquals("Set 2", context.headline)
        assertEquals("of ${a.targetSets} · ${a.exercise.name}", context.detail)
        // A drop restarts it from the drop.
        repo.execute(Action.LogDrop(workout.id, a.id, "g", "d1", 15.0, 6, null, 3000))
        assertEquals(3000L + a.restSeconds * 1000L, rest().deadline)
        // A finished rest-pause set rests once, from its finish.
        val b = workout.exercises[1]
        repo.execute(Action.LogStage(workout.id, b.id, "rp", SetMethod.REST_PAUSE, "r1", 20.0, 8, null, 4000))
        assertNull(repo.state.value.restTimer)
        repo.execute(Action.FinishGroup(workout.id, b.id, "rp", 4500))
        assertEquals(4500L + b.restSeconds * 1000L, rest().deadline)
        // Start rest is still cardio's alone.
        failure("Rest starts by itself") { repo.execute(Action.StartRest("x", workout.id, a.id, 5000)) }
        // A timed effort rests its own time.
        val plank = repo.state.value.exercises.first { it.measure == Measure.TIMED }
        repo.execute(Action.AddWorkoutExercise(workout.id, "plank", plank.id))
        repo.execute(Action.SaveEffort(workout.id, "plank", "e1", 30, null, null, 6000))
        val plankEntry = repo.active().exercises.first { it.id == "plank" }
        assertEquals(6000L + plankEntry.restSeconds * 1000L, rest().deadline)
        // Moves are a plain remove-and-insert.
        val ids = repo.active().exercises.map { it.id }
        repo.execute(Action.MoveWorkoutExercise(workout.id, ids[0], 2))
        assertEquals(ids.toMutableList().apply { add(2, removeAt(0)) }, repo.active().exercises.map { it.id })
        // Resume opens the first exercise short of its target, as before.
        assertEquals(repo.active().exercises.first { !it.skipped && it.belowTarget() }, repo.active().resumeExercise())
        assertTrue(repo.state.value.workouts.all { it.circuits.isEmpty() })
        // The plan's order is its saved order, unchanged by the circuit step.
        val push = repo.state.value.templates.first { it.id == "push" }
        val planned = repo.state.value.plannedExercises(push, Phase.BASELINE).map { it.slotId }
        assertEquals(push.slots.map { it.id }.filter { id -> planned.contains(id) }, planned.filter { id ->
            push.slots.any { it.id == id } })
    }

    @Test fun aPlannedCircuitThatLostAnExerciseCanStillBeEditedOrEnded() = runTest {
        val repo = repository()
        repo.execute(Action.SelectPhase(Phase.BASELINE))
        val push = repo.state.value.templates.first { it.id == "push" }
        val (a, b, c) = repo.state.value.plannedExercises(push, Phase.BASELINE).take(3).map { it.slotId }
        repo.execute(Action.SavePlanCircuit(Phase.BASELINE, "push", Circuit("p", listOf(a, b, c), 120)))
        repo.execute(Action.SetPlanSlotRemoved(Phase.BASELINE, c, true))
        assertEquals(listOf(a, b), repo.state.value.plannedCircuits(push, Phase.BASELINE).single().memberIds)
        // Its rest still changes, with the removed exercise kept for when it comes back.
        repo.execute(Action.SavePlanCircuit(Phase.BASELINE, "push", Circuit("p", listOf(a, b, c), 90)))
        assertEquals(90, repo.state.value.planCircuits.single().circuit.roundRestSeconds)
        repo.execute(Action.SetPlanSlotRemoved(Phase.BASELINE, c, false))
        assertEquals(listOf(a, b, c), repo.state.value.plannedCircuits(push, Phase.BASELINE).single().memberIds)
        // A removed exercise never joins anew.
        repo.execute(Action.SetPlanSlotRemoved(Phase.BASELINE, c, true))
        val d = repo.state.value.plannedExercises(push, Phase.BASELINE).first { it.slotId !in listOf(a, b, c) }.slotId
        failure("no longer in") {
            repo.execute(Action.SavePlanCircuit(Phase.BASELINE, "push", Circuit("q", listOf(d, "gone"), 60)))
        }
    }

    @Test fun anExerciseOfADormantPlannedCircuitCanJoinANewOne() = runTest {
        val repo = repository()
        repo.execute(Action.SelectPhase(Phase.BASELINE))
        val push = repo.state.value.templates.first { it.id == "push" }
        val (a, b, c) = repo.state.value.plannedExercises(push, Phase.BASELINE).take(3).map { it.slotId }
        repo.execute(Action.SavePlanCircuit(Phase.BASELINE, "push", Circuit("old", listOf(a, c), 120)))
        repo.execute(Action.SetPlanSlotRemoved(Phase.BASELINE, c, true))
        assertTrue(repo.state.value.plannedCircuits(push, Phase.BASELINE).isEmpty())
        repo.execute(Action.SavePlanCircuit(Phase.BASELINE, "push", Circuit("new", listOf(a, b), 60)))
        assertEquals(listOf("new"), repo.state.value.planCircuits.map { it.circuit.id })
        SnapshotCodec.validate(repo.state.value)
    }
}
