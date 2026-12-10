// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.github.aroundteam2026.aroundapp.ui.navigation.Routes
import java.time.Clock

/**
 * Registers the screen of a direct chat, which takes the chat's id as [Routes.CHAT_ID].
 *
 * Its back arrow and system back close it, back to the screen that opened it. It closes only this
 * screen, and only once: a second call does nothing, so it never closes the screen below too.
 *
 * @param navController The explorer's NavHost controller, which the screen is closed through.
 * @param screen Draws the screen of the chat with the given id, with the action that closes it.
 */
fun NavGraphBuilder.chatDestination(
    navController: NavController,
    screen: @Composable (chatId: String, close: () -> Unit) -> Unit,
) {
  composable(
      Routes.CHAT,
      arguments = listOf(navArgument(Routes.CHAT_ID) { type = NavType.StringType }),
  ) { entry ->
    // The route only matches a non-blank id, so the argument is always there
    val chatId = requireNotNull(entry.arguments?.getString(Routes.CHAT_ID))
    screen(chatId) { navController.close(entry) }
  }
}

/** Pops [entry], unless it isn't the screen on top any more because it was closed already. */
internal fun NavController.close(entry: NavBackStackEntry) {
  if (currentBackStackEntry?.id == entry.id) popBackStack()
}

/**
 * Opens the chat [chatId]. A call that arrives once a chat is open, such as the second of a fast
 * double tap, opens nothing.
 *
 * @throws IllegalArgumentException if [chatId] is blank, which no route could match.
 */
fun NavController.navigateToChat(chatId: String) {
  val route = Routes.chat(chatId)
  if (currentDestination?.route == Routes.CHAT) return
  navigate(route)
}

/**
 * The chat [chatId].
 *
 * Its ViewModel is kept per [chatId], so showing another chat never reuses this one.
 *
 * @param onBack Closes the chat, on its back arrow or system back.
 * @param onExploreQuests Called when "Explore quests" is tapped, which opens the map in Quests
 *   mode.
 * @param onPartyCode Called with the code when a party code in a message is tapped, which opens
 *   Join a party with it filled in.
 * @param factory Builds the screen's ViewModel: [ChatViewModel.factory] in the app, fakes in tests.
 * @param clock Gives the time the messages' times are shown in.
 */
@Composable
fun Chat(
    chatId: String,
    onBack: () -> Unit,
    onExploreQuests: () -> Unit,
    onPartyCode: (code: String) -> Unit,
    factory: ViewModelProvider.Factory,
    clock: Clock,
) =
    ChatScreen(
        viewModel(key = chatId, factory = factory),
        onBack,
        onExploreQuests,
        onPartyCode,
        clock,
    )
