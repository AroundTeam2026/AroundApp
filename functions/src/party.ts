// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>

import { getFirestore } from "firebase-admin/firestore";
import { logger } from "firebase-functions";
import { NotificationMessage, sendToUser } from "./notify";

/**
 * The uids of the joined members of the party of [reservationId], each once. Membership lives in
 * party_user (PartyUserFirestore.kt), one document per member, not on the reservation; withdrawn
 * members are left out, so they hear nothing more of a party they left.
 *
 * Every notification sent to a party goes through here: the answer to its reservation (#638) and
 * to its proof (#640).
 */
export async function joinedMembers(reservationId: string): Promise<string[]> {
  const members = await getFirestore()
    .collection("party_user")
    .where("reservationId", "==", reservationId)
    .where("status", "==", "JOINED")
    .get();
  const uids = members.docs
    .map((doc) => doc.get("uid"))
    .filter((uid): uid is string => typeof uid === "string" && uid.length > 0);
  return [...new Set(uids)];
}

/**
 * Sends [message] to each of [uids], the members of a party or a chat. Every member is tried: a
 * failed send is logged, as [functionName]'s, with whose it was and the reservation or chat the
 * message is about, and the others still get it.
 */
export async function sendToMembers(
  functionName: string,
  uids: string[],
  message: NotificationMessage,
): Promise<void> {
  // The message's reservationId or chatId, whichever it has
  const { kind: _kind, route: _route, ...about } = message.data;
  const results = await Promise.allSettled(uids.map((uid) => sendToUser(uid, message)));
  results.forEach((result, i) => {
    if (result.status === "rejected") {
      logger.warn(`${functionName}: a member didn't get the notification`, {
        uid: uids[i],
        ...about,
        error: String(result.reason),
      });
    }
  });
}
