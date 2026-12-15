package net.matasar.keyboard.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.launch
import net.matasar.keyboard.R
import net.matasar.keyboard.ime.listVoiceKeyboards
import net.matasar.keyboard.ui.ToolbarPreview
import net.matasar.keyboard.ui.toolbarButtonIcon

/**
 * Configures which buttons sit on the left and right sides of the keyboard's top toolbar, in
 * order, with a live preview pinned above the two sections.
 */
class ToolbarActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefs = Prefs(applicationContext)
        setContent {
            val settings by prefs.settings.collectAsState(initial = null)
            val current = settings ?: return@setContent
            KeyboardThemeFor(current.theme, current.accent) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    ToolbarScreen(current, prefs)
                }
            }
        }
    }

    companion object {
        fun intent(context: Context): Intent = Intent(context, ToolbarActivity::class.java)
    }
}

@Composable
private fun ToolbarScreen(settings: Settings, prefs: Prefs) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var voiceKeyboards by remember { mutableStateOf(listVoiceKeyboards(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { voiceKeyboards = listVoiceKeyboards(context) }
    val voiceAvailable = voiceKeyboards.isNotEmpty()
    val layout = settings.toolbar
    val save: (ToolbarLayout) -> Unit = { next -> scope.launch { prefs.setToolbar(next) } }
    val openKeyboardSettings = { runCatching { context.startActivity(Intent(ACTION_INPUT_METHOD_SETTINGS)) }; Unit }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.toolbar_title), style = MaterialTheme.typography.headlineSmall)
            ToolbarPreview(
                layout = layout,
                voiceAvailable = voiceAvailable,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)),
            )
            Hint(stringResource(R.string.toolbar_preview_hint, ToolbarLayout.MAX_PER_SIDE))
        }
        HorizontalDivider()
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ToolbarSideSection(
                side = ToolbarSide.LEFT,
                layout = layout,
                voiceAvailable = voiceAvailable,
                onChange = save,
            )
            ToolbarSideSection(
                side = ToolbarSide.RIGHT,
                layout = layout,
                voiceAvailable = voiceAvailable,
                onChange = save,
            )

            if (!voiceAvailable) {
                Section(stringResource(R.string.toolbar_button_voice))
                Hint(stringResource(R.string.settings_voice_keyboard_none))
                OutlinedButton(onClick = openKeyboardSettings) {
                    Text(stringResource(R.string.settings_voice_keyboard_open))
                }
            } else if (ToolbarButtonId.VOICE in layout && voiceKeyboards.size > 1) {
                Section(stringResource(R.string.toolbar_button_voice))
                VoiceKeyboardPicker(
                    keyboards = voiceKeyboards,
                    selected = settings.voiceKeyboard,
                    onPick = { scope.launch { prefs.setVoiceKeyboard(it) } },
                )
            }

            HorizontalDivider(modifier = Modifier.padding(top = 8.dp))
            OutlinedButton(
                onClick = { save(ToolbarLayout.DEFAULT) },
                enabled = layout != ToolbarLayout.DEFAULT,
            ) {
                Text(stringResource(R.string.toolbar_reset))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToolbarSideSection(
    side: ToolbarSide,
    layout: ToolbarLayout,
    voiceAvailable: Boolean,
    onChange: (ToolbarLayout) -> Unit,
) {
    val items = layout.side(side)
    val available = layout.available()
    val titleRes = if (side == ToolbarSide.LEFT) R.string.toolbar_side_left else R.string.toolbar_side_right
    Section(stringResource(titleRes, items.size, ToolbarLayout.MAX_PER_SIDE))

    if (items.isEmpty()) {
        Hint(stringResource(R.string.toolbar_side_empty))
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEachIndexed { index, id ->
                ToolbarButtonCard(
                    id = id,
                    side = side,
                    first = index == 0,
                    last = index == items.lastIndex,
                    canMoveOtherSide = layout.canMoveToOtherSide(id),
                    canRemove = layout.canRemove(id),
                    inactive = id == ToolbarButtonId.VOICE && !voiceAvailable,
                    onMove = { delta -> onChange(layout.move(side, index, delta)) },
                    onMoveOtherSide = { onChange(layout.moveToOtherSide(id)) },
                    onRemove = { onChange(layout.remove(id)) },
                )
            }
        }
    }

    when {
        items.size >= ToolbarLayout.MAX_PER_SIDE -> Hint(stringResource(R.string.toolbar_side_full, ToolbarLayout.MAX_PER_SIDE))
        available.isNotEmpty() -> {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                available.forEach { id ->
                    val enabled = !(id == ToolbarButtonId.VOICE && !voiceAvailable)
                    AssistChip(
                        onClick = { onChange(layout.add(side, id)) },
                        enabled = enabled,
                        leadingIcon = {
                            Icon(
                                painter = painterResource(toolbarButtonIcon(id)),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        label = { Text("+ " + id.label()) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolbarButtonCard(
    id: ToolbarButtonId,
    side: ToolbarSide,
    first: Boolean,
    last: Boolean,
    canMoveOtherSide: Boolean,
    canRemove: Boolean,
    inactive: Boolean,
    onMove: (Int) -> Unit,
    onMoveOtherSide: () -> Unit,
    onRemove: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(toolbarButtonIcon(id)),
                contentDescription = null,
                modifier = Modifier
                    .size(22.dp)
                    .alpha(if (inactive) 0.4f else 1f),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
                    .alpha(if (inactive) 0.55f else 1f),
            ) {
                Text(id.label(), style = MaterialTheme.typography.bodyLarge)
                when {
                    id == ToolbarButtonId.SETTINGS -> Text(
                        stringResource(R.string.toolbar_settings_required),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    inactive -> Text(
                        stringResource(R.string.toolbar_voice_unavailable_short),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = { onMove(-1) }, enabled = !first) {
                Icon(painterResource(R.drawable.ic_arrow_up), stringResource(R.string.macros_move_up), modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = { onMove(1) }, enabled = !last) {
                Icon(painterResource(R.drawable.ic_arrow_down), stringResource(R.string.macros_move_down), modifier = Modifier.size(20.dp))
            }
            val moveSideIcon = if (side == ToolbarSide.LEFT) R.drawable.ic_arrow_right else R.drawable.ic_arrow_left
            val moveSideDesc = if (side == ToolbarSide.LEFT) R.string.toolbar_move_right else R.string.toolbar_move_left
            IconButton(onClick = onMoveOtherSide, enabled = canMoveOtherSide) {
                Icon(painterResource(moveSideIcon), stringResource(moveSideDesc), modifier = Modifier.size(20.dp))
            }
            if (canRemove) {
                IconButton(onClick = onRemove) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.toolbar_remove), modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun ToolbarButtonId.label(): String = stringResource(
    when (this) {
        ToolbarButtonId.SETTINGS -> R.string.toolbar_button_settings
        ToolbarButtonId.PASSWORDS -> R.string.toolbar_button_passwords
        ToolbarButtonId.MACROS -> R.string.toolbar_button_macros
        ToolbarButtonId.VOICE -> R.string.toolbar_button_voice
        ToolbarButtonId.PASTE -> R.string.toolbar_button_paste
        ToolbarButtonId.HIDE -> R.string.toolbar_button_hide
        ToolbarButtonId.EMOJI -> R.string.toolbar_button_emoji
        ToolbarButtonId.EMOTICONS -> R.string.toolbar_button_emoticons
    },
)
