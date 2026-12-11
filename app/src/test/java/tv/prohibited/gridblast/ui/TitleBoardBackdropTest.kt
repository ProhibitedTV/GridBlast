package tv.prohibited.gridblast.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleBoardBackdropTest {
    @Test
    fun demoPlacesWithoutCollisionsThenClearsOnlyTheBottomRow() {
        val filled = titleBoardSeed.map { it.column to it.row }.toMutableSet()
        assertEquals(titleBoardSeed.size, filled.size)
        var priorEnd = 0f
        titleBoardMoves.forEachIndexed { index, move ->
            assertTrue(move.from >= priorEnd && move.to > move.from && move.to < 1f)
            priorEnd = move.to
            for (tile in move.tiles) {
                assertTrue(tile.column in 0 until TITLE_BOARD_SIZE && tile.row in 0 until TITLE_BOARD_SIZE)
                assertTrue(filled.add(tile.column to tile.row))
            }
            val fullRows = (0 until TITLE_BOARD_SIZE).filter { row ->
                (0 until TITLE_BOARD_SIZE).all { (it to row) in filled }
            }
            assertEquals(if (index == titleBoardMoves.lastIndex) listOf(TITLE_BOARD_SIZE - 1) else emptyList<Int>(), fullRows)
        }
    }
}
