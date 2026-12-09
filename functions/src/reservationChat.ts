// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>

import { DocumentData, getFirestore } from "firebase-admin/firestore";
import { onDocumentCreated } from "firebase-functions/v2/firestore";
import { preview } from "./chatMessage";
import { NotificationMessage, nonBlank, textOf, UNNAMED_LEADER } from "./notify";
import { joinedMembers, sendToMembers } from "./party";
import { UNNAMED_VENUE } from "./proofAnswered";

/** Where a reservation's chat keeps its messages, as docs/firestore-schema.md plans it (E42). */
export const RESERVATION_CHAT_MESSAGES = "chats/{reservationId}/messages/{messageId}";

/**
 * Tells everyone else in the chat of [reservationId] about its new [message] (#870), as #737 does
 * for the explorers' chats: the party's joined members and the venue, never the sender.
 *
 * The title is who wrote it: the venue's name when the venue did, else the explorer's display
 * name, falling back to "The venue" or "An explorer" as the other notifications do. The body is the
 * text, cut as the explorers' chat cuts it.
 *
 * The chat is the reservation's, so the people in it come from the reservation (its `venueId`) and
 * its party_user memberships, read when the message arrives. A member who withdrew has left the
 * chat, as the rules say, so they are never told. A message whose sender isn't in the chat, or
 * whose reservation doesn't exist, notifies nobody: the rules refuse both, so it can only come
 * from outside the app.
 *
 * Every other person is tried, through [sendToMembers]: a failed send is logged with whose it was
 * and the reservation, and the others still get it.
 */
export async function sendReservationChatMessage(
  reservationId: string,
  message: DocumentData | undefined,
): Promise<void> {
  const sender = message?.senderUid;
  const text = nonBlank(message?.text);
  if (typeof sender !== "string" || !text) return;

  const venueId: unknown = (
    await getFirestore().collection("reservations").doc(reservationId).get()
  ).get("venueId");
  if (typeof venueId !== "string" || !venueId) return;
  const everyone = [...new Set([...(await joinedMembers(reservationId)), venueId])];
  if (!everyone.includes(sender)) return;
  const recipients = everyone.filter((uid) => uid !== sender);
  if (recipients.length === 0) return;

  // The rules make senderRole VENUE exactly when the sender is the venue, so the uid decides
  const title =
    sender === venueId
      ? ((await textOf(`venues/${venueId}`, "name")) ?? UNNAMED_VENUE)
      : ((await textOf(`users/${sender}`, "displayName")) ?? UNNAMED_LEADER);
  const notification: NotificationMessage = {
    title,
    body: preview(text),
    data: { kind: "message", route: "chat", chatId: reservationId, reservationId },
  };
  await sendToMembers("notifyReservationChatMessage", recipients, notification);
}

export const notifyReservationChatMessage = onDocumentCreated(
  RESERVATION_CHAT_MESSAGES,
  async (event) => {
    await sendReservationChatMessage(event.params.reservationId, event.data?.data());
  },
);
