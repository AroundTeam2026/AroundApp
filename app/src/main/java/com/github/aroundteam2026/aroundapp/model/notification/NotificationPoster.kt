// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.notification

import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.github.aroundteam2026.aroundapp.R

/** Shows [AroundNotification]s, as in #631's frames: the text, under Around's globe in purple. */
class NotificationPoster(private val context: Context) {
  private val manager = NotificationManagerCompat.from(context)

  /**
   * Shows [notification] on its channel, creating the channel the first time. A newer notification
   * about the same reservation or chat, on the same channel, replaces it, silently on a channel
   * that [NotificationChannelKind.alertsOnce].
   *
   * Shows nothing on Android 13 and later when the user hasn't allowed notifications (#635).
   */
  fun post(notification: AroundNotification) {
    if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, POST_NOTIFICATIONS) != PERMISSION_GRANTED
    ) {
      return
    }
    val channel = notification.channel
    // High: the functions send at high priority so an answer arrives at once, so it pops up too.
    // The user can lower it per channel in the app's notification settings (#643).
    manager.createNotificationChannel(
        NotificationChannelCompat.Builder(channel.id, NotificationManagerCompat.IMPORTANCE_HIGH)
            .setName(context.getString(channel.label))
            .build()
    )
    val shown =
        NotificationCompat.Builder(context, channel.id)
            .setSmallIcon(R.drawable.ic_stat_around)
            .setColor(ContextCompat.getColor(context, R.color.brand_purple))
            .setContentTitle(notification.title)
            .setContentText(notification.body)
            // A long body wraps when the notification is expanded, rather than being cut
            .setStyle(NotificationCompat.BigTextStyle().bigText(notification.body))
            .setContentIntent(openApp(notification))
            .setAutoCancel(true)
            .setOnlyAlertOnce(channel.alertsOnce)
            .build()
    manager.notify(notification.subjectId, channel.ordinal, shown)
  }

  /**
   * Removes the shown notification about [subjectId] on [channel], if any, e.g. once the user has
   * seen what it was about: the next one then alerts again, even on a channel that
   * [NotificationChannelKind.alertsOnce].
   */
  fun dismiss(subjectId: String, channel: NotificationChannelKind) {
    manager.cancel(subjectId, channel.ordinal)
  }

  /**
   * Brings the app back as the user left it, or opens it if it isn't running, and asks it to show
   * [notification]'s screen, one of [NotificationRoutes] (#711). The task is no longer cleared, so
   * a screen left open, such as a half-filled quest form, stays where it was.
   *
   * MainActivity reads the route as [EXTRA_ROUTE]: in onNewIntent when it was open, since CLEAR_TOP
   * with SINGLE_TOP hands it the intent instead of starting another MainActivity, and in onCreate
   * otherwise. Direct chats carry [EXTRA_CHAT_ID]; reservation-chat taps only open the app until
   * their own navigation is available (#872, #874).
   */
  private fun openApp(notification: AroundNotification): PendingIntent? {
    val route = notification.channel.route
    val chatId =
        notification.subjectId.takeIf {
          route == NotificationRoutes.CHAT && notification.reservationId == null
        }
    val intent =
        context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
    intent
        .addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        )
        .putExtra(EXTRA_ROUTE, route)
    if (chatId != null) intent.putExtra(EXTRA_CHAT_ID, chatId)
    // Leave the launcher's filter fields unchanged: data would affect Android's task reuse.
    // Request codes distinguish routes and chats; a hash collision can still alias two chats.
    val requestCode = if (chatId == null) route.hashCode() else "$route/$chatId".hashCode()
    return PendingIntent.getActivity(
        context,
        requestCode,
        intent,
        PendingIntent.FLAG_IMMUTABLE,
    )
  }

  companion object {
    /** The extra holding the route a tapped notification asks MainActivity to show. */
    const val EXTRA_ROUTE = "com.github.aroundteam2026.aroundapp.extra.ROUTE"

    /** The chat to open when [EXTRA_ROUTE] is [NotificationRoutes.CHAT]. */
    const val EXTRA_CHAT_ID = "com.github.aroundteam2026.aroundapp.extra.CHAT_ID"
  }
}
