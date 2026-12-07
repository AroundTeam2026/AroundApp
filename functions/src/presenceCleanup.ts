// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>

import { getFirestore, QueryDocumentSnapshot, Timestamp } from "firebase-admin/firestore";
import { onSchedule } from "firebase-functions/v2/scheduler";
import { REMINDER_REGION } from "./chatClosing";

/**
 * How often [cleanUpEndedPresences] deletes the presences that have ended: an ended one can still
 * be listed by another explorer for up to this long, plus the run itself (#889).
 */
export const PRESENCE_CLEANUP_SCHEDULE = "every 5 minutes";

/** Where [cleanUpEndedPresences] runs: with the other scheduled function, see [REMINDER_REGION]. */
export const PRESENCE_CLEANUP_REGION = REMINDER_REGION;

/** How many presences one query reads and deletes: the most a single read of them should hold. */
export const PRESENCE_CLEANUP_BATCH = 500;

/** Firestore's codes for a document that changed or was already deleted since it was read. */
const NOT_FOUND = 5;
const FAILED_PRECONDITION = 9;

/**
 * Deletes every `explorer_presence` whose `availableUntil` is [now] or earlier, and returns how
 * many it deleted.
 *
 * The rules let another explorer list an ended presence until it is gone, since a list can't be
 * held to the time, and the TTL policy can take a day. This closes that window to one run of the
 * schedule; the policy stays as the safety net (#889). A presence is read and then deleted only if
 * it hasn't changed since, so an explorer who showed themselves again in between is kept, and one
 * who hid in between is already gone. A presence is ended at `availableUntil` itself, as the rules
 * stop showing it then.
 *
 * @param batchSize How many presences to read and delete at once; it goes on until one read is
 *   not full.
 */
export async function endEndedPresences(
  now: Date,
  batchSize: number = PRESENCE_CLEANUP_BATCH,
): Promise<number> {
  const ended = getFirestore()
    .collection("explorer_presence")
    .where("availableUntil", "<=", Timestamp.fromDate(now))
    .limit(batchSize);
  let deleted = 0;
  for (;;) {
    const batch = await ended.get();
    const results = await Promise.all(batch.docs.map(deleteUnchanged));
    deleted += results.filter(Boolean).length;
    if (batch.size < batchSize) return deleted;
  }
}

/** Deletes [presence] unless it changed or went since it was read; returns whether it did. */
async function deleteUnchanged(presence: QueryDocumentSnapshot): Promise<boolean> {
  try {
    await presence.ref.delete({ lastUpdateTime: presence.updateTime });
    return true;
  } catch (error) {
    const code = (error as { code?: number }).code;
    if (code === NOT_FOUND || code === FAILED_PRECONDITION) return false;
    throw error;
  }
}

/** Runs [endEndedPresences] on [PRESENCE_CLEANUP_SCHEDULE], at the time Cloud Scheduler calls it. */
export const cleanUpEndedPresences = onSchedule(
  { schedule: PRESENCE_CLEANUP_SCHEDULE, region: PRESENCE_CLEANUP_REGION },
  async () => {
    await endEndedPresences(new Date());
  },
);
