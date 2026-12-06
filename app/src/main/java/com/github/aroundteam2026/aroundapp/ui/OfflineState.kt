// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import android.util.Log
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** How long a disconnect must last before a screen treats it as offline. */
internal const val OFFLINE_HINT_DELAY_MS = 2_000L

/**
 * Whether to show the device as offline: only once a disconnect has lasted [OFFLINE_HINT_DELAY_MS],
 * so switching from Wi-Fi to mobile data doesn't flash a hint, but online again at once. If
 * observing fails, it says online: actions stay possible, and the repositories report those that
 * fail.
 *
 * @param logTag the caller's log tag, for a failure to observe.
 */
@OptIn(FlowPreview::class)
internal fun ConnectivityRepository.observeOffline(logTag: String): Flow<Boolean> =
    // NOSONAR below: Sonar's S1874 takes Flow.catch for deprecated code, but it isn't deprecated
    isOnline
        .catch { // NOSONAR
          Log.w(logTag, "Watching connectivity failed", it)
          emit(true)
        }
        .debounce { online -> if (online) 0L else OFFLINE_HINT_DELAY_MS }
        .map { online -> !online }

/**
 * Whether the device is online right now, with no delay: for an action that needs a connection,
 * which can't succeed from the first moment of a disconnect, while [observeOffline] holds back what
 * a screen shows. Online until the connectivity is known, and if observing it fails.
 *
 * @param scope keeps observing for as long as it lives, such as a ViewModel's.
 * @param logTag the caller's log tag, for a failure to observe.
 */
internal fun ConnectivityRepository.observeOnlineNow(
    scope: CoroutineScope,
    logTag: String,
): StateFlow<Boolean> =
    // NOSONAR below: Sonar's S1874 takes Flow.catch for deprecated code, but it isn't deprecated
    isOnline
        .catch { // NOSONAR
          Log.w(logTag, "Watching connectivity failed", it)
          emit(true)
        }
        .stateIn(scope, SharingStarted.Eagerly, true)
