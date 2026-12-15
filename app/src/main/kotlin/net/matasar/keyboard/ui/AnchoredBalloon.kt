package net.matasar.keyboard.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import net.matasar.keyboard.ui.theme.LocalKeyboardColors
import kotlin.math.roundToInt

/** Horizontal placement of an anchored balloon and its upward pointer in pixels. */
internal data class BalloonPlacement(val leftPx: Float, val pointerXInBalloonPx: Float)

/**
 * Places a balloon of [balloonWidthPx] centered under [anchorCenterX] within [rootWidthPx],
 * keeping [marginPx] from the board edges ([leftInsetPx]..[rootWidthPx]-[rightInsetPx]) and
 * [pointerInsetPx] from the balloon's rounded corners.
 */
internal fun placeAnchoredBalloon(
    anchorCenterX: Float,
    balloonWidthPx: Float,
    rootWidthPx: Float,
    marginPx: Float,
    pointerInsetPx: Float,
    leftInsetPx: Float = 0f,
    rightInsetPx: Float = 0f,
): BalloonPlacement {
    val minLeft = leftInsetPx + marginPx
    val maxLeft = (rootWidthPx - rightInsetPx - balloonWidthPx - marginPx).coerceAtLeast(minLeft)
    val left = (anchorCenterX - balloonWidthPx / 2f).coerceIn(minLeft, maxLeft)
    val maxPointer = (balloonWidthPx - pointerInsetPx).coerceAtLeast(pointerInsetPx)
    val pointerX = (anchorCenterX - left).coerceIn(pointerInsetPx, maxPointer)
    return BalloonPlacement(leftPx = left, pointerXInBalloonPx = pointerX)
}

/**
 * Shared floating balloon shell anchored below a toolbar button: transparent click-to-dismiss
 * scrim, upward caret pointing at [anchorCenterX], [SideRoom] horizontal clamping, and tap
 * absorption without an extra TalkBack node.
 */
@Composable
internal fun AnchoredBalloon(
    anchorCenterX: Float?,
    sidePadding: SideRoom,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalKeyboardColors.current
    val density = LocalDensity.current
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )

        val margin = 8.dp
        val boardWidth = (maxWidth - sidePadding.left - sidePadding.right).coerceAtLeast(160.dp)
        val balloonWidth = minOf(304.dp, (boardWidth - margin * 2).coerceAtLeast(160.dp))
        val balloonMaxHeight = (maxHeight - 16.dp).coerceAtLeast(120.dp)
        val pointerWidth = 16.dp
        val pointerHeight = 8.dp
        val rootWidthPx = with(density) { maxWidth.toPx() }
        val leftInsetPx = with(density) { sidePadding.left.toPx() }
        val rightInsetPx = with(density) { sidePadding.right.toPx() }
        val balloonWidthPx = with(density) { balloonWidth.toPx() }
        val marginPx = with(density) { margin.toPx() }
        val pointerInsetPx = with(density) { 24.dp.toPx() }
        val placement = placeAnchoredBalloon(
            anchorCenterX = anchorCenterX ?: (leftInsetPx + (rootWidthPx - leftInsetPx - rightInsetPx) / 2f),
            balloonWidthPx = balloonWidthPx,
            rootWidthPx = rootWidthPx,
            marginPx = marginPx,
            pointerInsetPx = pointerInsetPx,
            leftInsetPx = leftInsetPx,
            rightInsetPx = rightInsetPx,
        )
        val shape = RoundedCornerShape(16.dp)

        Column(
            modifier = Modifier
                .offset { IntOffset(placement.leftPx.roundToInt(), 0) }
                .width(balloonWidth),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(pointerHeight),
            ) {
                val half = pointerWidth.toPx() / 2f
                val cx = placement.pointerXInBalloonPx
                val path = Path().apply {
                    moveTo(cx, 0f)
                    lineTo(cx - half, size.height)
                    lineTo(cx + half, size.height)
                    close()
                }
                drawPath(path, color = colors.popup)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = balloonMaxHeight)
                    .shadow(8.dp, shape)
                    .clip(shape)
                    .background(colors.popup)
                    // Consume taps inside the balloon without adding a TalkBack clickable node.
                    .pointerInput(Unit) { detectTapGestures {} },
                content = content,
            )
        }
    }
}
