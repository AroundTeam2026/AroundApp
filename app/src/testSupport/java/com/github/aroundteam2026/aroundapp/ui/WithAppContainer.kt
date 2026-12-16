// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.github.aroundteam2026.aroundapp.model.AppContainer
import com.github.aroundteam2026.aroundapp.model.TestAppContainer

/** Shows [content] with [container] as its [LocalAppContainer], the fakes' by default. */
@Composable
fun WithAppContainer(
    container: AppContainer = TestAppContainer(),
    content: @Composable () -> Unit,
) = CompositionLocalProvider(LocalAppContainer provides container, content = content)
