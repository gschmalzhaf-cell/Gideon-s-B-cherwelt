package com.gideon.buecherwelt.ui.screens.library

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.gideon.buecherwelt.R
import com.gideon.buecherwelt.data.local.ReadingStatus
import com.gideon.buecherwelt.di.AppContainer
import com.gideon.buecherwelt.domain.model.Book
import com.gideon.buecherwelt.ui.components.AppTextField
import com.gideon.buecherwelt.ui.components.BookCard
import com.gideon.buecherwelt.ui.components.BookCover
import com.gideon.buecherwelt.ui.components.BookListCard
import com.gideon.buecherwelt.ui.components.EmptyState
import com.gideon.buecherwelt.ui.components.FilterBar
import com.gideon.buecherwelt.ui.components.SectionHeader
import com.gideon.buecherwelt.ui.navigation.Screen
import com.gideon.buecherwelt.ui.theme.EditorialHeroTitleStyle
import com.gideon.buecherwelt.ui.theme.LocalIsDarkTheme
import com.gideon.buecherwelt.ui.theme.PlayfairDisplay
import com.gideon.buecherwelt.ui.viewModelFactory
import java.util.Calendar
import kotlin.math.roundToInt

private const val LIBRARY_PREFS_NAME = "library_ui_prefs"
private const val KEY_VIEW_MODE = "view_mode"
private const val KEY_YEARLY_GOAL = "yearly_goal"

@Composable
fun LibraryScreen(
    container: AppContainer,
    navController: NavController
) {
    val viewModel: LibraryViewModel = viewModel(
        factory = viewModelFactory {
            LibraryViewModel(
                container.bookRepository,
                container.tropeRepository,
                container.llmService,
                container.settingsRepository,
                container.bookEnrichmentService
            )
        }
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences(LIBRARY_PREFS_NAME, Context.MODE_PRIVATE)
    }

    LaunchedEffect(Unit) {
        val savedMode = prefs.getString(KEY_VIEW_MODE, LibraryViewMode.GRID.name)
        val parsedMode = LibraryViewMode.entries.firstOrNull { it.name == savedMode } ?: LibraryViewMode.GRID
        viewModel.setViewMode(parsedMode)
        val savedGoal = prefs.getInt(KEY_YEARLY_GOAL, 24).coerceIn(1, 365)
        viewModel.setYearlyGoal(savedGoal)
    }

    var smartSearchExpanded by remember { mutableStateOf(false) }
    var progressDialogBook by remember { mutableStateOf<Book?>(null) }
    var showYearlyGoalDialog by remember { mutableStateOf(false) }

    val gridState = rememberLazyGridState()
    val fabExpanded by remember {
        derivedStateOf {
            gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset < 64
        }
    }

    val filtered by remember {
        derivedStateOf {
            computeFiltered(
                books = state.books,
                profile = state.profile,
                semanticActive = state.semanticActive,
                semanticIds = state.semanticIds,
                query = state.query,
                genre = state.genre,
                status = state.status,
                minRating = state.minRating,
                trope = state.trope,
                series = state.series,
                universe = state.universe,
                sortOrder = state.sortOrder
            )
        }
    }
    val readingBooks by remember {
        derivedStateOf { state.books.filter { it.status == ReadingStatus.READING } }
    }
    val showReadingShowcase by remember {
        derivedStateOf {
            readingBooks.isNotEmpty() &&
                state.query.isBlank() &&
                state.status == null &&
                !state.semanticActive
        }
    }
    val isSmartAreaVisible = smartSearchExpanded ||
        state.semanticActive ||
        state.semanticQuery.isNotBlank() ||
        state.semanticLoading

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { navController.navigate(Screen.AddBook.create()) },
                expanded = fabExpanded,
                icon = { Icon(Icons.Default.Add, contentDescription = "Buch hinzufügen") },
                text = {
                    Text(
                        text = "Neues Buch",
                        fontWeight = FontWeight.SemiBold
                    )
                },
                shape = RoundedCornerShape(18.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        }
    ) { padding ->
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = 112.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp),
            contentPadding = PaddingValues(top = 10.dp, bottom = 92.dp),
            modifier = Modifier
                .padding(padding)
                .padding(horizontal = 16.dp)
                .fillMaxSize()
        ) {
            // 1. Atmosphärischer Editorial Hero Banner mit Nano Banana 3 Illustration
            item(span = { GridItemSpan(maxLineSpan) }, key = "hero_banner", contentType = "hero") {
                LibraryHeroBanner(
                    totalBooks = state.books.size,
                    archetypeBadge = state.profile.archetype.badge,
                    archetypeTitle = state.profile.archetype.title,
                    readCount = state.readCount,
                    readingCount = state.readingCount,
                    plannedCount = state.plannedCount,
                    booksReadThisYear = state.booksReadThisYear,
                    yearlyGoal = state.yearlyGoal,
                    selectedStatus = state.status,
                    enriching = state.enriching,
                    onStatusPillClick = viewModel::toggleStatusFilter,
                    onYearlyGoalClick = { showYearlyGoalDialog = true },
                    onRefreshClick = viewModel::refreshLibraryCoversAndDetails,
                    onSettingsClick = { navController.navigate(Screen.Settings.route) }
                )
            }

            // 2. Enrichment-Statusbanner (wenn aktiv oder Ergebnis vorhanden)
            if (state.enriching || state.enrichMessage != null) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "enrich_banner", contentType = "banner") {
                    EnrichmentStatusBanner(
                        enriching = state.enriching,
                        progress = state.enrichProgress,
                        message = state.enrichMessage,
                        onDismiss = viewModel::dismissEnrichMessage
                    )
                }
            }

            // 3. Aktuell am Lesen – Interaktives Editorial-Spotlight
            if (showReadingShowcase) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "reading_spotlight", contentType = "spotlight") {
                    CurrentlyReadingSpotlight(
                        books = readingBooks,
                        onBookClick = { navController.navigate(Screen.BookDetail.create(it.id)) },
                        onQuickAddPages = { book, delta ->
                            viewModel.updateReadingProgress(book, book.currentPage + delta)
                        },
                        onOpenProgressEditor = { book -> progressDialogBook = book }
                    )
                }
            }

            // 4. Suche, Smart-Suche & Filterleiste
            item(span = { GridItemSpan(maxLineSpan) }, key = "search_filter_block", contentType = "controls") {
                Column {
                    FilterBar(
                        query = state.query,
                        onQueryChange = viewModel::setQuery,
                        genres = state.genres,
                        selectedGenre = state.genre,
                        onGenreChange = viewModel::setGenre,
                        selectedStatus = state.status,
                        onStatusChange = viewModel::setStatus,
                        minRating = state.minRating,
                        onMinRatingChange = viewModel::setMinRating,
                        tropes = state.tropes,
                        selectedTrope = state.trope,
                        onTropeChange = viewModel::setTrope,
                        seriesNames = state.seriesNames,
                        selectedSeries = state.series,
                        onSeriesChange = viewModel::setSeries,
                        universeNames = state.universeNames,
                        selectedUniverse = state.universe,
                        onUniverseChange = viewModel::setUniverse,
                        sortOrder = state.sortOrder,
                        onSortOrderChange = viewModel::setSortOrder,
                        onResetAll = viewModel::resetAllIncludingSemantic,
                        trailingSearchAction = if (state.books.isNotEmpty()) {
                            {
                                val active = isSmartAreaVisible
                                Surface(
                                    onClick = {
                                        if (state.semanticActive) {
                                            viewModel.clearSemantic()
                                            smartSearchExpanded = false
                                        } else {
                                            smartSearchExpanded = !smartSearchExpanded
                                        }
                                    },
                                    shape = CircleShape,
                                    color = if (active) {
                                        MaterialTheme.colorScheme.tertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    border = BorderStroke(
                                        0.75.dp,
                                        if (active) {
                                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f)
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                        }
                                    ),
                                    modifier = Modifier.padding(end = 6.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AutoAwesome,
                                            contentDescription = "Smart- & KI-Suche",
                                            tint = if (active) {
                                                MaterialTheme.colorScheme.onTertiaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (state.llmConfigured) "KI" else "Smart",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (active) {
                                                MaterialTheme.colorScheme.onTertiaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }
                        } else null
                    )

                    if (state.books.isNotEmpty()) {
                        SmartIntentPillsRow(
                            semanticActive = state.semanticActive,
                            semanticQuery = state.semanticQuery,
                            onPresetClick = { presetQuery, isCurrentlyActive ->
                                if (isCurrentlyActive) {
                                    viewModel.clearSemantic()
                                } else {
                                    viewModel.runQuickSmartPreset(presetQuery)
                                }
                            },
                            modifier = Modifier.padding(top = 6.dp)
                        )

                        AnimatedVisibility(
                            visible = isSmartAreaVisible,
                            enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                            exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
                        ) {
                            SmartSearchPanel(
                                query = state.semanticQuery,
                                onQueryChange = viewModel::setSemanticQuery,
                                llmConfigured = state.llmConfigured,
                                loading = state.semanticLoading,
                                active = state.semanticActive,
                                explanation = state.semanticExplanation,
                                error = state.semanticError,
                                onRun = { viewModel.runSemanticSearch() },
                                onClear = {
                                    viewModel.clearSemantic()
                                    smartSearchExpanded = false
                                },
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                    }
                }
            }

            // 5. Leer-Zustand oder Bücherregal
            if (filtered.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "empty_state", contentType = "empty") {
                    EmptyState(
                        title = if (state.books.isEmpty()) {
                            "Deine Regale warten auf Geschichten"
                        } else {
                            "Keine passenden Bücher gefunden"
                        },
                        subtitle = when {
                            state.semanticActive ->
                                "Die Smart-Suche hat kein passendes Buch gefunden – passe Stimmung oder Filter an."
                            state.books.isEmpty() ->
                                "Starte deine persönliche Bibliothek per ISBN-Scan, Cover-Foto oder manuell über „Neues Buch“."
                            else ->
                                "Kein Werk entspricht deinen aktuellen Filterkriterien."
                        },
                        illustrationRes = R.drawable.nb3_empty_library,
                        action = if (state.books.isEmpty()) {
                            {
                                Button(
                                    onClick = { navController.navigate(Screen.AddBook.create()) },
                                    shape = CircleShape
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Erstes Buch hinzufügen")
                                }
                            }
                        } else if (state.hasActiveFilters) {
                            {
                                OutlinedButton(
                                    onClick = {
                                        viewModel.resetAllIncludingSemantic()
                                        smartSearchExpanded = false
                                    },
                                    shape = CircleShape
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.RestartAlt,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Suche & Filter zurücksetzen")
                                }
                            }
                        } else null
                    )
                }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }, key = "shelf_header", contentType = "header") {
                    SectionHeader(
                        title = "Bücherregal",
                        subtitle = "${filtered.size} von ${state.books.size} Werken · ${state.sortOrder.label}",
                        modifier = Modifier.padding(top = 6.dp, bottom = 0.dp),
                        trailing = {
                            ViewModeToggle(
                                viewMode = state.viewMode,
                                onViewModeChange = { mode ->
                                    viewModel.setViewMode(mode)
                                    prefs.edit().putString(KEY_VIEW_MODE, mode.name).apply()
                                }
                            )
                        }
                    )
                }

                if (state.viewMode == LibraryViewMode.GRID) {
                    items(
                        items = filtered,
                        key = { "grid_${it.id}" },
                        contentType = { "book_grid" }
                    ) { book ->
                        BookCard(
                            book = book,
                            onClick = { navController.navigate(Screen.BookDetail.create(book.id)) },
                            modifier = Modifier.animateItem()
                        )
                    }
                } else {
                    items(
                        items = filtered,
                        key = { "list_${it.id}" },
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = { "book_list" }
                    ) { book ->
                        BookListCard(
                            book = book,
                            onClick = { navController.navigate(Screen.BookDetail.create(book.id)) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }
    }

    progressDialogBook?.let { activeBook ->
        val latestBook = state.books.firstOrNull { it.id == activeBook.id } ?: activeBook
        QuickProgressDialog(
            book = latestBook,
            onDismiss = { progressDialogBook = null },
            onSavePage = { newPage ->
                viewModel.updateReadingProgress(latestBook, newPage)
                progressDialogBook = null
            },
            onMarkFinished = {
                viewModel.markBookFinished(latestBook)
                progressDialogBook = null
            }
        )
    }

    if (showYearlyGoalDialog) {
        YearlyGoalDialog(
            currentGoal = state.yearlyGoal,
            booksReadThisYear = state.booksReadThisYear,
            onDismiss = { showYearlyGoalDialog = false },
            onSaveGoal = { goal ->
                viewModel.setYearlyGoal(goal)
                prefs.edit().putInt(KEY_YEARLY_GOAL, goal).apply()
                showYearlyGoalDialog = false
            }
        )
    }
}

@Composable
private fun LibraryHeroBanner(
    totalBooks: Int,
    archetypeBadge: String,
    archetypeTitle: String,
    readCount: Int,
    readingCount: Int,
    plannedCount: Int,
    booksReadThisYear: Int,
    yearlyGoal: Int,
    selectedStatus: ReadingStatus?,
    enriching: Boolean,
    onStatusPillClick: (ReadingStatus) -> Unit,
    onYearlyGoalClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val heroDrawable = if (isDark) R.drawable.nb3_home_hero_dark else R.drawable.nb3_home_hero_light
    val scrimBase = if (isDark) Color(0xFF171009) else Color(0xFFFAF5EF)
    val cardBorderColor = if (isDark) {
        Color(0xFFDDB968).copy(alpha = 0.28f)
    } else {
        Color(0xFFC89B3C).copy(alpha = 0.28f)
    }
    val actionBg = if (isDark) {
        Color(0xFF211710).copy(alpha = 0.80f)
    } else {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)
    }
    val actionBorder = if (isDark) {
        Color(0xFFDDB968).copy(alpha = 0.30f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
    }
    val currentYear = remember { Calendar.getInstance().get(Calendar.YEAR) }
    val shape = MaterialTheme.shapes.extraLarge

    Surface(
        shape = shape,
        border = BorderStroke(1.dp, cardBorderColor),
        tonalElevation = 2.dp,
        shadowElevation = if (isDark) 2.dp else 3.dp,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 186.dp)
        ) {
            // Nano Banana 3 Editorial-Illustration (rechtsbetont -> Alignment.CenterEnd)
            Image(
                painter = painterResource(id = heroDrawable),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.CenterEnd,
                modifier = Modifier.matchParentSize()
            )

            // Horizontaler Left-to-Right-Scrim nach Visual-Designer-Spec
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to scrimBase.copy(alpha = if (isDark) 0.91f else 0.93f),
                            0.48f to scrimBase.copy(alpha = if (isDark) 0.64f else 0.70f),
                            0.78f to scrimBase.copy(alpha = if (isDark) 0.14f else 0.10f),
                            1.0f to Color.Transparent
                        )
                    )
            )

            // Sanfte untere Kontrastlippe für die Live-Library-Pulse-Pills
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0.45f to Color.Transparent,
                            1.0f to scrimBase.copy(alpha = if (isDark) 0.82f else 0.76f)
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 15.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (totalBooks > 0) {
                                archetypeBadge.uppercase()
                            } else {
                                "DEINE PRIVATBIBLIOTHEK"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            letterSpacing = 1.2.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "Gideon's Bücherwelt",
                            style = EditorialHeroTitleStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = if (totalBooks > 0) {
                                "$totalBooks ${if (totalBooks == 1) "Werk" else "Werke"} · $archetypeTitle"
                            } else {
                                "Sammle, entdecke & feiere deine Lieblingsgeschichten."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(0.76f)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (totalBooks > 0) {
                            Surface(
                                onClick = onRefreshClick,
                                enabled = !enriching,
                                shape = CircleShape,
                                color = actionBg,
                                border = BorderStroke(0.85.dp, actionBorder),
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (enriching) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = "Cover, Reihen & Buchdetails aktualisieren",
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Surface(
                            onClick = onSettingsClick,
                            shape = CircleShape,
                            color = actionBg,
                            border = BorderStroke(0.85.dp, actionBorder),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = "Einstellungen",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Live Library Pulse Pills (tappbar für schnellen Status-Filter / Jahresziel)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    HeroPulsePill(
                        value = readCount.toString(),
                        label = "Gelesen",
                        accentColor = MaterialTheme.colorScheme.secondary,
                        selected = selectedStatus == ReadingStatus.READ,
                        isDark = isDark,
                        onClick = { onStatusPillClick(ReadingStatus.READ) }
                    )
                    HeroPulsePill(
                        value = readingCount.toString(),
                        label = "Aktuell",
                        accentColor = MaterialTheme.colorScheme.primary,
                        selected = selectedStatus == ReadingStatus.READING,
                        isDark = isDark,
                        onClick = { onStatusPillClick(ReadingStatus.READING) }
                    )
                    HeroPulsePill(
                        value = plannedCount.toString(),
                        label = "SuB",
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        selected = selectedStatus == ReadingStatus.PLANNED,
                        isDark = isDark,
                        onClick = { onStatusPillClick(ReadingStatus.PLANNED) }
                    )
                    HeroGoalPulsePill(
                        readThisYear = booksReadThisYear,
                        yearlyGoal = yearlyGoal,
                        year = currentYear,
                        isDark = isDark,
                        onClick = onYearlyGoalClick
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroPulsePill(
    value: String,
    label: String,
    accentColor: Color,
    selected: Boolean,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.primary
            isDark -> Color(0xFF211710).copy(alpha = 0.85f)
            else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
        },
        animationSpec = tween(180),
        label = "pulse_pill_bg"
    )
    val borderColor = when {
        selected -> MaterialTheme.colorScheme.primary
        isDark -> Color(0xFFDDB968).copy(alpha = 0.28f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
    }
    val valueColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val labelColor = if (selected) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.88f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(if (selected) MaterialTheme.colorScheme.onPrimary else accentColor, CircleShape)
            )
            Spacer(modifier = Modifier.width(7.dp))
            Column {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = valueColor,
                    maxLines = 1
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = labelColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun HeroGoalPulsePill(
    readThisYear: Int,
    yearlyGoal: Int,
    year: Int,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val fraction = (readThisYear.toFloat() / yearlyGoal.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = fraction,
        animationSpec = tween(420),
        label = "yearly_goal_progress"
    )
    val bgColor = if (isDark) {
        Color(0xFF211710).copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
    }
    val borderColor = if (isDark) {
        Color(0xFFDDB968).copy(alpha = 0.36f)
    } else {
        Color(0xFFC89B3C).copy(alpha = 0.45f)
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = "$readThisYear/$yearlyGoal",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = "Ziel $year",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .width(74.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedFraction.coerceAtLeast(if (readThisYear > 0) 0.08f else 0f))
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiary)
                )
            }
        }
    }
}

@Composable
private fun CurrentlyReadingSpotlight(
    books: List<Book>,
    onBookClick: (Book) -> Unit,
    onQuickAddPages: (Book, Int) -> Unit,
    onOpenProgressEditor: (Book) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(
            title = "Aktuell am Lesen",
            subtitle = "${books.size} ${if (books.size == 1) "Buch" else "Bücher"} auf deinem Lesepult",
            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
        )
        if (books.size == 1) {
            CurrentlyReadingEditorialCard(
                book = books.first(),
                onBookClick = { onBookClick(books.first()) },
                onQuickAddPages = { delta -> onQuickAddPages(books.first(), delta) },
                onOpenProgressEditor = { onOpenProgressEditor(books.first()) },
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(books, key = { "spotlight_${it.id}" }) { book ->
                    CurrentlyReadingEditorialCard(
                        book = book,
                        onBookClick = { onBookClick(book) },
                        onQuickAddPages = { delta -> onQuickAddPages(book, delta) },
                        onOpenProgressEditor = { onOpenProgressEditor(book) },
                        modifier = Modifier.width(308.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CurrentlyReadingEditorialCard(
    book: Book,
    onBookClick: () -> Unit,
    onQuickAddPages: (Int) -> Unit,
    onOpenProgressEditor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalPages = book.pageCount?.takeIf { it > 0 }
    val progressFraction = if (totalPages != null) {
        (book.currentPage.toFloat() / totalPages.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val animatedProgress by animateFloatAsState(
        targetValue = progressFraction,
        animationSpec = tween(durationMillis = 420),
        label = "spotlight_progress"
    )
    val percent = (progressFraction * 100f).roundToInt()

    Card(
        onClick = onBookClick,
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.78f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp, pressedElevation = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookCover(
                coverPath = book.coverPath,
                coverUrl = book.coverUrl,
                contentDescription = book.title,
                title = book.title,
                author = book.author,
                cornerRadius = 10.dp,
                modifier = Modifier
                    .width(74.dp)
                    .aspectRatio(2f / 3f)
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                val contextTag = when {
                    book.seriesName.isNotBlank() ->
                        book.seriesName + (book.seriesIndex?.let { " #$it" } ?: "")
                    book.genre.isNotBlank() -> book.genre
                    else -> null
                }
                if (contextTag != null) {
                    Text(
                        text = contextTag.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        letterSpacing = 0.7.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = PlayfairDisplay,
                    fontWeight = FontWeight.Bold,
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

                Spacer(modifier = Modifier.height(10.dp))

                // Fortschrittsanzeige
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when {
                            totalPages != null -> "Seite ${book.currentPage} von $totalPages"
                            book.currentPage > 0 -> "Seite ${book.currentPage}"
                            else -> "Lesefortschritt erfassen"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (totalPages != null) {
                        Text(
                            text = "$percent%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(5.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(onClick = onOpenProgressEditor)
                ) {
                    if (totalPages != null && animatedProgress > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedProgress.coerceIn(0.03f, 1f))
                                .height(7.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            MaterialTheme.colorScheme.primary,
                                            MaterialTheme.colorScheme.tertiary
                                        )
                                    )
                                )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Schnelle Seiten- & Fortschritts-Aktionen
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QuickPagePill(
                        label = "+10 S.",
                        onClick = { onQuickAddPages(10) }
                    )
                    QuickPagePill(
                        label = "+25 S.",
                        onClick = { onQuickAddPages(25) }
                    )
                    Surface(
                        onClick = onOpenProgressEditor,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Fortschritt anpassen",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Seite",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickPagePill(
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun SmartIntentPillsRow(
    semanticActive: Boolean,
    semanticQuery: String,
    onPresetClick: (presetQuery: String, isActive: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val smartPresets = remember {
        listOf(
            "✨ Highlight" to "ungelesen nächstes highlight",
            "🌙 Düster" to "düster",
            "🔥 Spicy" to "spicy",
            "☕ Cozy & Kurz" to "warmherzig kurz",
            "🐉 Magisch" to "magisch",
            "⭐ Favoriten" to "favoriten",
            "❓ Unbewertet" to "unbewertet"
        )
    }
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        items(smartPresets, key = { it.first }) { (label, presetQuery) ->
            val active = semanticActive && semanticQuery.equals(presetQuery, ignoreCase = true)
            FilterChip(
                selected = active,
                onClick = { onPresetClick(presetQuery, active) },
                label = {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                    )
                },
                shape = CircleShape,
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = active,
                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                    selectedBorderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f)
                ),
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer
                )
            )
        }
    }
}

@Composable
private fun SmartSearchPanel(
    query: String,
    onQueryChange: (String) -> Unit,
    llmConfigured: Boolean,
    loading: Boolean,
    active: Boolean,
    explanation: String?,
    error: String?,
    onRun: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                AppTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = {
                        Text(
                            text = if (llmConfigured) {
                                "KI-Suche, z. B. „düster & ungelesen“"
                            } else {
                                "Smart-Suche, z. B. „ungelesen & spicy“"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                    },
                    trailingIcon = if (active || query.isNotBlank()) {
                        {
                            IconButton(onClick = onClear) {
                                Icon(Icons.Default.Close, contentDescription = "Smart-Suche zurücksetzen")
                            }
                        }
                    } else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onRun() }),
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    onClick = onRun,
                    enabled = !loading && query.isNotBlank(),
                    shape = CircleShape,
                    color = if (!loading && query.isNotBlank()) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = "Smart-Suche starten",
                                tint = if (query.isNotBlank()) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
            if (active && !explanation.isNullOrBlank()) {
                Text(
                    text = explanation,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp)
                )
            }
            if (!error.isNullOrBlank()) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ViewModeToggle(
    viewMode: LibraryViewMode,
    onViewModeChange: (LibraryViewMode) -> Unit
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f))
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ViewModeButton(
                selected = viewMode == LibraryViewMode.GRID,
                onClick = { onViewModeChange(LibraryViewMode.GRID) },
                icon = {
                    Icon(
                        imageVector = Icons.Default.GridView,
                        contentDescription = "Kachelansicht",
                        modifier = Modifier.size(16.dp)
                    )
                }
            )
            ViewModeButton(
                selected = viewMode == LibraryViewMode.LIST,
                onClick = { onViewModeChange(LibraryViewMode.LIST) },
                icon = {
                    Icon(
                        imageVector = Icons.Default.ViewAgenda,
                        contentDescription = "Listenansicht",
                        modifier = Modifier.size(16.dp)
                    )
                }
            )
        }
    }
}

@Composable
private fun ViewModeButton(
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        animationSpec = tween(160),
        label = "view_mode_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(160),
        label = "view_mode_fg"
    )
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier.size(30.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            icon()
        }
    }
}

@Composable
private fun EnrichmentStatusBanner(
    enriching: Boolean,
    progress: Pair<Int, Int>?,
    message: String?,
    onDismiss: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                val progressText = progress?.let { (done, total) ->
                    "Aktualisiere Bibliothek ($done/$total)…"
                } ?: message.orEmpty()
                Text(
                    text = progressText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
                if (!enriching) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(22.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Schließen",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            if (enriching && progress != null && progress.second > 0) {
                LinearProgressIndicator(
                    progress = { (progress.first.toFloat() / progress.second.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clip(CircleShape)
                )
            }
        }
    }
}

@Composable
private fun QuickProgressDialog(
    book: Book,
    onDismiss: () -> Unit,
    onSavePage: (Int) -> Unit,
    onMarkFinished: () -> Unit
) {
    val totalPages = book.pageCount?.takeIf { it > 0 }
    var pageValue by remember(book.id, book.currentPage) { mutableIntStateOf(book.currentPage) }
    var textValue by remember(book.id, book.currentPage) { mutableStateOf(book.currentPage.toString()) }

    fun applyPage(target: Int) {
        val clamped = if (totalPages != null) target.coerceIn(0, totalPages) else target.coerceAtLeast(0)
        pageValue = clamped
        textValue = clamped.toString()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Column {
                Text(
                    text = "Lesefortschritt",
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = PlayfairDisplay,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (totalPages != null) {
                    val pct = ((pageValue.toFloat() / totalPages.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Seite $pageValue von $totalPages",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = pageValue.toFloat(),
                        onValueChange = { applyPage(it.roundToInt()) },
                        valueRange = 0f..totalPages.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.tertiary
                        )
                    )
                }

                AppTextField(
                    value = textValue,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }
                        textValue = digits
                        digits.toIntOrNull()?.let { parsed ->
                            pageValue = if (totalPages != null) parsed.coerceIn(0, totalPages) else parsed
                        }
                    },
                    label = { Text("Aktuelle Seite") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { onSavePage(pageValue) }),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(-10, +10, +25, +50).forEach { delta ->
                        val label = if (delta > 0) "+$delta" else "$delta"
                        Surface(
                            onClick = { applyPage(pageValue + delta) },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 7.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onMarkFinished,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Buch als gelesen markieren")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSavePage(pageValue) },
                shape = CircleShape
            ) {
                Text("Speichern")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Abbrechen")
            }
        }
    )
}

@Composable
private fun YearlyGoalDialog(
    currentGoal: Int,
    booksReadThisYear: Int,
    onDismiss: () -> Unit,
    onSaveGoal: (Int) -> Unit
) {
    val currentYear = remember { Calendar.getInstance().get(Calendar.YEAR) }
    var goalText by remember(currentGoal) { mutableStateOf(currentGoal.toString()) }
    var goalValue by remember(currentGoal) { mutableIntStateOf(currentGoal) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "Leseziel $currentYear",
                style = MaterialTheme.typography.titleLarge,
                fontFamily = PlayfairDisplay,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Du hast in diesem Jahr bereits $booksReadThisYear ${if (booksReadThisYear == 1) "Buch" else "Bücher"} gelesen.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AppTextField(
                    value = goalText,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }
                        goalText = digits
                        digits.toIntOrNull()?.let { goalValue = it.coerceIn(1, 365) }
                    },
                    label = { Text("Bücher pro Jahr") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { onSaveGoal(goalValue) }),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(12, 24, 36, 52).forEach { preset ->
                        val selected = goalValue == preset
                        Surface(
                            onClick = {
                                goalValue = preset
                                goalText = preset.toString()
                            },
                            shape = CircleShape,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                0.8.dp,
                                if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 7.dp)
                            ) {
                                Text(
                                    text = "$preset",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSaveGoal(goalValue) },
                shape = CircleShape
            ) {
                Text("Übernehmen")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Abbrechen")
            }
        }
    )
}
