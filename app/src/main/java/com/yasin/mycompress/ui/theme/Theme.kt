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
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.yasin.mycompress.ui.contract.AccentPalette
import com.yasin.mycompress.ui.contract.AppThemeMode

private data class TonalSeeds(
    val primaryLight: Color,
    val primaryContainerLight: Color,
    val onPrimaryContainerLight: Color,
    val secondaryLight: Color,
    val secondaryContainerLight: Color,
    val onSecondaryContainerLight: Color,
    val bgLight: Color,
    val variantLight: Color,
    val primaryDark: Color,
    val onPrimaryDark: Color,
    val primaryContainerDark: Color,
    val secondaryDark: Color,
    val secondaryContainerDark: Color,
    val bgDark: Color,
    val variantDark: Color
)

private fun buildLightScheme(s: TonalSeeds): ColorScheme = lightColorScheme(
    primary = s.primaryLight,
    onPrimary = Color.White,
    primaryContainer = s.primaryContainerLight,
    onPrimaryContainer = s.onPrimaryContainerLight,
    secondary = s.secondaryLight,
    onSecondary = Color.White,
    secondaryContainer = s.secondaryContainerLight,
    onSecondaryContainer = s.onSecondaryContainerLight,
    tertiary = IndigoTertiaryLight,
    onTertiary = OnIndigoTertiaryLight,
    tertiaryContainer = IndigoContainerLight,
    onTertiaryContainer = OnIndigoContainerLight,
    background = s.bgLight,
    onBackground = OnSurfaceLight,
    surface = s.bgLight,
    onSurface = OnSurfaceLight,
    surfaceContainerLowest = SurfaceCardLight,
    surfaceVariant = s.variantLight,
    onSurfaceVariant = OnSurfaceVariantLight
)

private fun buildDarkScheme(s: TonalSeeds): ColorScheme = darkColorScheme(
    primary = s.primaryDark,
    onPrimary = s.onPrimaryDark,
    primaryContainer = s.primaryContainerDark,
    onPrimaryContainer = s.primaryContainerLight,
    secondary = s.secondaryDark,
    onSecondary = s.onPrimaryDark,
    secondaryContainer = s.secondaryContainerDark,
    onSecondaryContainer = s.secondaryContainerLight,
    tertiary = IndigoTertiaryDark,
    onTertiary = OnIndigoTertiaryDark,
    tertiaryContainer = IndigoContainerDark,
    onTertiaryContainer = OnIndigoContainerDark,
    background = s.bgDark,
    onBackground = OnSurfaceDark,
    surface = s.bgDark,
    onSurface = OnSurfaceDark,
    surfaceContainerLowest = Color(0xFF151C1A),
    surfaceVariant = s.variantDark,
    onSurfaceVariant = OnSurfaceVariantDark
)

private val EmeraldSeeds = TonalSeeds(
    primaryLight = Color(0xFF006B5A),
    primaryContainerLight = Color(0xFF9CF2DF),
    onPrimaryContainerLight = Color(0xFF00201A),
    secondaryLight = Color(0xFF4A635D),
    secondaryContainerLight = Color(0xFFCCE8E0),
    onSecondaryContainerLight = Color(0xFF06201B),
    bgLight = Color(0xFFF5FBF8),
    variantLight = Color(0xFFDBE5E1),
    primaryDark = Color(0xFF80D6C3),
    onPrimaryDark = Color(0xFF00382E),
    primaryContainerDark = Color(0xFF005143),
    secondaryDark = Color(0xFFB1CCC4),
    secondaryContainerDark = Color(0xFF334B45),
    bgDark = Color(0xFF0E1513),
    variantDark = Color(0xFF3F4946)
)

private val OceanSeeds = TonalSeeds(
    primaryLight = Color(0xFF0061A4),
    primaryContainerLight = Color(0xFFD1E4FF),
    onPrimaryContainerLight = Color(0xFF001D36),
    secondaryLight = Color(0xFF535F70),
    secondaryContainerLight = Color(0xFFD7E3F7),
    onSecondaryContainerLight = Color(0xFF101C2B),
    bgLight = Color(0xFFF7F9FF),
    variantLight = Color(0xFFDFE2EB),
    primaryDark = Color(0xFF9ECAFF),
    onPrimaryDark = Color(0xFF003258),
    primaryContainerDark = Color(0xFF00497D),
    secondaryDark = Color(0xFFBBC7DB),
    secondaryContainerDark = Color(0xFF3B4858),
    bgDark = Color(0xFF101418),
    variantDark = Color(0xFF43474E)
)

private val VioletSeeds = TonalSeeds(
    primaryLight = Color(0xFF6750A4),
    primaryContainerLight = Color(0xFFEADDFF),
    onPrimaryContainerLight = Color(0xFF21005D),
    secondaryLight = Color(0xFF625B71),
    secondaryContainerLight = Color(0xFFE8DEF8),
    onSecondaryContainerLight = Color(0xFF1D192B),
    bgLight = Color(0xFFFEF7FF),
    variantLight = Color(0xFFE7E0EC),
    primaryDark = Color(0xFFD0BCFF),
    onPrimaryDark = Color(0xFF381E72),
    primaryContainerDark = Color(0xFF4F378B),
    secondaryDark = Color(0xFFCCC2DC),
    secondaryContainerDark = Color(0xFF4A4458),
    bgDark = Color(0xFF141218),
    variantDark = Color(0xFF49454F)
)

private val AmberSeeds = TonalSeeds(
    primaryLight = Color(0xFF8B5000),
    primaryContainerLight = Color(0xFFFFDCBE),
    onPrimaryContainerLight = Color(0xFF2C1600),
    secondaryLight = Color(0xFF725A42),
    secondaryContainerLight = Color(0xFFFFDCBE),
    onSecondaryContainerLight = Color(0xFF291806),
    bgLight = Color(0xFFFFF8F4),
    variantLight = Color(0xFFF2DFD1),
    primaryDark = Color(0xFFFFB870),
    onPrimaryDark = Color(0xFF4A2800),
    primaryContainerDark = Color(0xFF693C00),
    secondaryDark = Color(0xFFE1C1A4),
    secondaryContainerDark = Color(0xFF59422C),
    bgDark = Color(0xFF18120C),
    variantDark = Color(0xFF51443A)
)

private val RoseSeeds = TonalSeeds(
    primaryLight = Color(0xFF9C4146),
    primaryContainerLight = Color(0xFFFFDAD9),
    onPrimaryContainerLight = Color(0xFF40000A),
    secondaryLight = Color(0xFF775656),
    secondaryContainerLight = Color(0xFFFFDAD9),
    onSecondaryContainerLight = Color(0xFF2C1516),
    bgLight = Color(0xFFFFF8F7),
    variantLight = Color(0xFFF4DDDD),
    primaryDark = Color(0xFFFFB3B4),
    onPrimaryDark = Color(0xFF5F131C),
    primaryContainerDark = Color(0xFF7E2A30),
    secondaryDark = Color(0xFFE6BDBD),
    secondaryContainerDark = Color(0xFF5D3F3F),
    bgDark = Color(0xFF1A1111),
    variantDark = Color(0xFF524343)
)

@Composable
fun MyCompressTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    accentPalette: AccentPalette = AccentPalette.EMERALD,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    val context = LocalContext.current
    val colorScheme = when {
        accentPalette == AccentPalette.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> {
            val seeds = when (accentPalette) {
                AccentPalette.EMERALD, AccentPalette.DYNAMIC -> EmeraldSeeds
                AccentPalette.OCEAN -> OceanSeeds
                AccentPalette.VIOLET -> VioletSeeds
                AccentPalette.AMBER -> AmberSeeds
                AccentPalette.ROSE -> RoseSeeds
            }
            if (darkTheme) buildDarkScheme(seeds) else buildLightScheme(seeds)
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
