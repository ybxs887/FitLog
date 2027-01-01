package com.personal.fitlog.core

import com.personal.fitlog.model.MealPreset

/** 饮食页「搭配库」纯逻辑：搜索 + 餐次筛选 + 首屏快捷条裁剪（便于 JVM 单测与 UI 复用）。 */
object MealPresetFilter {
    const val QUICK_STRIP_LIMIT = 4

    fun filter(
        presets: List<MealPreset>,
        query: String,
        slotId: String = "all",
        slotLabel: (String) -> String = { it }
    ): List<MealPreset> {
        val q = query.trim().lowercase()
        return presets.filter { p ->
            (slotId == "all" || p.slotId == slotId) &&
                (q.isEmpty() || p.name.lowercase().contains(q) || slotLabel(p.slotId).lowercase().contains(q))
        }
    }

    fun quickStrip(presets: List<MealPreset>, limit: Int = QUICK_STRIP_LIMIT): List<MealPreset> =
        if (limit <= 0) emptyList() else presets.take(limit)
}
