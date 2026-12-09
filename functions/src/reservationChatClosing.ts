// Co-authored-by: OpenAI Codex <noreply@openai.com>

import { getFirestore } from "firebase-admin/firestore";
import { onDocumentUpdated } from "firebase-functions/v2/firestore";
import { CANCELLED, REGION } from "./notify";

/**
 * Closes an existing summary at the cancellation write's server time (#869), not the time this
 * event is handled. Repeated delivery writes the same expiry. No messages means no summary:
 * the transaction leaves it absent, rather than creating a row without a preview. Message
 * handlers also read the reservation transactionally, so a late one cannot reopen this chat.
 */
export const closeReservationChat = onDocumentUpdated(
  { document: "reservations/{reservationId}", region: REGION, retry: true },
  async (event) => {
    const change = event.data;
    if (change?.after.get("status") !== CANCELLED || change.before.get("status") === CANCELLED) {
      return;
    }
    const db = getFirestore();
    const summaryRef = db.collection("chats").doc(event.params.reservationId);
    await db.runTransaction(async (transaction) => {
      if (!(await transaction.get(summaryRef)).exists) return;
      transaction.update(summaryRef, { closesAt: change.after.updateTime });
    });
  },
);
