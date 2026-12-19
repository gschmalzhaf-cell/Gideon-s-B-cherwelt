package com.gideon.buecherwelt.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.gideon.buecherwelt.di.AppContainer
import com.gideon.buecherwelt.ui.screens.add.AddBookScreen
import com.gideon.buecherwelt.ui.screens.detail.BookDetailScreen
import com.gideon.buecherwelt.ui.screens.discover.DiscoverScreen
import com.gideon.buecherwelt.ui.screens.import.ImportScreen
import com.gideon.buecherwelt.ui.screens.library.LibraryScreen
import com.gideon.buecherwelt.ui.screens.scanner.BarcodeScannerScreen
import com.gideon.buecherwelt.ui.screens.scanner.CoverScannerScreen
import com.gideon.buecherwelt.ui.screens.settings.SettingsScreen
import com.gideon.buecherwelt.ui.screens.stats.StatsScreen
import com.gideon.buecherwelt.ui.screens.tropes.TropeManagerScreen

sealed class Screen(val route: String) {
    data object Library : Screen("library")
    data object Discover : Screen("discover")
    data object Stats : Screen("stats")
    data object Settings : Screen("settings")
    data object BookDetail : Screen("book/{bookId}") {
        fun create(bookId: Long) = "book/$bookId"
    }
    data object AddBook : Screen("add?editBookId={editBookId}") {
        fun create(editBookId: Long? = null) =
            if (editBookId == null) "add" else "add?editBookId=$editBookId"
    }
    data object Scanner : Screen("scanner")
    data object CoverScanner : Screen("cover-scanner")
    data object Tropes : Screen("tropes")
    data object Import : Screen("import")
}

private data class BottomNavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@Composable
fun AppNavHost(
    container: AppContainer,
    navController: NavHostController = rememberNavController()
) {
    val scannedIsbn = remember { mutableStateOf<String?>(null) }
    val coverImagePath = remember { mutableStateOf<String?>(null) }
    val bottomTabs = remember {
        listOf(
            BottomNavTab(
                route = Screen.Library.route,
                label = "Bibliothek",
                selectedIcon = Icons.Filled.AutoStories,
                unselectedIcon = Icons.Outlined.AutoStories
            ),
            BottomNavTab(
                route = Screen.Discover.route,
                label = "Entdecken",
                selectedIcon = Icons.Filled.Explore,
                unselectedIcon = Icons.Outlined.Explore
            ),
            BottomNavTab(
                route = Screen.Stats.route,
                label = "Statistik",
                selectedIcon = Icons.Filled.BarChart,
                unselectedIcon = Icons.Outlined.BarChart
            ),
            BottomNavTab(
                route = Screen.Settings.route,
                label = "Einstellungen",
                selectedIcon = Icons.Filled.Settings,
                unselectedIcon = Icons.Outlined.Settings
            )
        )
    }
    val mainRoutes = remember(bottomTabs) { bottomTabs.map { it.route } }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val navItemColors = NavigationBarItemDefaults.colors(
        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
        selectedTextColor = MaterialTheme.colorScheme.primary,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

    fun navigateToMain(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.startDestinationRoute ?: Screen.Library.route) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (currentRoute in mainRoutes) {
                Column {
                    HorizontalDivider(
                        thickness = 0.75.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                    )
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        bottomTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToMain(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = navItemColors
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Library.route,
            enterTransition = { fadeIn(animationSpec = tween(200)) },
            exitTransition = { fadeOut(animationSpec = tween(160)) },
            modifier = Modifier.padding(padding)
        ) {
            composable(Screen.Library.route) {
                LibraryScreen(container = container, navController = navController)
            }
            composable(Screen.Settings.route) {
                SettingsScreen(container = container, navController = navController)
            }
            composable(Screen.Discover.route) {
                DiscoverScreen(container = container, navController = navController)
            }
            composable(Screen.Stats.route) {
                StatsScreen(container = container, navController = navController)
            }
            composable(Screen.Tropes.route) {
                TropeManagerScreen(container = container, navController = navController)
            }
            composable(Screen.Import.route) {
                ImportScreen(container = container, navController = navController)
            }
            composable(
                route = Screen.BookDetail.route,
                arguments = listOf(navArgument("bookId") { type = NavType.LongType })
            ) { backStackEntry ->
                val bookId = backStackEntry.arguments?.getLong("bookId") ?: 0L
                BookDetailScreen(
                    container = container,
                    navController = navController,
                    bookId = bookId
                )
            }
            composable(
                route = Screen.AddBook.route,
                arguments = listOf(navArgument("editBookId") {
                    type = NavType.LongType
                    defaultValue = -1L
                })
            ) { backStackEntry ->
                val editBookId = backStackEntry.arguments?.getLong("editBookId")?.takeIf { it >= 0 }
                AddBookScreen(
                    container = container,
                    navController = navController,
                    editBookId = editBookId,
                    scannedIsbn = scannedIsbn,
                    coverImagePath = coverImagePath
                )
            }
            composable(Screen.Scanner.route) {
                BarcodeScannerScreen(
                    onIsbn = { isbn ->
                        scannedIsbn.value = isbn
                        navController.popBackStack()
                    },
                    onClose = { navController.popBackStack() }
                )
            }
            composable(Screen.CoverScanner.route) {
                CoverScannerScreen(
                    onImage = { path ->
                        coverImagePath.value = path
                        navController.popBackStack()
                    },
                    onClose = { navController.popBackStack() }
                )
            }
        }
    }
}
