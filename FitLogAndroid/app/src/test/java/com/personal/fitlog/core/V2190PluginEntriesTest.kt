package com.personal.fitlog.core

import com.personal.fitlog.core.plugin.SduiScreen
import com.personal.fitlog.model.PluginPackage
import com.personal.fitlog.ui.plugins.PluginEntries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** V2.19.x: installed functional plugins must be discoverable & launchable outside the market (toolbox hub / 我的 / generic overlay). */
class V2190PluginEntriesTest {
    private fun pkg(id: String, kind: String, enabled: Boolean = true, sdui: SduiScreen? = null) = PluginPackage(
        id = id, name = "插件-$id", version = "1.0.0", author = "FitLog 官方", summary = "s-$id",
        kind = kind, enabled = enabled, sduiScreen = sdui
    )

    @Test
    fun installedRunnable_listsOnlyEnabledFullScreenPlugins_inStableUsageOrder() {
        val installed = listOf(
            pkg("calc_timer", "calculator"),
            pkg("recipe_pack", "recipe_pack"),
            pkg("cycle_tracker", "cycle_tracker"),
            pkg("habit_tracker", "habit_tracker", enabled = false),
            pkg("interval_timer", "interval_timer"),
            pkg("sdui_missing", "sdui_screen"),
            pkg("sdui_ok", "sdui_screen", sdui = SduiScreen(id = "s1", title = "自检")),
            pkg("recovery_pack", "recovery_pack"),
            pkg("plan_pack_x", "plan_pack"),
            pkg("home_card_x", "home_card")
        )
        val runnable = PluginEntries.installedRunnable(installed)
        assertEquals(
            listOf("cycle_tracker", "interval_timer", "recovery_pack", "recipe_pack", "sdui_ok"),
            runnable.map { it.id }
        )
        assertTrue(PluginEntries.canOpen(pkg("c", "cycle_tracker")))
        assertTrue(PluginEntries.canOpen(pkg("h", "habit_tracker")))
        assertTrue(PluginEntries.canOpen(pkg("t", "interval_timer")))
        assertTrue(PluginEntries.canOpen(pkg("r", "recipe_pack")))
        assertTrue(PluginEntries.canOpen(pkg("p", "recovery_pack")))
        assertTrue(PluginEntries.canOpen(pkg("s", "sdui_screen", sdui = SduiScreen(id = "x", title = "t"))))
        // SDUI plugin without a screen, calculators and data packs are not independently openable
        assertFalse(PluginEntries.canOpen(pkg("s0", "sdui_screen")))
        assertFalse(PluginEntries.canOpen(pkg("calc", "calculator")))
        assertFalse(PluginEntries.canOpen(pkg("plan", "plan_pack")))
        assertFalse(PluginEntries.canOpen(pkg("meal", "meal_preset_pack")))
        assertFalse(PluginEntries.canOpen(pkg("poster", "poster_theme")))
        assertFalse(PluginEntries.canOpen(pkg("prompt", "ai_prompt_pack")))
        assertFalse(PluginEntries.canOpen(pkg("theme", "theme_pack")))
        assertFalse(PluginEntries.canOpen(pkg("card", "home_card")))
        // disabled runnable plugin is excluded from the strip
        assertTrue(PluginEntries.installedRunnable(listOf(pkg("c", "cycle_tracker", enabled = false))).isEmpty())
    }
}
