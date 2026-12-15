package net.matasar.keyboard.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.matasar.keyboard.R
import net.matasar.keyboard.haptics.keyDownTick
import net.matasar.keyboard.layout.EmojiCategory
import net.matasar.keyboard.layout.Emojis
import net.matasar.keyboard.ui.theme.LocalKeyboardColors
import kotlin.math.roundToInt

/** System-supported emoji categories, filtered once per process against the device's font. */
private val systemEmojis: List<EmojiCategory> by lazy {
    val paint = Paint()
    Emojis.available(paint::hasGlyph)
}

/** Horizontal placement of the emoji balloon and its upward pointer in pixels. */
internal data class BalloonPlacement(val leftPx: Float, val pointerXInBalloonPx: Float)

/**
 * Places a balloon of [balloonWidthPx] centered under [anchorCenterX] within [rootWidthPx],
 * keeping [marginPx] from the screen edges and [pointerInsetPx] from the balloon's rounded corners.
 */
internal fun placeEmojiBalloon(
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
 * Floating, scrollable emoji balloon anchored below the toolbar's emoji button. Drawn inside the
 * IME's own touchable area (never a Compose Popup window) over a transparent dismiss scrim.
 */
@Composable
fun EmojiBalloon(
    anchorCenterX: Float?,
    haptics: Boolean,
    sidePadding: SideRoom = SideRoom(0.dp, 0.dp),
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalKeyboardColors.current
    val density = LocalDensity.current
    val view = LocalView.current
    val categories = systemEmojis
    var selectedTab by remember { mutableIntStateOf(0) }
    val gridState = rememberLazyGridState()
    LaunchedEffect(selectedTab) { gridState.scrollToItem(0) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Transparent scrim covering the keys so tapping outside the balloon closes it.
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
        val placement = placeEmojiBalloon(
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
            // Small upward caret pointing at the emoji button on the toolbar.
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
            ) {
                if (categories.isNotEmpty()) {
                    val activeIndex = selectedTab.coerceIn(0, categories.lastIndex)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        categories.forEachIndexed { index, category ->
                            val isSelected = index == activeIndex
                            val categoryLabel = emojiCategoryLabel(category.id)
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) colors.chip else colors.popup)
                                    .clickable {
                                        if (haptics) view.keyDownTick()
                                        selectedTab = index
                                    }
                                    .semantics {
                                        role = Role.Tab
                                        selected = isSelected
                                        contentDescription = categoryLabel
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(category.icon, fontSize = 18.sp)
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.subtle.copy(alpha = 0.2f)),
                    )
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(40.dp),
                        state = gridState,
                        contentPadding = PaddingValues(6.dp),
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    ) {
                        items(categories[activeIndex].emojis, key = { it }) { emoji ->
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (haptics) view.keyDownTick()
                                        onPick(emoji)
                                    }
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = emoji
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(emoji, fontSize = 22.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun emojiCategoryLabel(id: String): String = when (id) {
    "smileys" -> stringResource(R.string.emoji_category_smileys)
    "people" -> stringResource(R.string.emoji_category_people)
    "nature" -> stringResource(R.string.emoji_category_nature)
    "food" -> stringResource(R.string.emoji_category_food)
    "travel" -> stringResource(R.string.emoji_category_travel)
    "activities" -> stringResource(R.string.emoji_category_activities)
    "objects" -> stringResource(R.string.emoji_category_objects)
    "symbols" -> stringResource(R.string.emoji_category_symbols)
    "flags" -> stringResource(R.string.emoji_category_flags)
    else -> id
}
