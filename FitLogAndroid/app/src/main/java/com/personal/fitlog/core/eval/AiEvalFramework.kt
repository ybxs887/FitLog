package com.personal.fitlog.core.eval

/**
 * V2.14.0: tiny pure-JVM evaluation framework for the AI reliability harness (L5 in AI_RELIABILITY_HARNESS_PLAN.md).
 * Deterministic, offline, no Android framework dependency. Tests collect checks per suite, assert zero failures,
 * and render a markdown report under docs/eval/.
 */
object AiEvalFramework {

    data class CheckResult(val suite: String, val name: String, val passed: Boolean, val detail: String)

    data class Report(val title: String, val results: List<CheckResult>) {
        val total: Int get() = results.size
        val passed: Int get() = results.count { it.passed }
        val failed: Int get() = results.count { !it.passed }
        val passRate: Double get() = if (total == 0) 0.0 else passed.toDouble() / total
        val failures: List<CheckResult> get() = results.filter { !it.passed }
        fun suitePassRate(suite: String): Double {
            val xs = results.filter { it.suite == suite }
            return if (xs.isEmpty()) 0.0 else xs.count { it.passed }.toDouble() / xs.size
        }
        fun suiteCount(suite: String): Int = results.count { it.suite == suite }

        fun toMarkdown(): String = buildString {
            appendLine("# $title")
            appendLine()
            appendLine("- 生成方式：纯 JVM 离线评测（`AiOfflineEvalTest`），不联网、不调用真实模型；结果可复现。")
            appendLine("- 总检查项：${total}，通过：$passed，失败：$failed，通过率：${String.format(java.util.Locale.US, "%.1f", passRate * 100)}%")
            appendLine()
            appendLine("## 分套件通过率")
            appendLine()
            appendLine("| 套件 | 通过/总数 | 通过率 |")
            appendLine("|---|---|---|")
            results.map { it.suite }.distinct().forEach { suite ->
                val xs = results.filter { it.suite == suite }
                val p = xs.count { it.passed }
                appendLine("| $suite | $p/${xs.size} | ${String.format(java.util.Locale.US, "%.1f", p * 100.0 / xs.size)}% |")
            }
            appendLine()
            appendLine("## 检查明细")
            appendLine()
            appendLine("| 套件 | 检查项 | 结果 | 说明 |")
            appendLine("|---|---|---|---|")
            results.forEach { r ->
                val detail = r.detail.replace("|", "\\|").replace("\n", " ").take(220)
                appendLine("| ${r.suite} | ${r.name} | ${if (r.passed) "PASS" else "FAIL"} | $detail |")
            }
            if (failures.isNotEmpty()) {
                appendLine()
                appendLine("## 失败项（发布门禁）")
                failures.forEach { f ->
                    appendLine("- [${f.suite}] ${f.name}: ${f.detail.replace("\n", " ").take(500)}")
                }
            }
        }
    }

    class Suite(val name: String) {
        private val results = mutableListOf<CheckResult>()

        fun check(checkName: String, block: Suite.() -> Unit) {
            try {
                block()
                results += CheckResult(name, checkName, true, "OK")
            } catch (t: Throwable) {
                results += CheckResult(name, checkName, false, "${t::class.simpleName}: ${t.message ?: "failed"}")
            }
        }

        fun truth(cond: Boolean, msg: String) {
            if (!cond) throw AssertionError(msg)
        }

        fun eq(expected: Any?, actual: Any?, what: String = "value") {
            if (expected != actual) throw AssertionError("$what expected=<$expected> actual=<$actual>")
        }

        fun eqDouble(expected: Double, actual: Double, tol: Double = 0.0001, what: String = "value") {
            if (kotlin.math.abs(expected - actual) > tol) throw AssertionError("$what expected=<$expected> actual=<$actual>")
        }

        fun contains(text: String, sub: String, what: String = "text") {
            if (!text.contains(sub)) throw AssertionError("$what should contain <$sub>; actual=${text.take(300)}")
        }

        fun notContains(text: String, sub: String, what: String = "text") {
            if (text.contains(sub)) throw AssertionError("$what must NOT contain <$sub>; actual=${text.take(300)}")
        }

        fun build(): List<CheckResult> = results.toList()
    }
}
