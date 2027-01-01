package com.personal.fitlog.core.plugin

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Pure-Kotlin sandbox math expression compiler & evaluator for plugin tools.
 * Compiles to a tiny AST (cached/reused across recomposition) with short-circuit `select(cond, a, b)`.
 * Zero reflection, zero loops in evaluation, strict length/depth/node bounds and finite-number guards.
 */
object SafeExpr {

    private val ALLOWED_FUNCTIONS = setOf("min", "max", "round", "abs", "floor", "ceil", "sqrt", "clamp", "log10", "select")
    private val IDENT_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]{0,15}$")
    private const val MAX_LEN = 300
    private const val MAX_DEPTH = 24
    private const val MAX_NODES = 160

    fun isValidVarName(name: String): Boolean = IDENT_REGEX.matches(name) && name !in ALLOWED_FUNCTIONS

    sealed interface Node {
        data class Num(val v: Double) : Node
        data class Var(val key: String) : Node
        data class Un(val op: Char, val child: Node) : Node
        data class Bin(val op: Char, val a: Node, val b: Node) : Node
        data class Call(val fn: String, val args: List<Node>) : Node
    }

    fun eval(expr: String, vars: Map<String, Double> = emptyMap()): Double = evalNode(compile(expr), vars)

    fun compile(expr: String): Node {
        require(expr.length <= MAX_LEN) { "公式长度超过 $MAX_LEN 字符上限" }
        val clean = expr.trim()
        require(clean.isNotEmpty()) { "公式不能为空" }
        val parser = Parser(clean)
        val root = parser.parseExpression(0)
        parser.skipSpaces()
        require(parser.pos >= clean.length) { "公式存在多余字符（位置 ${parser.pos + 1}）" }
        return root
    }

    fun evalNode(node: Node, vars: Map<String, Double>): Double {
        val v = evalRaw(node, vars)
        require(v.isFinite()) { "计算结果无效（溢出或非有限数值）" }
        return v
    }

    private fun evalRaw(node: Node, vars: Map<String, Double>): Double {
        return when (node) {
            is Node.Num -> node.v
            is Node.Var -> {
                val v = vars[node.key] ?: throw IllegalArgumentException("未知变量「${node.key}」")
                require(v.isFinite()) { "变量 ${node.key} 不是有限数值" }
                v
            }
            is Node.Un -> {
                val c = evalRaw(node.child, vars)
                val r = if (node.op == '-') -c else c
                require(r.isFinite()) { "数值溢出" }
                r
            }
            is Node.Bin -> {
                val a = evalRaw(node.a, vars)
                val b = evalRaw(node.b, vars)
                val r = when (node.op) {
                    '+' -> a + b
                    '-' -> a - b
                    '*' -> a * b
                    '/' -> {
                        require(b != 0.0) { "除数不能为 0" }
                        a / b
                    }
                    '%' -> {
                        require(b != 0.0) { "取余除数不能为 0" }
                        a % b
                    }
                    else -> throw IllegalArgumentException("未知运算符 ${node.op}")
                }
                require(r.isFinite()) { "计算溢出或非有限结果" }
                r
            }
            is Node.Call -> {
                // Short-circuit select: only evaluate condition and the chosen branch
                if (node.fn == "select") {
                    val cond = evalRaw(node.args[0], vars)
                    return evalNode(if (abs(cond) > 0.5) node.args[1] else node.args[2], vars)
                }
                val args = node.args.map { evalRaw(it, vars) }
                require(args.all { it.isFinite() }) { "函数参数包含非有限数值" }
                applyFunc(node.fn, args)
            }
        }
    }

    private fun applyFunc(name: String, args: List<Double>): Double {
        val r = when (name) {
            "min" -> { require(args.size == 2) { "min 需要 2 个参数" }; minOf(args[0], args[1]) }
            "max" -> { require(args.size == 2) { "max 需要 2 个参数" }; maxOf(args[0], args[1]) }
            "abs" -> { require(args.size == 1) { "abs 需要 1 个参数" }; abs(args[0]) }
            "floor" -> { require(args.size == 1) { "floor 需要 1 个参数" }; floor(args[0]) }
            "ceil" -> { require(args.size == 1) { "ceil 需要 1 个参数" }; ceil(args[0]) }
            "sqrt" -> { require(args.size == 1) { "sqrt 需要 1 个参数" }; require(args[0] >= 0.0) { "负数不能开平方" }; sqrt(args[0]) }
            "round" -> when (args.size) {
                1 -> BigDecimal.valueOf(args[0]).setScale(0, RoundingMode.HALF_UP).toDouble()
                2 -> {
                    val p = args[1]
                    require(p == floor(p) && p in 0.0..4.0) { "round 第二位小数位数须为 0~4 的整数" }
                    BigDecimal.valueOf(args[0]).setScale(p.toInt(), RoundingMode.HALF_UP).toDouble()
                }
                else -> throw IllegalArgumentException("round 需要 1~2 个参数")
            }
            "log10" -> { require(args.size == 1) { "log10 需要 1 个参数" }; require(args[0] > 0.0) { "log10 参数须大于 0" }; log10(args[0]) }
            "clamp" -> {
                require(args.size == 3) { "clamp 需要 3 个参数" }
                args[0].coerceIn(minOf(args[1], args[2]), maxOf(args[1], args[2]))
            }
            else -> throw IllegalArgumentException("不支持函数 $name")
        }
        require(r.isFinite()) { "$name 计算结果超出有限范围" }
        return r
    }

    private class Parser(val s: String) {
        var pos = 0
        private var nodes = 0

        private fun tickNode() {
            nodes++
            require(nodes <= MAX_NODES) { "公式表达式项过多" }
        }

        fun skipSpaces() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        fun peek(): Char? {
            skipSpaces()
            return if (pos < s.length) s[pos] else null
        }

        fun consume(c: Char): Boolean {
            if (peek() == c) { pos++; return true }
            return false
        }

        fun parseExpression(depth: Int): Node {
            require(depth <= MAX_DEPTH) { "公式嵌套层数过深" }
            var left = parseTerm(depth)
            while (true) {
                when {
                    consume('+') -> { tickNode(); left = Node.Bin('+', left, parseTerm(depth)) }
                    consume('-') -> { tickNode(); left = Node.Bin('-', left, parseTerm(depth)) }
                    else -> return left
                }
            }
        }

        private fun parseTerm(depth: Int): Node {
            var left = parseUnary(depth)
            while (true) {
                when {
                    consume('*') -> { tickNode(); left = Node.Bin('*', left, parseUnary(depth)) }
                    consume('/') -> { tickNode(); left = Node.Bin('/', left, parseUnary(depth)) }
                    consume('%') -> { tickNode(); left = Node.Bin('%', left, parseUnary(depth)) }
                    else -> return left
                }
            }
        }

        private fun parseUnary(depth: Int): Node {
            require(depth <= MAX_DEPTH) { "公式嵌套层数过深" }
            if (consume('-')) { tickNode(); return Node.Un('-', parseUnary(depth + 1)) }
            if (consume('+')) { return parseUnary(depth + 1) }
            return parsePrimary(depth)
        }

        private fun parsePrimary(depth: Int): Node {
            skipSpaces()
            require(pos < s.length) { "公式意外结束" }
            val c = s[pos]
            if (c == '(') {
                pos++
                val v = parseExpression(depth + 1)
                require(consume(')')) { "缺少右括号 ')'" }
                return v
            }
            if (c in '0'..'9' || c == '.') return parseNumber()
            if (c.isLetter()) {
                val id = parseIdent()
                if (consume('(')) {
                    require(id in ALLOWED_FUNCTIONS) { "不支持函数 $id" }
                    val args = ArrayList<Node>()
                    if (!consume(')')) {
                        while (true) {
                            require(args.size < 4) { "函数参数过多（最多 4 个）" }
                            args.add(parseExpression(depth + 1))
                            if (consume(')')) break
                            require(consume(',')) { "函数参数之间需要逗号" }
                        }
                    }
                    tickNode()
                    return Node.Call(id, args)
                }
                tickNode()
                return Node.Var(id)
            }
            throw IllegalArgumentException("无法识别的符号「$c」")
        }

        private fun parseNumber(): Node {
            val start = pos
            var dotSeen = false
            while (pos < s.length) {
                val ch = s[pos]
                if (ch in '0'..'9') { pos++ }
                else if (ch == '.' && !dotSeen) { dotSeen = true; pos++ }
                else break
            }
            // Optional scientific exponent e/E (+/-) digits
            if (pos < s.length && (s[pos] == 'e' || s[pos] == 'E')) {
                val expStart = pos
                pos++
                if (pos < s.length && (s[pos] == '+' || s[pos] == '-')) pos++
                val digitStart = pos
                while (pos < s.length && s[pos] in '0'..'9') pos++
                if (pos == digitStart) pos = expStart // not an exponent -> leave 'e' to identifier check
            }
            val text = s.substring(start, pos)
            val v = text.toDoubleOrNull() ?: throw IllegalArgumentException("无效数字「$text」")
            require(v.isFinite()) { "数字超出可表示范围「$text」" }
            tickNode()
            return Node.Num(v)
        }

        private fun parseIdent(): String {
            val start = pos
            while (pos < s.length && (s[pos].isLetterOrDigit() || s[pos] == '_')) pos++
            return s.substring(start, pos)
        }
    }
}
