// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.AppContainer
import com.github.aroundteam2026.aroundapp.model.location.LocationRepository
import com.github.aroundteam2026.aroundapp.model.onboarding.OnboardingStore
import com.github.aroundteam2026.aroundapp.model.photo.readPhoto
import com.github.aroundteam2026.aroundapp.model.reservation.PROOF_PHOTO_LIMIT_BYTES
import com.github.aroundteam2026.aroundapp.model.sandbox.FixedLocationRepository
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxAppContainer
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxWorld
import com.github.aroundteam2026.aroundapp.ui.map.DEFAULT_MAP_CENTER
import java.io.IOException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A tutorial being played: its sandbox, its runner, and the store that keeps every ViewModel made
 * inside it, apart from the real app's.
 *
 * @property tutorial The flow played.
 * @property uid The user playing it.
 * @property container What its screens read instead of the app's repositories.
 */
class TutorialSession
internal constructor(
    val tutorial: Tutorial,
    val uid: String,
    val container: AppContainer,
    internal val world: SandboxWorld,
) : ViewModelStoreOwner {
  override val viewModelStore = ViewModelStore()

  private val _visibleTargets = MutableStateFlow(emptySet<TutorialTarget>())
  /** The targets on screen, as the host last reported them; the runner reads them. */
  internal val visibleTargets: StateFlow<Set<TutorialTarget>> = _visibleTargets.asStateFlow()

  /** Moves through the steps; it ends with the session, as the other ViewModels do. */
  val runner: TutorialRunner =
      ViewModelProvider(viewModelStore, TutorialRunner.factory(tutorial, world, visibleTargets))[
          TutorialRunner::class.java]

  /** Says that [targets] are now the ones on screen. */
  internal fun showTargets(targets: Set<TutorialTarget>) {
    _visibleTargets.value = targets
  }
}

/** Whether a tutorial is being played. */
sealed interface TutorialSessionState {
  /** No tutorial: the real app is shown. */
  data object Idle : TutorialSessionState

  /** A tutorial is about to start, once the user's position is known. */
  data object Starting : TutorialSessionState

  /** [session] is being played. */
  data class Playing(val session: TutorialSession) : TutorialSessionState
}

/**
 * Keeps the tutorial [uid] is playing, so it survives rotation, and drops everything it made when
 * it ends or the user signs out. Nothing is saved to disk before that: a tutorial interrupted by
 * the process's death starts over.
 *
 * @param progress Remembers the flows [uid] finished.
 * @param locations Reads the phone's position, around which the practice world is built.
 * @param readPhoto Reads a photo from the phone, or throws an [IOException] if it can't.
 * @param string Reads a string resource, to name what the practice world holds.
 */
class TutorialSessionViewModel(
    private val uid: String,
    private val progress: OnboardingStore,
    private val locations: LocationRepository,
    private val readPhoto: suspend (Uri) -> ByteArray,
    private val string: (Int) -> String,
) : ViewModel() {
  private val _state = MutableStateFlow<TutorialSessionState>(TutorialSessionState.Idle)
  /** The tutorial played now, if any; the host observes it. */
  val state: StateFlow<TutorialSessionState> = _state.asStateFlow()

  /** Starts [tutorial] from its first step, unless one is already being played. */
  fun start(tutorial: Tutorial) {
    if (_state.value != TutorialSessionState.Idle) return
    _state.value = TutorialSessionState.Starting
    viewModelScope.launch {
      val origin =
          withTimeoutOrNull(POSITION_TIMEOUT) { locations.currentLocation() } ?: DEFAULT_MAP_CENTER
      val world = SandboxWorld(initial = tutorial.scenario.build(origin, uid, string))
      val container =
          SandboxAppContainer(
              world = world,
              uid = uid,
              // The very position the world was built around, whatever the phone says later
              realLocations = FixedLocationRepository(origin),
              defaultLocation = origin,
              readPhoto = readPhoto,
          )
      _state.value = TutorialSessionState.Playing(TutorialSession(tutorial, uid, container, world))
    }
  }

  /** Ends the tutorial at any step, without counting it as done. */
  fun leave() {
    val session = playing() ?: return
    session.runner.leave()
    close(session)
  }

  /** Ends the tutorial and remembers it as done; before its last step is done, does nothing. */
  fun finish() {
    val session = playing() ?: return
    session.runner.finish()
    if (session.runner.uiState.value.ended != TutorialEnd.FINISHED) return
    close(session)
    viewModelScope.launch {
      try {
        progress.markDone(uid, session.tutorial.id, session.tutorial.version)
      } catch (_: IOException) {
        // It only counts as not done yet, which is no reason to keep the user from the real app
      }
    }
  }

  override fun onCleared() {
    playing()?.let(::close)
  }

  private fun playing() = (_state.value as? TutorialSessionState.Playing)?.session

  private fun close(session: TutorialSession) {
    _state.value = TutorialSessionState.Idle
    session.viewModelStore.clear()
  }

  companion object {
    /** How long to look for the phone's position before starting around the map's default. */
    internal val POSITION_TIMEOUT = 5.seconds

    /**
     * Builds the ViewModel for [uid] on the real app's [container], whose position and progress
     * store are all a tutorial uses of it. Only the application of [context] is kept. Photos are
     * read on [ioDispatcher].
     */
    fun factory(
        container: AppContainer,
        uid: String,
        context: Context,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): ViewModelProvider.Factory {
      val app = context.applicationContext
      return viewModelFactory {
        initializer {
          TutorialSessionViewModel(
              uid,
              container.onboarding,
              container.locations,
              readPhoto = { photo ->
                withContext(ioDispatcher) {
                  app.contentResolver.readPhoto(photo, PROOF_PHOTO_LIMIT_BYTES)
                }
              },
              string = app::getString,
          )
        }
      }
    }
  }
}
