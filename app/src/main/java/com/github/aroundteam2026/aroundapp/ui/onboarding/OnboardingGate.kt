// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.onboarding

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.FullHeightScrollColumn
import com.github.aroundteam2026.aroundapp.ui.FullScreenColumn
import com.github.aroundteam2026.aroundapp.ui.IconTile
import com.github.aroundteam2026.aroundapp.ui.LocalAppContainer
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.AroundButton
import com.github.aroundteam2026.aroundapp.ui.theme.AroundPillShape
import com.github.aroundteam2026.aroundapp.ui.theme.AroundShapes
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextButton
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialCatalog
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialHost
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialSessionViewModel
import kotlinx.coroutines.launch

/**
 * The first time [uid] reaches home on this phone, shows three pages about what Around does for
 * their [role], then [home]. Shows [home] straight away once they were seen.
 *
 * An explorer's pages sit before the notification explanation, a venue's after its setup, so they
 * never show with either. Home isn't composed until the pages are done, so its own permission
 * requests don't open over them.
 *
 * A tutorial can start from the pages. Leaving or finishing it counts as having seen them, so it
 * goes on to [home], and neither is offered again. A tutorial plays on the real home's screens, so
 * its map does ask for the location, which the user then learns to allow.
 *
 * @param model decides whether to show them, on [LocalAppContainer]'s store of who has seen them;
 *   tests pass one built on a fake store.
 * @param tutorials plays the tutorial started from the pages, and keeps it through rotation.
 * @param catalog the tutorials to offer: the first one of [role], if it has any.
 * @param pages draws the pages, given what ends them and what starts the tutorial, or null if
 *   [role] has none.
 */
@Composable
fun OnboardingGate(
    uid: String,
    role: Role,
    model: OnboardingViewModel =
        viewModel(
            key = "onboarding-$uid",
            factory = OnboardingViewModel.factory(LocalAppContainer.current, uid),
        ),
    tutorials: TutorialSessionViewModel =
        viewModel(
            key = "tutorial-$uid",
            factory =
                TutorialSessionViewModel.factory(
                    LocalAppContainer.current,
                    uid,
                    LocalContext.current,
                ),
        ),
    catalog: TutorialCatalog = TutorialCatalog.App,
    pages: @Composable (onDone: () -> Unit, onPractice: (() -> Unit)?) -> Unit =
        { onDone, onPractice ->
          OnboardingScreen(role, onDone, onStartPractice = onPractice)
        },
    home: @Composable () -> Unit,
) {
  val state by model.state.collectAsStateWithLifecycle()
  when (state) {
    // Whether they were seen is read in a moment; nothing until then, so home can't start early
    OnboardingStatus.CHECKING -> Unit
    OnboardingStatus.SHOWING ->
        TutorialHost(tutorials, onEnd = model::finish) {
          val first = catalog.forRole(role).firstOrNull()
          pages(model::finish, first?.let { { tutorials.start(it) } })
        }
    OnboardingStatus.DONE -> home()
  }
}

/** The pages, three per [role], in order. */
private enum class OnboardingPage(
    val role: Role,
    @DrawableRes val icon: Int,
    @StringRes val title: Int,
    @StringRes val body: Int,
) {
  QUESTS(
      Role.EXPLORER,
      R.drawable.ic_map,
      R.string.onboarding_quests_title,
      R.string.onboarding_quests_body,
  ),
  TOGETHER(
      Role.EXPLORER,
      R.drawable.ic_group_add,
      R.string.onboarding_together_title,
      R.string.onboarding_together_body,
  ),
  REWARD(
      Role.EXPLORER,
      R.drawable.ic_gift,
      R.string.onboarding_reward_title,
      R.string.onboarding_reward_body,
  ),
  VENUE_POST(
      Role.VENUE,
      R.drawable.ic_quests,
      R.string.onboarding_venue_post_title,
      R.string.onboarding_venue_post_body,
  ),
  VENUE_BOOK(
      Role.VENUE,
      R.drawable.ic_group_add,
      R.string.onboarding_venue_book_title,
      R.string.onboarding_venue_book_body,
  ),
  VENUE_REVIEW(
      Role.VENUE,
      R.drawable.ic_proof_photo,
      R.string.onboarding_venue_review_title,
      R.string.onboarding_venue_review_body,
  ),
}

/**
 * The pages of [role], swiped or gone through with "Next". "Skip" and, on the last page, "Get
 * started" call [onDone]. Back goes to the page before; on the first page it isn't caught, so it
 * leaves the app as it does on home. The open page is saved, so it survives rotation.
 *
 * @param onStartPractice when given, the last page offers "Try a practice quest" first, with "Get
 *   started" under it.
 */
@Composable
internal fun OnboardingScreen(
    role: Role,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    onStartPractice: (() -> Unit)? = null,
) {
  val pages = remember(role) { OnboardingPage.entries.filter { it.role == role } }
  val pager = rememberPagerState { pages.size }
  val scope = rememberCoroutineScope()
  // A page turn changes currentPage halfway. A tap mid-turn goes on from where the pager is heading
  // (targetPage), and "Get started" waits until the last page is fully shown (settledPage).
  val last = pager.settledPage == pages.lastIndex
  BackHandler(enabled = pager.targetPage > 0) {
    scope.launch { pager.animateScrollToPage(pager.targetPage - 1) }
  }
  FullScreenColumn(
      top = AroundSpacing.Medium,
      modifier = modifier.testTag(C.Tag.ONBOARDING),
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    AroundTextButton(
        onClick = onDone,
        modifier = Modifier.align(Alignment.End).testTag(C.Tag.ONBOARDING_SKIP),
    ) {
      Text(stringResource(R.string.onboarding_skip), style = AroundTextStyles.Button)
    }
    HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { PageContent(pages[it]) }
    PageDots(pages.size, pager.currentPage)
    Spacer(Modifier.height(AroundSpacing.ExtraLarge))
    if (last && onStartPractice != null) {
      AroundButton(
          stringResource(R.string.onboarding_start_practice),
          onClick = onStartPractice,
          modifier = Modifier.testTag(C.Tag.ONBOARDING_START_PRACTICE),
      )
      AroundTextButton(
          onClick = onDone,
          modifier = Modifier.testTag(C.Tag.ONBOARDING_GET_STARTED),
      ) {
        Text(stringResource(R.string.onboarding_get_started), style = AroundTextStyles.Button)
      }
    } else {
      AroundButton(
          stringResource(if (last) R.string.onboarding_get_started else R.string.onboarding_next),
          onClick = {
            if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.targetPage + 1) }
          },
          modifier =
              Modifier.testTag(if (last) C.Tag.ONBOARDING_GET_STARTED else C.Tag.ONBOARDING_NEXT),
      )
    }
  }
}

/**
 * One page, centred. On a short page, as on a phone in landscape, the icon tile is left out so the
 * title and text fit; past that, as with a large font, the page scrolls.
 */
@Composable
private fun PageContent(page: OnboardingPage) {
  FullHeightScrollColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
      maxHeight ->
    if (maxHeight >= TILE_MIN_PAGE_HEIGHT) {
      IconTile(
          page.icon,
          size = PAGE_TILE,
          iconSize = PAGE_ICON,
          color = AroundTheme.colors.lavender,
          shape = AroundShapes.large,
          tint = AroundTheme.colors.accentText,
          modifier = Modifier.testTag(C.Tag.ONBOARDING_TILE),
      )
      Spacer(Modifier.height(AroundSpacing.SetupGap))
    }
    Text(
        stringResource(page.title),
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.displayMedium,
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(AroundSpacing.Medium))
    Text(
        stringResource(page.body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
  }
}

/**
 * A dot per page, the open one in the accent colour. Read out as "Page 2 of 3", and again each time
 * the page changes, as "Next" keeps the focus.
 */
@Composable
private fun PageDots(count: Int, current: Int) {
  val position = stringResource(R.string.onboarding_page_position, current + 1, count)
  Row(
      Modifier.testTag(C.Tag.ONBOARDING_DOTS).semantics {
        stateDescription = position
        liveRegion = LiveRegionMode.Polite
      },
      horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Small),
  ) {
    repeat(count) { page ->
      Box(
          Modifier.size(DOT)
              .background(
                  if (page == current) AroundTheme.colors.accentText
                  else MaterialTheme.colorScheme.outlineVariant,
                  AroundPillShape,
              )
      )
    }
  }
}

private val PAGE_TILE = 96.dp
private val PAGE_ICON = 48.dp

/**
 * The shortest page that keeps the icon tile: the tile and its gap take 124 dp, and a three-line
 * title with a four-line body, as in a narrow window, about 215 dp more. A page on a phone in
 * landscape is only about 160 dp tall, so there the tile goes.
 */
private val TILE_MIN_PAGE_HEIGHT = 360.dp
private val DOT = 8.dp

@Preview(name = "Light", widthDp = 413, heightDp = 917)
@Preview(name = "Dark", widthDp = 413, heightDp = 917, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Landscape", widthDp = 917, heightDp = 413)
@Composable
private fun OnboardingScreenPreview() {
  AroundAppTheme { OnboardingScreen(Role.EXPLORER, onDone = {}) }
}
