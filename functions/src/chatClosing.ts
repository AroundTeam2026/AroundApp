// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>

import { getFirestore, QueryDocumentSnapshot, Timestamp } from "firebase-admin/firestore";
import { onSchedule } from "firebase-functions/v2/scheduler";
import { NotificationMessage, textOf, UNNAMED_LEADER } from "./notify";
import { sendToMembers } from "./party";

/** How long before a chat closes its two explorers are reminded: 1 hour, as the survey asked (#811). */
export const REMINDER_LEAD_MS = 60 * 60 * 1000;

/** How often [notifyChatClosing] looks for chats about to close. */
export const REMINDER_SCHEDULE = "every 10 minutes";

/**
 * What the reminder says, under the other explorer's name. It says "soon" rather than "in 1 hour",
 * since a run can find a chat later than that: the first run after a deploy, or a late one.
 */
export const CLOSING_REMINDER = "Your chat closes soon. Pick a quest together before it does.";

/**
 * The admin-only record of the reminders sent, one per chat, under the chat's id: the `closesAt`
 * it was sent for. No rule matches it, so no phone can read or write it, and a TTL policy on its
 * `closesAt` deletes it along with the chat.
 */
export const REMINDERS = "direct_chat_reminders";

/**
 * Reminds both explorers of every chat that closes within [REMINDER_LEAD_MS] of [now] (#819).
 *
 * Each explorer is told under the other's name, as a new message is (#737), with the same
 * `message` kind, so the app shows it on the "Messages" channel and a tap opens the chat. A chat
 * is reminded once each time it opens: [REMINDERS] keeps the `closesAt` it was reminded for, so a
 * run that comes again sends nothing twice, and a reopened chat, with a new `closesAt`, is
 * reminded again. A chat that has already closed, or whose members aren't 2 uids, is left alone.
 */
export async function remindClosingChats(now: Date): Promise<void> {
  const chats = await getFirestore()
    .collection("direct_chats")
    .where("closesAt", ">", Timestamp.fromDate(now))
    .where("closesAt", "<=", Timestamp.fromMillis(now.getTime() + REMINDER_LEAD_MS))
    .get();
  await Promise.all(chats.docs.map(remindChat));
}

/** Reminds the two members of [chat], unless they were already reminded for its `closesAt`. */
async function remindChat(chat: QueryDocumentSnapshot): Promise<void> {
  const members: unknown = chat.get("memberUids");
  const closesAt: Timestamp = chat.get("closesAt");
  if (!Array.isArray(members) || members.length !== 2) return;
  if (!(await claimReminder(chat.id, closesAt))) return;

  const [first, second] = members as string[];
  await Promise.all([remind(first, second, chat.id), remind(second, first, chat.id)]);
}

/**
 * Records that the chat [chatId] is reminded for [closesAt], in a transaction, so two runs at once
 * can't both send it. Returns false if it already was.
 */
async function claimReminder(chatId: string, closesAt: Timestamp): Promise<boolean> {
  const db = getFirestore();
  const record = db.collection(REMINDERS).doc(chatId);
  return db.runTransaction(async (transaction) => {
    const sent: unknown = (await transaction.get(record)).get("closesAt");
    if (sent instanceof Timestamp && sent.isEqual(closesAt)) return false;
    transaction.set(record, { closesAt });
    return true;
  });
}

/** Tells [uid] their chat [chatId] with [otherUid] closes soon, under the other's name. */
async function remind(uid: string, otherUid: string, chatId: string): Promise<void> {
  const reminder: NotificationMessage = {
    title: (await textOf(`users/${otherUid}`, "displayName")) ?? UNNAMED_LEADER,
    body: CLOSING_REMINDER,
    data: { kind: "message", route: "chat", chatId },
  };
  await sendToMembers("notifyChatClosing", [uid], reminder);
}

/**
 * Where [notifyChatClosing] runs: with the other functions and the database. A Firestore-triggered
 * function follows the database's region, but a scheduled one would default to us-central1, and
 * moving a deployed function means deleting and deploying it again.
 */
export const REMINDER_REGION = "europe-west1";

/** Runs [remindClosingChats] on [REMINDER_SCHEDULE], at the time Cloud Scheduler calls it. */
export const notifyChatClosing = onSchedule(
  { schedule: REMINDER_SCHEDULE, region: REMINDER_REGION },
  async () => {
    await remindClosingChats(new Date());
  },
);
