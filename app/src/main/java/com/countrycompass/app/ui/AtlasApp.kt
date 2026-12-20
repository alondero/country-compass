package com.countrycompass.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.countrycompass.app.data.AtlasData

private const val ROUTE_MAP = "map"
private const val ROUTE_FLAGS = "flags"
private const val ROUTE_ABOUT = "about"
private const val ROUTE_DETAIL = "detail/{code}"

private data class TopDestination(val route: String, val label: String, val icon: ImageVector)

private val TOP_DESTINATIONS = listOf(
    TopDestination(ROUTE_MAP, "Map", Icons.Default.Public),
    TopDestination(ROUTE_FLAGS, "Flags", Icons.Default.Flag),
    TopDestination(ROUTE_ABOUT, "About", Icons.Default.Info),
)

@Composable
fun AtlasApp(viewModel: AtlasViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    when (val s = state) {
        is AtlasState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is AtlasState.Failed -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("The atlas could not be opened.", style = MaterialTheme.typography.titleMedium)
                Text(s.message, style = MaterialTheme.typography.bodyMedium)
            }
        }
        is AtlasState.Ready -> AtlasNavigation(s.data)
    }
}

@Composable
private fun AtlasNavigation(data: AtlasData) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val topLevel = route == ROUTE_MAP || route == ROUTE_FLAGS || route == ROUTE_ABOUT
    val useRail = usesNavigationRail()

    fun navigateTop(target: String) {
        nav.navigate(target) {
            if (target == ROUTE_MAP) {
                popUpTo(ROUTE_MAP) { inclusive = true }
            } else {
                popUpTo(ROUTE_MAP)
            }
            launchSingleTop = true
        }
    }

    Scaffold(
        bottomBar = {
            if (topLevel && !useRail) {
                NavigationBar(Modifier.testTag("nav_bar")) {
                    TOP_DESTINATIONS.forEach { destination ->
                        NavigationBarItem(
                            selected = route == destination.route,
                            onClick = { navigateTop(destination.route) },
                            icon = { Icon(destination.icon, contentDescription = null) },
                            label = { Text(destination.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        if (topLevel && useRail) {
            Row(Modifier.fillMaxSize().padding(padding)) {
                NavigationRail(Modifier.testTag("nav_rail")) {
                    TOP_DESTINATIONS.forEach { destination ->
                        NavigationRailItem(
                            selected = route == destination.route,
                            onClick = { navigateTop(destination.route) },
                            icon = { Icon(destination.icon, contentDescription = null) },
                            label = { Text(destination.label) },
                        )
                    }
                }
                AtlasNavHost(nav, data, Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            AtlasNavHost(nav, data, Modifier.fillMaxSize().padding(padding))
        }
    }
}

@Composable
private fun AtlasNavHost(
    nav: androidx.navigation.NavHostController,
    data: AtlasData,
    modifier: Modifier,
) {
    NavHost(
        navController = nav,
        startDestination = ROUTE_MAP,
        modifier = modifier,
    ) {
        composable(ROUTE_MAP) {
            MapScreen(data = data, onOpenCountry = { code -> nav.navigate("detail/$code") })
        }
        composable(ROUTE_FLAGS) {
            FlagsScreen(data = data, onOpenCountry = { code -> nav.navigate("detail/$code") })
        }
        composable(ROUTE_ABOUT) {
            AboutScreen(data = data)
        }
        composable(
            route = ROUTE_DETAIL,
            arguments = listOf(navArgument("code") { type = NavType.StringType }),
        ) { entry ->
            val code = entry.arguments?.getString("code")
            val country = data.anyCountry(code)
            if (country == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("That country could not be found.")
                }
            } else {
                DetailScreen(
                    country = country,
                    data = data,
                    onBack = { nav.popBackStack() },
                    onOpenCountry = { other -> nav.navigate("detail/$other") },
                )
            }
        }
    }
}
