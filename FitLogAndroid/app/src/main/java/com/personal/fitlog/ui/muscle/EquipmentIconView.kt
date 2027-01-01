package com.personal.fitlog.ui.muscle

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.personal.fitlog.ui.theme.LocalFitPalette
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip

private class IconPen(val s: Float) {
    fun l(v: Float) = v * s
}

private fun DrawScope.ln(x1: Number, y1: Number, x2: Number, y2: Number, color: Color, w: Number = 4f) {
    val s = this.size.width / 100f; val sy = this.size.height / 100f
    drawLine(color, Offset(x1.toFloat() * s, y1.toFloat() * sy), Offset(x2.toFloat() * s, y2.toFloat() * sy), strokeWidth = w.toFloat() * s, cap = StrokeCap.Round)
}

private fun DrawScope.box(x: Number, y: Number, w: Number, h: Number, color: Color, strokeColor: Color? = null, radius: Number = 3f, sw: Number = 2.5f) {
    val ww = this.size.width / 100f; val hh = this.size.height / 100f
    val topLeft = Offset(x.toFloat() * ww, y.toFloat() * hh)
    val size = Size(w.toFloat() * ww, h.toFloat() * hh)
    val cr = androidx.compose.ui.geometry.CornerRadius(radius.toFloat() * ww)
    drawRoundRect(color, topLeft, size, cornerRadius = cr)
    if (strokeColor != null) {
        drawRoundRect(strokeColor, topLeft, size, cornerRadius = cr, style = Stroke(width = sw.toFloat() * ww))
    }
}

private fun DrawScope.ring(cx: Number, cy: Number, r: Number, color: Color, sw: Number = 4f) {
    drawCircle(color, radius = r.toFloat() * this.size.width / 100f, center = Offset(cx.toFloat() * this.size.width / 100f, cy.toFloat() * this.size.height / 100f), style = Stroke(width = sw.toFloat() * this.size.width / 100f))
}

/** Clean vector schematic illustration for each equipment type (0..100 normalized coordinate space). */
@Composable
fun EquipmentIconView(icon: String, modifier: Modifier = Modifier) {
    val palette = LocalFitPalette.current
    val accent = palette.accent
    val dark = palette.onSurface
    val muted = palette.onSurfaceVariant
    val soft = palette.surfaceAlt

    Box(modifier = modifier.clip(RoundedCornerShape(12.dp)).background(soft), contentAlignment = androidx.compose.ui.Alignment.Center) {
        Canvas(modifier = Modifier.matchParentSize()) {
            // Use full canvas size; ln/box normalize by canvas width/height
            when (icon) {
                "dumbbell" -> {
                    ln(18, 50, 82, 50, dark, 6f)
                    for (x in listOf(20f, 29f, 71f, 80f)) box(x - 3, 30, 6, 40, dark, null, 2f)
                    box(38, 44, 24, 12, accent, null, 4f)
                }
                "barbell" -> {
                    ln(8, 52, 92, 52, dark, 5f)
                    for (x in listOf(14f, 20f, 80f, 86f)) box(x - 2.5f, 22, 5, 60, accent, null, 2f)
                    box(6, 28, 4, 48, muted, null, 2f); box(90, 28, 4, 48, muted, null, 2f)
                }
                "smith_machine" -> {
                    ln(16, 10, 16, 92, muted, 4f); ln(84, 10, 84, 92, muted, 4f)
                    ln(10, 90, 90, 90, dark, 4f)
                    ln(12, 34, 88, 34, dark, 5f)
                    box(8, 26, 8, 16, accent); box(84, 26, 8, 16, accent)
                    ln(10, 22, 22, 22, accent, 3f); ln(78, 22, 90, 22, accent, 3f)
                    box(32, 66, 36, 6, accent, null, 2f)
                }
                "cable_machine" -> {
                    ln(14, 10, 14, 92, dark, 4f); ln(86, 10, 86, 92, dark, 4f); ln(12, 12, 88, 12, dark, 4f)
                    ring(16, 18, 4, accent, 3f); ring(84, 18, 4, accent, 3f)
                    ln(16, 18, 30, 54, muted, 2f); ln(84, 18, 68, 58, muted, 2f)
                    box(62, 28, 16, 40, accent.copy(alpha = 0.75f), dark, 2f)
                    box(26, 54, 10, 4, accent); box(62, 58, 12, 4, accent)
                    ln(38, 46, 52, 46, dark, 4f) // crossover handle motion hint
                }
                "pulldown" -> {
                    ln(76, 10, 76, 92, dark, 4f)
                    ln(62, 14, 88, 14, dark, 4f)
                    ln(76, 14, 76, 26, muted, 3f)
                    ln(44, 26, 108, 26, accent, 5f)
                    box(36, 30, 8, 20, accent); box(104, 30, 8, 20, accent)
                    box(42, 66, 26, 7, dark); ln(48, 73, 48, 90, dark, 4f)
                    box(44, 50, 24, 5, muted) // thigh pads
                    box(80, 34, 10, 44, accent.copy(alpha = 0.5f))
                }
                "pec_deck" -> {
                    box(40, 56, 20, 7, dark); ln(50, 63, 50, 90, dark, 4f)
                    box(42, 24, 16, 32, muted, null, 4f)
                    ln(26, 26, 26, 50, accent, 5f); ln(74, 26, 74, 50, accent, 5f)
                    ln(26, 50, 40, 56, accent, 5f); ln(74, 50, 60, 56, accent, 5f)
                    box(14, 20, 22, 6, accent); box(64, 20, 22, 6, accent)
                    ln(10, 88, 90, 88, dark, 3f)
                }
                "press_machine" -> {
                    box(34, 50, 32, 8, dark); box(36, 22, 8, 30, muted, null, 4f)
                    ln(36, 88, 36, 50, dark, 5f); ln(20, 90, 80, 90, dark, 4f)
                    ln(64, 44, 80, 44, accent, 5f); ln(80, 44, 80, 64, accent, 5f)
                    box(80, 26, 10, 38, accent.copy(alpha = 0.6f), dark, 2f)
                    box(14, 34, 10, 26, dark)
                }
                "leg_press" -> {
                    ln(14, 86, 88, 50, dark, 5f) // angled rail
                    ln(38, 76, 78, 46, accent, 12f) // foot platform sled
                    box(28, 64, 10, 20, accent) // weight stack on sled
                    box(20, 62, 24, 8, muted) // seat pad
                    ln(12, 88, 92, 88, dark, 4f)
                }
                "leg_machine" -> {
                    box(30, 52, 36, 7, dark); box(34, 24, 8, 30, muted, null, 4f)
                    ln(48, 59, 48, 88, dark, 5f); ln(66, 60, 78, 78, accent, 7f)
                    box(70, 74, 16, 8, accent)
                    box(84, 40, 10, 38, accent.copy(alpha = 0.5f), dark, 2f)
                }
                "arm_machine" -> {
                    box(24, 42, 14, 46, muted, null, 3f) // preacher pad
                    ln(24, 58, 58, 58, accent, 6f); ln(58, 58, 70, 34, accent, 6f)
                    ln(52, 54, 72, 54, dark, 4f)
                    box(14, 30, 10, 58, accent.copy(alpha = 0.45f), dark, 2f)
                }
                "ab_machine" -> {
                    box(26, 66, 48, 8, dark)
                    box(46, 20, 12, 44, muted, null, 4f)
                    ln(42, 30, 30, 50, accent, 5f); ln(62, 30, 70, 50, accent, 5f)
                    box(26, 48, 12, 6, accent); box(64, 48, 12, 6, accent)
                    ln(20, 86, 80, 86, dark, 4f)
                }
                "row_machine" -> {
                    ln(10, 34, 90, 34, muted, 3f) // cable
                    box(26, 28, 18, 8, accent); box(44, 24, 8, 16, accent)
                    box(62, 62, 24, 7, dark); box(66, 38, 7, 26, muted)
                    ln(70, 69, 70, 88, dark, 4f); ln(20, 88, 88, 88, dark, 4f)
                    box(80, 28, 10, 44, accent.copy(alpha = 0.5f))
                }
                "pullup_bar" -> {
                    ln(14, 8, 14, 92, dark, 5f); ln(86, 8, 86, 92, dark, 5f); ln(10, 16, 90, 16, dark, 6f)
                    ln(34, 16, 34, 38, accent, 4f); ln(66, 16, 66, 38, accent, 4f)
                    ring(50, 48, 14, accent, 5f)
                }
                "dip_bar" -> {
                    ln(26, 24, 26, 88, dark, 5f); ln(74, 24, 74, 88, dark, 5f)
                    ln(16, 24, 36, 24, accent, 6f); ln(64, 24, 84, 24, accent, 6f)
                    ln(12, 88, 40, 88, dark, 4f); ln(60, 88, 88, 88, dark, 4f)
                }
                "foam_roller" -> {
                    box(18, 30, 64, 40, accent, dark, 12f, 3f)
                    ring(82, 50, 20, accent, 3f)
                    ln(34, 38, 70, 38, Color.White.copy(alpha = 0.5f), 3f)
                    ln(34, 50, 70, 50, Color.White.copy(alpha = 0.5f), 3f)
                }
                "cardio_treadmill" -> {
                    box(12, 66, 76, 12, dark, null, 6f)
                    ln(72, 66, 86, 26, dark, 5f)
                    box(74, 18, 20, 12, accent, dark, 3f, 2f)
                    box(20, 70, 40, 4, accent)
                }
                "cardio_elliptical" -> {
                    ln(16, 76, 84, 76, dark, 5f)
                    ring(28, 66, 14, muted, 5f); ring(72, 66, 14, muted, 5f)
                    ln(30, 64, 64, 64, accent, 5f)
                    ln(62, 62, 56, 20, dark, 4f); ln(68, 62, 76, 28, accent, 4f)
                    box(52, 14, 18, 10, accent, dark, 2f, 2f)
                }
                "cardio_bike" -> {
                    ring(28, 68, 18, dark, 5f); ring(74, 68, 18, dark, 5f)
                    ln(28, 68, 50, 40, accent, 5f); ln(50, 40, 74, 68, accent, 5f); ln(50, 40, 62, 68, accent, 5f)
                    ln(50, 40, 46, 26, dark, 4f); box(36, 22, 20, 6, dark)
                    ln(74, 68, 68, 24, dark, 4f); ln(62, 24, 78, 24, accent, 4f)
                }
                "rower_machine" -> {
                    ln(8, 74, 92, 74, dark, 5f); ln(12, 74, 12, 88, dark, 4f); ln(88, 74, 88, 88, dark, 4f)
                    ring(84, 66, 12, accent, 5f)
                    box(36, 66, 18, 7, accent); box(40, 54, 12, 12, muted, null, 2f)
                    ln(18, 62, 44, 62, dark, 2.5f)
                }
                "cardio_stairs" -> {
                    box(18, 78, 64, 8, accent); box(24, 62, 58, 8, accent); box(30, 46, 52, 8, accent)
                    ln(20, 40, 20, 88, dark, 4f); ln(80, 24, 80, 88, dark, 4f)
                    box(68, 18, 22, 10, dark)
                }
                "skierg" -> {
                    box(42, 10, 16, 80, dark, null, 4f)
                    ln(44, 18, 28, 50, accent, 4f); ln(56, 18, 72, 50, accent, 4f)
                    ln(14, 88, 86, 88, dark, 5f)
                }
                "jump_rope" -> {
                    ring(50, 44, 30, accent, 4f)
                    box(10, 50, 6, 26, dark, null, 3f); box(84, 50, 6, 26, dark, null, 3f)
                }
                "band" -> {
                    ring(50, 50, 32, accent, 7f)
                    ring(50, 50, 20, accent.copy(alpha = 0.35f), 3f)
                }
                "ball" -> {
                    drawCircle(accent, radius = size.width * 0.36f, center = Offset(size.width * 0.5f, size.height * 0.5f))
                    ln(20, 50, 80, 50, Color.White.copy(alpha = 0.6f), 3f); ln(50, 20, 50, 80, Color.White.copy(alpha = 0.6f), 3f)
                }
                "ab_wheel" -> {
                    ring(50, 50, 26, dark, 8f)
                    ln(20, 50, 80, 50, accent, 7f)
                    box(10, 44, 12, 12, accent, null, 3f); box(78, 44, 12, 12, accent, null, 3f)
                }
                "body_mat" -> {
                    box(10, 68, 80, 10, accent, null, 5f)
                    ring(32, 42, 8, dark, 4f)
                    ln(38, 50, 68, 62, dark, 6f); ln(42, 54, 24, 64, dark, 5f); ln(66, 62, 82, 62, dark, 5f)
                }
                "bench" -> {
                    box(20, 52, 60, 8, accent, null, 3f)
                    ln(26, 60, 22, 88, dark, 5f); ln(74, 60, 78, 88, dark, 5f)
                    ln(14, 88, 86, 88, muted, 3f)
                }
                "bench_machine" -> {
                    box(20, 56, 58, 8, accent, null, 3f)
                    ln(28, 64, 28, 88, dark, 5f); ln(72, 64, 72, 88, dark, 5f)
                    box(68, 40, 16, 8, dark, null, 3f)
                }
                "wall" -> {
                    ln(24, 10, 24, 92, muted, 7f)
                    box(46, 52, 42, 7, accent); box(48, 26, 7, 28, dark)
                    ln(50, 60, 50, 86, dark, 5f); ln(60, 60, 60, 86, dark, 5f)
                }
                "lateral_raise_machine" -> {
                    box(30, 56, 36, 8, accent); box(28, 34, 8, 26, dark)
                    ln(34, 40, 16, 54, dark, 5f); ln(62, 40, 84, 54, dark, 5f)
                    box(12, 50, 12, 9, accent); box(78, 50, 12, 9, accent)
                    box(78, 18, 12, 42, muted, dark, 2f, 2f)
                }
                "shoulder_press_machine" -> {
                    box(28, 60, 36, 8, accent); box(26, 28, 8, 34, dark)
                    ln(36, 34, 24, 18, dark, 5f); ln(62, 34, 76, 18, dark, 5f)
                    ln(18, 18, 34, 18, accent, 5f); ln(68, 18, 84, 18, accent, 5f)
                    box(82, 20, 12, 42, muted, dark, 2f, 2f)
                }
                "leg_extension_machine" -> {
                    box(28, 52, 38, 8, accent); box(24, 26, 9, 28, dark)
                    ln(30, 60, 30, 88, dark, 5f); ln(64, 60, 66, 72, accent, 6f); ln(66, 72, 84, 62, dark, 5f)
                    box(80, 48, 8, 22, accent)
                    box(78, 14, 12, 38, muted, dark, 2f, 2f)
                }
                "leg_curl_machine" -> {
                    box(26, 52, 42, 8, accent); box(62, 30, 9, 24, dark)
                    ln(28, 60, 28, 88, dark, 5f); ln(58, 58, 50, 74, accent, 6f); ln(50, 74, 36, 82, dark, 5f)
                    box(28, 78, 10, 22, accent)
                }
                "abduction_machine" -> {
                    box(30, 54, 40, 8, accent); box(46, 28, 8, 28, dark)
                    ln(42, 56, 20, 82, accent, 7f); ln(58, 56, 80, 82, accent, 7f)
                    box(14, 74, 14, 8, dark); box(72, 74, 14, 8, dark)
                    ln(50, 62, 50, 90, dark, 4f)
                }
                "calf_raise_machine" -> {
                    box(28, 20, 44, 8, accent)
                    ln(32, 28, 32, 62, dark, 4f); ln(68, 28, 68, 62, dark, 4f)
                    box(24, 68, 52, 8, accent)
                    box(36, 76, 28, 14, dark)
                }
                "preacher_curl_machine" -> {
                    ln(30, 72, 62, 48, accent, 10f)
                    box(24, 74, 40, 8, accent)
                    ln(58, 44, 80, 44, dark, 4f); box(80, 37, 7, 14, accent)
                    ln(30, 82, 28, 90, dark, 5f)
                }
                "romanchair" -> {
                    ln(32, 72, 58, 52, accent, 10f)
                    ln(54, 62, 82, 78, dark, 6f)
                    ln(32, 72, 30, 90, dark, 5f); ln(66, 68, 76, 90, dark, 5f)
                    ln(20, 90, 86, 90, muted, 3f); box(80, 74, 8, 12, accent)
                }
                else -> {
                    ring(50, 50, 30, accent, 6f)
                    ln(50, 28, 50, 72, dark, 6f)
                }
            }
        }
    }
}
