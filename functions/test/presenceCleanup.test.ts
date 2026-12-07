// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>

import { randomUUID } from "node:crypto";
import { DocumentReference, getFirestore, Query, Timestamp } from "firebase-admin/firestore";
import {
  endEndedPresences,
  cleanUpEndedPresences,
  PRESENCE_CLEANUP_REGION,
  PRESENCE_CLEANUP_SCHEDULE,
} from "../src/presenceCleanup";
import { REMINDER_REGION } from "../src/chatClosing";
import { initTestApp } from "./fixtures";

const MINUTE_MS = 60 * 1000;

/** The time the cleanups run at; the explorers' presences are set around it. */
const NOW = new Date(Date.UTC(2100, 0, 1));

const presences = () => getFirestore().collection("explorer_presence");

/** A presence of a new explorer, available until [availableUntil]; returns the explorer's uid. */
async function presenceUntil(availableUntil: Date): Promise<string> {
  const uid = randomUUID();
  await presences()
    .doc(uid)
    .set({
      location: { latitude: 46.5191, longitude: 6.5668 },
      availableUntil: Timestamp.fromDate(availableUntil),
      updatedAt: Timestamp.fromDate(availableUntil),
    });
  return uid;
}

async function exists(uid: string): Promise<boolean> {
  return (await presences().doc(uid).get()).exists;
}

beforeAll(() => {
  initTestApp();
});

// No other test file uses the collection, so each test starts with it empty and counts its own
beforeEach(async () => {
  await getFirestore().recursiveDelete(presences());
});

describe("endEndedPresences", () => {
  it("deletes a presence that has ended", async () => {
    const now = NOW;
    const uid = await presenceUntil(new Date(now.getTime() - MINUTE_MS));

    await endEndedPresences(now);

    expect(await exists(uid)).toBe(false);
  });

  it("deletes a presence that ends exactly now, as the rules stop showing it then", async () => {
    const now = NOW;
    const uid = await presenceUntil(now);

    await endEndedPresences(now);

    expect(await exists(uid)).toBe(false);
  });

  it("keeps a presence that is still available, with what it stored", async () => {
    const now = NOW;
    const until = new Date(now.getTime() + MINUTE_MS);
    const uid = await presenceUntil(until);

    await endEndedPresences(now);

    const kept = await presences().doc(uid).get();
    expect(kept.get("availableUntil")).toEqual(Timestamp.fromDate(until));
    expect(kept.get("location")).toMatchObject({ latitude: 46.5191, longitude: 6.5668 });
  });

  it("deletes only the ended ones among several, and says how many", async () => {
    const now = NOW;
    const ended = [
      await presenceUntil(new Date(now.getTime() - 3 * 60 * MINUTE_MS)),
      await presenceUntil(new Date(now.getTime() - MINUTE_MS)),
    ];
    const available = await presenceUntil(new Date(now.getTime() + MINUTE_MS));

    const deleted = await endEndedPresences(now);

    expect(deleted).toBe(2);
    expect(await Promise.all(ended.map(exists))).toEqual([false, false]);
    expect(await exists(available)).toBe(true);
  });

  it("deletes them all when there are more than a batch", async () => {
    const now = NOW;
    const ended = await Promise.all(
      [1, 2, 3, 4, 5].map((minutes) => presenceUntil(new Date(now.getTime() - minutes * MINUTE_MS))),
    );

    const deleted = await endEndedPresences(now, 2);

    expect(deleted).toBe(5);
    expect(await Promise.all(ended.map(exists))).toEqual([false, false, false, false, false]);
  });

  it("deletes nothing when no presence has ended", async () => {
    const now = NOW;
    const uid = await presenceUntil(new Date(now.getTime() + MINUTE_MS));

    expect(await endEndedPresences(now)).toBe(0);
    expect(await exists(uid)).toBe(true);
  });

  it("keeps an explorer who showed themselves again while it ran", async () => {
    const now = NOW;
    const uid = await presenceUntil(new Date(now.getTime() - MINUTE_MS));
    const again = Timestamp.fromDate(new Date(now.getTime() + 30 * MINUTE_MS));
    // The explorer shows again after the cleanup has read the ended presence, before it deletes it
    const read = Query.prototype.get;
    const spy = jest.spyOn(Query.prototype, "get").mockImplementationOnce(async function (
      this: Query,
    ) {
      const snapshot = await read.call(this);
      await presences().doc(uid).update({ availableUntil: again });
      return snapshot;
    });

    const deleted = await endEndedPresences(now);
    spy.mockRestore();

    expect(deleted).toBe(0);
    expect((await presences().doc(uid).get()).get("availableUntil")).toEqual(again);
  });

  it("doesn't count an explorer who hid while it ran", async () => {
    const now = NOW;
    const uid = await presenceUntil(new Date(now.getTime() - MINUTE_MS));
    const read = Query.prototype.get;
    const spy = jest.spyOn(Query.prototype, "get").mockImplementationOnce(async function (
      this: Query,
    ) {
      const snapshot = await read.call(this);
      await presences().doc(uid).delete();
      return snapshot;
    });

    const deleted = await endEndedPresences(now);
    spy.mockRestore();

    expect(deleted).toBe(0);
  });

  // The emulator answers a precondition on a missing document with FAILED_PRECONDITION; Firestore
  // itself may answer NOT_FOUND, which must end the same way
  it("doesn't count a presence Firestore reports as already gone", async () => {
    const now = NOW;
    await presenceUntil(new Date(now.getTime() - MINUTE_MS));
    const spy = jest
      .spyOn(DocumentReference.prototype, "delete")
      .mockRejectedValueOnce(Object.assign(new Error("not found"), { code: 5 }));

    const deleted = await endEndedPresences(now);
    spy.mockRestore();

    expect(deleted).toBe(0);
  });

  it("fails when a presence can't be deleted for any other reason", async () => {
    const now = NOW;
    await presenceUntil(new Date(now.getTime() - MINUTE_MS));
    const spy = jest
      .spyOn(DocumentReference.prototype, "delete")
      .mockRejectedValueOnce(Object.assign(new Error("unavailable"), { code: 14 }));

    await expect(endEndedPresences(now)).rejects.toThrow("unavailable");
    spy.mockRestore();
  });
});

describe("cleanUpEndedPresences", () => {
  it(`runs ${PRESENCE_CLEANUP_SCHEDULE}, in ${PRESENCE_CLEANUP_REGION} with the other functions`, () => {
    expect(cleanUpEndedPresences.__endpoint.scheduleTrigger).toMatchObject({
      schedule: PRESENCE_CLEANUP_SCHEDULE,
    });
    expect(cleanUpEndedPresences.__endpoint.region).toEqual([PRESENCE_CLEANUP_REGION]);
    expect(PRESENCE_CLEANUP_REGION).toBe(REMINDER_REGION);
  });

  it("deletes the presences that have ended by the time it runs", async () => {
    // Real time here, since the schedule passes none
    const uid = await presenceUntil(new Date(Date.now() - MINUTE_MS));

    await cleanUpEndedPresences.run({ scheduleTime: new Date().toISOString() });

    expect(await exists(uid)).toBe(false);
  });
});
