// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.notification

import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.github.aroundteam2026.aroundapp.MainActivity
import com.github.aroundteam2026.aroundapp.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Runs on Android 14 (robolectric.properties), where notifications need the user's permission. */
@RunWith(RobolectricTestRunner::class)
class NotificationPosterTest {
  private val app = ApplicationProvider.getApplicationContext<Application>()
  private val manager = app.getSystemService(NotificationManager::class.java)
  private val poster = NotificationPoster(app)

  @Before
  fun allowNotifications() {
    shadowOf(app).grantPermissions(POST_NOTIFICATIONS)
  }

  private fun shown(): List<Notification> = shadowOf(manager).allNotifications

  @Test
  fun showsTheTextOnTheChannelOfItsKind() {
    poster.post(PROOF_TO_REVIEW)

    val notification = shown().single()
    assertEquals(PROOF_TO_REVIEW.title, notification.extras.getString(Notification.EXTRA_TITLE))
    assertEquals(PROOF_TO_REVIEW.body, notification.extras.getString(Notification.EXTRA_TEXT))
    assertEquals(NotificationChannelKind.PROOFS_TO_REVIEW.id, notification.channelId)
    assertEquals(R.drawable.ic_stat_around, notification.smallIcon.resId)
    assertEquals(ContextCompat.getColor(app, R.color.brand_purple), notification.color)
    assertTrue(notification.flags and Notification.FLAG_AUTO_CANCEL != 0)
  }

  @Test
  fun createsTheChannelUnderItsName() {
    poster.post(PROOF_TO_REVIEW)

    val channel = manager.getNotificationChannel(NotificationChannelKind.PROOFS_TO_REVIEW.id)
    assertEquals(app.getString(R.string.notification_channel_proofs_to_review), channel.name)
    assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
  }

  // #711: a cleared task would drop the screen left open, such as a half-filled quest form
  @Test
  fun tappingItBringsTheOpenAppBackWithItsRoute() {
    poster.post(PROOF_TO_REVIEW)

    // MainActivityTest's notification tests check the screen it lands on, in the same activity
    val opened = shadowOf(shown().single().contentIntent).savedIntent
    assertEquals(MainActivity::class.java.name, opened.component?.className)
    val bringsBack =
        Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP
    assertEquals(bringsBack, opened.flags and bringsBack)
    assertEquals(0, opened.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK)
    assertEquals(
        NotificationRoutes.VENUE_DASHBOARD,
        opened.getStringExtra(NotificationPoster.EXTRA_ROUTE),
    )
  }

  // #944: the tap on an approved proof asks for the history, not the Quests tab
  @Test
  fun anApprovedProofOpensTheHistory() {
    poster.post(
        AroundNotification("Quest completed", "Approved.", "r1", NotificationChannelKind.PROOFS)
    )
    poster.post(
        AroundNotification(
            "Quest completed",
            "Approved.",
            "r2",
            NotificationChannelKind.PROOFS,
            opensHistory = true,
        )
    )

    assertEquals(
        setOf(NotificationRoutes.QUESTS, NotificationRoutes.HISTORY),
        shown()
            .map { shadowOf(it.contentIntent).savedIntent }
            .map { it.getStringExtra(NotificationPoster.EXTRA_ROUTE) }
            .toSet(),
    )
  }

  // Android tells PendingIntents apart without their extras: a shared one would carry one route
  @Test
  fun eachNotificationOpensItsOwnRoute() {
    poster.post(PROOF_TO_REVIEW)
    poster.post(CHAT_MESSAGE)

    assertEquals(
        setOf(NotificationRoutes.VENUE_DASHBOARD, NotificationRoutes.CHAT),
        shown()
            .map { shadowOf(it.contentIntent).savedIntent }
            .map { it.getStringExtra(NotificationPoster.EXTRA_ROUTE) }
            .toSet(),
    )
  }

  @Test
  fun differentChatsKeepTheirOwnIntent() {
    poster.post(CHAT_MESSAGE.copy(subjectId = "alice_bob"))
    poster.post(CHAT_MESSAGE.copy(subjectId = "alice_carol"))

    val intents = shown().map { it.contentIntent }
    assertNotEquals(intents[0], intents[1])
    assertEquals(
        setOf("alice_bob", "alice_carol"),
        intents
            .map { shadowOf(it).savedIntent.getStringExtra(NotificationPoster.EXTRA_CHAT_ID) }
            .toSet(),
    )
  }

  @Test
  fun aChatNotificationKeepsTheLauncherIntentFilter() {
    poster.post(CHAT_MESSAGE)

    val opened = shadowOf(shown().single().contentIntent).savedIntent
    assertTrue(opened.filterEquals(app.packageManager.getLaunchIntentForPackage(app.packageName)))
  }

  @Test
  fun aReservationChatNotificationDoesNotOpenADirectChat() {
    val data = CHAT_MESSAGE_DATA + ("reservationId" to "reservation-1")
    poster.post(checkNotNull(AroundNotification.fromData(data)))

    val opened = shadowOf(shown().single().contentIntent).savedIntent
    assertEquals(NotificationRoutes.CHAT, opened.getStringExtra(NotificationPoster.EXTRA_ROUTE))
    assertNull(opened.getStringExtra(NotificationPoster.EXTRA_CHAT_ID))
  }

  @Test
  fun aNewerNotificationAboutTheSameReservationReplacesTheOlder() {
    poster.post(PROOF_TO_REVIEW)
    poster.post(PROOF_TO_REVIEW.copy(body = "Sam sent another photo."))
    poster.post(PROOF_TO_REVIEW.copy(channel = NotificationChannelKind.CANCELLATIONS))

    assertEquals(
        setOf(
            "Sam sent another photo." to NotificationChannelKind.PROOFS_TO_REVIEW.id,
            PROOF_TO_REVIEW.body to NotificationChannelKind.CANCELLATIONS.id,
        ),
        shown().map { it.extras.getString(Notification.EXTRA_TEXT) to it.channelId }.toSet(),
    )
  }

  // #737: the explorer can turn chat messages off on their own, in the notification settings
  @Test
  fun showsAChatMessageOnItsOwnMessagesChannel() {
    poster.post(CHAT_MESSAGE)

    assertEquals(NotificationChannelKind.MESSAGES.id, shown().single().channelId)
    val channel = manager.getNotificationChannel(NotificationChannelKind.MESSAGES.id)
    assertEquals(app.getString(R.string.notification_channel_messages), channel.name)
  }

  @Test
  fun aChatShowsOnlyItsLatestMessage() {
    poster.post(CHAT_MESSAGE)
    poster.post(CHAT_MESSAGE.copy(body = "Running late, 5 min"))
    poster.post(CHAT_MESSAGE.copy(subjectId = "chat-2"))

    assertEquals(
        setOf("Running late, 5 min", CHAT_MESSAGE.body),
        shown().map { it.extras.getString(Notification.EXTRA_TEXT) }.toSet(),
    )
  }

  // #754: a retried upload reaches the venue as a new proof, so its repeat replaces it silently
  @Test
  fun aProofToReviewAlertsOnceWhileItIsShown() {
    poster.post(PROOF_TO_REVIEW)
    poster.post(PROOF_TO_REVIEW.copy(body = "Sam sent another photo."))

    assertTrue(shown().single().flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
  }

  @Test
  fun otherChannelsDoNotSetOnlyAlertOnce() {
    NotificationChannelKind.entries
        .filter { it != NotificationChannelKind.PROOFS_TO_REVIEW }
        .forEach { channel ->
          poster.post(PROOF_TO_REVIEW.copy(channel = channel))

          val notification = shown().single { it.channelId == channel.id }
          assertFalse(channel.id, notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        }
  }

  // #754: once the venue has seen a proof, the next one rings, though its channel alerts once
  @Test
  fun dismissingANotificationLetsTheNextOneAlert() {
    poster.post(PROOF_TO_REVIEW)
    poster.post(PROOF_TO_REVIEW.copy(subjectId = "r2"))

    poster.dismiss(PROOF_TO_REVIEW.subjectId, NotificationChannelKind.PROOFS_TO_REVIEW)

    assertEquals(listOf("r2"), shadowOf(manager).activeNotifications.map { it.tag })
  }

  @Test
  fun showsNothingWithoutThePermission() {
    shadowOf(app).denyPermissions(POST_NOTIFICATIONS)

    poster.post(PROOF_TO_REVIEW)

    assertTrue(shown().isEmpty())
  }
}
