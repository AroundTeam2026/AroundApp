// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.notification

import androidx.annotation.StringRes
import com.github.aroundteam2026.aroundapp.R

/**
 * The routes the functions put in a notification (`NotificationRoute` in functions/src/notify.ts):
 * the screen of the user's role that its tap shows (#711).
 */
object NotificationRoutes {
  /** The explorer's Quests tab. */
  const val QUESTS = "quests"

  /** The venue's Dashboard tab. */
  const val VENUE_DASHBOARD = "venue_dashboard"

  /** One of the explorer's chats. */
  const val CHAT = "chat"
}

/**
 * The Android channels notifications are shown on, one per kind and role, as in #631's note. The
 * user can turn each one off in the app's notification settings (#643).
 *
 * @property id the channel's id: never change it, or Android forgets the user's choice for it.
 * @property label the name Android shows for it in the app's notification settings.
 * @property route the route of the notifications shown on it, one of [NotificationRoutes].
 * @property alertsOnce whether a newer notification about the same subject replaces the shown one
 *   silently, rather than ringing again.
 */
enum class NotificationChannelKind(
    val id: String,
    @param:StringRes val label: Int,
    val route: String,
    val alertsOnce: Boolean = false,
) {
  /** The venue's answer to a reservation the explorer is in the party of. */
  RESERVATIONS(
      "reservations",
      R.string.notification_channel_reservations,
      NotificationRoutes.QUESTS,
  ),
  /** The venue's answer to the proof the explorer's party sent. */
  PROOFS("proofs", R.string.notification_channel_proofs, NotificationRoutes.QUESTS),
  /** A new reservation for one of the venue's quests. */
  BOOKING_REQUESTS(
      "booking_requests",
      R.string.notification_channel_booking_requests,
      NotificationRoutes.VENUE_DASHBOARD,
  ),
  /**
   * A party's new proof. Alerts once (#754): while the venue hasn't opened the shown one, a newer
   * proof of the same party replaces it silently. The function skips a retried upload of the same
   * proof, but not one from an app version without proof ids, and FCM can deliver a message twice.
   * Opening the proof removes the notification, so the next proof rings again.
   */
  PROOFS_TO_REVIEW(
      "proofs_to_review",
      R.string.notification_channel_proofs_to_review,
      NotificationRoutes.VENUE_DASHBOARD,
      alertsOnce = true,
  ),
  /** A party cancelled its reservation of one of the venue's quests. */
  CANCELLATIONS(
      "cancellations",
      R.string.notification_channel_cancellations,
      NotificationRoutes.VENUE_DASHBOARD,
  ),
  /** A new message in one of the explorer's chats (#737). */
  MESSAGES("messages", R.string.notification_channel_messages, NotificationRoutes.CHAT),
}

/**
 * A notification sent by the Cloud Functions (#632), read from the `data` of its FCM message.
 *
 * @property title the heading shown, as the function wrote it: for a chat message, the sender's
 *   name.
 * @property body the text under it, shown in full when the notification is expanded.
 * @property subjectId the reservation it is about, or for a chat message the chat: a newer
 *   notification about the same one, on the same channel, replaces this one, so a chat shows only
 *   its latest message.
 * @property channel where it is shown, picked by its kind and the role its route belongs to.
 */
data class AroundNotification(
    val title: String,
    val body: String,
    val subjectId: String,
    val channel: NotificationChannelKind,
) {
  companion object {
    /**
     * Reads the notification in [data], as `sendToUser` in functions/src/notify.ts writes it, or
     * returns null when a field is missing or names a kind or route the app doesn't know.
     *
     * The route tells the role: "quests" is the explorer's tab, "venue_dashboard" the venue's, and
     * "chat" an explorer's chat. A chat message carries its `chatId`, every other kind its
     * `reservationId`.
     */
    fun fromData(data: Map<String, String>): AroundNotification? {
      val channel = channelOf(data["kind"], data["route"]) ?: return null
      val subject = if (channel == NotificationChannelKind.MESSAGES) "chatId" else "reservationId"
      return AroundNotification(
          title = data["title"] ?: return null,
          body = data["body"] ?: return null,
          subjectId = data[subject] ?: return null,
          channel = channel,
      )
    }

    /** The channel of a notification of [kind] for [route]'s role, or null for an unknown pair. */
    private fun channelOf(kind: String?, route: String?): NotificationChannelKind? =
        when (route) {
          NotificationRoutes.QUESTS ->
              when (kind) {
                "reservation" -> NotificationChannelKind.RESERVATIONS
                "proof" -> NotificationChannelKind.PROOFS
                // Only venues are told about cancellations (#641)
                else -> null
              }
          NotificationRoutes.VENUE_DASHBOARD ->
              when (kind) {
                "reservation" -> NotificationChannelKind.BOOKING_REQUESTS
                "proof" -> NotificationChannelKind.PROOFS_TO_REVIEW
                "cancellation" -> NotificationChannelKind.CANCELLATIONS
                else -> null
              }
          NotificationRoutes.CHAT ->
              if (kind == "message") NotificationChannelKind.MESSAGES else null
          else -> null
        }
  }
}
