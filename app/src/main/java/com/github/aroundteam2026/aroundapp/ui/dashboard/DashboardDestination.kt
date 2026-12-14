// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.dashboard

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.navigation.ComingSoonScreen
import com.github.aroundteam2026.aroundapp.ui.navigation.Routes

/**
 * Registers [Routes.DASHBOARD] with a "Coming soon" stub. The app's graph doesn't register it: the
 * venue's dashboard is the Dashboard tab of the venue's home, [VenueDashboardScreen].
 */
fun NavGraphBuilder.dashboardDestination() {
  composable(Routes.DASHBOARD) { ComingSoonScreen(R.string.dashboard_title, C.Tag.DASHBOARD_STUB) }
}

/**
 * Opens [Routes.DASHBOARD], without stacking it again if it is already on top. Only a graph with
 * [dashboardDestination] has that route.
 */
fun NavController.navigateToDashboard() = navigate(Routes.DASHBOARD) { launchSingleTop = true }
