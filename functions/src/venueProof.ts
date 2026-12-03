// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>

import { createHash } from "node:crypto";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { onDocumentWritten } from "firebase-functions/v2/firestore";
import { PENDING, readQuest, sendToUser, storedName, UNNAMED_LEADER } from "./notify";

/** Who sent a party's proof when its leader has no stored name. */
export const UNNAMED_PARTY = "A party";

/**
 * Tell the venue when a party submits or replaces its proof, not when the venue answers it.
 * Receipts suppress repeated deliveries. Claiming and FCM are not atomic: a process crash after
 * the claim can lose an alert; an ambiguous FCM failure can still result in duplicate delivery.
 */
export const notifyVenueProof = onDocumentWritten("completions/{reservationId}", async (event) => {
  const before = event.data?.before.data();
  const after = event.data?.after.data();
  if (!after || after.status !== PENDING) return;

  // Upload retries retain proofId even when their URL and time change. Old app versions
  // have no proofId, so retain timestamp filtering for their writes.
  const sameProof =
    before?.status === PENDING &&
    (after.proofId
      ? before.proofId === after.proofId
      : (before.submittedAt as Timestamp | undefined)?.isEqual(after.submittedAt));
  if (sameProof) return;

  const reservationId = event.params.reservationId;
  const db = getFirestore();
  const reservation = await db.collection("reservations").doc(reservationId).get();
  if (!reservation.exists) throw new Error(`Missing reservation ${reservationId}`);
  const { questId, venueId, explorerName, joinedCount } = reservation.data()!;
  const quest = await readQuest(questId);

  // The leader is named as in the venue's other notifications (#696)
  const leader = storedName(explorerName);
  const subject =
    joinedCount > 1 ? (leader ? `${leader}'s party` : UNNAMED_PARTY) : (leader ?? UNNAMED_LEADER);
  const proof = after.photoUrl ? "a photo" : "a written answer";
  const message = {
    title: `Proof to review: ${quest.get("title")}`,
    body: `${subject} sent ${proof}.`,
    data: { kind: "proof", route: "venue_dashboard", reservationId },
  } as const;

  // Claim before sending: concurrent and repeated trigger deliveries cannot both alert.
  // Hash the identity because clients can supply strings unsuitable as Firestore path segments.
  const identity = createHash("sha256").update(after.proofId ?? event.id).digest("hex");
  const receipt = db
    .collection("proof_notifications")
    .doc(reservationId)
    .collection("submissions")
    .doc(identity);
  const claimed = await db.runTransaction(async (transaction) => {
    if ((await transaction.get(receipt)).exists) return false;
    transaction.create(receipt, { claimedAt: Timestamp.now() });
    return true;
  });
  if (!claimed) return;
  try {
    await sendToUser(venueId, message);
  } catch (error) {
    await receipt.delete();
    throw error;
  }
});
