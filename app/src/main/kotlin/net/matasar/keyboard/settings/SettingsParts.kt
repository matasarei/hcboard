package net.matasar.keyboard.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.matasar.keyboard.R
import net.matasar.keyboard.layout.BulgarianLayout
import net.matasar.keyboard.layout.GlobeSide
import net.matasar.keyboard.layout.PortugueseSpelling

// Pieces the settings screens share: the Settings screen and the Languages screen.

@Composable
internal fun PortugueseSpelling.label(): String = stringResource(
    when (this) {
        PortugueseSpelling.PORTUGAL -> R.string.settings_pt_spelling_portugal
        PortugueseSpelling.BRAZIL -> R.string.settings_pt_spelling_brazil
    },
)

@Composable
internal fun GlobeKey.label(): String = stringResource(
    when (this) {
        GlobeKey.BOTH -> R.string.languages_globe_key_both
        GlobeKey.PHONE_ONLY -> R.string.languages_globe_key_phone_only
        GlobeKey.OFF -> R.string.languages_globe_key_off
    },
)

@Composable
internal fun GlobeSide.label(): String = stringResource(
    when (this) {
        GlobeSide.LEFT -> R.string.languages_globe_side_left
        GlobeSide.RIGHT -> R.string.languages_globe_side_right
    },
)

@Composable
internal fun GlobeTap.label(): String = stringResource(
    when (this) {
        GlobeTap.LAST_USED -> R.string.languages_globe_tap_last_used
        GlobeTap.NEXT -> R.string.languages_globe_tap_next
    },
)

@Composable
internal fun BulgarianLayout.label(): String = stringResource(
    when (this) {
        BulgarianLayout.PHONETIC -> R.string.settings_bg_layout_phonetic
        BulgarianLayout.STANDARD -> R.string.settings_bg_layout_standard
    },
)

@Composable
internal fun Section(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 16.dp),
    )
}

@Composable
internal fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
