// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.notification

/** The phone's notification shade, as far as the screens use it. */
fun interface NotificationShade {
  /**
   * Removes the shown notification about [subjectId] on [channel], if any, so the next one alerts
   * again, even on a channel that [NotificationChannelKind.alertsOnce].
   */
  fun dismiss(subjectId: String, channel: NotificationChannelKind)
}
