package no.storm.sudoku

import android.animation.ValueAnimator
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlinx.coroutines.delay

private const val FRAME = 33L
private const val STEP = 0.17f

/**
 * A drifting pressure map. [wind] runs from 0, still air with a few wide curves, to 1 and above,
 * a deep low that pulls the lines into a tight spiral around [center].
 */
@Composable
fun Isobars(wind: () -> Float, color: Color, modifier: Modifier = Modifier, center: Offset = Offset(0.5f, 0.4f)) {
    val field = remember { PressureField() }
    var clock by remember { mutableFloatStateOf(0f) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        // Respects the system setting that turns animations off.
        if (!ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(FRAME)
                clock += FRAME / 1000f * (0.05f + 0.16f * wind().coerceIn(0f, 1.2f))
            }
        }
    }
    Canvas(modifier) { with(field) { draw(clock, wind(), center, color) } }
}

private class PressureField {
    private var columns = 0
    private var rows = 0
    private var height = FloatArray(0)
    private val thin = Lines()
    private val bold = Lines()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.BUTT }

    private class Lines {
        var points = FloatArray(8192)
        var size = 0
        fun add(x1: Float, y1: Float, x2: Float, y2: Float) {
            if (size + 4 > points.size) points = points.copyOf(points.size * 2)
            points[size++] = x1
            points[size++] = y1
            points[size++] = x2
            points[size++] = y2
        }
    }

    fun DrawScope.draw(t: Float, wind: Float, center: Offset, color: Color) {
        if (size.minDimension <= 0f) return
        val cell = 11.dp.toPx()
        sample(t, wind, center, cell, size.width, size.height, size.minDimension)
        thin.size = 0
        bold.size = 0
        trace(cell)
        val argb = color.toArgb()
        drawIntoCanvas { canvas ->
            paint.color = argb
            paint.alpha = 38
            paint.strokeWidth = 1.2.dp.toPx()
            canvas.nativeCanvas.drawLines(thin.points, 0, thin.size, paint)
            paint.alpha = 70
            paint.strokeWidth = 1.9.dp.toPx()
            canvas.nativeCanvas.drawLines(bold.points, 0, bold.size, paint)
        }
    }

    private fun sample(t: Float, wind: Float, center: Offset, cell: Float, width: Float, heightPx: Float, unit: Float) {
        columns = ceil(width / cell).toInt() + 1
        rows = ceil(heightPx / cell).toInt() + 1
        if (height.size < columns * rows) height = FloatArray(columns * rows)
        val depth = wind.coerceIn(0f, 1.3f)
        val cx = center.x * width
        val cy = center.y * heightPx
        for (r in 0 until rows) for (c in 0 until columns) {
            val x = (c * cell - cx) / unit
            val y = (r * cell - cy) / unit
            val d2 = x * x + y * y
            val near = exp(-d2 * 1.6f)
            val turn = depth * 2.6f * near + t * 0.25f * depth
            val co = cos(turn)
            val si = sin(turn)
            val u = x * co - y * si
            val v = x * si + y * co
            val calm = sin(u * 2.3f + t + 0.6f * sin(v * 1.9f - t)) * 0.42f +
                sin(v * 2.9f - t * 0.7f + 1.3f + 0.5f * sin(u * 2.6f + t)) * 0.34f
            val gusts = sin(u * 6.1f + v * 2.2f + t * 1.7f) * sin(v * 5.3f - t * 1.3f) * 0.34f * depth
            height[r * columns + c] = calm + gusts - depth * 1.9f * near
        }
    }

    /** Marching squares: finds where each pressure level crosses the sampled grid. */
    private fun trace(cell: Float) {
        for (r in 0 until rows - 1) for (c in 0 until columns - 1) {
            val a = height[r * columns + c]
            val b = height[r * columns + c + 1]
            val d = height[(r + 1) * columns + c]
            val e = height[(r + 1) * columns + c + 1]
            val low = minOf(a, b, minOf(d, e))
            val high = maxOf(a, b, maxOf(d, e))
            var k = ceil(low / STEP).toInt()
            val last = floor(high / STEP).toInt()
            while (k <= last) {
                cross(k, k * STEP, a, b, d, e, c * cell, r * cell, cell)
                k++
            }
        }
    }

    private fun cross(k: Int, v: Float, a: Float, b: Float, d: Float, e: Float, x: Float, y: Float, s: Float) {
        val top = a < v != b < v
        val right = b < v != e < v
        val bottom = d < v != e < v
        val left = a < v != d < v
        val xt = x + s * share(a, b, v)
        val yr = y + s * share(b, e, v)
        val xb = x + s * share(d, e, v)
        val yl = y + s * share(a, d, v)
        val out = if (k % 5 == 0) bold else thin
        if (top && right && bottom && left) {
            out.add(xt, y, x + s, yr)
            out.add(x, yl, xb, y + s)
        } else if (top) {
            if (right) out.add(xt, y, x + s, yr)
            else if (bottom) out.add(xt, y, xb, y + s)
            else out.add(xt, y, x, yl)
        } else if (right) {
            if (bottom) out.add(x + s, yr, xb, y + s) else if (left) out.add(x + s, yr, x, yl)
        } else if (bottom && left) out.add(xb, y + s, x, yl)
    }

    private fun share(from: Float, to: Float, v: Float) = if (to == from) 0.5f else (v - from) / (to - from)
}
