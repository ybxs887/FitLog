package com.personal.fitlog.core

import com.personal.fitlog.core.plugin.BuiltinMarket
import com.personal.fitlog.core.plugin.PluginThemeSanitizer
import com.personal.fitlog.ui.theme.FitPalette
import com.personal.fitlog.ui.theme.FitPalettes
import org.junit.Assert.*
import org.junit.Test

class V2270PluginThemeSanitizerTest {
    private val baseLight = mapOf(
        "background" to "#F5F6F8", "surface" to "#FFFFFF", "surfaceAlt" to "#F1F3F6",
        "onSurface" to "#17191F", "onSurfaceVariant" to "#5F6675", "outline" to "#E8EBF0",
        "accent" to "#10B981", "accentText" to "#FFFFFF", "accentSoft" to "#E8F8F1", "accentSoftText" to "#047857",
        "heroBg" to "#17191F", "heroSoft" to "#2A2D36", "buttonBg" to "#181B22", "buttonText" to "#FFFFFF"
    )

    @Test
    fun whitelist_acceptsOnlyKnownCosmeticTokens_andRejectsMalformedValues() {
        val raw = mapOf(
            "surface" to "#FFFFFF", "onSurface" to "#111111",
            "semanticDanger" to "#FF0000",          // not whitelisted → ignored
            "accent" to "not-a-color",              // malformed → fallback
            "background" to "#F5F6F8"
        )
        val res = PluginThemeSanitizer.sanitize(raw, baseLight)
        assertTrue(res.colors.keys.all { it in PluginThemeSanitizer.WHITELIST })
        assertFalse(res.colors.containsKey("semanticDanger"))
        assertEquals("#10B981", res.colors["accent"]) // base kept after malformed value
        assertTrue("accent" in res.fallbacks)
        assertEquals("#111111", res.colors["onSurface"])
    }

    @Test
    fun lowContrastWhiteOnWhite_isRevertedToReadableBaseTokens() {
        val raw = baseLight.toMutableMap()
        raw["surface"] = "#FFFFFF"
        raw["onSurface"] = "#FFFFFF"      // white on white → fails 4.0
        raw["onSurfaceVariant"] = "#FAFAFA" // nearly white → fails 3.0
        val res = PluginThemeSanitizer.sanitize(raw, baseLight)
        assertEquals("#17191F", res.colors["onSurface"])
        assertEquals("#5F6675", res.colors["onSurfaceVariant"])
        assertTrue(res.fallbacks.containsAll(listOf("onSurface", "onSurfaceVariant")))
        assertTrue(PluginThemeSanitizer.failingPairs(res.colors).isEmpty())
    }

    @Test
    fun lowContrastButtonAndAccent_pickAutoContrastTextOrFallback() {
        val raw = baseLight.toMutableMap()
        raw["buttonBg"] = "#F8FAFC"
        raw["buttonText"] = "#FFFFFF" // white on near-white
        val res = PluginThemeSanitizer.sanitize(raw, baseLight)
        val ratio = PluginThemeSanitizer.contrast(res.colors["buttonText"]!!, res.colors["buttonBg"]!!)
        assertTrue("button text must reach >= 3.0, got $ratio", ratio >= 3.0)
        assertTrue("buttonText" in res.fallbacks)

        val raw2 = baseLight.toMutableMap()
        raw2["accent"] = "#EFF6FF" // very bright accent; white accentText fails
        raw2["accentText"] = "#FFFFFF"
        val res2 = PluginThemeSanitizer.sanitize(raw2, baseLight)
        assertTrue(PluginThemeSanitizer.contrast(res2.colors["accentText"]!!, res2.colors["accent"]!!) >= 3.0)
    }

    @Test
    fun lightHeroBackground_fallsBackToDarkBaseHero() {
        val raw = baseLight.toMutableMap()
        raw["heroBg"] = "#FAFAFA"  // white headline text would be invisible (ratio < 4.5)
        raw["heroSoft"] = "#FFFFFF"
        val res = PluginThemeSanitizer.sanitize(raw, baseLight)
        assertEquals("#17191F", res.colors["heroBg"])
        assertEquals("#2A2D36", res.colors["heroSoft"])
        assertTrue("heroBg" in res.fallbacks)
        assertTrue(PluginThemeSanitizer.contrast("#FFFFFF", res.colors["heroBg"]!!) >= 4.5)
    }

    @Test
    fun allBuiltinThemePacks_passSanitizerWithZeroFallbacks_andProduceSafePalette() {
        val themes = BuiltinMarket.all.filter { it.kind == "theme_pack" }
        assertTrue(themes.isNotEmpty())
        for (t in themes) {
            val res = FitPalettes.sanitizePluginTheme(t)
            assertTrue("Built-in theme ${t.id} unexpectedly fell back: ${res.fallbacks}", res.fallbacks.isEmpty())
            val pal: FitPalette = FitPalettes.fromPluginTheme(t)
            assertTrue(pal.id.startsWith("plugin:"))
            assertTrue(pal.background != pal.onSurface)
        }
    }

    @Test
    fun fromPluginTheme_neverThrows_onHostileThemeAndFallsBackToBase() {
        val bad = BuiltinMarket.all.first { it.kind == "theme_pack" }.copy(
            id = "theme_hostile",
            themeColors = mapOf(
                "background" to "#FFFFFF", "surface" to "#FFFFFF", "onSurface" to "#FFFFFF",
                "accent" to "#FFFF00", "accentText" to "#FFFF00", "heroBg" to "#FFFFFF", "buttonBg" to "#FFFFFF", "buttonText" to "#FFFFFF"
            )
        )
        val pal = FitPalettes.fromPluginTheme(bad)
        assertFalse(pal.isDark)
        assertEquals("#17191F", "#" + String.format("%02X%02X%02X", (pal.onSurface.red * 255).toInt(), (pal.onSurface.green * 255).toInt(), (pal.onSurface.blue * 255).toInt()))
        val heroLum = PluginThemeSanitizer.contrast("#FFFFFF", "#" + String.format("%02X%02X%02X", (pal.heroBg.red * 255).toInt(), (pal.heroBg.green * 255).toInt(), (pal.heroBg.blue * 255).toInt()))
        assertTrue("hero headline must remain readable, got $heroLum", heroLum >= 4.5)
    }
}
