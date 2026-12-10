<!-- Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com> -->

# The hard parts

The parts of Around that newcomers, human or agent, get wrong most often, and why they work the way they do. Part of [#878](https://github.com/AroundTeam2026/AroundApp/issues/878).

1. [The Firestore rules, and how they're tested](#1-the-firestore-rules-and-how-theyre-tested)
2. [The Cloud Functions, and their manual deploy](#2-the-cloud-functions-and-their-manual-deploy)
3. [How chats close: `closesAt` and the TTL policies](#3-how-chats-close-closesat-and-the-ttl-policies)

Code links point to `main` at [`f066045e`][snapshot], so their line numbers hold. The commands live in the [README][readme], and this page links to them instead of copying them. The [development workflow](https://github.com/AroundTeam2026/AroundApp/wiki/Development-workflow) covers the steps around a change, and [`docs/firestore-schema.md`][schema] covers every collection field by field.

## 1. The Firestore rules, and how they're tested

There is no backend in front of Firestore: the app writes to the database directly, so [`firestore.rules`][rules] is the only thing that stops a modified app. Anything they don't allow is denied, and every write is checked against the schema: only its fields, the required ones present, with their types and limits ([header][rules-header]).

### What makes them hard

- **Rules can't count or query.** They read single documents with `get`, so anything that needs a count is kept on a document. A reservation keeps `joinedCount`, the number of its joined members, because the rules can't count `party_user` documents ([`isValidReservation`][rules-joined]). `joinedCount` may only move in the same batch as the member's own membership joining or withdrawing, which the rules check with `getAfter`, the state once the batch is applied ([`willBeJoinedMember` to `movesJoinedCount`][rules-batch]).
- **Each `get` costs a read, and Firestore caps how many one request's rules may make.** The comments say what each function costs ("Costs one document read"). Keep that in mind before adding a check: `hasRole` reads the user's profile ([`isRoleOf`, `hasRole`][rules-role]).
- **Some facts are encoded, not stored.** The creator of a reservation is the member whose `joinedAt` equals the reservation's `createdAt`, since both are written in one batch and no later join can have that time ([`joinedAtCreation`][rules-creator]). The reservation's `match` block, with its comment, is the place to start ([`/reservations`][rules-reservations]).
- **Times come from two clocks.** Fields that only the server's time can prove, such as a message's `sentAt` or a reservation's `approvedAt`, must equal `request.time`, so the app writes them with `FieldValue.serverTimestamp()`. Fields the phone computes, such as a direct chat's `closesAt`, get 5 minutes either way, because a phone's clock can be off ([`isNotInThePast`][rules-time], [`opensChat`][rules-opens-chat]).
- **`get` and `list` are different permissions.** A rule that reads `resource.data` lets a query through only if the query's own filters prove it, so a list of quests must filter on the status or on the venue's own id. Several rules also allow `resource == null`: the app listens to a document it just created, maybe offline, before the server has it.
- **Server-only documents have no rule.** `chats/{reservationId}` summaries, `direct_chat_reminders` and `proof_notifications` are written by Cloud Functions through the Admin SDK, which skips the rules. No rule lets a phone write them ([`/chats`][rules-chats]).
- **Released APKs still write.** A rule that refuses what an older APK writes breaks that APK. Reservations approved by v0.1.5 or earlier have no `approvedAt`, so the rules treat them as having no chat instead of refusing them ([`isReservationChatOpen`][rules-res-chat]). The README's [Security rules](https://github.com/AroundTeam2026/AroundApp#security-rules) section has the other direction too: a release that needs its rules deployed first.
- **The app's constants are repeated in the rules.** Rules can't import Kotlin, so a limit lives in both places: `reservationChatHours()` is `RESERVATION_CHAT_DURATION`, `maxPartySize()` is `MAX_PARTY_SIZE`, `maxPresenceHours()` is `MAX_PRESENCE_HOURS`, and `maxPartyCodeLookups()` is `MAX_PARTY_CODE_LOOKUPS`. Change one and you change the other. `FirestoreRulesTest` uses the app's constants at their limits, so a mismatch fails it.
- **Offline, a refused write shows up late.** Firestore accepts a write locally at once and only learns later that the rules refused it. Then the write vanishes from the cache. [`RefusedWrites`][refused-writes] remembers which reservations this phone created, so the screen can tell the explorer.

### How they're tested

[`FirestoreRulesTest`][rules-test] runs on an Android emulator against the Firestore emulator, which loads `firestore.rules` through `firebase.json`. Run it with `./gradlew connectedDebugAndroidTest` and the emulators started as the README's [Firebase emulators](https://github.com/AroundTeam2026/AroundApp#firebase-emulators) says. `AGENTS.md` requires a test there for every change to `firestore.rules`.

- **Real users, fresh data.** Each test creates its own users on the Auth emulator and signs in as them ([`newUser`, `signInAs`][rules-test-users]), so tests never see each other's data and every request carries a real `request.auth`.
- **Allowed or denied.** `assertSucceeds` waits for the server's answer; `assertDenied` expects `PERMISSION_DENIED` ([helpers][rules-test-asserts]). Reads use `get(Source.SERVER)`, so the answer comes from the emulator and its rules, never from the local cache.
- **States the rules refuse.** To test a document that no allowed write can make, such as a reservation approved 24 hours ago or one written by an old APK, the tests write it with [`writeBypassingRules`][bypass], which uses the emulator's REST API as its owner. [`reservationChatTakesMessagesOnlyWhileApprovedForLessThanItsDuration`][rules-test-chat] does both, and its last check is the one that keeps the rule's 24 hours equal to the app's.
- **Never the real project.** Every test calls [`FirebaseEmulator.connect()`][emulator] in its setup. It reaches the emulators at `127.0.0.1` through `adb reverse`, never `10.0.2.2`, which Android 17 blocks.

Merging a rules change doesn't deploy it: see the next part.

## 2. The Cloud Functions, and their manual deploy

[`functions/`][functions] holds the TypeScript functions that do what a phone shouldn't or can't: notify other users, write the server-only documents above, and clean up. The README's [Cloud Functions](https://github.com/AroundTeam2026/AroundApp#cloud-functions) section lists each one, when it runs and whom it tells. [`index.ts`][functions-index] exports them, one line each.

### What makes them hard

- **They run on events, at least once and in any order.** Firestore can deliver an event twice, or a newer event before an older one, and the functions that set `retry: true` run again after a failure. So each function must give the same result however often it runs:
  - [`updateReservationChatSummary`][fn-summary] only replaces the summary with a newer message, comparing server timestamps in a transaction.
  - [`closeReservationChat`][fn-close] sets the cancellation write's own time, not the time the event is handled.
  - [`notifyChatClosing`][fn-reminder] claims each reminder in `direct_chat_reminders` in a transaction before sending it.
- **The Admin SDK skips the rules.** A function can write what no phone may, so it has to check what the rules would: the summary function reads the reservation in the same transaction and does nothing unless it is `APPROVED` with an `approvedAt`.
- **The region is set by hand.** A scheduled function defaults to `us-central1`, so the scheduled functions and the reservation-chat summary triggers name [`REGION`][fn-region] (`europe-west1`). Moving a deployed function to another region means deleting it and deploying it again.
- **The coverage bar is local.** The CI's `functions` job type-checks, builds and runs the tests on the Firestore emulator ([`ci.yml`][ci-functions]), but neither the CI nor Sonar measures their coverage. Run `npm run test:coverage` before opening the PR: it checks the 90 % line and branch bar in [`jest.config.js`][jest-config].
- **Tests call the function directly.** A test passes the event to the function's `run(...)` and mocks only `sendToUser`, keeping the rest of `notify.ts` ([`chatMessage.test.ts`][fn-test]). The README explains how to add a function.

### The manual deploy

**The CI deploys nothing.** Merging a PR that changes `functions/`, `firestore.rules`, `storage.rules` or `firestore.indexes.json` changes nothing in production. Someone has to deploy it by hand from an up-to-date `main`, right after the merge, and announce it to the team. The commands, and who may run them, are in the README's [Cloud Functions](https://github.com/AroundTeam2026/AroundApp#cloud-functions) and [Security rules](https://github.com/AroundTeam2026/AroundApp#security-rules), and step 12 of the [development workflow](https://github.com/AroundTeam2026/AroundApp/wiki/Development-workflow#12-deploy-rules-or-functions).

What catches people out:

- **Until it's deployed, it doesn't exist.** The app can be correct and still look broken: the venue's list of chats stays empty until `updateReservationChatSummary` is deployed, because nothing else writes the summaries.
- **The Editor role isn't enough for everything.** Deploying a scheduled function, such as `notifyChatClosing` or `cleanUpEndedPresences`, also sets who may call it, which needs the Owner role. With Editor, those fail while the others deploy.
- **Indexes deploy separately.** The emulator doesn't check composite indexes, so a query that works in every test can fail in production. The venue's list of chats needs the one on `venueId` and `closesAt`: deploy it with `firebase deploy --only firestore:indexes` ([schema][schema-chats]).
- **Before a release, check what's deployed.** A new APK that writes something the production rules still refuse doesn't work, and an old APK breaks if the new rules refuse what it writes.

## 3. How chats close: `closesAt` and the TTL policies

Around has two chats, and they close differently.

| | Between two explorers | Between a party and its venue |
|---|---|---|
| Collection | `direct_chats/{chatId}`, with `direct_messages` | `chats/{reservationId}`, with `messages` |
| Opens | when one explorer starts it | when the venue approves the reservation |
| Closes | 24 h after it started (`CHAT_DURATION`), and can be reopened | 24 h after `approvedAt` (`RESERVATION_CHAT_DURATION`), or at once if the reservation is cancelled |
| `closesAt` set by | the phone, ±5 min, on the chat and copied onto each message | nobody on the reservation: computed from `approvedAt`. Kept on the summary by a function, for the venue's list |
| Deleted after | yes, by TTL policies | never: a closed chat stays readable |

### Closing is a rule, not a deletion

A chat is closed the moment the rules refuse new messages: `request.time < chat.closesAt` for direct chats ([`isNewMessageOf`][rules-new-message]), and an `APPROVED` reservation with `request.time` less than 24 h after `approvedAt` for reservation chats ([`isReservationChatOpen`][rules-res-chat]). Nothing has to happen at that moment, and no function runs.

The app shows the same thing without waiting for a refusal. [`untilClosed`][until-closed] refreshes the time every minute and once exactly at `closesAt`, so an open chat screen turns read-only by itself.

### The 24 hours are written in three places

For reservation chats, the app ([`RESERVATION_CHAT_DURATION`][res-chat-duration]), the rules (`reservationChatHours()`) and the summary function ([`CHAT_DURATION_SECONDS`][fn-summary]) each know the 24 hours. To change it, change all three. The rules test checks the first two agree, and the function's own test checks its 24 hours.

The time counts from `approvedAt`, the server's time when the venue approved, not from `createdAt` or `slotStart`. So a venue that answers late doesn't shorten the chat ([schema][schema-chats]).

### Reopening a direct chat

Each pair of explorers has one chat document, under `{smallerUid}_{biggerUid}`. Starting it again after it closes updates that document with a new `createdAt` and `closesAt`. The old messages are still there until the TTL policies delete them, so each message carries the `closesAt` of the chat it was sent in, and the app only queries the messages with the chat's current `closesAt` ([`observeMessages`][direct-messages]). A reopened chat starts empty.

### The TTL policies

Firestore's time-to-live policies delete a document some time after a timestamp field passes. The project has four, listed in the README's [Firebase configuration](https://github.com/AroundTeam2026/AroundApp#firebase-configuration):

| Collection group | Field | Deletes |
|---|---|---|
| `direct_chats` | `closesAt` | closed direct chats |
| `direct_messages` | `closesAt` | their messages |
| `direct_chat_reminders` | `closesAt` | the record that a chat's reminder was sent |
| `explorer_presence` | `availableUntil` | an explorer's location, as a safety net for `cleanUpEndedPresences` |

What makes them hard:

- **They aren't in the repo.** They're set in the Firebase console (or with `gcloud`), so no PR shows them, no deploy sets them, and the emulator doesn't have them. A new collection that needs one needs someone to create it in the console.
- **They take up to a day.** A closed chat can still exist for hours, so the app never treats "still there" as "still open": it always compares `closesAt` with the time.
- **They don't reach subcollections.** Deleting a chat leaves its messages, so `direct_messages` has a policy of its own. That's why the subcollection is called `direct_messages`, not `messages`: a policy on the `messages` collection group would also delete the reservation chats' messages, which must stay ([schema][schema-direct]).
- **The console needs a document first.** It only offers a policy for a collection that has one, so the `direct_chat_reminders` policy had to wait for the first reminder, or be made with `gcloud`.

### The reminder before a direct chat closes

[`notifyChatClosing`][fn-reminder] runs every 10 minutes and reminds both explorers of each chat that closes within the hour. It records the `closesAt` it reminded for in `direct_chat_reminders/{chatId}`, in a transaction, so two runs never send it twice, and a reopened chat, with a new `closesAt`, gets reminded again. A TTL policy deletes the record along with the chat, so the records don't keep a list of who chatted.

[snapshot]: https://github.com/AroundTeam2026/AroundApp/commit/f066045e1d3a47262b4a71d67202b8b9c7acc90e
[readme]: https://github.com/AroundTeam2026/AroundApp#readme
[schema]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/docs/firestore-schema.md
[schema-chats]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/docs/firestore-schema.md#chatsreservationid
[schema-direct]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/docs/firestore-schema.md#direct_chatschatiddirect_messagesmessageid
[rules]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/firestore.rules
[rules-header]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/firestore.rules#L1-L8
[rules-role]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/firestore.rules#L20-L29
[rules-joined]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/firestore.rules#L139-L152
[rules-time]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/firestore.rules#L187-L191
[rules-creator]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/firestore.rules#L250-L261
[rules-batch]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/firestore.rules#L321-L351
[rules-opens-chat]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/firestore.rules#L420-L438
[rules-new-message]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/firestore.rules#L440-L452
[rules-res-chat]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/firestore.rules#L462-L474
[rules-reservations]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/firestore.rules#L562-L608
[rules-chats]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/firestore.rules#L745-L758
[rules-test]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/app/src/androidTest/java/com/github/aroundteam2026/aroundapp/model/FirestoreRulesTest.kt
[rules-test-users]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/app/src/androidTest/java/com/github/aroundteam2026/aroundapp/model/FirestoreRulesTest.kt#L2209-L2225
[rules-test-asserts]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/app/src/androidTest/java/com/github/aroundteam2026/aroundapp/model/FirestoreRulesTest.kt#L2667-L2680
[rules-test-chat]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/app/src/androidTest/java/com/github/aroundteam2026/aroundapp/model/FirestoreRulesTest.kt#L2015-L2061
[bypass]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/app/src/androidTest/java/com/github/aroundteam2026/aroundapp/testing/FirestoreTestSupport.kt#L128-L164
[emulator]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/app/src/androidTest/java/com/github/aroundteam2026/aroundapp/testing/FirebaseEmulator.kt
[refused-writes]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/app/src/main/java/com/github/aroundteam2026/aroundapp/model/reservation/RefusedWrites.kt#L5-L14
[functions]: https://github.com/AroundTeam2026/AroundApp/tree/f066045e1d3a47262b4a71d67202b8b9c7acc90e/functions
[functions-index]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/functions/src/index.ts
[fn-region]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/functions/src/notify.ts#L48-L53
[fn-summary]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/functions/src/reservationChatSummary.ts#L7-L45
[fn-close]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/functions/src/reservationChatClosing.ts#L7-L27
[fn-reminder]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/functions/src/chatClosing.ts#L21-L88
[fn-test]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/functions/test/chatMessage.test.ts#L13-L18
[jest-config]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/functions/jest.config.js#L20-L23
[ci-functions]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/.github/workflows/ci.yml#L102-L105
[until-closed]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/app/src/main/java/com/github/aroundteam2026/aroundapp/ui/chat/ChatClosing.kt#L13-L31
[res-chat-duration]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/app/src/main/java/com/github/aroundteam2026/aroundapp/model/chat/ReservationChat.kt#L10-L11
[direct-messages]: https://github.com/AroundTeam2026/AroundApp/blob/f066045e1d3a47262b4a71d67202b8b9c7acc90e/app/src/main/java/com/github/aroundteam2026/aroundapp/model/chat/DirectChatRepositoryFirestore.kt#L72-L92
