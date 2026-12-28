package com.agupta07505.smartisland.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agupta07505.smartisland.R
import com.agupta07505.smartisland.util.IslandLyrics
import com.agupta07505.smartisland.util.LyricLine
import kotlin.math.floor
import kotlin.math.sin
import kotlinx.coroutines.delay

private val LyricsFont = FontFamily(Font(R.font.poppins_500, FontWeight.Medium))
private const val LINE_IN_MS = 420
private const val LINE_OUT_MS = 260

/**
 * The line being sung in Loved, small, under the collapsed pill. The words light up as they are sung. It is only
 * drawn: the window's touch region does not include it, so touches go to the app below.
 */
@Composable
internal fun LyricsUnderPill(maxWidth: Dp, modifier: Modifier = Modifier) {
    DisposableEffect(Unit) {
        IslandLyrics.start()
        onDispose { IslandLyrics.stop() }
    }
    val now by IslandLyrics.now.collectAsState()
    // Hidden again when the packets stop (paused, another app, no lyrics).
    var fresh by remember { mutableStateOf(false) }
    LaunchedEffect(now) {
        fresh = now != null
        if (now != null) {
            delay(IslandLyrics.STALE_MS)
            fresh = false
        }
    }
    val line = now?.line?.takeIf { fresh }

    // Song position, carried forward between packets by the frame clock.
    val position = remember { mutableLongStateOf(0L) }
    LaunchedEffect(line != null) {
        while (line != null) {
            withFrameNanos {
                IslandLyrics.now.value?.let { position.longValue = it.positionMs + SystemClock.uptimeMillis() - it.receivedAtMs }
            }
        }
    }

    AnimatedContent(
        targetState = line,
        modifier = modifier,
        contentAlignment = Alignment.TopCenter,
        transitionSpec = {
            // The new line drops out of the pill; the old one sinks away below it.
            (fadeIn(tween(LINE_IN_MS)) + slideInVertically(tween(LINE_IN_MS, easing = FastOutSlowInEasing)) { -it / 2 } +
                scaleIn(tween(LINE_IN_MS, easing = FastOutSlowInEasing), initialScale = 0.86f)) togetherWith
                (fadeOut(tween(LINE_OUT_MS)) + slideOutVertically(tween(LINE_OUT_MS)) { it / 3 } +
                    scaleOut(tween(LINE_OUT_MS), targetScale = 0.95f))
        },
        label = "islandLyrics"
    ) { shown ->
        if (shown != null) SungLine(shown, position, maxWidth) else Box(Modifier.size(1.dp))
    }
}

@Composable
private fun SungLine(line: LyricLine, position: State<Long>, maxWidth: Dp) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val textWidth = with(density) { (maxWidth - 28.dp).roundToPx().coerceAtLeast(1) }
    val layout = remember(line.text, textWidth, density) {
        measurer.measure(
            text = line.text,
            style = TextStyle(
                fontFamily = LyricsFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                letterSpacing = 0.2.sp,
                textAlign = TextAlign.Center
            ),
            overflow = TextOverflow.Ellipsis,
            maxLines = 2,
            constraints = Constraints(maxWidth = textWidth)
        )
    }
    val size = with(density) { layout.size.width.toDp() to layout.size.height.toDp() }
    Box(
        modifier = Modifier
            // Smoked glass: the letters stay readable over a white page.
            .background(
                Brush.verticalGradient(listOf(Color(0xD9080A10), Color(0xB30B0E18))),
                RoundedCornerShape(15.dp)
            )
            .padding(horizontal = 14.dp, vertical = 5.dp)
    ) {
        Canvas(Modifier.size(size.first, size.second)) { drawSung(layout, line, position.value) }
    }
}

private val SungShadow = Shadow(color = Color(0xCC49C8FF), offset = Offset.Zero, blurRadius = 16f)

private fun DrawScope.drawSung(layout: TextLayoutResult, line: LyricLine, positionMs: Long) {
    // Still to come: dim, like an unlit sign.
    drawText(layout, color = Color(0xFF9FB2CC), alpha = 0.55f)
    val sung = line.sungChars(positionMs)
    if (sung <= 0f) return
    // The light drifts slowly along the letters.
    val drift = sin(positionMs % 100_000L / 1400f) * size.width * 0.25f
    val light = Brush.linearGradient(
        0f to Color(0xFF7FE3FF), 0.45f to Color.White, 1f to Color(0xFFD9B8FF),
        start = Offset(drift, 0f), end = Offset(size.width + drift, size.height)
    )
    for (row in 0 until layout.lineCount) {
        val from = layout.getLineStart(row)
        val to = layout.getLineEnd(row, visibleEnd = true)
        if (sung <= from) break
        val left = layout.getLineLeft(row)
        val top = layout.getLineTop(row)
        val bottom = layout.getLineBottom(row)
        val done = sung >= to
        val edge = if (done) {
            layout.getLineRight(row)
        } else {
            val index = floor(sung).toInt().coerceIn(from, to)
            val here = layout.getHorizontalPosition(index, usePrimaryDirection = true)
            val next = layout.getHorizontalPosition((index + 1).coerceAtMost(to), usePrimaryDirection = true)
            here + (next - here) * (sung - index).coerceIn(0f, 1f)
        }
        clipRect(left = left - 12f, top = top, right = if (done) edge + 12f else edge, bottom = bottom) {
            drawText(layout, brush = light, shadow = SungShadow)
        }
        if (!done) {
            // The spark where the voice is right now.
            val centre = Offset(edge, (top + bottom) / 2f)
            val radius = (bottom - top) * 0.75f
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0x8CC8F3FF), Color.Transparent), center = centre, radius = radius),
                radius = radius,
                center = centre
            )
        }
    }
}
