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
import androidx.compose.runtime.remember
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
import com.nexo.filemanager.core.model.HackerAccentVariant
import com.nexo.filemanager.designsystem.R

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    AMOLED,
    HACKER,
}

@Immutable
data class NexoSpacingTokens(
    val xxs: Dp = 4.dp,
    val xs: Dp = 8.dp,
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
    val screenHorizontal: Dp = 12.dp,
    val compactBarHeight: Dp = 48.dp,
    val minTouchTarget: Dp = 48.dp,
)

@Immutable
data class NexoSurfaceTokens(
    val isDark: Boolean,
    val isAmoled: Boolean,
    val panelBase: Color,
    val panelElevated: Color,
    val panelInteractive: Color,
    val subtleBorder: Color,
    val accentGlowStart: Color,
    val accentGlowEnd: Color,
    val successTint: Color,
    val warningTint: Color,
    val infoTint: Color,
    val dangerTint: Color,
)

@Immutable
data class NexoCategoryPalette(
    val folderTint: Color,
    val imageTint: Color,
    val videoTint: Color,
    val audioTint: Color,
    val docTint: Color,
    val pdfTint: Color,
    val archiveTint: Color,
    val apkTint: Color,
    val codeTint: Color,
    val highlightMatchBg: Color,
    val highlightMatchText: Color,
)

val LocalNexoSpacing = staticCompositionLocalOf { NexoSpacingTokens() }
val LocalReducedMotion = staticCompositionLocalOf { false }
val LocalNexoSurfaces = staticCompositionLocalOf {
    NexoSurfaceTokens(
        isDark = true,
        isAmoled = false,
        panelBase = Color(0xFF0C151A),
        panelElevated = Color(0xFF111E25),
        panelInteractive = Color(0xFF162831),
        subtleBorder = Color(0xFF1D333E),
        accentGlowStart = Color(0xFF00E5D4),
        accentGlowEnd = Color(0xFF0EA5E9),
        successTint = Color(0xFF10B981),
        warningTint = Color(0xFFF59E0B),
        infoTint = Color(0xFF22D3EE),
        dangerTint = Color(0xFFEF4444),
    )
}
val LocalNexoCategories = staticCompositionLocalOf {
    NexoCategoryPalette(
        folderTint = Color(0xFFF5B83D),
        imageTint = Color(0xFF14B8A6),
        videoTint = Color(0xFF8B5CF6),
        audioTint = Color(0xFFF59E0B),
        docTint = Color(0xFF38BDF8),
        pdfTint = Color(0xFFEF4444),
        archiveTint = Color(0xFFF97316),
        apkTint = Color(0xFF22C55E),
        codeTint = Color(0xFF06B6D4),
        highlightMatchBg = Color(0x3D14E0D0),
        highlightMatchText = Color(0xFF67FFF2),
    )
}

val LocalNexoIconStyle = staticCompositionLocalOf { "Modern" }
val LocalNexoIsHackerTheme = staticCompositionLocalOf { false }
val LocalHackerCursorEnabled = staticCompositionLocalOf { true }

val PlusJakartaSans = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
)

val JetBrainsMono = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
)

private val NexoLightColors = lightColorScheme(
    primary = Color(0xFF007D77),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFBDF2ED),
    onPrimaryContainer = Color(0xFF00201E),
    secondary = Color(0xFF2E5E6B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD2EBF2),
    onSecondaryContainer = Color(0xFF06232B),
    tertiary = Color(0xFF0284C7),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCEEBFD),
    onTertiaryContainer = Color(0xFF002136),
    background = Color(0xFFEEF4F7),
    onBackground = Color(0xFF0B1419),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0B1419),
    surfaceVariant = Color(0xFFDFEAF0),
    onSurfaceVariant = Color(0xFF3A4C55),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F8FA),
    surfaceContainer = Color(0xFFE6EFF3),
    surfaceContainerHigh = Color(0xFFDCE7EC),
    surfaceContainerHighest = Color(0xFFD1DFE6),
    outline = Color(0xFF5F747F),
    outlineVariant = Color(0xFFBCCDD5),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF450A0A),
)

private val NexoDarkColors = darkColorScheme(
    primary = Color(0xFF14E0D0),
    onPrimary = Color(0xFF002B28),
    primaryContainer = Color(0xFF084240),
    onPrimaryContainer = Color(0xFFA2FFF6),
    secondary = Color(0xFF72C5D4),
    onSecondary = Color(0xFF032A33),
    secondaryContainer = Color(0xFF143540),
    onSecondaryContainer = Color(0xFFCBEFF6),
    tertiary = Color(0xFF38BDF8),
    onTertiary = Color(0xFF00273B),
    tertiaryContainer = Color(0xFF0B364D),
    onTertiaryContainer = Color(0xFFC7ECFF),
    background = Color(0xFF070E12),
    onBackground = Color(0xFFF3F7F9),
    surface = Color(0xFF0B141A),
    onSurface = Color(0xFFF3F7F9),
    surfaceVariant = Color(0xFF182831),
    onSurfaceVariant = Color(0xFFADC0CA),
    surfaceContainerLowest = Color(0xFF050A0D),
    surfaceContainerLow = Color(0xFF0E1920),
    surfaceContainer = Color(0xFF122028),
    surfaceContainerHigh = Color(0xFF172933),
    surfaceContainerHighest = Color(0xFF1D333E),
    outline = Color(0xFF435B66),
    outlineVariant = Color(0xFF1D323D),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF4C1418),
    onErrorContainer = Color(0xFFFEE2E2),
)

private val NexoAmoledColors = NexoDarkColors.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF020507),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF070E12),
    surfaceContainer = Color(0xFF0C161C),
    surfaceContainerHigh = Color(0xFF111E25),
    surfaceContainerHighest = Color(0xFF162730),
    surfaceVariant = Color(0xFF111C22),
    outlineVariant = Color(0xFF182A33),
)

private fun buildHackerColorScheme(variant: HackerAccentVariant) = when (variant) {
    HackerAccentVariant.GREEN -> darkColorScheme(
        primary = Color(0xFF00FF7F),
        onPrimary = Color(0xFF021A0E),
        primaryContainer = Color(0xFF0F3521),
        onPrimaryContainer = Color(0xFF9EFFC8),
        secondary = Color(0xFF39D353),
        onSecondary = Color(0xFF031F0B),
        secondaryContainer = Color(0xFF102A1A),
        onSecondaryContainer = Color(0xFFB5F5C2),
        tertiary = Color(0xFF00E5FF),
        onTertiary = Color(0xFF002026),
        tertiaryContainer = Color(0xFF0A2E36),
        onTertiaryContainer = Color(0xFFA6F5FF),
        background = Color(0xFF050907),
        onBackground = Color(0xFFD4FFE7),
        surface = Color(0xFF09110D),
        onSurface = Color(0xFFD4FFE7),
        surfaceVariant = Color(0xFF12231A),
        onSurfaceVariant = Color(0xFF83C5A3),
        surfaceContainerLowest = Color(0xFF030604),
        surfaceContainerLow = Color(0xFF09110D),
        surfaceContainer = Color(0xFF0D1812),
        surfaceContainerHigh = Color(0xFF12231A),
        surfaceContainerHighest = Color(0xFF182E22),
        outline = Color(0xFF2B6B4A),
        outlineVariant = Color(0xFF1A3D2B),
        error = Color(0xFFFF5252),
        onError = Color(0xFF2A0000),
        errorContainer = Color(0xFF421010),
        onErrorContainer = Color(0xFFFFC5C5),
    )
    HackerAccentVariant.AMBER -> darkColorScheme(
        primary = Color(0xFFFFB000),
        onPrimary = Color(0xFF1E1300),
        primaryContainer = Color(0xFF3B2804),
        onPrimaryContainer = Color(0xFFFFDF94),
        secondary = Color(0xFFFFC947),
        onSecondary = Color(0xFF211600),
        secondaryContainer = Color(0xFF2F220A),
        onSecondaryContainer = Color(0xFFFFE6A8),
        tertiary = Color(0xFF00E676),
        onTertiary = Color(0xFF002110),
        tertiaryContainer = Color(0xFF0C2E1B),
        onTertiaryContainer = Color(0xFFAEFFD1),
        background = Color(0xFF080603),
        onBackground = Color(0xFFFFF0C7),
        surface = Color(0xFF100C06),
        onSurface = Color(0xFFFFF0C7),
        surfaceVariant = Color(0xFF221A0E),
        onSurfaceVariant = Color(0xFFCDB27A),
        surfaceContainerLowest = Color(0xFF050402),
        surfaceContainerLow = Color(0xFF100C06),
        surfaceContainer = Color(0xFF17120A),
        surfaceContainerHigh = Color(0xFF221A0E),
        surfaceContainerHighest = Color(0xFF2D2314),
        outline = Color(0xFF6B5023),
        outlineVariant = Color(0xFF3D2E14),
        error = Color(0xFFFF5252),
        onError = Color(0xFF2A0000),
        errorContainer = Color(0xFF421010),
        onErrorContainer = Color(0xFFFFC5C5),
    )
    HackerAccentVariant.CYAN -> darkColorScheme(
        primary = Color(0xFF00E5FF),
        onPrimary = Color(0xFF001F24),
        primaryContainer = Color(0xFF08343C),
        onPrimaryContainer = Color(0xFF9BF3FF),
        secondary = Color(0xFF38BDF8),
        onSecondary = Color(0xFF001E2E),
        secondaryContainer = Color(0xFF0D2838),
        onSecondaryContainer = Color(0xFFBDE9FF),
        tertiary = Color(0xFF00FF7F),
        onTertiary = Color(0xFF002110),
        tertiaryContainer = Color(0xFF0A301C),
        onTertiaryContainer = Color(0xFFA6FFD1),
        background = Color(0xFF04080A),
        onBackground = Color(0xFFD6F9FF),
        surface = Color(0xFF081014),
        onSurface = Color(0xFFD6F9FF),
        surfaceVariant = Color(0xFF102229),
        onSurfaceVariant = Color(0xFF7CBBC9),
        surfaceContainerLowest = Color(0xFF020506),
        surfaceContainerLow = Color(0xFF081014),
        surfaceContainer = Color(0xFF0C181E),
        surfaceContainerHigh = Color(0xFF102229),
        surfaceContainerHighest = Color(0xFF162E38),
        outline = Color(0xFF216270),
        outlineVariant = Color(0xFF14353D),
        error = Color(0xFFFF5252),
        onError = Color(0xFF2A0000),
        errorContainer = Color(0xFF421010),
        onErrorContainer = Color(0xFFFFC5C5),
    )
}

fun buildNexoTypography(uiFontFamily: FontFamily = PlusJakartaSans): Typography = Typography(
    headlineLarge = TextStyle(
        fontFamily = uiFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = uiFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = uiFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = uiFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = uiFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = uiFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = uiFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = uiFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = uiFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum",
    ),
)

val NexoTypography = buildNexoTypography(PlusJakartaSans)

val NexoShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

val NexoHackerShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(4.dp),
    large = RoundedCornerShape(6.dp),
    extraLarge = RoundedCornerShape(6.dp),
)

@Immutable
enum class AccentChoice(val storageToken: String) {
    DEFAULT("Default"),
    CYAN("Cyan"),
    BLUE("Blue"),
    GREEN("Green"),
    AMBER("Amber"),
    ORANGE("Orange"),
    PURPLE("Purple"),
    RED("Red"),
    PINK("Pink"),
    TEAL("Teal"),
    ;

    fun primaryColor(useDark: Boolean, fallback: Color): Color = when (this) {
        DEFAULT -> fallback
        CYAN -> if (useDark) Color(0xFF14E0D0) else Color(0xFF007D77)
        BLUE -> if (useDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
        GREEN -> if (useDark) Color(0xFF4ADE80) else Color(0xFF16A34A)
        AMBER -> if (useDark) Color(0xFFFBBF24) else Color(0xFFD97706)
        ORANGE -> if (useDark) Color(0xFFFB923C) else Color(0xFFEA580C)
        PURPLE -> if (useDark) Color(0xFFA78BFA) else Color(0xFF7C3AED)
        RED -> if (useDark) Color(0xFFF87171) else Color(0xFFDC2626)
        PINK -> if (useDark) Color(0xFFF472B6) else Color(0xFFDB2777)
        TEAL -> if (useDark) Color(0xFF2DD4BF) else Color(0xFF0D9488)
    }

    fun folderTint(useDark: Boolean): Color = when (this) {
        CYAN -> if (useDark) Color(0xFF22D3EE) else Color(0xFF0891B2)
        BLUE -> if (useDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
        GREEN -> if (useDark) Color(0xFF4ADE80) else Color(0xFF16A34A)
        AMBER -> if (useDark) Color(0xFFFBBF24) else Color(0xFFD97706)
        ORANGE -> if (useDark) Color(0xFFFB923C) else Color(0xFFEA580C)
        PURPLE -> if (useDark) Color(0xFFA78BFA) else Color(0xFF7C3AED)
        RED -> if (useDark) Color(0xFFF87171) else Color(0xFFDC2626)
        TEAL -> if (useDark) Color(0xFF2DD4BF) else Color(0xFF0D9488)
        DEFAULT, PINK -> if (useDark) Color(0xFFF6BD41) else Color(0xFFD99000)
    }

    companion object {
        fun fromToken(token: String?): AccentChoice =
            entries.firstOrNull { it.storageToken.equals(token?.trim(), ignoreCase = true) } ?: DEFAULT
    }
}

@Composable
fun NexoTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    toolbarColor: String = "Default",
    folderColor: String = "Default",
    iconStyle: String = "Modern",
    customFontConfig: CustomFontConfig = CustomFontConfig(),
    hackerAccentVariant: HackerAccentVariant = HackerAccentVariant.GREEN,
    hackerCursorEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    NexoTheme(
        themeMode = themeMode,
        dynamicColor = dynamicColor,
        toolbarAccent = AccentChoice.fromToken(toolbarColor),
        folderAccent = AccentChoice.fromToken(folderColor),
        iconStyle = iconStyle,
        customFontConfig = customFontConfig,
        hackerAccentVariant = hackerAccentVariant,
        hackerCursorEnabled = hackerCursorEnabled,
        content = content,
    )
}

@Composable
fun NexoTheme(
    themeMode: ThemeMode,
    dynamicColor: Boolean,
    toolbarAccent: AccentChoice,
    folderAccent: AccentChoice,
    iconStyle: String = "Modern",
    customFontConfig: CustomFontConfig = CustomFontConfig(),
    hackerAccentVariant: HackerAccentVariant = HackerAccentVariant.GREEN,
    hackerCursorEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val isHacker = themeMode == ThemeMode.HACKER
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED, ThemeMode.HACKER -> true
    }
    val isAmoled = themeMode == ThemeMode.AMOLED

    val rawScheme = when {
        isHacker -> buildHackerColorScheme(hackerAccentVariant)
        isAmoled -> NexoAmoledColors
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        useDark -> NexoDarkColors
        else -> NexoLightColors
    }

    val baseScheme = if (!isHacker && toolbarAccent != AccentChoice.DEFAULT) {
        val customPrimary = toolbarAccent.primaryColor(useDark, rawScheme.primary)
        rawScheme.copy(
            primary = customPrimary,
            onPrimary = if (useDark) Color(0xFF06131A) else Color(0xFFFFFFFF),
            primaryContainer = customPrimary.copy(alpha = if (useDark) 0.24f else 0.16f),
            onPrimaryContainer = if (useDark) customPrimary.copy(alpha = 0.96f) else customPrimary,
        )
    } else {
        rawScheme
    }

    val reducedMotion = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    }.getOrDefault(false)

    val surfaces = when {
        isHacker -> NexoSurfaceTokens(
            isDark = true,
            isAmoled = false,
            panelBase = baseScheme.surface,
            panelElevated = baseScheme.surfaceContainer,
            panelInteractive = baseScheme.surfaceContainerHigh,
            subtleBorder = baseScheme.outlineVariant,
            accentGlowStart = baseScheme.primary,
            accentGlowEnd = baseScheme.tertiary,
            successTint = Color(0xFF00E676),
            warningTint = Color(0xFFFFD600),
            infoTint = baseScheme.tertiary,
            dangerTint = Color(0xFFFF5252),
        )
        useDark -> NexoSurfaceTokens(
            isDark = true,
            isAmoled = isAmoled,
            panelBase = if (isAmoled) Color(0xFF070D11) else Color(0xFF0E1A20),
            panelElevated = if (isAmoled) Color(0xFF0D171D) else Color(0xFF13222A),
            panelInteractive = if (isAmoled) Color(0xFF132129) else Color(0xFF182C36),
            subtleBorder = if (isAmoled) Color(0xFF172932) else Color(0xFF1E3440),
            accentGlowStart = baseScheme.primary,
            accentGlowEnd = baseScheme.tertiary,
            successTint = Color(0xFF10B981),
            warningTint = Color(0xFFF59E0B),
            infoTint = Color(0xFF22D3EE),
            dangerTint = Color(0xFFEF4444),
        )
        else -> NexoSurfaceTokens(
            isDark = false,
            isAmoled = false,
            panelBase = Color(0xFFFFFFFF),
            panelElevated = Color(0xFFF0F6F8),
            panelInteractive = Color(0xFFE4EEF2),
            subtleBorder = Color(0xFFC9D9E0),
            accentGlowStart = baseScheme.primary,
            accentGlowEnd = baseScheme.tertiary,
            successTint = Color(0xFF059669),
            warningTint = Color(0xFFD97706),
            infoTint = Color(0xFF0284C7),
            dangerTint = Color(0xFFDC2626),
        )
    }

    val categories = NexoCategoryPalette(
        folderTint = if (isHacker) baseScheme.primary else folderAccent.folderTint(useDark),
        imageTint = if (isHacker) Color(0xFF00E5FF) else if (useDark) Color(0xFF2DD4BF) else Color(0xFF0D9488),
        videoTint = if (isHacker) Color(0xFFA78BFA) else if (useDark) Color(0xFFA78BFA) else Color(0xFF7C3AED),
        audioTint = if (isHacker) Color(0xFFFFD600) else if (useDark) Color(0xFFFBBF24) else Color(0xFFD97706),
        docTint = if (isHacker) Color(0xFF38BDF8) else if (useDark) Color(0xFF38BDF8) else Color(0xFF0284C7),
        pdfTint = if (isHacker) Color(0xFFFF5252) else if (useDark) Color(0xFFF87171) else Color(0xFFDC2626),
        archiveTint = if (isHacker) Color(0xFFFFB000) else if (useDark) Color(0xFFFB923C) else Color(0xFFEA580C),
        apkTint = if (isHacker) Color(0xFF00FF7F) else if (useDark) Color(0xFF4ADE80) else Color(0xFF16A34A),
        codeTint = if (isHacker) Color(0xFF00E5FF) else if (useDark) Color(0xFF22D3EE) else Color(0xFF0891B2),
        highlightMatchBg = baseScheme.primary.copy(alpha = if (useDark) 0.24f else 0.18f),
        highlightMatchText = baseScheme.primary,
    )

    val resolvedTypography = remember(
        isHacker,
        customFontConfig.regularPath,
        customFontConfig.mediumPath,
        customFontConfig.semiBoldPath,
        customFontConfig.boldPath,
        customFontConfig.isVariableWeight,
    ) {
        val customFamily = buildCustomFontFamily(customFontConfig)
        when {
            customFamily != null -> buildNexoTypography(customFamily)
            isHacker -> buildNexoTypography(JetBrainsMono)
            else -> NexoTypography
        }
    }

    CompositionLocalProvider(
        LocalNexoSpacing provides NexoSpacingTokens(),
        LocalReducedMotion provides reducedMotion,
        LocalNexoSurfaces provides surfaces,
        LocalNexoCategories provides categories,
        LocalNexoIconStyle provides iconStyle,
        LocalNexoIsHackerTheme provides isHacker,
        LocalHackerCursorEnabled provides hackerCursorEnabled,
    ) {
        MaterialTheme(
            colorScheme = baseScheme,
            typography = resolvedTypography,
            shapes = if (isHacker) NexoHackerShapes else NexoShapes,
            content = content,
        )
    }
}
