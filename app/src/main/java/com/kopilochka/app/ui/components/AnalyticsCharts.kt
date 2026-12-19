package com.kopilochka.app.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kopilochka.app.domain.currency.CurrencyConverter
import com.kopilochka.app.domain.model.DisplayCurrency
import com.kopilochka.app.ui.theme.KopilochkaTheme
import com.kopilochka.app.ui.theme.TabularStyle
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class DonutSlice(
    val id: String,
    val label: String,
    val colorHex: Long,
    val amount: BigDecimal,
    val fraction: Float
)

data class StackedBarSegment(
    val id: String,
    val colorHex: Long,
    val amount: BigDecimal
)

data class StackedBarBucket(
    val key: String,
    val shortLabel: String,
    val fullLabel: String,
    val total: BigDecimal,
    val segments: List<StackedBarSegment>
)

@Composable
fun InteractiveDonutChart(
    slices: List<DonutSlice>,
    totalAmount: BigDecimal,
    primaryCurrency: DisplayCurrency,
    secondaryText: String,
    centerDefaultTitle: String,
    selectedSliceId: String?,
    onSelectSlice: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = KopilochkaTheme.colors
    val density = LocalDensity.current

    if (slices.isEmpty() || totalAmount <= BigDecimal.ZERO) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(220.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Нет операций за этот период",
                style = MaterialTheme.typography.bodySmall,
                color = c.muted
            )
        }
        return
    }

    val selected = slices.firstOrNull { it.id == selectedSliceId }
    val centerTitle = selected?.label ?: centerDefaultTitle
    val centerAmount = selected?.amount ?: totalAmount

    val pctPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = with(density) { 12.sp.toPx() }
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    // Precompute arc ranges for consistent hit-testing and drawing
    val arcRanges = remember(slices) {
        var cursor = -90f
        slices.map { slice ->
            val sweep = (slice.fraction * 360f).coerceAtLeast(0f)
            val start = cursor
            cursor += sweep
            Triple(slice, start, sweep)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(224.dp)
                .pointerInput(arcRanges, selectedSliceId) {
                    detectTapGestures { offset ->
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val dx = offset.x - cx
                        val dy = offset.y - cy
                        val dist = hypot(dx, dy)
                        val minDim = min(size.width, size.height).toFloat()
                        val rInner = minDim * 0.25f
                        val rOuter = minDim * 0.48f
                        if (dist < rInner || dist > rOuter) {
                            onSelectSlice(null)
                            return@detectTapGestures
                        }
                        var deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                        // Normalize to [-90, 270)
                        if (deg < -90f) deg += 360f
                        val hit = arcRanges.firstOrNull { (_, start, sweep) ->
                            deg >= start && deg < start + sweep
                        }?.first
                        if (hit != null) {
                            onSelectSlice(if (selectedSliceId == hit.id) null else hit.id)
                        }
                    }
                }
        ) {
            val canvasSize = size.minDimension
            val baseStroke = 32.dp.toPx()
            val gapWidth = 2.5.dp.toPx()
            val baseRadius = canvasSize / 2f - baseStroke / 2f - 6.dp.toPx()

            arcRanges.forEach { (slice, start, sweep) ->
                val isSelected = selected?.id == slice.id
                val dimmed = selected != null && !isSelected
                val strokeWidth = if (isSelected) baseStroke + 6.dp.toPx() else baseStroke
                val radius = if (isSelected) baseRadius + 2.dp.toPx() else baseRadius
                val topLeft = Offset(size.width / 2f - radius, size.height / 2f - radius)
                val arcSize = Size(radius * 2f, radius * 2f)
                val sliceColor = Color(slice.colorHex).copy(alpha = if (dimmed) 0.30f else 1f)

                if (slice.fraction >= 0.999f) {
                    drawCircle(
                        color = sliceColor,
                        radius = radius,
                        style = Stroke(width = strokeWidth)
                    )
                } else {
                    drawArc(
                        color = sliceColor,
                        startAngle = start,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                    )
                    // Background-colored gap separator along slice boundary
                    val rad = (start * PI / 180.0)
                    val innerR = radius - strokeWidth / 2f - 2f
                    val outerR = radius + strokeWidth / 2f + 2f
                    drawLine(
                        color = c.bg,
                        start = Offset(
                            size.width / 2f + (innerR * cos(rad)).toFloat(),
                            size.height / 2f + (innerR * sin(rad)).toFloat()
                        ),
                        end = Offset(
                            size.width / 2f + (outerR * cos(rad)).toFloat(),
                            size.height / 2f + (outerR * sin(rad)).toFloat()
                        ),
                        strokeWidth = gapWidth
                    )
                }
            }

            // Percentage labels on slices >= 8%
            arcRanges.forEach { (slice, start, sweep) ->
                if (slice.fraction >= 0.08f) {
                    val isSelected = selected?.id == slice.id
                    val dimmed = selected != null && !isSelected
                    val radius = if (isSelected) baseRadius + 2.dp.toPx() else baseRadius
                    val midRad = ((start + sweep / 2f) * PI / 180.0)
                    val lx = size.width / 2f + (radius * cos(midRad)).toFloat()
                    val ly = size.height / 2f + (radius * sin(midRad)).toFloat() + pctPaint.textSize * 0.35f
                    pctPaint.alpha = if (dimmed) 115 else 255
                    drawContext.canvas.nativeCanvas.drawText(
                        "${(slice.fraction * 100).toInt()}%",
                        lx,
                        ly,
                        pctPaint
                    )
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.size(116.dp).padding(top = 34.dp)
        ) {
            Text(
                text = centerTitle,
                style = MaterialTheme.typography.labelSmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Text(
                text = CurrencyConverter.formatDisplayCurrency(centerAmount, primaryCurrency),
                style = MaterialTheme.typography.titleSmall.merge(TabularStyle),
                fontWeight = FontWeight.Bold,
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Text(
                text = secondaryText,
                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun InteractiveStackedBarChart(
    buckets: List<StackedBarBucket>,
    primaryCurrency: DisplayCurrency,
    selectedBarKey: String?,
    onSelectBar: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = KopilochkaTheme.colors
    val density = LocalDensity.current

    if (buckets.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(200.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Нет операций за этот период",
                style = MaterialTheme.typography.bodySmall,
                color = c.muted
            )
        }
        return
    }

    val maxTotal = remember(buckets) {
        buckets.maxOfOrNull { it.total }?.takeIf { it > BigDecimal.ZERO } ?: BigDecimal.ONE
    }

    val axisPaint = remember(density, c.muted) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = c.muted.toArgb()
            textSize = with(density) { 11.5f.sp.toPx() }
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
    }

    val labelPaint = remember(density, c.muted) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = c.muted.toArgb()
            textSize = with(density) { 11.5f.sp.toPx() }
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
    }

    val selectedLabelPaint = remember(density, c.onAccent) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = c.onAccent.toArgb()
            textSize = with(density) { 11.5f.sp.toPx() }
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f) }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(205.dp)
            .pointerInput(buckets, selectedBarKey) {
                detectTapGestures { offset ->
                    val padL = 44.dp.toPx()
                    val padR = 8.dp.toPx()
                    val plotW = (size.width - padL - padR).coerceAtLeast(1f)
                    if (offset.x < padL || offset.x > size.width - padR) {
                        onSelectBar(null)
                        return@detectTapGestures
                    }
                    val colStep = plotW / buckets.size
                    val idx = ((offset.x - padL) / colStep).toInt().coerceIn(0, buckets.lastIndex)
                    val key = buckets[idx].key
                    onSelectBar(if (selectedBarKey == key) null else key)
                }
            }
    ) {
        val padL = 44.dp.toPx()
        val padR = 8.dp.toPx()
        val padT = 14.dp.toPx()
        val padB = 30.dp.toPx()
        val plotW = (size.width - padL - padR).coerceAtLeast(1f)
        val plotH = (size.height - padT - padB).coerceAtLeast(1f)

        // 3 horizontal gridlines (0%, 50%, 100%)
        listOf(0f, 0.5f, 1f).forEach { step ->
            val y = padT + plotH - step * plotH
            drawLine(
                color = c.grid,
                start = Offset(padL, y),
                end = Offset(size.width - padR, y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = if (step == 0f) null else dashEffect
            )
            val tickVal = maxTotal.multiply(BigDecimal.valueOf(step.toDouble()))
            drawContext.canvas.nativeCanvas.drawText(
                formatShortAxis(tickVal, primaryCurrency),
                padL - 8.dp.toPx(),
                y + axisPaint.textSize * 0.35f,
                axisPaint
            )
        }

        val colStep = plotW / buckets.size
        val barW = min(24.dp.toPx(), max(7.dp.toPx(), colStep * 0.56f))
        val segGap = 1.5.dp.toPx()

        buckets.forEachIndexed { idx, bucket ->
            val cx = padL + idx * colStep + colStep / 2f
            val isSelected = selectedBarKey == bucket.key
            val dimmed = selectedBarKey != null && !isSelected
            val alpha = if (dimmed) 0.34f else 1f

            var yCursor = padT + plotH
            val sortedSegs = bucket.segments.sortedByDescending { it.amount }
            sortedSegs.forEachIndexed { sIdx, seg ->
                val ratio = seg.amount.divide(maxTotal, 6, RoundingMode.HALF_UP).toFloat()
                val rawH = max(3.dp.toPx(), ratio * plotH)
                val yTop = max(padT, yCursor - rawH)
                val drawH = (yCursor - yTop).coerceAtLeast(2.dp.toPx())
                val radius = if (sIdx == sortedSegs.lastIndex) 4.dp.toPx() else 1.5.dp.toPx()
                drawRoundRect(
                    color = Color(seg.colorHex).copy(alpha = alpha),
                    topLeft = Offset(cx - barW / 2f, yTop),
                    size = Size(barW, drawH),
                    cornerRadius = CornerRadius(radius, radius)
                )
                yCursor = yTop - segGap
            }

            val showLabel = buckets.size <= 10 || idx % 2 == 0 || isSelected || idx == buckets.lastIndex
            val labelY = size.height - 12.dp.toPx()
            if (isSelected) {
                drawCircle(
                    color = c.accent,
                    radius = 11.dp.toPx(),
                    center = Offset(cx, labelY)
                )
                drawContext.canvas.nativeCanvas.drawText(
                    bucket.shortLabel,
                    cx,
                    labelY + selectedLabelPaint.textSize * 0.36f,
                    selectedLabelPaint
                )
            } else if (showLabel) {
                labelPaint.alpha = if (dimmed) 95 else 255
                drawContext.canvas.nativeCanvas.drawText(
                    bucket.shortLabel,
                    cx,
                    labelY + labelPaint.textSize * 0.36f,
                    labelPaint
                )
            }
        }
    }
}

private fun formatShortAxis(amount: BigDecimal, currency: DisplayCurrency): String {
    val d = amount.toDouble()
    return if (currency == DisplayCurrency.VND) {
        when {
            d >= 1_000_000 -> String.format("%.1fM", d / 1_000_000.0).replace(".0M", "M")
            d >= 1_000 -> "${Math.round(d / 1_000.0)}K"
            else -> "${Math.round(d)}"
        }
    } else {
        CurrencyConverter.formatGrouped(amount, 0)
    }
}
