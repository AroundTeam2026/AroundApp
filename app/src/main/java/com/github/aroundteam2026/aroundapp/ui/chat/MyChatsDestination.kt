// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.github.aroundteam2026.aroundapp.ui.navigation.Routes

/**
 * Registers "My chats" (#736). Its back button and system back close it, back to the map it was
 * opened from, and only once, as the chat's own close does.
 *
 * @param screen Draws "My chats", with the action that closes it.
 */
fun NavGraphBuilder.myChatsDestination(
    navController: NavController,
    screen: @Composable (close: () -> Unit) -> Unit,
) {
  composable(Routes.MY_CHATS) { entry -> screen { navController.close(entry) } }
}

/** Opens "My chats", unless it is already open, e.g. on the second tap of a fast double tap. */
fun NavController.navigateToMyChats() {
  if (currentDestination?.route == Routes.MY_CHATS) return
  navigate(Routes.MY_CHATS)
}
