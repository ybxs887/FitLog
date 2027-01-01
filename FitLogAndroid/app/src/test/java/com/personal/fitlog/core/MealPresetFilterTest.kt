package com.personal.fitlog.core

import com.personal.fitlog.model.MealPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MealPresetFilterTest {
    private val presets = listOf(
        MealPreset(id = "p1", slotId = "breakfast", name = "水煮蛋 + 牛奶", kcal = 220.0, proteinG = 18.0),
        MealPreset(id = "p2", slotId = "lunch", name = "鸡胸肉糙米饭", kcal = 520.0, proteinG = 42.0),
        MealPreset(id = "p3", slotId = "preworkout", name = "香蕉 + 酸奶", kcal = 180.0, proteinG = 6.0),
        MealPreset(id = "p4", slotId = "dinner", name = "清蒸鱼 + 西兰花", kcal = 380.0, proteinG = 35.0),
        MealPreset(id = "p5", slotId = "lunch", name = "牛肉荞麦面", kcal = 560.0, proteinG = 38.0),
        MealPreset(id = "p6", slotId = "breakfast", name = "燕麦牛奶杯", kcal = 260.0, proteinG = 12.0)
    )

    @Test fun filter_emptyQueryAndAllSlots_returnsAllInOrder() {
        val r = MealPresetFilter.filter(presets, query = "  ", slotId = "all")
        assertEquals(presets.map { it.id }, r.map { it.id })
    }

    @Test fun filter_queryMatchesName_caseInsensitiveAndTrimmed() {
        val r = MealPresetFilter.filter(presets, query = " 荞麦 ", slotId = "all")
        assertEquals(listOf("p5"), r.map { it.id })
    }

    @Test fun filter_slotOnly_limitsToSlot() {
        val r = MealPresetFilter.filter(presets, query = "", slotId = "lunch")
        assertEquals(listOf("p2", "p5"), r.map { it.id })
    }

    @Test fun filter_queryMatchesSlotLabel_whenSlotIdGiven() {
        val labels = mapOf("breakfast" to "早餐", "lunch" to "午餐", "preworkout" to "练前", "dinner" to "晚餐")
        val r = MealPresetFilter.filter(presets, query = "早餐", slotId = "all") { labels[it] ?: it }
        assertEquals(listOf("p1", "p6"), r.map { it.id })
    }

    @Test fun filter_combinedSlotAndQuery_noMatchReturnsEmpty() {
        val r = MealPresetFilter.filter(presets, query = "鸡胸肉", slotId = "dinner")
        assertTrue(r.isEmpty())
    }

    @Test fun filter_unknownSlot_returnsEmpty() {
        assertTrue(MealPresetFilter.filter(presets, query = "", slotId = "midnight").isEmpty())
    }

    @Test fun quickStrip_defaultLimitFour_andHandlesSmallOrInvalidLimit() {
        assertEquals(listOf("p1", "p2", "p3", "p4"), MealPresetFilter.quickStrip(presets).map { it.id })
        assertEquals(listOf("p1", "p2"), MealPresetFilter.quickStrip(presets, limit = 2).map { it.id })
        assertEquals(presets.take(3).map { it.id }, MealPresetFilter.quickStrip(presets.take(3), limit = 4).map { it.id })
        assertTrue(MealPresetFilter.quickStrip(presets, limit = 0).isEmpty())
        assertTrue(MealPresetFilter.quickStrip(presets, limit = -1).isEmpty())
    }
}
