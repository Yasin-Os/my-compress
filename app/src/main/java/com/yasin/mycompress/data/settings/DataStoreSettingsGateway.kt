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
import com.yasin.mycompress.ui.contract.CustomVideoBitrate
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.OriginalsPolicy
import com.yasin.mycompress.ui.contract.QualityPreset
import com.yasin.mycompress.ui.contract.SettingsGateway
import com.yasin.mycompress.ui.contract.VideoQualityPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.io.IOException
import java.util.Locale

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "my_compress_settings"
)

class DataStoreSettingsGateway(
    private val context: Context
) : SettingsGateway {

    private val fastThemePrefs by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        context.applicationContext.getSharedPreferences(FAST_THEME_PREFS_NAME, Context.MODE_PRIVATE)
    }

    @Volatile
    private var cachedWarmThemeSeed: CompressSettings? = null

    /**
     * Pre-warms the tiny 5-field theme snapshot on a background thread during Application.onCreate
     * so Frame 1 renders the user's custom colors immediately with zero main-thread disk wait.
     */
    fun prewarmThemeSnapshot(): CompressSettings {
        cachedWarmThemeSeed?.let { return it }
        return runCatching {
            val prefs = fastThemePrefs
            val mode = prefs.getString("theme_mode", null)
                ?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                ?: AppThemeMode.SYSTEM
            val palette = prefs.getString("accent_palette", null)
                ?.let { runCatching { AccentPalette.valueOf(it) }.getOrNull() }
                ?: AccentPalette.EMERALD
            val primaryArgb = forceOpaqueArgb(
                prefs.getInt("custom_primary_argb", CompressSettings.DEFAULT_CUSTOM_PRIMARY_ARGB)
            )
            val useSurfaceTint = prefs.getBoolean("use_custom_surface_tint", false)
            val surfaceTintArgb = forceOpaqueArgb(
                prefs.getInt("custom_surface_tint_argb", CompressSettings.DEFAULT_CUSTOM_SURFACE_TINT_ARGB)
            )
            CompressSettings(
                themeMode = mode,
                accentPalette = palette,
                customPrimaryArgb = primaryArgb,
                useCustomSurfaceTint = useSurfaceTint,
                customSurfaceTintArgb = surfaceTintArgb
            ).also { cachedWarmThemeSeed = it }
        }.getOrDefault(CompressSettings())
    }

    fun peekWarmThemeSnapshotOrDefault(): CompressSettings =
        cachedWarmThemeSeed ?: CompressSettings()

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

            val palette = prefs[KEY_ACCENT_PALETTE]
                ?.let { runCatching { AccentPalette.valueOf(it) }.getOrNull() }
                ?: AccentPalette.EMERALD
            val defaultPrimaryForPalette = if (palette != AccentPalette.CUSTOM && palette != AccentPalette.DYNAMIC) {
                palette.swatchHex.toInt()
            } else {
                CompressSettings.DEFAULT_CUSTOM_PRIMARY_ARGB
            }

            val storedVideoPreset = prefs[KEY_VIDEO_PRESET]
                ?.let { runCatching { VideoQualityPreset.valueOf(it) }.getOrNull() }
            // Seamless v0.5 -> v0.6 migration: a legacy custom bitrate becomes the CUSTOM video preset.
            val migratedVideoPreset = storedVideoPreset
                ?: if (rawVideoBitrate > 0) VideoQualityPreset.CUSTOM else VideoQualityPreset.BALANCED
            val storedVideoCustomKbps = prefs[KEY_VIDEO_CUSTOM_BITRATE]
                ?: if (rawVideoBitrate > 0) rawVideoBitrate else 4_000
            val rawTargetKb = prefs[KEY_TARGET_PHOTO_SIZE_KB] ?: -1

            CompressSettings(
                themeMode = prefs[KEY_THEME_MODE]
                    ?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                    ?: AppThemeMode.SYSTEM,
                accentPalette = palette,
                customPrimaryArgb = forceOpaqueArgb(
                    prefs[KEY_CUSTOM_PRIMARY_ARGB] ?: defaultPrimaryForPalette
                ),
                useCustomSurfaceTint = prefs[KEY_USE_CUSTOM_SURFACE_TINT] ?: false,
                customSurfaceTintArgb = forceOpaqueArgb(
                    prefs[KEY_CUSTOM_SURFACE_TINT_ARGB] ?: CompressSettings.DEFAULT_CUSTOM_SURFACE_TINT_ARGB
                ),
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
                // Legacy custom bitrate only surfaces while CUSTOM is the active
                // preset; otherwise it would silently override named presets.
                customVideoBitrateKbps = if (migratedVideoPreset == VideoQualityPreset.CUSTOM &&
                    rawVideoBitrate > 0
                ) {
                    CustomVideoBitrate.clamp(rawVideoBitrate)
                } else {
                    null
                },
                targetPhotoSizeKb = rawTargetKb.takeIf { it > 0 },
                videoPreset = migratedVideoPreset,
                videoCustomBitrateKbps = CustomVideoBitrate.clamp(storedVideoCustomKbps),
                videoMaxResolution = prefs[KEY_VIDEO_MAX_RES]
                    ?.let { runCatching { MaxResolution.valueOf(it) }.getOrNull() }
                    ?: (prefs[KEY_MAX_RES]
                        ?.let { runCatching { MaxResolution.valueOf(it) }.getOrNull() }
                        ?: MaxResolution.ORIGINAL),
                preferHevcHardware = prefs[KEY_PREFER_HEVC] ?: true,
                removeVideoAudio = prefs[KEY_REMOVE_VIDEO_AUDIO] ?: false,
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
                dismissedUpdateVersionCode = prefs[KEY_DISMISSED_UPDATE_VERSION_CODE] ?: 0,
                backgroundTheme = prefs[KEY_BACKGROUND_THEME] ?: "LANDING"
            ).also { mapped ->
                cachedWarmThemeSeed = mapped
            }
        }
        .distinctUntilChanged()

    override suspend fun updateSettings(settings: CompressSettings) {
        val opaquePrimary = forceOpaqueArgb(settings.customPrimaryArgb)
        val opaqueSurface = forceOpaqueArgb(settings.customSurfaceTintArgb)
        val normalized = settings.copy(
            customPrimaryArgb = opaquePrimary,
            customSurfaceTintArgb = opaqueSurface
        )
        cachedWarmThemeSeed = normalized
        runCatching {
            fastThemePrefs.edit()
                .putString("theme_mode", normalized.themeMode.name)
                .putString("accent_palette", normalized.accentPalette.name)
                .putInt("custom_primary_argb", opaquePrimary)
                .putBoolean("use_custom_surface_tint", normalized.useCustomSurfaceTint)
                .putInt("custom_surface_tint_argb", opaqueSurface)
                .apply()
        }

        context.settingsDataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = normalized.themeMode.name
            prefs[KEY_ACCENT_PALETTE] = normalized.accentPalette.name
            prefs[KEY_CUSTOM_PRIMARY_ARGB] = opaquePrimary
            prefs[KEY_USE_CUSTOM_SURFACE_TINT] = normalized.useCustomSurfaceTint
            prefs[KEY_CUSTOM_SURFACE_TINT_ARGB] = opaqueSurface
            prefs[KEY_PRESET] = normalized.defaultPreset.name
            prefs[KEY_CUSTOM_QUALITY] = normalized.customQuality.coerceIn(10, 100)
            prefs[KEY_MAX_RES] = normalized.defaultMaxResolution.name
            prefs[KEY_TURBO_MODE] = normalized.turboModeEnabled
            prefs[KEY_PNG_TO_WEBP] = normalized.convertPngToWebp
            prefs[KEY_KEEP_EXIF] = normalized.keepExif
            prefs[KEY_CUSTOM_VIDEO_BITRATE] = normalized.customVideoBitrateKbps?.let(CustomVideoBitrate::clamp) ?: -1
            prefs[KEY_TARGET_PHOTO_SIZE_KB] = normalized.targetPhotoSizeKb?.takeIf { it > 0 } ?: -1
            prefs[KEY_VIDEO_PRESET] = normalized.videoPreset.name
            prefs[KEY_VIDEO_CUSTOM_BITRATE] = CustomVideoBitrate.clamp(normalized.videoCustomBitrateKbps)
            prefs[KEY_VIDEO_MAX_RES] = normalized.videoMaxResolution.name
            prefs[KEY_PREFER_HEVC] = normalized.preferHevcHardware
            prefs[KEY_REMOVE_VIDEO_AUDIO] = normalized.removeVideoAudio
            prefs[KEY_ARCHIVE_LEVEL] = normalized.archiveLevel.coerceIn(1, 19)
            prefs[KEY_ARCHIVE_FORMAT] = normalized.archiveFormat.name
            prefs[KEY_ORIGINALS_POLICY] = normalized.originalsPolicy.name
            prefs[KEY_NOTIFICATIONS] = normalized.notificationsEnabled
            prefs[KEY_SKIP_DUPLICATES] = normalized.skipDuplicatesByDefault
            prefs[KEY_OUTPUT_BASE_URI] = normalized.outputBaseTreeUri ?: ""
            prefs[KEY_OUTPUT_BASE_LABEL] = normalized.outputBaseLabel
            prefs[KEY_CAL_MOZJPEG_RATIO] = normalized.calibratedMozJpegSavingRatioQ82
            prefs[KEY_CAL_TURBO_RATIO] = normalized.calibratedTurboSavingRatioQ82
            prefs[KEY_AUTO_CHARGING_ONLY] = normalized.autoChargingOnly
            prefs[KEY_AUTO_IDLE_ONLY] = normalized.autoIdleOnly
            prefs[KEY_CHECK_UPDATES_ENABLED] = normalized.checkUpdatesEnabled
            prefs[KEY_LAST_UPDATE_CHECK_MILLIS] = normalized.lastUpdateCheckEpochMillis
            prefs[KEY_DISMISSED_UPDATE_VERSION_CODE] = normalized.dismissedUpdateVersionCode
            prefs[KEY_BACKGROUND_THEME] = normalized.backgroundTheme
        }
    }

    override suspend fun exportBackupJson(): String {
        val s = settings.first()
        return JSONObject().apply {
            put("schemaVersion", 6)
            put("themeMode", s.themeMode.name)
            put("accentPalette", s.accentPalette.name)
            put("customPrimaryArgb", s.customPrimaryArgb)
            put("customPrimaryHex", formatHexRgb(s.customPrimaryArgb))
            put("useCustomSurfaceTint", s.useCustomSurfaceTint)
            put("customSurfaceTintArgb", s.customSurfaceTintArgb)
            put("customSurfaceTintHex", formatHexRgb(s.customSurfaceTintArgb))
            put("defaultPreset", s.defaultPreset.name)
            put("customQuality", s.customQuality)
            put("defaultMaxResolution", s.defaultMaxResolution.name)
            put("turboModeEnabled", s.turboModeEnabled)
            put("convertPngToWebp", s.convertPngToWebp)
            put("keepExif", s.keepExif)
            put("customVideoBitrateKbps", s.customVideoBitrateKbps ?: JSONObject.NULL)
            put("targetPhotoSizeKb", s.targetPhotoSizeKb ?: JSONObject.NULL)
            put("videoPreset", s.videoPreset.name)
            put("videoCustomBitrateKbps", s.videoCustomBitrateKbps)
            put("videoMaxResolution", s.videoMaxResolution.name)
            put("preferHevcHardware", s.preferHevcHardware)
            put("removeVideoAudio", s.removeVideoAudio)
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
            put("backgroundTheme", s.backgroundTheme)
        }.toString(2)
    }

    override suspend fun importBackupJson(jsonText: String): Boolean {
        return runCatching {
            val obj = JSONObject(jsonText)
            // P2-80: an empty/unrecognized object (e.g. "{}") is not a
            // backup: report failure instead of claiming "restored" while
            // rewriting the current settings unchanged.
            if (KNOWN_BACKUP_KEYS.none { obj.has(it) }) return@runCatching false
            val current = settings.first()
            val bitrateVal = if (obj.isNull("customVideoBitrateKbps")) {
                null
            } else {
                obj.optInt("customVideoBitrateKbps", -1).takeIf { it > 0 }
            }
            val targetKbVal = if (!obj.has("targetPhotoSizeKb") || obj.isNull("targetPhotoSizeKb")) {
                if (obj.has("targetPhotoSizeKb")) null else current.targetPhotoSizeKb
            } else {
                obj.optInt("targetPhotoSizeKb", -1).takeIf { it > 0 }
            }
            val parsedPrimary = parseHexRgbOrNull(obj.optString("customPrimaryHex", ""))
                ?: if (obj.has("customPrimaryArgb")) forceOpaqueArgb(obj.optInt("customPrimaryArgb")) else current.customPrimaryArgb
            val parsedSurface = parseHexRgbOrNull(obj.optString("customSurfaceTintHex", ""))
                ?: if (obj.has("customSurfaceTintArgb")) forceOpaqueArgb(obj.optInt("customSurfaceTintArgb")) else current.customSurfaceTintArgb

            val restored = current.copy(
                themeMode = runCatching {
                    AppThemeMode.valueOf(obj.optString("themeMode", current.themeMode.name))
                }.getOrDefault(current.themeMode),
                accentPalette = runCatching {
                    AccentPalette.valueOf(obj.optString("accentPalette", current.accentPalette.name))
                }.getOrDefault(current.accentPalette),
                customPrimaryArgb = parsedPrimary,
                useCustomSurfaceTint = obj.optBoolean("useCustomSurfaceTint", current.useCustomSurfaceTint),
                customSurfaceTintArgb = parsedSurface,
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
                customVideoBitrateKbps = if (obj.has("videoPreset") &&
                    runCatching { VideoQualityPreset.valueOf(obj.optString("videoPreset", "")) }
                        .getOrNull() == VideoQualityPreset.CUSTOM
                ) {
                    bitrateVal?.let(CustomVideoBitrate::clamp)
                } else {
                    null
                },
                targetPhotoSizeKb = targetKbVal,
                videoPreset = runCatching {
                    VideoQualityPreset.valueOf(obj.optString("videoPreset", ""))
                }.getOrElse { if (bitrateVal != null) VideoQualityPreset.CUSTOM else current.videoPreset },
                videoCustomBitrateKbps = obj.optInt(
                    "videoCustomBitrateKbps",
                    bitrateVal ?: current.videoCustomBitrateKbps
                ).let(CustomVideoBitrate::clamp),
                videoMaxResolution = runCatching {
                    MaxResolution.valueOf(obj.optString("videoMaxResolution", current.videoMaxResolution.name))
                }.getOrDefault(current.videoMaxResolution),
                preferHevcHardware = obj.optBoolean("preferHevcHardware", current.preferHevcHardware),
                removeVideoAudio = obj.optBoolean("removeVideoAudio", current.removeVideoAudio),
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
                checkUpdatesEnabled = obj.optBoolean("checkUpdatesEnabled", current.checkUpdatesEnabled),
                // P2-80: background theme round-trips; unknown names keep current.
                backgroundTheme = obj.optString("backgroundTheme", current.backgroundTheme)
                    .takeIf { it in KNOWN_BACKGROUND_THEMES } ?: current.backgroundTheme
            )
            updateSettings(restored)
            true
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            false
        }
    }

    companion object {
        private const val FAST_THEME_PREFS_NAME = "my_compress_fast_theme"

        private val KNOWN_BACKGROUND_THEMES =
            setOf("LANDING", "AURORA", "OCEAN", "SUNSET", "MINIMAL")

        /** Keys [exportBackupJson] writes (plus legacy aliases); an import
         *  containing none of these is not a settings backup. */
        private val KNOWN_BACKUP_KEYS = setOf(
            "schemaVersion", "themeMode", "accentPalette", "customPrimaryArgb",
            "customPrimaryHex", "useCustomSurfaceTint", "customSurfaceTintArgb",
            "customSurfaceTintHex", "defaultPreset", "customQuality",
            "defaultMaxResolution", "turboModeEnabled", "convertPngToWebp",
            "keepExif", "customVideoBitrateKbps", "targetPhotoSizeKb",
            "videoPreset", "videoCustomBitrateKbps", "videoMaxResolution",
            "preferHevcHardware", "removeVideoAudio", "archiveLevel",
            "archiveFormat", "originalsPolicy", "notificationsEnabled",
            "skipDuplicatesByDefault", "outputBaseLabel",
            "calibratedMozJpegSavingRatioQ82", "calibratedTurboSavingRatioQ82",
            "autoChargingOnly", "autoIdleOnly", "checkUpdatesEnabled",
            "backgroundTheme"
        )

        fun forceOpaqueArgb(argb: Int): Int = (0xFF shl 24) or (argb and 0x00FFFFFF)

        fun formatHexRgb(argb: Int): String =
            String.format(Locale.US, "#%06X", argb and 0x00FFFFFF)

        fun parseHexRgbOrNull(raw: String): Int? {
            val cleaned = raw.trim().removePrefix("#")
            val expanded = when (cleaned.length) {
                3 -> buildString(6) {
                    for (ch in cleaned) {
                        append(ch)
                        append(ch)
                    }
                }
                6 -> cleaned
                8 -> cleaned.substring(2)
                else -> return null
            }
            if (!expanded.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
            val rgb = expanded.toIntOrNull(16) ?: return null
            return (0xFF shl 24) or (rgb and 0x00FFFFFF)
        }

        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_ACCENT_PALETTE = stringPreferencesKey("accent_palette")
        private val KEY_CUSTOM_PRIMARY_ARGB = intPreferencesKey("custom_primary_argb")
        private val KEY_USE_CUSTOM_SURFACE_TINT = booleanPreferencesKey("use_custom_surface_tint")
        private val KEY_CUSTOM_SURFACE_TINT_ARGB = intPreferencesKey("custom_surface_tint_argb")
        private val KEY_PRESET = stringPreferencesKey("default_preset")
        private val KEY_CUSTOM_QUALITY = intPreferencesKey("custom_quality")
        private val KEY_MAX_RES = stringPreferencesKey("default_max_resolution")
        private val KEY_TURBO_MODE = booleanPreferencesKey("turbo_mode_enabled")
        private val KEY_PNG_TO_WEBP = booleanPreferencesKey("convert_png_to_webp")
        private val KEY_KEEP_EXIF = booleanPreferencesKey("keep_exif")
        private val KEY_CUSTOM_VIDEO_BITRATE = intPreferencesKey("custom_video_bitrate_kbps")
        private val KEY_TARGET_PHOTO_SIZE_KB = intPreferencesKey("target_photo_size_kb")
        private val KEY_VIDEO_PRESET = stringPreferencesKey("video_preset")
        private val KEY_VIDEO_CUSTOM_BITRATE = intPreferencesKey("video_custom_bitrate_kbps_v6")
        private val KEY_VIDEO_MAX_RES = stringPreferencesKey("video_max_resolution")
        private val KEY_PREFER_HEVC = booleanPreferencesKey("prefer_hevc_hardware")
        private val KEY_REMOVE_VIDEO_AUDIO = booleanPreferencesKey("remove_video_audio")
        private val KEY_ARCHIVE_LEVEL = intPreferencesKey("archive_level")
        private val KEY_BACKGROUND_THEME = stringPreferencesKey("background_theme")
        private val KEY_ARCHIVE_FORMAT = stringPreferencesKey("archive_format")
        private val KEY_ORIGINALS_POLICY = stringPreferencesKey("originals_policy")
        private val KEY_NOTIFICATIONS = booleanPreferencesKey("notifications_enabled")
        private val KEY_SKIP_DUPLICATES = booleanPreferencesKey("skip_duplicates")
        private val KEY_OUTPUT_BASE_URI = stringPreferencesKey("output_base_tree_uri")
        private val KEY_OUTPUT_BASE_LABEL = stringPreferencesKey("output_base_label")
        private val KEY_CAL_MOZJPEG_RATIO = floatPreferencesKey("cal_mozjpeg_ratio_q82")
        private val KEY_CAL_TURBO_RATIO = floatPreferencesKey("cal_turbo_ratio_q82")
        private val KEY_AUTO_CHARGING_ONLY = booleanPreferencesKey("auto_charging_only")
        private val KEY_AUTO_IDLE_ONLY = booleanPreferencesKey("auto_idle_only")
        private val KEY_CHECK_UPDATES_ENABLED = booleanPreferencesKey("check_updates_enabled")
        private val KEY_LAST_UPDATE_CHECK_MILLIS = longPreferencesKey("last_update_check_millis")
        private val KEY_DISMISSED_UPDATE_VERSION_CODE = intPreferencesKey("dismissed_update_version_code")
    }
}
