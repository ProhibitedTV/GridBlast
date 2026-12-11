package tv.prohibited.gridblast.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import tv.prohibited.gridblast.game.Cell
import tv.prohibited.gridblast.game.DragPlacement
import tv.prohibited.gridblast.game.GameEngine
import tv.prohibited.gridblast.game.PuzzleDefinition
import tv.prohibited.gridblast.game.StarterPuzzlePack

@Composable
internal fun PuzzlePackScreen(
    completed: Set<String>,
    onChoose: (String) -> Unit,
    onBack: () -> Unit,
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp).testTag("puzzles-home")) {
                    Text("Main Menu")
                }
                Text("Puzzle Pack", Modifier.testTag("puzzle-pack-title").semantics { heading() },
                    style = MaterialTheme.typography.headlineLarge)
                Text("Five hand-built boards. Three fixed shapes per puzzle. Retry anytime.")
                Text("${StarterPuzzlePack.puzzles.count { it.id in completed }} of ${StarterPuzzlePack.puzzles.size} solved",
                    modifier = Modifier.testTag("puzzle-pack-progress"), color = MaterialTheme.colorScheme.primary)
                StarterPuzzlePack.puzzles.forEachIndexed { index, puzzle ->
                    OutlinedButton(
                        onClick = { onChoose(puzzle.id) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).testTag("puzzle-${puzzle.id}"),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                            Text("${index + 1}. ${puzzle.title}" + if (puzzle.id in completed) " · Solved" else "")
                            Text(puzzle.goal.label, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PuzzlePlayScreen(
    puzzle: PuzzleDefinition,
    onSolved: (String) -> Unit,
    onBack: () -> Unit,
) {
    var attempt by remember(puzzle.id) { mutableStateOf(puzzle.start()) }
    var selected by remember(puzzle.id) { mutableIntStateOf(-1) }
    var drag by remember(puzzle.id) { mutableStateOf<Pair<Int, Offset>?>(null) }
    var boardBounds by remember { mutableStateOf(Rect.Zero) }
    var invalid by remember(puzzle.id) { mutableStateOf(false) }
    val compact = LocalConfiguration.current.let { it.screenHeightDp < 700 || it.fontScale >= 1.4f }
    val game = attempt.state
    val playable = !attempt.solved && !attempt.stuck
    val lift = with(LocalDensity.current) { 92.dp.toPx() }
    val inset = with(LocalDensity.current) { 4.dp.toPx() }

    fun anchor(slot: Int, point: Offset): Cell? {
        val piece = game.tray.getOrNull(slot) ?: return null
        return DragPlacement.target(
            fingerX = point.x, fingerY = point.y,
            boardLeft = boardBounds.left, boardTop = boardBounds.top,
            boardWidth = boardBounds.width, boardHeight = boardBounds.height,
            pieceRows = piece.cells.maxOf { it.row } + 1, pieceCols = piece.cells.maxOf { it.col } + 1,
            liftPx = lift, insetPx = inset,
        )
    }

    fun place(slot: Int, row: Int, column: Int) {
        if (!playable) return
        val next = attempt.place(slot, row, column)
        invalid = next === attempt
        if (!invalid) {
            attempt = next
            selected = -1
            if (next.solved) onSolved(puzzle.id)
        }
    }

    val moving = drag
    val target = moving?.let { anchor(it.first, it.second) }
    val previewPiece = moving?.let { game.tray[it.first] }
    val analysis = if (target != null && moving != null) GameEngine.analyze(game, moving.first, target.row, target.col) else null
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 12.dp)) {
            val size = minOf(maxWidth, if (compact) 250.dp else 372.dp)
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp),
            ) {
                TextButton(onClick = onBack, modifier = Modifier.align(Alignment.Start)
                    .heightIn(min = 48.dp).testTag("puzzle-back")) { Text("Puzzle Pack") }
                Text(puzzle.title, Modifier.testTag("puzzle-title").semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Text(puzzle.goal.label, Modifier.testTag("puzzle-goal"), textAlign = TextAlign.Center)
                Text(
                    when {
                        attempt.solved -> "Puzzle solved!"
                        attempt.stuck -> "No moves left. Undo or retry."
                        invalid -> "That shape doesn't fit there."
                        selected >= 0 -> "Choose a highlighted cell."
                        else -> "Drag a shape, or tap it and then tap a highlighted cell."
                    },
                    Modifier.testTag("puzzle-status").semantics { liveRegion = LiveRegionMode.Polite },
                    color = if (attempt.solved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                )
                Board(
                    game = game,
                    previewPiece = previewPiece,
                    previewClears = analysis?.clearedIndices ?: emptySet(),
                    selectedSlot = selected,
                    showLegalAnchors = playable && selected >= 0 && drag == null,
                    previewCell = target,
                    validPreview = analysis != null,
                    flashCells = emptySet(),
                    flashAlpha = 0f,
                    modifier = Modifier.size(size).testTag("puzzle-board")
                        .onGloballyPositioned { boardBounds = it.boundsInWindow() },
                    onCellTapped = { row, column -> place(selected, row, column) },
                )
                Row(Modifier.widthIn(max = 410.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(GameEngine.TRAY_SIZE) { slot ->
                        TrayPiece(
                            piece = game.tray[slot], slot = slot, selected = selected == slot,
                            enabled = playable, modifier = Modifier.weight(1f), compact = compact,
                            onSelect = { selected = if (selected == slot) -1 else slot; invalid = false },
                            onDragPoint = { selected = slot; invalid = false; drag = slot to it },
                            onDrop = { point ->
                                val cell = anchor(slot, point)
                                if (cell == null) invalid = true else place(slot, cell.row, cell.col)
                                drag = null
                            },
                            onCancel = { drag = null },
                        )
                    }
                }
                Row(Modifier.widthIn(max = 410.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { attempt = attempt.undo(); selected = -1; invalid = false; drag = null },
                        enabled = attempt.canUndo,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("puzzle-undo"),
                    ) { Text("Undo") }
                    Button(
                        onClick = { attempt = puzzle.start(); selected = -1; invalid = false; drag = null },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("puzzle-retry"),
                    ) { Text("Retry") }
                }
            }
        }
    }
}
