// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SandboxUserRepositoryTest {
  private val ada = User("ada", "Ada", role = null, createdAt = 5L, pictureUrl = "gs://old")
  private val bob = User("bob", "Bob", Role.VENUE, createdAt = 6L)
  private val world = SandboxWorld(initial = SandboxSnapshot(users = listOf(ada, bob)))
  private val users = SandboxUserRepository(world)

  @Test
  fun aNewProfileIsStoredAsGivenAndShownToWhoeverWaitsForIt() = runTest {
    val eve = User("eve", "Eve", Role.EXPLORER, createdAt = 7L)
    val seen = emissionsOf(users.observeUser("eve"))
    assertNull(users.getUser("eve"))

    assertEquals(Result.success(Unit), users.createUser(eve))

    assertEquals(listOf(null, eve), seen)
    assertEquals(eve, users.getUser("eve"))
  }

  @Test
  fun creatingAProfileAgainFailsAndKeepsTheFirst() = runTest {
    val error = users.createUser(ada.copy(displayName = "Someone else")).exceptionOrNull()

    assertTrue("$error", error is IllegalStateException)
    assertEquals(ada, users.getUser("ada"))
  }

  @Test
  fun aRoleIsSetOnceAndOnlyForItsUser() = runTest {
    val seen = emissionsOf(users.observeUser("ada"))

    assertEquals(Result.success(Unit), users.setRole("ada", Role.EXPLORER))
    val again = users.setRole("ada", Role.VENUE).exceptionOrNull()

    assertTrue("$again", again is IllegalStateException)
    assertEquals(listOf(ada, ada.copy(role = Role.EXPLORER)), seen)
    assertEquals(bob, users.getUser("bob"))
  }

  @Test
  fun aProfileUpdateChangesOnlyItsNameAndPicture() = runTest {
    users.updateProfile("bob", "Bobby", "gs://new").getOrThrow()
    users.updateProfile("ada", "Ada L.", null).getOrThrow()

    assertEquals(bob.copy(displayName = "Bobby", pictureUrl = "gs://new"), users.getUser("bob"))
    assertEquals(ada.copy(displayName = "Ada L.", pictureUrl = null), users.getUser("ada"))
  }

  @Test
  fun writesToAMissingProfileFailAndCreateNothing() = runTest {
    listOf(users.setRole("eve", Role.VENUE), users.updateProfile("eve", "Eve", null)).forEach {
      assertTrue("$it", it.exceptionOrNull() is IllegalArgumentException)
    }
    assertEquals(listOf(ada, bob), world.state.value.users)
  }
}
