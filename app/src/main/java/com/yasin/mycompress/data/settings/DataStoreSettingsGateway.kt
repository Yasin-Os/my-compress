package com.yasin.mycompress.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.yasin.mycompress.ui.contract.AccentPalette
import com.yasin.mycompress.ui.contract.AppThemeMode
import com.yasin.mycompress.ui.contract.ArchiveFormat
import com.yasin.mycompress.ui.contract.CompressSettings
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.OriginalsPolicy
import com.yasin.mycompress.ui.contract.QualityPreset
import com.yasin.mycompress.ui.contract.SettingsGateway
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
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
            val rawVideoBitrate = prefs[KEY_CUSTOM_VIDEO_BITRATE] ?: -1
            val customBaseUri = prefs[KEY_OUTPUT_BASE_URI]?.takeIf { it.isNotBlank() }
            val storedLabel = prefs[KEY_OUTPUT_BASE_LABEL]?.takeIf { it.isNotBlank() }
            val normalizedLabel = when {
                customBaseUri == null -> CompressSettings.DEFAULT_COMPRESSED_FOLDER_LABEL
                storedLabel == null -> CompressSettings.DEFAULT_COMPRESSED_FOLDER_LABEL
                storedLabel.endsWith("/MyCompress", ignoreCase = true) ->
                    storedLabel.dropLast("/MyCompress".length) + "/Compressed"
                else -> storedLabel
            }

            CompressSettings(
                themeMode = prefs[KEY_THEME_MODE]
                    ?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                    ?: AppThemeMode.SYSTEM,
                accentPalette = prefs[KEY_ACCENT_PALETTE]
                    ?.let { runCatching { AccentPalette.valueOf(it) }.getOrNull() }
                    ?: AccentPalette.EMERALD,
                defaultPreset = prefs[KEY_PRESET]
                    ?.let { runCatching { QualityPreset.valueOf(it) }.getOrNull() }
                    ?: QualityPreset.BALANCED,
                customQuality = (prefs[KEY_CUSTOM_QUALITY] ?: 82).coerceIn(10, 100),
                defaultMaxResolution = prefs[KEY_MAX_RES]
                    ?.let { runCatching { MaxResolution.valueOf(it) }.getOrNull() }
                    ?: MaxResolution.ORIGINAL,
                turboModeEnabled = prefs[KEY_TURBO_MODE] ?: false,
                convertPngToWebp = prefs[KEY_PNG_TO_WEBP] ?: false,
                keepExif = prefs[KEY_KEEP_EXIF] ?: true,
                customVideoBitrateKbps = if (rawVideoBitrate > 0) rawVideoBitrate else null,
                archiveLevel = (prefs[KEY_ARCHIVE_LEVEL] ?: 3).coerceIn(1, 19),
                archiveFormat = prefs[KEY_ARCHIVE_FORMAT]
                    ?.let { runCatching { ArchiveFormat.valueOf(it) }.getOrNull() }
                    ?: ArchiveFormat.ZSTD_SINGLE,
                originalsPolicy = prefs[KEY_ORIGINALS_POLICY]
                    ?.let { runCatching { OriginalsPolicy.valueOf(it) }.getOrNull() }
                    ?: OriginalsPolicy.MOVE_TO_TRASH_7_DAYS,
                notificationsEnabled = prefs[KEY_NOTIFICATIONS] ?: true,
                skipDuplicatesByDefault = prefs[KEY_SKIP_DUPLICATES] ?: true,
                outputBaseTreeUri = customBaseUri,
                outputBaseLabel = normalizedLabel,
                calibratedMozJpegSavingRatioQ82 = (prefs[KEY_CAL_MOZJPEG_RATIO] ?: 0.62f)
                    .coerceIn(0.25f, 0.85f),
                calibratedTurboSavingRatioQ82 = (prefs[KEY_CAL_TURBO_RATIO] ?: 0.50f)
                    .coerceIn(0.20f, 0.80f),
                autoChargingOnly = prefs[KEY_AUTO_CHARGING_ONLY] ?: false,
                autoIdleOnly = prefs[KEY_AUTO_IDLE_ONLY] ?: false,
                checkUpdatesEnabled = prefs[KEY_CHECK_UPDATES_ENABLED] ?: true,
                lastUpdateCheckEpochMillis = prefs[KEY_LAST_UPDATE_CHECK_MILLIS] ?: 0L,
                dismissedUpdateVersionCode = prefs[KEY_DISMISSED_UPDATE_VERSION_CODE] ?: 0
            )
        }

    override suspend fun updateSettings(settings: CompressSettings) {
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = settings.themeMode.name
            prefs[KEY_ACCENT_PALETTE] = settings.accentPalette.name
            prefs[KEY_PRESET] = settings.defaultPreset.name
            prefs[KEY_CUSTOM_QUALITY] = settings.customQuality.coerceIn(10, 100)
            prefs[KEY_MAX_RES] = settings.defaultMaxResolution.name
            prefs[KEY_TURBO_MODE] = settings.turboModeEnabled
            prefs[KEY_PNG_TO_WEBP] = settings.convertPngToWebp
            prefs[KEY_KEEP_EXIF] = settings.keepExif
            prefs[KEY_CUSTOM_VIDEO_BITRATE] = settings.customVideoBitrateKbps ?: -1
            prefs[KEY_ARCHIVE_LEVEL] = settings.archiveLevel.coerceIn(1, 19)
            prefs[KEY_ARCHIVE_FORMAT] = settings.archiveFormat.name
            prefs[KEY_ORIGINALS_POLICY] = settings.originalsPolicy.name
            prefs[KEY_NOTIFICATIONS] = settings.notificationsEnabled
            prefs[KEY_SKIP_DUPLICATES] = settings.skipDuplicatesByDefault
            prefs[KEY_OUTPUT_BASE_URI] = settings.outputBaseTreeUri ?: ""
            prefs[KEY_OUTPUT_BASE_LABEL] = settings.outputBaseLabel
            prefs[KEY_CAL_MOZJPEG_RATIO] = settings.calibratedMozJpegSavingRatioQ82
            prefs[KEY_CAL_TURBO_RATIO] = settings.calibratedTurboSavingRatioQ82
            prefs[KEY_AUTO_CHARGING_ONLY] = settings.autoChargingOnly
            prefs[KEY_AUTO_IDLE_ONLY] = settings.autoIdleOnly
            prefs[KEY_CHECK_UPDATES_ENABLED] = settings.checkUpdatesEnabled
            prefs[KEY_LAST_UPDATE_CHECK_MILLIS] = settings.lastUpdateCheckEpochMillis
            prefs[KEY_DISMISSED_UPDATE_VERSION_CODE] = settings.dismissedUpdateVersionCode
        }
    }

    override suspend fun exportBackupJson(): String {
        val s = settings.first()
        return JSONObject().apply {
            put("schemaVersion", 4)
            put("themeMode", s.themeMode.name)
            put("accentPalette", s.accentPalette.name)
            put("defaultPreset", s.defaultPreset.name)
            put("customQuality", s.customQuality)
            put("defaultMaxResolution", s.defaultMaxResolution.name)
            put("turboModeEnabled", s.turboModeEnabled)
            put("convertPngToWebp", s.convertPngToWebp)
            put("keepExif", s.keepExif)
            put("customVideoBitrateKbps", s.customVideoBitrateKbps ?: JSONObject.NULL)
            put("archiveLevel", s.archiveLevel)
            put("archiveFormat", s.archiveFormat.name)
            put("originalsPolicy", s.originalsPolicy.name)
            put("notificationsEnabled", s.notificationsEnabled)
            put("skipDuplicatesByDefault", s.skipDuplicatesByDefault)
            put("outputBaseLabel", s.outputBaseLabel)
            put("calibratedMozJpegSavingRatioQ82", s.calibratedMozJpegSavingRatioQ82.toDouble())
            put("calibratedTurboSavingRatioQ82", s.calibratedTurboSavingRatioQ82.toDouble())
            put("autoChargingOnly", s.autoChargingOnly)
            put("autoIdleOnly", s.autoIdleOnly)
            put("checkUpdatesEnabled", s.checkUpdatesEnabled)
        }.toString(2)
    }

    override suspend fun importBackupJson(jsonText: String): Boolean {
        return runCatching {
            val obj = JSONObject(jsonText)
            val current = settings.first()
            val bitrateVal = if (obj.isNull("customVideoBitrateKbps")) {
                null
            } else {
                obj.optInt("customVideoBitrateKbps", -1).takeIf { it > 0 }
            }
            val restored = current.copy(
                themeMode = runCatching {
                    AppThemeMode.valueOf(obj.optString("themeMode", current.themeMode.name))
                }.getOrDefault(current.themeMode),
                accentPalette = runCatching {
                    AccentPalette.valueOf(obj.optString("accentPalette", current.accentPalette.name))
                }.getOrDefault(current.accentPalette),
                defaultPreset = runCatching {
                    QualityPreset.valueOf(obj.optString("defaultPreset", current.defaultPreset.name))
                }.getOrDefault(current.defaultPreset),
                customQuality = obj.optInt("customQuality", current.customQuality).coerceIn(10, 100),
                defaultMaxResolution = runCatching {
                    MaxResolution.valueOf(obj.optString("defaultMaxResolution", current.defaultMaxResolution.name))
                }.getOrDefault(current.defaultMaxResolution),
                turboModeEnabled = obj.optBoolean("turboModeEnabled", current.turboModeEnabled),
                convertPngToWebp = obj.optBoolean("convertPngToWebp", current.convertPngToWebp),
                keepExif = obj.optBoolean("keepExif", current.keepExif),
                customVideoBitrateKbps = bitrateVal,
                archiveLevel = obj.optInt("archiveLevel", current.archiveLevel).coerceIn(1, 19),
                archiveFormat = runCatching {
                    ArchiveFormat.valueOf(obj.optString("archiveFormat", current.archiveFormat.name))
                }.getOrDefault(current.archiveFormat),
                originalsPolicy = runCatching {
                    OriginalsPolicy.valueOf(obj.optString("originalsPolicy", current.originalsPolicy.name))
                }.getOrDefault(current.originalsPolicy),
                notificationsEnabled = obj.optBoolean("notificationsEnabled", current.notificationsEnabled),
                skipDuplicatesByDefault = obj.optBoolean("skipDuplicatesByDefault", current.skipDuplicatesByDefault),
                autoChargingOnly = obj.optBoolean("autoChargingOnly", current.autoChargingOnly),
                autoIdleOnly = obj.optBoolean("autoIdleOnly", current.autoIdleOnly),
                checkUpdatesEnabled = obj.optBoolean("checkUpdatesEnabled", current.checkUpdatesEnabled)
            )
            updateSettings(restored)
            true
        }.getOrDefault(false)
    }

    private companion object {
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_ACCENT_PALETTE = stringPreferencesKey("accent_palette")
        val KEY_PRESET = stringPreferencesKey("default_preset")
        val KEY_CUSTOM_QUALITY = intPreferencesKey("custom_quality")
        val KEY_MAX_RES = stringPreferencesKey("default_max_resolution")
        val KEY_TURBO_MODE = booleanPreferencesKey("turbo_mode_enabled")
        val KEY_PNG_TO_WEBP = booleanPreferencesKey("convert_png_to_webp")
        val KEY_KEEP_EXIF = booleanPreferencesKey("keep_exif")
        val KEY_CUSTOM_VIDEO_BITRATE = intPreferencesKey("custom_video_bitrate_kbps")
        val KEY_ARCHIVE_LEVEL = intPreferencesKey("archive_level")
        val KEY_ARCHIVE_FORMAT = stringPreferencesKey("archive_format")
        val KEY_ORIGINALS_POLICY = stringPreferencesKey("originals_policy")
        val KEY_NOTIFICATIONS = booleanPreferencesKey("notifications_enabled")
        val KEY_SKIP_DUPLICATES = booleanPreferencesKey("skip_duplicates")
        val KEY_OUTPUT_BASE_URI = stringPreferencesKey("output_base_tree_uri")
        val KEY_OUTPUT_BASE_LABEL = stringPreferencesKey("output_base_label")
        val KEY_CAL_MOZJPEG_RATIO = floatPreferencesKey("cal_mozjpeg_ratio_q82")
        val KEY_CAL_TURBO_RATIO = floatPreferencesKey("cal_turbo_ratio_q82")
        val KEY_AUTO_CHARGING_ONLY = booleanPreferencesKey("auto_charging_only")
        val KEY_AUTO_IDLE_ONLY = booleanPreferencesKey("auto_idle_only")
        val KEY_CHECK_UPDATES_ENABLED = booleanPreferencesKey("check_updates_enabled")
        val KEY_LAST_UPDATE_CHECK_MILLIS = longPreferencesKey("last_update_check_millis")
        val KEY_DISMISSED_UPDATE_VERSION_CODE = intPreferencesKey("dismissed_update_version_code")
    }
}
