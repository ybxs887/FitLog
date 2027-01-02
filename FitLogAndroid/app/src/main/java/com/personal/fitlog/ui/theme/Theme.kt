package com.personal.fitlog.ui.theme

import android.app.Activity
import android.view.ViewTreeObserver
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import kotlin.math.roundToInt

val FitGreen = Color(0xFF10B981)
val FitGreenDark = Color(0xFF059669)
val FitGreenSoft = Color(0xFFD1FAE5)
val FitAmber = Color(0xFFF59E0B)
val FitRed = Color(0xFFEF4444)
val FitBlue = Color(0xFF3B82F6)
val FitPurple = Color(0xFF7C3AED)
val HeroDark = Color(0xFF17191F)
val HeroDarkSoft = Color(0xFF262933)
// V2.26 semantic tokens (style guide C): info / warn / danger keep one meaning app-wide.
val FitInfo = Color(0xFF2563EB)
val FitWarn = Color(0xFFB45309)
val FitDanger = Color(0xFFC62828)

data class FitPalette(
    val id: String,
    val label: String,
    val desc: String,
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val accent: Color,
    val accentText: Color,
    val accentSoft: Color,
    val accentSoftText: Color,
    val heroBg: Color,
    val heroSoft: Color,
    val buttonBg: Color,
    val buttonText: Color
)

object FitPalettes {
    val map: Map<String, FitPalette> = listOf(
        FitPalette(
            // V2.26: restored as the default after user feedback ("之前的绿色主题更好看") — cool light gray paper, ink hero, emerald green.
            id = "cream", label = "极简白墨", desc = "干净浅灰底 · 墨黑主按钮 · 翡翠绿点缀",
            isDark = false,
            background = Color(0xFFF5F6F8), surface = Color(0xFFFFFFFF), surfaceAlt = Color(0xFFF1F3F6),
            onSurface = Color(0xFF17191F), onSurfaceVariant = Color(0xFF5F6675), outline = Color(0xFFE8EBF0),
            accent = Color(0xFF10B981), accentText = Color(0xFFFFFFFF), accentSoft = Color(0xFFE8F8F1), accentSoftText = Color(0xFF047857),
            heroBg = Color(0xFF17191F), heroSoft = Color(0xFF2A2D36), buttonBg = Color(0xFF181B22), buttonText = Color(0xFFFFFFFF)
        ),
        FitPalette(
            // V2.26: restored previous dark-green feel
            id = "dark", label = "暗夜荧光", desc = "纯黑灰阶 · 荧光绿点缀",
            isDark = true,
            background = Color(0xFF0D0F13), surface = Color(0xFF161920), surfaceAlt = Color(0xFF22262F),
            onSurface = Color(0xFFF4F5F7), onSurfaceVariant = Color(0xFF9AA1AE), outline = Color(0xFF2A2F3A),
            accent = Color(0xFF10B981), accentText = Color(0xFF042F22), accentSoft = Color(0xFF122E24), accentSoftText = Color(0xFF6EE7B7),
            heroBg = Color(0xFF122019), heroSoft = Color(0xFF1C332A), buttonBg = Color(0xFF10B981), buttonText = Color(0xFF032118)
        ),
        FitPalette(
            // V2.26: the warm-paper "Warm Ink Journal" palette from V2.25 stays available as an optional skin ("暖墨手帐").
            id = "warm", label = "暖墨手帐", desc = "暖白纸面 · 墨黑主按钮 · 松绿点缀",
            isDark = false,
            background = Color(0xFFF7F5F0), surface = Color(0xFFFFFFFF), surfaceAlt = Color(0xFFF1EEE8),
            onSurface = Color(0xFF1A1A18), onSurfaceVariant = Color(0xFF63625C), outline = Color(0xFFE7E2D8),
            accent = Color(0xFF0B7A5C), accentText = Color(0xFFFFFFFF), accentSoft = Color(0xFFE3F4EE), accentSoftText = Color(0xFF075E47),
            heroBg = Color(0xFF1B1D21), heroSoft = Color(0xFF2C3036), buttonBg = Color(0xFF1B1D21), buttonText = Color(0xFFFFFFFF)
        ),
        FitPalette(
            id = "orange", label = "活力暖橙", desc = "暖橘奶油底 · 橙红渐变大卡",
            isDark = false,
            background = Color(0xFFFFF1E0), surface = Color(0xFFFFFBF5), surfaceAlt = Color(0xFFFCE5CE),
            onSurface = Color(0xFF2B170B), onSurfaceVariant = Color(0xFF6E4A33), outline = Color(0xFFF5D5B8),
            accent = Color(0xFFE05A1A), accentText = Color(0xFFFFFFFF), accentSoft = Color(0xFFFDE2C8), accentSoftText = Color(0xFFB93806),
            heroBg = Color(0xFF9A2E05), heroSoft = Color(0xFFC2410C), buttonBg = Color(0xFFC2410C), buttonText = Color(0xFFFFFFFF)
        ),
        FitPalette(
            id = "ocean", label = "深海蓝调", desc = "清透海蓝底 · 海洋蓝渐变大卡",
            isDark = false,
            background = Color(0xFFE5F1FF), surface = Color(0xFFF7FBFF), surfaceAlt = Color(0xFFD4E7FF),
            onSurface = Color(0xFF0F2342), onSurfaceVariant = Color(0xFF415B7A), outline = Color(0xFFC6DEFA),
            accent = Color(0xFF0284C7), accentText = Color(0xFFFFFFFF), accentSoft = Color(0xFFD6E7FF), accentSoftText = Color(0xFF1D4ED8),
            heroBg = Color(0xFF0C3D91), heroSoft = Color(0xFF1D64D1), buttonBg = Color(0xFF1D4ED8), buttonText = Color(0xFFFFFFFF)
        ),
        FitPalette(
            id = "lavender", label = "紫藤雾面", desc = "薰衣草紫底 · 紫罗兰渐变大卡",
            isDark = false,
            background = Color(0xFFEFE7FF), surface = Color(0xFFFBF8FF), surfaceAlt = Color(0xFFE3D6FF),
            onSurface = Color(0xFF25153F), onSurfaceVariant = Color(0xFF5E4B7D), outline = Color(0xFFD8C7FA),
            accent = Color(0xFF7C3AED), accentText = Color(0xFFFFFFFF), accentSoft = Color(0xFFE7DBFF), accentSoftText = Color(0xFF5B21B6),
            heroBg = Color(0xFF4A1D96), heroSoft = Color(0xFF6D28D9), buttonBg = Color(0xFF6D28D9), buttonText = Color(0xFFFFFFFF)
        )
    ).associateBy { it.id }

    fun get(id: String): FitPalette = map[id] ?: map.getValue("cream")

    private fun parseHexSafe(hex: String, fallback: Color): Color {
        val h = hex.removePrefix("#").trim()
        if (h.length != 6) return fallback
        val r = h.substring(0, 2).toIntOrNull(16) ?: return fallback
        val g = h.substring(2, 4).toIntOrNull(16) ?: return fallback
        val b = h.substring(4, 6).toIntOrNull(16) ?: return fallback
        return Color(r / 255f, g / 255f, b / 255f, 1f)
    }

    private fun luminanceOf(hex: String): Double {
        val h = hex.removePrefix("#")
        if (h.length != 6) return 1.0
        fun lin(v: Double) = if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        val r = lin((h.substring(0, 2).toIntOrNull(16) ?: 255) / 255.0)
        val g = lin((h.substring(2, 4).toIntOrNull(16) ?: 255) / 255.0)
        val b = lin((h.substring(4, 6).toIntOrNull(16) ?: 255) / 255.0)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun colorToHex(c: Color): String = String.format(
        java.util.Locale.US, "#%02X%02X%02X",
        (c.red * 255f).roundToInt().coerceIn(0, 255),
        (c.green * 255f).roundToInt().coerceIn(0, 255),
        (c.blue * 255f).roundToInt().coerceIn(0, 255)
    )

    private fun paletteHex(p: FitPalette): Map<String, String> = mapOf(
        "background" to colorToHex(p.background), "surface" to colorToHex(p.surface), "surfaceAlt" to colorToHex(p.surfaceAlt),
        "onSurface" to colorToHex(p.onSurface), "onSurfaceVariant" to colorToHex(p.onSurfaceVariant), "outline" to colorToHex(p.outline),
        "accent" to colorToHex(p.accent), "accentText" to colorToHex(p.accentText), "accentSoft" to colorToHex(p.accentSoft),
        "accentSoftText" to colorToHex(p.accentSoftText), "heroBg" to colorToHex(p.heroBg), "heroSoft" to colorToHex(p.heroSoft),
        "buttonBg" to colorToHex(p.buttonBg), "buttonText" to colorToHex(p.buttonText)
    )

    /** V2.27: whitelist + contrast fallback applied before a plugin theme is turned into a FitPalette. */
    fun sanitizePluginTheme(theme: com.personal.fitlog.model.PluginPackage): com.personal.fitlog.core.plugin.ThemeSanitizeResult {
        val raw = theme.themeColors
        val rawBg = raw["background"]?.takeIf { com.personal.fitlog.core.plugin.PluginThemeSanitizer.isHexColor(it) } ?: "#F5F6F8"
        val isDark = com.personal.fitlog.core.plugin.PluginThemeSanitizer.luminance(rawBg) < 0.25
        val base = get(if (isDark) "dark" else "cream")
        return com.personal.fitlog.core.plugin.PluginThemeSanitizer.sanitize(raw, paletteHex(base))
    }

    fun fromPluginTheme(theme: com.personal.fitlog.model.PluginPackage): FitPalette {
        val raw = theme.themeColors
        val rawBg = raw["background"]?.takeIf { com.personal.fitlog.core.plugin.PluginThemeSanitizer.isHexColor(it) } ?: "#F5F6F8"
        val isDark = com.personal.fitlog.core.plugin.PluginThemeSanitizer.luminance(rawBg) < 0.25
        val base = get(if (isDark) "dark" else "cream")
        // V2.27: runtime safety net — malformed or low-contrast tokens fall back to the curated base palette.
        val m = sanitizePluginTheme(theme).colors
        return FitPalette(
            id = "plugin:" + theme.id,
            label = theme.name.take(8),
            desc = theme.summary.take(14).ifBlank { "插件主题皮肤" },
            isDark = isDark,
            background = parseHexSafe(m["background"] ?: "", base.background),
            surface = parseHexSafe(m["surface"] ?: "", base.surface),
            surfaceAlt = parseHexSafe(m["surfaceAlt"] ?: "", base.surfaceAlt),
            onSurface = parseHexSafe(m["onSurface"] ?: "", base.onSurface),
            onSurfaceVariant = parseHexSafe(m["onSurfaceVariant"] ?: "", base.onSurfaceVariant),
            outline = parseHexSafe(m["outline"] ?: "", base.outline),
            accent = parseHexSafe(m["accent"] ?: "", base.accent),
            accentText = parseHexSafe(m["accentText"] ?: "", base.accentText),
            accentSoft = parseHexSafe(m["accentSoft"] ?: "", base.accentSoft),
            accentSoftText = parseHexSafe(m["accentSoftText"] ?: "", base.accentSoftText),
            heroBg = parseHexSafe(m["heroBg"] ?: "", base.heroBg),
            heroSoft = parseHexSafe(m["heroSoft"] ?: "", base.heroSoft),
            buttonBg = parseHexSafe(m["buttonBg"] ?: "", base.buttonBg),
            buttonText = parseHexSafe(m["buttonText"] ?: "", base.buttonText)
        )
    }
}

/** V2.29 motion tokens (style guide §C): state 140–180ms, page 240ms with FastOutSlowIn; Compose honours system animator scale. */
object FitMotion {
    const val FAST_MS = 140
    const val STATE_MS = 180
    const val PAGE_MS = 240
    val EASE = androidx.compose.animation.core.FastOutSlowInEasing
}

val LocalFitPalette = staticCompositionLocalOf { FitPalettes.get("cream") }

private val FitTypography = Typography(
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.Normal, lineHeight = 19.sp),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp),
    labelMedium = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp),
    labelSmall = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.Medium, lineHeight = 14.sp)
)

private val FitShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun FitLogTheme(themeSkin: String = "cream", pluginTheme: com.personal.fitlog.model.PluginPackage? = null, content: @Composable () -> Unit) {
    val palette = if (pluginTheme != null) FitPalettes.fromPluginTheme(pluginTheme) else FitPalettes.get(themeSkin)
    val context = LocalContext.current
    val view = LocalView.current

    val window = (context as? Activity)?.window
    val applySystemBars: () -> Unit = remember(palette, window, view) {
        {
            if (window != null) {
                window.statusBarColor = Color.Transparent.toArgb()
                window.navigationBarColor = palette.surface.toArgb()
                val ctrl = WindowCompat.getInsetsController(window, view)
                ctrl.isAppearanceLightStatusBars = !palette.isDark
                ctrl.isAppearanceLightNavigationBars = !palette.isDark
            }
        }
    }

    SideEffect { applySystemBars() }

    // Re-apply bar icon appearance when returning from SAF / camera / external apps (Compose SideEffect won't re-run on focus regain).
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(palette.isDark, lifecycleOwner, view) {
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) applySystemBars()
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus) view.post { applySystemBars() }
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
        }
    }

    CompositionLocalProvider(LocalFitPalette provides palette) {
        val colorScheme = if (palette.isDark) {
            darkColorScheme(
                primary = palette.buttonBg, onPrimary = palette.buttonText,
                primaryContainer = palette.accentSoft, onPrimaryContainer = palette.accentSoftText,
                secondaryContainer = palette.surfaceAlt, onSecondaryContainer = palette.onSurface,
                background = palette.background, onBackground = palette.onSurface,
                surface = palette.surface, onSurface = palette.onSurface,
                surfaceVariant = palette.surfaceAlt, onSurfaceVariant = palette.onSurfaceVariant,
                outline = palette.outline, outlineVariant = palette.outline,
                surfaceContainer = palette.surface, surfaceContainerLow = palette.surface,
                surfaceContainerHigh = palette.surface, surfaceContainerHighest = palette.surfaceAlt
            )
        } else {
            lightColorScheme(
                primary = palette.buttonBg, onPrimary = palette.buttonText,
                primaryContainer = palette.accentSoft, onPrimaryContainer = palette.accentSoftText,
                secondaryContainer = palette.surfaceAlt, onSecondaryContainer = palette.onSurface,
                background = palette.background, onBackground = palette.onSurface,
                surface = palette.surface, onSurface = palette.onSurface,
                surfaceVariant = palette.surfaceAlt, onSurfaceVariant = palette.onSurfaceVariant,
                outline = palette.outline, outlineVariant = palette.outline,
                surfaceContainer = palette.surface, surfaceContainerLow = palette.surface,
                surfaceContainerHigh = palette.surface, surfaceContainerHighest = palette.surfaceAlt
            )
        }
        MaterialTheme(colorScheme = colorScheme, typography = FitTypography, shapes = FitShapes, content = content)
    }
}
