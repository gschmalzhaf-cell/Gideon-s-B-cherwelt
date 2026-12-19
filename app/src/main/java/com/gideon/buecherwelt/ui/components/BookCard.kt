package com.gideon.buecherwelt.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gideon.buecherwelt.data.local.ReadingStatus
import com.gideon.buecherwelt.domain.model.Book
import com.gideon.buecherwelt.ui.theme.EditorialCardTitleStyle
import com.gideon.buecherwelt.ui.theme.EditorialInk
import com.gideon.buecherwelt.ui.theme.PlayfairDisplay
import com.gideon.buecherwelt.ui.theme.ReadingRibbonColor
import com.gideon.buecherwelt.ui.theme.WarmGoldAccent

@Composable
fun BookCard(
    book: Book,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progressFraction = computeReadingProgressFraction(book)
    val animatedProgress by animateFloatAsState(
        targetValue = progressFraction ?: 0f,
        animationSpec = tween(durationMillis = 360),
        label = "grid_book_progress"
    )

    Card(
        onClick = onClick,
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp, pressedElevation = 4.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 6.dp, top = 6.dp)
            ) {
                BookCover(
                    coverPath = book.coverPath,
                    coverUrl = book.coverUrl,
                    contentDescription = book.title,
                    title = book.title,
                    author = book.author,
                    cornerRadius = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2f / 3f)
                )

                // Lesezeichen-Bändchen oben rechts bei "Lesend"
                if (book.status == ReadingStatus.READING) {
                    Icon(
                        imageVector = Icons.Default.Bookmark,
                        contentDescription = "Aktuell lesend",
                        tint = ReadingRibbonColor,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(end = 5.dp)
                            .size(22.dp)
                    )
                }

                // KI-Fit-Badge oben links, falls vorhanden
                if (book.aiFitScore != null && book.aiFitScore >= 75) {
                    Surface(
                        color = EditorialInk.copy(alpha = 0.84f),
                        shape = RoundedCornerShape(topStart = 4.dp, bottomEnd = 9.dp),
                        border = BorderStroke(0.5.dp, WarmGoldAccent.copy(alpha = 0.65f)),
                        modifier = Modifier.align(Alignment.TopStart)
                    ) {
                        Text(
                            text = "${book.aiFitScore}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFF8E5B8),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                // Serien-Band- oder Universums-Plakette unten links auf dem Cover
                val coverBadgeText = when {
                    book.seriesIndex != null -> "Bd. ${book.seriesIndex}"
                    book.seriesName.isNotBlank() -> book.seriesName.take(12)
                    book.universeName.isNotBlank() -> book.universeName.take(12)
                    else -> null
                }
                if (coverBadgeText != null) {
                    Surface(
                        color = EditorialInk.copy(alpha = 0.86f),
                        shape = CircleShape,
                        border = BorderStroke(0.6.dp, WarmGoldAccent.copy(alpha = 0.72f)),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(
                                start = 6.dp,
                                bottom = if (progressFraction != null) 11.dp else 6.dp
                            )
                    ) {
                        Text(
                            text = coverBadgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFF6DFC6),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }

                // Dezente Fortschrittsleiste unten am Cover für aktuell gelesene Bücher
                if (progressFraction != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 5.dp, vertical = 4.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(EditorialInk.copy(alpha = 0.68f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedProgress.coerceIn(0.04f, 1f))
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(WarmGoldAccent)
                        )
                    }
                }
            }

            // Dezente Holzregal-Kante direkt unter dem Buch
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 1.dp)
                    .height(3.dp)
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.36f),
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                            )
                        ),
                        shape = RoundedCornerShape(2.dp)
                    )
            )

            Column(modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp)) {
                Text(
                    text = book.title,
                    style = EditorialCardTitleStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (book.author.isNotBlank()) {
                    Text(
                        text = book.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 1.dp)
                    )
                }
                val seriesOrUniverseLine = buildSeriesOrUniverseLabel(book)
                if (seriesOrUniverseLine.isNotBlank()) {
                    Text(
                        text = seriesOrUniverseLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if ((book.rating ?: 0) > 0) {
                        StarRating(rating = book.rating!!, size = 12)
                    } else if ((book.spiceLevel ?: 0) > 0) {
                        SpiceFlames(level = book.spiceLevel, iconSize = 11)
                    } else {
                        Spacer(modifier = Modifier.width(2.dp))
                    }
                    StatusChip(status = book.status)
                }
            }
        }
    }
}

@Composable
fun BookListCard(
    book: Book,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progressFraction = computeReadingProgressFraction(book)
    val animatedProgress by animateFloatAsState(
        targetValue = progressFraction ?: 0f,
        animationSpec = tween(durationMillis = 360),
        label = "list_book_progress"
    )

    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp, pressedElevation = 3.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                BookCover(
                    coverPath = book.coverPath,
                    coverUrl = book.coverUrl,
                    contentDescription = book.title,
                    title = book.title,
                    author = book.author,
                    cornerRadius = 9.dp,
                    modifier = Modifier
                        .width(68.dp)
                        .aspectRatio(2f / 3f)
                )
                if (book.status == ReadingStatus.READING) {
                    Icon(
                        imageVector = Icons.Default.Bookmark,
                        contentDescription = "Aktuell lesend",
                        tint = ReadingRibbonColor,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(end = 3.dp)
                            .size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(13.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = PlayfairDisplay,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (book.aiFitScore != null && book.aiFitScore >= 75) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = CircleShape,
                            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "${book.aiFitScore}%",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                if (book.author.isNotBlank()) {
                    Text(
                        text = book.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 1.dp)
                    )
                }

                val seriesLine = buildSeriesOrUniverseLabel(book)
                val metaParts = buildList {
                    if (book.genre.isNotBlank()) add(book.genre)
                    book.pageCount?.takeIf { it > 0 }?.let { add("$it S.") }
                }

                if (seriesLine.isNotBlank() || metaParts.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 5.dp)
                    ) {
                        if (seriesLine.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                shape = CircleShape
                            ) {
                                Text(
                                    text = seriesLine,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (metaParts.isNotEmpty()) {
                            Text(
                                text = metaParts.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (progressFraction != null) {
                    Spacer(modifier = Modifier.height(7.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animatedProgress.coerceIn(0.03f, 1f))
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.tertiary)
                            )
                        }
                        val pct = (progressFraction * 100).toInt()
                        Text(
                            text = "${book.currentPage}/${book.pageCount} ($pct%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(7.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if ((book.rating ?: 0) > 0) {
                            StarRating(rating = book.rating!!, size = 14)
                        }
                        if ((book.spiceLevel ?: 0) > 0) {
                            SpiceFlames(level = book.spiceLevel, iconSize = 13)
                        }
                    }
                    StatusChip(status = book.status)
                }
            }
        }
    }
}

private fun buildSeriesOrUniverseLabel(book: Book): String = buildString {
    if (book.seriesName.isNotBlank()) {
        append(book.seriesName)
        if (book.seriesIndex != null) append(" #${book.seriesIndex}")
    } else if (book.universeName.isNotBlank()) {
        append(book.universeName)
    }
}

private fun computeReadingProgressFraction(book: Book): Float? {
    if (book.status != ReadingStatus.READING) return null
    val total = book.pageCount?.takeIf { it > 0 } ?: return null
    if (book.currentPage <= 0) return null
    return (book.currentPage.toFloat() / total.toFloat()).coerceIn(0f, 1f)
}


