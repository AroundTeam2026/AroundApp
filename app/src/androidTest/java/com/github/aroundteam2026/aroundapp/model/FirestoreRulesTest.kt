// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.github.aroundteam2026.aroundapp.model.chat.CHAT_DURATION
import com.github.aroundteam2026.aroundapp.model.chat.MAX_MESSAGE_LENGTH
import com.github.aroundteam2026.aroundapp.model.chat.RESERVATION_CHAT_DURATION
import com.github.aroundteam2026.aroundapp.model.chat.directChatId
import com.github.aroundteam2026.aroundapp.model.party.MAX_PARTY_CODE_LOOKUPS
import com.github.aroundteam2026.aroundapp.model.party.MAX_PARTY_SIZE
import com.github.aroundteam2026.aroundapp.model.presence.MAX_PRESENCE_HOURS
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.testing.FirebaseEmulator
import com.github.aroundteam2026.aroundapp.testing.writeBypassingRules
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.GeoPoint
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.WriteBatch
import com.google.firebase.firestore.firestore
import java.util.UUID
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Checks firestore.rules against the Firestore emulator, signed in as real emulator users. Every
 * test uses fresh users and documents, so tests never see each other's data.
 */
@RunWith(AndroidJUnit4::class)
class FirestoreRulesTest {

  private val auth = Firebase.auth
  private val db = Firebase.firestore

  @Before
  fun setUp() {
    FirebaseEmulator.connect()
    signOut()
  }

  // ---- users ----

  @Test
  fun signedInUsersReadProfilesButOnlyOwnersWriteThem() {
    val alice = newUser()
    val bob = newUser()

    signInAs(bob)
    assertSucceeds(user(bob).set(profile(role = null)))
    assertDenied(user(alice).set(profile(role = null)))
    signInAs(alice)
    assertSucceeds(user(alice).set(profile(role = null)))
    signInAs(bob)
    assertEquals(
        DISPLAY_NAME,
        assertSucceeds(user(alice).get(Source.SERVER)).getString("displayName"),
    )
    assertEquals(
        DISPLAY_NAME,
        assertSucceeds(user(bob).get(Source.SERVER)).getString("displayName"),
    )
    assertDenied(db.collection("users").get(Source.SERVER))
  }

  @Test
  fun roleCanBeChosenOnceAndNeverChanged() {
    val alice = newUser()
    signInAs(alice)
    assertSucceeds(user(alice).set(profile(role = null)))

    assertSucceeds(user(alice).update("role", "EXPLORER"))
    assertDenied(user(alice).update("role", "VENUE"))
    assertDenied(user(alice).update("role", null))
  }

  @Test
  fun profileOwnerEditsNameAndPictureWithoutChangingTheRoleOrCreatedAt() {
    val alice = newUser()
    val bob = newUser()
    signInAs(alice)
    assertSucceeds(user(alice).set(profile(role = "EXPLORER")))

    assertSucceeds(
        user(alice)
            .update(
                "displayName",
                "Grace",
                "pictureUrl",
                "gs://bucket/user-pictures/${alice.uid}/1",
            )
    )
    assertDenied(user(alice).update("pictureUrl", 42))
    assertDenied(user(alice).update("pictureUrl", "gs://bucket/user-pictures/${bob.uid}/1"))
    assertDenied(user(alice).update("pictureUrl", "gs://bucket/user-pictures/${alice.uid}/1/extra"))
    val picturePrefix = "gs://bucket/user-pictures/${alice.uid}/"
    assertDenied(
        user(alice).update("pictureUrl", picturePrefix + "x".repeat(2001 - picturePrefix.length))
    )
    assertSucceeds(user(alice).update("displayName", "x".repeat(100)))
    assertDenied(user(alice).update("createdAt", Timestamp.now()))
    assertDenied(user(bob).update("displayName", "Other"))
    assertEquals(
        "x".repeat(100),
        assertSucceeds(user(alice).get(Source.SERVER)).getString("displayName"),
    )
    signOut()
    assertDenied(user(alice).get(Source.SERVER))
  }

  @Test
  fun roleMustBeExplorerOrVenue() {
    val alice = newUser()
    signInAs(alice)
    assertDenied(user(alice).set(profile(role = "ADMIN")))
  }

  @Test
  fun profileMustFollowTheSchema() {
    val alice = newUser()
    val valid = profile(role = null)

    assertOnlyValidWriteSucceeds(
        user(alice),
        valid,
        mapOf(
            "an unknown field" to valid + ("email" to alice.email),
            "no createdAt" to valid - "createdAt",
            "a displayName that is not a string" to valid + ("displayName" to 42),
            "a displayName over the limit" to valid + ("displayName" to "x".repeat(101)),
        ),
    )
  }

  // ---- notification tokens ----

  @Test
  fun userSavesSavesAgainAndDeletesTheirOwnToken() {
    val alice = newUser()

    assertSucceeds(token(alice).set(tokenData()))
    assertSucceeds(token(alice).set(tokenData()))
    assertSucceeds(token(alice).delete())
  }

  @Test
  fun nobodyWritesOrDeletesAnotherUsersToken() {
    val alice = newUser()
    assertSucceeds(token(alice).set(tokenData()))
    newUser()

    assertDenied(token(alice).set(tokenData()), "another user's save")
    assertDenied(token(alice).delete(), "another user's delete")
    signOut()
    assertDenied(token(alice).set(tokenData()), "a signed-out save")
    assertDenied(token(alice).delete(), "a signed-out delete")
  }

  @Test
  fun nobodyReadsTokensFromTheApp() {
    val alice = newUser()
    assertSucceeds(token(alice).set(tokenData()))

    assertDenied(token(alice).get(Source.SERVER), "the owner's get")
    assertDenied(tokens(alice).get(Source.SERVER), "the owner's list")
    newUser()
    assertDenied(token(alice).get(Source.SERVER), "another user's get")
    assertDenied(tokens(alice).get(Source.SERVER), "another user's list")
  }

  @Test
  fun tokenMustFollowTheSchema() {
    val alice = newUser()
    val valid = tokenData()

    assertOnlyValidWriteSucceeds(
        token(alice),
        valid,
        mapOf(
            "an unknown field" to valid + ("platform" to "android"),
            "no updatedAt" to emptyMap(),
            "a client updatedAt" to mapOf("updatedAt" to Timestamp.now()),
            "an updatedAt that is not a timestamp" to mapOf("updatedAt" to 42),
        ),
    )
  }

  // ---- venues ----

  @Test
  fun venueIsReadableBySignedInUsersAndWritableByItsOwnerOnly() {
    val venue = newUser(Role.VENUE)
    val otherVenue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)

    signInAs(venue)
    assertSucceeds(venueOf(venue).set(venueData()))

    signInAs(explorer)
    assertSucceeds(venueOf(venue).get(Source.SERVER))

    // A venue account passes the role check, so only the owner check can deny it
    signInAs(otherVenue)
    assertDenied(venueOf(venue).set(mapOf("name" to "Taken"), SetOptions.merge()))
    assertDenied(venueOf(venue).delete())

    signOut()
    assertDenied(venueOf(venue).get(Source.SERVER))
  }

  @Test
  fun onlyVenueAccountsWriteTheirVenue() {
    val explorer = newUser(Role.EXPLORER)
    assertDenied(venueOf(explorer).set(venueData()), "an explorer")

    val withoutProfile = newUser()
    assertDenied(venueOf(withoutProfile).set(venueData()), "an account without a profile")

    val withoutRole = newUser()
    assertSucceeds(user(withoutRole).set(profile(role = null)))
    assertDenied(venueOf(withoutRole).set(venueData()), "an account that hasn't chosen a role")
  }

  @Test
  fun venueMustFollowTheSchema() {
    val venue = newUser(Role.VENUE)
    val valid = venueData()

    assertOnlyValidWriteSucceeds(
        venueOf(venue),
        valid,
        mapOf(
            "a name over 100 characters" to valid + ("name" to "x".repeat(101)),
            "a radius under 20 m" to valid + ("radiusMeters" to 19),
            "a radius over 200 m" to valid + ("radiusMeters" to 201),
            "a location that is not a GeoPoint" to valid + ("location" to "Lausanne"),
            "no createdAt" to valid - "createdAt",
            "an unknown field" to valid + ("ownerUid" to venue.uid),
        ),
    )
    assertDenied(venueOf(venue).update("radiusMeters", 500), "an update that breaks the schema")
    // Optional fields are omitted when null
    assertSucceeds(venueOf(venue).set(valid - listOf("location", "address", "featuredQuestId")))
  }

  /** The picture's type and length checks are shared with users, so they're tested there. */
  @Test
  fun venueSetsAPictureOnlyInItsOwnFolderAndCanStillBeRenamed() {
    val venue = newUser(Role.VENUE)
    val other = newUser(Role.VENUE)
    signInAs(venue)
    assertSucceeds(venueOf(venue).set(venueData()))

    assertSucceeds(venueOf(venue).update("pictureUrl", "gs://bucket/venue-pictures/${venue.uid}/1"))
    // The whole document is checked on every write, so a stored picture must not block a rename
    assertSucceeds(venueOf(venue).update("name", "Café Lumière"))
    assertDenied(
        venueOf(venue).update("pictureUrl", "gs://bucket/venue-pictures/${other.uid}/1"),
        "a picture in another venue's folder",
    )
    assertDenied(
        venueOf(venue).update("pictureUrl", "gs://bucket/user-pictures/${venue.uid}/1"),
        "a picture outside venue-pictures",
    )
  }

  // ---- quests ----

  @Test
  fun venueCreatesQuestsOnlyUnderItsOwnId() {
    val venue = newUser(Role.VENUE)
    val other = newUser(Role.VENUE)
    signInAs(venue)

    assertSucceeds(newQuest().set(questData(venue)))
    assertDenied(newQuest().set(questData(other)))
  }

  @Test
  fun onlyVenueAccountsWriteQuests() {
    val explorer = newUser(Role.EXPLORER)
    assertDenied(newQuest().set(questData(explorer)), "an explorer")

    val withoutProfile = newUser()
    assertDenied(newQuest().set(questData(withoutProfile)), "an account without a profile")
  }

  @Test
  fun questsAreReadableBySignedInUsersOnly() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser()
    signInAs(venue)
    val quest = newQuest()
    assertSucceeds(quest.set(questData(venue)))

    signInAs(explorer)
    assertSucceeds(quest.get(Source.SERVER))
    signOut()
    assertDenied(quest.get(Source.SERVER))
  }

  @Test
  fun onlyItsVenueReadsADraftQuest() {
    val venue = newUser(Role.VENUE)
    val otherVenue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val draft = db.collection("quests").document(questOf(venue, status = "DRAFT"))
    val venuesQuests = db.collection("quests").whereEqualTo("venueId", venue.uid)
    assertSucceeds(draft.get(Source.SERVER))
    assertSucceeds(venuesQuests.get(Source.SERVER))

    for ((reader, who) in listOf(explorer to "an explorer", otherVenue to "another venue")) {
      signInAs(reader)
      assertDenied(draft.get(Source.SERVER), "$who's get")
      assertDenied(venuesQuests.get(Source.SERVER), "$who's list of the venue's quests")
    }
  }

  @Test
  fun anyoneSignedInReadsAnArchivedQuest() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val archived = db.collection("quests").document(questOf(venue, status = "ARCHIVED"))

    signInAs(explorer)
    assertSucceeds(archived.get(Source.SERVER))
  }

  @Test
  fun othersListQuestsOnlyByTheirStatus() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    questOf(venue)
    val quests = db.collection("quests")

    signInAs(explorer)
    // The map's query and a venue page's
    assertSucceeds(quests.whereEqualTo("status", "ACTIVE").get(Source.SERVER))
    assertSucceeds(
        quests
            .whereEqualTo("venueId", venue.uid)
            .whereEqualTo("status", "ACTIVE")
            .get(Source.SERVER)
    )
    assertDenied(quests.whereEqualTo("status", "DRAFT").get(Source.SERVER), "the drafts")
    assertDenied(quests.get(Source.SERVER), "every quest, drafts included")
  }

  @Test
  fun anyoneSignedInFindsThatAQuestIsMissing() {
    signInAs(newUser(Role.EXPLORER))
    assertFalse(assertSucceeds(newQuest().get(Source.SERVER)).exists())
  }

  @Test
  fun onlyTheOwningVenueEditsAQuestAndCannotReassignIt() {
    val venue = newUser(Role.VENUE)
    val other = newUser(Role.VENUE)
    signInAs(venue)
    val quest = newQuest()
    assertSucceeds(quest.set(questData(venue)))

    assertSucceeds(quest.update("title", "New title"))
    assertDenied(quest.update("title", "x".repeat(61)), "an update that breaks the schema")
    assertDenied(quest.update("venueId", other.uid))

    // Another venue's update is checked by
    // onlyTheOwningVenueUpdatesAWholeQuestAndKeepsItsCreationTime
    signInAs(other)
    assertDenied(quest.delete())
  }

  @Test
  fun onlyTheOwningVenueUpdatesAWholeQuestAndKeepsItsCreationTime() {
    val venue = newUser(Role.VENUE)
    val other = newUser(Role.VENUE)
    signInAs(venue)
    val quest = newQuest()
    assertSucceeds(quest.set(questData(venue)))
    // What QuestRepositoryFirestore.updateQuest sends: every editable field and updatedAt
    val edit =
        mapOf(
            "radiusMeters" to 80,
            "title" to "Find the hidden fox",
            "description" to "A fox hides somewhere in the café.",
            "requirements" to "Describe it.",
            "proofType" to "TEXT",
            "minPartySize" to 2,
            "exactPartySize" to true,
            "status" to "ARCHIVED",
            "reward" to FieldValue.delete(),
            "updatedAt" to Timestamp.now(),
        )

    assertSucceeds(quest.update(edit))
    assertDenied(quest.update(edit + ("createdAt" to Timestamp.now())), "a changed createdAt")

    signInAs(other)
    assertDenied(quest.update(edit), "another venue")
  }

  @Test
  fun onlyADraftQuestStaysADraft() {
    val venue = newUser(Role.VENUE)
    for (status in listOf("ACTIVE", "ARCHIVED")) {
      val quest = db.collection("quests").document(questOf(venue, status = status))
      assertDenied(quest.update("status", "DRAFT"), "an $status quest back to DRAFT")
    }

    val draft = db.collection("quests").document(questOf(venue, status = "DRAFT"))
    assertSucceeds(draft.update("title", "Still a draft"))
    assertSucceeds(draft.update("status", "ACTIVE"))
  }

  @Test
  fun questMustFollowTheSchema() {
    val venue = newUser(Role.VENUE)
    val valid = questData(venue)

    assertOnlyValidWriteSucceeds(
        newQuest(),
        valid,
        mapOf(
            "a title over 60 characters" to valid + ("title" to "x".repeat(61)),
            "a description over 500 characters" to valid + ("description" to "x".repeat(501)),
            "requirements over 300 characters" to valid + ("requirements" to "x".repeat(301)),
            "a radius over 200 m" to valid + ("radiusMeters" to 201),
            "a radius that is not an integer" to valid + ("radiusMeters" to "50"),
            "a party of 0" to valid + ("minPartySize" to 0),
            "a party above the maximum" to valid + ("minPartySize" to MAX_PARTY_SIZE + 1),
            "an exactPartySize that is not a boolean" to valid + ("exactPartySize" to "yes"),
            "an unknown proof type" to valid + ("proofType" to "VIDEO"),
            "an unknown status" to valid + ("status" to "LIVE"),
            "a copied venueName" to valid + ("venueName" to "Café"),
            "a location that is not a GeoPoint" to valid + ("location" to "Lausanne"),
            "a {lat, lng} map as location" to
                valid + ("location" to mapOf("lat" to 46.52, "lng" to 6.57)),
            "an unknown field" to valid + ("rating" to 5),
        ),
    )
    assertSucceeds(newQuest().set(valid + ("exactPartySize" to true)))
    assertSucceeds(newQuest().set(valid + ("minPartySize" to MAX_PARTY_SIZE)))
  }

  // #430: a quest may have a location of its own, away from its venue
  @Test
  fun questMayHaveALocationOfItsOwn() {
    val venue = newUser(Role.VENUE)
    signInAs(venue)
    val quest = newQuest()

    assertSucceeds(quest.set(questData(venue) + ("location" to GeoPoint(46.52, 6.57))))
    assertSucceeds(quest.update("location", GeoPoint(46.51, 6.63)))
    assertDenied(quest.update("location", "Lausanne"), "a location that is not a GeoPoint")
    assertSucceeds(quest.update("location", FieldValue.delete()))
  }

  @Test
  fun rewardMustMatchItsType() {
    val venue = newUser(Role.VENUE)
    val expiresAt = Timestamp.now()
    val validRewards =
        listOf(
            mapOf(
                "type" to "DISCOUNT",
                "amount" to 12.5,
                "unit" to "PERCENT",
                "specifics" to "On drinks",
                "expiresAt" to expiresAt,
            ),
            mapOf("type" to "DISCOUNT", "amount" to 150, "unit" to "CHF"),
            mapOf("type" to "FREE_ITEM", "name" to "Coffee", "specifics" to "Any size"),
            mapOf("type" to "OTHER", "description" to "A sticker", "expiresAt" to expiresAt),
        )
    val invalidRewards =
        mapOf(
            "a discount over 100 %" to
                mapOf("type" to "DISCOUNT", "amount" to 101, "unit" to "PERCENT"),
            "a discount over 1000 CHF" to
                mapOf("type" to "DISCOUNT", "amount" to 1001, "unit" to "CHF"),
            "a discount under 0.01" to mapOf("type" to "DISCOUNT", "amount" to 0, "unit" to "CHF"),
            "an amount that is not a number" to
                mapOf("type" to "DISCOUNT", "amount" to "ten", "unit" to "CHF"),
            "an unknown unit" to mapOf("type" to "DISCOUNT", "amount" to 5, "unit" to "EUR"),
            "a discount without an amount" to mapOf("type" to "DISCOUNT", "unit" to "CHF"),
            "an item name over 60 characters" to
                mapOf("type" to "FREE_ITEM", "name" to "x".repeat(61)),
            "specifics over 200 characters" to
                mapOf("type" to "FREE_ITEM", "name" to "Coffee", "specifics" to "x".repeat(201)),
            "a field of another type" to
                mapOf("type" to "OTHER", "description" to "A sticker", "amount" to 5),
            "an unknown type" to mapOf("type" to "MYSTERY", "description" to "Surprise"),
            "no type" to mapOf("description" to "Surprise"),
            "an expiry that is not a timestamp" to
                mapOf("type" to "OTHER", "description" to "A sticker", "expiresAt" to "tomorrow"),
        )

    for ((why, reward) in invalidRewards) {
      assertDenied(newQuest().set(questData(venue) + ("reward" to reward)), why)
    }
    for (reward in validRewards) {
      assertSucceeds(newQuest().set(questData(venue) + ("reward" to reward)))
    }
  }

  // ---- reservations ----

  @Test
  fun explorerCreatesOnlyPendingReservationsWithTheirOwnMembership() {
    val venue = newUser(Role.VENUE)
    val quest = questOf(venue)
    val explorer = newUser(Role.EXPLORER)
    val friend = newUser(Role.EXPLORER)
    signInAs(explorer)

    assertDenied(
        withPartyCode(newReservation(), reservation(quest, venue)).commit(),
        "a reservation without a member",
    )
    val reservation = newReservation()
    assertDenied(
        withPartyCode(reservation, reservation(quest, venue))
            .set(membership(reservation.id, friend), member(reservation.id, friend))
            .commit(),
        "another explorer's membership",
    )
    assertDenied(
        createWithMembership(newReservation(), reservation(quest, venue, "APPROVED"), explorer),
        "an approved reservation",
    )
    assertSucceeds(createWithMembership(newReservation(), reservation(quest, venue), explorer))
  }

  @Test
  fun onlyExplorerAccountsCreateReservations() {
    val venue = newUser(Role.VENUE)
    val quest = questOf(venue)
    assertDenied(
        createWithMembership(newReservation(), reservation(quest, venue), venue),
        "a venue",
    )

    val withoutProfile = newUser()
    assertDenied(
        createWithMembership(newReservation(), reservation(quest, venue), withoutProfile),
        "an account without a profile",
    )

    val explorer = newUser(Role.EXPLORER)
    assertSucceeds(createWithMembership(newReservation(), reservation(quest, venue), explorer))
  }

  @Test
  fun reservationMustBeForAnActiveQuestOfItsVenue() {
    val venue = newUser(Role.VENUE)
    val otherVenue = newUser(Role.VENUE)
    val active = questOf(venue)
    val draft = questOf(venue, status = "DRAFT")
    val explorer = newUser(Role.EXPLORER)

    assertDenied(
        createWithMembership(newReservation(), reservation(draft, venue), explorer),
        "a draft",
    )
    assertDenied(
        createWithMembership(newReservation(), reservation("missing", venue), explorer),
        "a missing quest",
    )
    assertDenied(
        createWithMembership(newReservation(), reservation(active, otherVenue), explorer),
        "another venue than the quest's",
    )
    assertSucceeds(createWithMembership(newReservation(), reservation(active, venue), explorer))
  }

  @Test
  fun reservationMustFollowTheSchema() {
    val venue = newUser(Role.VENUE)
    val quest = questOf(venue)
    val explorer = newUser(Role.EXPLORER)
    val valid = reservation(quest, venue)

    assertOnlyValidReservationSucceeds(
        explorer,
        valid,
        mapOf(
            "no slotStart" to valid - "slotStart",
            "a slotStart that is not a timestamp" to valid + ("slotStart" to 1_800_000_000_000L),
            "a party listed on the reservation" to valid + ("explorerUids" to listOf(explorer.uid)),
            "an unknown field" to valid + ("leaderUid" to explorer.uid),
            "no explorerName" to valid - "explorerName",
            "an explorerName that is not a string" to valid + ("explorerName" to 42),
            "no joinedCount" to valid - "joinedCount",
            "a joinedCount above the creator alone" to valid + ("joinedCount" to 2),
        ),
    )
  }

  @Test
  fun reservationCarriesItsCreatorsOwnDisplayName() {
    val venue = newUser(Role.VENUE)
    val quest = questOf(venue)
    val explorer = newUser(Role.EXPLORER)
    val valid = reservation(quest, venue)

    assertOnlyValidReservationSucceeds(
        explorer,
        valid,
        mapOf(
            "another name than the profile's" to valid + ("explorerName" to "Someone else"),
            "an empty name for a named profile" to valid + ("explorerName" to ""),
        ),
    )
  }

  @Test
  fun reservationSlotCannotStartInThePast() {
    val venue = newUser(Role.VENUE)
    val quest = questOf(venue)
    val explorer = newUser(Role.EXPLORER)
    val valid = reservation(quest, venue)

    assertOnlyValidReservationSucceeds(
        explorer,
        valid,
        mapOf("a slot that started 10 minutes ago" to valid + ("slotStart" to minutesAgo(10))),
    )
    assertSucceeds(
        createWithMembership(newReservation(), valid + ("slotStart" to minutesAgo(1)), explorer)
    )
  }

  /**
   * An explorer given a party code reads the party's reservation, which they haven't joined, to see
   * its quest, status and joinedCount before joining. A venue reads its own reservations and lists
   * them; nobody else lists them, so an id or a code is needed to read one.
   */
  @Test
  fun reservationIsReadableByExplorersAndItsVenueAndListedByItsVenueOnly() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = pendingReservationOf(explorer, venue)
    val friend = newUser(Role.EXPLORER)
    assertSucceeds(join(reservation.id, friend))
    val outsider = newUser(Role.EXPLORER)
    val otherVenue = newUser(Role.VENUE)
    val ofTheVenue = db.collection("reservations").whereEqualTo("venueId", venue.uid)

    signInAs(venue)
    assertSucceeds(reservation.get(Source.SERVER))
    assertEquals(1, assertSucceeds(ofTheVenue.get(Source.SERVER)).size())
    signInAs(explorer)
    assertSucceeds(reservation.get(Source.SERVER))
    signInAs(friend)
    assertSucceeds(reservation.get(Source.SERVER))
    signInAs(outsider)
    assertSucceeds(reservation.get(Source.SERVER))
    assertDenied(ofTheVenue.get(Source.SERVER), "another explorer listing a venue's reservations")
    assertDenied(db.collection("reservations").get(Source.SERVER), "listing every reservation")

    signInAs(friend)
    assertSucceeds(withdraw(reservation.id, friend))
    assertSucceeds(reservation.get(Source.SERVER))
    assertDenied(ofTheVenue.get(Source.SERVER), "a withdrawn member listing")
    signInAs(otherVenue)
    assertDenied(reservation.get(Source.SERVER), "another venue")
    assertEquals(false, assertSucceeds(newReservation().get(Source.SERVER)).exists())
    assertDenied(ofTheVenue.get(Source.SERVER), "another venue listing")
    signOut()
    assertDenied(reservation.get(Source.SERVER), "a signed-out user")
  }

  /**
   * The app listens to a reservation and its party as soon as it creates them, maybe before the
   * server has them, so a missing reservation and its party, which is empty, must be readable.
   */
  @Test
  fun aMissingReservationAndItsPartyAreReadable() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = pendingReservationOf(explorer, venue)
    val outsider = newUser(Role.EXPLORER)
    val missing = newReservation()

    assertEquals(false, assertSucceeds(missing.get(Source.SERVER)).exists())
    assertEquals(0, assertSucceeds(partyOf(missing.id).get(Source.SERVER)).size())
    assertDenied(partyOf(reservation.id).get(Source.SERVER), "another reservation's party")
  }

  // A member may only cancel, so cancelling a rejected one is refused by the transitions alone
  @Test
  fun reservationsMoveAlongAllowedTransitionsOnly() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val approved = pendingReservationOf(explorer, venue)
    val rejected = pendingReservationOf(explorer, venue)

    signInAs(venue)
    assertDenied(approved.update(approvedNow() + ("slotStart" to "changed")))
    assertSucceeds(approved.update(approvedNow()))
    assertSucceeds(rejected.update("status", "REJECTED"))
    signInAs(explorer)
    assertDenied(rejected.update("status", "CANCELLED"), "a member cancelling a rejected one")
  }

  /** The reservation's chat closes 24 hours after approvedAt, so nobody picks or moves it. */
  @Test
  fun approvingSetsApprovedAtToTheServersTimeAndNothingElseDoes() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val approved = pendingReservationOf(explorer, venue)
    val rejected = pendingReservationOf(explorer, venue)
    val approvedWithoutTime = pendingReservationOf(explorer, venue)
    val serverTime = mapOf("approvedAt" to FieldValue.serverTimestamp())

    signInAs(venue)
    // As app versions up to v0.1.5 do
    assertSucceeds(approvedWithoutTime.update("status", "APPROVED"))
    assertDenied(approvedWithoutTime.update(serverTime), "adding approvedAt after the approval")
    assertDenied(approvedWithoutTime.update(approvedNow()), "approving again to add approvedAt")
    assertDenied(
        approved.update(approvedNow() + ("approvedAt" to timeIn(1.hours))),
        "approving with another time",
    )
    assertDenied(approved.update(serverTime), "approvedAt without approving")
    assertDenied(
        rejected.update(serverTime + ("status" to "REJECTED")),
        "approvedAt on a rejection",
    )
    assertSucceeds(approved.update(approvedNow()))
    assertDenied(approved.update(approvedNow()), "approving again to move approvedAt")
    signInAs(explorer)
    assertDenied(
        approved.update(serverTime + ("status" to "CANCELLED")),
        "moving approvedAt while cancelling",
    )
    assertSucceeds(approved.update("status", "CANCELLED"))
  }

  // #475: cancelling after the proof would hide it from the explorer's Quests tab, the bug of #426
  @Test
  fun venueCancelsAPendingReservationButNeverAnApprovedOne() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val pending = pendingReservationOf(explorer, venue)
    val approved = approvedReservationOf(explorer, venue)

    signInAs(venue)
    assertDenied(approved.update("status", "CANCELLED"), "the venue cancelling an approved one")
    assertSucceeds(pending.update("status", "CANCELLED"))
    assertDenied(pending.update(approvedNow()), "a cancelled one reopened")
  }

  @Test
  fun venueApprovesOnlyAPartyOfAtLeastTheQuestsSize() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = pendingReservationOf(explorer, venue, minPartySize = 2)
    val friend = newUser(Role.EXPLORER)

    signInAs(venue)
    assertDenied(reservation.update(approvedNow()), "a party below the quest's size")
    joinAll(reservation, friend)
    signInAs(venue)
    assertSucceeds(reservation.update(approvedNow()))
  }

  @Test
  fun venueApprovesAnExactSizeQuestOnlyAtThatSize() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = pendingReservationOf(explorer, venue, minPartySize = 2, exactPartySize = true)
    val friend = newUser(Role.EXPLORER)

    signInAs(venue)
    assertDenied(reservation.update(approvedNow()), "a party below the exact size")
    joinAll(reservation, friend)
    signInAs(venue)
    assertSucceeds(reservation.update(approvedNow()))
  }

  /** The venue can always say no, and the creator can always cancel, whatever the party's size. */
  @Test
  fun aPartyBelowTheQuestsSizeIsStillRejectedOrCancelled() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val rejected = pendingReservationOf(explorer, venue, minPartySize = 3)
    val cancelled = pendingReservationOf(explorer, venue, minPartySize = 3)

    assertSucceeds(cancelled.update("status", "CANCELLED"))
    signInAs(venue)
    assertSucceeds(rejected.update("status", "REJECTED"))
  }

  /** An exact-size party is full at that size, below the general cap. */
  @Test
  fun anExactSizePartyIsFullAtThatSize() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = pendingReservationOf(explorer, venue, minPartySize = 2, exactPartySize = true)
    val friend = newUser(Role.EXPLORER)
    val late = newUser(Role.EXPLORER)
    joinAll(reservation, friend)

    signInAs(late)
    assertDenied(join(reservation.id, late), "a third explorer in a party of exactly 2")
    signInAs(friend)
    assertSucceeds(withdraw(reservation.id, friend))
    signInAs(late)
    assertSucceeds(join(reservation.id, late))
  }

  /** An exact size above the cap fills a party only to the cap, so it is never approved. */
  @Test
  fun anExactSizeAboveTheCapIsNeverApproved() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation =
        pendingReservationOf(
            explorer,
            venue,
            minPartySize = MAX_PARTY_SIZE + 1,
            exactPartySize = true,
        )
    joinAll(reservation, *Array(MAX_PARTY_SIZE - 1) { newUser(Role.EXPLORER) })
    val late = newUser(Role.EXPLORER)

    signInAs(late)
    assertDenied(join(reservation.id, late), "an explorer joining a party at the cap")
    signInAs(venue)
    assertDenied(reservation.update(approvedNow()), "a party below the exact size")
  }

  /** An at-least size above the cap is never reached either, since the party stops at the cap. */
  @Test
  fun anAtLeastSizeAboveTheCapIsNeverApproved() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = pendingReservationOf(explorer, venue, minPartySize = MAX_PARTY_SIZE + 1)
    joinAll(reservation, *Array(MAX_PARTY_SIZE - 1) { newUser(Role.EXPLORER) })
    val late = newUser(Role.EXPLORER)

    signInAs(late)
    assertDenied(join(reservation.id, late), "an explorer joining a party at the cap")
    signInAs(venue)
    assertDenied(reservation.update(approvedNow()), "a party below the quest's size")
  }

  /** Quests written before exactPartySize are read as at least, as the rules promise. */
  @Test
  fun aQuestWithoutExactPartySizeIsReadAsAtLeast() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = pendingReservationOf(explorer, venue, minPartySize = 2, exactPartySize = null)

    signInAs(venue)
    assertDenied(reservation.update(approvedNow()), "a party below the quest's size")
    joinAll(reservation, newUser(Role.EXPLORER), newUser(Role.EXPLORER))
    signInAs(venue)
    assertSucceeds(reservation.update(approvedNow()))
  }

  @Test
  fun creatorCancelsButNeverAnswers() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val pending = pendingReservationOf(explorer, venue)
    val approved = pendingReservationOf(explorer, venue)
    signInAs(venue)
    assertSucceeds(approved.update(approvedNow()))
    val outsider = newUser(Role.EXPLORER)
    val friend = newUser(Role.EXPLORER)
    assertSucceeds(join(pending.id, friend))
    assertSucceeds(withdraw(pending.id, friend))

    assertDenied(pending.update("status", "CANCELLED"), "a withdrawn member cancelling")
    signInAs(outsider)
    assertDenied(pending.update("status", "CANCELLED"), "an outsider cancelling")
    signInAs(explorer)
    assertDenied(pending.update(approvedNow()), "the explorer approving")
    assertDenied(pending.update("status", "REJECTED"), "the explorer rejecting")
    assertDenied(
        pending.update(mapOf("status" to "CANCELLED", "slotStart" to Timestamp.now())),
        "the explorer moving the slot while cancelling",
    )
    assertSucceeds(pending.update("status", "CANCELLED"))
    assertSucceeds(approved.update("status", "CANCELLED"))
  }

  /** #536: a member who isn't the creator leaves the party instead of cancelling it for all. */
  @Test
  fun onlyTheCreatorCancelsAPendingOrApprovedReservation() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val pending = pendingReservationOf(explorer, venue)
    val approved = pendingReservationOf(explorer, venue)
    val friend = newUser(Role.EXPLORER)
    joinAll(pending, friend)
    joinAll(approved, friend)
    signInAs(venue)
    assertSucceeds(approved.update(approvedNow()))

    signInAs(friend)
    assertDenied(pending.update("status", "CANCELLED"), "a joined member cancelling a pending one")
    assertDenied(
        approved.update("status", "CANCELLED"),
        "a joined member cancelling an approved one",
    )
    assertSucceeds(withdraw(pending.id, friend))
    signInAs(explorer)
    assertSucceeds(pending.update("status", "CANCELLED"))
    assertSucceeds(approved.update("status", "CANCELLED"))
  }

  // The bug of #426: cancelling hid the sent proof, since the Quests tab only lists active quests
  @Test
  fun memberCannotCancelOnceTheirProofIsSentWhateverItsStatus() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = approvedReservationOf(explorer, venue)
    val completion = completionOf(reservation)
    assertSucceeds(completion.set(completion(reservation.id, explorer, venue)))

    assertDenied(reservation.update("status", "CANCELLED"), "a pending proof")
    signInAs(venue)
    assertSucceeds(completion.update(rejection()))
    signInAs(explorer)
    assertDenied(reservation.update("status", "CANCELLED"), "a rejected proof")
    signInAs(venue)
    assertSucceeds(
        completion.update(mapOf("status" to "APPROVED", "rejectReason" to FieldValue.delete()))
    )
    signInAs(explorer)
    assertDenied(reservation.update("status", "CANCELLED"), "an approved proof")
  }

  // ---- party_user ----

  @Test
  fun explorerJoinsAPendingReservationOnlyAsThemselvesUnderTheirMembershipId() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val pending = pendingReservationOf(explorer, venue)
    val approved = pendingReservationOf(explorer, venue)
    signInAs(venue)
    assertSucceeds(approved.update(approvedNow()))
    val friend = newUser(Role.EXPLORER)

    assertDenied(
        join(pending.id, friend, document = partyUser("${pending.id}-${friend.uid}")),
        "a wrong membership id",
    )
    assertDenied(join(pending.id, explorer), "another uid")
    assertDenied(join(approved.id, friend), "not pending")
    assertDenied(membership("missing", friend).set(member("missing", friend)), "no reservation")
    assertSucceeds(join(pending.id, friend))

    val otherVenue = newUser(Role.VENUE)
    assertDenied(join(pending.id, otherVenue), "a venue account")
  }

  @Test
  fun partyMemberMustFollowTheSchema() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = pendingReservationOf(explorer, venue)
    val friend = newUser(Role.EXPLORER)
    val valid = member(reservation.id, friend)
    val invalid =
        mapOf(
            "a withdrawn membership" to valid + ("status" to "WITHDRAWN"),
            "an unknown status" to valid + ("status" to "INVITED"),
            "no joinedAt" to valid - "joinedAt",
            "an updatedAt that is not a timestamp" to valid + ("updatedAt" to "now"),
            "an unknown field" to valid + ("role" to "LEADER"),
        )

    // Each join also counts the member, as the app does, so only the membership is wrong
    for ((why, data) in invalid) assertDenied(join(reservation.id, friend, data), why)
    assertSucceeds(join(reservation.id, friend, valid))
  }

  @Test
  fun onlyTheMemberWithdrawsAndNeverJoinsAgain() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = pendingReservationOf(explorer, venue)
    val friend = newUser(Role.EXPLORER)
    joinAll(reservation, friend)
    val membership = membership(reservation.id, friend)

    signInAs(venue)
    assertDenied(withdraw(reservation.id, friend), "the venue withdrawing the friend")
    signInAs(explorer)
    assertDenied(withdraw(reservation.id, friend), "another member withdrawing the friend")
    signInAs(friend)
    assertDenied(
        withdraw(reservation.id, friend, withdrawal() + ("joinedAt" to Timestamp.now())),
        "a withdrawal that moves joinedAt",
    )
    assertDenied(
        withdraw(reservation.id, friend, mapOf("status" to "WITHDRAWN")),
        "a withdrawal without updatedAt",
    )
    assertSucceeds(withdraw(reservation.id, friend))
    assertDenied(membership.update("status", "JOINED"), "WITHDRAWN -> JOINED")
    assertDenied(join(reservation.id, friend), "joining again")
    assertDenied(membership.delete(), "a delete")
  }

  @Test
  fun membershipIsReadableByTheMemberTheirPartyAndTheVenueOnly() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = pendingReservationOf(explorer, venue)
    val friend = newUser(Role.EXPLORER)
    val friendsMembership = membership(reservation.id, friend)
    assertSucceeds(join(reservation.id, friend))
    val outsider = newUser(Role.EXPLORER)

    signInAs(explorer)
    assertSucceeds(friendsMembership.get(Source.SERVER))
    signInAs(venue)
    assertSucceeds(friendsMembership.get(Source.SERVER))
    signInAs(outsider)
    assertDenied(friendsMembership.get(Source.SERVER), "an outsider")

    signInAs(friend)
    assertSucceeds(withdraw(reservation.id, friend))
    assertSucceeds(friendsMembership.get(Source.SERVER))
    assertSucceeds(membership(reservation.id, explorer).get(Source.SERVER))
  }

  /** A member who withdrew still sees who else was in the party. */
  @Test
  fun aWithdrawnMemberListsTheirParty() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = pendingReservationOf(explorer, venue)
    val friend = newUser(Role.EXPLORER)
    assertSucceeds(join(reservation.id, friend))

    assertSucceeds(withdraw(reservation.id, friend))
    assertEquals(2, assertSucceeds(partyOf(reservation.id).get(Source.SERVER)).size())
  }

  /** Rules can't count a party's memberships, so the reservation's joinedCount caps it. */
  @Test
  fun aFullPartyRefusesAJoinUntilAMemberWithdraws() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = pendingReservationOf(explorer, venue)
    val friends = List(MAX_PARTY_SIZE - 1) { newUser(Role.EXPLORER) }
    for (friend in friends) {
      signInAs(friend)
      assertSucceeds(join(reservation.id, friend))
    }
    val late = newUser(Role.EXPLORER)

    assertDenied(join(reservation.id, late), "an explorer joining a full party")
    signInAs(friends.first())
    assertSucceeds(withdraw(reservation.id, friends.first()))
    signInAs(late)
    assertSucceeds(join(reservation.id, late))
    signInAs(venue)
    assertEquals(
        MAX_PARTY_SIZE.toLong(),
        assertSucceeds(reservation.get(Source.SERVER)).getLong("joinedCount"),
    )
  }

  /** The creator cancels the reservation instead of leaving its party. */
  @Test
  fun theCreatorNeverWithdrawsButCancels() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = pendingReservationOf(explorer, venue)
    val friend = newUser(Role.EXPLORER)
    joinAll(reservation, friend)

    signInAs(explorer)
    assertDenied(withdraw(reservation.id, explorer), "the creator withdrawing")
    assertSucceeds(reservation.update("status", "CANCELLED"))
  }

  /**
   * The creator is told apart by being joined at the reservation's creation, which nobody else is.
   */
  @Test
  fun onlyTheCreatorIsJoinedAtTheReservationsCreation() {
    val venue = newUser(Role.VENUE)
    val quest = questOf(venue)
    val explorer = newUser(Role.EXPLORER)
    val data = reservation(quest, venue)
    val reservation = newReservation()
    signInAs(explorer)

    assertDenied(
        withPartyCode(reservation, data)
            .set(
                membership(reservation.id, explorer),
                member(reservation.id, explorer, minutesAgo(1)),
            )
            .commit(),
        "a creator joined at another time than the reservation's creation",
    )
    assertSucceeds(createWithMembership(reservation, data, explorer))
    // As stored, which the rules compare with
    val createdAt = createdAtOf(reservation)
    val friend = newUser(Role.EXPLORER)
    assertDenied(
        join(reservation.id, friend, member(reservation.id, friend, createdAt)),
        "a friend joined at the reservation's creation",
    )
    assertSucceeds(join(reservation.id, friend))
  }

  /** Leaving an approved party is allowed even when it drops below the quest's size. */
  @Test
  fun memberWithdrawsOnlyWhileTheReservationIsPendingOrApproved() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val approved = pendingReservationOf(explorer, venue, minPartySize = 2)
    val rejected = pendingReservationOf(explorer, venue)
    val cancelled = pendingReservationOf(explorer, venue)
    val friend = newUser(Role.EXPLORER)
    for (reservation in listOf(approved, rejected, cancelled)) joinAll(reservation, friend)
    signInAs(venue)
    assertSucceeds(approved.update(approvedNow()))
    assertSucceeds(rejected.update("status", "REJECTED"))
    signInAs(explorer)
    assertSucceeds(cancelled.update("status", "CANCELLED"))

    signInAs(friend)
    assertDenied(withdraw(rejected.id, friend), "a rejected reservation")
    assertDenied(withdraw(cancelled.id, friend), "a cancelled reservation")
    assertSucceeds(withdraw(approved.id, friend))
  }

  @Test
  fun memberCannotWithdrawOnceTheirProofIsSent() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = pendingReservationOf(explorer, venue, proofType = "TEXT")
    val friend = newUser(Role.EXPLORER)
    joinAll(reservation, friend)
    signInAs(venue)
    assertSucceeds(reservation.update(approvedNow()))
    signInAs(friend)
    assertSucceeds(completionOf(reservation).set(completion(reservation.id, friend, venue)))

    assertDenied(withdraw(reservation.id, friend), "a member who sent their proof withdrawing")
  }

  @Test
  fun noMemberCancelsOrWithdrawsOnceAnotherSentThePartysProof() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = pendingReservationOf(explorer, venue, proofType = "TEXT")
    val friend = newUser(Role.EXPLORER)
    val sender = newUser(Role.EXPLORER)
    joinAll(reservation, friend, sender)
    signInAs(venue)
    assertSucceeds(reservation.update(approvedNow()))
    signInAs(sender)
    assertSucceeds(completionOf(reservation).set(completion(reservation.id, sender, venue)))

    signInAs(friend)
    assertDenied(withdraw(reservation.id, friend), "a member withdrawing")
    assertDenied(reservation.update("status", "CANCELLED"), "a member cancelling")
    signInAs(explorer)
    assertDenied(reservation.update("status", "CANCELLED"), "the creator cancelling")
  }

  @Test
  fun joinedCountMovesByOneOnlyWithTheUsersOwnMembership() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = pendingReservationOf(explorer, venue)
    val friend = newUser(Role.EXPLORER)

    assertDenied(
        membership(reservation.id, friend).set(member(reservation.id, friend)),
        "a join that doesn't count",
    )
    assertDenied(countChange(reservation, 1), "a count without a join")
    assertDenied(
        db.batch()
            .set(membership(reservation.id, friend), member(reservation.id, friend))
            .update(reservation, "joinedCount", FieldValue.increment(2))
            .commit(),
        "a join that counts twice",
    )
    assertSucceeds(join(reservation.id, friend))
    signInAs(venue)
    assertDenied(countChange(reservation, -1), "the venue changing the count")
    signInAs(friend)
    assertDenied(countChange(reservation, -1), "a member lowering the count without withdrawing")
    assertDenied(
        membership(reservation.id, friend).update(withdrawal()),
        "a withdrawal that doesn't count",
    )
    assertDenied(
        db.batch()
            .update(reservation, mapOf("status" to "CANCELLED", "joinedCount" to 1))
            .update(membership(reservation.id, friend), withdrawal())
            .commit(),
        "a withdrawal that also cancels",
    )
    assertSucceeds(withdraw(reservation.id, friend))
  }

  // ---- party codes ----

  @Test
  fun reservationIsCreatedWithItsPartyCodeAndAnyExplorerFindsIt() {
    val venue = newUser(Role.VENUE)
    val quest = questOf(venue)
    val explorer = newUser(Role.EXPLORER)
    val code = newPartyCode()
    val reservation = newReservation()
    assertSucceeds(
        createWithMembership(
            reservation,
            reservation(quest, venue) + ("partyCode" to code),
            explorer,
        )
    )
    val stranger = newUser(Role.EXPLORER)

    signInAs(stranger)
    lookUp(code)
    assertEquals(
        reservation.id,
        assertSucceeds(partyCodeDocument(code).get(Source.SERVER)).getString("reservationId"),
    )
    assertDenied(db.collection("party_codes").get(Source.SERVER), "listing the codes")
    signOut()
    assertDenied(partyCodeDocument(code).get(Source.SERVER), "a signed-out user")
  }

  /** Writing a taken code is an update, so a code leads to one reservation only. */
  @Test
  fun aTakenPartyCodeIsRefused() {
    val venue = newUser(Role.VENUE)
    val quest = questOf(venue)
    val explorer = newUser(Role.EXPLORER)
    val code = newPartyCode()
    val first = newReservation()
    assertSucceeds(
        createWithMembership(first, reservation(quest, venue) + ("partyCode" to code), explorer)
    )
    val other = newUser(Role.EXPLORER)

    assertDenied(
        createWithMembership(
            newReservation(),
            reservation(quest, venue) + ("partyCode" to code),
            other,
        ),
        "a second reservation with the same code",
    )
    lookUp(code)
    assertEquals(
        first.id,
        assertSucceeds(partyCodeDocument(code).get(Source.SERVER)).getString("reservationId"),
    )
  }

  @Test
  fun partyCodeMustLeadBackToItsReservation() {
    val venue = newUser(Role.VENUE)
    val quest = questOf(venue)
    val explorer = newUser(Role.EXPLORER)
    val data = reservation(quest, venue)
    val reservation = newReservation()
    signInAs(explorer)
    val creator = member(reservation.id, explorer, data["createdAt"] as Timestamp)

    /** Creates [reservation] with [reservationCode], and [codeDocument] leading to [target]. */
    fun create(reservationCode: String?, codeDocument: String?, target: String = reservation.id) =
        db.batch()
            .set(
                reservation,
                if (reservationCode == null) data else data + ("partyCode" to reservationCode),
            )
            .set(membership(reservation.id, explorer), creator)
            .apply {
              if (codeDocument != null) {
                set(partyCodeDocument(codeDocument), mapOf("reservationId" to target))
              }
            }
            .commit()

    val code = newPartyCode()
    assertDenied(create(null, null), "no party code")
    assertDenied(create(code, null), "a code without its document")
    assertDenied(create(code, code, target = "another"), "a code leading elsewhere")
    assertDenied(create(code, newPartyCode()), "another code's document")
    assertDenied(create("7KQ M42", "7KQ M42"), "a code with a space")
    assertDenied(create("7kqm42", "7kqm42"), "a lower-case code")
    assertDenied(create("OIL234", "OIL234"), "a code with lookalike characters")
    assertDenied(create(null, code), "a code document for a reservation without that code")
    assertSucceeds(create(code, code))
  }

  @Test
  fun partyCodeIsWrittenOnlyWithItsNewReservationAndNeverChanges() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = pendingReservationOf(explorer, venue)
    val code = newPartyCode()

    assertDenied(
        partyCodeDocument(code).set(mapOf("reservationId" to reservation.id)),
        "a code for an existing reservation",
    )
    assertDenied(
        partyCodeDocument(code).set(mapOf("reservationId" to "missing")),
        "a code for no reservation",
    )

    val quest = questOf(venue)
    val withCode = newReservation()
    assertSucceeds(
        createWithMembership(withCode, reservation(quest, venue) + ("partyCode" to code), explorer)
    )
    assertDenied(withCode.update("partyCode", newPartyCode()), "a member changing the code")
    assertDenied(
        partyCodeDocument(code).update("reservationId", reservation.id),
        "a code moved to another reservation",
    )
    assertDenied(partyCodeDocument(code).delete(), "a delete")
    signInAs(venue)
    assertDenied(withCode.update("partyCode", newPartyCode()), "the venue changing the code")
  }

  /** #542: a code is read only once its lookup is counted, so trying codes is limited. */
  @Test
  fun aPartyCodeIsReadOnlyByWhoeverCountedItsLookup() {
    val venue = newUser(Role.VENUE)
    val quest = questOf(venue)
    val code = newPartyCode()
    val reservation = newReservation()
    assertSucceeds(
        createWithMembership(
            reservation,
            reservation(quest, venue) + ("partyCode" to code),
            newUser(Role.EXPLORER),
        )
    )
    val stranger = newUser(Role.EXPLORER)

    assertDenied(partyCodeDocument(code).get(Source.SERVER), "no lookup")
    assertDenied(partyCodeDocument(newPartyCode()).get(Source.SERVER), "an unknown code")
    lookUp(newPartyCode())
    assertDenied(partyCodeDocument(code).get(Source.SERVER), "another code looked up")
    lookUp(code)
    assertSucceeds(partyCodeDocument(code).get(Source.SERVER))
    newUser(Role.EXPLORER)
    assertDenied(partyCodeDocument(code).get(Source.SERVER), "someone else's lookup")
    assertDenied(partyCodeLookup(stranger.uid).get(Source.SERVER), "reading someone's lookups")
    assertDenied(partyCodeLookup(stranger.uid).set(firstLookup(code)), "writing someone's lookups")
  }

  /** #542: each lookup counts one, up to the limit, in an hour started at the server's time. */
  @Test
  fun partyCodeLookupsCountOneByOneUpToTheLimit() {
    val explorer = newUser(Role.EXPLORER)
    val lookup = partyCodeLookup(explorer.uid)
    val first = firstLookup(newPartyCode())

    assertOnlyValidWriteSucceeds(
        lookup,
        first,
        mapOf(
            "a first lookup counting 2" to first + ("count" to 2),
            "an hour started earlier" to first + ("windowStart" to minutesAgo(MINUTES_PER_HOUR)),
            "not a party code" to first + ("code" to "7kqm42"),
            "an unknown field" to first + ("reservationId" to "any"),
        ),
    )
    for (count in 2..MAX_PARTY_CODE_LOOKUPS) {
      assertDenied(lookup.update("code", newPartyCode()), "a lookup not counted")
      assertSucceeds(lookup.update(mapOf("code" to newPartyCode(), "count" to count)))
    }
    assertDenied(
        lookup.update(mapOf("code" to newPartyCode(), "count" to MAX_PARTY_CODE_LOOKUPS + 1)),
        "a lookup over the limit",
    )
    assertDenied(lookup.set(firstLookup(newPartyCode())), "a new hour before this one is over")
    assertDenied(lookup.update("count", 1), "counting down")
    assertDenied(lookup.delete(), "a delete")
  }

  // ---- completions ----

  @Test
  fun explorerSubmitsOnlyAsThemselvesUnderTheReservationsId() {
    val explorer = newUser(Role.EXPLORER)
    val friend = newUser(Role.EXPLORER)
    val venue = newUser(Role.VENUE)
    val reservation = approvedReservationOf(explorer, venue)
    val valid = completion(reservation.id, explorer, venue)

    assertDenied(completions().document(UUID.randomUUID().toString()).set(valid), "a random id")
    assertDenied(
        completions().document("${reservation.id}_${explorer.uid}").set(valid),
        "an id built from the explorer",
    )
    assertDenied(
        completionOf(reservation).set(valid + ("explorerUid" to friend.uid)),
        "another explorer's uid",
    )
    assertSucceeds(completionOf(reservation).set(valid))
  }

  @Test
  fun anyJoinedMemberSubmitsThePartysButNobodyElse() {
    val creator = newUser(Role.EXPLORER)
    val joined = newUser(Role.EXPLORER)
    val withdrawn = newUser(Role.EXPLORER)
    val stranger = newUser(Role.EXPLORER)
    val venue = newUser(Role.VENUE)
    val reservation = pendingReservationOf(creator, venue, proofType = "TEXT")
    signInAs(joined)
    assertSucceeds(join(reservation.id, joined))
    signInAs(withdrawn)
    assertSucceeds(join(reservation.id, withdrawn))
    signInAs(venue)
    assertSucceeds(reservation.update(approvedNow()))
    signInAs(withdrawn)
    assertSucceeds(withdraw(reservation.id, withdrawn))

    assertDenied(
        completionOf(reservation).set(completion(reservation.id, withdrawn, venue)),
        "a withdrawn member",
    )
    signInAs(stranger)
    assertDenied(
        completionOf(reservation).set(completion(reservation.id, stranger, venue)),
        "an explorer outside the party",
    )
    signInAs(joined)
    assertSucceeds(completionOf(reservation).set(completion(reservation.id, joined, venue)))
  }

  @Test
  fun signedOutUserCannotSubmit() {
    val explorer = newUser(Role.EXPLORER)
    val venue = newUser(Role.VENUE)
    val reservation = approvedReservationOf(explorer, venue)

    signOut()
    assertDenied(completionOf(reservation).set(completion(reservation.id, explorer, venue)))
  }

  @Test
  fun completionNeedsAnApprovedReservation() {
    val explorer = newUser(Role.EXPLORER)
    val venue = newUser(Role.VENUE)

    val pending = pendingReservationOf(explorer, venue, proofType = "TEXT")
    assertDenied(
        completionOf(pending).set(completion(pending.id, explorer, venue)),
        "a pending reservation",
    )

    val cancelled = approvedReservationOf(explorer, venue)
    assertSucceeds(cancelled.update("status", "CANCELLED"))
    assertDenied(
        completionOf(cancelled).set(completion(cancelled.id, explorer, venue)),
        "a cancelled reservation",
    )

    val missing = newReservation()
    assertDenied(
        completionOf(missing).set(completion(missing.id, explorer, venue)),
        "a missing reservation",
    )
  }

  @Test
  fun completionMustFollowTheSchema() {
    val explorer = newUser(Role.EXPLORER)
    val venue = newUser(Role.VENUE)
    val reservation = approvedReservationOf(explorer, venue)
    val valid = completion(reservation.id, explorer, venue) + ("proofId" to "submission-1")

    assertOnlyValidWriteSucceeds(
        completionOf(reservation),
        valid,
        mapOf(
            "an unknown field" to valid + ("questId" to "quest-1"),
            "a blank proof id" to valid + ("proofId" to ""),
            "a non-string proof id" to valid + ("proofId" to 42),
            "a long proof id" to valid + ("proofId" to "x".repeat(129)),
            "no submittedAt" to valid - "submittedAt",
            "a submittedAt that is not a timestamp" to valid + ("submittedAt" to 42),
            // #755: the phone's own clock, which could be set to anything
            "the phone's time instead of the server's" to
                valid + ("submittedAt" to Timestamp.now()),
            "already approved" to valid + ("status" to "APPROVED"),
            "a reject reason" to valid + ("rejectReason" to "Blurry"),
            "another venue" to valid + ("venueId" to explorer.uid),
        ),
    )
  }

  @Test
  fun proofMustBeTheOneTheQuestAsksFor() {
    val explorer = newUser(Role.EXPLORER)
    val venue = newUser(Role.VENUE)

    val text = approvedReservationOf(explorer, venue, proofType = "TEXT")
    val textCompletion = completion(text.id, explorer, venue)
    assertOnlyValidWriteSucceeds(
        completionOf(text),
        textCompletion,
        mapOf(
            "no proof" to textCompletion - "textAnswer",
            "both proofs" to textCompletion + ("photoUrl" to PHOTO_URL),
            "a photo instead" to textCompletion - "textAnswer" + ("photoUrl" to PHOTO_URL),
            "a blank answer" to textCompletion + ("textAnswer" to " "),
            "an answer that is not a string" to textCompletion + ("textAnswer" to 42),
            "a too long answer" to textCompletion + ("textAnswer" to "a".repeat(1001)),
        ),
    )

    val photo = approvedReservationOf(explorer, venue, proofType = "PHOTO")
    val photoCompletion =
        completion(photo.id, explorer, venue) - "textAnswer" + ("photoUrl" to PHOTO_URL)
    assertOnlyValidWriteSucceeds(
        completionOf(photo),
        photoCompletion,
        mapOf(
            "an answer instead" to completion(photo.id, explorer, venue),
            "a blank URL" to photoCompletion + ("photoUrl" to " "),
            "a too long URL" to photoCompletion + ("photoUrl" to "a".repeat(2001)),
        ),
    )
  }

  @Test
  fun explorerCanSendANewProofWhilePendingAndAfterARejectionButNotOnceApproved() {
    val explorer = newUser(Role.EXPLORER)
    val venue = newUser(Role.VENUE)
    val completion = submittedCompletion(explorer, venue)
    val reservationId = assertSucceeds(completion.get(Source.SERVER)).getString("reservationId")!!
    val again = completion(reservationId, explorer, venue)

    assertSucceeds(completion.set(again + ("textAnswer" to "While pending")))

    signInAs(venue)
    assertSucceeds(completion.update(rejection()))
    signInAs(explorer)
    assertSucceeds(completion.set(again + ("textAnswer" to "After the rejection")))
    val resent = assertSucceeds(completion.get(Source.SERVER))
    assertEquals("PENDING", resent.getString("status"))
    assertEquals("After the rejection", resent.getString("textAnswer"))
    assertFalse("the old reason is gone", resent.contains("rejectReason"))

    signInAs(venue)
    assertSucceeds(completion.update("status", "APPROVED"))
    signInAs(explorer)
    assertDenied(completion.set(again), "a new proof for an approved one")
  }

  @Test
  fun aNewProofIsAsValidAsTheFirstAndKeepsItsReservationAndVenue() {
    val explorer = newUser(Role.EXPLORER)
    val venue = newUser(Role.VENUE)
    val otherVenue = newUser(Role.VENUE)
    val completion = submittedCompletion(explorer, venue)
    val submitted = assertSucceeds(completion.get(Source.SERVER))
    val reservationId = submitted.getString("reservationId")!!
    val valid = completion(reservationId, explorer, venue)
    val otherApproved = approvedReservationOf(explorer, venue)

    for ((name, invalid) in
        mapOf(
            "an unknown field" to valid + ("questId" to "quest-1"),
            "a blank proof id" to valid + ("proofId" to ""),
            "a non-string proof id" to valid + ("proofId" to 42),
            "a long proof id" to valid + ("proofId" to "x".repeat(129)),
            "no submittedAt" to valid - "submittedAt",
            // #755: a replacement keeping the old time would reach the venue unnoticed
            "the replaced proof's time" to
                valid + ("submittedAt" to submitted.getTimestamp("submittedAt")!!),
            "the phone's time instead of the server's" to
                valid + ("submittedAt" to Timestamp.now()),
            "already approved" to valid + ("status" to "APPROVED"),
            "a reject reason" to valid + ("rejectReason" to "Blurry"),
            "another venue" to valid + ("venueId" to otherVenue.uid),
            "a reservation that doesn't exist" to valid + ("reservationId" to newReservation().id),
            "another approved reservation of theirs" to
                valid + ("reservationId" to otherApproved.id),
            "a photo instead of the answer" to valid - "textAnswer" + ("photoUrl" to PHOTO_URL),
            "both proofs" to valid + ("photoUrl" to PHOTO_URL),
            "a blank answer" to valid + ("textAnswer" to " "),
            "a too long answer" to valid + ("textAnswer" to "a".repeat(1001)),
        )) {
      assertDenied(completion.set(invalid), name)
    }
    assertSucceeds(completion.set(valid))
  }

  @Test
  fun aNewProofComesFromAJoinedMemberAsThemselvesOnly() {
    val explorer = newUser(Role.EXPLORER)
    val friend = newUser(Role.EXPLORER)
    val stranger = newUser(Role.EXPLORER)
    val venue = newUser(Role.VENUE)
    val reservation = pendingReservationOf(explorer, venue, proofType = "TEXT")
    joinAll(reservation, friend)
    signInAs(venue)
    assertSucceeds(reservation.update(approvedNow()))
    signInAs(explorer)
    assertSucceeds(completionOf(reservation).set(completion(reservation.id, explorer, venue)))

    signInAs(stranger)
    assertDenied(
        completionOf(reservation).set(completion(reservation.id, stranger, venue)),
        "someone who isn't in the party",
    )
    signInAs(friend)
    assertDenied(
        completionOf(reservation).set(completion(reservation.id, explorer, venue)),
        "a proof signed by another member",
    )
    assertDenied(
        completions()
            .document("${reservation.id}_${friend.uid}")
            .set(completion(reservation.id, friend, venue)),
        "an id built from their uid, which is not the party's",
    )
    assertSucceeds(
        completionOf(reservation).set(completion(reservation.id, friend, venue)),
    )
    assertEquals(
        friend.uid,
        assertSucceeds(completionOf(reservation).get(Source.SERVER)).getString("explorerUid"),
    )
  }

  @Test
  fun onlyItsVenueAnswersACompletion() {
    val explorer = newUser(Role.EXPLORER)
    val venue = newUser(Role.VENUE)
    val otherVenue = newUser(Role.VENUE)
    val completion = submittedCompletion(explorer, venue)

    assertDenied(completion.update("status", "APPROVED"), "the explorer")
    signInAs(otherVenue)
    assertDenied(completion.update("status", "APPROVED"), "another venue")
    signInAs(venue)
    assertSucceeds(completion.update("status", "APPROVED"))
  }

  @Test
  fun approvalChangesOnlyTheStatusAndIsFinal() {
    val explorer = newUser(Role.EXPLORER)
    val venue = newUser(Role.VENUE)
    val completion = submittedCompletion(explorer, venue)
    signInAs(venue)

    assertDenied(completion.update(rejection() + ("status" to "APPROVED")), "with a reason")
    assertDenied(
        completion.update(mapOf("status" to "APPROVED", "textAnswer" to "Other")),
        "with a new answer",
    )
    assertDenied(completion.update("status", "PENDING"), "to pending")
    assertDenied(completion.update("status", "LOST"), "to an unknown status")

    assertSucceeds(completion.update("status", "APPROVED"))
    assertDenied(completion.update(rejection()), "rejecting an approved completion")
  }

  @Test
  fun rejectionNeedsAReason() {
    val explorer = newUser(Role.EXPLORER)
    val venue = newUser(Role.VENUE)
    val completion = submittedCompletion(explorer, venue)
    signInAs(venue)

    assertDenied(completion.update("status", "REJECTED"), "no reason")
    assertDenied(completion.update(rejection() + ("rejectReason" to " ")), "a blank reason")
    assertDenied(
        completion.update(rejection() + ("rejectReason" to "a".repeat(301))),
        "a too long reason",
    )
    assertDenied(completion.update(rejection() + ("explorerUid" to venue.uid)), "another explorer")

    assertSucceeds(completion.update(rejection()))
    assertDenied(completion.update("rejectReason", "Other"), "a new reason")
  }

  @Test
  fun venueApprovesARejectedCompletionWithoutItsReason() {
    val explorer = newUser(Role.EXPLORER)
    val venue = newUser(Role.VENUE)
    val completion = submittedCompletion(explorer, venue)
    signInAs(venue)
    assertSucceeds(completion.update(rejection()))
    val approval = mapOf("status" to "APPROVED", "rejectReason" to FieldValue.delete())

    assertDenied(completion.update("status", "APPROVED"), "keeping the reason")
    assertDenied(completion.update(approval + ("textAnswer" to "Other")), "with a new answer")
    assertDenied(completion.update(approval + ("status" to "PENDING")), "back to pending")

    signInAs(explorer)
    assertDenied(completion.update(approval), "the explorer")

    signInAs(venue)
    assertSucceeds(completion.update(approval))
    assertDenied(completion.update(rejection()), "rejecting it again")
  }

  @Test
  fun completionIsReadableByItsExplorerAndVenueOnly() {
    val explorer = newUser(Role.EXPLORER)
    val stranger = newUser(Role.EXPLORER)
    val venue = newUser(Role.VENUE)
    val otherVenue = newUser(Role.VENUE)
    val completion = submittedCompletion(explorer, venue)

    assertSucceeds(completion.get(Source.SERVER))
    assertSucceeds(completions().whereEqualTo("explorerUid", explorer.uid).get(Source.SERVER))

    signInAs(venue)
    assertSucceeds(completion.get(Source.SERVER))
    assertSucceeds(completions().whereEqualTo("venueId", venue.uid).get(Source.SERVER))

    signInAs(otherVenue)
    assertDenied(completion.get(Source.SERVER), "another venue")
    assertDenied(
        completions().whereEqualTo("venueId", venue.uid).get(Source.SERVER),
        "another venue's query",
    )

    signInAs(stranger)
    assertDenied(completion.get(Source.SERVER), "another explorer")
    assertDenied(
        completions().whereEqualTo("explorerUid", explorer.uid).get(Source.SERVER),
        "another explorer's query",
    )
    assertDenied(completions().get(Source.SERVER), "a query of every completion")

    signOut()
    assertDenied(completion.get(Source.SERVER), "signed out")
  }

  @Test
  fun joinedMembersReadTheirPartysCompletions() {
    val creator = newUser(Role.EXPLORER)
    val joined = newUser(Role.EXPLORER)
    val withdrawn = newUser(Role.EXPLORER)
    val stranger = newUser(Role.EXPLORER)
    val venue = newUser(Role.VENUE)
    val reservation = pendingReservationOf(creator, venue, proofType = "TEXT")
    signInAs(joined)
    assertSucceeds(join(reservation.id, joined))
    signInAs(withdrawn)
    assertSucceeds(join(reservation.id, withdrawn))
    signInAs(venue)
    assertSucceeds(reservation.update(approvedNow()))
    signInAs(withdrawn)
    assertSucceeds(withdraw(reservation.id, withdrawn))
    signInAs(creator)
    val completion = completionOf(reservation)
    assertSucceeds(completion.set(completion(reservation.id, creator, venue)))
    val ofTheParty = completions().whereEqualTo("reservationId", reservation.id)

    signInAs(joined)
    assertSucceeds(completion.get(Source.SERVER))
    assertEquals(1, assertSucceeds(ofTheParty.get(Source.SERVER)).size())

    signInAs(withdrawn)
    assertDenied(completion.get(Source.SERVER), "a withdrawn member")
    assertDenied(ofTheParty.get(Source.SERVER), "a withdrawn member's query")

    signInAs(stranger)
    assertDenied(ofTheParty.get(Source.SERVER), "a query from outside the party")
  }

  @Test
  fun aMissingCompletionIsReadableOnceSignedIn() {
    val missing = completions().document(UUID.randomUUID().toString())

    assertDenied(missing.get(Source.SERVER), "signed out")
    newUser(Role.VENUE)
    assertEquals(false, assertSucceeds(missing.get(Source.SERVER)).exists())
  }

  @Test
  fun completionIsNeverDeleted() {
    val explorer = newUser(Role.EXPLORER)
    val venue = newUser(Role.VENUE)
    val completion = submittedCompletion(explorer, venue)

    assertDenied(completion.delete(), "the explorer")
    signInAs(venue)
    assertDenied(completion.delete(), "the venue")
  }

  // ---- direct_chats ----

  @Test
  fun explorerStartsAChatWithAnotherExplorerAndReopensItOnlyOnceClosed() {
    val venue = newUser(Role.VENUE)
    val other = newUser(Role.EXPLORER)
    val outsider = newUser(Role.EXPLORER)
    val explorer = newUser(Role.EXPLORER)
    val valid = chatData(explorer, other)
    val reversed = listOf(explorer.uid, other.uid).sortedDescending()

    assertDenied(chatOf(explorer, venue).set(chatData(explorer, venue)), "a chat with a venue")
    assertDenied(
        chatOf(other, outsider).set(chatData(other, outsider)),
        "a chat without themselves",
    )
    assertDenied(
        directChats().document("${explorer.uid}_${explorer.uid}").set(chatData(explorer, explorer)),
        "a chat with themselves only",
    )
    assertDenied(
        directChats().document(reversed.joinToString("_")).set(valid + ("memberUids" to reversed)),
        "members in the wrong order",
    )
    assertOnlyValidWriteSucceeds(
        chatOf(explorer, other),
        valid,
        mapOf(
            "another chat's members" to chatData(explorer, outsider),
            "a client createdAt" to valid + ("createdAt" to Timestamp.now()),
            "a closesAt 6 minutes early" to
                valid + ("closesAt" to timeIn(CHAT_DURATION - 6.minutes)),
            "a closesAt 6 minutes late" to
                valid + ("closesAt" to timeIn(CHAT_DURATION + 6.minutes)),
            "an extra field" to valid + ("title" to "Hi"),
        ),
    )
    assertDenied(chatOf(explorer, other).set(chatData(explorer, other)), "an open chat's reopening")
    assertDenied(chatOf(explorer, other).delete(), "a delete")
    val closed = closedChatOf(explorer, outsider, timeIn(-1.hours))
    val reopening = chatData(explorer, outsider)
    signInAs(other)
    assertDenied(closed.set(reopening), "a non-member's reopening")
    signInAs(explorer)
    assertOnlyValidWriteSucceeds(
        closed,
        reopening,
        mapOf(
            "a client createdAt" to reopening + ("createdAt" to Timestamp.now()),
            "a closesAt 6 minutes late" to
                reopening + ("closesAt" to timeIn(CHAT_DURATION + 6.minutes)),
            "an extra field" to reopening + ("title" to "Hi"),
        ),
    )
  }

  @Test
  fun onlyMembersReadAChatAndSendMessagesAsThemselvesWhileItIsOpen() {
    val other = newUser(Role.EXPLORER)
    val outsider = newUser(Role.EXPLORER)
    val explorer = newUser(Role.EXPLORER)
    val chat = chatOf(explorer, other)
    val closesAt = timeIn(CHAT_DURATION)
    assertSucceeds(chat.set(chatData(explorer, other, closesAt)))
    val message = directMessagesOf(chat).document()
    val valid = messageData(explorer, closesAt, "a".repeat(MAX_MESSAGE_LENGTH))

    assertOnlyValidWriteSucceeds(
        message,
        valid,
        mapOf(
            "as the other member" to valid + ("senderUid" to other.uid),
            "a blank text" to valid + ("text" to "  "),
            "a text over the limit" to valid + ("text" to "a".repeat(MAX_MESSAGE_LENGTH + 1)),
            "another closesAt" to valid + ("closesAt" to timeIn(CHAT_DURATION + 1.hours)),
            "a client sentAt" to valid + ("sentAt" to Timestamp.now()),
            "an extra field" to valid + ("pendingWrite" to true),
        ),
    )
    assertDenied(message.update("text", "Edited"), "a message's update")
    assertDenied(message.delete(), "a message's delete")

    signInAs(outsider)
    assertDenied(chat.get(Source.SERVER), "an outsider's get")
    assertDenied(chatsOf(explorer).get(Source.SERVER), "an outsider's list")
    assertDenied(directMessagesOf(chat).get(Source.SERVER), "an outsider's read of the messages")
    assertDenied(
        directMessagesOf(chat).add(messageData(outsider, closesAt)),
        "an outsider's message",
    )
    val closedAt = timeIn(-1.hours)
    val closed = closedChatOf(outsider, explorer, closedAt)
    assertDenied(directMessagesOf(closed).add(messageData(outsider, closedAt)), "a closed chat")
    assertEquals(false, assertSucceeds(chatOf(outsider, other).get(Source.SERVER)).exists())
    assertDenied(
        directChats().document(directChatId(explorer.uid, "someone")).get(Source.SERVER),
        "a missing chat of others",
    )

    signInAs(other)
    assertEquals(listOf(chat.id), assertSucceeds(chatsOf(other).get(Source.SERVER)).map { it.id })
    assertEquals(1, assertSucceeds(directMessagesOf(chat).get(Source.SERVER)).size())
  }

  // ---- direct_chat_reminders ----

  @Test
  fun noPhoneReadsOrWritesTheChatClosingReminders() {
    val other = newUser(Role.EXPLORER)
    val explorer = newUser(Role.EXPLORER)
    // Only the notifyChatClosing Cloud Function keeps them, through the Admin SDK (#819)
    val reminder = db.collection("direct_chat_reminders").document(chatOf(explorer, other).id)
    writeBypassingRules(
        "direct_chat_reminders/${reminder.id}",
        mapOf("closesAt" to timeIn(1.hours)),
        db.app.options.projectId!!,
    )

    assertDenied(reminder.get(Source.SERVER), "a member's read")
    assertDenied(db.collection("direct_chat_reminders").get(Source.SERVER), "a list")
    assertDenied(reminder.set(mapOf("closesAt" to timeIn(2.hours))), "a member's write")
    assertDenied(reminder.delete(), "a member's delete")
  }

  // ---- chats (reservation chats) ----

  @Test
  fun joinedMembersAndTheVenueReadAndSendInAReservationChatButNobodyElse() {
    val venue = newUser(Role.VENUE)
    val otherVenue = newUser(Role.VENUE)
    val outsider = newUser(Role.EXPLORER)
    val friend = newUser(Role.EXPLORER)
    val leaver = newUser(Role.EXPLORER)
    val explorer = newUser(Role.EXPLORER)
    val reservation = approvedPartyOf(explorer, venue, friend, leaver)
    signInAs(leaver)
    assertSucceeds(withdraw(reservation.id, leaver))
    val messages = reservationMessagesOf(reservation)

    for ((sender, role) in listOf(explorer to "EXPLORER", friend to "EXPLORER", venue to "VENUE")) {
      signInAs(sender)
      assertSucceeds(messages.add(reservationMessage(sender, role)))
      assertSucceeds(reservationChatOf(reservation).get(Source.SERVER))
    }
    assertEquals(3, assertSucceeds(messages.get(Source.SERVER)).size())

    for ((intruder, role) in
        listOf(leaver to "EXPLORER", outsider to "EXPLORER", otherVenue to "VENUE")) {
      signInAs(intruder)
      assertDenied(messages.get(Source.SERVER), "${intruder.uid}'s read of the messages")
      assertDenied(messages.add(reservationMessage(intruder, role)), "${intruder.uid}'s message")
      assertDenied(reservationChatOf(reservation).get(Source.SERVER), "${intruder.uid}'s get")
    }
  }

  @Test
  fun reservationMessageIsSentAsItsSenderWithTheirRoleAndNeverChanged() {
    val venue = newUser(Role.VENUE)
    val friend = newUser(Role.EXPLORER)
    val explorer = newUser(Role.EXPLORER)
    val reservation = approvedPartyOf(explorer, venue, friend)
    val message = reservationMessagesOf(reservation).document()
    val valid = reservationMessage(explorer, "EXPLORER", "a".repeat(MAX_MESSAGE_LENGTH))

    assertOnlyValidWriteSucceeds(
        message,
        valid,
        mapOf(
            "as another member" to valid + ("senderUid" to friend.uid),
            "as the venue" to valid + ("senderUid" to venue.uid) + ("senderRole" to "VENUE"),
            "an explorer as VENUE" to valid + ("senderRole" to "VENUE"),
            "no senderRole" to valid - "senderRole",
            "a blank text" to valid + ("text" to "  "),
            "a text over the limit" to valid + ("text" to "a".repeat(MAX_MESSAGE_LENGTH + 1)),
            "a client sentAt" to valid + ("sentAt" to Timestamp.now()),
            "an extra field" to valid + ("closesAt" to timeIn(1.hours)),
        ),
    )
    assertDenied(message.update("text", "Edited"), "a message's update")
    assertDenied(message.delete(), "a message's delete")

    signInAs(venue)
    val fromVenue = reservationMessagesOf(reservation).document()
    val venueMessage = reservationMessage(venue, "VENUE")
    assertOnlyValidWriteSucceeds(
        fromVenue,
        venueMessage,
        mapOf("the venue as EXPLORER" to venueMessage + ("senderRole" to "EXPLORER")),
    )
    assertDenied(fromVenue.delete(), "the venue's delete")
  }

  @Test
  fun reservationChatTakesMessagesOnlyWhileApprovedForLessThanItsDuration() {
    val venue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val pending = pendingReservationOf(explorer, venue)
    val oldApproval = pendingReservationOf(explorer, venue)
    // App versions up to v0.1.5 approve without approvedAt
    writeBypassingRules("reservations/${oldApproval.id}", mapOf("status" to "APPROVED"), projectId)
    val cancelled = approvedReservationOf(explorer, venue)
    assertSucceeds(cancelled.update("status", "CANCELLED"))
    val expired = approvedReservationOf(explorer, venue)
    val expiredMessages = reservationMessagesOf(expired)
    assertSucceeds(expiredMessages.add(reservationMessage(explorer, "EXPLORER")))
    val approvedAt = timeIn(-RESERVATION_CHAT_DURATION - 1.minutes)
    writeBypassingRules("reservations/${expired.id}", mapOf("approvedAt" to approvedAt), projectId)
    val closingSoon = approvedReservationOf(explorer, venue)
    writeBypassingRules(
        "reservations/${closingSoon.id}",
        mapOf("approvedAt" to timeIn(-RESERVATION_CHAT_DURATION + 1.minutes)),
        projectId,
    )

    for ((why, reservation) in
        mapOf(
            "a pending reservation" to pending,
            "an approval without approvedAt" to oldApproval,
            "a cancelled reservation" to cancelled,
            "a closed chat" to expired,
        )) {
      signInAs(explorer)
      assertDenied(
          reservationMessagesOf(reservation).add(reservationMessage(explorer, "EXPLORER")),
          why,
      )
      signInAs(venue)
      assertDenied(
          reservationMessagesOf(reservation).add(reservationMessage(venue, "VENUE")),
          "the venue in $why",
      )
    }
    // A closed chat stays readable
    assertEquals(1, assertSucceeds(expiredMessages.get(Source.SERVER)).size())
    // Open until the last minute of RESERVATION_CHAT_DURATION, so the rule's hours match the app's
    signInAs(explorer)
    assertSucceeds(reservationMessagesOf(closingSoon).add(reservationMessage(explorer, "EXPLORER")))
  }

  @Test
  fun noPhoneWritesAReservationChatSummaryAndOnlyItsVenueListsIt() {
    val venue = newUser(Role.VENUE)
    val otherVenue = newUser(Role.VENUE)
    val explorer = newUser(Role.EXPLORER)
    val reservation = approvedReservationOf(explorer, venue)
    val chat = reservationChatOf(reservation)
    val summary = reservationChatSummary(venue, explorer)
    // Only the Cloud Function writes it, through the Admin SDK (#869)
    writeBypassingRules("chats/${chat.id}", summary, projectId)

    for (user in listOf(explorer, venue)) {
      signInAs(user)
      assertSucceeds(chat.get(Source.SERVER))
      assertDenied(chat.set(summary), "${user.uid}'s set")
      assertDenied(chat.update("lastMessageText", "Edited"), "${user.uid}'s update")
      assertDenied(chat.delete(), "${user.uid}'s delete")
    }
    assertEquals(
        listOf(chat.id),
        assertSucceeds(openChatsOf(venue).get(Source.SERVER)).map { it.id },
    )
    signInAs(explorer)
    assertDenied(openChatsOf(venue).get(Source.SERVER), "the explorer's list")
    signInAs(otherVenue)
    assertDenied(openChatsOf(venue).get(Source.SERVER), "another venue's list")
  }

  // ---- explorer_presence ----

  @Test
  fun explorerShowsUpdatesAndHidesTheirOwnPresence() {
    val alice = newUser(Role.EXPLORER)

    assertSucceeds(presence(alice).set(presenceData()))
    assertSucceeds(
        presence(alice)
            .update(
                "availableUntil",
                timeIn((SHOWN_FOR_HOURS + 1).hours),
                "updatedAt",
                FieldValue.serverTimestamp(),
            )
    )
    assertSucceeds(presence(alice).set(presenceData()))
    assertSucceeds(presence(alice).delete())
    assertFalse(assertSucceeds(presence(alice).get(Source.SERVER)).exists())
  }

  @Test
  fun nobodyWritesAnotherExplorersPresence() {
    val alice = newUser(Role.EXPLORER)
    assertSucceeds(presence(alice).set(presenceData()))
    // Sign in as another explorer, so only the owner check can deny these writes
    newUser(Role.EXPLORER)

    assertDenied(
        presences().document(UUID.randomUUID().toString()).set(presenceData()),
        "another explorer's create",
    )
    assertDenied(presence(alice).set(presenceData()), "another explorer's update")
    assertDenied(presence(alice).delete(), "another explorer's delete")
    signOut()
    assertDenied(presence(alice).set(presenceData()), "a signed-out update")
    assertDenied(presence(alice).delete(), "a signed-out delete")
  }

  @Test
  fun onlyExplorerAccountsShowThemselves() {
    val venue = newUser(Role.VENUE)
    assertDenied(presence(venue).set(presenceData()), "a venue's save")
    assertDenied(presence(venue).delete(), "a venue's delete")

    val withoutProfile = newUser()
    assertDenied(presence(withoutProfile).set(presenceData()), "an account without a profile")

    val withoutRole = newUser()
    assertSucceeds(user(withoutRole).set(profile(role = null)))
    assertDenied(
        presence(withoutRole).set(presenceData()),
        "an account that hasn't chosen a role",
    )
  }

  @Test
  fun onlySignedInExplorersReadPresences() {
    val alice = newUser(Role.EXPLORER)
    assertSucceeds(presence(alice).set(presenceData()))

    newUser(Role.EXPLORER)
    assertSucceeds(presence(alice).get(Source.SERVER))
    assertSucceeds(presences().get(Source.SERVER))
    newUser(Role.VENUE)
    assertDenied(presence(alice).get(Source.SERVER), "a venue's get")
    assertDenied(presences().get(Source.SERVER), "a venue's list")
    signOut()
    assertDenied(presence(alice).get(Source.SERVER), "a signed-out get")
    assertDenied(presences().get(Source.SERVER), "a signed-out list")
  }

  @Test
  fun onlyItsExplorerGetsAnEndedPresence() {
    val alice = newUser(Role.EXPLORER)
    assertSucceeds(presence(alice).set(presenceData()))
    // The rules refuse writing an ended presence; one is left until the TTL policy deletes it
    writeBypassingRules(
        "explorer_presence/${alice.uid}",
        mapOf("availableUntil" to minutesAgo(1)),
        db.app.options.projectId!!,
    )

    assertSucceeds(presence(alice).get(Source.SERVER))
    newUser(Role.EXPLORER)
    assertDenied(presence(alice).get(Source.SERVER), "another explorer's get")
  }

  @Test
  fun presenceMustFollowTheSchema() {
    val alice = newUser(Role.EXPLORER)
    val valid = presenceData()
    val invalid =
        mapOf(
            "an unknown field" to valid + ("displayName" to DISPLAY_NAME),
            "no location" to valid - "location",
            "no availableUntil" to valid - "availableUntil",
            "no updatedAt" to valid - "updatedAt",
            "a location that is not a geopoint" to
                valid + ("location" to PRESENCE_LOCATION.latitude),
            "an availableUntil that is not a timestamp" to valid + ("availableUntil" to 42),
            "an availableUntil in the past" to valid + ("availableUntil" to minutesAgo(1)),
            "an availableUntil over the limit ahead" to
                valid + ("availableUntil" to timeIn((MAX_PRESENCE_HOURS + 1).hours)),
            "a client updatedAt" to valid + ("updatedAt" to Timestamp.now()),
        )

    // The first call ends by creating the presence, so in the second every write replaces it
    assertOnlyValidWriteSucceeds(presence(alice), valid, invalid)
    assertOnlyValidWriteSucceeds(presence(alice), valid, invalid)
    // A minute under the limit, leaving room for this device's clock to be a little ahead
    assertSucceeds(presence(alice).set(presenceData(timeIn(MAX_PRESENCE_HOURS.hours - 1.minutes))))
  }

  // ---- helpers ----

  private data class TestUser(val email: String, val uid: String)

  /**
   * Creates an emulator user; signing up leaves them signed in. With a [role], also saves their
   * profile with it, as the app does after sign-up.
   */
  private fun newUser(role: Role? = null): TestUser {
    val email = "test-${UUID.randomUUID()}@around.test"
    val uid = assertSucceeds(auth.createUserWithEmailAndPassword(email, PASSWORD)).user!!.uid
    awaitUserChange()
    val created = TestUser(email, uid)
    if (role != null) assertSucceeds(user(created).set(profile(role.name)))
    return created
  }

  private fun signInAs(user: TestUser) {
    assertSucceeds(auth.signInWithEmailAndPassword(user.email, PASSWORD))
    awaitUserChange()
  }

  private fun signOut() {
    auth.signOut()
    awaitUserChange()
  }

  /**
   * Waits until Firestore knows who is signed in. Auth tells it on the main thread, after the
   * sign-in task has completed, so a write issued in between is queued for the previous user and
   * never sent.
   */
  private fun awaitUserChange() = InstrumentationRegistry.getInstrumentation().waitForIdleSync()

  private fun user(user: TestUser) = db.collection("users").document(user.uid)

  private fun tokens(user: TestUser) = user(user).collection("tokens")

  /** The document of [user]'s phone token [TOKEN]. */
  private fun token(user: TestUser) = tokens(user).document(TOKEN)

  /** A token document as the app saves it. */
  private fun tokenData() = mapOf("updatedAt" to FieldValue.serverTimestamp())

  private fun venueOf(user: TestUser) = db.collection("venues").document(user.uid)

  private fun newQuest() = db.collection("quests").document(UUID.randomUUID().toString())

  private fun newReservation() =
      db.collection("reservations").document(UUID.randomUUID().toString())

  /**
   * Has [venue] create a quest with [status] and [proofType], for a party of at least
   * [minPartySize], or exactly that many with [exactPartySize], and returns its id. A null
   * [exactPartySize] leaves the field out, as on quests written before it. Leaves [venue] signed
   * in.
   */
  private fun questOf(
      venue: TestUser,
      status: String = "ACTIVE",
      proofType: String = "PHOTO",
      minPartySize: Int = 1,
      exactPartySize: Boolean? = false,
  ): String {
    signInAs(venue)
    val quest = newQuest()
    val data =
        questData(venue) +
            mapOf(
                "status" to status,
                "proofType" to proofType,
                "minPartySize" to minPartySize.coerceAtMost(MAX_PARTY_SIZE),
            ) +
            listOfNotNull(exactPartySize?.let { "exactPartySize" to it })
    assertSucceeds(quest.set(data))
    // The rules refuse a size above the cap, which only quests written before #541 have.
    if (minPartySize > MAX_PARTY_SIZE) {
      writeBypassingRules(
          "quests/${quest.id}",
          mapOf("minPartySize" to minPartySize),
          db.app.options.projectId!!,
      )
    }
    return quest.id
  }

  private fun profile(role: String?) =
      mapOf("displayName" to DISPLAY_NAME, "role" to role, "createdAt" to Timestamp.now())

  /** A venue with every optional field set. */
  private fun venueData() =
      mapOf(
          "name" to "Café",
          "location" to GeoPoint(46.52, 6.57),
          "radiusMeters" to 50,
          "address" to "Rue de Bourg 1, Lausanne",
          "createdAt" to Timestamp.now(),
          "featuredQuestId" to "quest-1",
      )

  /** An active quest of [venue] with only the required fields set. */
  private fun questData(venue: TestUser) =
      mapOf(
          "venueId" to venue.uid,
          "radiusMeters" to 50,
          "title" to "Find the hidden owl",
          "description" to "An owl hides somewhere in the café.",
          "requirements" to "Photograph it.",
          "proofType" to "PHOTO",
          "minPartySize" to 1,
          "status" to "ACTIVE",
          "createdAt" to Timestamp.now(),
          "updatedAt" to Timestamp.now(),
      )

  private fun reservation(questId: String, venue: TestUser, status: String = "PENDING") =
      mapOf(
          "questId" to questId,
          "venueId" to venue.uid,
          "slotStart" to Timestamp.now(),
          "status" to status,
          "createdAt" to Timestamp.now(),
          "explorerName" to DISPLAY_NAME,
          "joinedCount" to 1,
      )

  /**
   * Has [creator] create [reservation] with [data], in one batch with their joined membership,
   * joined at the reservation's createdAt, and its party code, as the app does: the one in [data],
   * or a new one. Signs [creator] in.
   */
  private fun createWithMembership(
      reservation: DocumentReference,
      data: Map<String, Any?>,
      creator: TestUser,
  ): Task<Void> {
    signInAs(creator)
    val createdAt = data["createdAt"] as? Timestamp ?: Timestamp.now()
    return withPartyCode(reservation, data)
        .set(membership(reservation.id, creator), member(reservation.id, creator, createdAt))
        .commit()
  }

  /**
   * A batch that writes [reservation] with [data] and its party code, which the rules require on
   * creation, and the code's document: the code in [data], or a new one.
   */
  private fun withPartyCode(reservation: DocumentReference, data: Map<String, Any?>): WriteBatch {
    val code = data["partyCode"] as? String ?: newPartyCode()
    return db.batch()
        .set(reservation, data + ("partyCode" to code))
        .set(partyCodeDocument(code), mapOf("reservationId" to reservation.id))
  }

  /**
   * Has [explorer] reserve a new active quest of [venue] asking for [proofType] and a party of at
   * least [minPartySize], or exactly that many with [exactPartySize], for a party of just them, and
   * returns the reservation. Leaves [explorer] signed in.
   */
  private fun pendingReservationOf(
      explorer: TestUser,
      venue: TestUser,
      proofType: String = "PHOTO",
      minPartySize: Int = 1,
      exactPartySize: Boolean? = false,
  ): DocumentReference {
    val quest =
        questOf(
            venue,
            proofType = proofType,
            minPartySize = minPartySize,
            exactPartySize = exactPartySize,
        )
    val reservation = newReservation()
    assertSucceeds(createWithMembership(reservation, reservation(quest, venue), explorer))
    return reservation
  }

  /** Same as [pendingReservationOf], with [venue] approving it. Leaves [explorer] signed in. */
  private fun approvedReservationOf(
      explorer: TestUser,
      venue: TestUser,
      proofType: String = "TEXT",
  ): DocumentReference {
    val reservation = pendingReservationOf(explorer, venue, proofType)
    signInAs(venue)
    assertSucceeds(reservation.update(approvedNow()))
    signInAs(explorer)
    return reservation
  }

  /** The venue's approval of a reservation, at the server's time. */
  private fun approvedNow() =
      mapOf("status" to "APPROVED", "approvedAt" to FieldValue.serverTimestamp())

  private fun completions() = db.collection("completions")

  /** The party's completion of [reservation], under the reservation's id. */
  private fun completionOf(reservation: DocumentReference) = completions().document(reservation.id)

  /** A pending completion of [reservationId] by [explorer], for a `TEXT` quest of [venue]. */
  private fun completion(reservationId: String, explorer: TestUser, venue: TestUser) =
      mapOf(
          "reservationId" to reservationId,
          "venueId" to venue.uid,
          "explorerUid" to explorer.uid,
          "textAnswer" to "The answer",
          "status" to "PENDING",
          // The server's time, as the rules require (#755) and the app writes it
          "submittedAt" to FieldValue.serverTimestamp(),
      )

  /**
   * Has [explorer] submit a completion of a new approved reservation of [venue] and returns it.
   * Leaves [explorer] signed in.
   */
  private fun submittedCompletion(explorer: TestUser, venue: TestUser): DocumentReference {
    val reservation = approvedReservationOf(explorer, venue)
    val completion = completionOf(reservation)
    assertSucceeds(completion.set(completion(reservation.id, explorer, venue)))
    return completion
  }

  /** The fields a venue changes to reject a completion. */
  private fun rejection() = mapOf("status" to "REJECTED", "rejectReason" to "Blurry photo")

  private fun partyUser(id: String) = db.collection("party_user").document(id)

  private fun membership(reservationId: String, user: TestUser) =
      partyUser("${reservationId}_${user.uid}")

  /** The memberships of the party of [reservationId], as the app queries them. */
  private fun partyOf(reservationId: String) =
      db.collection("party_user").whereEqualTo("reservationId", reservationId)

  private fun reservationDocument(id: String) = db.collection("reservations").document(id)

  /**
   * Has the signed-in user write [data] to [document], their membership by default, in one batch
   * that adds 1 to the joinedCount of [reservationId], as the app joins.
   */
  private fun join(
      reservationId: String,
      user: TestUser,
      data: Map<String, Any?> = member(reservationId, user),
      document: DocumentReference = membership(reservationId, user),
  ): Task<Void> =
      db.batch()
          .set(document, data)
          .update(reservationDocument(reservationId), "joinedCount", FieldValue.increment(1))
          .commit()

  /**
   * Has the signed-in user update [user]'s membership with [changes] in one batch that takes 1 off
   * the joinedCount of [reservationId], as the app withdraws.
   */
  private fun withdraw(
      reservationId: String,
      user: TestUser,
      changes: Map<String, Any> = withdrawal(),
  ): Task<Void> =
      db.batch()
          .update(membership(reservationId, user), changes)
          .update(reservationDocument(reservationId), "joinedCount", FieldValue.increment(-1))
          .commit()

  /** Moves the joinedCount of [reservation] by [delta] alone. */
  private fun countChange(reservation: DocumentReference, delta: Long) =
      reservation.update("joinedCount", FieldValue.increment(delta))

  /** The fields a member changes to withdraw. */
  private fun withdrawal() = mapOf("status" to "WITHDRAWN", "updatedAt" to Timestamp.now())

  /** A membership of [user] in the party of [reservationId], joined at [joinedAt]. */
  private fun member(
      reservationId: String,
      user: TestUser,
      joinedAt: Timestamp = Timestamp.now(),
  ) =
      mapOf(
          "reservationId" to reservationId,
          "uid" to user.uid,
          "status" to "JOINED",
          "joinedAt" to joinedAt,
          "updatedAt" to joinedAt,
      )

  /**
   * Has each of [friends] join the party of [reservation], signing them in in turn. Leaves the last
   * one signed in.
   */
  private fun joinAll(reservation: DocumentReference, vararg friends: TestUser) {
    for (friend in friends) {
      signInAs(friend)
      assertSucceeds(join(reservation.id, friend))
    }
  }

  /** The createdAt of [reservation], read by the signed-in user. */
  private fun createdAtOf(reservation: DocumentReference) =
      assertSucceeds(reservation.get(Source.SERVER)).getTimestamp("createdAt")!!

  private fun partyCodeDocument(code: String) = db.collection("party_codes").document(code)

  private fun partyCodeLookup(uid: String) = db.collection("party_code_lookups").document(uid)

  /** The first lookup of an hour, of [code], as the app writes it. */
  private fun firstLookup(code: String) =
      mapOf("code" to code, "count" to 1, "windowStart" to FieldValue.serverTimestamp())

  /** Counts [code] as one more lookup of the signed-in user, as the app does before reading it. */
  private fun lookUp(code: String) {
    val lookup = partyCodeLookup(auth.currentUser!!.uid)
    val count = assertSucceeds(lookup.get(Source.SERVER)).getLong("count")
    assertSucceeds(
        if (count == null) lookup.set(firstLookup(code))
        else lookup.update(mapOf("code" to code, "count" to count + 1))
    )
  }

  /** A party code no other test uses. */
  private fun newPartyCode() =
      List(PARTY_CODE_LENGTH) { PARTY_CODE_ALPHABET.random() }.joinToString("")

  /** A time [offset] from now, by this device's clock, in whole seconds; negative for the past. */
  private fun timeIn(offset: Duration) =
      Timestamp(Timestamp.now().seconds + offset.inWholeSeconds, 0)

  /** A time [minutes] before now, by this device's clock. */
  private fun minutesAgo(minutes: Int) = timeIn(-minutes.minutes)

  private fun directChats() = db.collection("direct_chats")

  /** The chat of [a] and [b], under [directChatId]. */
  private fun chatOf(a: TestUser, b: TestUser) = directChats().document(directChatId(a.uid, b.uid))

  /** The chats [user] is a member of, as the app lists them. */
  private fun chatsOf(user: TestUser) = directChats().whereArrayContains("memberUids", user.uid)

  private fun directMessagesOf(chat: DocumentReference) = chat.collection("direct_messages")

  /** A chat of [a] and [b] starting now, as the app writes it. */
  private fun chatData(a: TestUser, b: TestUser, closesAt: Timestamp = timeIn(CHAT_DURATION)) =
      mapOf(
          "memberUids" to listOf(a.uid, b.uid).sorted(),
          "createdAt" to FieldValue.serverTimestamp(),
          "closesAt" to closesAt,
      )

  /** The chat of [a] and [b], closed at [closesAt], which the rules can't create. */
  private fun closedChatOf(a: TestUser, b: TestUser, closesAt: Timestamp): DocumentReference {
    val chat = chatOf(a, b)
    val fields =
        chatData(a, b) + ("createdAt" to timeIn(-CHAT_DURATION * 2)) + ("closesAt" to closesAt)
    writeBypassingRules("direct_chats/${chat.id}", fields, db.app.options.projectId!!)
    return chat
  }

  /** A message from [sender] in a chat that closes at [closesAt], as the app writes it. */
  private fun messageData(sender: TestUser, closesAt: Timestamp, text: String = "Hi") =
      mapOf(
          "senderUid" to sender.uid,
          "text" to text,
          "sentAt" to FieldValue.serverTimestamp(),
          "closesAt" to closesAt,
      )

  private val projectId
    get() = db.app.options.projectId!!

  /**
   * Has [creator] reserve a new active quest of [venue], [friends] join its party, and [venue]
   * approve it, and returns the reservation. Leaves [creator] signed in.
   */
  private fun approvedPartyOf(
      creator: TestUser,
      venue: TestUser,
      vararg friends: TestUser,
  ): DocumentReference {
    val reservation = pendingReservationOf(creator, venue)
    joinAll(reservation, *friends)
    signInAs(venue)
    assertSucceeds(reservation.update(approvedNow()))
    signInAs(creator)
    return reservation
  }

  /** The chat summary of [reservation], under the reservation's id. */
  private fun reservationChatOf(reservation: DocumentReference) =
      db.collection("chats").document(reservation.id)

  private fun reservationMessagesOf(reservation: DocumentReference) =
      reservationChatOf(reservation).collection("messages")

  /** A message from [sender] with [senderRole], as the app writes it. */
  private fun reservationMessage(sender: TestUser, senderRole: String, text: String = "Late") =
      mapOf(
          "senderUid" to sender.uid,
          "senderRole" to senderRole,
          "text" to text,
          "sentAt" to FieldValue.serverTimestamp(),
      )

  /**
   * An open chat's summary of [venue], last written by [sender], as the Cloud Function keeps it.
   */
  private fun reservationChatSummary(venue: TestUser, sender: TestUser) =
      mapOf(
          "venueId" to venue.uid,
          "lastMessageText" to "Late",
          "lastSenderUid" to sender.uid,
          "lastMessageAt" to Timestamp.now(),
          "closesAt" to timeIn(RESERVATION_CHAT_DURATION),
      )

  /** The open chats of [venue], as the app queries them. */
  private fun openChatsOf(venue: TestUser) =
      db.collection("chats")
          .whereEqualTo("venueId", venue.uid)
          .whereGreaterThan("closesAt", Timestamp.now())
          .orderBy("closesAt")

  private fun presences() = db.collection("explorer_presence")

  private fun presence(user: TestUser) = presences().document(user.uid)

  /** A valid presence, shown from the server's time until [availableUntil]. */
  private fun presenceData(availableUntil: Timestamp = timeIn(SHOWN_FOR_HOURS.hours)) =
      mapOf(
          "location" to PRESENCE_LOCATION,
          "availableUntil" to availableUntil,
          "updatedAt" to FieldValue.serverTimestamp(),
      )

  /**
   * Asserts that writing each of [invalid], keyed by what is wrong with it, to [document] is
   * denied, and that writing [valid] then succeeds, so each denial comes from what is wrong.
   */
  private fun assertOnlyValidWriteSucceeds(
      document: DocumentReference,
      valid: Map<String, Any?>,
      invalid: Map<String, Map<String, Any?>>,
  ) {
    for ((why, data) in invalid) assertDenied(document.set(data), why)
    assertSucceeds(document.set(valid))
  }

  /**
   * Asserts that [creator] creating a reservation with each of [invalid], keyed by what is wrong
   * with it, with their membership, is denied, and that creating one with [valid] then succeeds.
   */
  private fun assertOnlyValidReservationSucceeds(
      creator: TestUser,
      valid: Map<String, Any?>,
      invalid: Map<String, Map<String, Any?>>,
  ) {
    for ((why, data) in invalid) {
      assertDenied(createWithMembership(newReservation(), data, creator), why)
    }
    assertSucceeds(createWithMembership(newReservation(), valid, creator))
  }

  private fun <T> assertSucceeds(task: Task<T>): T = Tasks.await(task, TIMEOUT_S, TimeUnit.SECONDS)

  /** Asserts the rules deny [task]; [why] names the case in the failure message. */
  private fun assertDenied(task: Task<*>, why: String = "") {
    val error =
        assertThrows(why, ExecutionException::class.java) {
          Tasks.await(task, TIMEOUT_S, TimeUnit.SECONDS)
        }
    assertEquals(
        why,
        FirebaseFirestoreException.Code.PERMISSION_DENIED,
        (error.cause as FirebaseFirestoreException).code,
    )
  }

  private companion object {
    const val PASSWORD = "password123"
    const val DISPLAY_NAME = "Test"
    const val PHOTO_URL = "https://example.test/proof.jpg"
    const val TOKEN = "fcm-token-1"
    const val TIMEOUT_S = 10L

    /** The characters of a party code: no 0, 1, I, L or O, which are easy to mistake. */
    const val PARTY_CODE_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
    const val PARTY_CODE_LENGTH = 6
    const val MINUTES_PER_HOUR = 60
    /** How long a valid presence in these tests stays visible. */
    const val SHOWN_FOR_HOURS = 1
    val PRESENCE_LOCATION = GeoPoint(46.5191, 6.5668)
  }
}
