// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.presence

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.common.GeoBounds
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.testing.SETUP_TIMEOUT_MS
import com.github.aroundteam2026.aroundapp.testing.emulatorClient
import com.github.aroundteam2026.aroundapp.testing.readBypassingRules
import com.github.aroundteam2026.aroundapp.testing.signInNewUser
import com.github.aroundteam2026.aroundapp.testing.withTimeoutBlocking
import com.github.aroundteam2026.aroundapp.testing.writeBypassingRules
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests [PresenceRepositoryFirestore] on the Auth and Firestore emulators, so firestore.rules
 * apply. Three fresh explorers, each on their own client, show themselves in and around [BOUNDS].
 * Earlier tests and runs leave presences in the collection, so the tests only look at their own
 * explorers.
 */
@RunWith(AndroidJUnit4::class)
class PresenceRepositoryFirestoreTest {
  private lateinit var myDb: FirebaseFirestore
  private lateinit var me: String
  private lateinit var other: String
  private lateinit var third: String
  private lateinit var mine: PresenceRepositoryFirestore
  private lateinit var theirs: PresenceRepositoryFirestore
  private lateinit var thirds: PresenceRepositoryFirestore

  @Before
  fun setUp() = runBlocking {
    withTimeout(SETUP_TIMEOUT_MS) {
      me = signInNewUser(MY_APP, Role.EXPLORER)
      other = signInNewUser(OTHER_APP, Role.EXPLORER)
      third = signInNewUser(THIRD_APP, Role.EXPLORER)
    }
    myDb = emulatorClient(MY_APP)
    mine = PresenceRepositoryFirestore(myDb)
    theirs = PresenceRepositoryFirestore(emulatorClient(OTHER_APP))
    thirds = PresenceRepositoryFirestore(emulatorClient(THIRD_APP))
  }

  @Test
  fun show_storesTheLocationRoundedTo4Decimals() = withTimeoutBlocking {
    val until = later()
    mine.show(me, EXACT, until).getOrThrow()

    val stored =
        checkNotNull(readBypassingRules("$EXPLORER_PRESENCE/$me")) { "show stored no document" }
    val point = stored.getJSONObject(LOCATION).getJSONObject("geoPointValue")
    assertEquals(ROUNDED.lat, point.getDouble("latitude"), 0.0)
    assertEquals(ROUNDED.lng, point.getDouble("longitude"), 0.0)
    val own = checkNotNull(mine.observeOwn(me).first { it != null })
    assertEquals(ROUNDED, own.location)
    assertEquals(until, own.availableUntil)
  }

  @Test
  fun hide_deletesTheDocumentAndObserveOwnThenEmitsNull() = withTimeoutBlocking {
    // One observer lives through showing and hiding, as the visibility screen does
    val own = Channel<ExplorerPresence?>(Channel.UNLIMITED)
    val observer =
        launch(start = CoroutineStart.UNDISPATCHED) { mine.observeOwn(me).collect { own.send(it) } }
    mine.show(me, INSIDE, later()).getOrThrow()
    own.receiveAsFlow().first { it != null }

    mine.hide(me).getOrThrow()

    own.receiveAsFlow().first { it == null }
    assertNull(readBypassingRules("$EXPLORER_PRESENCE/$me"))
    // Hiding an explorer who isn't shown succeeds
    assertTrue(mine.hide(me).isSuccess)
    observer.cancel()
  }

  @Test
  fun observeNearby_returnsTheExplorersInsideTheBoundsOnly() = withTimeoutBlocking {
    mine.show(me, INSIDE, later()).getOrThrow()
    // Firestore only filters the latitude: the app must leave out this longitude itself
    theirs.show(other, EAST_OF_BOUNDS, later()).getOrThrow()
    thirds.show(third, NORTH_OF_BOUNDS, later()).getOrThrow()

    // Firestore leaves out the latitudes outside the band, so phones never download them
    val band = mine.nearbyQuery(BOUNDS).get(Source.SERVER).await().documents.map { it.id }
    assertTrue(other in band)
    assertFalse(third in band)

    // One listener lives through the move, as the map does
    val nearby = Channel<Set<String>>(Channel.UNLIMITED)
    val observer =
        launch(start = CoroutineStart.UNDISPATCHED) {
          mine.observeNearby(BOUNDS, System.currentTimeMillis()).collect { nearby.send(ours(it)) }
        }
    nearby.receiveAsFlow().first { it == setOf(me) }

    theirs.show(other, ALSO_INSIDE, later()).getOrThrow()

    nearby.receiveAsFlow().first { it == setOf(me, other) }
    observer.cancel()
  }

  @Test
  fun observeNearby_leavesOutExplorersWhoseTimeHasPassed() = withTimeoutBlocking {
    val until = later()
    theirs.show(other, INSIDE, until).getOrThrow()
    cacheEveryPresence()

    mine.observeNearby(BOUNDS, until - 1).first { other in ours(it) }
    assertEquals(emptySet<String>(), ours(mine.observeNearby(BOUNDS, until).first()))
  }

  @Test
  fun showAndHide_failWhenTheRulesRefuseAndChangeNothing() = withTimeoutBlocking {
    // Well past the 24 hours allowed, so the server's later clock can't bring it back within
    val tooLate = System.currentTimeMillis() + (MAX_PRESENCE_HOURS + 1) * HOUR_MS
    assertTrue(mine.show(me, INSIDE, tooLate).isFailure)
    assertNull(readBypassingRules("$EXPLORER_PRESENCE/$me"))

    theirs.show(other, INSIDE, later()).getOrThrow()
    assertTrue(mine.hide(other).isFailure)
    assertNotNull(readBypassingRules("$EXPLORER_PRESENCE/$other"))
  }

  @Test
  fun observeOwn_skipsAMalformedDocument() = withTimeoutBlocking {
    val own = Channel<ExplorerPresence?>(Channel.UNLIMITED)
    val observer =
        launch(start = CoroutineStart.UNDISPATCHED) { mine.observeOwn(me).collect { own.send(it) } }
    mine.show(me, INSIDE, later()).getOrThrow()
    own.receiveAsFlow().first { it != null }

    // A field the bypassing write leaves out is kept, so the location is replaced, not removed
    writeBypassingRules("$EXPLORER_PRESENCE/$me", mapOf(LOCATION to NOT_A_GEOPOINT))

    own.receiveAsFlow().first { it == null }
    assertNotNull(readBypassingRules("$EXPLORER_PRESENCE/$me"))
    observer.cancel()
  }

  /** The uids of this test's explorers among [presences]. */
  private fun ours(presences: List<ExplorerPresence>): Set<String> =
      presences.map { it.uid }.filter { it in setOf(me, other, third) }.toSet()

  /** Caches every presence on my client, so a listener's first emission already holds them all. */
  private suspend fun cacheEveryPresence() {
    myDb.collection(EXPLORER_PRESENCE).get(Source.SERVER).await()
  }

  /** An `availableUntil` the rules accept: well ahead of now, and within the 24 hours allowed. */
  private fun later() = System.currentTimeMillis() + AVAILABLE_FOR_MS

  private companion object {
    const val MY_APP = "presence-test-me"
    const val OTHER_APP = "presence-test-other"
    const val THIRD_APP = "presence-test-third"
    const val EXPLORER_PRESENCE = "explorer_presence"
    const val LOCATION = "location"

    const val HOUR_MS = 60 * 60 * 1_000L
    const val AVAILABLE_FOR_MS = HOUR_MS

    /** What a document stores in place of its location to be malformed. */
    const val NOT_A_GEOPOINT = "nowhere"

    /** A GPS position, and what is stored of it at 4 decimals. */
    val EXACT = Location(46.519654, 6.632273)
    val ROUNDED = Location(46.5197, 6.6323)

    val BOUNDS = GeoBounds(south = 46.5, west = 6.6, north = 46.54, east = 6.66)
    val INSIDE = Location(46.52, 6.63)
    val ALSO_INSIDE = Location(46.53, 6.64)
    val EAST_OF_BOUNDS = Location(46.52, 7.5)
    val NORTH_OF_BOUNDS = Location(47.5, 6.63)
  }
}
