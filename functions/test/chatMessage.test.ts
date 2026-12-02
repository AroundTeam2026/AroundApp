// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>

import { randomUUID } from "node:crypto";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { getFirestore } from "firebase-admin/firestore";
import { logger } from "firebase-functions";
import { NotificationMessage, sendToUser, UNNAMED_LEADER } from "../src/notify";
import { notifyChatMessage, preview, PREVIEW_LENGTH, sendChatMessage } from "../src/chatMessage";
import { BLANK_NAME, EXPLORER, initTestApp, LEADER } from "./fixtures";

// The sending itself is sendToUser's, tested in notify.test.ts; the shared helpers stay real
jest.mock("../src/notify", () => ({
  ...jest.requireActual("../src/notify"),
  sendToUser: jest.fn(),
}));

const sent = jest.mocked(sendToUser);

/** The explorer who writes, named [LEADER], and the one who should hear about it. */
const SENDER = "sender-1";
const OTHER = EXPLORER;
const TEXT = "I'm at the café, by the window";

beforeAll(initTestApp);

beforeEach(() => {
  sent.mockReset();
  sent.mockResolvedValue(undefined);
});

afterEach(() => jest.restoreAllMocks());

/** A chat of its own between [memberUids], with [SENDER] named [senderName]; returns its id. */
async function chatOf(memberUids: unknown, senderName: string | null = LEADER): Promise<string> {
  const db = getFirestore();
  const chatId = randomUUID();
  await Promise.all([
    // Firestore refuses an undefined field, so a chat without members has none
    db
      .collection("direct_chats")
      .doc(chatId)
      .set(memberUids === undefined ? {} : { memberUids }),
    db
      .collection("users")
      .doc(SENDER)
      .set(senderName === null ? {} : { displayName: senderName }),
  ]);
  return chatId;
}

/** A message from [SENDER], as the app writes it. */
function message(text: string = TEXT, senderUid: string = SENDER) {
  return { senderUid, text, sentAt: new Date() };
}

function expectSent(uid: string, title: string, body: string, chatId: string) {
  expect(sent).toHaveBeenCalledTimes(1);
  expect(sent).toHaveBeenCalledWith(uid, {
    title,
    body,
    data: { kind: "message", route: "chat", chatId },
  } satisfies NotificationMessage);
}

describe("notifyChatMessage", () => {
  it("tells the other explorer, not the sender, with the sender's name and the message", async () => {
    const chatId = await chatOf([SENDER, OTHER]);

    await sendChatMessage(chatId, message());

    expectSent(OTHER, LEADER, TEXT, chatId);
  });

  it("passes the created message and its chat's id through", async () => {
    const chatId = await chatOf([SENDER, OTHER]);

    await notifyChatMessage.run({
      params: { chatId, messageId: "message-1" },
      data: { data: () => message() },
    } as unknown as Parameters<typeof notifyChatMessage.run>[0]);

    expectSent(OTHER, LEADER, TEXT, chatId);
  });

  it("never cuts apart a character made of several code points", async () => {
    const chatId = await chatOf([SENDER, OTHER]);
    // 👨‍👩‍👧 is five code points (three people and two joiners) but one character to read
    const family = "👨‍👩‍👧";
    const long = "a".repeat(PREVIEW_LENGTH - 2) + family.repeat(5);

    await sendChatMessage(chatId, message(long));

    expectSent(OTHER, LEADER, `${"a".repeat(PREVIEW_LENGTH - 2)}${family}…`, chatId);
  });

  it("cuts a long message, without splitting a character", async () => {
    const chatId = await chatOf([SENDER, OTHER]);
    // An emoji is two UTF-16 units: cutting by units would leave half of one at the end
    const long = "🦊".repeat(PREVIEW_LENGTH + 10);

    await sendChatMessage(chatId, message(long));

    const body = `${"🦊".repeat(PREVIEW_LENGTH - 1)}…`;
    expectSent(OTHER, LEADER, body, chatId);
    expect(Array.from(body)).toHaveLength(PREVIEW_LENGTH);
  });

  it.each([null, BLANK_NAME])("calls a sender named %p an explorer", async (name) => {
    const chatId = await chatOf([SENDER, OTHER], name);

    await sendChatMessage(chatId, message());

    expectSent(OTHER, UNNAMED_LEADER, TEXT, chatId);
  });

  it.each([
    ["a sender who isn't a member", [OTHER, "someone-else"]],
    ["a chat with only the sender", [SENDER]],
    ["a chat without members", undefined],
  ])("notifies nobody for %s", async (_, members) => {
    const chatId = await chatOf(members);

    await sendChatMessage(chatId, message());

    expect(sent).not.toHaveBeenCalled();
  });

  it("notifies nobody for a chat that doesn't exist, or a message without text or sender", async () => {
    const chatId = await chatOf([SENDER, OTHER]);

    await sendChatMessage(randomUUID(), message());
    await sendChatMessage(chatId, message(BLANK_NAME));
    await sendChatMessage(chatId, { text: TEXT });
    await sendChatMessage(chatId, undefined);

    expect(sent).not.toHaveBeenCalled();
  });

  it("logs whose send failed, without failing the trigger", async () => {
    const chatId = await chatOf([SENDER, OTHER]);
    const warn = jest.spyOn(logger, "warn").mockImplementation(() => undefined);
    sent.mockRejectedValue(new Error("FCM unavailable"));

    await sendChatMessage(chatId, message());

    expect(warn).toHaveBeenCalledTimes(1);
    expect(warn).toHaveBeenCalledWith(
      expect.any(String),
      expect.objectContaining({ uid: OTHER, chatId }),
    );
  });

  it("keeps a short message as it is, trimmed", () => {
    expect(preview(`  ${TEXT}  `)).toBe(TEXT);
    expect(Array.from(preview("a".repeat(PREVIEW_LENGTH)))).toHaveLength(PREVIEW_LENGTH);
  });

  it("runs on new messages of a chat, where the rules let the app write them", () => {
    const document = "direct_chats/{chatId}/direct_messages/{messageId}";
    expect(notifyChatMessage.__endpoint.eventTrigger).toMatchObject({
      eventType: "google.cloud.firestore.document.v1.created",
      eventFilterPathPatterns: { document },
    });
    // The app can only write where the rules match, so renaming the collection on one side
    // alone fails here instead of silencing the notifications (#814)
    const rules = readFileSync(join(__dirname, "..", "..", "firestore.rules"), "utf8");
    expect(rules).toContain(`match /${document} {`);
  });
});
