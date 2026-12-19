package com.gideon.buecherwelt.ui.screens.stats

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.gideon.buecherwelt.R
import com.gideon.buecherwelt.di.AppContainer
import com.gideon.buecherwelt.domain.analysis.ActiveReadingItem
import com.gideon.buecherwelt.domain.analysis.AuthorInsight
import com.gideon.buecherwelt.domain.analysis.BookDurationRecord
import com.gideon.buecherwelt.domain.analysis.DeepReadingAnalytics
import com.gideon.buecherwelt.domain.analysis.GenreInsight
import com.gideon.buecherwelt.domain.analysis.InsightAccent
import com.gideon.buecherwelt.domain.analysis.LengthProfileStats
import com.gideon.buecherwelt.domain.analysis.ReadingInsight
import com.gideon.buecherwelt.domain.analysis.ReadingMilestone
import com.gideon.buecherwelt.domain.analysis.ReadingProfile
import com.gideon.buecherwelt.domain.analysis.ReadingVelocityStats
import com.gideon.buecherwelt.domain.analysis.SeriesAndAuthorStats
import com.gideon.buecherwelt.domain.analysis.StaleSubBook
import com.gideon.buecherwelt.domain.analysis.StatsTimeScope
import com.gideon.buecherwelt.domain.analysis.TasteCalibrationStats
import com.gideon.buecherwelt.domain.analysis.TbrHealthStats
import com.gideon.buecherwelt.domain.analysis.TropeInsight
import com.gideon.buecherwelt.domain.model.Book
import com.gideon.buecherwelt.ui.components.BookCover
import com.gideon.buecherwelt.ui.components.SectionHeader
import com.gideon.buecherwelt.ui.navigation.Screen
import com.gideon.buecherwelt.ui.theme.LocalIsDarkTheme
import com.gideon.buecherwelt.ui.theme.PlayfairDisplay
import com.gideon.buecherwelt.ui.theme.SpiceColor
import com.gideon.buecherwelt.ui.theme.StarColor
import com.gideon.buecherwelt.ui.viewModelFactory
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun StatsScreen(
    container: AppContainer,
    navController: NavController? = null
) {
    val viewModel: StatsViewModel = viewModel(
        factory = viewModelFactory { StatsViewModel(container.bookRepository) }
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val profile = uiState.profile
    val deep = uiState.deep
    val extras = uiState.extras
    val isDark = LocalIsDarkTheme.current

    val navigateToBook: (Long) -> Unit = { id ->
        navController?.navigate(Screen.BookDetail.create(id))
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        if (uiState.isLoaded && profile.totalBooks == 0) {
            StatsEmptyState(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
            )
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Flagship Editorial Hero Card (Nano Banana 3)
            item(key = "hero") {
                StatsEditorialHeroCard(
                    profile = profile,
                    deep = deep,
                    isDark = isDark
                )
            }

            // 2. Interactive Time-Scope Segmented Filter
            item(key = "scope_selector") {
                TimeScopeSelector(
                    selectedScope = uiState.selectedScope,
                    currentYear = deep.currentYear,
                    previousYear = deep.previousYear,
                    hasPreviousYearData = deep.hasPreviousYearData,
                    onSelectScope = viewModel::selectScope
                )
            }

            // Gentle info note if scoped year has 0 finished books
            if (uiState.selectedScope != StatsTimeScope.ALL_TIME && deep.hero.readBooksCount == 0) {
                item(key = "empty_scope_hint") {
                    val yearNum = if (uiState.selectedScope == StatsTimeScope.CURRENT_YEAR) {
                        deep.currentYear
                    } else {
                        deep.previousYear
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = "Für $yearNum sind noch keine abgeschlossenen Bücher erfasst – dein aktueller SuB, dein Lesepult und deine Reihen bleiben unten sichtbar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // 3. Persönliche Highlights & Erkenntnisse (data-driven insights)
            if (deep.insights.isNotEmpty()) {
                item(key = "insights_section") {
                    Column {
                        SectionHeader(
                            title = "Erkenntnisse & Muster",
                            modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(end = 4.dp)
                        ) {
                            items(deep.insights, key = { it.id }) { insight ->
                                InsightCard(insight = insight)
                            }
                        }
                    }
                }
            }

            // 4. Lese-DNA & Geschmacks-Kalibrierung (with Nano Banana 3 Exlibris Emblem)
            item(key = "taste_dna") {
                Column {
                    SectionHeader(
                        title = "Lese-DNA & Geschmacks-Kalibrierung",
                        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
                    )
                    TasteCalibrationCard(
                        profile = profile,
                        taste = deep.taste
                    )
                }
            }

            // 5. Lese-Tempo & Rhythmus (Monthly Dual-View Chart + YoY + Velocity + Streaks)
            item(key = "velocity") {
                Column {
                    SectionHeader(
                        title = "Lese-Tempo & Rhythmus",
                        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
                    )
                    ReadingVelocityCard(
                        velocity = deep.velocity,
                        trendMetric = uiState.trendMetric,
                        selectedMonth = uiState.selectedMonth,
                        onSelectMetric = viewModel::selectTrendMetric,
                        onSelectMonth = viewModel::selectMonth,
                        onOpenBook = navigateToBook
                    )
                }
            }

            // 6. Genre-Matrix (Qualität vs. Quantität) & Trope-Affinität
            if (deep.taste.genreMatrix.isNotEmpty() || deep.taste.tropeAffinities.isNotEmpty()) {
                item(key = "genre_trope_matrix") {
                    Column {
                        SectionHeader(
                            title = "Genres & Tropes · Qualität vs. Menge",
                            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
                        )
                        GenreAndTropeCard(
                            taste = deep.taste,
                            selectedGenre = uiState.selectedGenre,
                            onSelectGenre = viewModel::selectGenre
                        )
                    }
                }
            }

            // 7. Buchlänge & Komfortzone
            if (deep.length.booksWithPagesCount > 0) {
                item(key = "length_profile") {
                    Column {
                        SectionHeader(
                            title = "Buchlänge & Komfortzone",
                            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
                        )
                        LengthProfileCard(
                            length = deep.length,
                            onOpenBook = navigateToBook
                        )
                    }
                }
            }

            // 8. SuB-Gesundheit, Prognose & Aktuelles Lesepult
            item(key = "tbr_health") {
                Column {
                    SectionHeader(
                        title = "SuB-Gesundheit & Prognose",
                        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
                    )
                    TbrHealthCard(
                        tbr = deep.tbr,
                        scope = uiState.selectedScope,
                        onOpenBook = navigateToBook
                    )
                }
            }

            // 9. Reihen- & Autoren-Tiefe
            if (deep.seriesAndAuthors.totalSeriesCount > 0 || deep.seriesAndAuthors.topAuthors.isNotEmpty()) {
                item(key = "series_authors") {
                    Column {
                        SectionHeader(
                            title = "Reihen- & Autoren-Tiefe",
                            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
                        )
                        SeriesAndAuthorsCard(
                            stats = deep.seriesAndAuthors,
                            onOpenBook = navigateToBook
                        )
                    }
                }
            }

            // 10. Meilensteine & Rekorde (Bücherturm, Klassiker-Äquivalent, Stufen)
            if (deep.milestones.isNotEmpty()) {
                item(key = "milestones") {
                    Column {
                        SectionHeader(
                            title = "Meilensteine & Rekorde",
                            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
                        )
                        MilestonesCard(milestones = deep.milestones)
                    }
                }
            }

            // 11. Ehrenregal (Lieblingsbücher 4–5 ★)
            if (profile.favorites.isNotEmpty()) {
                item(key = "favorites_shelf") {
                    Column {
                        SectionHeader(
                            title = "Ehrenregal · Lieblingsbücher (${profile.favorites.size})",
                            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
                        )
                        FavoritesShelfRow(
                            favorites = profile.favorites.take(12),
                            onOpenBook = navigateToBook
                        )
                    }
                }
            }

            // 12. Bibliotheks-Bestand, Stimmungen & Datenqualität
            item(key = "library_footer") {
                Column {
                    SectionHeader(
                        title = "Regal-Überblick & Datenqualität",
                        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
                    )
                    LibraryOverviewAndQualityCard(
                        profile = profile,
                        extras = extras
                    )
                }
            }

            item(key = "bottom_spacer") {
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

// =============================================================================
// 1. Flagship Editorial Hero Card (Nano Banana 3)
// =============================================================================

@Composable
private fun StatsEditorialHeroCard(
    profile: ReadingProfile,
    deep: DeepReadingAnalytics,
    isDark: Boolean
) {
    val goldHairline = if (isDark) Color(0xFFDDB968).copy(alpha = 0.28f) else Color(0xFFC89B3C).copy(alpha = 0.28f)
    val scrimBase = if (isDark) Color(0xFF171009) else Color(0xFFFAF5EF)
    val pillBg = if (isDark) Color(0xFF211710).copy(alpha = 0.84f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
    val pillBorder = if (isDark) Color(0xFFDDB968).copy(alpha = 0.28f) else MaterialTheme.colorScheme.outlineVariant

    val scopeSubtitle = when (deep.scope) {
        StatsTimeScope.ALL_TIME -> "Gesamte Chronik · ${deep.hero.totalBooksInLibrary} Werke im Regal"
        StatsTimeScope.CURRENT_YEAR -> "Lesejahr ${deep.currentYear} im Fokus"
        StatsTimeScope.PREVIOUS_YEAR -> "Rückblick auf das Lesejahr ${deep.previousYear}"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 196.dp),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, goldHairline),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(
                    id = if (isDark) R.drawable.nb3_stats_hero_dark else R.drawable.nb3_stats_hero_light
                ),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.CenterEnd,
                modifier = Modifier.matchParentSize()
            )
            // Horizontal legibility scrim (left 52% calm -> right artwork visible)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to scrimBase.copy(alpha = if (isDark) 0.90f else 0.92f),
                            0.48f to scrimBase.copy(alpha = if (isDark) 0.62f else 0.68f),
                            0.78f to scrimBase.copy(alpha = if (isDark) 0.12f else 0.08f),
                            1.0f to Color.Transparent
                        )
                    )
            )
            // Bottom lip scrim so full-width KPI pills remain crisp over artwork
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.55f to Color.Transparent,
                            1.0f to scrimBase.copy(alpha = if (isDark) 0.78f else 0.72f)
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "LESE-CHRONIK · ANALYTIK",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                        shape = CircleShape
                    ) {
                        Text(
                            text = profile.archetype.badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(0.76f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "Deine Lese-Statistik",
                        style = MaterialTheme.typography.headlineSmall,
                        fontFamily = PlayfairDisplay,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = scopeSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(2.dp))

                // Headline KPI Trio Pills (tabular numerals)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HeroKpiPill(
                        value = "${deep.hero.readBooksCount}",
                        label = if (deep.hero.readBooksCount == 1) "Buch gelesen" else "Bücher gelesen",
                        subValue = if (deep.hero.completionRatePct > 0) "${deep.hero.completionRatePct}% Quote" else null,
                        bg = pillBg,
                        border = pillBorder,
                        modifier = Modifier.weight(1f)
                    )
                    HeroKpiPill(
                        value = formatIntDe(deep.hero.totalPagesRead),
                        label = "Seiten",
                        subValue = if (deep.hero.estimatedReadingHours > 0) "~${formatDecimalDe(deep.hero.estimatedReadingHours)} Std." else null,
                        bg = pillBg,
                        border = pillBorder,
                        modifier = Modifier.weight(1f)
                    )
                    HeroKpiPill(
                        value = deep.hero.avgRating?.let { "${formatDecimalDe(it)} ★" } ?: "–",
                        label = "Ø Bewertung",
                        subValue = deep.hero.pagesPerDay?.let { "${it.roundToInt()} S./Tag" },
                        bg = pillBg,
                        border = pillBorder,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroKpiPill(
    value: String,
    label: String,
    subValue: String?,
    bg: Color,
    border: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(1.dp, border)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subValue.isNullOrBlank()) {
                Text(
                    text = subValue,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// =============================================================================
// 2. Time-Scope Segmented Control
// =============================================================================

@Composable
private fun TimeScopeSelector(
    selectedScope: StatsTimeScope,
    currentYear: Int,
    previousYear: Int,
    hasPreviousYearData: Boolean,
    onSelectScope: (StatsTimeScope) -> Unit
) {
    val options = listOf(
        StatsTimeScope.ALL_TIME to "Alle Zeit",
        StatsTimeScope.CURRENT_YEAR to "$currentYear",
        StatsTimeScope.PREVIOUS_YEAR to "$previousYear"
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { (scope, label) ->
                val selected = selectedScope == scope
                val dimmed = scope == StatsTimeScope.PREVIOUS_YEAR && !hasPreviousYearData && !selected
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .clickable { onSelectScope(scope) },
                    shape = CircleShape,
                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = when {
                            selected -> MaterialTheme.colorScheme.onPrimary
                            dimmed -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp)
                    )
                }
            }
        }
    }
}

// =============================================================================
// 3. Insights Carousel
// =============================================================================

@Composable
private fun InsightCard(insight: ReadingInsight) {
    val accentColor = when (insight.accent) {
        InsightAccent.PRIMARY -> MaterialTheme.colorScheme.primary
        InsightAccent.GOLD -> MaterialTheme.colorScheme.tertiary
        InsightAccent.SECONDARY -> MaterialTheme.colorScheme.secondary
        InsightAccent.SPICE -> SpiceColor
        InsightAccent.ALERT -> MaterialTheme.colorScheme.error
    }

    Card(
        modifier = Modifier.width(268.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(114.dp)
                    .background(accentColor)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = insight.category.uppercase(Locale.GERMAN),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            letterSpacing = 0.6.sp
                        ),
                        fontWeight = FontWeight.Bold,
                        color = accentColor
                    )
                }
                Text(
                    text = insight.headline,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = PlayfairDisplay,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = insight.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// =============================================================================
// 4. Lese-DNA & Geschmacks-Kalibrierung Card (with Nano Banana 3 Emblem)
// =============================================================================

@Composable
private fun TasteCalibrationCard(
    profile: ReadingProfile,
    taste: TasteCalibrationStats
) {
    EditorialCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Inlaid Nano Banana 3 Exlibris Seal Medallion
            Image(
                painter = painterResource(id = R.drawable.nb3_reading_dna_emblem),
                contentDescription = "Exlibris Lese-DNA Emblem",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .border(
                        width = 1.5.dp,
                        color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f),
                        shape = CircleShape
                    )
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "EXLIBRIS · LESE-ARCHETYP",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        letterSpacing = 0.8.sp
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = profile.archetype.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = PlayfairDisplay,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = profile.archetype.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        // Critic Calibration Banner
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = taste.criticProfileTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = PlayfairDisplay,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (taste.ratedBooksCount > 0) {
                        Text(
                            text = "${taste.ratedBooksCount} bewertet",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Text(
                    text = taste.criticProfileSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Calibration KPI pills: 5★ Rate, DNF Rate, Ø Spice
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompactMetricTile(
                label = "5★-Quote",
                value = taste.fiveStarRatePct?.let { "$it %" } ?: "–",
                subLabel = "${taste.fiveStarCount}× 5 Sterne",
                modifier = Modifier.weight(1f)
            )
            CompactMetricTile(
                label = "Abbruch-Quote",
                value = taste.dnfRatePct?.let { "$it %" } ?: "–",
                subLabel = "${taste.dnfCount} DNF",
                modifier = Modifier.weight(1f)
            )
            CompactMetricTile(
                label = "Ø Spice",
                value = taste.avgSpice?.let { "${formatDecimalDe(it)}/5" } ?: "–",
                subLabel = if (taste.avgSpice != null) "Intensität" else "Kein Wert",
                modifier = Modifier.weight(1f)
            )
        }

        if (taste.ratedBooksCount > 0) {
            Spacer(Modifier.height(2.dp))
            RatingCalibrationHistogram(buckets = taste.ratingDistribution)
        }
    }
}

// =============================================================================
// 5. Lese-Tempo & Rhythmus Card
// =============================================================================

@Composable
private fun ReadingVelocityCard(
    velocity: ReadingVelocityStats,
    trendMetric: TrendMetric,
    selectedMonth: Int?,
    onSelectMetric: (TrendMetric) -> Unit,
    onSelectMonth: (Int) -> Unit,
    onOpenBook: (Long) -> Unit
) {
    EditorialCard {
        // Header + Dual-View Toggle (Bücher / Seiten)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Monatsverlauf ${velocity.monthlyTrendYear}",
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = PlayfairDisplay,
                    fontWeight = FontWeight.Bold
                )
                if (velocity.hasYoYComparison) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondary)
                        )
                        Text(
                            text = "Linie = Vorjahr (${velocity.monthlyTrendYear - 1})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Row(modifier = Modifier.padding(3.dp)) {
                    TrendMetric.entries.forEach { metric ->
                        val active = metric == trendMetric
                        Surface(
                            shape = CircleShape,
                            color = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onSelectMetric(metric) }
                        ) {
                            Text(
                                text = metric.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }

        // Interactive Canvas Chart
        MonthlyTrendCanvasChart(
            points = velocity.monthlyTrend,
            metric = trendMetric,
            showYoY = velocity.hasYoYComparison,
            selectedMonth = selectedMonth,
            onSelectMonth = onSelectMonth
        )

        // Tap-to-inspect detail pill for selected month
        val inspectedPoint = velocity.monthlyTrend.firstOrNull { it.month == selectedMonth }
        AnimatedVisibility(visible = inspectedPoint != null) {
            if (inspectedPoint != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${inspectedPoint.label} ${inspectedPoint.year}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = buildString {
                                append("${inspectedPoint.booksCount} Bücher · ${formatIntDe(inspectedPoint.pagesCount)} S.")
                                if (velocity.hasYoYComparison) {
                                    val delta = inspectedPoint.booksCount - inspectedPoint.previousYearBooksCount
                                    val sign = if (delta > 0) "+" else ""
                                    append(" (Vorjahr: ${inspectedPoint.previousYearBooksCount}, $sign$delta)")
                                }
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        // Velocity Metrics + Radial Consistency Gauge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadialArcGauge(
                progress = velocity.consistencyScore / 100f,
                valueText = "${velocity.consistencyScore}",
                label = "Konstanz",
                subtitle = velocity.consistencyLabel,
                accentColor = MaterialTheme.colorScheme.secondary,
                size = 82.dp
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactMetricTile(
                        label = "Seiten / Tag",
                        value = velocity.pagesPerDay?.let { formatDecimalDe(it) } ?: "–",
                        subLabel = velocity.booksPerMonth?.let { "${formatDecimalDe(it)} B./Mon." } ?: "Kein Tempo",
                        modifier = Modifier.weight(1f)
                    )
                    CompactMetricTile(
                        label = "Ø Tage / Buch",
                        value = velocity.avgDaysPerBook?.let { formatDecimalDe(it) } ?: "–",
                        subLabel = velocity.medianDaysPerBook?.let { "Median ${formatDecimalDe(it)} T." } ?: "Start/Ende fehlt",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactMetricTile(
                        label = "Monats-Streak",
                        value = "${velocity.currentMonthStreak} Mon.",
                        subLabel = "Rekord: ${velocity.longestMonthStreak} Mon.",
                        modifier = Modifier.weight(1f)
                    )
                    CompactMetricTile(
                        label = "Aktive Monate",
                        value = "${velocity.activeMonthsCount}",
                        subLabel = velocity.bestMonth?.let { "Peak: ${it.label} (${it.booksCount})" } ?: "–",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Fastest & Slowest reads (when start/finish timestamps exist)
        if (velocity.fastestRead != null || velocity.slowestRead != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                velocity.fastestRead?.let { fast ->
                    DurationExtremeTile(
                        badge = "Schnellster Read",
                        icon = Icons.Default.Bolt,
                        accent = MaterialTheme.colorScheme.tertiary,
                        record = fast,
                        onClick = { onOpenBook(fast.book.id) },
                        modifier = Modifier.weight(1f)
                    )
                }
                velocity.slowestRead?.let { slow ->
                    DurationExtremeTile(
                        badge = "Genießer-Read",
                        icon = Icons.Default.HourglassBottom,
                        accent = MaterialTheme.colorScheme.secondary,
                        record = slow,
                        onClick = { onOpenBook(slow.book.id) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Weekday & Season patterns
        val hasWeekdayData = velocity.weekdayDistribution.any { it.count > 0 }
        val hasSeasonData = velocity.seasonDistribution.any { it.booksCount > 0 }
        if (hasWeekdayData || hasSeasonData) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            if (hasWeekdayData) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Lese-Wochentage",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    velocity.favoriteWeekday?.let { fav ->
                        Text(
                            text = "Lieblingstag: $fav",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                WeekdayRhythmBars(days = velocity.weekdayDistribution)
            }
            if (hasSeasonData) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Jahreszeiten-Rhythmus",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    velocity.favoriteSeason?.let { fav ->
                        Text(
                            text = "Stärkste Zeit: $fav",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                SeasonCompassRow(
                    seasons = velocity.seasonDistribution,
                    favoriteSeason = velocity.favoriteSeason
                )
            }
        }

        // Multi-Year History comparison when >= 2 years exist
        if (velocity.yearlyTotals.size >= 2) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Text(
                text = "Jahres-Chronik im Vergleich",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            val maxYearBooks = velocity.yearlyTotals.maxOf { it.booksCount }.coerceAtLeast(1)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                velocity.yearlyTotals.sortedByDescending { it.year }.take(5).forEach { y ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${y.year}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(42.dp)
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth((y.booksCount.toFloat() / maxYearBooks).coerceAtLeast(0.05f))
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                        }
                        Text(
                            text = "${y.booksCount} B. · ${formatIntDe(y.pagesCount)} S.",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.End
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DurationExtremeTile(
    badge: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    record: BookDurationRecord,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    maxLines = 1
                )
            }
            Text(
                text = record.book.title,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = PlayfairDisplay,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val daysLabel = if (record.days < 1.0) "< 1 Tag" else "${formatDecimalDe(record.days)} Tage"
            val paceLabel = record.pagesPerDay?.let { " · ${it.roundToInt()} S./T." }.orEmpty()
            Text(
                text = "$daysLabel$paceLabel",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// =============================================================================
// 6. Genre Quality-vs-Quantity Matrix & Trope Affinity
// =============================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenreAndTropeCard(
    taste: TasteCalibrationStats,
    selectedGenre: String?,
    onSelectGenre: (String) -> Unit
) {
    EditorialCard {
        // Sweet Spot Callout
        val sweet = taste.sweetSpotGenre
        val most = taste.mostReadGenre
        if (sweet != null && sweet.avgRating != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.EmojiEvents,
                        contentDescription = null,
                        tint = StarColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Sweet-Spot-Genre: ${sweet.name} (${formatDecimalDe(sweet.avgRating)} ★)",
                            style = MaterialTheme.typography.titleSmall,
                            fontFamily = PlayfairDisplay,
                            fontWeight = FontWeight.Bold
                        )
                        val note = if (most != null && !most.name.equals(sweet.name, ignoreCase = true)) {
                            "Meistgelesen: ${most.name} (${most.bookCount}×) · Höchste Qualität: ${sweet.name}"
                        } else {
                            "Sowohl dein Spitzenreiter nach Menge als auch nach Bewertung!"
                        }
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Interactive Genre Quality vs Quantity Matrix
        if (taste.genreMatrix.isNotEmpty()) {
            val maxGenreCount = taste.genreMatrix.maxOf { it.bookCount }.coerceAtLeast(1)
            Text(
                text = "Genre-Matrix (antippen für Details)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                taste.genreMatrix.forEach { g ->
                    val expanded = selectedGenre == g.name
                    val isSweet = sweet?.name == g.name
                    GenreMatrixRow(
                        genre = g,
                        maxCount = maxGenreCount,
                        isSweetSpot = isSweet,
                        expanded = expanded,
                        onClick = { onSelectGenre(g.name) }
                    )
                }
            }
        }

        // Subgenres
        if (taste.subgenreTop.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Text(
                text = "Subgenres",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                taste.subgenreTop.forEach { sg ->
                    val ratingTxt = sg.avgRating?.let { " · ${formatDecimalDe(it)}★" }.orEmpty()
                    EditorialTagPill(text = "${sg.name} (${sg.bookCount})$ratingTxt")
                }
            }
        }

        // Trope Affinity: 4★+ Garanten vs Top vs Enttäuschungen
        if (taste.tropeAffinities.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Text(
                text = "Trope-Affinität & Trefferquote",
                style = MaterialTheme.typography.titleMedium,
                fontFamily = PlayfairDisplay,
                fontWeight = FontWeight.Bold
            )
            if (taste.topRatedTropes.isNotEmpty()) {
                Text(
                    text = "Deine Spitzen-Garanten (Ø 4,0★+)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    taste.topRatedTropes.forEach { t ->
                        TropeAffinityPill(
                            trope = t,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                            accentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            Text(
                text = "Häufigste Tropes",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                taste.tropeAffinities.take(10).forEach { t ->
                    TropeAffinityPill(
                        trope = t,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        accentColor = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if (taste.disappointingTropes.isNotEmpty()) {
                Text(
                    text = "Eher kritisch (≤ 3,2★ oder Abbruch)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    taste.disappointingTropes.forEach { t ->
                        TropeAffinityPill(
                            trope = t,
                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                            accentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }

        // Spice vs Rating strip
        if (taste.spiceRatingCorrelation.size >= 2) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.LocalFireDepartment,
                    contentDescription = null,
                    tint = SpiceColor,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Spice-Kompass (Menge & Ø Bewertung)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                taste.spiceRatingCorrelation.forEach { sp ->
                    val ratingSuffix = sp.avgRating?.let { " · ${formatDecimalDe(it)}★" }.orEmpty()
                    EditorialTagPill(
                        text = "Spice ${sp.level}: ${sp.count}×$ratingSuffix",
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                }
            }
        }
    }
}

@Composable
private fun GenreMatrixRow(
    genre: GenreInsight,
    maxCount: Int,
    isSweetSpot: Boolean,
    expanded: Boolean,
    onClick: () -> Unit
) {
    val barFraction = (genre.bookCount.toFloat() / maxCount.toFloat()).coerceIn(0.05f, 1f)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (expanded) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.42f)
        }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = genre.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isSweetSpot) {
                        Surface(
                            color = StarColor.copy(alpha = 0.22f),
                            shape = CircleShape
                        ) {
                            Text(
                                text = "Top ★",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${genre.bookCount} (${genre.sharePct}%)",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (genre.avgRating != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, StarColor.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "${formatDecimalDe(genre.avgRating)} ★",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(barFraction)
                        .clip(CircleShape)
                        .background(
                            if (isSweetSpot) MaterialTheme.colorScheme.tertiary
                            else MaterialTheme.colorScheme.primary
                        )
                )
            }

            AnimatedVisibility(visible = expanded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Gelesen: ${genre.readCount} · 5★: ${genre.fiveStarCount}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val extraMeta = buildList {
                        genre.avgPages?.let { add("Ø $it S.") }
                        genre.avgSpice?.let { add("Spice ${formatDecimalDe(it)}") }
                    }.joinToString(" · ")
                    if (extraMeta.isNotBlank()) {
                        Text(
                            text = extraMeta,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TropeAffinityPill(
    trope: TropeInsight,
    containerColor: Color,
    accentColor: Color
) {
    val ratingText = trope.avgRating?.let { " · ${formatDecimalDe(it)}★" }.orEmpty()
    Surface(
        shape = CircleShape,
        color = containerColor
    ) {
        Text(
            text = "${trope.name} (${trope.count})$ratingText",
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Medium,
            color = accentColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

// =============================================================================
// 7. Buchlänge & Komfortzone
// =============================================================================

@Composable
private fun LengthProfileCard(
    length: LengthProfileStats,
    onOpenBook: (Long) -> Unit
) {
    EditorialCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Umfang vs. Bewertung",
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = PlayfairDisplay,
                    fontWeight = FontWeight.Bold
                )
                val comfortLabel = length.comfortZoneBucket?.let {
                    "Komfortzone: ${it.key.label} (${it.key.rangeLabel})"
                } ?: "${length.booksWithPagesCount} Bücher mit Seitenzahl"
                Text(
                    text = comfortLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            length.avgPageCount?.let { avg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = "Ø $avg S.",
                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        length.avgPageCountFiveStar?.let { avg5 ->
                            Text(
                                text = "5★: Ø $avg5 S.",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        LengthVsRatingChart(
            buckets = length.buckets,
            comfortZoneKey = length.comfortZoneBucket?.key?.name,
            highestRatedKey = length.highestRatedBucket?.key?.name
        )

        if (length.shortestBook != null || length.longestBook != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                length.shortestBook?.let { shortBook ->
                    LengthExtremeBookTile(
                        label = "Kürzestes Buch",
                        book = shortBook,
                        onClick = { onOpenBook(shortBook.id) },
                        modifier = Modifier.weight(1f)
                    )
                }
                length.longestBook?.let { longBook ->
                    LengthExtremeBookTile(
                        label = "Dickster Wälzer",
                        book = longBook,
                        onClick = { onOpenBook(longBook.id) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun LengthExtremeBookTile(
    label: String,
    book: Book,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookCover(
                coverPath = book.coverPath,
                coverUrl = book.coverUrl,
                contentDescription = book.title,
                title = book.title,
                author = book.author,
                cornerRadius = 5.dp,
                modifier = Modifier
                    .width(34.dp)
                    .aspectRatio(2f / 3f)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = PlayfairDisplay,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${book.pageCount ?: 0} Seiten",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// =============================================================================
// 8. SuB-Gesundheit, Prognose & Lesepult
// =============================================================================

@Composable
private fun TbrHealthCard(
    tbr: TbrHealthStats,
    scope: StatsTimeScope,
    onOpenBook: (Long) -> Unit
) {
    EditorialCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Stapel ungelesener Bücher",
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = PlayfairDisplay,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Prognose: ${tbr.burnDownLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
            }
            val positive = tbr.netSubDelta <= 0 || tbr.subCount == 0
            Surface(
                shape = CircleShape,
                color = if (positive) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.tertiaryContainer
                }
            ) {
                Text(
                    text = tbr.healthStatusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (positive) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    },
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        // SuB KPI Trio
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompactMetricTile(
                label = "Auf dem SuB",
                value = "${tbr.subCount}",
                subLabel = if (tbr.subCount == 1) "ungelesenes Buch" else "ungelesene Bücher",
                modifier = Modifier.weight(1f)
            )
            CompactMetricTile(
                label = "SuB-Umfang",
                value = formatIntDe(tbr.subTotalPages),
                subLabel = "~${formatDecimalDe(tbr.subEstimatedHours)} Std.",
                modifier = Modifier.weight(1f)
            )
            val deltaSign = if (tbr.netSubDelta > 0) "+" else ""
            CompactMetricTile(
                label = if (scope == StatsTimeScope.ALL_TIME) "Bilanz gesamt" else "Bilanz Zeitraum",
                value = "$deltaSign${tbr.netSubDelta}",
                subLabel = "+${tbr.addedInScopeCount} / −${tbr.finishedInScopeCount}",
                modifier = Modifier.weight(1f)
            )
        }

        // Currently Reading Overview
        if (tbr.currentlyReadingBooks.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Aktuell auf dem Lesepult (${tbr.currentlyReadingBooks.size})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tbr.currentlyReadingBooks.take(4).forEach { item ->
                    ActiveReadingRow(item = item, onClick = { onOpenBook(item.book.id) })
                }
            }
        }

        // Dust Collectors ("Staubfänger" / SuB-Veteranen)
        if (tbr.dustCollectors.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "SuB-Veteranen („Staubfänger“)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tbr.dustCollectors.take(4).forEach { stale ->
                    StaleSubRow(stale = stale, onClick = { onOpenBook(stale.book.id) })
                }
            }
        }
    }
}

@Composable
private fun ActiveReadingRow(item: ActiveReadingItem, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookCover(
                coverPath = item.book.coverPath,
                coverUrl = item.book.coverUrl,
                contentDescription = item.book.title,
                title = item.book.title,
                author = item.book.author,
                cornerRadius = 5.dp,
                modifier = Modifier
                    .width(38.dp)
                    .aspectRatio(2f / 3f)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.book.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = PlayfairDisplay,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (item.progressPct != null) {
                        Text(
                            text = "${item.progressPct} %",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (item.progressPct != null) {
                    LinearProgressIndicator(
                        progress = { item.progressPct / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                    )
                }
                val meta = buildString {
                    if (item.totalPages != null) {
                        append("Seite ${item.currentPage} / ${item.totalPages}")
                        item.estimatedRemainingHours?.let { append(" · noch ~${formatDecimalDe(it)} Std.") }
                    } else if (item.currentPage > 0) {
                        append("Aktuell auf Seite ${item.currentPage}")
                    } else {
                        append(item.book.author.ifBlank { "Im Lesepult" })
                    }
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StaleSubRow(stale: StaleSubBook, onClick: () -> Unit) {
    val ageLabel = when {
        stale.daysOnSub >= 365 -> "${formatDecimalDe(stale.daysOnSub / 365.0)} J."
        stale.daysOnSub >= 60 -> "${stale.daysOnSub / 30} Mon."
        else -> "${stale.daysOnSub} T."
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stale.book.title,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = PlayfairDisplay,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (stale.book.author.isNotBlank()) {
                Text(
                    text = stale.book.author,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
        ) {
            Text(
                text = "wartet $ageLabel",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
            )
        }
    }
}

// =============================================================================
// 9. Reihen- & Autoren-Tiefe
// =============================================================================

@Composable
private fun SeriesAndAuthorsCard(
    stats: SeriesAndAuthorStats,
    onOpenBook: (Long) -> Unit
) {
    EditorialCard {
        // Dual Radial Gauges: Series Completion & Author Loyalty
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            RadialArcGauge(
                progress = stats.seriesCompletionRatePct / 100f,
                valueText = "${stats.seriesCompletionRatePct}%",
                label = "Reihen-Fortschritt",
                subtitle = "${stats.completedSeriesCount}/${stats.totalSeriesCount} komplett",
                accentColor = MaterialTheme.colorScheme.primary,
                size = 86.dp,
                modifier = Modifier.weight(1f)
            )
            RadialArcGauge(
                progress = stats.repeatAuthorRatioPct / 100f,
                valueText = "${stats.repeatAuthorRatioPct}%",
                label = "Autoren-Treue",
                subtitle = stats.loyaltyLabel,
                accentColor = MaterialTheme.colorScheme.tertiary,
                size = 86.dp,
                modifier = Modifier.weight(1f)
            )
        }

        // Active unfinished series (or all series preview)
        val seriesToShow = stats.activeUnfinishedSeries.ifEmpty { stats.allSeries }.take(6)
        if (seriesToShow.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (stats.activeUnfinishedSeries.isNotEmpty()) {
                        "Laufende Reihen (${stats.activeUnfinishedSeries.size})"
                    } else {
                        "Deine Buchreihen (${stats.totalSeriesCount})"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                if (stats.totalMissingVolumes > 0) {
                    Text(
                        text = "${stats.totalMissingVolumes} Bände fehlen",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                seriesToShow.forEach { sp ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = sp.seriesName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = PlayfairDisplay,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${sp.readCount}/${sp.totalOwned} gelesen",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        LinearProgressIndicator(
                            progress = { sp.progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                        sp.nextUnreadBook?.let { next ->
                            Text(
                                text = "Nächster Band: ${next.title}" +
                                    (next.seriesIndex?.let { " (#$it)" } ?: ""),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onOpenBook(next.id) }
                                    .padding(vertical = 2.dp)
                            )
                        }
                        if (sp.missingIndices.isNotEmpty()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Fehlt im Regal: ${sp.missingIndices.joinToString(", ") { "Band $it" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top Authors Leaderboard
        if (stats.topAuthors.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Lieblingsautor:innen",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${stats.uniqueAuthorsCount} gesamt · ${stats.repeatAuthorsCount} mehrfach",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                stats.topAuthors.take(6).forEachIndexed { idx, author ->
                    AuthorLeaderboardRow(rank = idx + 1, author = author)
                }
            }
        }
    }
}

@Composable
private fun AuthorLeaderboardRow(rank: Int, author: AuthorInsight) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = if (rank == 1) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(26.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "$rank",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = if (rank == 1) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = author.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val sub = buildString {
                append("${author.readCount} gelesen / ${author.totalBooks} im Regal")
                if (author.totalPages > 0) append(" · ${formatIntDe(author.totalPages)} S.")
            }
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (author.avgRating != null) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Text(
                    text = "${formatDecimalDe(author.avgRating)} ★",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = StarColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

// =============================================================================
// 10. Meilensteine & Rekorde
// =============================================================================

@Composable
private fun MilestonesCard(milestones: List<ReadingMilestone>) {
    EditorialCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            milestones.forEachIndexed { idx, ms ->
                if (idx > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                }
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (ms.isUnlocked) Icons.Default.CheckCircle else Icons.Default.EmojiEvents,
                                contentDescription = null,
                                tint = if (ms.isUnlocked) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = ms.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = PlayfairDisplay,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (ms.isUnlocked) {
                                MaterialTheme.colorScheme.tertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            }
                        ) {
                            Text(
                                text = ms.badge,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                fontWeight = FontWeight.SemiBold,
                                color = if (ms.isUnlocked) {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = ms.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = ms.valueText,
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    LinearProgressIndicator(
                        progress = { ms.progressFraction },
                        color = if (ms.isUnlocked) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                    )
                }
            }
        }
    }
}

// =============================================================================
// 11. Ehrenregal (Favorites Showcase)
// =============================================================================

@Composable
private fun FavoritesShelfRow(
    favorites: List<Book>,
    onOpenBook: (Long) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(end = 4.dp)
    ) {
        items(favorites, key = { it.id }) { book ->
            Card(
                modifier = Modifier
                    .width(108.dp)
                    .clickable { onOpenBook(book.id) },
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
            ) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        BookCover(
                            coverPath = book.coverPath,
                            coverUrl = book.coverUrl,
                            contentDescription = book.title,
                            title = book.title,
                            author = book.author,
                            cornerRadius = 7.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2f / 3f)
                        )
                        Surface(
                            color = Color(0xCC211710),
                            shape = CircleShape,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                        ) {
                            Text(
                                text = "${book.rating ?: 5}★",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontFeatureSettings = "tnum"
                                ),
                                fontWeight = FontWeight.Bold,
                                color = StarColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = PlayfairDisplay,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (book.author.isNotBlank()) {
                        Text(
                            text = book.author,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

// =============================================================================
// 12. Regal-Überblick, Stimmungen & Datenqualität
// =============================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryOverviewAndQualityCard(
    profile: ReadingProfile,
    extras: StatsExtras
) {
    EditorialCard {
        Text(
            text = "Bestands-Verteilung (${profile.totalBooks} Werke)",
            style = MaterialTheme.typography.titleMedium,
            fontFamily = PlayfairDisplay,
            fontWeight = FontWeight.Bold
        )
        StatusStackedBar(statusCounts = extras.statusCounts)

        if (extras.topMoods.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Text(
                text = "Stimmungen & Erzähltempo",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                extras.topMoods.take(6).forEach { (mood, count) ->
                    EditorialTagPill(text = "$mood ($count)")
                }
            }
            if (extras.pacingDistribution.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    extras.pacingDistribution.take(4).forEach { (pace, count) ->
                        EditorialTagPill(
                            text = "$pace · $count",
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        )
                    }
                }
            }
        }

        if (extras.languages.isNotEmpty() || extras.yearDecades.isNotEmpty() || profile.topPublishers.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            if (extras.languages.isNotEmpty()) {
                Text(
                    text = "Sprachen",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    extras.languages.forEach { (lang, count) ->
                        EditorialTagPill(text = "$lang ($count)")
                    }
                }
            }
            if (extras.yearDecades.isNotEmpty()) {
                Text(
                    text = "Erscheinungs-Dekaden",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    extras.yearDecades.forEach { (dec, count) ->
                        EditorialTagPill(text = "$dec · $count")
                    }
                }
            }
            if (profile.topPublishers.isNotEmpty()) {
                Text(
                    text = "Häufigste Verlage",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    profile.topPublishers.forEach { (pub, _) ->
                        EditorialTagPill(text = pub)
                    }
                }
            }
        }

        // Data Quality Completeness Ring + Missing Field Summary
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        val dq = extras.dataQuality
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadialArcGauge(
                progress = dq.completenessPct / 100f,
                valueText = "${dq.completenessPct}%",
                label = "Datenqualität",
                accentColor = if (dq.completenessPct >= 80) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.tertiary
                },
                size = 76.dp,
                strokeWidth = 7.dp
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                QualityMiniRow("Ohne Cover", dq.missingCover)
                QualityMiniRow("Ohne Seitenzahl", dq.missingPages)
                QualityMiniRow("Ohne Bewertung", dq.missingRating)
                QualityMiniRow("Ohne Genre", dq.missingGenre)
                QualityMiniRow("Ohne Klappentext", dq.missingDescription)
            }
        }
        Text(
            text = "Tipp: Über „Details recherchieren“ lassen sich fehlende Angaben automatisch anreichern.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun QualityMiniRow(label: String, missing: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = if (missing == 0) "komplett" else "$missing fehlen",
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = if (missing == 0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
        )
    }
}

// =============================================================================
// Empty State (with Nano Banana 3 Framed Bookplate Illustration)
// =============================================================================

@Composable
private fun StatsEmptyState(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.nb3_empty_library),
                    contentDescription = "Leeres Bücherregal",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(224.dp)
                        .aspectRatio(4f / 3f)
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                )
                Text(
                    text = "Noch keine Lese-Chronik",
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = PlayfairDisplay,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Erfasse deine ersten Bücher in der Bibliothek – deine Lese-DNA, dein Tempo, Genre-Analysen und Meilensteine entstehen hier ganz automatisch.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

// =============================================================================
// Shared Editorial Building Blocks
// =============================================================================

@Composable
private fun EditorialCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
private fun CompactMetricTile(
    label: String,
    value: String,
    subLabel: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.58f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = subLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EditorialTagPill(
    text: String,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh
) {
    Surface(
        shape = CircleShape,
        color = containerColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}
