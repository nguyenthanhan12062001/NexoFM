package com.nexo.filemanager.designsystem.theme

import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexo.filemanager.designsystem.R

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    AMOLED,
}

@Immutable
data class NexoSpacingTokens(
    val xxs: Dp = 4.dp,
    val xs: Dp = 8.dp,
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
    val minTouchTarget: Dp = 48.dp,
)

@Immutable
data class NexoCategoryPalette(
    val folderTint: Color,
    val imageTint: Color,
    val videoTint: Color,
    val audioTint: Color,
    val docTint: Color,
    val archiveTint: Color,
    val apkTint: Color,
    val highlightMatchBg: Color,
    val highlightMatchText: Color,
)

val LocalNexoSpacing = staticCompositionLocalOf { NexoSpacingTokens() }
val LocalReducedMotion = staticCompositionLocalOf { false }
val LocalNexoCategories = staticCompositionLocalOf {
    NexoCategoryPalette(
        folderTint = Color(0xFF00A8E8),
        imageTint = Color(0xFF10B981),
        videoTint = Color(0xFFF59E0B),
        audioTint = Color(0xFFEC4899),
        docTint = Color(0xFF3B82F6),
        archiveTint = Color(0xFF8B5CF6),
        apkTint = Color(0xFF22C55E),
        highlightMatchBg = Color(0x3300A8E8),
        highlightMatchText = Color(0xFF007EA7),
    )
}

val PlusJakartaSans = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold),
)

val JetBrainsMono = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
)

private val NexoLightColors = lightColorScheme(
    primary = Color(0xFF00668B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC2E8FF),
    onPrimaryContainer = Color(0xFF001E2D),
    secondary = Color(0xFF4D616C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD0E6F2),
    onSecondaryContainer = Color(0xFF081E27),
    tertiary = Color(0xFF0B7A75),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF6FAFD),
    onBackground = Color(0xFF171C20),
    surface = Color(0xFFF6FAFD),
    onSurface = Color(0xFF171C20),
    surfaceVariant = Color(0xFFDCE4EA),
    onSurfaceVariant = Color(0xFF40484D),
    outline = Color(0xFF70787E),
    error = Color(0xFFBA1A1A),
)

private val NexoDarkColors = darkColorScheme(
    primary = Color(0xFF75D1FF),
    onPrimary = Color(0xFF00354A),
    primaryContainer = Color(0xFF004D6A),
    onPrimaryContainer = Color(0xFFC2E8FF),
    secondary = Color(0xFFB4CAD6),
    onSecondary = Color(0xFF1F333D),
    secondaryContainer = Color(0xFF354A54),
    onSecondaryContainer = Color(0xFFD0E6F2),
    tertiary = Color(0xFF56D7CE),
    onTertiary = Color(0xFF003734),
    background = Color(0xFF0D1419),
    onBackground = Color(0xFFE0E6EB),
    surface = Color(0xFF111920),
    onSurface = Color(0xFFE0E6EB),
    surfaceVariant = Color(0xFF28323A),
    onSurfaceVariant = Color(0xFFBFC8CE),
    outline = Color(0xFF8A9298),
    error = Color(0xFFFFB4AB),
)

private val NexoAmoledColors = NexoDarkColors.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceVariant = Color(0xFF141B22),
)

val NexoTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

val NexoShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun NexoTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }

    val baseScheme = when {
        themeMode == ThemeMode.AMOLED -> NexoAmoledColors
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        useDark -> NexoDarkColors
        else -> NexoLightColors
    }

    val reducedMotion = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    }.getOrDefault(false)

    val categories = NexoCategoryPalette(
        folderTint = if (useDark) Color(0xFF56CCF2) else Color(0xFF0077B6),
        imageTint = if (useDark) Color(0xFF4ADE80) else Color(0xFF059669),
        videoTint = if (useDark) Color(0xFFFBBF24) else Color(0xFFD97706),
        audioTint = if (useDark) Color(0xFFF472B6) else Color(0xFFDB2777),
        docTint = if (useDark) Color(0xFF60A5FA) else Color(0xFF2563EB),
        archiveTint = if (useDark) Color(0xFFA78BFA) else Color(0xFF7C3AED),
        apkTint = if (useDark) Color(0xFF34D399) else Color(0xFF16A34A),
        highlightMatchBg = baseScheme.primaryContainer,
        highlightMatchText = baseScheme.onPrimaryContainer,
    )

    CompositionLocalProvider(
        LocalNexoSpacing provides NexoSpacingTokens(),
        LocalReducedMotion provides reducedMotion,
        LocalNexoCategories provides categories,
    ) {
        MaterialTheme(
            colorScheme = baseScheme,
            typography = NexoTypography,
            shapes = NexoShapes,
            content = content,
        )
    }
}
