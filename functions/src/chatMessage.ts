// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>

import { DocumentData, getFirestore } from "firebase-admin/firestore";
import { onDocumentCreated } from "firebase-functions/v2/firestore";
import { NotificationMessage, nonBlank, textOf, UNNAMED_LEADER } from "./notify";
import { sendToMembers } from "./party";

/** How many characters of a message its notification shows; the chat has the rest. */
export const PREVIEW_LENGTH = 140;

/** Splits text into the characters a reader sees, however many code points each is made of. */
const GRAPHEMES = new Intl.Segmenter(undefined, { granularity: "grapheme" });

/**
 * [text] as its notification shows it: cut to [PREVIEW_LENGTH] characters with an ellipsis when
 * longer. It counts the characters a reader sees (grapheme clusters), so a character made of
 * several code points, such as 👨‍👩‍👧, a flag or an emoji with a skin tone, is never cut apart.
 */
export function preview(text: string): string {
  const characters = Array.from(GRAPHEMES.segment(text.trim()), (s) => s.segment);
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
 * Every other member is tried, through [sendToMembers]: a failed send is logged with whose it was
 * and the chat.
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
  // #722's schema: exactly the two explorers, so the other one
  const recipients = members.filter((uid) => uid !== sender);
  if (recipients.length === 0) return;

  const notification: NotificationMessage = {
    title: (await textOf(`users/${sender}`, "displayName")) ?? UNNAMED_LEADER,
    body: preview(text),
    data: { kind: "message", route: "chat", chatId },
  };
  await sendToMembers("notifyChatMessage", recipients, notification);
}

// `direct_messages`, not `messages`, as the app writes them (#757), so their TTL policy can't reach
// the party and venue chat's `messages` (#814)
export const notifyChatMessage = onDocumentCreated(
  "direct_chats/{chatId}/direct_messages/{messageId}",
  async (event) => {
    await sendChatMessage(event.params.chatId, event.data?.data());
  },
);
