package xuganquan.app.fastman.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import xuganquan.app.fastman.BuildConfig
import xuganquan.app.fastman.data.backup.BackupKind
import xuganquan.app.fastman.data.prefs.AppLanguage
import xuganquan.app.fastman.data.prefs.AppSettings
import xuganquan.app.fastman.data.prefs.StreamFormat
import xuganquan.app.fastman.data.prefs.ThemeMode
import xuganquan.app.fastman.ui.AppViewModel
import xuganquan.app.fastman.ui.UpdateUiState
import xuganquan.app.fastman.ui.common.BackupActions
import xuganquan.app.fastman.ui.i18n.LocalStrings
import xuganquan.app.fastman.ui.i18n.UiStrings

@Composable
fun SettingsScreen(
    vm: AppViewModel,
    settings: AppSettings,
    updateState: UpdateUiState,
) {
    val strings = LocalStrings.current
    var qualityDialog by remember { mutableStateOf(false) }
    var formatDialog by remember { mutableStateOf(false) }
    var seekDialog by remember { mutableStateOf(false) }
    var themeDialog by remember { mutableStateOf(false) }
    var languageDialog by remember { mutableStateOf(false) }
    var urlDialog by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = vm::closeSettings) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = strings.back,
                    )
                }
                Text(
                    text = strings.settings,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        item {
            SettingsSection(strings.settingsAudioVideo) {
                SettingRow(
                    title = strings.maxQuality,
                    value = qualityLabel(settings.maxQuality, strings),
                    onClick = { qualityDialog = true },
                )
                SettingRow(
                    title = strings.defaultFormat,
                    value = formatLabel(settings.preferredFormat, strings),
                    onClick = { formatDialog = true },
                )
                SettingRow(
                    title = strings.seekStep,
                    value = strings.seconds.format(settings.seekStepSeconds),
                    onClick = { seekDialog = true },
                )
                SwitchRow(
                    title = strings.preview,
                    subtitle = strings.previewDesc,
                    checked = settings.previewEnabled,
                    onCheckedChange = { enabled ->
                        vm.updateSettings { it.copy(previewEnabled = enabled) }
                    },
                )
            }
        }

        item {
            SettingsSection(strings.appearance) {
                SettingRow(
                    title = strings.theme,
                    value = themeLabel(settings.themeMode, strings),
                    onClick = { themeDialog = true },
                )
                SwitchRow(
                    title = strings.dynamicColor,
                    subtitle = null,
                    checked = settings.dynamicColor,
                    onCheckedChange = { enabled ->
                        vm.updateSettings { it.copy(dynamicColor = enabled) }
                    },
                )
            }
        }

        item {
            SettingsSection(strings.language) {
                SettingRow(
                    title = strings.language,
                    value = languageLabel(settings.language, strings),
                    onClick = { languageDialog = true },
                )
            }
        }

        item {
            SettingsSection(strings.data) {
                BackupActions(
                    exportFileName = "fastman-settings.json",
                    onExport = { vm.exportBackup(BackupKind.SETTINGS, it) },
                    onImport = { vm.importBackup(BackupKind.SETTINGS, it) },
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
        }

        item {
            SettingsSection(strings.update) {
                InfoRow(title = strings.version, value = BuildConfig.VERSION_NAME)
                SwitchRow(
                    title = strings.autoCheckUpdate,
                    subtitle = null,
                    checked = settings.autoCheckUpdate,
                    onCheckedChange = { enabled ->
                        vm.updateSettings { it.copy(autoCheckUpdate = enabled) }
                    },
                )
                SettingRow(
                    title = strings.updateUrl,
                    value = settings.updateUrl,
                    onClick = { urlDialog = true },
                    maxValueLines = 1,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (updateState.checking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strings.checking,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        TextButton(onClick = { vm.checkForUpdate(manual = true) }) {
                            Text(strings.checkUpdate)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    val available = updateState.available
                    if (available != null && available.versionCode > BuildConfig.VERSION_CODE) {
                        TextButton(onClick = vm::downloadUpdate) {
                            Text(strings.downloadAndInstall)
                        }
                    }
                }
                if (updateState.available != null &&
                    updateState.available.versionCode > BuildConfig.VERSION_CODE
                ) {
                    Text(
                        text = strings.updateAvailable.format(updateState.available.versionName),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                if (updateState.downloading) {
                    Text(
                        text = strings.downloading,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
        }

        item {
            SettingsSection(strings.about) {
                Text(
                    text = strings.aboutDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
                Text(
                    text = strings.anonymousNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                Text(
                    text = "${strings.appName} ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }

    if (qualityDialog) {
        ChoiceDialog(
            title = strings.maxQuality,
            options = listOf(
                2160 to "2160p",
                1080 to "1080p",
                720 to "720p",
                480 to "480p",
                360 to "360p",
                0 to strings.qualityUnlimited,
            ),
            selected = settings.maxQuality,
            onSelect = { value -> vm.updateSettings { it.copy(maxQuality = value) } },
            onDismiss = { qualityDialog = false },
        )
    }

    if (formatDialog) {
        ChoiceDialog(
            title = strings.defaultFormat,
            options = listOf(
                StreamFormat.AUTO to strings.formatAuto,
                StreamFormat.HLS to strings.formatHls,
                StreamFormat.MP4 to strings.formatMp4,
            ),
            selected = settings.preferredFormat,
            onSelect = { value -> vm.updateSettings { it.copy(preferredFormat = value) } },
            onDismiss = { formatDialog = false },
        )
    }

    if (seekDialog) {
        ChoiceDialog(
            title = strings.seekStep,
            options = listOf(5, 10, 15, 30).map { it to strings.seconds.format(it) },
            selected = settings.seekStepSeconds,
            onSelect = { value -> vm.updateSettings { it.copy(seekStepSeconds = value) } },
            onDismiss = { seekDialog = false },
        )
    }

    if (themeDialog) {
        ChoiceDialog(
            title = strings.theme,
            options = listOf(
                ThemeMode.SYSTEM to strings.themeSystem,
                ThemeMode.LIGHT to strings.themeLight,
                ThemeMode.DARK to strings.themeDark,
            ),
            selected = settings.themeMode,
            onSelect = { value -> vm.updateSettings { it.copy(themeMode = value) } },
            onDismiss = { themeDialog = false },
        )
    }

    if (languageDialog) {
        ChoiceDialog(
            title = strings.language,
            options = listOf(
                AppLanguage.SYSTEM to strings.languageSystem,
                AppLanguage.CHINESE to strings.languageChinese,
                AppLanguage.ENGLISH to strings.languageEnglish,
            ),
            selected = settings.language,
            onSelect = { value -> vm.updateSettings { it.copy(language = value) } },
            onDismiss = { languageDialog = false },
        )
    }

    if (urlDialog) {
        var text by remember(settings.updateUrl) { mutableStateOf(settings.updateUrl) }
        AlertDialog(
            onDismissRequest = { urlDialog = false },
            title = { Text(strings.updateUrl) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = false,
                    maxLines = 3,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.updateSettings { it.copy(updateUrl = text.trim()) }
                        urlDialog = false
                    },
                ) { Text(strings.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { urlDialog = false }) { Text(strings.cancel) }
            },
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 4.dp), content = content)
        }
    }
}

@Composable
private fun SettingRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    maxValueLines: Int = 2,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = maxValueLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.dp, end = 4.dp),
        )
        Icon(
            Icons.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun InfoRow(title: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (value, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelect(value)
                                onDismiss()
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected == value, onClick = null)
                        Spacer(Modifier.width(6.dp))
                        Text(text = label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        },
    )
}

private fun qualityLabel(value: Int, strings: UiStrings): String =
    if (value <= 0) strings.qualityUnlimited else "${value}p"

private fun formatLabel(value: StreamFormat, strings: UiStrings): String = when (value) {
    StreamFormat.AUTO -> strings.formatAuto
    StreamFormat.HLS -> strings.formatHls
    StreamFormat.MP4 -> strings.formatMp4
}

private fun themeLabel(value: ThemeMode, strings: UiStrings): String = when (value) {
    ThemeMode.SYSTEM -> strings.themeSystem
    ThemeMode.LIGHT -> strings.themeLight
    ThemeMode.DARK -> strings.themeDark
}

private fun languageLabel(value: AppLanguage, strings: UiStrings): String = when (value) {
    AppLanguage.SYSTEM -> strings.languageSystem
    AppLanguage.CHINESE -> strings.languageChinese
    AppLanguage.ENGLISH -> strings.languageEnglish
}
