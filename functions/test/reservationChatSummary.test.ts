// Co-authored-by: OpenAI Codex <noreply@openai.com>

import { randomUUID } from "node:crypto";
import { DocumentSnapshot, getFirestore, Timestamp } from "firebase-admin/firestore";
import { APPROVED, CANCELLED, PENDING } from "../src/notify";
import { closeReservationChat } from "../src/reservationChatClosing";
import { updateReservationChatSummary } from "../src/reservationChatSummary";
import { EXPLORER, initTestApp, seedReservation, VENUE } from "./fixtures";

const APPROVED_AT = new Timestamp(1_800_000_000, 123_456_000);
const FIRST_SENT_AT = new Timestamp(APPROVED_AT.seconds + 1, 1_000);
const TEXT = "We are at the entrance";

beforeAll(initTestApp);

/** Uses the shared reservation fixture, adding only the approval needed to open its chat. */
async function approvedReservation(): Promise<string> {
  const id = await seedReservation(1);
  await getFirestore().doc(`reservations/${id}`).update({
    status: APPROVED,
    approvedAt: APPROVED_AT,
  });
  return id;
}

/** Persists a real message, then delivers its snapshot as a Firestore creation event. */
async function deliverMessage(
  reservationId: string,
  sentAt = FIRST_SENT_AT,
  text = TEXT,
  senderUid = EXPLORER,
): Promise<void> {
  const ref = getFirestore().collection(`chats/${reservationId}/messages`).doc();
  await ref.set({
    text, senderUid, senderRole: senderUid === VENUE ? "VENUE" : "EXPLORER", sentAt,
  });
  await updateReservationChatSummary.run({
    params: { reservationId, messageId: ref.id },
    data: await ref.get(),
  } as unknown as Parameters<typeof updateReservationChatSummary.run>[0]);
}

async function summaryOf(id: string) {
  return (await getFirestore().doc(`chats/${id}`).get()).data();
}

/** Runs the actual cancellation handler against emulator snapshots, including their updateTime. */
async function deliverChange(before: DocumentSnapshot, after: DocumentSnapshot): Promise<void> {
  await closeReservationChat.run({
    params: { reservationId: after.id },
    data: { before, after },
  } as unknown as Parameters<typeof closeReservationChat.run>[0]);
}

describe("updateReservationChatSummary", () => {
  it("creates all summary fields from the message and reservation, expiring 24h after approval", async () => {
    const id = await approvedReservation();

    await deliverMessage(id);

    expect(await summaryOf(id)).toEqual({
      venueId: VENUE,
      lastMessageText: TEXT,
      lastSenderUid: EXPLORER,
      lastMessageAt: FIRST_SENT_AT,
      // Independent expectation: approval sub-millisecond precision survives the conversion.
      closesAt: new Timestamp(1_800_086_400, 123_456_000),
    });
  });

  it("updates the preview for a newer venue message even within the same millisecond", async () => {
    const id = await approvedReservation();
    await deliverMessage(id);
    const original = await summaryOf(id);
    const next = new Timestamp(FIRST_SENT_AT.seconds, FIRST_SENT_AT.nanoseconds + 1_000);

    await deliverMessage(id, next, "Come inside", VENUE);

    expect(await summaryOf(id)).toEqual({
      ...original,
      lastMessageText: "Come inside",
      lastSenderUid: VENUE,
      lastMessageAt: next,
    });
  });

  it("does not replace the latest preview when events arrive backwards or are redelivered", async () => {
    const id = await approvedReservation();
    const newer = new Timestamp(FIRST_SENT_AT.seconds + 1, 0);
    await deliverMessage(id, newer, "Latest", VENUE);
    const original = await summaryOf(id);

    await deliverMessage(id);
    await deliverMessage(id, newer, "Latest", VENUE);

    expect(await summaryOf(id)).toEqual(original);
  });

  it("keeps the newest preview when two message handlers run concurrently", async () => {
    const id = await approvedReservation();
    const newer = new Timestamp(FIRST_SENT_AT.seconds + 1, 0);

    await Promise.all([deliverMessage(id), deliverMessage(id, newer, "Newest", VENUE)]);

    expect(await summaryOf(id)).toMatchObject({ lastMessageText: "Newest", lastMessageAt: newer });
  });

  it("does not create a summary for a nonexistent reservation", async () => {
    const id = randomUUID();

    await deliverMessage(id);

    expect(await summaryOf(id)).toBeUndefined();
  });

  it.each([
    { status: PENDING, approvedAt: APPROVED_AT },
    { status: CANCELLED, approvedAt: APPROVED_AT },
    { status: APPROVED },
    { status: APPROVED, approvedAt: "legacy-invalid-date" },
  ])("leaves reservations without a chat alone: %p", async (fields) => {
    const id = await seedReservation(1);
    await getFirestore().doc(`reservations/${id}`).update(fields);

    await deliverMessage(id);

    expect(await summaryOf(id)).toBeUndefined();
  });

  it.each([undefined, { sentAt: "not a timestamp" }])("ignores an incomplete event: %p", async (data) => {
    const id = await approvedReservation();

    await updateReservationChatSummary.run({
      params: { reservationId: id, messageId: "missing" },
      data: data ? { data: () => data } : undefined,
    } as unknown as Parameters<typeof updateReservationChatSummary.run>[0]);

    expect(await summaryOf(id)).toBeUndefined();
  });
});

describe("closeReservationChat", () => {
  it("closes at the cancellation's server time, preserves the preview and tolerates redelivery", async () => {
    const id = await approvedReservation();
    await deliverMessage(id);
    const original = await summaryOf(id);
    const ref = getFirestore().doc(`reservations/${id}`);
    const before = await ref.get();
    await ref.update({ status: CANCELLED });
    const cancelled = await ref.get();
    // Another update before the handler runs must not move the cancellation time forward.
    await ref.update({ joinedCount: 0 });

    await deliverChange(before, cancelled);
    await deliverChange(before, cancelled);
    // A delayed message handler cannot undo the cancellation either.
    await deliverMessage(id, new Timestamp(FIRST_SENT_AT.seconds + 2, 0), "Delayed");

    expect(await summaryOf(id)).toEqual({ ...original, closesAt: cancelled.updateTime });
    const open = await getFirestore()
      .collection("chats")
      .where("venueId", "==", VENUE)
      .where("closesAt", ">", cancelled.updateTime!)
      .get();
    expect(open.docs.map((doc) => doc.id)).not.toContain(id);
  });

  it("creates no empty summary when cancellation runs before the first message handler", async () => {
    const id = await approvedReservation();
    const ref = getFirestore().doc(`reservations/${id}`);
    const before = await ref.get();
    await ref.update({ status: CANCELLED });

    await deliverChange(before, await ref.get());
    await deliverMessage(id);

    expect(await summaryOf(id)).toBeUndefined();
  });

  it.each([
    [PENDING, APPROVED],
    [APPROVED, APPROVED],
    [CANCELLED, CANCELLED],
  ])("ignores %s to %s updates", async (beforeStatus, afterStatus) => {
    const id = await approvedReservation();
    await deliverMessage(id);
    const original = await summaryOf(id);
    const ref = getFirestore().doc(`reservations/${id}`);
    await ref.update({ status: beforeStatus });
    const before = await ref.get();
    await ref.update({ status: afterStatus });

    await deliverChange(before, await ref.get());

    expect(await summaryOf(id)).toEqual(original);
  });

  it("ignores an event without snapshots", async () => {
    await expect(
      closeReservationChat.run({
        params: { reservationId: randomUUID() },
      } as unknown as Parameters<typeof closeReservationChat.run>[0]),
    ).resolves.toBeUndefined();
  });
});

it.each([
  [updateReservationChatSummary, "created", "chats/{reservationId}/messages/{messageId}"],
  [closeReservationChat, "updated", "reservations/{reservationId}"],
])("registers the correct trigger, region and retries", (trigger, type, document) => {
  expect(trigger.__endpoint.region).toEqual(["europe-west1"]);
  expect(trigger.__endpoint.eventTrigger).toMatchObject({
    eventType: `google.cloud.firestore.document.v1.${type}`,
    eventFilterPathPatterns: { document },
    retry: true,
  });
});
