package com.gideon.buecherwelt.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gideon.buecherwelt.data.local.ReadingStatus
import com.gideon.buecherwelt.ui.screens.library.LibrarySortOrder

@Composable
fun FilterBar(
    query: String,
    onQueryChange: (String) -> Unit,
    genres: List<String>,
    selectedGenre: String?,
    onGenreChange: (String?) -> Unit,
    selectedStatus: ReadingStatus?,
    onStatusChange: (ReadingStatus?) -> Unit,
    minRating: Int,
    onMinRatingChange: (Int) -> Unit,
    tropes: List<String>,
    selectedTrope: String?,
    onTropeChange: (String?) -> Unit,
    seriesNames: List<String> = emptyList(),
    selectedSeries: String? = null,
    onSeriesChange: (String?) -> Unit = {},
    universeNames: List<String> = emptyList(),
    selectedUniverse: String? = null,
    onUniverseChange: (String?) -> Unit = {},
    sortOrder: LibrarySortOrder = LibrarySortOrder.RECENT,
    onSortOrderChange: (LibrarySortOrder) -> Unit = {},
    onResetAll: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    trailingSearchAction: (@Composable () -> Unit)? = null
) {
    val hasActiveFilters = query.isNotEmpty() ||
        selectedGenre != null ||
        selectedStatus != null ||
        minRating > 0 ||
        selectedTrope != null ||
        selectedSeries != null ||
        selectedUniverse != null ||
        sortOrder != LibrarySortOrder.RECENT

    val searchShape = RoundedCornerShape(16.dp)
    Column(modifier = modifier) {
        TextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = {
                Text(
                    text = "Titel, Autor:in, Reihe, Trope oder ISBN…",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Suche leeren",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    trailingSearchAction?.invoke()
                }
            },
            singleLine = true,
            shape = searchShape,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 0.9.dp,
                    color = if (query.isNotEmpty()) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
                    },
                    shape = searchShape
                )
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(top = 9.dp)
                .fillMaxWidth()
        ) {
            SortDropdown(
                selected = sortOrder,
                onSelected = onSortOrderChange
            )
            FilterDropdown(
                label = "Status",
                options = ReadingStatus.entries.toList(),
                selected = selectedStatus,
                onSelected = onStatusChange,
                display = { it.label }
            )
            FilterDropdown(
                label = "Genre",
                options = genres,
                selected = selectedGenre,
                onSelected = onGenreChange,
                display = { it }
            )
            if (seriesNames.isNotEmpty()) {
                FilterDropdown(
                    label = "Reihe",
                    options = seriesNames,
                    selected = selectedSeries,
                    onSelected = onSeriesChange,
                    display = { it }
                )
            }
            if (universeNames.isNotEmpty()) {
                FilterDropdown(
                    label = "Universum",
                    options = universeNames,
                    selected = selectedUniverse,
                    onSelected = onUniverseChange,
                    display = { it }
                )
            }
            FilterDropdown(
                label = "Bewertung",
                options = listOf(5, 4, 3, 2, 1),
                selected = if (minRating == 0) null else minRating,
                onSelected = { onMinRatingChange(it ?: 0) },
                display = { "$it+ ★" }
            )
            FilterDropdown(
                label = "Trope",
                options = tropes,
                selected = selectedTrope,
                onSelected = onTropeChange,
                display = { it }
            )
            if (onResetAll != null && hasActiveFilters) {
                FilterChip(
                    selected = true,
                    onClick = onResetAll,
                    shape = CircleShape,
                    leadingIcon = {
                        Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = {
                        Text(
                            text = "Zurücksetzen",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                )
            }
        }
    }
}

@Composable
private fun SortDropdown(
    selected: LibrarySortOrder,
    onSelected: (LibrarySortOrder) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val isCustom = selected != LibrarySortOrder.RECENT
    Box {
        FilterChip(
            selected = isCustom,
            onClick = { expanded = true },
            shape = CircleShape,
            leadingIcon = {
                Icon(Icons.Default.Sort, contentDescription = null, modifier = Modifier.size(16.dp))
            },
            label = {
                Text(
                    text = selected.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isCustom) FontWeight.SemiBold else FontWeight.Medium
                )
            },
            trailingIcon = {
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            border = FilterChipDefaults.filterChipBorder(
                enabled = true,
                selected = isCustom,
                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            ),
            colors = FilterChipDefaults.filterChipColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                selectedTrailingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            LibrarySortOrder.entries.forEach { order ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = order.label,
                            fontWeight = if (order == selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    },
                    trailingIcon = if (order == selected) {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    onClick = {
                        onSelected(order)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun <T> FilterDropdown(
    label: String,
    options: List<T>,
    selected: T?,
    onSelected: (T?) -> Unit,
    display: (T) -> String
) {
    var expanded by remember { mutableStateOf(false) }
    val isSelected = selected != null
    Box {
        FilterChip(
            selected = isSelected,
            onClick = { expanded = true },
            shape = CircleShape,
            label = {
                Text(
                    text = selected?.let { display(it) } ?: label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            trailingIcon = {
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            border = FilterChipDefaults.filterChipBorder(
                enabled = true,
                selected = isSelected,
                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                selectedBorderColor = MaterialTheme.colorScheme.primary
            ),
            colors = FilterChipDefaults.filterChipColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                selectedContainerColor = MaterialTheme.colorScheme.primary,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                selectedTrailingIconColor = MaterialTheme.colorScheme.onPrimary
            )
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = "Alle",
                        fontWeight = if (selected == null) FontWeight.SemiBold else FontWeight.Normal
                    )
                },
                trailingIcon = if (selected == null) {
                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                } else null,
                onClick = {
                    onSelected(null)
                    expanded = false
                }
            )
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = display(option),
                            fontWeight = if (option == selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    },
                    trailingIcon = if (option == selected) {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    onClick = {
                        onSelected(option)
                        expanded = false
                    }
                )
            }
        }
    }
}


