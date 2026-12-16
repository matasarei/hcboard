package net.matasar.keyboard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.matasar.keyboard.haptics.keyDownTick
import net.matasar.keyboard.layout.Emoticons
import net.matasar.keyboard.ui.theme.LocalKeyboardColors

/**
 * Floating, scrollable plain-text smiles balloon anchored below the toolbar's text smiles button:
 * a single tab-free panel with short classic smiles first, followed by the most popular kaomoji.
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
    val scrollState = rememberScrollState()

    AnchoredBalloon(anchorCenterX = anchorCenterX, sidePadding = sidePadding, onDismiss = onDismiss) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(scrollState)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Emoticons.all.forEach { item ->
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
                        color = colors.onFunctionKey,
                        fontSize = 14.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}
