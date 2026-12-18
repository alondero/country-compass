package com.countrycompass.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

    Scaffold(
        bottomBar = {
            if (topLevel) {
                NavigationBar {
                    NavigationBarItem(
                        selected = route == ROUTE_MAP,
                        onClick = {
                            nav.navigate(ROUTE_MAP) {
                                popUpTo(ROUTE_MAP) { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(Icons.Default.Public, contentDescription = null) },
                        label = { Text("Map") },
                    )
                    NavigationBarItem(
                        selected = route == ROUTE_FLAGS,
                        onClick = {
                            nav.navigate(ROUTE_FLAGS) {
                                popUpTo(ROUTE_MAP)
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(Icons.Default.Flag, contentDescription = null) },
                        label = { Text("Flags") },
                    )
                    NavigationBarItem(
                        selected = route == ROUTE_ABOUT,
                        onClick = {
                            nav.navigate(ROUTE_ABOUT) {
                                popUpTo(ROUTE_MAP)
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(Icons.Default.Info, contentDescription = null) },
                        label = { Text("About") },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = ROUTE_MAP,
            modifier = Modifier.fillMaxSize().padding(padding),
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
}
