package tv.prohibited.gridblast.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StarterPuzzlePackTest {
    private fun canSolve(attempt: PuzzleAttempt, remaining: Int): Boolean {
        if (attempt.solved) return true
        if (remaining == 0 || attempt.stuck) return false
        for (slot in attempt.state.tray.indices) {
            if (attempt.state.tray[slot] == null) continue
            for (row in 0 until GameEngine.SIZE) for (col in 0 until GameEngine.SIZE) {
                val result = attempt.place(slot, row, col)
                if (result !== attempt && canSolve(result, remaining - 1)) return true
            }
        }
        return false
    }

    @Test
    fun everyAuthoredPuzzleHasARealSolutionAndTwoRequirePlanningAhead() {
        val expected = mapOf("last-gap" to 1, "bridge" to 2, "stack" to 1, "corner" to 2, "crossroads" to 1)
        assertEquals(expected.keys, StarterPuzzlePack.puzzles.map { it.id }.toSet())
        for (puzzle in StarterPuzzlePack.puzzles) {
            val state = puzzle.start()
            val minimum = expected.getValue(puzzle.id)
            assertEquals(GameEngine.TRAY_SIZE, state.state.tray.filterNotNull().size)
            assertFalse(puzzle.title, canSolve(state, minimum - 1))
            assertTrue(puzzle.title, canSolve(state, minimum))
        }
    }

    @Test
    fun exhaustedFixedTrayDoesNotRefillAndUndoRestoresThePriorState() {
        val initial = StarterPuzzlePack.puzzles.first().start()
        assertSame(initial, initial.place(0, 7, 0))
        val first = initial.place(0, 0, 0)
        val second = first.place(1, 0, 4)
        val third = second.place(2, 2, 0)
        assertTrue(third.stuck)
        assertFalse(third.solved)
        assertTrue(third.state.tray.all { it == null })
        assertEquals(second, third.undo())
        assertEquals(initial, third.definition.start())
    }

    @Test
    fun crossingRequiresOneMoveAndClearsTheSharedCellOnce() {
        val attempt = StarterPuzzlePack.puzzles.last().start()
        val next = attempt.place(2, 4, 4)
        assertTrue(next.solved)
        assertTrue(next.state.board.all { it == 0 })
        assertSame(next, next.place(0, 0, 0))
        assertEquals(attempt, next.undo())
    }
}
