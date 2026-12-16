// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.testVenue
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SandboxVenueRepositoryTest {
  private val cafe = testVenue(id = "cafe", address = "Rue 1")
  private val bar = testVenue(id = "bar", name = "Bar")
  private val world = SandboxWorld(initial = SandboxSnapshot(venues = listOf(cafe, bar)))
  private val venues = SandboxVenueRepository(world)

  @Test
  fun aNewVenueIsStoredAsGivenAndShownToWhoeverWaitsForIt() = runTest {
    val shop = testVenue(id = "shop", location = null)
    val seen = emissionsOf(venues.observeVenue("shop"))
    assertNull(venues.getVenue("shop"))

    assertEquals(Result.success(Unit), venues.createVenue(shop))

    assertEquals(listOf(null, shop), seen)
    assertEquals(shop, venues.getVenue("shop"))
  }

  @Test
  fun creatingAVenueAgainFailsAndKeepsTheFirst() = runTest {
    val error = venues.createVenue(cafe.copy(name = "Other")).exceptionOrNull()

    assertTrue("$error", error is IllegalStateException)
    assertEquals(cafe, venues.getVenue("cafe"))
  }

  @Test
  fun eachSetterChangesOnlyItsOwnFields() = runTest {
    val place = Location(46.0, 6.0)

    venues.setArea("cafe", place, radiusMeters = 80, address = null).getOrThrow()
    var expected = cafe.copy(location = place, radiusMeters = 80, address = null)
    assertEquals(expected, venues.getVenue("cafe"))

    venues.setName("cafe", "Café Nova").getOrThrow()
    expected = expected.copy(name = "Café Nova")
    assertEquals(expected, venues.getVenue("cafe"))

    venues.setPicture("cafe", "gs://picture").getOrThrow()
    assertEquals(expected.copy(pictureUrl = "gs://picture"), venues.getVenue("cafe"))

    venues.setPicture("cafe", null).getOrThrow()
    assertEquals(expected, venues.getVenue("cafe"))
    assertEquals(bar, venues.getVenue("bar"))
  }

  @Test
  fun writesToAMissingVenueFailAndCreateNothing() = runTest {
    listOf(
            venues.setArea("shop", Location(0.0, 0.0), radiusMeters = 50, address = null),
            venues.setName("shop", "Shop"),
            venues.setPicture("shop", null),
        )
        .forEach { assertTrue("$it", it.exceptionOrNull() is IllegalArgumentException) }
    assertEquals(listOf(cafe, bar), world.state.value.venues)
  }

  @Test
  fun observingVenuesGivesTheExistingOnesAmongTheIdsAndTheirChanges() = runTest {
    val seen = emissionsOf(venues.observeVenues(setOf("cafe", "missing")))
    val none = emissionsOf(venues.observeVenues(emptySet()))

    venues.setName("bar", "Not watched")
    venues.setName("cafe", "Café Nova")

    assertEquals(listOf(listOf(cafe), listOf(cafe.copy(name = "Café Nova"))), seen)
    assertEquals(listOf(emptyList<Any>()), none)
  }
}
