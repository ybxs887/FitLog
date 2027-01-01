package com.personal.fitlog.ai

import org.junit.Assert.*
import org.junit.Test

class MealJsonRepairTest {

    // Exact truncated payload from user screenshot #2 (ends right after "warnings":[...] with NO final '}' and NO advice field)
    private val realShot2Truncated = """{"name":"日式定食：拌饭+寿司+牛肉豆腐锅","kcal":855,"proteinG":45,"carbG":87,"fatG":35,"score":72,"items":[{"food":"杂粮米饭","portion":"约170g","kcal":195},{"food":"菌菇肉末浇头（含玉米）","portion":"约40g","kcal":70},{"food":"溏心蛋","portion":"半颗约25g","kcal":35},{"food":"寿司（炙烤鱼/虾类）","portion":"约4贯 130g","kcal":190},{"food":"玉子烧","portion":"约70g","kcal":105},{"food":"生菜小钵（带酱汁）","portion":"约50g","kcal":45},{"food":"牛肉豆腐锅物（含菌菇蔬菜）","portion":"约200g","kcal":195},{"food":"烤虾","portion":"1只约15g","kcal":20}],"tags":["含主食","含蔬菜","蛋白质来源多样"],"warnings":["锅物与寿司酱汁钠偏高","油脂中等偏高"]"""

    // Exact truncated payload from user screenshot #3 (also ends after warnings array with missing final '}')
    private val realShot3Truncated = """{"name":"韩式肥牛年糕火锅","kcal":775,"proteinG":45,"carbG":36,"fatG":49,"score":64,"items":[{"food":"肥牛片","portion":"约120g","kcal":300},{"food":"油豆腐泡/鱼豆腐","portion":"约90g","kcal":200},{"food":"年糕片","portion":"约50g","kcal":115},{"food":"汤底油脂及调味","portion":"约1份","kcal":70},{"food":"香菇","portion":"约50g","kcal":15},{"food":"金针菇","portion":"约50g","kcal":15},{"food":"绿叶菜/胡萝卜/大葱","portion":"约100g","kcal":25},{"food":"蛋皮","portion":"约半个蛋","kcal":35}],"tags":["含肉蛋豆制品","含蔬菜"],"warnings":["油脂偏高，油豆腐和肥牛吸油吸汤","汤底钠含量高，建议别喝汤","年糕量不多，主食略偏少"]"""

    @Test
    fun realUserTruncation_shot2_recoversAllDishesTagsAndWarnings() {
        val res = AiClient().parseMealJson(realShot2Truncated)
        assertEquals("日式定食：拌饭+寿司+牛肉豆腐锅", res.name)
        assertEquals(8, res.items.size)
        assertEquals(72, res.score)
        assertTrue(res.items.any { it.food == "烤虾" && it.kcal == 20 })
        assertTrue(res.tags.contains("蛋白质来源多样"))
        assertTrue(res.warnings.any { it.contains("锅物与寿司酱汁钠偏高") })
        assertTrue(res.warnings.any { it.contains("油脂中等偏高") })
        assertEquals("items sum must equal reconciled kcal", res.items.sumOf { it.kcal }, res.kcal.roundToIntExact())
    }

    @Test
    fun realUserTruncation_shot3_recoversAll8ItemsAndWarnings() {
        val res = MealJsonRepair.parseMealTolerant(realShot3Truncated)
        assertEquals("韩式肥牛年糕火锅", res.name)
        assertEquals(8, res.items.size)
        assertEquals(64, res.score)
        assertTrue(res.items.any { it.food == "肥牛片" && it.kcal == 300 })
        assertTrue(res.items.any { it.food == "蛋皮" && it.kcal == 35 })
        assertTrue(res.warnings.any { it.contains("汤底钠含量高") })
        assertTrue(res.warnings.any { it.contains("油脂偏高") })
        assertEquals(res.items.sumOf { it.kcal }, res.kcal.roundToIntExact())
    }

    private fun Double.roundToIntExact(): Int = kotlin.math.round(this).toInt()

    @Test
    fun truncatedMidAdviceString_closesStringAndObject() {
        val raw = """{"name":"牛肉面","kcal":620,"proteinG":30,"carbG":75,"fatG":20,"score":75,"items":[{"food":"牛肉面","portion":"1碗约450g","kcal":620}],"tags":["含主食"],"warnings":[],"advice":"这餐碳水充足，建议再搭配一份绿叶蔬菜补充纤"""
        val res = AiClient().parseMealJson(raw)
        assertEquals(1, res.items.size)
        assertEquals("牛肉面", res.items[0].food)
        assertEquals(620, res.kcal.toInt())
    }

    @Test
    fun truncatedAfterDanglingCommaOrHalfKey_rollsBackCleanlyAndKeepsItems() {
        val raw1 = """{"name":"鸡胸肉沙拉","kcal":380,"proteinG":40,"carbG":20,"fatG":12,"score":82,"items":[{"food":"鸡胸肉","portion":"150g","kcal":180},{"food":"生菜","portion":"150g","kcal":30}],"tags":["高蛋白"],"warnings":["油脂适中"],"adv"""
        val r1 = AiClient().parseMealJson(raw1)
        assertEquals(2, r1.items.size)
        assertTrue(r1.tags.contains("高蛋白"))

        val raw2 = """{"name":"鸡胸肉沙拉","kcal":380,"proteinG":40,"carbG":20,"fatG":12,"score":82,"items":[{"food":"鸡胸肉","portion":"150g","kcal":180}],"tags":["高蛋白"],"warnings":["油脂适中"],"advice":"""
        val r2 = AiClient().parseMealJson(raw2)
        assertEquals(1, r2.items.size)
        assertTrue(r2.warnings.any { it.contains("油脂适中") })
    }

    @Test
    fun brokenInsideItems_salvagesOnlyCompleteItemsWithoutInflatingTheirCalories() {
        // Top-level kcal=900 (full meal), but only 2 complete items (150+180=330 kcal) survived before cut
        val raw = """{"name":"双拼盖饭","kcal":900,"proteinG":50,"carbG":100,"fatG":30,"score":70,"items":[{"food":"米饭","portion":"150g","kcal":170},{"food":"鸡腿","portion":"100g","kcal":180},{"food":"西兰花","por"""
        val res = MealJsonRepair.parseMealTolerant(raw)
        assertTrue("Must salvage complete items, got ${res.items.size}", res.items.isNotEmpty())
        // Must NOT scale 170+180 up to 900 — partial items should anchor on their real sum (~350 kcal)
        assertTrue("Partial items kcal must be near real sum not full-meal 900, got ${res.kcal}", res.kcal in 300.0..420.0)
        assertTrue(res.warnings.any { it.contains("部分") || it.contains("修复") || it.contains("自动") })
    }

    @Test
    fun unclosedMarkdownFenceAndNoiseBrackets_extractsObjectCleanly() {
        val raw = "分析结果如下（参考[1]文献）：\n```json\n" + realShot2Truncated + "\n"
        val res = AiClient().parseMealJson(raw)
        assertEquals(8, res.items.size)
        assertEquals("日式定食：拌饭+寿司+牛肉豆腐锅", res.name)
    }

    @Test
    fun completeNormalJson_parsesWithoutAddingRepairWarning() {
        val raw = """{"name":"牛奶燕麦","kcal":400,"proteinG":20,"carbG":55,"fatG":10,"score":85,"items":[{"food":"燕麦","portion":"60g","kcal":220},{"food":"牛奶","portion":"250ml","kcal":150}],"tags":["快手早餐"],"warnings":["加一份水果更好"],"advice":"营养均衡"}"""
        val res = AiClient().parseMealJson(raw)
        assertEquals(2, res.items.size)
        assertFalse(res.warnings.any { it.contains("不完整") || it.contains("修复") })
        assertEquals("营养均衡", res.advice)
    }

    @Test
    fun garbageInput_throwsFriendlyChineseWithoutRawJsonOrUnterminated() {
        try {
            AiClient().parseMealJson("服务繁忙，请稍后再试 [500]")
            fail("Expected IllegalStateException on garbage input")
        } catch (e: IllegalStateException) {
            val m = e.message.orEmpty()
            assertFalse(m.contains("Unterminated"))
            assertFalse(m.contains("character"))
            assertFalse(m.contains("org.json"))
            assertTrue(m.isNotBlank())
        }
    }

    @Test
    fun friendlyError_neverShowsRawJsonOrEnglishStack() {
        val ugly = """Unterminated object at character 540 of {"name":"日式定食","items":[{"food":"米饭"}]}"""
        val clean1 = MealJsonRepair.friendlyError(ugly)
        assertFalse(clean1.contains("Unterminated"))
        assertFalse(clean1.contains("{"))
        assertTrue(clean1.contains("重试"))

        assertTrue(MealJsonRepair.friendlyError("AI 接口 HTTP 401（API Key 无效、过期或无权限）").contains("Key"))
        assertTrue(MealJsonRepair.friendlyError("AI 接口 HTTP 429（触发限流）").contains("限流"))
        assertTrue(MealJsonRepair.friendlyError("AI 接口 HTTP 503（模型服务器繁忙）").contains("服务器"))
        assertTrue(MealJsonRepair.friendlyError("timeout").contains("超时") || MealJsonRepair.friendlyError("Read timed out").contains("超时"))
    }
}
