package com.personal.fitlog.core.plugin

import kotlin.math.pow
import kotlin.math.roundToInt

data class ThemeSanitizeResult(
    val colors: Map<String, String>,
    /** Tokens that were invalid or failed contrast and were adjusted / reverted to the base palette. */
    val fallbacks: List<String>
)

/**
 * V2.27.0: runtime safety net for plugin interface themes (`kind = "theme_pack"`).
 *
 * Style guide (UI_UX_DESIGN_REVIEW_AND_STYLE_GUIDE_2027-01.md §C): plugin skins may only override the whitelisted
 * cosmetic palette tokens (REQUIRED_THEME_KEYS); semantic colors (info/warn/danger), chart series and coach notes are
 * global tokens and can never be touched by a plugin. On top of install-time validation, this sanitizer re-checks
 * every loaded theme and falls back token-by-token to the base palette (or an auto-contrast text color) whenever a
 * value is malformed or a foreground/background pair falls below the readability floor.
 */
object PluginThemeSanitizer {
    // Whitelist of tokens a theme_pack may set. Anything else in themeColors is ignored.
    val WHITELIST: List<String> = listOf(
        "background", "surface", "surfaceAlt", "onSurface", "onSurfaceVariant", "outline",
        "accent", "accentText", "accentSoft", "accentSoftText",
        "heroBg", "heroSoft", "buttonBg", "buttonText"
    )

    private val COLOR_RE = Regex("^#[0-9A-Fa-f]{6}$")

    // Foreground/background pairs with the minimum contrast ratio required for readable small text.
    private val PAIRS: List<Triple<String, String, Double>> = listOf(
        Triple("onSurface", "surface", 4.0),
        Triple("onSurface", "background", 4.0),
        Triple("onSurfaceVariant", "surface", 3.0),
        Triple("onSurfaceVariant", "background", 3.0),
        Triple("buttonText", "buttonBg", 3.0),
        Triple("accentSoftText", "accentSoft", 3.0),
        Triple("accentText", "accent", 3.0)
    )

    private val HERO_TEXT = "#FFFFFF"
    private val HERO_MIN_RATIO = 4.5

    fun isHexColor(v: String?): Boolean = v != null && COLOR_RE.matches(v.trim())

    fun luminance(hex: String): Double {
        val h = hex.removePrefix("#")
        fun lin(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        val r = lin(h.substring(0, 2).toInt(16))
        val g = lin(h.substring(2, 4).toInt(16))
        val b = lin(h.substring(4, 6).toInt(16))
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    fun contrast(a: String, b: String): Double {
        val la = luminance(a.trim())
        val lb = luminance(b.trim())
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun bestTextOn(bg: String): Pair<String, Double> {
        val white = contrast("#FFFFFF", bg)
        val ink = contrast("#111111", bg)
        return if (ink > white) "#111111" to ink else "#FFFFFF" to white
    }

    private fun normalizeHex(v: String): String = "#" + v.trim().removePrefix("#").uppercase()

    /**
     * @param raw themeColors supplied by the plugin (possibly malformed or low-contrast)
     * @param baseHex base palette tokens as #RRGGBB (cream or dark depending on the plugin background luminance)
     */
    fun sanitize(raw: Map<String, String>, baseHex: Map<String, String>): ThemeSanitizeResult {
        require(WHITELIST.all { baseHex[it] != null }) { "base palette must define all whitelisted theme tokens" }
        val out = LinkedHashMap<String, String>()
        for (k in WHITELIST) out[k] = normalizeHex(baseHex[k]!!)
        val fallbacks = LinkedHashSet<String>()

        // 1) whitelist + format check
        for (k in WHITELIST) {
            val v = raw[k] ?: continue
            if (isHexColor(v)) out[k] = normalizeHex(v) else fallbacks.add(k)
        }

        // 2) per-pair contrast floor with auto-contrast text, then base fallback
        for ((fg, bg, minR) in PAIRS) {
            val fgHex = out[fg]!!
            val bgHex = out[bg]!!
            if (contrast(fgHex, bgHex) >= minR) continue
            // 1) revert foreground to the curated base foreground if that is readable on the plugin background
            val baseFg = normalizeHex(baseHex[fg]!!)
            val baseBg = normalizeHex(baseHex[bg]!!)
            if (contrast(baseFg, bgHex) >= minR) {
                out[fg] = baseFg
                fallbacks.add(fg)
                continue
            }
            // 2) otherwise pick a readable auto-contrast text color on the plugin background
            val (autoText, autoRatio) = bestTextOn(bgHex)
            if (autoRatio >= minR && autoRatio > contrast(baseFg, bgHex)) {
                out[fg] = autoText
                fallbacks.add(fg)
                continue
            }
            // 3) last resort: revert the whole pair to the curated base palette
            out[fg] = baseFg
            out[bg] = baseBg
            fallbacks.add(fg)
        }

        // 3) white headline text on the dark hero card must stay readable
        if (contrast(HERO_TEXT, out["heroBg"]!!) < HERO_MIN_RATIO) {
            out["heroBg"] = normalizeHex(baseHex["heroBg"]!!)
            out["heroSoft"] = normalizeHex(baseHex["heroSoft"]!!)
            fallbacks.add("heroBg")
        }
        return ThemeSanitizeResult(out, fallbacks.toList())
    }

    /** Convenience for tests / diagnostics: check a set of colors and return the failing pair names. */
    fun failingPairs(colors: Map<String, String>): List<String> {
        val res = mutableListOf<String>()
        for ((fg, bg, minR) in PAIRS) {
            if (colors[fg] == null || colors[bg] == null) { res.add("$fg/$bg"); continue }
            if (!isHexColor(colors[fg]) || !isHexColor(colors[bg])) { res.add("$fg/$bg"); continue }
            if (contrast(colors[fg]!!, colors[bg]!!) < minR) res.add("$fg/$bg")
        }
        val hero = colors["heroBg"]
        if (hero == null || !isHexColor(hero) || contrast(HERO_TEXT, hero) < HERO_MIN_RATIO) res.add("heroBg")
        return res
    }

    /** Format helper: #RRGGBB for a 0..255 channel triple. */
    fun hex(r: Int, g: Int, b: Int): String = String.format("#%02X%02X%02X", r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))

    fun channel(v: Float): Int = (v.coerceIn(0f, 1f) * 255f).roundToInt()
}
