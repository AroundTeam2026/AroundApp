// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>

import { randomUUID } from "node:crypto";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { NotificationMessage, REGION, sendToUser, UNNAMED_LEADER } from "../src/notify";
import {
  CLOSING_REMINDER,
  notifyChatClosing,
  remindClosingChats,
  REMINDER_LEAD_MS,
  REMINDER_SCHEDULE,
  REMINDERS,
} from "../src/chatClosing";
import { EXPLORER, initTestApp, LEADER } from "./fixtures";

// The sending itself is sendToUser's, tested in notify.test.ts; the shared helpers stay real
jest.mock("../src/notify", () => ({
  ...jest.requireActual("../src/notify"),
  sendToUser: jest.fn(),
}));

const sent = jest.mocked(sendToUser);

/** The two explorers of a chat: [LEADER] is the first one's name, the second has none. */
const NAMED = "named-1";
const UNNAMED = EXPLORER;
const MINUTE_MS = 60 * 1000;

/**
 * A time of its own for each test, a year apart, so a test's query never finds another test's
 * chats on the shared emulator.
 */
let nextNow = Date.UTC(2100, 0, 1);
function uniqueNow(): Date {
  nextNow += 365 * 24 * 60 * MINUTE_MS;
  return new Date(nextNow);
}

beforeAll(async () => {
  initTestApp();
  const users = getFirestore().collection("users");
  await Promise.all([users.doc(NAMED).set({ displayName: LEADER }), users.doc(UNNAMED).set({})]);
});

beforeEach(() => {
  sent.mockReset();
  sent.mockResolvedValue(undefined);
});

/** A chat of its own between [memberUids], closing at [closesAt]; returns its id. */
async function chatClosingAt(closesAt: Date, memberUids: unknown = [NAMED, UNNAMED]) {
  const chatId = randomUUID();
  await getFirestore()
    .collection("direct_chats")
    .doc(chatId)
    .set({ memberUids, closesAt: Timestamp.fromDate(closesAt) });
  return chatId;
}

function reminder(title: string, chatId: string): NotificationMessage {
  return { title, body: CLOSING_REMINDER, data: { kind: "message", route: "chat", chatId } };
}

describe("remindClosingChats", () => {
  it("reminds both explorers of a chat closing within the hour, each under the other's name", async () => {
    const now = uniqueNow();
    const chatId = await chatClosingAt(new Date(now.getTime() + 50 * MINUTE_MS));

    await remindClosingChats(now);

    expect(sent).toHaveBeenCalledTimes(2);
    // The unnamed explorer hears about the named one, and the named one about "An explorer"
    expect(sent).toHaveBeenCalledWith(UNNAMED, reminder(LEADER, chatId));
    expect(sent).toHaveBeenCalledWith(NAMED, reminder(UNNAMED_LEADER, chatId));
  });

  it("reminds a chat closing exactly an hour from now", async () => {
    const now = uniqueNow();
    await chatClosingAt(new Date(now.getTime() + REMINDER_LEAD_MS));

    await remindClosingChats(now);

    expect(sent).toHaveBeenCalledTimes(2);
  });

  it("leaves out a chat closing later than an hour from now, or already closed", async () => {
    const now = uniqueNow();
    await chatClosingAt(new Date(now.getTime() + REMINDER_LEAD_MS + MINUTE_MS));
    await chatClosingAt(now);
    await chatClosingAt(new Date(now.getTime() - MINUTE_MS));

    await remindClosingChats(now);

    expect(sent).not.toHaveBeenCalled();
  });

  it("reminds a chat once, however many runs find it", async () => {
    const now = uniqueNow();
    await chatClosingAt(new Date(now.getTime() + 50 * MINUTE_MS));

    await remindClosingChats(now);
    await remindClosingChats(new Date(now.getTime() + 10 * MINUTE_MS));

    expect(sent).toHaveBeenCalledTimes(2);
  });

  it("reminds a chat once when two runs overlap", async () => {
    const now = uniqueNow();
    await chatClosingAt(new Date(now.getTime() + 50 * MINUTE_MS));

    // The losing transaction reads the winner's record and sends nothing
    await Promise.all([remindClosingChats(now), remindClosingChats(now)]);

    expect(sent).toHaveBeenCalledTimes(2);
  });

  it("reminds a reopened chat again, for its new closing time", async () => {
    const now = uniqueNow();
    const chatId = await chatClosingAt(new Date(now.getTime() + 50 * MINUTE_MS));
    await remindClosingChats(now);
    sent.mockClear();

    // Reopened a day later with a new closesAt, as DirectChatRepositoryFirestore.startChat does
    const reopened = new Date(now.getTime() + 24 * 60 * MINUTE_MS);
    await getFirestore()
      .collection("direct_chats")
      .doc(chatId)
      .update({ closesAt: Timestamp.fromDate(new Date(reopened.getTime() + 50 * MINUTE_MS)) });
    await remindClosingChats(reopened);

    expect(sent).toHaveBeenCalledTimes(2);
    const record = await getFirestore().collection(REMINDERS).doc(chatId).get();
    expect(record.get("closesAt")).toEqual(
      Timestamp.fromDate(new Date(reopened.getTime() + 50 * MINUTE_MS)),
    );
  });

  it("leaves out a chat whose members aren't two explorers", async () => {
    const now = uniqueNow();
    const closesAt = new Date(now.getTime() + 50 * MINUTE_MS);
    await chatClosingAt(closesAt, [NAMED]);
    await chatClosingAt(closesAt, "not-a-list");

    await remindClosingChats(now);

    expect(sent).not.toHaveBeenCalled();
  });
});

describe("notifyChatClosing", () => {
  it(`runs ${REMINDER_SCHEDULE}, in ${REGION} with the other functions`, () => {
    expect(notifyChatClosing.__endpoint.scheduleTrigger).toMatchObject({
      schedule: REMINDER_SCHEDULE,
    });
    expect(notifyChatClosing.__endpoint.region).toEqual([REGION]);
  });

  it("reminds the chats closing within the hour of the time it runs", async () => {
    // Real time here, since the schedule passes none: a chat closing 30 minutes from now
    const chatId = await chatClosingAt(new Date(Date.now() + 30 * MINUTE_MS));

    await notifyChatClosing.run({ scheduleTime: new Date().toISOString() });

    expect(sent).toHaveBeenCalledWith(UNNAMED, reminder(LEADER, chatId));
  });
});
