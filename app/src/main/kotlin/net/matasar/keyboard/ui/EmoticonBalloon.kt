package net.matasar.keyboard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.matasar.keyboard.R
import net.matasar.keyboard.haptics.keyDownTick
import net.matasar.keyboard.layout.Emoticons
import net.matasar.keyboard.ui.theme.LocalKeyboardColors

/**
 * Floating, scrollable plain-text smiles balloon anchored below the toolbar's text smiles button:
 * Classic (`:-)`) and Japanese Kaomoji (`(◕‿◕)`) tabs with variable-width pill buttons.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmoticonBalloon(
    anchorCenterX: Float?,
    haptics: Boolean,
    sidePadding: SideRoom = SideRoom(0.dp, 0.dp),
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalKeyboardColors.current
    val view = LocalView.current
    val categories = Emoticons.categories
    var selectedTab by remember { mutableIntStateOf(0) }
    val scrollState = rememberScrollState()
    LaunchedEffect(selectedTab) { scrollState.scrollTo(0) }

    AnchoredBalloon(anchorCenterX = anchorCenterX, sidePadding = sidePadding, onDismiss = onDismiss) {
        if (categories.isNotEmpty()) {
            val activeIndex = selectedTab.coerceIn(0, categories.lastIndex)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                categories.forEachIndexed { index, category ->
                    val isSelected = index == activeIndex
                    val tabLabel = emoticonCategoryLabel(category.id)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) colors.chip else colors.popup)
                            .clickable {
                                if (haptics) view.keyDownTick()
                                selectedTab = index
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .semantics {
                                role = Role.Tab
                                selected = isSelected
                                contentDescription = tabLabel
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = category.tabText,
                            color = if (isSelected) colors.onChip else colors.onPopup,
                            fontSize = 14.sp,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.subtle.copy(alpha = 0.2f)),
            )
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(scrollState)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                categories[activeIndex].items.forEach { item ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.functionKey)
                            .clickable {
                                if (haptics) view.keyDownTick()
                                onPick(item)
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .semantics {
                                role = Role.Button
                                contentDescription = item
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = item,
                            color = colors.onPopup,
                            fontSize = 14.sp,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun emoticonCategoryLabel(id: String): String = when (id) {
    "classic" -> stringResource(R.string.emoticon_category_classic)
    "kaomoji" -> stringResource(R.string.emoticon_category_kaomoji)
    else -> id
}
