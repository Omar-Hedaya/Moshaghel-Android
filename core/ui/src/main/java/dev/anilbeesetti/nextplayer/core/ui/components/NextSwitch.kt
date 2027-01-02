package dev.anilbeesetti.nextplayer.core.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons

private val OledUncheckedTrack = Color(0xFF2C2C2E)
private val OledUncheckedBorder = Color(0xFF6E7378)
private val OledUncheckedThumb = Color(0xFFB0B3B8)
private val OledDisabledUncheckedTrack = Color(0xFF1C1C1E)

@Composable
fun NextSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    checkedIcon: ImageVector = NextIcons.Check,
) {
    val thumbContent: (@Composable () -> Unit)? = if (checked) {
        {
            Icon(
                imageVector = checkedIcon,
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize),
            )
        }
    } else {
        null
    }

    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        thumbContent = thumbContent,
        colors = SwitchDefaults.colors(
            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
            checkedTrackColor = MaterialTheme.colorScheme.primary,
            checkedBorderColor = MaterialTheme.colorScheme.primary,
            checkedIconColor = MaterialTheme.colorScheme.primary,
            uncheckedThumbColor = OledUncheckedThumb,
            uncheckedTrackColor = OledUncheckedTrack,
            uncheckedBorderColor = OledUncheckedBorder,
            disabledUncheckedThumbColor = OledUncheckedThumb.copy(alpha = 0.45f),
            disabledUncheckedTrackColor = OledDisabledUncheckedTrack,
            disabledUncheckedBorderColor = OledUncheckedBorder.copy(alpha = 0.45f),
            disabledCheckedThumbColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.55f),
            disabledCheckedTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
            disabledCheckedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
        ),
    )
}
