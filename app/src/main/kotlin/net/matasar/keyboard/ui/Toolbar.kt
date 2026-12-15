package net.matasar.keyboard.ui

import android.os.SystemClock
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import net.matasar.keyboard.R
import net.matasar.keyboard.haptics.keyDownTick
import net.matasar.keyboard.nlp.WordCandidates
import net.matasar.keyboard.settings.ToolbarButtonId
import net.matasar.keyboard.settings.ToolbarLayout
import net.matasar.keyboard.settings.ToolbarSide
import net.matasar.keyboard.settings.foldSide
import net.matasar.keyboard.ui.theme.LocalKeyboardColors

/** What the toolbar buttons do; the service implements it. */
interface ToolbarActions {
    fun toggleManagerSheet()
    fun toggleMacroSheet()
    fun toggleSettingsSheet()
    fun toggleEmojiBalloon()
    fun toggleEmoticonBalloon()
    fun selectEmoticonCategory(id: String)
    fun openMacros()
    fun toggleDeveloperMode()
    fun toggleSuggestInApp()
    fun toggleToolbarAlwaysShown()
    fun toggleNumberRow()
    fun pasteClipboard()
    fun startVoiceInput()
    fun openSettings()
    fun hideKeyboard()
}

/**
 * The 44 dp strip above the keys: configurable buttons on the left and right from [layout], with
 * the chip or autofill suggestions in the middle. While a word is being typed its [candidates]
 * take the whole strip but the chevron that closes them, so the words get the width. Where the
 * strip is [collapsible] (the phone board) only the larger visible side folds behind a chevron
 * until [expanded] (left on a tie, never a side with one or fewer buttons), leaving the middle
 * their room.
 */
@Composable
fun Toolbar(
    chipText: String?,
    actions: ToolbarActions,
    modifier: Modifier = Modifier,
    layout: ToolbarLayout = ToolbarLayout.DEFAULT,
    sheetOpen: Boolean = false,
    macroSheetOpen: Boolean = false,
    settingsSheetOpen: Boolean = false,
    emojiBalloonOpen: Boolean = false,
    emoticonBalloonOpen: Boolean = false,
    center: (@Composable () -> Unit)? = null,
    candidates: WordCandidates? = null,
    onPickCandidate: (String) -> Unit = {},
    onCollapseCandidates: () -> Unit = {},
    haptics: Boolean = true,
    /** Whether the mic may show (a voice keyboard is enabled and the field allows dictation). */
    voice: Boolean = false,
    /** Whether the larger side may fold behind a chevron: on the phone board, never on the wide one. */
    collapsible: Boolean = false,
    /** Whether it is unfolded; an open sheet whose button sits on that side unfolds it too. */
    expanded: Boolean = true,
    onExpand: () -> Unit = {},
    /** Reports the emoji button's root bounds so the emoji balloon anchors right below it. */
    onEmojiAnchor: (Rect) -> Unit = {},
    /** Reports the text smiles button's root bounds so the emoticon balloon anchors right below it. */
    onEmoticonAnchor: (Rect) -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(Dimens.toolbarHeight)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (candidates != null) {
            ToolbarButton(R.drawable.ic_arrow_left, "Close suggestions", haptics = haptics) { onCollapseCandidates() }
            CandidateStrip(candidates, onPickCandidate, modifier = Modifier.weight(1f))
        } else {
            val visibleLeft = layout.left.filter { it != ToolbarButtonId.VOICE || voice }
            val visibleRight = layout.right.filter { it != ToolbarButtonId.VOICE || voice }
            val foldingSide = if (collapsible) foldSide(visibleLeft, visibleRight) else null
            val leftFolded = foldingSide == ToolbarSide.LEFT && !expanded &&
                !visibleLeft.hasOpenSheet(sheetOpen, macroSheetOpen, settingsSheetOpen, emojiBalloonOpen, emoticonBalloonOpen)
            val rightFolded = foldingSide == ToolbarSide.RIGHT && !expanded &&
                !visibleRight.hasOpenSheet(sheetOpen, macroSheetOpen, settingsSheetOpen, emojiBalloonOpen, emoticonBalloonOpen)

            if (leftFolded) {
                ToolbarButton(R.drawable.ic_arrow_right, "Show toolbar buttons", haptics = haptics) { onExpand() }
            } else if (visibleLeft.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    visibleLeft.forEach { id ->
                        ToolbarItem(id, actions, sheetOpen, macroSheetOpen, settingsSheetOpen, emojiBalloonOpen, emoticonBalloonOpen, haptics, onEmojiAnchor, onEmoticonAnchor)
                    }
                }
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                when {
                    center != null -> center()
                    chipText != null -> ModifierChip(chipText)
                }
            }
            if (rightFolded) {
                ToolbarButton(R.drawable.ic_arrow_left, "Show toolbar buttons", haptics = haptics) { onExpand() }
            } else if (visibleRight.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    visibleRight.forEach { id ->
                        ToolbarItem(id, actions, sheetOpen, macroSheetOpen, settingsSheetOpen, emojiBalloonOpen, emoticonBalloonOpen, haptics, onEmojiAnchor, onEmoticonAnchor)
                    }
                }
            }
        }
    }
}

internal fun List<ToolbarButtonId>.hasOpenSheet(
    sheetOpen: Boolean,
    macroSheetOpen: Boolean,
    settingsSheetOpen: Boolean,
    emojiBalloonOpen: Boolean = false,
    emoticonBalloonOpen: Boolean = false,
): Boolean = (settingsSheetOpen && ToolbarButtonId.SETTINGS in this) ||
    (sheetOpen && ToolbarButtonId.PASSWORDS in this) ||
    (macroSheetOpen && ToolbarButtonId.MACROS in this) ||
    (emojiBalloonOpen && ToolbarButtonId.EMOJI in this) ||
    (emoticonBalloonOpen && ToolbarButtonId.EMOTICONS in this)

/** Drawable resource for each toolbar button, shared by the live strip and the settings screen. */
fun toolbarButtonIcon(id: ToolbarButtonId): Int = when (id) {
    ToolbarButtonId.SETTINGS -> R.drawable.ic_settings
    ToolbarButtonId.PASSWORDS -> R.drawable.ic_key
    ToolbarButtonId.MACROS -> R.drawable.ic_macro
    ToolbarButtonId.VOICE -> R.drawable.ic_mic
    ToolbarButtonId.PASTE -> R.drawable.ic_clipboard
    ToolbarButtonId.HIDE -> R.drawable.ic_keyboard_hide
    ToolbarButtonId.EMOJI -> R.drawable.ic_emoji
    ToolbarButtonId.EMOTICONS -> R.drawable.ic_emoticon
}

@Composable
private fun ToolbarItem(
    id: ToolbarButtonId,
    actions: ToolbarActions,
    sheetOpen: Boolean,
    macroSheetOpen: Boolean,
    settingsSheetOpen: Boolean,
    emojiBalloonOpen: Boolean,
    emoticonBalloonOpen: Boolean,
    haptics: Boolean,
    onEmojiAnchor: (Rect) -> Unit,
    onEmoticonAnchor: (Rect) -> Unit,
) {
    when (id) {
        ToolbarButtonId.SETTINGS -> ToolbarButton(R.drawable.ic_settings, "Settings", active = settingsSheetOpen, haptics = haptics) {
            actions.toggleSettingsSheet()
        }
        ToolbarButtonId.PASSWORDS -> ToolbarButton(R.drawable.ic_key, "Password manager", active = sheetOpen, haptics = haptics) {
            actions.toggleManagerSheet()
        }
        ToolbarButtonId.MACROS -> ToolbarButton(R.drawable.ic_macro, "Macros", active = macroSheetOpen, haptics = haptics) {
            actions.toggleMacroSheet()
        }
        ToolbarButtonId.VOICE -> ToolbarButton(R.drawable.ic_mic, "Voice input", haptics = haptics) {
            actions.startVoiceInput()
        }
        ToolbarButtonId.PASTE -> ToolbarButton(R.drawable.ic_clipboard, "Paste", haptics = haptics) {
            actions.pasteClipboard()
        }
        ToolbarButtonId.HIDE -> ToolbarButton(R.drawable.ic_keyboard_hide, "Hide keyboard", haptics = haptics) {
            actions.hideKeyboard()
        }
        ToolbarButtonId.EMOJI -> ToolbarButton(
            R.drawable.ic_emoji,
            "Emoji",
            active = emojiBalloonOpen,
            haptics = haptics,
            modifier = Modifier.onGloballyPositioned { onEmojiAnchor(it.boundsInRoot()) },
        ) {
            actions.toggleEmojiBalloon()
        }
        ToolbarButtonId.EMOTICONS -> ToolbarButton(
            R.drawable.ic_emoticon,
            "Text smiles",
            active = emoticonBalloonOpen,
            haptics = haptics,
            modifier = Modifier.onGloballyPositioned { onEmoticonAnchor(it.boundsInRoot()) },
        ) {
            actions.toggleEmoticonBalloon()
        }
    }
}

/**
 * Non-interactive preview of [layout] in the keyboard's own colours and geometry, used by the
 * toolbar settings screen. When [voiceAvailable] is false, a placed voice button is shown dimmed.
 */
@Composable
fun ToolbarPreview(
    layout: ToolbarLayout,
    voiceAvailable: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalKeyboardColors.current
    // The live keyboard always runs under LayoutDirection.Ltr (KeyboardService); mirror that here
    // so "Left" and "Right" match physical edges under RTL system languages too.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(Dimens.toolbarHeight)
                .background(colors.toolbar)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (layout.left.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    layout.left.forEach { id ->
                        ToolbarPreviewIcon(id, dimmed = id == ToolbarButtonId.VOICE && !voiceAvailable)
                    }
                }
            }
            Box(modifier = Modifier.weight(1f))
            if (layout.right.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    layout.right.forEach { id ->
                        ToolbarPreviewIcon(id, dimmed = id == ToolbarButtonId.VOICE && !voiceAvailable)
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolbarPreviewIcon(id: ToolbarButtonId, dimmed: Boolean) {
    val colors = LocalKeyboardColors.current
    Box(
        modifier = Modifier.width(40.dp).height(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(toolbarButtonIcon(id)),
            contentDescription = null,
            tint = if (dimmed) colors.icon.copy(alpha = 0.35f) else colors.icon,
            modifier = Modifier.height(22.dp),
        )
    }
}

@Composable
fun ToolbarButton(
    icon: Int,
    description: String,
    active: Boolean = false,
    haptics: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalKeyboardColors.current
    val view = LocalView.current
    val currentHaptics by rememberUpdatedState(haptics)
    val currentOnClick by rememberUpdatedState(onClick)
    var pressed by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
        label = "toolbar_button_press",
    )

    val background = when {
        pressed -> colors.pressedKey
        active -> colors.chip
        else -> Color.Transparent
    }

    Box(
        modifier = modifier
            .width(40.dp)
            .height(32.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(16.dp))
            .background(background)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        val start = SystemClock.uptimeMillis()
                        pressed = true
                        if (currentHaptics) view.keyDownTick()
                        try {
                            val released = tryAwaitRelease()
                            if (released) {
                                currentOnClick()
                            }
                            val elapsed = SystemClock.uptimeMillis() - start
                            if (elapsed < 80L) {
                                delay(80L - elapsed)
                            }
                        } finally {
                            pressed = false
                        }
                    }
                )
            }
            .semantics {
                this.role = Role.Button
                this.contentDescription = description
                onClick {
                    currentOnClick()
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = if (active && !pressed) colors.onChip else colors.icon,
            modifier = Modifier.height(22.dp),
        )
    }
}
