// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>

import { randomUUID } from "node:crypto";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { getFirestore } from "firebase-admin/firestore";
import { logger } from "firebase-functions";
import { PREVIEW_LENGTH } from "../src/chatMessage";
import { NotificationMessage, sendToUser, UNNAMED_LEADER } from "../src/notify";
import { UNNAMED_VENUE } from "../src/proofAnswered";
import {
  notifyReservationChatMessage,
  RESERVATION_CHAT_MESSAGES,
  sendReservationChatMessage,
} from "../src/reservationChat";
import {
  BLANK_NAME,
  initTestApp,
  JOINED,
  LEADER,
  membership,
  VENUE_NAME,
  WITHDRAWN,
} from "./fixtures";

// The sending itself is sendToUser's, tested in notify.test.ts; the shared helpers stay real
jest.mock("../src/notify", () => ({
  ...jest.requireActual("../src/notify"),
  sendToUser: jest.fn(),
}));

const sent = jest.mocked(sendToUser);

const TEXT = "We're running 10 minutes late, sorry!";

beforeAll(initTestApp);

beforeEach(() => {
  sent.mockReset();
  sent.mockResolvedValue(undefined);
});

afterEach(() => jest.restoreAllMocks());

/** The people of one reservation's chat: two joined members, one who withdrew, and the venue. */
interface Chat {
  reservationId: string;
  venueId: string;
  /** A joined member, named [LEADER] unless said otherwise: the one who writes. */
  sender: string;
  /** The other joined member. */
  other: string;
  /** A member who withdrew from the party. */
  left: string;
}

/**
 * Stores a reservation of its own, with ids of its own so no other test sees it: its venue named
 * [venueName], and the memberships of [Chat]. A null name stores the document without one.
 */
async function seedChat(
  senderName: string | null = LEADER,
  venueName: string | null = VENUE_NAME,
): Promise<Chat> {
  const id = randomUUID();
  const chat: Chat = {
    reservationId: id,
    venueId: `venue-${id}`,
    sender: `sender-${id}`,
    other: `other-${id}`,
    left: `left-${id}`,
  };
  const db = getFirestore();
  await Promise.all([
    db.collection("reservations").doc(id).set({ venueId: chat.venueId, status: "APPROVED" }),
    db
      .collection("venues")
      .doc(chat.venueId)
      .set(venueName === null ? {} : { name: venueName }),
    db
      .collection("users")
      .doc(chat.sender)
      .set(senderName === null ? {} : { displayName: senderName }),
    membership(id, chat.sender, JOINED),
    membership(id, chat.other, JOINED),
    membership(id, chat.left, WITHDRAWN),
  ]);
  return chat;
}

/** A message from [senderUid], as the app will write it (#866). */
function message(senderUid: string, text: string = TEXT, senderRole: string = "EXPLORER") {
  return { senderUid, senderRole, text, sentAt: new Date() };
}

/** Expects [title] and [body] sent once to each of [uids] and to nobody else. */
function expectSentTo(uids: string[], title: string, body: string, reservationId: string) {
  expect(sent).toHaveBeenCalledTimes(uids.length);
  for (const uid of uids) {
    expect(sent).toHaveBeenCalledWith(uid, {
      title,
      body,
      data: { kind: "message", route: "chat", chatId: reservationId, reservationId },
    } satisfies NotificationMessage);
  }
}

describe("notifyReservationChatMessage", () => {
  it("tells the other joined member and the venue, under the explorer's name", async () => {
    const chat = await seedChat();

    await sendReservationChatMessage(chat.reservationId, message(chat.sender));

    expectSentTo([chat.other, chat.venueId], LEADER, TEXT, chat.reservationId);
    expect(sent).not.toHaveBeenCalledWith(chat.sender, expect.anything());
    expect(sent).not.toHaveBeenCalledWith(chat.left, expect.anything());
  });

  it("tells every joined member when the venue writes, under the venue's name", async () => {
    const chat = await seedChat();

    await sendReservationChatMessage(chat.reservationId, message(chat.venueId, TEXT, "VENUE"));

    expectSentTo([chat.sender, chat.other], VENUE_NAME, TEXT, chat.reservationId);
  });

  it.each([null, BLANK_NAME])("calls an explorer named %p an explorer", async (name) => {
    const chat = await seedChat(name);

    await sendReservationChatMessage(chat.reservationId, message(chat.sender));

    expectSentTo([chat.other, chat.venueId], UNNAMED_LEADER, TEXT, chat.reservationId);
  });

  it.each([null, BLANK_NAME])("calls a venue named %p the venue", async (name) => {
    const chat = await seedChat(LEADER, name);

    await sendReservationChatMessage(chat.reservationId, message(chat.venueId, TEXT, "VENUE"));

    expectSentTo([chat.sender, chat.other], UNNAMED_VENUE, TEXT, chat.reservationId);
  });

  it("cuts a long message as the explorers' chat does", async () => {
    const chat = await seedChat();

    await sendReservationChatMessage(
      chat.reservationId,
      message(chat.sender, "a".repeat(PREVIEW_LENGTH + 20)),
    );

    const body = `${"a".repeat(PREVIEW_LENGTH - 1)}…`;
    expectSentTo([chat.other, chat.venueId], LEADER, body, chat.reservationId);
  });

  it.each([
    ["a member who withdrew", (chat: Chat) => message(chat.left)],
    ["someone outside the party", () => message("stranger")],
    ["a blank text", (chat: Chat) => message(chat.sender, BLANK_NAME)],
    ["no sender", () => ({ text: TEXT })],
    ["no message", () => undefined],
  ])("notifies nobody for a message from %s", async (_, of) => {
    const chat = await seedChat();

    await sendReservationChatMessage(chat.reservationId, of(chat));

    expect(sent).not.toHaveBeenCalled();
  });

  it("notifies nobody for a reservation that doesn't exist", async () => {
    const chat = await seedChat();

    await sendReservationChatMessage(randomUUID(), message(chat.sender));

    expect(sent).not.toHaveBeenCalled();
  });

  it("notifies nobody when the venue writes to a party that has left", async () => {
    const chat = await seedChat();
    await Promise.all([
      membership(chat.reservationId, chat.sender, WITHDRAWN),
      membership(chat.reservationId, chat.other, WITHDRAWN),
    ]);

    await sendReservationChatMessage(chat.reservationId, message(chat.venueId, TEXT, "VENUE"));

    expect(sent).not.toHaveBeenCalled();
  });

  it("logs whose send failed, without failing the trigger", async () => {
    const chat = await seedChat();
    const warn = jest.spyOn(logger, "warn").mockImplementation(() => undefined);
    sent.mockRejectedValue(new Error("FCM unavailable"));

    await sendReservationChatMessage(chat.reservationId, message(chat.sender));

    expect(warn).toHaveBeenCalledTimes(2);
    for (const uid of [chat.other, chat.venueId]) {
      expect(warn).toHaveBeenCalledWith(
        expect.any(String),
        expect.objectContaining({ uid, reservationId: chat.reservationId }),
      );
    }
  });

  it("passes the created message and its reservation's id through", async () => {
    const chat = await seedChat();

    await notifyReservationChatMessage.run({
      params: { reservationId: chat.reservationId, messageId: "message-1" },
      data: { data: () => message(chat.sender) },
    } as unknown as Parameters<typeof notifyReservationChatMessage.run>[0]);

    expectSentTo([chat.other, chat.venueId], LEADER, TEXT, chat.reservationId);
  });

  it("runs on new messages of a reservation's chat, where the schema keeps them", () => {
    expect(notifyReservationChatMessage.__endpoint.eventTrigger).toMatchObject({
      eventType: "google.cloud.firestore.document.v1.created",
      eventFilterPathPatterns: { document: RESERVATION_CHAT_MESSAGES },
    });
    // The rules for this path come with #867; until then the schema is where the app's side of
    // the path is written down, so renaming it on one side alone fails here (#814)
    const schemaPath = join(__dirname, "..", "..", "docs", "firestore-schema.md");
    const schema = readFileSync(schemaPath, "utf8");
    expect(schema).toContain(`\`${RESERVATION_CHAT_MESSAGES}\``);
  });
});
