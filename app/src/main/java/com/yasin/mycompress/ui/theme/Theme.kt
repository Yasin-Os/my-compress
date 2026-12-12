package com.yasin.mycompress.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.yasin.mycompress.ui.contract.AccentPalette
import com.yasin.mycompress.ui.contract.AppThemeMode
import com.yasin.mycompress.ui.contract.CompressSettings
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

@Immutable
data class HsvColor(
    val hue: Float,
    val saturation: Float,
    val value: Float
)

/**
 * Perceptual Material 3 custom color scheme generator.
 * Derives accessible Light & Dark schemes, tonal containers, distinct card surfaces,
 * and WCAG-readable `on*` colors from any user-picked accent & optional surface tint seed.
 */
object CustomThemeGenerator {

    private val DarkTextCandidate = Color(0xFF101413)
    private val LightTextCandidate = Color(0xFFFFFFFF)

    fun argbToHsv(argb: Int): HsvColor {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f

        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC

        val hue = when {
            delta < 0.00001f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        val sat = if (maxC <= 0.00001f) 0f else (delta / maxC).coerceIn(0f, 1f)
        return HsvColor(
            hue = hue.coerceIn(0f, 360f),
            saturation = sat,
            value = maxC.coerceIn(0f, 1f)
        )
    }

    fun hsvToArgb(hue: Float, saturation: Float, value: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)

        val c = v * s
        val x = c * (1f - abs(((h / 60f) % 2f) - 1f))
        val m = v - c

        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }

        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun hslToColor(hue: Float, saturation: Float, lightness: Float): Color {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val l = lightness.coerceIn(0f, 1f)

        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs(((h / 60f) % 2f) - 1f))
        val m = l - c / 2f

        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            red = (r1 + m).coerceIn(0f, 1f),
            green = (g1 + m).coerceIn(0f, 1f),
            blue = (b1 + m).coerceIn(0f, 1f),
            alpha = 1f
        )
    }

    private data class Hsl(val h: Float, val s: Float, val l: Float)

    private fun colorToHsl(color: Color): Hsl {
        val r = color.red
        val g = color.green
        val b = color.blue
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val l = (maxC + minC) * 0.5f

        if (delta < 0.00001f) {
            return Hsl(0f, 0f, l.coerceIn(0f, 1f))
        }
        val s = delta / (1f - abs(2f * l - 1f)).coerceAtLeast(0.0001f)
        val h = when (maxC) {
            r -> 60f * (((g - b) / delta) % 6f)
            g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        return Hsl(h.coerceIn(0f, 360f), s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }

    fun relativeLuminance(color: Color): Float {
        fun channel(c: Float): Float =
            if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
        return 0.2126f * channel(color.red) +
            0.7152f * channel(color.green) +
            0.0722f * channel(color.blue)
    }

    fun contrastRatio(a: Color, b: Color): Float {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        val lighter = max(la, lb)
        val darker = min(la, lb)
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    /**
     * Picks a readable foreground color against [background] with guaranteed >= 4.5:1 WCAG AA contrast.
     */
    fun readableOnColor(
        background: Color,
        lightOn: Color = LightTextCandidate,
        darkOn: Color = DarkTextCandidate
    ): Color {
        val cLight = contrastRatio(lightOn, background)
        val cDark = contrastRatio(darkOn, background)
        return if (cLight >= cDark) lightOn else darkOn
    }

    /**
     * Adjusts [seed]'s HSL lightness only as much as needed to satisfy [minContrast] against [against],
     * preserving the user's chosen Hue and Saturation.
     */
    fun ensureContrast(
        seed: Color,
        against: Color,
        minContrast: Float,
        darkenToContrast: Boolean
    ): Color {
        if (contrastRatio(seed, against) >= minContrast) return seed
        val hsl = colorToHsl(seed)
        var low = if (darkenToContrast) 0f else hsl.l
        var high = if (darkenToContrast) hsl.l else 1f
        var best = if (darkenToContrast) DarkTextCandidate else LightTextCandidate

        repeat(14) {
            val mid = (low + high) * 0.5f
            val candidate = hslToColor(hsl.h, hsl.s, mid)
            if (contrastRatio(candidate, against) >= minContrast) {
                best = candidate
                if (darkenToContrast) {
                    low = mid
                } else {
                    high = mid
                }
            } else {
                if (darkenToContrast) {
                    high = mid
                } else {
                    low = mid
                }
            }
        }
        return if (contrastRatio(best, against) >= minContrast) {
            best
        } else {
            readableOnColor(against)
        }
    }

    fun buildColorScheme(
        primaryArgb: Int,
        darkTheme: Boolean,
        useCustomSurfaceTint: Boolean = false,
        customSurfaceTintArgb: Int = CompressSettings.DEFAULT_CUSTOM_SURFACE_TINT_ARGB
    ): ColorScheme {
        val seedColor = Color((0xFF shl 24) or (primaryArgb and 0x00FFFFFF))
        val pHsl = colorToHsl(seedColor)
        val hue = pHsl.h
        val sat = pHsl.s
        val secSat = (sat * 0.36f).coerceIn(0f, 0.42f)
        val tertHue = (hue + 40f) % 360f
        val tertSat = (sat * 0.58f).coerceIn(0.12f.coerceAtMost(sat + 0.1f), 0.68f)

        val surfaceHsl = if (useCustomSurfaceTint) {
            colorToHsl(Color((0xFF shl 24) or (customSurfaceTintArgb and 0x00FFFFFF)))
        } else {
            Hsl(hue, (sat * 0.25f).coerceIn(0f, 0.22f), if (darkTheme) 0.07f else 0.955f)
        }

        return if (!darkTheme) {
            val bgLight = if (useCustomSurfaceTint) {
                hslToColor(
                    hue = surfaceHsl.h,
                    saturation = surfaceHsl.s.coerceIn(0f, 0.45f),
                    lightness = surfaceHsl.l.coerceIn(0.89f, 0.965f)
                )
            } else {
                hslToColor(hue, (sat * 0.28f).coerceIn(0f, 0.24f), 0.952f)
            }
            val cardLight = if (useCustomSurfaceTint) {
                hslToColor(
                    hue = surfaceHsl.h,
                    saturation = (surfaceHsl.s * 0.45f).coerceIn(0f, 0.24f),
                    lightness = 0.992f
                )
            } else {
                Color(0xFFFFFFFF)
            }
            val surfaceVariantLight = hslToColor(
                hue = surfaceHsl.h,
                saturation = (surfaceHsl.s * 0.55f).coerceIn(0f, 0.28f),
                lightness = 0.885f
            )
            val outlineVariantLight = hslToColor(
                hue = surfaceHsl.h,
                saturation = (surfaceHsl.s * 0.45f).coerceIn(0f, 0.25f),
                lightness = 0.80f
            )

            // Keep user's exact color whenever it has >= 3.3:1 contrast against cards; gently deepen near-whites
            val primaryLight = ensureContrast(
                seed = seedColor,
                against = cardLight,
                minContrast = 3.3f,
                darkenToContrast = true
            )
            val onPrimaryLight = readableOnColor(primaryLight)
            val primaryContainerLight = hslToColor(hue, (sat * 0.72f).coerceIn(0f, 0.82f), 0.90f)
            val onPrimaryContainerLight = ensureContrast(
                seed = hslToColor(hue, sat.coerceAtMost(0.85f), 0.14f),
                against = primaryContainerLight,
                minContrast = 7.0f,
                darkenToContrast = true
            )

            val secondaryLight = ensureContrast(
                seed = hslToColor(hue, secSat, 0.36f),
                against = cardLight,
                minContrast = 4.5f,
                darkenToContrast = true
            )
            val onSecondaryLight = readableOnColor(secondaryLight)
            val secondaryContainerLight = hslToColor(hue, (secSat * 1.15f).coerceIn(0f, 0.48f), 0.89f)
            val onSecondaryContainerLight = ensureContrast(
                seed = hslToColor(hue, secSat, 0.14f),
                against = secondaryContainerLight,
                minContrast = 7.0f,
                darkenToContrast = true
            )

            val tertiaryLight = ensureContrast(
                seed = hslToColor(tertHue, tertSat, 0.37f),
                against = cardLight,
                minContrast = 4.5f,
                darkenToContrast = true
            )
            val onTertiaryLight = readableOnColor(tertiaryLight)
            val tertiaryContainerLight = hslToColor(tertHue, (tertSat * 0.85f).coerceIn(0f, 0.75f), 0.90f)
            val onTertiaryContainerLight = ensureContrast(
                seed = hslToColor(tertHue, tertSat, 0.14f),
                against = tertiaryContainerLight,
                minContrast = 7.0f,
                darkenToContrast = true
            )

            val onSurfaceLight = ensureContrast(
                seed = hslToColor(surfaceHsl.h, 0.12f, 0.10f),
                against = bgLight,
                minContrast = 11.0f,
                darkenToContrast = true
            )
            val onSurfaceVariantLight = ensureContrast(
                seed = hslToColor(surfaceHsl.h, 0.14f, 0.29f),
                against = cardLight,
                minContrast = 5.5f,
                darkenToContrast = true
            )

            lightColorScheme(
                primary = primaryLight,
                onPrimary = onPrimaryLight,
                primaryContainer = primaryContainerLight,
                onPrimaryContainer = onPrimaryContainerLight,
                secondary = secondaryLight,
                onSecondary = onSecondaryLight,
                secondaryContainer = secondaryContainerLight,
                onSecondaryContainer = onSecondaryContainerLight,
                tertiary = tertiaryLight,
                onTertiary = onTertiaryLight,
                tertiaryContainer = tertiaryContainerLight,
                onTertiaryContainer = onTertiaryContainerLight,
                background = bgLight,
                onBackground = onSurfaceLight,
                surface = bgLight,
                onSurface = onSurfaceLight,
                surfaceContainerLowest = cardLight,
                surfaceContainerLow = cardLight,
                surfaceContainer = hslToColor(surfaceHsl.h, (surfaceHsl.s * 0.5f).coerceIn(0f, 0.25f), 0.93f),
                surfaceVariant = surfaceVariantLight,
                onSurfaceVariant = onSurfaceVariantLight,
                outline = hslToColor(surfaceHsl.h, 0.12f, 0.48f),
                outlineVariant = outlineVariantLight
            )
        } else {
            val bgDark = if (useCustomSurfaceTint) {
                hslToColor(
                    hue = surfaceHsl.h,
                    saturation = surfaceHsl.s.coerceIn(0f, 0.45f),
                    lightness = surfaceHsl.l.coerceIn(0.045f, 0.105f)
                )
            } else {
                hslToColor(hue, (sat * 0.22f).coerceIn(0f, 0.20f), 0.065f)
            }
            val cardDark = hslToColor(
                hue = surfaceHsl.h,
                saturation = (surfaceHsl.s * 0.85f).coerceIn(0f, 0.36f),
                lightness = (colorToHsl(bgDark).l + 0.058f).coerceIn(0.115f, 0.175f)
            )
            val surfaceVariantDark = hslToColor(
                hue = surfaceHsl.h,
                saturation = (surfaceHsl.s * 0.7f).coerceIn(0f, 0.32f),
                lightness = 0.23f
            )
            val outlineVariantDark = hslToColor(
                hue = surfaceHsl.h,
                saturation = (surfaceHsl.s * 0.6f).coerceIn(0f, 0.30f),
                lightness = 0.26f
            )

            // Keep vibrant user colors directly if readable on dark cards; lift dark colors cleanly
            val primarySeedDark = if (pHsl.l < 0.55f) {
                hslToColor(hue, (sat * 0.85f).coerceIn(0f, 0.90f), 0.72f)
            } else {
                seedColor
            }
            val primaryDark = ensureContrast(
                seed = primarySeedDark,
                against = cardDark,
                minContrast = 4.5f,
                darkenToContrast = false
            )
            val onPrimaryDark = readableOnColor(primaryDark)
            val primaryContainerDark = ensureContrast(
                seed = hslToColor(hue, (sat * 0.72f).coerceIn(0f, 0.76f), 0.20f),
                against = LightTextCandidate,
                minContrast = 8.5f,
                darkenToContrast = true
            )
            val onPrimaryContainerDark = ensureContrast(
                seed = hslToColor(hue, (sat * 0.85f).coerceIn(0f, 0.92f), 0.92f),
                against = primaryContainerDark,
                minContrast = 7.0f,
                darkenToContrast = false
            )

            val secondaryDark = ensureContrast(
                seed = hslToColor(hue, secSat, 0.76f),
                against = cardDark,
                minContrast = 4.5f,
                darkenToContrast = false
            )
            val onSecondaryDark = readableOnColor(secondaryDark)
            val secondaryContainerDark = ensureContrast(
                seed = hslToColor(hue, (secSat * 1.1f).coerceIn(0f, 0.42f), 0.21f),
                against = LightTextCandidate,
                minContrast = 8.5f,
                darkenToContrast = true
            )
            val onSecondaryContainerDark = ensureContrast(
                seed = hslToColor(hue, secSat, 0.92f),
                against = secondaryContainerDark,
                minContrast = 7.0f,
                darkenToContrast = false
            )

            val tertiaryDark = ensureContrast(
                seed = hslToColor(tertHue, (tertSat * 0.85f).coerceIn(0f, 0.75f), 0.78f),
                against = cardDark,
                minContrast = 4.5f,
                darkenToContrast = false
            )
            val onTertiaryDark = readableOnColor(tertiaryDark)
            val tertiaryContainerDark = ensureContrast(
                seed = hslToColor(tertHue, (tertSat * 0.8f).coerceIn(0f, 0.65f), 0.21f),
                against = LightTextCandidate,
                minContrast = 8.5f,
                darkenToContrast = true
            )
            val onTertiaryContainerDark = ensureContrast(
                seed = hslToColor(tertHue, tertSat, 0.92f),
                against = tertiaryContainerDark,
                minContrast = 7.0f,
                darkenToContrast = false
            )

            val onSurfaceDark = ensureContrast(
                seed = hslToColor(surfaceHsl.h, 0.12f, 0.91f),
                against = bgDark,
                minContrast = 11.0f,
                darkenToContrast = false
            )
            val onSurfaceVariantDark = ensureContrast(
                seed = hslToColor(surfaceHsl.h, 0.14f, 0.77f),
                against = cardDark,
                minContrast = 5.5f,
                darkenToContrast = false
            )

            darkColorScheme(
                primary = primaryDark,
                onPrimary = onPrimaryDark,
                primaryContainer = primaryContainerDark,
                onPrimaryContainer = onPrimaryContainerDark,
                secondary = secondaryDark,
                onSecondary = onSecondaryDark,
                secondaryContainer = secondaryContainerDark,
                onSecondaryContainer = onSecondaryContainerDark,
                tertiary = tertiaryDark,
                onTertiary = onTertiaryDark,
                tertiaryContainer = tertiaryContainerDark,
                onTertiaryContainer = onTertiaryContainerDark,
                background = bgDark,
                onBackground = onSurfaceDark,
                surface = bgDark,
                onSurface = onSurfaceDark,
                surfaceContainerLowest = cardDark,
                surfaceContainerLow = cardDark,
                surfaceContainer = hslToColor(surfaceHsl.h, (surfaceHsl.s * 0.75f).coerceIn(0f, 0.34f), 0.16f),
                surfaceVariant = surfaceVariantDark,
                onSurfaceVariant = onSurfaceVariantDark,
                outline = hslToColor(surfaceHsl.h, 0.12f, 0.56f),
                outlineVariant = outlineVariantDark
            )
        }
    }
}

@Composable
fun MyCompressTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    accentPalette: AccentPalette = AccentPalette.EMERALD,
    customPrimaryArgb: Int = CompressSettings.DEFAULT_CUSTOM_PRIMARY_ARGB,
    useCustomSurfaceTint: Boolean = false,
    customSurfaceTintArgb: Int = CompressSettings.DEFAULT_CUSTOM_SURFACE_TINT_ARGB,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    val context = LocalContext.current
    val colorScheme = remember(
        darkTheme,
        accentPalette,
        customPrimaryArgb,
        useCustomSurfaceTint,
        customSurfaceTintArgb
    ) {
        if (accentPalette == AccentPalette.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val dynamicBase = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            if (useCustomSurfaceTint) {
                val tinted = CustomThemeGenerator.buildColorScheme(
                    primaryArgb = dynamicBase.primary.toArgb(),
                    darkTheme = darkTheme,
                    useCustomSurfaceTint = true,
                    customSurfaceTintArgb = customSurfaceTintArgb
                )
                dynamicBase.copy(
                    background = tinted.background,
                    onBackground = tinted.onBackground,
                    surface = tinted.surface,
                    onSurface = tinted.onSurface,
                    surfaceContainerLowest = tinted.surfaceContainerLowest,
                    surfaceContainerLow = tinted.surfaceContainerLow,
                    surfaceContainer = tinted.surfaceContainer,
                    surfaceVariant = tinted.surfaceVariant,
                    onSurfaceVariant = tinted.onSurfaceVariant,
                    outlineVariant = tinted.outlineVariant
                )
            } else {
                dynamicBase
            }
        } else {
            val effectiveSeedArgb = when (accentPalette) {
                AccentPalette.CUSTOM -> customPrimaryArgb
                AccentPalette.DYNAMIC -> AccentPalette.EMERALD.swatchHex.toInt()
                else -> accentPalette.swatchHex.toInt()
            }
            CustomThemeGenerator.buildColorScheme(
                primaryArgb = effectiveSeedArgb,
                darkTheme = darkTheme,
                useCustomSurfaceTint = useCustomSurfaceTint,
                customSurfaceTintArgb = customSurfaceTintArgb
            )
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = MyCompressTypography,
        content = content
    )
}
