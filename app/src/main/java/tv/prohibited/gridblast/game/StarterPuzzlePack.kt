package tv.prohibited.gridblast.game

internal enum class PuzzleGoal(val label: String) {
    LINE("Clear any line."),
    DOUBLE("Clear at least two lines with one move."),
    CROSS("Clear a row and a column with the same move.");

    fun met(analysis: PlacementAnalysis): Boolean = when (this) {
        LINE -> analysis.linesCleared > 0
        DOUBLE -> analysis.linesCleared >= 2
        CROSS -> analysis.clearedRows.isNotEmpty() && analysis.clearedColumns.isNotEmpty()
    }
}

internal data class PuzzleDefinition(
    val id: String,
    val title: String,
    val goal: PuzzleGoal,
    val board: List<Int>,
    val shapeIds: List<Int>,
) {
    fun start() = PuzzleAttempt(this, listOf(GameState(board = board, tray = shapeIds.map(GameEngine::pieceFromId))))
}

internal data class PuzzleAttempt(
    val definition: PuzzleDefinition,
    private val states: List<GameState>,
    val solved: Boolean = false,
) {
    val state: GameState get() = states.last()
    val canUndo: Boolean get() = states.size > 1
    val stuck: Boolean get() = !solved && !GameEngine.hasAnyMove(state)
    val moves: Int get() = states.size - 1

    fun place(slot: Int, row: Int, col: Int): PuzzleAttempt {
        if (solved) return this
        val analysis = GameEngine.analyze(state, slot, row, col) ?: return this
        val piece = state.tray[slot] ?: return this
        val board = state.board.toMutableList()
        analysis.placedIndices.forEach { board[it] = piece.colorId }
        analysis.clearedIndices.forEach { board[it] = 0 }
        val tray = state.tray.toMutableList()
        tray[slot] = null
        // Keep the actual authored tray; Classic's engine would refill it.
        return copy(states = states + GameState(board = board, tray = tray), solved = definition.goal.met(analysis))
    }

    fun undo(): PuzzleAttempt = if (canUndo) copy(states = states.dropLast(1), solved = false) else this
}

internal object StarterPuzzlePack {
    private fun board(vararg occupied: Pair<Int, String>): List<Int> {
        val rows = MutableList(GameEngine.SIZE) { "........" }
        occupied.forEach { (row, pattern) ->
            require(pattern.length == GameEngine.SIZE && pattern.all { it == '.' || it == '#' })
            rows[row] = pattern
        }
        return rows.flatMapIndexed { row, pattern ->
            pattern.mapIndexed { col, symbol -> if (symbol == '#') 1 + (row + col) % 5 else 0 }
        }
    }

    val puzzles: List<PuzzleDefinition> = listOf(
        PuzzleDefinition("last-gap", "Last Gap", PuzzleGoal.LINE, board(7 to "#####..."), listOf(2, 5, 9)),
        PuzzleDefinition("bridge", "Bridge the Gap", PuzzleGoal.LINE, board(7 to "##....##"), listOf(1, 1, 6)),
        PuzzleDefinition("stack", "Stacked Clear", PuzzleGoal.DOUBLE, board(6 to "#######.", 7 to "#######."), listOf(5, 2, 9)),
        PuzzleDefinition("corner", "The Corner Turn", PuzzleGoal.DOUBLE, board(5 to "###...##", 6 to "###...##"), listOf(9, 5, 0)),
        PuzzleDefinition(
            "crossroads", "Crossroads", PuzzleGoal.CROSS,
            board(
                0 to "....#...", 1 to "....#...", 2 to "....#...", 3 to "....#...",
                4 to "####.###", 5 to "....#...", 6 to "....#...", 7 to "....#...",
            ),
            listOf(9, 16, 0),
        ),
    )
}
