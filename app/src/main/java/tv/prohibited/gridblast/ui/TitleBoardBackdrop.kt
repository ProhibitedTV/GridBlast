package tv.prohibited.gridblast.ui

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext

internal const val TITLE_BOARD_SIZE = 8

internal data class TitleTile(val column: Int, val row: Int, val color: Int)
internal data class TitleMove(val from: Float, val to: Float, val tiles: List<TitleTile>)

internal val titleBoardSeed = listOf(
    TitleTile(0, 5, 0), TitleTile(0, 6, 0), TitleTile(1, 6, 0),
    TitleTile(0, 7, 1), TitleTile(1, 7, 1), TitleTile(2, 7, 1), TitleTile(3, 7, 1),
    TitleTile(2, 5, 2), TitleTile(3, 5, 2), TitleTile(3, 6, 2),
)
internal val titleBoardMoves = listOf(
    TitleMove(0.10f, 0.25f, listOf(TitleTile(4, 6, 2), TitleTile(5, 6, 2), TitleTile(4, 7, 2), TitleTile(5, 7, 2))),
    TitleMove(0.33f, 0.47f, listOf(TitleTile(6, 6, 0), TitleTile(6, 7, 0))),
    TitleMove(0.55f, 0.70f, listOf(TitleTile(7, 5, 1), TitleTile(7, 6, 1), TitleTile(7, 7, 1))),
)
private const val CLEAR_START = 0.72f
private const val CLEAR_END = 0.80f
private val titleTileColors = listOf(Color(0xFF64B5F6), Color(0xFF74E0B9), Color(0xFFAFA1FF))

private fun ramp(value: Float, start: Float, end: Float): Float =
    ((value - start) / (end - start)).coerceIn(0f, 1f)

private fun smooth(value: Float): Float = value * value * (3f - 2f * value)

@Composable
private fun platformMotionEnabled(): Boolean {
    val resolver = LocalContext.current.contentResolver
    fun readScale() = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    val initial = remember(resolver) { readScale() }
    return produceState(initialValue = initial, resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                value = readScale()
            }
        }
        val setting = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        resolver.registerContentObserver(setting, false, observer)
        value = readScale()
        awaitDispose { resolver.unregisterContentObserver(observer) }
    }.value
}

/** Decorative only: no focus, taps, sound, or game-state access. */
@Composable
internal fun TitleBoardBackdrop(motionEnabled: Boolean) {
    val phaseState = if (motionEnabled && platformMotionEnabled()) {
        rememberInfiniteTransition(label = "title practice board").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "title board phase",
        )
    } else null

    Canvas(Modifier.fillMaxSize()) {
        val phase = phaseState?.value
        val board = minOf(size.width * 0.84f, size.height * 0.56f)
        val cell = board / TITLE_BOARD_SIZE
        val origin = Offset((size.width - board) / 2f, (size.height * 0.22f - board / 2f).coerceAtLeast(0f))
        val cellSize = Size(cell * 0.85f, cell * 0.85f)
        val corners = CornerRadius(cell * 0.17f)
        val gap = cell * 0.075f

        fun drawTile(tile: TitleTile, rowOffset: Float, alpha: Float) {
            if (alpha <= 0f) return
            drawRoundRect(
                color = titleTileColors[tile.color].copy(alpha = alpha),
                topLeft = origin + Offset(tile.column * cell + gap, (tile.row + rowOffset) * cell + gap),
                size = cellSize,
                cornerRadius = corners,
            )
        }

        repeat(TITLE_BOARD_SIZE) { row ->
            repeat(TITLE_BOARD_SIZE) { column ->
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.026f),
                    topLeft = origin + Offset(column * cell + gap, row * cell + gap),
                    size = cellSize,
                    cornerRadius = corners,
                )
            }
        }

        clipRect(origin.x, origin.y, origin.x + board, origin.y + board) {
            val visibility = if (phase == null) 1f else smooth(ramp(phase, 0f, 0.09f)) * (1f - smooth(ramp(phase, 0.86f, 1f)))
            val clear = if (phase == null) 0f else smooth(ramp(phase, CLEAR_START, CLEAR_END))
            titleBoardSeed.forEach { tile ->
                drawTile(tile, 0f, 0.16f * visibility * if (tile.row == TITLE_BOARD_SIZE - 1) 1f - clear else 1f)
            }
            if (phase != null) {
                titleBoardMoves.forEach { move ->
                    if (phase >= move.from) {
                        val progress = ramp(phase, move.from, move.to)
                        val drop = -4.8f * (1f - progress * progress)
                        val enter = ramp(progress, 0f, 0.23f)
                        move.tiles.forEach { tile ->
                            drawTile(tile, drop, 0.23f * visibility * enter * if (tile.row == TITLE_BOARD_SIZE - 1) 1f - clear else 1f)
                        }
                    }
                }
                if (clear > 0f && clear < 1f) {
                    drawRoundRect(
                        color = Color(0xFF9AF6EE).copy(alpha = 0.16f * 4f * clear * (1f - clear)),
                        topLeft = origin + Offset(gap, 7 * cell + gap),
                        size = Size(board - 2 * gap, cellSize.height),
                        cornerRadius = corners,
                    )
                }
            }
        }
    }
}
