package io.luoijin.ruo.core.ui.theme

import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.luoijin.ruo.core.ui.R

@Immutable
data class RuoColors(
    val canvas: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val ink: Color,
    val onInk: Color,
    val inkSoft: Color,
    val inkFaint: Color,
    val hairline: Color,
    val scrim: Color,
    val error: Color,
    val codeBackground: Color,
    val isDark: Boolean,
)

val RuoLightColors = RuoColors(
    canvas = Color(0xFFF3F3F3),
    surface = Color(0xFFFFFFFF),
    surfaceMuted = Color(0xFFF1F1F1),
    ink = Color(0xFF111111),
    onInk = Color(0xFFFFFFFF),
    inkSoft = Color(0xFF5E5E5E),
    inkFaint = Color(0xFF8A8A8A),
    hairline = Color(0xFFE6E6E6),
    scrim = Color(0x52000000),
    error = Color(0xFFB3261E),
    codeBackground = Color(0xFFF1F1F1),
    isDark = false,
)

val RuoDarkColors = RuoColors(
    canvas = Color(0xFF000000),
    surface = Color(0xFF121212),
    surfaceMuted = Color(0xFF1C1C1C),
    ink = Color(0xFFF5F5F5),
    onInk = Color(0xFF000000),
    inkSoft = Color(0xFFA6A6A6),
    inkFaint = Color(0xFF6B6B6B),
    hairline = Color(0xFF262626),
    scrim = Color(0x99000000),
    error = Color(0xFFF2B8B5),
    codeBackground = Color(0xFF1C1C1C),
    isDark = true,
)

val PlusJakartaSansFamily = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
)

@Immutable
data class RuoTypography(
    val screenTitle: TextStyle,
    val heroTitle: TextStyle,
    val sectionTitle: TextStyle,
    val rowTitle: TextStyle,
    val bodyLarge: TextStyle,
    val body: TextStyle,
    val caption: TextStyle,
    val button: TextStyle,
    val chip: TextStyle,
    val overline: TextStyle,
    val code: TextStyle,
)

val DefaultRuoTypography = RuoTypography(
    screenTitle = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.2).sp,
    ),
    heroTitle = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.25).sp,
    ),
    sectionTitle = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp,
    ),
    rowTitle = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.1.sp,
    ),
    body = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    caption = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.2.sp,
    ),
    button = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    chip = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp,
    ),
    overline = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 1.6.sp,
    ),
    code = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    ),
)

@Immutable
data class RuoShapes(
    val card: Shape = RoundedCornerShape(24.dp),
    val drawer: Shape = RoundedCornerShape(topEnd = 32.dp, bottomEnd = 32.dp),
    val composer: Shape = RoundedCornerShape(28.dp),
    val sheet: Shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    val dialog: Shape = RoundedCornerShape(28.dp),
    val menu: Shape = RoundedCornerShape(18.dp),
    val codeBlock: Shape = RoundedCornerShape(16.dp),
    val userBubble: Shape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = 20.dp,
        bottomEnd = 6.dp,
    ),
    val pill: Shape = CircleShape,
)

@Immutable
data class RuoSpacing(
    val screenPadding: Dp = 16.dp,
    val cardPadding: Dp = 20.dp,
    val gap: Dp = 12.dp,
    val sectionGap: Dp = 24.dp,
    val minTouchTarget: Dp = 48.dp,
    val topBarButton: Dp = 44.dp,
)

@Immutable
data class RuoMotion(
    val reduceMotion: Boolean = false,
    val drawerMs: Int = 280,
    val sheetMs: Int = 250,
    val toggleMs: Int = 150,
    val pressMs: Int = 80,
    val screenEnterMs: Int = 280,
    val screenPopMs: Int = 240,
    val messageFadeMs: Int = 150,
) {
    fun duration(normalMs: Int): Int = if (reduceMotion) 80 else normalMs
}

val LocalRuoColors = staticCompositionLocalOf { RuoLightColors }
val LocalRuoTypography = staticCompositionLocalOf { DefaultRuoTypography }
val LocalRuoShapes = staticCompositionLocalOf { RuoShapes() }
val LocalRuoSpacing = staticCompositionLocalOf { RuoSpacing() }
val LocalRuoMotion = staticCompositionLocalOf { RuoMotion() }

object RuoTheme {
    val colors: RuoColors
        @Composable
        @ReadOnlyComposable
        get() = LocalRuoColors.current

    val typography: RuoTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalRuoTypography.current

    val shapes: RuoShapes
        @Composable
        @ReadOnlyComposable
        get() = LocalRuoShapes.current

    val spacing: RuoSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalRuoSpacing.current

    val motion: RuoMotion
        @Composable
        @ReadOnlyComposable
        get() = LocalRuoMotion.current
}

@Composable
fun RuoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) RuoDarkColors else RuoLightColors
    val typography = DefaultRuoTypography
    val shapes = RuoShapes()
    val spacing = RuoSpacing()
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
    val motion = remember(reduceMotion) { RuoMotion(reduceMotion = reduceMotion) }

    val materialScheme = if (darkTheme) {
        darkColorScheme(
            primary = colors.ink,
            onPrimary = colors.onInk,
            secondary = colors.inkSoft,
            onSecondary = colors.onInk,
            background = colors.canvas,
            onBackground = colors.ink,
            surface = colors.surface,
            onSurface = colors.ink,
            surfaceVariant = colors.surfaceMuted,
            onSurfaceVariant = colors.inkSoft,
            outline = colors.hairline,
            error = colors.error,
            onError = colors.onInk,
            scrim = colors.scrim,
        )
    } else {
        lightColorScheme(
            primary = colors.ink,
            onPrimary = colors.onInk,
            secondary = colors.inkSoft,
            onSecondary = colors.onInk,
            background = colors.canvas,
            onBackground = colors.ink,
            surface = colors.surface,
            onSurface = colors.ink,
            surfaceVariant = colors.surfaceMuted,
            onSurfaceVariant = colors.inkSoft,
            outline = colors.hairline,
            error = colors.error,
            onError = colors.onInk,
            scrim = colors.scrim,
        )
    }

    val materialTypography = Typography(
        headlineMedium = typography.screenTitle,
        headlineLarge = typography.heroTitle,
        titleLarge = typography.sectionTitle,
        titleMedium = typography.rowTitle,
        bodyLarge = typography.bodyLarge,
        bodyMedium = typography.body,
        bodySmall = typography.caption,
        labelLarge = typography.button,
        labelMedium = typography.chip,
        labelSmall = typography.overline,
    )

    val materialShapes = Shapes(
        small = RoundedCornerShape(16.dp),
        medium = RoundedCornerShape(24.dp),
        large = RoundedCornerShape(28.dp),
    )

    CompositionLocalProvider(
        LocalRuoColors provides colors,
        LocalRuoTypography provides typography,
        LocalRuoShapes provides shapes,
        LocalRuoSpacing provides spacing,
        LocalRuoMotion provides motion,
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = materialTypography,
            shapes = materialShapes,
            content = content,
        )
    }
}

@Composable
fun Modifier.ruoElevatedSurface(
    shape: Shape = RuoTheme.shapes.card,
    background: Color = RuoTheme.colors.surface,
): Modifier {
    val colors = RuoTheme.colors
    return if (colors.isDark) {
        this
            .background(color = background, shape = shape)
            .border(BorderStroke(1.dp, colors.hairline), shape = shape)
    } else {
        this
            .shadow(
                elevation = 3.dp,
                shape = shape,
                ambientColor = colors.ink.copy(alpha = 0.08f),
                spotColor = colors.ink.copy(alpha = 0.08f),
            )
            .background(color = background, shape = shape)
    }
}
