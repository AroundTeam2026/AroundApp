// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>

import { DocumentData, getFirestore } from "firebase-admin/firestore";
import { logger } from "firebase-functions";
import { onDocumentCreated } from "firebase-functions/v2/firestore";
import { NotificationMessage, nonBlank, sendToUser, textOf, UNNAMED_LEADER } from "./notify";

/** How many characters of a message its notification shows; the chat has the rest. */
export const PREVIEW_LENGTH = 140;

/**
 * [text] as its notification shows it: cut to [PREVIEW_LENGTH] characters with an ellipsis when
 * longer. It counts characters, not UTF-16 units, so an emoji is never cut in half.
 */
export function preview(text: string): string {
  const characters = Array.from(text.trim());
  if (characters.length <= PREVIEW_LENGTH) return characters.join("");
  return `${characters
    .slice(0, PREVIEW_LENGTH - 1)
    .join("")
    .trimEnd()}…`;
}

/**
 * Tells the other explorer of the chat [chatId] about its new [message] (#737): the sender's name
 * as the title, as #631's Figma names the sender of a chat message, and the text as the body.
 *
 * Only a member of the chat notifies, and never themselves: the rules only let a member write a
 * message, but a message whose sender isn't in the chat's `memberUids` notifies nobody all the
 * same. A sender without a name reads "An explorer", as in the venue's notifications.
 *
 * Every other member is tried: a failed send is logged with whose it was and the chat.
 */
export async function sendChatMessage(
  chatId: string,
  message: DocumentData | undefined,
): Promise<void> {
  const sender = message?.senderUid;
  const text = nonBlank(message?.text);
  if (typeof sender !== "string" || !text) return;

  const chat = await getFirestore().collection("direct_chats").doc(chatId).get();
  const members: unknown = chat.get("memberUids");
  if (!Array.isArray(members) || !members.includes(sender)) return;
  const recipients = [
    ...new Set(
      members.filter(
        (uid): uid is string => typeof uid === "string" && uid.length > 0 && uid !== sender,
      ),
    ),
  ];
  if (recipients.length === 0) return;

  const notification: NotificationMessage = {
    title: (await textOf(`users/${sender}`, "displayName")) ?? UNNAMED_LEADER,
    body: preview(text),
    data: { kind: "message", route: "chat", chatId },
  };
  const results = await Promise.allSettled(recipients.map((uid) => sendToUser(uid, notification)));
  results.forEach((result, i) => {
    if (result.status === "rejected") {
      logger.warn("notifyChatMessage: a member didn't get the message", {
        uid: recipients[i],
        chatId,
        error: String(result.reason),
      });
    }
  });
}

export const notifyChatMessage = onDocumentCreated(
  "direct_chats/{chatId}/messages/{messageId}",
  async (event) => {
    await sendChatMessage(event.params.chatId, event.data?.data());
  },
);
