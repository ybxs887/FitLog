package com.personal.fitlog.share

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.LogicV2
import com.personal.fitlog.data.PhotoStorage
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.CheckInItem
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter

object PosterRenderer {

    data class PosterTheme(
        val id: String,
        val label: String,
        val bgStart: Int,
        val bgEnd: Int,
        val cardBg: Int,
        val primaryText: Int,
        val subText: Int,
        val accent: Int,
        val accentSoft: Int,
        val accentSoftText: Int,
        val pillBg: Int,
        val pillText: Int
    )

    val THEMES = listOf(
        // 默认首项必须是亮色：posterThemeId 为空或按默认索引 0 渲染时使用「奶油暖白」，不再默认深色海报
        PosterTheme(
            "cream_light", "奶油暖白",
            Color.parseColor("#FAF7F2"), Color.parseColor("#F2EBE0"),
            Color.parseColor("#FFFFFF"), Color.parseColor("#1F2937"), Color.parseColor("#6B7280"),
            Color.parseColor("#F97316"), Color.parseColor("#FFEDD5"), Color.parseColor("#C2410C"),
            Color.parseColor("#F3F4F6"), Color.parseColor("#374151")
        ),
        PosterTheme(
            "mint_light", "清新薄荷",
            Color.parseColor("#F2FBF7"), Color.parseColor("#E3F6EC"),
            Color.parseColor("#FFFFFF"), Color.parseColor("#15221C"), Color.parseColor("#5B6B62"),
            Color.parseColor("#10B981"), Color.parseColor("#D1FAE5"), Color.parseColor("#047857"),
            Color.parseColor("#EEF4F0"), Color.parseColor("#2F3E36")
        ),
        PosterTheme(
            "mint_dark", "暗夜荧光",
            Color.parseColor("#11151A"), Color.parseColor("#172922"),
            Color.parseColor("#1B2129"), Color.parseColor("#FFFFFF"), Color.parseColor("#9CA3AF"),
            Color.parseColor("#10B981"), Color.parseColor("#123B2E"), Color.parseColor("#6EE7B7"),
            Color.parseColor("#252D38"), Color.parseColor("#E5E7EB")
        ),
        PosterTheme(
            "ocean", "深海蓝调",
            Color.parseColor("#0F2540"), Color.parseColor("#163A63"),
            Color.parseColor("#17314F"), Color.parseColor("#FFFFFF"), Color.parseColor("#A8C0DC"),
            Color.parseColor("#38BDF8"), Color.parseColor("#1C3E64"), Color.parseColor("#7DD3FC"),
            Color.parseColor("#214067"), Color.parseColor("#E0F2FE")
        )
    )

    /** Built-in 4 poster themes + enabled poster_theme plugins from marketplace. */
    fun themesFor(installedPlugins: List<com.personal.fitlog.model.PluginPackage>): List<PosterTheme> {
        val out = THEMES.toMutableList()
        for (p in installedPlugins) {
            if (p.kind != "poster_theme" || !p.enabled) continue
            runCatching {
                val c = p.posterColors
                fun col(k: String, fallback: Int) = runCatching { Color.parseColor(c[k]) }.getOrDefault(fallback)
                out.add(
                    PosterTheme(
                        id = p.id,
                        label = p.name.trim().removeSuffix("海报皮肤").removeSuffix("海报主题").removeSuffix("主题").trim().ifBlank { p.name.take(7) },
                        bgStart = col("bgStart", THEMES[1].bgStart),
                        bgEnd = col("bgEnd", THEMES[1].bgEnd),
                        cardBg = col("cardBg", THEMES[1].cardBg),
                        primaryText = col("primaryText", THEMES[1].primaryText),
                        subText = col("subText", THEMES[1].subText),
                        accent = col("accent", THEMES[1].accent),
                        accentSoft = col("accentSoft", THEMES[1].accentSoft),
                        accentSoftText = col("accentSoftText", THEMES[1].accentSoftText),
                        pillBg = col("pillBg", THEMES[1].pillBg),
                        pillText = col("pillText", THEMES[1].pillText)
                    )
                )
            }
        }
        return out
    }

    private fun drawRoundedBitmap(canvas: Canvas, bmp: Bitmap, dst: RectF, radius: Float, paint: Paint) {
        canvas.save()
        val path = Path()
        path.addRoundRect(dst, radius, radius, Path.Direction.CW)
        canvas.clipPath(path)
        val bmpRatio = bmp.width.toFloat() / bmp.height.toFloat()
        val dstRatio = dst.width() / dst.height()
        var srcL = 0f; var srcT = 0f; var srcW = bmp.width.toFloat(); var srcH = bmp.height.toFloat()
        if (bmpRatio > dstRatio) { srcW = bmp.height * dstRatio; srcL = (bmp.width - srcW) / 2f }
        else { srcH = bmp.width / dstRatio; srcT = (bmp.height - srcH) / 2f }
        val srcRect = Rect(srcL.toInt(), srcT.toInt(), (srcL + srcW).toInt(), (srcT + srcH).toInt())
        canvas.drawBitmap(bmp, srcRect, dst, paint)
        canvas.restore()
    }

    private fun drawPhotoCollage(canvas: Canvas, context: Context, names: List<String>, box: RectF, radius: Float, theme: PosterTheme) {
        val bitmaps = names.take(4).mapNotNull { PhotoStorage.decodeBitmap(context, it) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawRoundRect(box, radius, radius, paint.apply { color = theme.pillBg })
        if (bitmaps.isEmpty()) return

        val gap = 8f
        when (bitmaps.size) {
            1 -> drawRoundedBitmap(canvas, bitmaps[0], box, radius, paint)
            2 -> {
                val hw = (box.width() - gap) / 2f
                drawRoundedBitmap(canvas, bitmaps[0], RectF(box.left, box.top, box.left + hw, box.bottom), 18f, paint)
                drawRoundedBitmap(canvas, bitmaps[1], RectF(box.left + hw + gap, box.top, box.right, box.bottom), 18f, paint)
            }
            else -> {
                val hw = (box.width() - gap) / 2f
                val hh = (box.height() - gap) / 2f
                if (bitmaps.size == 3) {
                    drawRoundedBitmap(canvas, bitmaps[0], RectF(box.left, box.top, box.left + hw, box.top + hh), 18f, paint)
                    drawRoundedBitmap(canvas, bitmaps[1], RectF(box.left + hw + gap, box.top, box.right, box.top + hh), 18f, paint)
                    drawRoundedBitmap(canvas, bitmaps[2], RectF(box.left, box.top + hh + gap, box.right, box.bottom), 18f, paint)
                } else {
                    val rects = listOf(
                        RectF(box.left, box.top, box.left + hw, box.top + hh),
                        RectF(box.left + hw + gap, box.top, box.right, box.top + hh),
                        RectF(box.left, box.top + hh + gap, box.left + hw, box.bottom),
                        RectF(box.left + hw + gap, box.top + hh + gap, box.right, box.bottom)
                    )
                    bitmaps.forEachIndexed { i, b -> if (i < 4) drawRoundedBitmap(canvas, b, rects[i], 18f, paint) }
                }
            }
        }
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val lines = mutableListOf<String>()
        val sb = StringBuilder()
        for (ch in text) {
            if (ch == '\n') { lines.add(sb.toString()); sb.setLength(0); continue }
            if (paint.measureText(sb.toString() + ch) > maxWidth && sb.isNotEmpty()) { lines.add(sb.toString()); sb.setLength(0) }
            sb.append(ch)
        }
        if (sb.isNotEmpty()) lines.add(sb.toString())
        return lines
    }

    private fun drawChips(canvas: Canvas?, labels: List<String>, x: Float, startY: Float, maxWidth: Float, bg: Int, fg: Int, textSize: Float = 27f): Float {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.textSize = textSize; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val bgP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg }
        var curX = x
        var curY = startY
        val h = textSize + 28f
        for (label in labels.take(8)) {
            val w = p.measureText(label) + 36f
            if (curX + w > x + maxWidth) { curX = x; curY += h + 14f }
            if (canvas != null) {
                canvas.drawRoundRect(curX, curY, curX + w, curY + h, 999f, 999f, bgP)
                p.color = fg
                canvas.drawText(label, curX + 18f, curY + textSize + 10f, p)
            }
            curX += w + 14f
        }
        return curY + h
    }

    private fun drawPillStat(canvas: Canvas?, rect: RectF, label: String, value: String, bg: Int, valueColor: Int, labelColor: Int) {
        if (canvas == null) return
        canvas.drawRoundRect(rect, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg })
        val vp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = valueColor; textSize = 44f; typeface = Typeface.create("sans-serif-black", Typeface.NORMAL); textAlign = Paint.Align.CENTER }
        val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = labelColor; textSize = 24f; textAlign = Paint.Align.CENTER }
        canvas.drawText(value, rect.centerX(), rect.top + 64f, vp)
        canvas.drawText(label, rect.centerX(), rect.top + 106f, lp)
    }

    private fun drawHeader(canvas: Canvas?, theme: PosterTheme, titleBrand: String, dateText: String, badgeText: String) {
        if (canvas != null) {
            // V2.16.1 brand mark: coral gradient rounded square + cream ribbon F + check-in tick (matches new app icon)
            val logoTile = RectF(52f, 34f, 116f, 98f)
            val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(52f, 34f, 116f, 98f, Color.parseColor("#FE2343"), Color.parseColor("#FF7858"), Shader.TileMode.CLAMP)
            }
            canvas.drawRoundRect(logoTile, 16f, 16f, tilePaint)
            val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 8f
                strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            }
            val fRibbon = Path().apply {
                moveTo(68f, 85f); lineTo(68f, 55f); lineTo(88f, 55f)
                moveTo(68f, 69f); lineTo(83f, 69f)
            }
            canvas.drawPath(fRibbon, mark)
            mark.strokeWidth = 6.5f
            val tick = Path().apply { moveTo(84f, 80f); lineTo(90f, 86f); lineTo(103f, 73f) }
            canvas.drawPath(tick, mark)

            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.primaryText; textSize = 34f; typeface = Typeface.create("sans-serif-black", Typeface.NORMAL) }
            canvas.drawText(titleBrand, 130f, 82f, tp)
            val dp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.subText; textSize = 28f; textAlign = Paint.Align.RIGHT }
            canvas.drawText(dateText, 1016f, 88f, dp)
        }
        drawChips(canvas, listOf(badgeText), 64f, 122f, 900f, theme.accentSoft, theme.accentSoftText, 27f)
    }

    private fun createCanvas(w: Int, h: Int, theme: PosterTheme): Pair<Bitmap, Canvas> {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(), theme.bgStart, theme.bgEnd, Shader.TileMode.CLAMP) })
        return Pair(bmp, canvas)
    }

    private fun drawCard(canvas: Canvas, top: Float, bottom: Float, theme: PosterTheme) {
        val radius = 36f
        canvas.drawRoundRect(RectF(44f, top + 10f, 1036f, bottom + 14f), radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(18, 0, 0, 0) })
        canvas.drawRoundRect(RectF(44f, top, 1036f, bottom), radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.cardBg })
    }

    /** Two-pass exact-size poster renderer: Pass 1 measures exact height, Pass 2 draws clean seamless layout. */
    fun renderCheckInPoster(context: Context, item: CheckInItem, themeIdx: Int = 0): Bitmap = renderCheckInPoster(context, item, THEMES[themeIdx.coerceIn(0, THEMES.lastIndex)])

    fun renderCheckInPoster(context: Context, item: CheckInItem, theme: PosterTheme): Bitmap {
        val layout = { c: Canvas? ->
            drawHeader(c, theme, when (item.type) {
                "meal" -> "FitLog · 饮食打卡"
                "workout" -> "FitLog · 训练打卡"
                "body" -> "FitLog · 体测记录"
                else -> "FitLog · 日常打卡"
            }, item.date, when (item.type) {
                "meal" -> "🍚 饮食打卡"
                "workout" -> "🏋️ 力量训练"
                "body" -> "📏 身体测量"
                else -> "✨ 今日状态"
            })

            val cardTop = 216f
            var y = cardTop + 44f
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.primaryText; textSize = 50f; typeface = Typeface.create("sans-serif-black", Typeface.NORMAL) }
            val tLines = wrapText(item.title.ifBlank { "打卡记录" }, tp, 896f).take(2)
            tLines.forEach { line -> if (c != null) c.drawText(line, 92f, y + 44f, tp); y += 62f }
            y += 20f

            val colW = (1036f - 92f - 32f) / 3f
            val r1 = RectF(92f, y, 92f + colW, y + 132f)
            val r2 = RectF(r1.right + 16f, y, r1.right + 16f + colW, y + 132f)
            val r3 = RectF(r2.right + 16f, y, r2.right + 16f + colW, y + 132f)
            when (item.type) {
                "meal" -> {
                    drawPillStat(c, r1, "本餐热量", item.kcal?.let { "$it" } ?: "—", theme.accentSoft, theme.accentSoftText, theme.subText)
                    drawPillStat(c, r2, "蛋白质", item.proteinG?.let { "${it}g" } ?: "—", theme.pillBg, theme.primaryText, theme.subText)
                    val slotTxt = when (item.slotId) {
                        "breakfast" -> "早餐"
                        "lunch" -> "午餐"
                        "pre_workout" -> "练前加餐"
                        "dinner" -> "晚餐"
                        "other" -> "其他/加餐"
                        else -> "加餐记录"
                    }
                    drawPillStat(c, r3, "所属餐次", slotTxt, theme.pillBg, theme.primaryText, theme.subText)
                }
                "workout" -> {
                    drawPillStat(c, r1, "总容量(kg)", item.volumeKg?.let { "$it" } ?: "—", theme.accentSoft, theme.accentSoftText, theme.subText)
                    drawPillStat(c, r2, "正式组", item.setsDone?.let { "${it}组" } ?: "—", theme.pillBg, theme.primaryText, theme.subText)
                    val m = (item.durationSec ?: 0) / 60
                    drawPillStat(c, r3, "训练时长", if (m > 0) "${m}分" else "${item.durationSec ?: 0}s", theme.pillBg, theme.primaryText, theme.subText)
                }
                "body" -> {
                    drawPillStat(c, r1, "体重(kg)", item.weightKg?.let { Engine.formatKg(it) } ?: "—", theme.accentSoft, theme.accentSoftText, theme.subText)
                    drawPillStat(c, r2, "腰围(cm)", item.waistCm?.let { Engine.formatKg(it) } ?: "—", theme.pillBg, theme.primaryText, theme.subText)
                    drawPillStat(c, r3, "状态", "已打卡", theme.pillBg, theme.primaryText, theme.subText)
                }
                else -> {
                    drawPillStat(c, r1, "今日状态", "已记录", theme.accentSoft, theme.accentSoftText, theme.subText)
                    drawPillStat(c, r2, "执行", "坚持", theme.pillBg, theme.primaryText, theme.subText)
                    drawPillStat(c, r3, "打卡", "GO", theme.pillBg, theme.primaryText, theme.subText)
                }
            }
            y += 158f

            if (item.photoNames.isNotEmpty()) {
                if (c != null) drawPhotoCollage(c, context, item.photoNames, RectF(92f, y, 988f, y + 560f), 32f, theme)
                y += 560f + 32f
            }

            if (item.tags.isNotEmpty()) {
                y = drawChips(c, item.tags, 92f, y, 896f, theme.pillBg, theme.pillText, 27f) + 24f
            }

            if (item.note.isNotBlank()) {
                val np = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.primaryText; textSize = 31f }
                for (line in wrapText(item.note, np, 896f).take(5)) {
                    if (c != null) c.drawText(line, 92f, y + 34f, np)
                    y += 46f
                }
            }

            val fbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.primaryText; textSize = 28f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
            item.coachFeedback.take(2).forEach { fb ->
                y += 8f
                val prefix = if (fb.resolved) "✓ 教练点评（已改正）：" else "教练点评："
                val flines = wrapText(prefix + fb.text, fbPaint, 830f).take(3)
                val boxH = (flines.size * 40 + 30).toFloat()
                if (c != null) {
                    c.drawRoundRect(RectF(92f, y, 988f, y + boxH), 22f, 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.pillBg })
                    var fy = y + 50f
                    flines.forEach { ln -> c.drawText(ln, 114f, fy, fbPaint); fy += 40f }
                }
                y += boxH + 10f
            }

            val cardBottom = y + 36f
            val footerY = cardBottom + 76f
            if (c != null) {
                val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.subText; textSize = 26f; textAlign = Paint.Align.CENTER }
                c.drawText("用 FitLog 记录每一滴汗水 · 饮食与力量同在", 540f, footerY, fp)
            }
            Pair(cardTop, cardBottom to footerY)
        }

        val measured = layout(null)
        val totalH = (measured.second.second + 32f).toInt().coerceIn(680, 6800)
        val (bmp, canvas) = createCanvas(1080, totalH, theme)
        drawCard(canvas, measured.first, measured.second.first, theme)
        layout(canvas)
        return bmp
    }

    /** Weekly coach report poster (two-pass exact size). */
    fun renderWeeklyCoachPoster(context: Context, state: AppState, weekStart: LocalDate, themeIdx: Int = 0): Bitmap = renderWeeklyCoachPoster(context, state, weekStart, THEMES[themeIdx.coerceIn(0, THEMES.lastIndex)])

    fun renderWeeklyCoachPoster(context: Context, state: AppState, weekStart: LocalDate, theme: PosterTheme): Bitmap {
        val s = LogicV2.weeklySummary(state, weekStart)
        val streak = LogicV2.computeStreak(state, LocalDate.now())

        val layout = { c: Canvas? ->
            drawHeader(c, theme, "FitLog · 私教周报", "${weekStart.format(DateTimeFormatter.ofPattern("MM.dd"))} - ${weekStart.plusDays(6).format(DateTimeFormatter.ofPattern("MM.dd"))}", "📋 本周训练与饮食汇报")
            val cardTop = 216f
            var y = cardTop + 72f
            if (c != null) {
                c.drawText("本周执行总结", 92f, y, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.primaryText; textSize = 48f; typeface = Typeface.create("sans-serif-black", Typeface.NORMAL) })
            }
            drawChips(c, listOf("🔥 连续 ${streak} 天"), 760f, y - 38f, 240f, theme.accentSoft, theme.accentSoftText, 24f)
            y += 28f

            val colW = (1036f - 92f - 32f) / 3f
            fun row3(a: Pair<String, String>, b: Pair<String, String>, cPair: Pair<String, String>) {
                drawPillStat(c, RectF(92f, y, 92f + colW, y + 132f), a.first, a.second, theme.accentSoft, theme.accentSoftText, theme.subText)
                drawPillStat(c, RectF(92f + colW + 16f, y, 92f + colW * 2 + 16f, y + 132f), b.first, b.second, theme.pillBg, theme.primaryText, theme.subText)
                drawPillStat(c, RectF(92f + colW * 2 + 32f, y, 988f, y + 132f), cPair.first, cPair.second, theme.pillBg, theme.primaryText, theme.subText)
                y += 150f
            }
            row3("训练课次" to "${s.workoutCount}次", "总容量kg" to "${s.totalVolumeKg}", "记餐天数" to "${s.trackedMealDays}天")

            if (c != null) c.drawText("营养与习惯执行（按记录天数平均）", 92f, y + 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.primaryText; textSize = 30f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) })
            y += 48f
            row3("日均热量kcal" to (if (s.trackedMealDays > 0) "${s.avgKcal}" else "—"), "日均蛋白(g)" to (if (s.trackedMealDays > 0) "${s.avgProtein}" else "—"), "喝水达标" to "${s.waterHitDays}天")

            val bodyTxt = buildString {
                append("体重：")
                if (s.weightStart != null && s.weightEnd != null) {
                    val d = s.weightEnd - s.weightStart
                    append("${s.weightStart} → ${s.weightEnd}kg（${if (d >= 0) "+" else ""}${"%.1f".format(d)}）")
                } else if (s.weightEnd != null) append("最新 ${s.weightEnd}kg（单周仅 1 次记录，看周均趋势）")
                else append("本周未记录")
                append("  ｜ 肌酸 ${s.creatineDays} 天")
            }
            if (c != null) c.drawText(bodyTxt, 92f, y + 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.subText; textSize = 27f })
            y += 48f

            if (c != null) c.drawText("本周训练明细", 92f, y + 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.primaryText; textSize = 30f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) })
            y += 44f
            if (s.workoutNames.isEmpty()) {
                if (c != null) c.drawText("本周暂无训练记录", 92f, y + 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.subText; textSize = 27f })
                y += 48f
            } else {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.primaryText; textSize = 28f }
                s.workoutNames.forEach { n ->
                    wrapText("• $n", p, 880f).forEach { line ->
                        if (c != null) c.drawText(line, 96f, y + 26f, p)
                        y += 44f
                    }
                }
            }
            y += 16f

            if (s.samplePhotoNames.isNotEmpty()) {
                if (c != null) c.drawText("本周部分餐食记录", 92f, y + 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.primaryText; textSize = 30f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) })
                y += 42f
                if (c != null) drawPhotoCollage(c, context, s.samplePhotoNames, RectF(92f, y, 988f, y + 460f), 28f, theme)
                y += 486f
            }

            val cutoffDate = weekStart.minusWeeks(3).toString()
            val recentCheckIns = state.checkIns.filter { it.date >= cutoffDate }
            val insights = LogicV2.coachKeywordInsights(recentCheckIns).take(2)
            val tip = if (insights.isNotEmpty()) "近期重点调整：" + insights.joinToString("；") { LogicV2.coachTipForLabel(it.first) } else "下周目标：保持每周3~4练并留足恢复，训练日晚餐保留适量主食，蔬菜占约3成"
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.accentSoftText; textSize = 27f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
            val lines = wrapText(tip, tp, 850f).take(3)
            val boxH = (lines.size * 38 + 24).toFloat()
            if (c != null) {
                c.drawRoundRect(RectF(92f, y, 988f, y + boxH), 24f, 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.accentSoft })
                var ty = y + 46f
                lines.forEach { l -> c.drawText(l, 118f, ty, tp); ty += 38f }
            }
            val cardBottom = y + boxH + 32f
            val footerY = cardBottom + 72f
            if (c != null) {
                c.drawText("FitLog 自动生成 · 数据来自本机训练与饮食记录", 540f, footerY, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.subText; textSize = 26f; textAlign = Paint.Align.CENTER })
            }
            Pair(cardTop, cardBottom to footerY)
        }

        val measured = layout(null)
        val totalH = (measured.second.second + 40f).toInt().coerceIn(1200, 7000)
        val (bmp, canvas) = createCanvas(1080, totalH, theme)
        drawCard(canvas, measured.first, measured.second.first, theme)
        layout(canvas)
        return bmp
    }
}

object ShareUtils {

    fun isWeChatInstalled(context: Context): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo("com.tencent.mm", 0) != null
        }.getOrDefault(false)
    }

    fun saveBitmapToGallery(context: Context, bitmap: Bitmap, displayName: String): Uri? {
        val name = if (displayName.endsWith(".png")) displayName else "$displayName.png"
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            throw IllegalStateException("当前系统版本请使用「发微信/更多分享」保存图片")
        }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/FitLog")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        try {
            val out = resolver.openOutputStream(uri) ?: throw java.io.IOException("无法打开相册输出流")
            val ok = out.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!ok) throw java.io.IOException("图片编码失败")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            return null
        }
    }

    fun uriForBitmapSharing(context: Context, bitmap: Bitmap): Uri {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        // Clean cached share PNGs older than 24 hours so cache never grows unbounded
        runCatching {
            val cutoff = System.currentTimeMillis() - 24 * 3600_000L
            dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        }
        val f = File(dir, "fitlog_poster_${System.currentTimeMillis()}.png")
        FileOutputStream(f).use {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) throw java.io.IOException("海报编码失败")
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
    }

    fun shareImage(context: Context, bitmap: Bitmap, text: String = "", directWeChat: Boolean = false) {
        val uri = uriForBitmapSharing(context, bitmap)
        shareImageUri(context, uri, text, directWeChat)
    }

    fun shareImageUri(context: Context, uri: Uri, text: String = "", directWeChat: Boolean = false) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            if (text.isNotBlank()) putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = android.content.ClipData.newRawUri("FitLog海报", uri)
        }
        startShare(context, send, directWeChat, "分享打卡海报")
    }

    fun shareText(context: Context, text: String, directWeChat: Boolean = false) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startShare(context, send, directWeChat, "分享文字")
    }

    private fun startShare(context: Context, baseIntent: Intent, directWeChat: Boolean, title: String) {
        val wechatInstalled = isWeChatInstalled(context)
        val intentToLaunch: Intent = if (directWeChat && wechatInstalled) {
            Intent(baseIntent).apply { setPackage("com.tencent.mm") }
        } else {
            Intent.createChooser(baseIntent, title)
        }
        intentToLaunch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intentToLaunch)
    }
}
