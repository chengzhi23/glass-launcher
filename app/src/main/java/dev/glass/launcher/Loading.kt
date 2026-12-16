package dev.glass.launcher

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Shown over the home screen right after an install or update, until the apps, the wallpaper
 * and its blurred copies are ready. Below it the home screen waits in its entrance start pose
 * (wallpaper zoomed and blurred, icons hidden), so this only adds a dim, a spinner and a line.
 * It takes every touch, so nothing can be tapped or dragged while the layout is still settling.
 * [fade] goes 1 → 0 as it leaves.
 */
@Composable
fun LoadingOverlay(fade: () -> Float, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer {
                val f = fade()
                alpha = f
                val s = 0.96f + 0.04f * f
                scaleX = s
                scaleY = s
            }
            .background(Color.Black.copy(alpha = 0.18f))
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Spinner()
            BasicText(
                "Đang chuẩn bị màn hình chính…",
                style = TextStyle(Color.White.copy(alpha = 0.92f), 15.sp, FontWeight.Medium),
            )
        }
    }
}

/** iOS-style activity indicator: 8 spokes fading round, turning one spoke at a time. */
@Composable
private fun Spinner() {
    val turn by rememberInfiniteTransition(label = "spinner").animateFloat(
        0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "turn",
    )
    Canvas(Modifier.size(34.dp).semantics { contentDescription = "Đang tải" }) {
        val c = center
        val outer = size.minDimension / 2f - 3.dp.toPx()
        val inner = outer * 0.5f
        rotate(floor(turn * 8f) * 45f) {
            for (i in 0 until 8) {
                // Brightest spoke leads clockwise, the fainter ones trail behind it.
                val a = (-i * 45f - 90f) * (PI.toFloat() / 180f)
                val dir = Offset(cos(a), sin(a))
                drawLine(
                    Color.White.copy(alpha = 1f - i * 0.1f),
                    c + dir * inner, c + dir * outer,
                    strokeWidth = 3.2.dp.toPx(), cap = StrokeCap.Round,
                )
            }
        }
    }
}
