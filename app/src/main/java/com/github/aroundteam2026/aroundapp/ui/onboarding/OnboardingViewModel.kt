// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.AppContainer
import com.github.aroundteam2026.aroundapp.model.onboarding.OnboardingStore
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Where the first-run pages stand for the signed-in explorer or venue. */
enum class OnboardingStatus {
  /** Whether they were seen is being read; nothing is shown yet. */
  CHECKING,
  /** The pages are shown. */
  SHOWING,
  /** Seen before, finished or skipped: home is shown. */
  DONE,
}

/**
 * Decides whether the explorer or venue [uid] sees the first-run pages, and remembers once they
 * have.
 *
 * Kept per uid by [store], so each account on the phone sees them once.
 */
class OnboardingViewModel(private val store: OnboardingStore, private val uid: String) :
    ViewModel() {

  private val _state = MutableStateFlow(OnboardingStatus.CHECKING)
  /** Where the pages stand now; the gate observes it. */
  val state: StateFlow<OnboardingStatus> = _state.asStateFlow()

  init {
    viewModelScope.launch {
      _state.value = if (store.wasSeen(uid)) OnboardingStatus.DONE else OnboardingStatus.SHOWING
    }
  }

  /** "Skip" or "Get started": home opens at once, then the pages are remembered as seen. */
  fun finish() {
    if (_state.value != OnboardingStatus.SHOWING) return
    _state.value = OnboardingStatus.DONE
    viewModelScope.launch {
      try {
        store.markSeen(uid)
      } catch (_: IOException) {
        // The pages show again next launch, which is better than a home that doesn't open
      }
    }
  }

  companion object {
    /**
     * Builds the ViewModel for the account [uid] on the [container]'s onboarding store, for
     * `viewModel(factory = ...)`.
     */
    fun factory(container: AppContainer, uid: String): ViewModelProvider.Factory =
        viewModelFactory {
          initializer { OnboardingViewModel(container.onboarding, uid) }
        }
  }
}
