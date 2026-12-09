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

/** Shows [AroundNotification]s: the text, under Around's globe in purple. */
class NotificationPoster(private val context: Context) {
  private val manager = NotificationManagerCompat.from(context)

  /**
   * Shows [notification] on its channel, creating the channel the first time; nothing on Android 13
   * and later without the user's permission. A newer notification on the same subject and channel
   * replaces it, silently on a channel that [NotificationChannelKind.alertsOnce].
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
   * Removes the shown notification about [subjectId] on [channel], if any, so the next one alerts
   * again, even on a channel that [NotificationChannelKind.alertsOnce].
   */
  fun dismiss(subjectId: String, channel: NotificationChannelKind) {
    manager.cancel(subjectId, channel.ordinal)
  }

  /**
   * Brings the app back as the user left it, or starts it, asking it to show [notification]'s
   * screen. It doesn't clear the task, so a half-filled quest form stays. MainActivity reads
   * [EXTRA_ROUTE] in onNewIntent if it was open (CLEAR_TOP with SINGLE_TOP reuses it), else in
   * onCreate. A direct chat also carries [EXTRA_CHAT_ID]; a reservation-chat tap only opens the app
   * until that chat has its own screen (#872).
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
