package com.personal.fitlog.ai

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * Pure-JVM defensive parser & error formatter for meal analysis AI responses.
 *
 * Real-world failure seen on user devices:
 *   The vision model correctly identified all 8 dishes, tags and warnings, but its output stopped right
 *   after `"warnings":[...]` without `"advice"` and without the final `}` -> `Unterminated object at character 540 ...`.
 *   Throwing raw org.json errors made the user think recognition failed and dumped a full screen of raw JSON on screen.
 *
 * Strategy (never leaks raw JSON or English parser stack messages to the user):
 *   Level A: standard balanced extraction + JSONObject (normal path).
 *   Level B: state-machine bracket completion at the end OR at safe token boundaries (rollback trailing dangling comma/colon/half key),
 *            keeping every complete item that has food + kcal.
 *   Level C: regex/brace-block salvage of fully closed item objects `{...}` if the outer structure is too damaged,
 *            recomputing kcal from the salvaged items (never inflating partial items up to a full-meal kcal figure!) and warning user honestly.
 *   Level D: friendly Chinese IllegalStateException for SmartFoodAnalyzer's 1 automatic retry; UI errors pass through friendlyError().
 */
object MealJsonRepair {

    private const val REPAIR_NOTE = "模型回复末尾不完整已自动修复，请核对一下分量"
    private const val PARTIAL_NOTE = "已自动抢救出部分菜品（可能有遗漏），请核对分量或补充文字重算"

    fun parseMealTolerant(raw: String): MealAnalysis {
        if (raw.isBlank()) throw IllegalStateException("模型这次返回了空内容。请点击「开始智能识菜」重试一次（照片已保留）。")

        val candidates = candidateJsonStrings(raw)
        // Count dish keys in the ORIGINAL reply: a safe-cut rollback may drop a half-written trailing dish from the
        // repaired JSON, so the candidate alone cannot tell us whether any dish was lost.
        val origFoodKeys = Regex("\"food\"\\s*:").findAll(raw).count()
        // Level A: direct parse (fast path, zero modification)
        for (cand in candidates) {
            runCatching {
                val obj = JSONObject(cand)
                if (looksLikeMealObject(obj)) return buildFromObject(obj, origFoodKeys = origFoodKeys, extraWarning = null)
            }
        }

        // Level B: balanced completion with minimal rollback at safe token boundaries.
        // IMPORTANT: pick the candidate that preserves the MOST information (items + tags + warnings + advice),
        // rather than returning the first parseable one (which could be a fragment truncated before tags/warnings!).
        var bestResult: Pair<MealAnalysis, Int>? = null
        for (cand in candidates) {
            val repairedJsons = buildCompletionCandidates(cand)
            for (jsonStr in repairedJsons) {
                runCatching {
                    val obj = JSONObject(jsonStr)
                    if (looksLikeMealObject(obj)) {
                        val a = buildFromObject(obj, origFoodKeys = origFoodKeys, extraWarning = REPAIR_NOTE)
                        if (a.items.isNotEmpty()) {
                            val score = a.items.size * 10 + a.tags.size * 3 + a.warnings.size * 3 + (if (a.advice.isNotBlank()) 2 else 0)
                            if (bestResult == null || score > bestResult!!.second) bestResult = Pair(a, score)
                        }
                    }
                }
            }
        }
        if (bestResult != null) return bestResult!!.first

        // Level C: salvage fully closed { ... } item objects directly from raw text (even if root never closed or tail garbled)
        val salvaged = salvageItems(raw)
        if (salvaged.isNotEmpty()) {
            val sumKcal = salvaged.sumOf { it.kcal }.toDouble().coerceAtLeast(1.0)
            // Never inflate partial items up to a possibly full-meal kcal; anchor kcal on the items actually salvaged.
            val initial = MealAnalysis(
                name = extractTopString(raw, "name")?.take(40) ?: "识别餐食（部分修复）",
                kcal = sumKcal,
                proteinG = sumKcal * 0.24 / 4.0,
                carbG = sumKcal * 0.45 / 4.0,
                fatG = sumKcal * 0.31 / 9.0,
                score = (Regex("\"score\"\\s*:\\s*(\\d+)").find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 72).coerceIn(0, 100),
                items = salvaged,
                tags = extractStringArrayNear(raw, "tags").ifEmpty { listOf("含主食") }.take(4),
                warnings = extractStringArrayNear(raw, "warnings").take(2),
                advice = "模型这次返回被截断，已为你保留完整识别出的 ${salvaged.size} 项食物。可能有少量配菜没来得及写完，建议核对克数，或在「分量纠正」里补一句后重算。"
            )
            return MealMathCalibrator.reconcile(initial)
        }

        throw IllegalStateException("模型这次返回的内容格式不完整，自动修复没能还原菜品数据。请直接点「开始智能识菜」重试一次；若连续失败，可在补充说明里写上菜名和大致分量。")
    }

    /** Clean, short, human-readable Chinese error for any exception/message from food recognition. */
    fun friendlyError(rawMsg: String?): String {
        val m = rawMsg?.trim().orEmpty()
        if (m.isEmpty()) return "接口这次没返回有效内容。照片和文字都已保留，请直接点「开始智能识菜」重试一次。"
        val lower = m.lowercase()

        val httpCode = Regex("""HTTP\s+(\d{3})""", RegexOption.IGNORE_CASE).find(m)?.groupValues?.get(1)?.toIntOrNull()
            ?: Regex("""\b(401|403|402|429|500|502|503|504)\b""").find(m)?.value?.toIntOrNull()

        // Specific friendly messages already written by our code (no raw JSON / parser jargon) pass through
        val isParserJunk = m.contains("Unterminated") || m.contains("JSONException") || m.contains("JSONTokener") ||
            m.contains("at character") || m.contains("End of input") || (m.contains("Exception") && m.contains("{"))
        val hasBigJson = m.count { it == '{' } + m.count { it == '[' } >= 4

        if (isParserJunk || hasBigJson || (m.contains("Exception") && m.length > 40)) {
            if (httpCode == null) {
                return "模型这次生成的格式不完整，没能自动还原。请直接点「开始智能识菜」重试一次（照片已保留）；若多次失败，可在补充说明里简单写上菜名和分量。"
            }
        }

        if (httpCode == 401 || httpCode == 403) {
            return "接口鉴权失败（HTTP $httpCode）：API Key 可能填错、过期或没开通权限。请到「我的 → 设置中心 → 配置识菜与 AI 接口」核对 Key。"
        }
        if (httpCode == 402 || lower.contains("insufficient") || m.contains("余额不足")) {
            return "模型平台余额不足或免费额度已用完，请到你所用模型平台（如你所用模型服务的开放平台）检查账户额度。"
        }
        if (httpCode == 429 || lower.contains("rate limit")) {
            return "请求太频繁触发了接口限流（HTTP 429）。等 20~30 秒后再点一次「开始智能识菜」即可，照片不用重选。"
        }
        if (httpCode != null && httpCode in 500..599) {
            return "模型服务器暂时繁忙或网关波动（HTTP $httpCode），不是手机的问题。稍等几秒再点一次识菜，系统也会自动帮你重试。"
        }
        if (httpCode == 400 || httpCode == 404 || httpCode == 413) {
            val imgHint = lower.contains("image") || m.contains("图片") || lower.contains("multimodal") || m.contains("不支持")
            if (imgHint) {
                return "当前模型接口拒绝了图片输入（HTTP $httpCode）：可能这个模型本身不支持看图。请到「配置识菜与 AI 接口」确认主模型支持看图，或在识菜设置里切「专用视觉模型」。"
            }
            return "接口拒绝了请求（HTTP $httpCode）：请检查「配置识菜与 AI 接口」里的接口地址是否完整（以 /chat/completions 结尾）、模型名是否填对。"
        }

        if (lower.contains("timed out") || lower.contains("timeout") || m.contains("超时") || lower.contains("sockettimeout")) {
            return "网络请求超时：模型这次响应太慢或当前网络不稳定。照片已保留，请直接再点一次「开始智能识菜」重试。"
        }
        if (lower.contains("unable to resolve host") || lower.contains("unknownhost") || lower.contains("failed to connect") ||
            lower.contains("connection reset") || lower.contains("ssl") || m.contains("无法连接")) {
            return "手机连不上模型接口服务器：请检查网络（Wi-Fi/流量）是否正常、接口地址域名有没有拼错，恢复后直接点重试。"
        }

        // Already clean, short, Chinese-safe message without raw JSON blocks or stack class names -> keep it
        if (m.length <= 160 && !hasBigJson && !m.contains("org.json") && !m.contains("java.") && !m.contains("Exception")) {
            return m
        }
        return "识菜请求未完成，照片和文字已保留。请直接点「开始智能识菜」重试一次；若反复失败请检查模型接口地址、模型名与 Key 配置。"
    }

    // ---------- Internal helpers ----------

    private fun looksLikeMealObject(obj: JSONObject): Boolean {
        return obj.has("items") || obj.has("kcal") || obj.has("name")
    }

    private fun buildFromObject(obj: JSONObject, origFoodKeys: Int, extraWarning: String?): MealAnalysis {
        val items = mutableListOf<FoodItemEstimate>()
        val arr = obj.optJSONArray("items")
        val rawItemCount = arr?.length() ?: 0
        if (arr != null) {
            for (i in 0 until minOf(arr.length(), 10)) {
                val it = arr.optJSONObject(i) ?: continue
                val food = it.optString("food", "").trim().ifBlank { it.optString("name", "").trim() }
                // Skip half-written items cut off before kcal (or with blank food names) so they never pollute calories with 0 or default food
                if (food.isBlank()) continue
                if (!it.has("kcal") && !it.has("kcalPer100g") && !it.has("calories")) continue
                val kcal = when {
                    it.has("kcal") -> it.optDouble("kcal", 0.0)
                    it.has("calories") -> it.optDouble("calories", 0.0)
                    else -> 0.0
                }
                if (!kcal.isFinite()) continue
                val portion = it.optString("portion", "").trim().ifBlank { it.optString("grams", "").trim().let { g -> if (g.isNotBlank() && g.toDoubleOrNull() != null) "约${g.toInt()}g" else g } }
                items.add(FoodItemEstimate(food.take(24), portion.take(24), kcal.coerceIn(0.0, 5000.0).roundToInt()))
            }
        }
        val itemsList = items.take(8)

        fun stringList(key: String): List<String> {
            val list = mutableListOf<String>()
            val a = obj.optJSONArray(key)
            if (a != null) {
                for (i in 0 until minOf(a.length(), 6)) {
                    val s = a.optString(i, "").trim()
                    if (s.isNotBlank()) list.add(s.take(40))
                }
            }
            return list
        }

        // Keep model's own nutrition warnings first (MealMathCalibrator keeps top 2 + estimate disclaimer).
        // A full-tail repair notice goes into advice so it never crowds out food safety warnings; a partial-salvage
        // notice is appended after real warnings (so it shows when there is room) AND into advice.
        val droppedHalfItems = itemsList.isNotEmpty() && ((rawItemCount > 0 && itemsList.size < rawItemCount) || origFoodKeys > itemsList.size)
        val partialNote = "已自动抢救出 ${itemsList.size} 道完整识别的菜（可能有少量配菜没写完），请核对分量"
        val mergedWarnings = stringList("warnings") + if (droppedHalfItems) listOf(partialNote) else emptyList()

        val rawKcal = obj.optDouble("kcal", 0.0).let { if (it.isFinite()) it.coerceAtLeast(0.0) else 0.0 }
        val p = obj.optDouble("proteinG", obj.optDouble("protein", 0.0)).let { if (it.isFinite()) it.coerceAtLeast(0.0) else 0.0 }
        val c = obj.optDouble("carbG", obj.optDouble("carb", 0.0)).let { if (it.isFinite()) it.coerceAtLeast(0.0) else 0.0 }
        val f = obj.optDouble("fatG", obj.optDouble("fat", 0.0)).let { if (it.isFinite()) it.coerceAtLeast(0.0) else 0.0 }

        // If half-written items had to be dropped, anchor kcal on the surviving items' real sum (never inflate partial items to full-meal kcal!)
        val itemSum = itemsList.sumOf { it.kcal }.toDouble()
        val usePartialAnchor = droppedHalfItems && itemSum > 0.0
        val effKcal = if (usePartialAnchor) itemSum else rawKcal
        val ratio = if (usePartialAnchor && rawKcal > 0.0) (itemSum / rawKcal).coerceIn(0.1, 1.0) else 1.0
        val noteToAppend = if (droppedHalfItems) partialNote else extraWarning
        val rawAdvice = obj.optString("advice", "").trim()
        val finalAdvice = if (!noteToAppend.isNullOrBlank()) {
            (if (rawAdvice.isNotBlank()) "$rawAdvice\n" else "") + noteToAppend
        } else rawAdvice
        val base = MealAnalysis(
            name = obj.optString("name", "").trim().ifBlank { "识别餐食" }.take(40),
            kcal = effKcal,
            proteinG = p * ratio,
            carbG = c * ratio,
            fatG = f * ratio,
            score = obj.optInt("score", 80).coerceIn(0, 100),
            items = itemsList,
            tags = stringList("tags"),
            warnings = mergedWarnings,
            advice = finalAdvice.take(240)
        )
        return MealMathCalibrator.reconcile(base)
    }

    /** Candidate substrings containing the JSON object, preferring clean `{...}` roots and tolerating unclosed ```json fences. */
    private fun candidateJsonStrings(raw: String): List<String> {
        val out = LinkedHashSet<String>()
        val trimmed = raw.trim()

        fun addSegment(seg: String) {
            val s = seg.trim().removePrefix("```json").removePrefix("```JSON").removePrefix("```").trim()
                .let { if (it.endsWith("```")) it.dropLast(3).trim() else it }
            val l = s.indexOf('{')
            val r = s.lastIndexOf('}')
            if (l >= 0 && r > l) out.add(s.substring(l, r + 1))
            // Also add through last ']' (for cut-off root without closing '}') and full tail from first '{'
            val lastBracket = s.lastIndexOf(']')
            if (l >= 0 && lastBracket > l) out.add(s.substring(l, lastBracket + 1))
            if (l >= 0 && l < s.length) out.add(s.substring(l))
        }

        // Strip ```json ... ``` if properly closed
        val fenceMatch = Regex("""```(?:json)?\s*(\{.*?\})\s*```""", RegexOption.DOT_MATCHES_ALL).find(trimmed)
        if (fenceMatch != null) out.add(fenceMatch.groupValues[1].trim())

        addSegment(trimmed)
        // If model emitted explanation containing [..] after JSON, keep first '{'..last '}' as cleanest candidate first
        val ordered = out.toMutableList()
        ordered.sortWith(compareByDescending<String> { it.startsWith("{") && it.trimEnd().endsWith("}") }.thenBy { it.length })
        return ordered
    }

    /**
     * Generates candidate repaired strings ordered by least modification:
     *   1) close in-string quote (if open) + close open brackets at original end;
     *   2) for each safe cut point from the end backwards (after `}`/`]`/`"` value strings or before `,`), trim trailing dangling `,`/whitespace,
     *      close string if open, close bracket stack.
     */
    private fun buildCompletionCandidates(cand: String): List<String> {
        val fullCutPoints = scanSafeCutPoints(cand)
        // Try direct closing at exact end first, then safe cut points from closest to end to furthest (cap attempts for speed)
        val cuts = (listOf(cand.length) + fullCutPoints.asReversed()).distinct().take(70)
        val results = LinkedHashSet<String>()
        for (cut in cuts) {
            val s = composeClosed(cand, cut) ?: continue
            results.add(s)
        }
        return results.toList()
    }

    private class ScanState(val stack: MutableList<Char>, var inString: Boolean, var escape: Boolean, val safeCuts: MutableList<Int>)

    private fun scanUpTo(text: String, end: Int): ScanState {
        val st = ScanState(mutableListOf(), false, false, mutableListOf())
        var expectKey = false // inside object, expecting key
        var i = 0
        val n = minOf(end, text.length)
        while (i < n) {
            val ch = text[i]
            if (st.inString) {
                if (st.escape) st.escape = false
                else if (ch == '\\') st.escape = true
                else if (ch == '"') {
                    st.inString = false
                    // Closing quote: if it was a value string, this position is a safe cut; record it
                    if (!expectKey) st.safeCuts.add(i + 1)
                }
            } else {
                when (ch) {
                    '"' -> {
                        st.inString = true
                        st.escape = false
                    }
                    '{' -> { st.stack.add('{'); expectKey = true }
                    '[' -> { st.stack.add('['); expectKey = false }
                    '}' -> {
                        if (st.stack.isNotEmpty() && st.stack.last() == '{') st.stack.removeAt(st.stack.size - 1)
                        st.safeCuts.add(i + 1)
                        expectKey = false
                    }
                    ']' -> {
                        if (st.stack.isNotEmpty() && st.stack.last() == '[') st.stack.removeAt(st.stack.size - 1)
                        st.safeCuts.add(i + 1)
                        expectKey = false
                    }
                    ',' -> {
                        st.safeCuts.add(i) // cut BEFORE comma
                        if (st.stack.lastOrNull() == '{') expectKey = true
                    }
                    ':' -> { expectKey = false }
                    else -> {}
                }
            }
            i++
        }
        return st
    }

    private fun scanSafeCutPoints(text: String): List<Int> {
        val st = scanUpTo(text, text.length)
        val cuts = st.safeCuts.filter { it > 0 && it <= text.length }.toMutableSet()
        // Also include positions right after complete numbers/true/false/null at token boundaries
        val numRegex = Regex("""(-?\d+(?:\.\d+)?)(?=\s*[,}\]]|\s*$)""")
        for (m in numRegex.findAll(text)) cuts.add(m.range.last + 1)
        return cuts.sorted()
    }

    private fun composeClosed(text: String, cut: Int): String? {
        var prefix = text.substring(0, cut.coerceIn(0, text.length)).trimEnd()
        // Strip trailing dangling commas before closing
        while (prefix.endsWith(",")) prefix = prefix.dropLast(1).trimEnd()
        if (prefix.isEmpty() || !prefix.startsWith("{")) return null
        if (prefix.endsWith(":")) return null // dangling key without value — leave this cut point to a safer earlier cut

        val st = scanUpTo(prefix, prefix.length)
        val sb = StringBuilder(prefix)
        if (st.inString) {
            // Close unterminated string (works for value strings cut mid-sentence; if it was a key string without colon, parse will reject and next cut handles it)
            if (st.escape) sb.append('\\')
            sb.append('"')
        }
        val closing = st.stack.asReversed().joinToString("") { if (it == '{') "}" else "]" }
        sb.append(closing)
        return sb.toString()
    }

    private fun salvageItems(raw: String): List<FoodItemEstimate> {
        val out = mutableListOf<FoodItemEstimate>()
        val seen = mutableSetOf<String>()
        val blockRegex = Regex("""\{[^{}]{2,400}\}""")
        for (m in blockRegex.findAll(raw)) {
            val block = m.value
            if (!block.contains("\"food\"") && !block.contains("\"name\"")) continue
            val obj = runCatching { JSONObject(block) }.getOrNull() ?: continue
            val food = obj.optString("food", "").trim().ifBlank { obj.optString("name", "").trim() }
            if (food.isBlank() || food.length > 40) continue
            val key = food
            val kcal = when {
                obj.has("kcal") -> obj.optDouble("kcal", -1.0)
                obj.has("calories") -> obj.optDouble("calories", -1.0)
                else -> -1.0
            }
            if (!kcal.isFinite() || kcal < 0.0) continue
            if (seen.add(key)) {
                val portion = obj.optString("portion", "").trim()
                out.add(FoodItemEstimate(food.take(24), portion.take(24), kcal.coerceIn(0.0, 5000.0).roundToInt()))
            }
        }
        return out.take(8)
    }

    private fun extractTopString(raw: String, key: String): String? {
        val m = Regex("\"${Regex.escape(key)}\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(raw) ?: return null
        return runCatching { JSONObject("{\"v\":\"${m.groupValues[1]}\"}").getString("v") }.getOrNull()
    }

    private fun extractStringArrayNear(raw: String, key: String): List<String> {
        val km = Regex("\"${Regex.escape(key)}\"\\s*:\\s*\\[").find(raw) ?: return emptyList()
        val start = km.range.last // index of '['
        val end = raw.indexOf(']', start + 1)
        val slice = if (end > start) raw.substring(start + 1, end) else raw.substring(start + 1, minOf(raw.length, start + 120))
        val list = mutableListOf<String>()
        for (m in Regex("\"([^\"]{1,30})\"").findAll(slice)) {
            if (m.groupValues[1].isNotBlank()) list.add(m.groupValues[1])
        }
        return list
    }
}
