// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.onboarding.OnboardingStore
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Where the first-run onboarding stands for the signed-in user. */
enum class Onboarding {
  /** Whether it was seen is being read; nothing is shown yet. */
  CHECKING,
  /** The intro pages are shown. */
  INTRO,
  /** The practice quest is being played. */
  PRACTICE,
  /** Seen before, finished or skipped: home is shown. */
  DONE,
}

/**
 * Decides whether the user [uid] sees the first-run onboarding, and remembers once they have.
 *
 * Kept per uid by [store], so each account on the phone sees it once.
 */
class OnboardingViewModel(private val store: OnboardingStore, private val uid: String) :
    ViewModel() {

  private val _state = MutableStateFlow(Onboarding.CHECKING)
  val state: StateFlow<Onboarding> = _state.asStateFlow()

  init {
    viewModelScope.launch {
      _state.value = if (store.wasSeen(uid)) Onboarding.DONE else Onboarding.INTRO
    }
  }

  /** "Try a practice quest" on the last intro page. */
  fun startPractice() {
    if (_state.value == Onboarding.INTRO) _state.value = Onboarding.PRACTICE
  }

  /**
   * "Skip", or leaving or finishing the practice: home opens at once, then the onboarding is
   * remembered as seen.
   */
  fun finish() {
    if (_state.value != Onboarding.INTRO && _state.value != Onboarding.PRACTICE) return
    _state.value = Onboarding.DONE
    viewModelScope.launch {
      try {
        store.markSeen(uid)
      } catch (_: IOException) {
        // The pages show again next launch, which is better than a home that doesn't open
      }
    }
  }

  companion object {
    fun factory(store: OnboardingStore, uid: String): ViewModelProvider.Factory = viewModelFactory {
      initializer { OnboardingViewModel(store, uid) }
    }
  }
}
