package com.sangam.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sangam.data.Stance
import com.sangam.model.PricePoint
import com.sangam.ui.theme.SangamTheme
import com.sangam.util.dayMonth
import com.sangam.util.money
import kotlinx.datetime.LocalDate
import kotlin.math.roundToInt

data class ChartCall(val date: String, val stance: Stance)

/** Closing prices with a bead on every day a creator made a call. Drag to read any day. */
@Composable
fun PriceChart(points: List<PricePoint>, calls: List<ChartCall>, symbol: String) {
    val c = SangamTheme.colors
    val beadColors = Stance.entries.associateWith { stanceColor(it) }
    var picked by remember(points) { mutableStateOf<Int?>(null) }
    val low = points.minOf { it.close }
    val high = points.maxOf { it.close }
    val beads = remember(points, calls) {
        calls.mapNotNull { call -> points.indexOfFirst { it.priceDate >= call.date }.takeIf { it >= 0 && call.date >= points.first().priceDate }?.let { it to call.stance } }
            .groupBy({ it.first }, { it.second })
    }
    fun day(i: Int) = dayMonth(LocalDate.parse(points[i].priceDate))

    Column {
        Text(
            picked?.let { "${day(it)}: ${money(points[it].close, symbol)}" } ?: "Drag across the chart to see any day",
            style = MaterialTheme.typography.bodySmall, color = if (picked == null) c.muted else c.ink,
        )
        Canvas(
            Modifier.fillMaxWidth().height(190.dp).padding(vertical = 6.dp)
                .semantics { contentDescription = "Price from ${day(0)} to ${day(points.lastIndex)}, low ${money(low, symbol)}, high ${money(high, symbol)}, now ${money(points.last().close, symbol)}" }
                .pointerInput(points) {
                    fun pick(x: Float) { picked = (x / size.width * points.lastIndex).roundToInt().coerceIn(0, points.lastIndex) }
                    detectHorizontalDragGestures(onDragStart = { pick(it.x) }, onDragEnd = { picked = null }, onDragCancel = { picked = null }) { change, _ ->
                        change.consume(); pick(change.position.x)
                    }
                }
                .pointerInput(points) {
                    detectTapGestures { picked = (it.x / size.width * points.lastIndex).roundToInt().coerceIn(0, points.lastIndex) }
                }
        ) {
            val inset = 12.dp.toPx()
            val span = (high - low).takeIf { it > 0 } ?: 1.0
            fun at(i: Int) = Offset(
                inset / 2 + (size.width - inset) * i / points.lastIndex.coerceAtLeast(1),
                inset + ((high - points[i].close) / span * (size.height - 2 * inset)).toFloat(),
            )
            for (k in 0..2) {
                val y = inset + (size.height - 2 * inset) * k / 2
                drawLine(c.line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            drawPrice(points.indices.map(::at), c.river, 2.5.dp.toPx())
            beads.forEach { (i, stances) ->
                stances.take(4).forEachIndexed { k, stance ->
                    val center = at(i) - Offset(0f, k * 13.dp.toPx())
                    drawCircle(c.ground, 8.dp.toPx(), center)
                    drawCircle(beadColors.getValue(stance), 6.dp.toPx(), center)
                }
            }
            picked?.let {
                val p = at(it)
                drawLine(c.muted, Offset(p.x, 0f), Offset(p.x, size.height), 1.dp.toPx())
                drawCircle(c.ink, 5.dp.toPx(), p)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(day(0), style = MaterialTheme.typography.labelSmall, color = c.muted)
            Text("Low ${money(low, symbol)}, high ${money(high, symbol)}", style = MaterialTheme.typography.labelSmall, color = c.muted)
            Text(day(points.lastIndex), style = MaterialTheme.typography.labelSmall, color = c.muted)
        }
    }
}

/** Price since a stock joined the radar, against a dotted line at the entry price. */
@Composable
fun Sparkline(closes: List<Double>, entry: Double, modifier: Modifier = Modifier) {
    val c = SangamTheme.colors
    if (closes.size < 2) { Spacer(modifier); return }
    Canvas(modifier) {
        val low = minOf(closes.min(), entry); val high = maxOf(closes.max(), entry)
        val pad = 3.dp.toPx()
        fun y(v: Double) = pad + ((high - v) / ((high - low).takeIf { it > 0 } ?: 1.0) * (size.height - 2 * pad)).toFloat()
        drawLine(c.neutral, Offset(0f, y(entry)), Offset(size.width, y(entry)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 4.dp.toPx())))
        drawPrice(closes.mapIndexed { i, v -> Offset(size.width * i / closes.lastIndex, y(v)) }, if (closes.last() >= entry) c.up else c.down, 2.dp.toPx())
    }
}

private fun DrawScope.drawPrice(points: List<Offset>, color: Color, width: Float) {
    val path = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
