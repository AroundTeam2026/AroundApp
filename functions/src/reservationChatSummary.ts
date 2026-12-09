// Co-authored-by: OpenAI Codex <noreply@openai.com>

import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { onDocumentCreated } from "firebase-functions/v2/firestore";
import { APPROVED, REGION } from "./notify";

/** The reservation chat's lifetime after approval, matching RESERVATION_CHAT_DURATION. */
const CHAT_DURATION_SECONDS = 24 * 60 * 60;

/**
 * Maintains the venue's preview on the first message and every newer one (#869).
 *
 * Firestore can deliver events twice or out of order. Comparing server timestamps in a
 * transaction keeps the newest preview; reading the reservation in that same transaction
 * prevents an in-flight message from reopening a cancelled chat. Legacy approvals without
 * approvedAt have no chat. A delayed event after the normal expiry still records its preview,
 * with the original expiry, so it cannot appear in the venue's open-chat list.
 */
export const updateReservationChatSummary = onDocumentCreated(
  { document: "chats/{reservationId}/messages/{messageId}", region: REGION, retry: true },
  async (event) => {
    const message = event.data?.data();
    if (!(message?.sentAt instanceof Timestamp)) return;
    const db = getFirestore();
    const summaryRef = db.collection("chats").doc(event.params.reservationId);
    const reservationRef = db.collection("reservations").doc(event.params.reservationId);
    await db.runTransaction(async (transaction) => {
      const reservation = await transaction.get(reservationRef);
      const approvedAt: unknown = reservation.get("approvedAt");
      if (reservation.get("status") !== APPROVED || !(approvedAt instanceof Timestamp)) return;

      const summary = await transaction.get(summaryRef);
      const previous: unknown = summary.get("lastMessageAt");
      // valueOf preserves nanoseconds; toMillis would merge distinct server writes within 1 ms.
      if (previous instanceof Timestamp && message.sentAt.valueOf() <= previous.valueOf()) return;
      transaction.set(summaryRef, {
        venueId: reservation.get("venueId"),
        lastMessageText: message.text,
        lastSenderUid: message.senderUid,
        lastMessageAt: message.sentAt,
        closesAt: new Timestamp(approvedAt.seconds + CHAT_DURATION_SECONDS, approvedAt.nanoseconds),
      });
    });
  },
);
