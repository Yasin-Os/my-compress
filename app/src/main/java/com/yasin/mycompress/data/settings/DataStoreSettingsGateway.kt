package com.yasin.mycompress.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.yasin.mycompress.ui.contract.ArchiveFormat
import com.yasin.mycompress.ui.contract.CompressSettings
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.OriginalsPolicy
import com.yasin.mycompress.ui.contract.QualityPreset
import com.yasin.mycompress.ui.contract.SettingsGateway
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "my_compress_settings"
)

class DataStoreSettingsGateway(
    private val context: Context
) : SettingsGateway {

    override val settings: Flow<CompressSettings> = context.settingsDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            CompressSettings(
                defaultPreset = prefs[KEY_PRESET]
                    ?.let { runCatching { QualityPreset.valueOf(it) }.getOrNull() }
                    ?: QualityPreset.BALANCED,
                customQuality = (prefs[KEY_CUSTOM_QUALITY] ?: 82).coerceIn(1, 100),
                defaultMaxResolution = prefs[KEY_MAX_RES]
                    ?.let { runCatching { MaxResolution.valueOf(it) }.getOrNull() }
                    ?: MaxResolution.ORIGINAL,
                turboModeEnabled = prefs[KEY_TURBO_MODE] ?: false,
                convertPngToWebp = prefs[KEY_PNG_TO_WEBP] ?: false,
                keepExif = prefs[KEY_KEEP_EXIF] ?: true,
                archiveLevel = (prefs[KEY_ARCHIVE_LEVEL] ?: 3).coerceIn(1, 19),
                archiveFormat = prefs[KEY_ARCHIVE_FORMAT]
                    ?.let { runCatching { ArchiveFormat.valueOf(it) }.getOrNull() }
                    ?: ArchiveFormat.ZSTD_SINGLE,
                originalsPolicy = prefs[KEY_ORIGINALS_POLICY]
                    ?.let { runCatching { OriginalsPolicy.valueOf(it) }.getOrNull() }
                    ?: OriginalsPolicy.MOVE_TO_TRASH_7_DAYS,
                notificationsEnabled = prefs[KEY_NOTIFICATIONS] ?: true
            )
        }

    override suspend fun updateSettings(settings: CompressSettings) {
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_PRESET] = settings.defaultPreset.name
            prefs[KEY_CUSTOM_QUALITY] = settings.customQuality.coerceIn(1, 100)
            prefs[KEY_MAX_RES] = settings.defaultMaxResolution.name
            prefs[KEY_TURBO_MODE] = settings.turboModeEnabled
            prefs[KEY_PNG_TO_WEBP] = settings.convertPngToWebp
            prefs[KEY_KEEP_EXIF] = settings.keepExif
            prefs[KEY_ARCHIVE_LEVEL] = settings.archiveLevel.coerceIn(1, 19)
            prefs[KEY_ARCHIVE_FORMAT] = settings.archiveFormat.name
            prefs[KEY_ORIGINALS_POLICY] = settings.originalsPolicy.name
            prefs[KEY_NOTIFICATIONS] = settings.notificationsEnabled
        }
    }

    private companion object {
        val KEY_PRESET = stringPreferencesKey("default_preset")
        val KEY_CUSTOM_QUALITY = intPreferencesKey("custom_quality")
        val KEY_MAX_RES = stringPreferencesKey("default_max_resolution")
        val KEY_TURBO_MODE = booleanPreferencesKey("turbo_mode_enabled")
        val KEY_PNG_TO_WEBP = booleanPreferencesKey("convert_png_to_webp")
        val KEY_KEEP_EXIF = booleanPreferencesKey("keep_exif")
        val KEY_ARCHIVE_LEVEL = intPreferencesKey("archive_level")
        val KEY_ARCHIVE_FORMAT = stringPreferencesKey("archive_format")
        val KEY_ORIGINALS_POLICY = stringPreferencesKey("originals_policy")
        val KEY_NOTIFICATIONS = booleanPreferencesKey("notifications_enabled")
    }
}
