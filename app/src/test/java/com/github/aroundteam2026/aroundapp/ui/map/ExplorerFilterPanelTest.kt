// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests the nearby explorers' filter panel: what a pick gives, and its reset. */
@RunWith(AndroidJUnit4::class)
class ExplorerFilterPanelTest {
  @get:Rule val compose = createComposeRule()

  private val given = mutableListOf<ExplorerFilters>()

  /** Shows the panel, which a pick updates as the view model would. */
  private fun show() {
    var current by mutableStateOf(ExplorerFilters())
    compose.setContent {
      AroundAppTheme {
        ExplorerFilterPanel(
            current,
            onFiltersChange = {
              given += it
              current = it
            },
        )
      }
    }
  }

  private fun option(id: Int) =
      compose.onNodeWithText(ApplicationProvider.getApplicationContext<Context>().getString(id))

  @Test
  fun eachPickKeepsTheOtherFilter() {
    show()

    option(R.string.explorers_filter_10_min).performClick()
    option(R.string.explorers_filter_3_h).performClick()

    assertEquals(
        listOf(
            ExplorerFilters(walk = WalkFilter.WITHIN_10_MIN),
            ExplorerFilters(WalkFilter.WITHIN_10_MIN, FreeForFilter.AT_LEAST_3_H),
        ),
        given,
    )
    option(R.string.explorers_filter_10_min).assertIsSelected()
    option(R.string.explorers_filter_3_h).assertIsSelected()
  }

  @Test
  fun resetOnlyShowsWhileAFilterIsOnAndClearsThem() {
    show()
    compose.onNodeWithTag(C.Tag.NEARBY_FILTERS_RESET).assertDoesNotExist()
    option(R.string.explorers_filter_5_min).performClick()

    compose.onNodeWithTag(C.Tag.NEARBY_FILTERS_RESET).performClick()

    assertEquals(ExplorerFilters(), given.last())
    compose.onNodeWithTag(C.Tag.NEARBY_FILTERS_RESET).assertDoesNotExist()
  }
}
