package xuganquan.app.fastman.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.io.IOException

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class AppLanguage(val code: String) {
    SYSTEM("system"),
    CHINESE("zh"),
    ENGLISH("en"),
    ;

    companion object {
        fun fromCode(code: String?): AppLanguage = entries.firstOrNull { it.code == code } ?: SYSTEM
    }
}

enum class StreamFormat { AUTO, HLS, MP4 }

data class AppSettings(
    val selectedSiteId: String = "youtube",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val previewEnabled: Boolean = true,
    val maxQuality: Int = 720,
    val preferredFormat: StreamFormat = StreamFormat.AUTO,
    val seekStepSeconds: Int = 10,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val autoCheckUpdate: Boolean = true,
    val updateUrl: String = DEFAULT_UPDATE_URL,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("selectedSiteId", selectedSiteId)
        put("themeMode", themeMode.name)
        put("dynamicColor", dynamicColor)
        put("previewEnabled", previewEnabled)
        put("maxQuality", maxQuality)
        put("preferredFormat", preferredFormat.name)
        put("seekStepSeconds", seekStepSeconds)
        put("language", language.code)
        put("autoCheckUpdate", autoCheckUpdate)
        put("updateUrl", updateUrl)
    }

    companion object {
        const val DEFAULT_UPDATE_URL =
            "https://raw.githubusercontent.com/xuganquan/fastman/main/update.json"

        fun fromJson(json: JSONObject, fallback: AppSettings = AppSettings()): AppSettings = AppSettings(
            selectedSiteId = json.optString("selectedSiteId", fallback.selectedSiteId),
            themeMode = runCatching {
                ThemeMode.valueOf(json.optString("themeMode", fallback.themeMode.name))
            }.getOrDefault(fallback.themeMode),
            dynamicColor = json.optBoolean("dynamicColor", fallback.dynamicColor),
            previewEnabled = json.optBoolean("previewEnabled", fallback.previewEnabled),
            maxQuality = json.optInt("maxQuality", fallback.maxQuality),
            preferredFormat = runCatching {
                StreamFormat.valueOf(json.optString("preferredFormat", fallback.preferredFormat.name))
            }.getOrDefault(fallback.preferredFormat),
            seekStepSeconds = json.optInt("seekStepSeconds", fallback.seekStepSeconds),
            language = AppLanguage.fromCode(json.optString("language", fallback.language.code)),
            autoCheckUpdate = json.optBoolean("autoCheckUpdate", fallback.autoCheckUpdate),
            updateUrl = json.optString("updateUrl", fallback.updateUrl)
                .ifBlank { fallback.updateUrl },
        )
    }
}

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "fastman_settings",
)

/** 使用 DataStore 保存全部应用设置，并提供 JSON 导入导出。 */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val selectedSite = stringPreferencesKey("selected_site")
        val theme = stringPreferencesKey("theme")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val preview = booleanPreferencesKey("preview")
        val maxQuality = intPreferencesKey("max_quality")
        val format = stringPreferencesKey("format")
        val seekStep = intPreferencesKey("seek_step")
        val language = stringPreferencesKey("language")
        val autoUpdate = booleanPreferencesKey("auto_update")
        val updateUrl = stringPreferencesKey("update_url")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { prefs ->
            val defaults = AppSettings()
            AppSettings(
                selectedSiteId = prefs[Keys.selectedSite] ?: defaults.selectedSiteId,
                themeMode = runCatching {
                    ThemeMode.valueOf(prefs[Keys.theme] ?: defaults.themeMode.name)
                }.getOrDefault(defaults.themeMode),
                dynamicColor = prefs[Keys.dynamicColor] ?: defaults.dynamicColor,
                previewEnabled = prefs[Keys.preview] ?: defaults.previewEnabled,
                maxQuality = prefs[Keys.maxQuality] ?: defaults.maxQuality,
                preferredFormat = runCatching {
                    StreamFormat.valueOf(prefs[Keys.format] ?: defaults.preferredFormat.name)
                }.getOrDefault(defaults.preferredFormat),
                seekStepSeconds = prefs[Keys.seekStep] ?: defaults.seekStepSeconds,
                language = AppLanguage.fromCode(prefs[Keys.language]),
                autoCheckUpdate = prefs[Keys.autoUpdate] ?: defaults.autoCheckUpdate,
                updateUrl = prefs[Keys.updateUrl] ?: defaults.updateUrl,
            )
        }

    suspend fun current(): AppSettings = settings.first()

    suspend fun save(settings: AppSettings) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.selectedSite] = settings.selectedSiteId
            prefs[Keys.theme] = settings.themeMode.name
            prefs[Keys.dynamicColor] = settings.dynamicColor
            prefs[Keys.preview] = settings.previewEnabled
            prefs[Keys.maxQuality] = settings.maxQuality
            prefs[Keys.format] = settings.preferredFormat.name
            prefs[Keys.seekStep] = settings.seekStepSeconds
            prefs[Keys.language] = settings.language.code
            prefs[Keys.autoUpdate] = settings.autoCheckUpdate
            prefs[Keys.updateUrl] = settings.updateUrl
        }
    }

    suspend fun exportJson(): String = JSONObject().apply {
        put("format", "fastman.settings")
        put("version", 1)
        put("exportedAt", System.currentTimeMillis())
        put("settings", current().toJson())
    }.toString(2)

    suspend fun importJson(text: String): Result<AppSettings> = runCatching {
        val root = JSONObject(text)
        val json = root.optJSONObject("settings") ?: root
        val merged = AppSettings.fromJson(json, current())
        save(merged)
        merged
    }
}
