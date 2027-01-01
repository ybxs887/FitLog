package com.personal.fitlog.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate

private data class ConfettiParticle(
    val startX: Float, // 0..1 fraction of width
    val speedY: Float, // px per progress unit
    val driftX: Float,
    val wobbleFreq: Float,
    val phase: Float,
    val sizeW: Float,
    val sizeH: Float,
    val rotSpeed: Float,
    val color: Color
)

/** Lightweight self-contained confetti burst (pure Compose Canvas, stops after ~2.6s, zero asset size). */
@Composable
fun ConfettiCelebration(modifier: Modifier = Modifier, durationMs: Int = 2600) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, animationSpec = tween(durationMillis = durationMs))
    }

    val particles = remember {
        val colors = listOf(
            Color(0xFF10B981), Color(0xFFF59E0B), Color(0xFF3B82F6),
            Color(0xFFEC4899), Color(0xFF8B5CF6), Color(0xFFF97316)
        )
        List(42) { i ->
            val r1 = ((i * 37) % 100) / 100f
            val r2 = ((i * 53 + 17) % 100) / 100f
            val r3 = ((i * 71 + 29) % 100) / 100f
            ConfettiParticle(
                startX = r1,
                speedY = 0.75f + r2 * 0.55f,
                driftX = (r3 - 0.5f) * 0.25f,
                wobbleFreq = 4f + r1 * 6f,
                phase = r2 * 6.28f,
                sizeW = 12f + r1 * 8f,
                sizeH = 8f + r2 * 6f,
                rotSpeed = (r3 - 0.3f) * 520f,
                color = colors[i % colors.size]
            )
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val p = progress.value
        if (p >= 1f) return@Canvas
        val alpha = if (p < 0.7f) 1f else (1f - (p - 0.7f) / 0.3f).coerceIn(0f, 1f)
        val w = size.width
        val h = size.height

        particles.forEach { pc ->
            val y = (pc.speedY * p * 1.25f - 0.15f) * h
            if (y < -30f || y > h + 20f) return@forEach
            val x = (pc.startX * w + pc.driftX * p * w + kotlin.math.sin(p * pc.wobbleFreq + pc.phase) * 18f)
            rotate(degrees = pc.rotSpeed * p, pivot = Offset(x, y)) {
                drawRect(
                    color = pc.color.copy(alpha = alpha),
                    topLeft = Offset(x - pc.sizeW / 2, y - pc.sizeH / 2),
                    size = androidx.compose.ui.geometry.Size(pc.sizeW, pc.sizeH)
                )
            }
        }
    }
}
