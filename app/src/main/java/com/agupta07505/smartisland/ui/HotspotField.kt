package com.agupta07505.smartisland.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.agupta07505.smartisland.util.AppLogRecorder
import kotlin.math.sin
import kotlinx.coroutines.delay

/** The hotspot can stay on for hours: about 30 frames a second, and none while the screen is off or the card waits. */
private const val FIELD_FRAME_GAP_MS = 26L

/** The shader's clock starts over now and then, so its sines never run out of precision. */
private const val FIELD_LOOP_S = 1_200f

/** Radio waves leaving the phone, drawn by [HotspotFieldShader] (API 33+) or by a plain Canvas version of it. */
@Composable
internal fun HotspotField(color: Color, sourceX: Dp, modifier: Modifier = Modifier) {
    val screenOn = rememberScreenInteractive()
    val running = screenOn && LocalCardShown.current
    var time by remember { mutableFloatStateOf(0f) }
    val shader = remember {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                RuntimeShader(HotspotFieldShader.SRC)
            } catch (e: RuntimeException) {
                AppLogRecorder.e("HotspotField", "shader does not compile", e)
                null
            }
        } else {
            null
        }
    }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) time = (time + ((now - last) / 1e9f).coerceIn(0f, 0.1f)) % FIELD_LOOP_S
                last = now
            }
            delay(FIELD_FRAME_GAP_MS)
        }
    }
    Canvas(modifier) {
        val t = time
        if (Build.VERSION.SDK_INT >= 33 && shader != null) {
            drawField(shader, color, sourceX.toPx(), t)
        } else {
            drawPlainField(color, sourceX.toPx(), t)
        }
    }
}

@RequiresApi(33)
private fun DrawScope.drawField(shader: RuntimeShader, color: Color, sourceX: Float, time: Float) {
    if (size.width < 1f || size.height < 1f) return
    shader.setFloatUniform("uRes", size.width, size.height)
    shader.setFloatUniform("uSrc", sourceX, size.height / 2f)
    shader.setFloatUniform("uTime", time)
    shader.setFloatUniform("uTint", color.red, color.green, color.blue)
    drawRect(brush = ShaderBrush(shader))
}

private fun DrawScope.drawPlainField(color: Color, sourceX: Float, time: Float) {
    val h = size.height
    val mid = h / 2f
    val start = sourceX + h * 0.35f
    if (size.width <= start) return
    for (i in 0..2) {
        val phase = (time * 0.42f + i / 3f) % 1f
        val r = h * 0.3f + phase * (size.width - sourceX)
        drawArc(
            color = color.copy(alpha = (1f - phase) * 0.35f),
            startAngle = -40f,
            sweepAngle = 80f,
            useCenter = false,
            topLeft = Offset(sourceX - r, mid - r),
            size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
            style = Stroke(width = 1.5.dp.toPx())
        )
    }
    fun wave(height: Float, tint: Color, width: Dp) {
        val path = Path()
        var x = start
        while (x <= size.width) {
            val grow = ((x - start) / (h * 0.6f)).coerceIn(0f, 1f)
            val y = mid + sin((x - sourceX) / h * 5.2f - time * 5f) * h * height * grow
            if (x == start) path.moveTo(x, y) else path.lineTo(x, y)
            x += 3f
        }
        drawPath(path, tint, style = Stroke(width = width.toPx()))
    }
    wave(0.16f, Color(0xFF29C7FF).copy(alpha = 0.7f), 1.2.dp)
    wave(0.32f, color, 1.6.dp)
}
