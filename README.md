<!-- Co-authored-by: OpenAI Codex <noreply@openai.com> -->
<!-- Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com> -->
<!-- Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com> -->
# Around

## Pitch

Going out with friends tends to default to the same few places, while newcomers to a city; such as an international student who wants to explore but lacks local knowledge or an established social circle, have an even harder time discovering somewhere new and finding people to go with. Review apps reinforce existing rankings, making it difficult for newcomers to discover places beyond the most established venues. Discovery is also a coordination problem: trying an unfamiliar place often depends on having company, so people without an available group miss out, while those who find it difficult to approach strangers have no easy way to form one. Small venues face the mirror problem: blanket discounts are costly, and impersonal social-media posts are easy to ignore, assuming they reach nearby locals or newcomers at all. "Around" turns local discovery into a game. Venues (restaurants, cafes， bars) publish short, location-verified quests (i.e.: going with a party of at least six, posting a picture of a dish in the apps menu, finding a small photo of a character hidden in the venue) tied to their premises, each offering a reward (coupon, discount, free desert, etc.) only they can grant. Users discover quests on a live map, team up with like-minded companions when they do not want to explore alone, and climb city and friend leaderboards as they explore. The core insight is that giving discovery a shared activity, social structure, and tangible reward can lower the barrier to trying unfamiliar places while helping small venues reach people who are actively looking for somewhere new.

Leaderboards, friend lists and posts are planned but not built yet. Once a venue approves a reservation, the party and the venue can message each other in the reservation's chat for up to 24 hours. The chat closes early if the reservation is cancelled, and its messages stay readable after it closes.

## Split-app model

The app uses Firebase for its cloud-based functionality. Firebase Authentication manages user accounts and sign-in. Cloud Firestore stores and synchronizes shared application data across users and devices: users, venues, quests, reservations, parties (`party_user`, `party_codes`), quest completions, direct chats (`direct_chats`), reservation chats (`chats`) and the explorers who chose to be visible (`explorer_presence`), as described in [`docs/firestore-schema.md`](docs/firestore-schema.md). Cloud Storage holds the proof photos and profile pictures.
## Multi-user support

The app supports multiple users through authenticated accounts, with each user signing up and logging in to their own account either through Google Sign-In or by creating an account directly in the app. Two account types are available: Explorers, who manage their profile, reserve quests, create or join parties with a code, and submit photo proofs, and Venues, which are business accounts used to create quests and accept or reject the proofs submitted for them. Each account has access only to the functionality and data associated with its role, and users can update their account information and manage their activity within the app.

## First run and practice quests

The first time someone reaches home on a phone, three intro pages say what Around does for their role: for an explorer, finding quests, going with others and getting the reward; for a venue, posting quests, welcoming parties and checking their proof. The last page offers "Try a practice quest", the first practice quest of that role:

- **Explorer:** open the map, list the nearby quests, accept the "Practice Café" quest, then send its proof once the venue approves the booking.
- **Venue:** write and publish a quest with a text answer, approve the booking of a practice party, then open and approve its proof.

A practice quest plays on the app's real screens, with a step banner at the top, but against an in-memory sandbox: it reads and writes nothing on Firebase, and no real explorer or venue sees it. Leaving or finishing it counts as having seen the intro pages, so neither is offered again on that phone. [`docs/tutorials.md`](docs/tutorials.md) explains how the flows are built and how to add one.

## The map

The explorer's map shows each venue as a pin with its featured quest. Pins that overlap at the current zoom show as one marker with their count, and tapping it zooms in until they separate. The round locate button moves the map back to the explorer's position. The "Nearby quests" pill opens the list of quests around the explorer, which filters them by distance (500 m, 1 km or 3 km) and by reward (discount, free item or other); while a filter hides some pins, the pill says so.

## Sensor use

The app uses GPS to show nearby quests and their distance on the map, and to check that the user is within the quest's radius when submitting a proof; a proof sent from too far away is refused. The camera takes the photo proof of a quest (a photo from the gallery also works); the profile photo is picked from the gallery.

## Offline mode

When the phone loses its internet connection, a banner under the header says "You're offline" and "Showing what's saved on this phone." Firestore's local cache keeps what the app already loaded viewable: the map keeps the venues and quests it last showed, and quests, reservations and the profile stay readable.

These actions need a connection. They stop working the moment the phone disconnects, and the hint or the banner saying why shows after two seconds offline, so a brief network handover doesn't flicker it:

- Explorers can't accept a quest from the map, a venue's page or a quest's details, cancel a reservation, leave a party or save their profile. Joining a party with a code says the phone is offline.
- Venues can't approve or decline a reservation, or approve or reject a proof.

A reservation the server hasn't confirmed yet, because the connection dropped right after the explorer accepted the quest, isn't shown as waiting for the venue. The Quests tab says "Waiting to send" with a cloud icon, and the venue page's accept button says the same, with "Saved on this device. We'll send it when you're back online." It can't be cancelled, and its party code isn't shown, until the server has it. Firestore keeps the write across restarts and sends it once the device is back online: it then becomes "Waiting for the venue", or is dropped if the server refuses it, in which case the quest shows "try again" on the map and the venue page, also if the app was closed in between, until it is accepted again, and the map says once, in a snackbar, that a reservation wasn't accepted. The phone forgets these refusals after two weeks, or when the explorer signs out.
Joining a party works the same way: if the connection drops right after the code was found, the Join a party screen stays open and says "Waiting to send", instead of closing as joined, and closes once the server has the join.
The venue's quest list marks a quest change the server hasn't confirmed as "Waiting to send"; a change the server refuses is told once, in a snackbar on the list, also if the app was closed in between: a refused new quest is gone from the list, and a refused edit or archive puts the quest back as it was.

These still work offline, and are sent once the phone is back online:

- Venues can create and edit quests: Firestore keeps the change.
- Explorers can send a text proof: Firestore keeps the write.
- Explorers can send a photo proof: it's queued, and a background upload sends it once online, even if the app was closed in the meantime. The proof screen says "Your photo will be sent once you're back online." Sending another photo replaces the queued one.

If the venue approved the party's proof in the meantime, a late proof is dropped; after a rejection, it becomes the party's new proof.

## Friendship Finder

Explorers who'd rather not explore alone can find other explorers nearby and chat with them to pick a quest together.

**Being visible.** Nobody shows up until they opt in, from the "Meet explorers" card on their Profile: for 30 min, 1 h, 3 h, All day (until midnight, offered until 23:00), or until a time they pick with Custom (today, or tomorrow if it has passed). An end is never more than 24 h ahead. While visible, the card says until when, with "+30 min" (when the new end stays within 24 h) and "Hide me". Visibility ends on its own, and signing out hides the explorer. Showing, adding time and hiding need a connection; showing and adding time also need the precise location.

**Privacy.** Only explorers see each other: venues never see anyone, and the rules refuse them. An explorer can look around without being visible. The position is rounded to 4 decimals (`PRESENCE_LOCATION_DECIMALS`), about 10 m, before it is stored, so the exact GPS position never is. The Cloud Function `cleanUpEndedPresences` deletes a presence within 5 minutes of it ending, and a TTL policy is the safety net (see [Firebase configuration](#firebase-configuration)); until one of them does, the app leaves ended ones out itself, though the rules still let another explorer list them (#889).

**Finding explorers.** The Quests / Explorers switch at the top of the map shows the visible explorers within 5 km as pins, with their picture or initials. The "Nearby explorers" sheet lists them nearest first, each with the walk to them and until when they're free, and filters them by walk (5, 10 or 20 min) and by how long they're still free (at least 30 min, 1 h or 3 h). Tapping a pin or a card opens the explorer's profile sheet, with "Start chat".

**Chatting.** "Start chat" opens a direct chat between the two explorers, open for 24 h. After that it's read-only, and starting it again reopens it empty. Each new message notifies the other explorer, and both are reminded about an hour before it closes. "Explore quests" in the chat opens the map on Quests. The chat button on the map, whose badge counts the open chats, opens "My chats".

**Where it lives.** In `app/src/main/java/com/github/aroundteam2026/aroundapp/`:

- `model/presence`: `ExplorerPresence` and `PresenceRepository`
- `model/chat`: `DirectChat` and `DirectChatRepository`
- `ui/visibility`: the "Meet explorers" card and `VisibilityViewModel`
- `ui/map`: the Explorers mode: `NearbyExplorersViewModel`, the pins, list, filters, profile sheet and chat button
- `ui/chat`: the chat screen and "My chats"

The notifications are `notifyChatMessage` (`functions/src/chatMessage.ts`) and `notifyChatClosing` (`functions/src/chatClosing.ts`), listed under [Cloud Functions](#cloud-functions). The data is in the schema doc: [`explorer_presence`](docs/firestore-schema.md#explorer_presenceuid) and [`direct_chats`](docs/firestore-schema.md#direct_chatschatid).

## Architecture

The app follows **MVVM**. `model/` holds the data classes and the repositories, each behind an interface; Firebase lives only there. `ui/` holds the screens and their ViewModels, which depend on the repository interfaces and never on Firebase.

The diagram is split into one image per part. Their source is [`around-architecture-diagram-editable.drawio`](docs/architecture/around-architecture-diagram-editable.drawio), with one page per image.

![Architecture overview](docs/architecture/around-architecture-diagram.png)

### Explorer screens

![Explorer screens, their ViewModels and the repositories they call](docs/architecture/around-architecture-explorer.png)

### Venue screens

![Venue screens, their ViewModels and the repositories they call](docs/architecture/around-architecture-venue.png)

### Shared by both roles

![Sign-in, navigation, sign-out, offline banner and notification prompt](docs/architecture/around-architecture-shared.png)

### Data layer

![Repositories and the services they call](docs/architecture/around-architecture-data.png)

### Notifications

![Registering the phone, sending notifications, and the permission prompt](docs/architecture/around-architecture-notifications.png)

## Getting started

### Prerequisites

- JDK 17
- Android Studio

### Firebase configuration

The app connects to the `around-67942` Firebase project and needs a `google-services.json` file in `app/`. Download it from the [Firebase console](https://console.firebase.google.com/) for the `around-67942` project (Project settings → Your apps → Android app) and place it at `app/google-services.json`.

The project has four TTL policies (Firebase console → Firestore → Time-to-live). Two delete closed direct chats: one on the `direct_chats` collection's `closesAt`, and one on the `direct_messages` collection group's `closesAt`, since a TTL policy never deletes a chat's subcollection. The third, on the `direct_chat_reminders` collection's `closesAt`, deletes the record of a chat's closing reminder along with the chat, so it doesn't keep a list of who chatted. The console can only create it once the collection has a document, so it waits for the first reminder, or is made with `gcloud firestore fields ttls update closesAt --collection-group=direct_chat_reminders --enable-ttl`. The fourth, on the `explorer_presence` collection's `availableUntil`, deletes an explorer's location once they stop being visible; it can take up to a day, so `cleanUpEndedPresences` deletes it within 5 minutes and the policy is its safety net. To set one up, choose "Create policy" on that page, enter the collection group and the timestamp field, and save; Firestore can take up to a day to delete a document after its time.

### Google Maps API key

The map needs a Google Maps API key. Add it to `local.properties` at the repository root, which git ignores:

```properties
MAPS_API_KEY=AIza...
```

Ask the team for the key. It lives in the [Google Cloud console](https://console.cloud.google.com/google/maps-apis/credentials) of the `around-67942` project, restricted to the Maps SDK for Android and to the package `com.github.aroundteam2026.aroundapp`, signed by one of the team's registered debug certificates.

> [!IMPORTANT]
> **Map stays grey? Your certificate isn't registered yet.** Every computer signs debug builds with its own certificate, and the key rejects certificates it doesn't know: logcat then shows `Authorization failure`. Run `./gradlew :app:signingReport`, copy the `SHA1` line of the `debug` variant, and send it to [@ferido1510](https://github.com/ferido1510) to be added to the key. The SHA-1 is a public fingerprint, not a secret, so any team channel is fine. Never share the API key itself in public channels.

On CI, the key comes from the `MAPS_API_KEY` repository secret, and CI builds are signed with the team's CI keystore from the `DEBUG_KEYSTORE` secret (base64-encoded, like `GOOGLE_SERVICES`), whose SHA-1 is registered on the key. The keystore is never committed. It uses Android's standard debug alias and passwords, which Gradle expects; keeping the file secret is what protects it. It was generated with:

```sh
keytool -genkeypair -keystore around-ci-debug.keystore -storetype PKCS12 -alias androiddebugkey -storepass android -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Around CI Debug,O=AroundTeam2026,C=CH"
```

Its SHA-1 is `BA:28:CF:28:FF:37:5A:A9:85:5D:7A:43:84:38:26:0A:1D:14:99:4D`, and [@ferido1510](https://github.com/ferido1510) keeps the original file. The same SHA-1 is also registered on the Firebase Android API key (Google Cloud console → Credentials; email sign-in needs it) and in the Android app's SHA fingerprints (Firebase console → Project settings; Google sign-in needs it). To replace it, generate a new keystore with the command above, register its SHA-1 in all three places, update the `DEBUG_KEYSTORE` secret, update the SHA-1 here and in `REGISTERED_SHA1` in `.github/workflows/ci.yml` and `.github/workflows/release.yml` (both check the restored keystore against it and fail if they differ), then remove the old SHA-1 from all three.

Without a key the app still builds and runs, but the map stays empty and `MapScreenDeviceTest` fails.

### Firebase emulators

Instrumented tests that exercise the Firestore repository run against the Firebase emulators instead of production. To run them locally, install:

- Node 20+
- JDK 21
- [firebase-tools](https://firebase.google.com/docs/cli) 15, as the CI does (`npm install -g firebase-tools@15`): 16 needs JDK 25

Start the Auth, Firestore and Storage emulators from the repository root, as the CI does:

```sh
NODE_OPTIONS="--require ./.github/scripts/keep-emulator-connections.cjs" firebase emulators:start --only auth,firestore,storage --project demo-project
```

On Windows (PowerShell):

```powershell
$env:NODE_OPTIONS = "--require ./.github/scripts/keep-emulator-connections.cjs"
firebase emulators:start --only auth,firestore,storage --project demo-project
```

`--project demo-project` matters: the tests connect to `demo-project`, and `storage.rules` reads Firestore, so both emulators must run on that same project. Without it, the emulators take `around-67942` from `.firebaserc`.

The tests reach the emulators at `127.0.0.1` on the device, not `10.0.2.2`: Android 17 blocks `10.0.2.2` as local network for apps that target it. Before `connectedDebugAndroidTest` runs, Gradle forwards the emulators' ports from every connected device to your machine with `adb reverse` (the `reverseFirebaseEmulatorPorts` task), so there is nothing to do by hand. Running tests from Android Studio's gutter icons skips that task unless "Run Android instrumented tests using Gradle" is on, so after starting an emulator, run `./gradlew reverseFirebaseEmulatorPorts` once before testing from Android Studio. The forward lasts until the emulator restarts; a device connected after the tests started needs it again too.

### Cloud Functions

`functions/` holds the Cloud Functions, in TypeScript, that send notifications, maintain reservation-chat summaries and delete ended presences. Notification functions call `sendToUser` (`functions/src/notify.ts`); the summary functions write `chats/{reservationId}`; `cleanUpEndedPresences` sends nothing. They need Node 22.

| Function | Runs when | Tells or updates |
|---|---|---|
| `notifyVenueReservation` | a reservation is created | the venue: a new booking request |
| `notifyVenueCancellation` | a reservation is cancelled by its party | the venue |
| `notifyVenueProof` | a party sends or replaces a proof | the venue: a proof to review |
| `notifyReservationAnswered` | the venue approves or declines a reservation | every joined member |
| `notifyProofAnswered` | the venue approves or rejects a proof | every joined member |
| `notifyChatMessage` | a message is sent in a chat between explorers | the other explorer, on the "Messages" channel |
| `notifyChatClosing` | every 10 minutes, for each chat closing within the hour | both explorers, once per opening of the chat, on the "Messages" channel |
| `notifyReservationChatMessage` | a message is sent in a reservation's chat between its party and the venue | every other joined member and the venue, on the "Messages" channel |
| `updateReservationChatSummary` | a reservation-chat message is created | the chat’s summary: its last message, venue and closing time |
| `closeReservationChat` | a reservation becomes cancelled | the chat’s summary: its closing time, set to the cancellation write’s server time |
| `cleanUpEndedPresences` | every 5 minutes, for each `explorer_presence` that has ended | nobody: it deletes it, so another explorer can't list where the explorer was (#889) |

From `functions/`:

```sh
npm ci                  # install the dependencies, as locked in package-lock.json
npm run build           # compile to lib/, as the deploy does
npm run test:emulator   # start the Firestore emulator, run the tests, stop it
```

`npm test` runs the tests alone, against Firestore emulators you already started (port 8080, `demo-project`). The tests never reach the real project. The CI's `functions` job runs all three.

To add a function, write it in its own file under `functions/src/`, export it from `functions/src/index.ts`, and test it in `functions/test/` with Jest: call the function's `run(...)` with the event it handles (see `chatMessage.test.ts`), or, for a scheduled one, check its `__endpoint` too (see `chatClosing.test.ts`). Mock only `sendToUser` and keep the rest of `../src/notify` with `jest.requireActual`, take the setup and test data from `functions/test/fixtures.ts`, and check what the function passes to `sendToUser`. `npm run test:coverage` also checks the 90 % line and branch bar in `jest.config.js`; neither the CI nor Sonar measures `functions/`, so run it before opening a PR.

`sendToUser` sends a data-only message (title, body, kind, route and the reservation or chat id all in FCM's `data`) to every token saved at `users/{uid}/tokens/{token}`, so the app builds the notification itself, even in the background. A token FCM refuses is logged and skipped.

The two reservation-chat summary triggers run in `europe-west1` and retry failed events. Transactions prevent duplicate or out-of-order delivery from replacing a newer preview or reopening a cancelled chat. Chats without messages have no summary.

Production only gets the functions when someone deploys them (the project is on the Blaze plan, which Cloud Functions need):

```sh
firebase login
npm --prefix functions ci   # the build before the deploy needs the functions' dependencies
firebase deploy --only functions --project around-67942
```

- **Who:** a team member with the Owner or Editor role on the `around-67942` Firebase project, except for a scheduled function such as `notifyChatClosing`. Its deploy also sets who may invoke it, which needs permission to change IAM policies: Owner has it, Editor doesn't, so with Editor that function's deploy fails while the others succeed.
- **When:** right after a PR that changes `functions/` is merged, from an up-to-date `main`. Announce it in the team channel, then check the Functions page and its logs in the Firebase console.
- **First deploy:** the CLI asks how many days to keep the built container images; 1 is enough and avoids Artifact Registry storage costs. The first deploy of Firestore-triggered functions can fail once while Google sets up Eventarc's permissions: retry after a few minutes. `notifyChatClosing` and `cleanUpEndedPresences` run on Cloud Scheduler, so the first deploy of either may also ask to enable the Cloud Scheduler API: answer yes.

### Security rules

`firestore.rules` protects the production database and `storage.rules` the production Cloud Storage bucket. The emulators load both through `firebase.json`, so `FirestoreRulesTest` and `StorageRulesTest` check them on every CI run, but production only gets it when someone deploys it:

```sh
firebase login
firebase deploy --only firestore:rules,storage --project around-67942
```

- **Who:** a team member with the Owner or Editor role on the `around-67942` Firebase project.
- **When:** right after a PR that changes `firestore.rules` or `storage.rules` is merged, from an up-to-date `main`. Announce it in the team channel, then check the Rules tabs of Firestore and Storage in the Firebase console.
- **Before a release:** check that the rules on `main` are deployed. A release built from `main` writes what those rules allow, and older rules can refuse it: v0.1.6 stores `approvedAt` when a venue approves a reservation, which the rules before #866 refuse, so venues couldn't approve.

#### Indexes

`firestore.indexes.json` holds the composite indexes, such as the one the venue's list of chats needs on `venueId` and `closesAt`. The emulator doesn't check indexes, so production only gets a new one when someone deploys it, with the same who and when as the rules:

```sh
firebase firestore:indexes --project around-67942
firebase deploy --only firestore:indexes --project around-67942
```

The first command lists what production has: compare it with the file first. The TTL policies are field overrides that the file doesn't list (see [Firebase configuration](#firebase-configuration)), so the deploy can offer to delete them, with any index made in the console. Answer no, and never pass `--force`, which deletes them without asking.

### Useful commands

```sh
./gradlew check          # unit tests + lint
./gradlew ktfmtFormat     # auto-format Kotlin sources
./gradlew connectedCheck  # instrumented tests (needs an Android emulator and the Firebase emulators running)
```

## Contributing

[`AGENTS.md`](AGENTS.md) has the rules for everyone who writes code here, people and AI agents: architecture, tests, commits and code style. Read it before your first change. The [wiki](https://github.com/AroundTeam2026/AroundApp/wiki) explains how the team works, including [how we use AI agents](https://github.com/AroundTeam2026/AroundApp/wiki/Agentic-pipeline).

1. **Pick an issue** from the [Scrum board](https://github.com/orgs/AroundTeam2026/projects/1), or open one with a template. Its "Done when" list says what the change must do. Assign it to yourself.
2. **Create a branch** from an up-to-date `main`, named `<type>/<what-it-does>`, with type one of `feature`, `fix`, `refactor`, `test`, `docs` or `chore`. The issue number is optional: `feature/chat-screen` and `feature/735-chat-route` are both fine.
3. **Make one reviewable change**, with its tests. Split it if it covers unrelated things.
4. **Check it** with `./gradlew ktfmtCheck check`. Changes covered by device tests (in `androidTest/`, e.g. the map, the Firestore repositories and the security rules) also need `./gradlew connectedDebugAndroidTest` (see [Firebase emulators](#firebase-emulators)), and changes to `functions/` need their own tests (see [Cloud Functions](#cloud-functions)).
5. **Commit** with [Conventional Commits](https://www.conventionalcommits.org), e.g. `feat(auth): add user authentication`, and credit any AI help with a `Co-authored-by` line.
6. **Open a pull request**, assign it to yourself and fill in the [template](.github/pull_request_template.md), with `Closes #<issue>` to link its issue. The [PR checklist](.github/skills/pr-review/SKILL.md) is what reviewers go through, so check your own diff against it first: you own every line you submit, even those an AI wrote (see ["Your role"](AGENTS.md#your-role)).
7. **Get it reviewed.** Merging into `main` needs a green CI and one approval, and a new push dismisses earlier approvals. A large change (over about 15 files, shared architecture, or renames and moves) gets the `large-change` label and two reviewers, with the exception in the template. New code should have at least 95% line coverage on SonarCloud. Answer every comment before merging.

This is the short version. The wiki's [Development workflow](https://github.com/AroundTeam2026/AroundApp/wiki/Development-workflow) follows one task from the sprint tracker to a released APK, with the CI, SonarCloud, review, deploy and release steps, a real example and troubleshooting.

## Design

Wireframes: [Figma file "M3"](https://www.figma.com/design/9pGpEFlBRBh49Ye6iesVF3/M3?node-id=6203-37031), anyone with the link can view it. Its "M3 · Screens" page holds the current screens, including the chat and the visibility ("Meet explorers") frames.

## Acknowledgements

- The project skeleton comes from [swent-epfl/Android-Sample](https://github.com/swent-epfl/Android-Sample).
- `AGENTS.md` originally comes from the bootcamp template.
