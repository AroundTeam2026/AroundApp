// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.notification

/** [NotificationShade] that records the notifications it was asked to [dismiss], in order. */
class FakeNotificationShade : NotificationShade {
  /** The subjects and channels dismissed so far. */
  val dismissed = mutableListOf<Pair<String, NotificationChannelKind>>()

  override fun dismiss(subjectId: String, channel: NotificationChannelKind) {
    dismissed += subjectId to channel
  }
}
