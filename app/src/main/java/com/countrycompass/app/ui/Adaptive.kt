package com.countrycompass.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

/** Smallest window width (in dp) that has room for a navigation rail beside the content. */
const val RAIL_MIN_WIDTH_DP = 600

/** Smallest window width (in dp) that uses the expanded, tablet-style layout. */
const val EXPANDED_MIN_WIDTH_DP = 840

@Composable
fun screenWidthDp(): Int = LocalConfiguration.current.screenWidthDp

@Composable
fun usesNavigationRail(): Boolean = screenWidthDp() >= RAIL_MIN_WIDTH_DP

@Composable
fun isExpandedLayout(): Boolean = screenWidthDp() >= EXPANDED_MIN_WIDTH_DP
