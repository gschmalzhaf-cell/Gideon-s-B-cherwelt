package com.gideon.buecherwelt.ui.screens.stats

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gideon.buecherwelt.data.local.ReadingStatus
import com.gideon.buecherwelt.domain.analysis.LengthBucketStat
import com.gideon.buecherwelt.domain.analysis.MonthlyReadingPoint
import com.gideon.buecherwelt.domain.analysis.RatingBucket
import com.gideon.buecherwelt.domain.analysis.SeasonStat
import com.gideon.buecherwelt.domain.analysis.WeekdayStat
import com.gideon.buecherwelt.ui.theme.StarColor
import java.util.Locale

internal fun formatDecimalDe(value: Double, decimals: Int = 1): String =
    String.format(Locale.GERMAN, "%.${decimals}f", value)

internal fun formatIntDe(value: Int): String =
    String.format(Locale.GERMAN, "%,d", value)

/**
 * Interaktives 12-Monats-Verlaufsdiagramm (Bücher oder Seiten) mit optionaler
 * Vorjahres-Vergleichslinie (YoY) und Tap-to-Inspect pro Monat.
 */
@Composable
internal fun MonthlyTrendCanvasChart(
    points: List<MonthlyReadingPoint>,
    metric: TrendMetric,
    showYoY: Boolean,
    selectedMonth: Int?,
    onSelectMonth: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (points.isEmpty()) return

    val primaryColor = MaterialTheme.colorScheme.primary
    val peakColor = MaterialTheme.colorScheme.tertiary
    val yoyColor = MaterialTheme.colorScheme.secondary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)
    val selectedHighlight = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)

    val currentValues = points.map {
        if (metric == TrendMetric.BOOKS) it.booksCount else it.pagesCount
    }
    val prevValues = points.map {
        if (metric == TrendMetric.BOOKS) it.previousYearBooksCount else it.previousYearPagesCount
    }
    val maxCurrent = currentValues.maxOrNull() ?: 0
    val maxPrev = if (showYoY) (prevValues.maxOrNull() ?: 0) else 0
    val maxVal = maxOf(maxCurrent, maxPrev, 1)
    val peakMonth = points.maxByOrNull {
        if (metric == TrendMetric.BOOKS) it.booksCount else it.pagesCount
    }?.takeIf {
        (if (metric == TrendMetric.BOOKS) it.booksCount else it.pagesCount) > 0
    }?.month

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp)
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        if (size.width > 0 && points.isNotEmpty()) {
                            val slotWidth = size.width.toFloat() / points.size
                            val idx = (offset.x / slotWidth).toInt().coerceIn(0, points.lastIndex)
                            onSelectMonth(points[idx].month)
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val topPad = 14.dp.toPx()
                val bottomPad = 8.dp.toPx()
                val chartHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                val slotWidth = size.width / points.size.toFloat()
                val barWidth = (slotWidth * 0.54f).coerceIn(8.dp.toPx(), 22.dp.toPx())
                val corner = CornerRadius(6.dp.toPx(), 6.dp.toPx())

                // Subtle horizontal editorial gridlines (3 levels)
                for (step in 0..2) {
                    val y = topPad + chartHeight * (step / 2f)
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                // Columns + tracks
                points.forEachIndexed { idx, point ->
                    val centerX = slotWidth * idx + slotWidth / 2f
                    val value = currentValues[idx]
                    val fraction = (value.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                    val isSelected = selectedMonth == point.month
                    val isPeak = peakMonth == point.month

                    if (isSelected) {
                        drawRoundRect(
                            color = selectedHighlight,
                            topLeft = Offset(slotWidth * idx + 2.dp.toPx(), topPad - 4.dp.toPx()),
                            size = Size(slotWidth - 4.dp.toPx(), chartHeight + 8.dp.toPx()),
                            cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                        )
                    }

                    // Faint pill background track
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(centerX - barWidth / 2f, topPad),
                        size = Size(barWidth, chartHeight),
                        cornerRadius = corner
                    )

                    if (value > 0) {
                        val barH = (chartHeight * fraction).coerceAtLeast(6.dp.toPx())
                        val topY = topPad + chartHeight - barH
                        val barColor = when {
                            isSelected -> peakColor
                            isPeak -> peakColor
                            else -> primaryColor
                        }
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(barColor, barColor.copy(alpha = 0.72f)),
                                startY = topY,
                                endY = topPad + chartHeight
                            ),
                            topLeft = Offset(centerX - barWidth / 2f, topY),
                            size = Size(barWidth, barH),
                            cornerRadius = corner
                        )
                    }
                }

                // YoY comparison smooth spline + dots
                if (showYoY && maxPrev > 0) {
                    val prevOffsets = points.mapIndexed { idx, _ ->
                        val cx = slotWidth * idx + slotWidth / 2f
                        val frac = (prevValues[idx].toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                        val cy = topPad + chartHeight - (chartHeight * frac)
                        Offset(cx, cy)
                    }
                    val path = Path().apply {
                        moveTo(prevOffsets.first().x, prevOffsets.first().y)
                        for (i in 1 until prevOffsets.size) {
                            val prev = prevOffsets[i - 1]
                            val curr = prevOffsets[i]
                            val midX = (prev.x + curr.x) / 2f
                            cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                        }
                    }
                    drawPath(
                        path = path,
                        color = yoyColor,
                        style = Stroke(
                            width = 2.2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                    prevOffsets.forEachIndexed { idx, pt ->
                        if (prevValues[idx] > 0) {
                            drawCircle(
                                color = yoyColor,
                                radius = 3.2.dp.toPx(),
                                center = pt
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Month labels row (clickable too for accessibility & small fingers)
        Row(modifier = Modifier.fillMaxWidth()) {
            points.forEach { pt ->
                val isSelected = selectedMonth == pt.month
                val isPeak = peakMonth == pt.month
                Text(
                    text = pt.label.take(1) + if (isSelected) pt.label.drop(1) else "",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = if (isSelected) 10.sp else 11.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    fontWeight = if (isSelected || isPeak) FontWeight.Bold else FontWeight.Normal,
                    color = when {
                        isSelected -> MaterialTheme.colorScheme.primary
                        isPeak -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onSelectMonth(pt.month) }
                        .padding(vertical = 2.dp)
                )
            }
        }
    }
}

/**
 * Editorialer Radial-Bogen-Gauge für Prozent- & Score-Metriken (z. B. Konstanz, Reihen, Treue).
 */
@Composable
internal fun RadialArcGauge(
    progress: Float,
    valueText: String,
    label: String,
    subtitle: String? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    size: Dp = 84.dp,
    strokeWidth: Dp = 8.dp,
    modifier: Modifier = Modifier
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "radial_gauge_$label"
    )
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(size)
        ) {
            Canvas(modifier = Modifier.size(size)) {
                val strokePx = strokeWidth.toPx()
                val inset = strokePx / 2f
                val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
                val topLeft = Offset(inset, inset)

                // 240° open editorial gauge arc (starts at 150°)
                drawArc(
                    color = trackColor,
                    startAngle = 150f,
                    sweepAngle = 240f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
                if (animatedProgress > 0.005f) {
                    drawArc(
                        color = accentColor,
                        startAngle = 150f,
                        sweepAngle = 240f * animatedProgress,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                }
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Bewertungs-Histogramm (5 ★ → 1 ★) mit Gold-Akzent, Prozentanteil und klarer Tabular-Ausrichtung.
 */
@Composable
internal fun RatingCalibrationHistogram(
    buckets: List<RatingBucket>,
    modifier: Modifier = Modifier
) {
    val maxCount = buckets.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        buckets.forEach { bucket ->
            val fraction = (bucket.count.toFloat() / maxCount.toFloat()).coerceIn(0f, 1f)
            val barColor = when (bucket.stars) {
                5 -> StarColor
                4 -> MaterialTheme.colorScheme.primary
                3 -> MaterialTheme.colorScheme.secondary
                else -> MaterialTheme.colorScheme.outline
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.width(34.dp)
                ) {
                    Text(
                        text = "${bucket.stars}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = StarColor,
                        modifier = Modifier.size(13.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(10.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    if (bucket.count > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(fraction.coerceAtLeast(0.04f))
                                .clip(CircleShape)
                                .background(barColor)
                        )
                    }
                }
                Text(
                    text = "${bucket.count} (${bucket.sharePct}%)",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(62.dp)
                )
            }
        }
    }
}

/**
 * Buchlänge vs. Bewertung: Kombinierte Säulen (Menge) + Ø-Sterne-Overlay pro Längenklasse.
 */
@Composable
internal fun LengthVsRatingChart(
    buckets: List<LengthBucketStat>,
    comfortZoneKey: String?,
    highestRatedKey: String?,
    modifier: Modifier = Modifier
) {
    val maxCount = buckets.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
    val primary = MaterialTheme.colorScheme.primary
    val gold = MaterialTheme.colorScheme.tertiary
    val track = MaterialTheme.colorScheme.surfaceContainerHigh

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        buckets.forEach { bucket ->
            val isComfort = bucket.key.name == comfortZoneKey && bucket.count > 0
            val isBestRated = bucket.key.name == highestRatedKey && bucket.avgRating != null
            val heightFraction = (bucket.count.toFloat() / maxCount.toFloat()).coerceIn(0f, 1f)

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Rating badge above column
                if (bucket.avgRating != null) {
                    Surface(
                        color = if (isBestRated) StarColor.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = CircleShape,
                        border = if (isBestRated) BorderStroke(1.dp, StarColor.copy(alpha = 0.65f)) else null
                    ) {
                        Text(
                            text = "${formatDecimalDe(bucket.avgRating)} ★",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontFeatureSettings = "tnum"
                            ),
                            fontWeight = if (isBestRated) FontWeight.Bold else FontWeight.Medium,
                            color = if (isBestRated) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                } else {
                    Text(
                        text = "–",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }

                Spacer(Modifier.height(6.dp))

                // Vertical bar track + fill
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.72f)
                        .height(88.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(track),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    if (bucket.count > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(heightFraction.coerceAtLeast(0.10f))
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    Brush.verticalGradient(
                                        colors = if (isComfort) {
                                            listOf(gold, gold.copy(alpha = 0.72f))
                                        } else {
                                            listOf(primary, primary.copy(alpha = 0.72f))
                                        }
                                    )
                                )
                        )
                    }
                    Text(
                        text = "${bucket.count}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = if (bucket.count > 0 && heightFraction >= 0.35f) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = bucket.key.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isComfort) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = bucket.key.rangeLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Kompakte Wochentags-Rhythmus-Säulen (Mo–So).
 */
@Composable
internal fun WeekdayRhythmBars(
    days: List<WeekdayStat>,
    modifier: Modifier = Modifier
) {
    if (days.isEmpty()) return
    val max = days.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
    val peak = days.filter { it.count > 0 }.maxByOrNull { it.count }?.dayOfWeek

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        days.forEach { day ->
            val isPeak = day.dayOfWeek == peak
            val frac = (day.count.toFloat() / max.toFloat()).coerceIn(0f, 1f)
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.7f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    if (day.count > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(frac.coerceAtLeast(0.15f))
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isPeak) MaterialTheme.colorScheme.tertiary
                                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
                                )
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = day.shortLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isPeak) FontWeight.Bold else FontWeight.Normal,
                    color = if (isPeak) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Jahreszeiten-Übersicht (Frühling / Sommer / Herbst / Winter).
 */
@Composable
internal fun SeasonCompassRow(
    seasons: List<SeasonStat>,
    favoriteSeason: String?,
    modifier: Modifier = Modifier
) {
    if (seasons.isEmpty()) return
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        seasons.forEach { season ->
            val isFav = season.label == favoriteSeason && season.booksCount > 0
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                color = if (isFav) {
                    MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
                },
                border = if (isFav) {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f))
                } else null
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = season.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isFav) FontWeight.Bold else FontWeight.Medium,
                        color = if (isFav) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${season.booksCount}",
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (season.booksCount == 1) "Buch" else "Bücher",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Gestapelter Status-Balken (Gelesen · Lesend · Geplant · Abgebrochen).
 */
@Composable
internal fun StatusStackedBar(
    statusCounts: Map<ReadingStatus, Int>,
    modifier: Modifier = Modifier
) {
    val total = statusCounts.values.sum().coerceAtLeast(1)
    val segments = listOf(
        ReadingStatus.READ to MaterialTheme.colorScheme.secondary,
        ReadingStatus.READING to MaterialTheme.colorScheme.primary,
        ReadingStatus.PLANNED to MaterialTheme.colorScheme.tertiary,
        ReadingStatus.ABANDONED to MaterialTheme.colorScheme.error
    )

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            segments.forEach { (status, color) ->
                val count = statusCounts[status] ?: 0
                if (count > 0) {
                    Box(
                        modifier = Modifier
                            .weight(count.toFloat() / total.toFloat())
                            .fillMaxHeight()
                            .background(color)
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            segments.forEach { (status, color) ->
                val count = statusCounts[status] ?: 0
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(color)
                    )
                    Text(
                        text = "${status.label}: $count",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
