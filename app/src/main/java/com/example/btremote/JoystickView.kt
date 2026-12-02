package com.example.btremote

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import kotlin.math.roundToInt

/** 上为 Y 正、右为 X 正，输出范围均为 -100..100；松手必须回零。 */
@Composable
fun JoystickView(
    x: Int,
    y: Int,
    onChange: (Int, Int) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnChange by rememberUpdatedState(onChange)
    val currentOnRelease by rememberUpdatedState(onRelease)

    Canvas(modifier.pointerInput(Unit) {
        val reach = minOf(size.width, size.height) / 2f * 0.72f

        fun move(p: Offset) {
            if (reach <= 0f) return
            var dx = p.x - size.width / 2f
            var dy = p.y - size.height / 2f
            val length = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (length > reach && length > 0f) {
                dx *= reach / length
                dy *= reach / length
            }
            val nx = dx / reach
            val ny = -dy / reach
            if (hypot(nx.toDouble(), ny.toDouble()) < 0.10) {
                currentOnChange(0, 0)
            } else {
                currentOnChange(
                    (nx * 100).roundToInt().coerceIn(-100, 100),
                    (ny * 100).roundToInt().coerceIn(-100, 100),
                )
            }
        }

        fun center() {
            currentOnChange(0, 0)
            currentOnRelease()
        }

        detectDragGestures(
            onDragStart = { move(it) },
            onDragEnd = { center() },
            onDragCancel = { center() },
        ) { change, _ ->
            change.consume()
            move(change.position)
        }
    }) {
        val radius = minOf(size.width, size.height) / 2f
        val travel = radius * 0.72f
        val knob = Offset(
            center.x + x / 100f * travel,
            center.y - y / 100f * travel,
        )

        drawCircle(Color(0xFF111D31), radius * 0.96f)
        drawCircle(Color(0xFF334155), radius * 0.96f, style = Stroke(2.dp.toPx()))
        drawCircle(Color(0xFF60A5FA), travel, style = Stroke(2.dp.toPx()))
        drawCircle(Color(0xFF475569), radius * 0.10f, style = Stroke(1.dp.toPx()))
        drawLine(
            Color(0xFF334155),
            Offset(center.x - travel, center.y),
            Offset(center.x + travel, center.y),
            strokeWidth = 1.dp.toPx(),
        )
        drawLine(
            Color(0xFF334155),
            Offset(center.x, center.y - travel),
            Offset(center.x, center.y + travel),
            strokeWidth = 1.dp.toPx(),
        )
        drawCircle(Color(0xFF60A5FA).copy(alpha = 0.25f), radius * 0.22f, knob)
        drawCircle(Color(0xFFBFDBFE), radius * 0.16f, knob)
    }
}
