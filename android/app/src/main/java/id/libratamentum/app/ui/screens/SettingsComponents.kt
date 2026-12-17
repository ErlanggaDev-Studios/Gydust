package id.libratamentum.app.ui.screens

// Komponen setelan Libratamentum: kartu, label, slider, switch, baris tautan, dan util.

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.libratamentum.app.data.LibratamentumStore
import id.libratamentum.app.export.ExportFolder
import id.libratamentum.app.export.BookExport
import id.libratamentum.app.export.ExportFonts
import id.libratamentum.app.ui.components.ConfirmDialog
import id.libratamentum.app.ui.components.DONE_MILLIS
import id.libratamentum.app.ui.components.DangerButton
import id.libratamentum.app.ui.components.EntranceFrom
import id.libratamentum.app.ui.components.ExportSheet
import id.libratamentum.app.ui.components.PrimaryButton
import id.libratamentum.app.ui.components.TypeToConfirmDialog
import id.libratamentum.app.ui.components.SecondaryButton
import id.libratamentum.app.ui.components.LibratamentumEaseSoft
import id.libratamentum.app.ui.components.LibratamentumEaseStandard
import id.libratamentum.app.ui.components.LibratamentumTextField
import id.libratamentum.app.ui.components.LibratamentumTopBar
import id.libratamentum.app.ui.components.entrance
import id.libratamentum.app.ui.components.rememberEntranceGate
import id.libratamentum.app.ui.components.rememberMotionEnabled
import id.libratamentum.app.ui.theme.LocalLibratamentumColors
import id.libratamentum.app.ui.theme.LibratamentumPalettes
import id.libratamentum.app.util.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale


@Composable
internal fun LinkRow(label: String, value: String, onClick: () -> Unit) {
    val colors = LocalLibratamentumColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.ink,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = MaterialTheme.typography.labelSmall,
            color = colors.accent,
        )
    }
}

/** Nama folder SAF yang bisa dibaca: "primary:Documents/LibratamentumBackup" menjadi "Documents/LibratamentumBackup". */
internal fun backupFolderLabel(uri: String): String {
    val path = Uri.parse(uri).lastPathSegment.orEmpty()
    return path.substringAfterLast(':').ifBlank { path.ifBlank { uri } }
}

/** Buka tautan di peramban. Kalau tidak ada peramban, abaikan saja. */
internal fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

@Composable
internal fun SettingsSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = LocalLibratamentumColors.current.muted,
        fontWeight = FontWeight.Bold,
        modifier = modifier.padding(top = 8.dp, start = 2.dp),
    )
}

@Composable
internal fun SettingCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .padding(16.dp),
        content = content,
    )
}

@Composable
internal fun SettingSlider(
    label: String,
    value: String,
    valueFloat: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.ink, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelSmall, color = colors.accent)
    }
    Slider(
        value = valueFloat.coerceIn(range),
        onValueChange = onChange,
        valueRange = range,
        colors = SliderDefaults.colors(
            thumbColor = colors.accent,
            activeTrackColor = colors.accent,
            inactiveTrackColor = colors.border.copy(alpha = 0.45f),
        ),
    )
}

@Composable
internal fun SettingSwitch(
    label: String,
    detail: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
            Text(detail, style = MaterialTheme.typography.labelSmall, color = colors.muted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.muted,
                uncheckedTrackColor = colors.border.copy(alpha = 0.4f),
            ),
        )
    }
}

@Composable
internal fun filterChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = LocalLibratamentumColors.current.accentSoft,
    selectedLabelColor = LocalLibratamentumColors.current.accent,
    labelColor = LocalLibratamentumColors.current.muted,
)
