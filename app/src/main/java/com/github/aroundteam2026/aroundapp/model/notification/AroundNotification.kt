// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.notification

import androidx.annotation.StringRes
import com.github.aroundteam2026.aroundapp.R

/**
 * The routes the functions put in a notification (`NotificationRoute` in functions/src/notify.ts):
 * the screen of the user's role that its tap shows.
 */
object NotificationRoutes {
  /** The explorer's Quests tab. */
  const val QUESTS = "quests"

  /** The venue's Dashboard tab. */
  const val VENUE_DASHBOARD = "venue_dashboard"

  /** One of the explorer's chats. */
  const val CHAT = "chat"

  /**
   * The explorer's quest history (#944). The functions don't send it as a route but as the `opens`
   * field of an approved proof's notification, so an app without it still opens the Quests tab.
   */
  const val HISTORY = "history"
}

/**
 * The Android channels notifications are shown on, one per kind and role; the user can turn each
 * off in the app's notification settings.
 *
 * @property id The channel's id: never change it, or Android forgets the user's choice for it.
 * @property label The name Android shows for it in the app's notification settings.
 * @property route The route of its notifications, one of [NotificationRoutes].
 * @property alertsOnce Whether a newer one on the same subject replaces the shown one silently.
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
   * A party's new proof. Alerts once: a newer proof of the same party silently replaces an unopened
   * one, as duplicates still arrive from app versions without proof ids or FCM delivering twice.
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
  /** A new message in one of the explorer's chats. */
  MESSAGES("messages", R.string.notification_channel_messages, NotificationRoutes.CHAT),
}

/**
 * A notification sent by the Cloud Functions, read from the `data` of its FCM message.
 *
 * @property title The heading, as the function wrote it; for a chat message, the sender's name.
 * @property body The text under it, shown in full when the notification is expanded.
 * @property subjectId The reservation it is about, or for a chat message the chat. A newer
 *   notification on the same subject and channel replaces it, so a chat shows only its latest.
 * @property channel Where it is shown, picked by its kind and the role its route belongs to.
 * @property reservationId For a reservation-chat message, its reservation, so its tap doesn't open
 *   a direct chat; null otherwise.
 * @property opensHistory Whether its tap opens the quest history rather than its channel's route:
 *   an approved proof's quest is only there (#944).
 */
data class AroundNotification(
    val title: String,
    val body: String,
    val subjectId: String,
    val channel: NotificationChannelKind,
    val reservationId: String? = null,
    val opensHistory: Boolean = false,
) {
  /** The screen its tap shows, one of [NotificationRoutes]. */
  val route: String
    get() = if (opensHistory) NotificationRoutes.HISTORY else channel.route

  companion object {
    /**
     * Reads the notification in [data], as `sendToUser` in functions/src/notify.ts writes it, or
     * null if a field is missing or names an unknown kind or route. The route tells the role. A
     * chat message carries its `chatId`, and a reservation-chat one also its `reservationId`; every
     * other kind carries only its `reservationId`. An approved proof's also carries `opens`:
     * "history" (#944).
     */
    fun fromData(data: Map<String, String>): AroundNotification? {
      val channel = channelOf(data["kind"], data["route"]) ?: return null
      val subject = if (channel == NotificationChannelKind.MESSAGES) "chatId" else "reservationId"
      return AroundNotification(
          title = data["title"] ?: return null,
          body = data["body"] ?: return null,
          subjectId = data[subject] ?: return null,
          channel = channel,
          reservationId =
              data["reservationId"].takeIf { channel == NotificationChannelKind.MESSAGES },
          opensHistory =
              channel == NotificationChannelKind.PROOFS &&
                  data["opens"] == NotificationRoutes.HISTORY,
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
