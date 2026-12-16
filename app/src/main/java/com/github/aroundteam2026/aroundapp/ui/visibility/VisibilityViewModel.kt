// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.visibility

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.AppContainer
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.LocationRepository
import com.github.aroundteam2026.aroundapp.model.presence.ExplorerPresence
import com.github.aroundteam2026.aroundapp.model.presence.MAX_PRESENCE_HOURS
import com.github.aroundteam2026.aroundapp.model.presence.PresenceRepository
import com.github.aroundteam2026.aroundapp.ui.observeOffline
import com.github.aroundteam2026.aroundapp.ui.observeOnlineNow
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Lets the explorer [uid] be seen by other explorers for a preset time or until a time they pick,
 * add [EXTENSION_MINUTES] while visible, or hide again.
 *
 * Showing and adding time read a fresh precise location, as the explorer may have moved, and give
 * it to [PresenceRepository.show], which rounds it before storing it. No end is ever more than
 * [MAX_PRESENCE_HOURS] ahead, which the rules refuse. The state follows
 * [PresenceRepository.observeOwn], and turns hidden by itself once the end passes, as Firestore's
 * TTL policy can take a day to delete the document. Every change needs a connection.
 *
 * @param clock The current time in epoch milliseconds.
 * @param zone The time zone of midnight and of a custom end time.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VisibilityViewModel(
    private val uid: String,
    private val presence: PresenceRepository,
    private val locations: LocationRepository,
    connectivity: ConnectivityRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {
  /** Whether the phone is online now, so an action can't start from the first moment offline. */
  private val online = connectivity.observeOnlineNow(viewModelScope, TAG)
  private val loads = MutableStateFlow(0)
  private val sending = MutableStateFlow(Sending())

  /** The action that failed last, which [retry] runs again. */
  private var failed: (() -> Unit)? = null

  /**
   * The card's state. It changes by itself when the explorer stops being visible, when "+30 min"
   * starts fitting under the limit, and at [ALL_DAY_LAST_HOUR]:00, when "All day" stops being
   * offered.
   *
   * Those waits don't count while the phone sleeps, so the state stops [STOP_TIMEOUT_MS] after the
   * screen does and is worked out again on return: the screen must collect it with
   * `collectAsStateWithLifecycle`.
   */
  val state: StateFlow<VisibilityUiState> =
      combine(ownVisibility(), connectivity.observeOffline(TAG), sending, ::Triple)
          .transformLatest { (own, offline, sending) ->
            val until = (own as? Own.Read)?.until
            while (true) {
              val now = clock()
              emit(stateAt(now, own, until, offline, sending))
              // No wake-up at midnight: "All day" is back once the state is worked out again
              val next =
                  listOfNotNull(until, allDayLast(now), until?.let(::extendableFrom))
                      .filter { it > now }
                      .minOrNull() ?: break
              delay(next - now)
            }
          }
          .stateIn(
              viewModelScope,
              SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
              VisibilityUiState(),
          )

  /**
   * Shows the explorer at their current location until [preset] ends. Does nothing offline, while
   * another change is being sent, or for a preset that isn't offered anymore.
   */
  fun show(preset: VisibilityPreset) {
    share(again = { show(preset) }) { endOf(preset, it) }
  }

  /**
   * Shows the explorer at their current location until [time] next comes, today or tomorrow. Does
   * nothing offline or while another change is being sent.
   */
  fun showUntil(time: LocalTime) {
    share(again = { showUntil(time) }) { now ->
      at(now, days = 0, time).takeIf { it > now } ?: at(now, days = 1, time)
    }
  }

  /**
   * Adds [EXTENSION_MINUTES] to the end, at the explorer's current location. Does nothing when it
   * isn't offered ([VisibilityUiState.canExtend]), offline or while another change is being sent.
   */
  fun extend() {
    share(again = ::extend) { extendedEnd(state.value.visibleUntil, it) }
  }

  /** Hides the explorer. Does nothing offline or while another change is being sent. */
  fun hide() {
    send(VisibilityError.HIDE_FAILED, again = ::hide) {
      presence.hide(uid).getOrThrow()
      null
    }
  }

  /**
   * Runs the change that failed again, or reads the explorer's visibility again. The error goes
   * first, so a change that isn't offered anymore, as "All day" from [ALL_DAY_LAST_HOUR]:00, just
   * clears it.
   */
  fun retry() {
    val again = failed
    if (again == null) {
      loads.update { it + 1 }
      return
    }
    failed = null
    sending.update { it.copy(error = null) }
    again()
  }

  /**
   * Shows the explorer at their current location until [endAt] gives for the current time, kept
   * under [MAX_PRESENCE_HOURS] from then. Does nothing when [endAt] gives null.
   */
  private fun share(again: () -> Unit, endAt: (now: Long) -> Long?) {
    if (endAt(clock()) == null) return
    send(VisibilityError.SHOW_FAILED, again) {
      val now = clock()
      val until = endAt(now) ?: return@send null
      val here = locations.currentPreciseLocation() ?: return@send VisibilityError.NO_LOCATION
      presence.show(uid, here, minOf(until, latestEnd(now))).getOrThrow()
      null
    }
  }

  /**
   * Runs [action] unless one is already being sent or the phone is offline. [action] returns the
   * error to show, or null when it worked; a thrown exception shows [failure].
   */
  private fun send(
      failure: VisibilityError,
      again: () -> Unit,
      action: suspend () -> VisibilityError?,
  ) {
    if (sending.value.busy || !online.value) return
    sending.value = Sending(busy = true)
    viewModelScope.launch {
      val error =
          try {
            action()
          } catch (cancelled: CancellationException) {
            throw cancelled
          } catch (e: Exception) {
            Log.w(TAG, "Changing the explorer's visibility failed", e)
            failure
          }
      // action returns null when it worked, so error can be null: Sonar's S6619 misses it
      failed = again.takeIf { error != null } // NOSONAR
      sending.value = Sending(error = error)
    }
  }

  // NOSONAR below: observeOwn emits null while the explorer is hidden, which Sonar's S6619 misses,
  // and its S1874 takes Flow.catch for deprecated code, but it isn't deprecated
  private fun ownVisibility(): Flow<Own> = loads.flatMapLatest {
    presence
        .observeOwn(uid)
        .map<ExplorerPresence?, Own> { Own.Read(it?.availableUntil) } // NOSONAR
        .onStart { emit(Own.Loading) }
        .catch { // NOSONAR
          Log.w(TAG, "Reading the explorer's visibility failed", it)
          emit(Own.Failed)
        }
  }

  private fun stateAt(now: Long, own: Own, until: Long?, offline: Boolean, sending: Sending) =
      VisibilityUiState(
          loading = own == Own.Loading,
          visibleUntil = until?.takeIf { it > now },
          presets = VisibilityPreset.entries.filter { endOf(it, now) != null },
          canExtend = extendedEnd(until, now) != null,
          offline = offline,
          busy = sending.busy,
          error = sending.error ?: VisibilityError.LOAD_FAILED.takeIf { own == Own.Failed },
      )

  /**
   * When [preset] ends if picked at [now]: its [VisibilityPreset.minutes] later, or midnight for
   * "All day". Null when it isn't offered then.
   */
  private fun endOf(preset: VisibilityPreset, now: Long): Long? {
    val minutes = preset.minutes
    return if (minutes != null) now + minutes * MINUTE_MS
    else at(now, days = 1, LocalTime.MIDNIGHT).takeIf { now < allDayLast(now) }
  }

  /** The end after "+30 min", or null while hidden or when it would pass [latestEnd]. */
  private fun extendedEnd(until: Long?, now: Long): Long? =
      until?.takeIf { it > now }?.plus(EXTENSION_MS)?.takeIf { it <= latestEnd(now) }

  /** When "+30 min" on an end at [until] starts fitting under [latestEnd]. */
  private fun extendableFrom(until: Long): Long = until + EXTENSION_MS - MAX_LEAD_MS

  /** The latest end allowed at [now]. */
  private fun latestEnd(now: Long): Long = now + MAX_LEAD_MS

  /** [ALL_DAY_LAST_HOUR]:00 on the day of [now], when "All day" stops being offered. */
  private fun allDayLast(now: Long): Long = at(now, days = 0, LocalTime.of(ALL_DAY_LAST_HOUR, 0))

  /** [time] on the day [days] after the day of [now], in [zone]. */
  private fun at(now: Long, days: Long, time: LocalTime): Long =
      Instant.ofEpochMilli(now)
          .atZone(zone)
          .toLocalDate()
          .plusDays(days)
          .atTime(time)
          .atZone(zone)
          .toInstant()
          .toEpochMilli()

  /** The explorer's own visibility as last read: [Read.until] is null while hidden. */
  private sealed interface Own {
    data object Loading : Own

    data object Failed : Own

    data class Read(val until: Long?) : Own
  }

  /** Whether a change is being sent, and what the last one failed with. */
  private data class Sending(val busy: Boolean = false, val error: VisibilityError? = null)

  companion object {
    /** From this hour on, "All day" isn't offered, as it would last an hour or less. */
    const val ALL_DAY_LAST_HOUR = 23

    /** The minutes "+30 min" adds to the end. */
    const val EXTENSION_MINUTES = 30
    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 60 * MINUTE_MS
    private const val EXTENSION_MS = EXTENSION_MINUTES * MINUTE_MS

    /**
     * How far ahead an end can be: [MAX_PRESENCE_HOURS], less a minute in case this phone's clock
     * is a little ahead of the server's, which the rules check against.
     */
    private const val MAX_LEAD_MS = MAX_PRESENCE_HOURS * HOUR_MS - MINUTE_MS

    /** How long [state] keeps going after the screen stops collecting it. */
    internal const val STOP_TIMEOUT_MS = 5_000L
    private const val TAG = "Visibility"

    /** Builds the ViewModel of the explorer [uid] on the [container]'s repositories. */
    fun factory(container: AppContainer, uid: String): ViewModelProvider.Factory =
        viewModelFactory {
          initializer {
            VisibilityViewModel(
                uid,
                container.presences,
                container.locations,
                container.connectivity,
            )
          }
        }
  }
}
