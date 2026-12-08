package com.andrexifor.musicsook.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrexifor.musicsook.BuildConfig
import com.andrexifor.musicsook.core.designsystem.theme.isDark
import com.andrexifor.musicsook.core.designsystem.theme.supportsDynamicColor
import com.andrexifor.musicsook.core.designsystem.theme.swatch
import com.andrexifor.musicsook.core.model.AccentColor
import com.andrexifor.musicsook.core.model.ThemeMode
import com.andrexifor.musicsook.data.catalog.DownloadQuality

@Composable
fun SettingsScreen(onOpenSpotify: () -> Unit = {}, viewModel: SettingsViewModel = hiltViewModel()) {
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val scan by viewModel.scanState.collectAsStateWithLifecycle()
    val count by viewModel.songCount.collectAsStateWithLifecycle()
    val usedBytes by viewModel.downloadedBytes.collectAsStateWithLifecycle()
    val dark = prefs.isDark()
    val noTonal = ListItemDefaults.colors(containerColor = Color.Transparent)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(
            "Ajustes",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
        )

        SectionTitle("Apariencia")
        Text(
            "Tema",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            ThemeMode.entries.forEachIndexed { i, mode ->
                SegmentedButton(
                    selected = prefs.themeMode == mode,
                    onClick = { viewModel.setThemeMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                ) { Text(if (mode == ThemeMode.SYSTEM) "Sistema" else mode.label) }
            }
        }

        if (supportsDynamicColor) {
            ListItem(
                colors = noTonal,
                modifier = Modifier.clickable { viewModel.setDynamicColor(!prefs.dynamicColor) },
                supportingContent = { Text("Usa los colores de tu fondo de pantalla") },
                trailingContent = { Switch(checked = prefs.dynamicColor, onCheckedChange = viewModel::setDynamicColor) },
            ) { Text("Colores dinámicos") }
        }

        val accentEnabled = !(prefs.dynamicColor && supportsDynamicColor)
        Column(Modifier.alpha(if (accentEnabled) 1f else 0.4f)) {
            ListItem(
                colors = noTonal,
                supportingContent = {
                    Text(if (accentEnabled) prefs.accent.label else "Desactiva los colores dinámicos para elegir uno")
                },
            ) { Text("Color de acento") }
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AccentColor.entries.forEach { accent ->
                    AccentSwatch(
                        color = accent.swatch(dark),
                        label = accent.label,
                        selected = accentEnabled && prefs.accent == accent,
                        enabled = accentEnabled,
                        onClick = { viewModel.setAccent(accent) },
                    )
                }
            }
        }

        ListItem(
            colors = noTonal,
            modifier = Modifier.padding(top = 8.dp).clickable(enabled = dark) { viewModel.setPureBlack(!prefs.pureBlack) }
                .alpha(if (dark) 1f else 0.4f),
            supportingContent = {
                Text(if (dark) "Fondo totalmente negro; ahorra batería en pantallas OLED" else "Solo en tema oscuro")
            },
            trailingContent = { Switch(checked = prefs.pureBlack, onCheckedChange = viewModel::setPureBlack, enabled = dark) },
        ) { Text("Negro puro") }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        SectionTitle("Biblioteca")
        ListItem(
            colors = noTonal,
            modifier = Modifier.clickable(enabled = !scan.scanning) { viewModel.rescan() },
            supportingContent = { Text(if (scan.scanning) "Buscando…" else "$count canciones en tu biblioteca") },
            trailingContent = {
                if (scan.scanning) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                else Icon(Icons.Filled.Refresh, null)
            },
        ) { Text("Buscar canciones nuevas") }
        ListItem(
            colors = noTonal,
            modifier = Modifier.clickable { viewModel.setIncludeMessaging(!prefs.includeMessagingAudio) },
            supportingContent = { Text("Audios recibidos por WhatsApp o Telegram (de 30 s o más)") },
            trailingContent = {
                Switch(checked = prefs.includeMessagingAudio, onCheckedChange = viewModel::setIncludeMessaging)
            },
        ) { Text("Incluir audios de mensajería") }
        ListItem(
            colors = noTonal,
            supportingContent = { Text("Tonos, notificaciones, alarmas, grabaciones y audios de menos de 30 s no se muestran.") },
        ) { Text("Qué se excluye") }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        SectionTitle("Descargas")
        Text(
            "Calidad",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            DownloadQuality.entries.forEachIndexed { i, q ->
                SegmentedButton(
                    selected = prefs.downloadQuality == q,
                    onClick = { viewModel.setDownloadQuality(q) },
                    shape = SegmentedButtonDefaults.itemShape(i, DownloadQuality.entries.size),
                ) { Text(q.label) }
            }
        }
        Text(
            prefs.downloadQuality.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, top = 6.dp),
        )
        ListItem(
            colors = noTonal,
            modifier = Modifier.clickable { viewModel.setDownloadOnlyOnWifi(!prefs.downloadOnlyOnWifi) },
            supportingContent = { Text("Esperar a tener Wi-Fi para no gastar datos móviles") },
            trailingContent = { Switch(checked = prefs.downloadOnlyOnWifi, onCheckedChange = viewModel::setDownloadOnlyOnWifi) },
        ) { Text("Descargar solo con Wi-Fi") }
        ListItem(
            colors = noTonal,
            supportingContent = { Text("Usado: ${formatBytes(usedBytes)} de ${prefs.storageLimitGb} GB") },
        ) { Text("Límite de espacio") }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            val options = listOf(1, 2, 5, 10)
            options.forEachIndexed { i, gb ->
                SegmentedButton(
                    selected = prefs.storageLimitGb == gb,
                    onClick = { viewModel.setStorageLimitGb(gb) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                ) { Text("$gb GB") }
            }
        }

        HorizontalDivider(Modifier.padding(top = 16.dp, bottom = 8.dp))
        SectionTitle("Cuentas")
        ListItem(
            colors = noTonal,
            modifier = Modifier.clickable(onClick = onOpenSpotify),
            leadingContent = { Icon(Icons.Filled.Link, null) },
            supportingContent = { Text("Importa tus playlists (solo lectura)") },
        ) { Text("Spotify") }

        HorizontalDivider(Modifier.padding(top = 16.dp, bottom = 8.dp))
        SectionTitle("Acerca de")
        ListItem(colors = noTonal, supportingContent = { Text("Versión ${BuildConfig.VERSION_NAME}") }) { Text("MusicSook") }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun AccentSwatch(color: Color, label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .border(
                BorderStroke(if (selected) 3.dp else 0.dp, if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent),
                CircleShape,
            )
            .padding(4.dp)
            .background(color, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics {
                contentDescription = label
                role = Role.RadioButton
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(Icons.Filled.Check, null, tint = Color.White)
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1e9)
    bytes >= 1_000_000 -> "%.0f MB".format(bytes / 1e6)
    else -> "0 MB"
}
