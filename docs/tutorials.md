<!-- Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com> -->
<!-- Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com> -->

# Tutorials: practice flows on the real app

**Status: built (#803, G5.2 to G5.6, #790 to #794).** This page describes the
code as it is. It replaced the prototype on branch
`feature/bota-practice-quest`, whose practice screens drew the real screens'
content composables with scripted state, and which was never merged. This
design runs the **real screens and their real ViewModels** instead, against an
in-memory backend.

## Goals

1. **First-time users learn by doing.** An explorer finds, accepts and proves
   a quest; a venue writes a quest, approves a party and reviews its proof. They
   do it in the app itself (its tabs, map, buttons and rules), not in a copy of
   it.
2. **Nothing real is touched.** A tutorial never reads or writes Firestore or
   Storage, never registers for FCM, never enqueues WorkManager work, and
   leaves no trace but "this flow was done".
3. **Adding or changing a flow is cheap and safe**, for a developer or an AI
   agent: one file of data, a few strings, maybe a target, and a test that
   checks every flow by playing it.

Non-goals: a tutorial of chat or presence (the first two flows don't use
them, though the sandbox still gives the container an implementation for each,
which can be an empty one), and showing other people's real data in a tutorial.

## Why not swap the app's providers to fakes

The obvious design, "turn on demo mode and every `*Provider` returns a fake",
fails in this codebase:

- **Providers can't be swapped.** Each is a Firestore-backed `object`, most
  as `val repository by lazy { … }` and a few as functions of a `Context` or a
  uid, and every `factory()` reads them. A switch would have to
  rebuild every ViewModel on entry and exit.
- **A missed provider writes demo data to production**, under the user's real
  uid: a real venue could see a fake booking.
- **Work outside the screens keeps the real ones:** `ProofUploadWorker`, the
  FCM service, the token registrar, and the per-uid `RefusedWrites` store,
  which persists reservation ids and would flag sandbox ones as refused after
  a restart.
- **ViewModel keys collide.** `AroundApp` and `VenueEntry` sit outside any
  NavHost, so `viewModel()` there uses the Activity's store, where a default
  key returns the real app's existing instance and ignores the factory.
- **Fakes can't ship.** `checkNoFakesInMain` forbids them in `main` and
  `debug`, and they are test doubles with failure switches.

So a tutorial is a **scoped sandbox**: its own dependencies and its own
ViewModel store, for one composition subtree, while the rest of the app keeps
Firebase.

## Architecture

```mermaid
flowchart TB
  subgraph Definitions["Flow definitions (data)"]
    F1["ExplorerFirstQuest"]
    F2["VenueFirstQuest"]
  end
  subgraph Engine["ui/tutorial (engine)"]
    Runner["TutorialRunner (ViewModel)\nsteps, conditions, actors"]
    Host["TutorialHost\nown ViewModelStore, LocalAppContainer = sandbox"]
    Overlay["TutorialOverlay\nbanner + highlight"]
  end
  subgraph Sandbox["model/sandbox"]
    World["SandboxWorld\nin-memory state, server-side actions"]
    Repos["Sandbox*Repository\nsame interfaces as Firestore ones"]
  end
  subgraph App["Real app (unchanged screens)"]
    Screens["AroundApp / VenueEntry\nreal screens + ViewModels"]
  end
  F1 & F2 --> Runner
  Runner --> World
  Host --> Screens
  Screens -->|"LocalAppContainer"| Repos
  Repos --> World
  Screens -.->|"Modifier.tutorialTarget"| Overlay
  Runner --> Overlay
```

Five parts, each with one job:

| Part | Package | Job |
| --- | --- | --- |
| **App container** | `model/AppContainer.kt` | Every repository and store the screens use, behind one interface. `FirebaseAppContainer` in the app, `SandboxAppContainer` in a tutorial, `TestAppContainer` in tests. |
| **Sandbox** | `model/sandbox/` | One in-memory `SandboxWorld` holding venues, quests, reservations, parties and completions, and a `Sandbox*Repository` per interface reading and writing it. Writes are confirmed at once; ids are counted and times come from the world's clock. |
| **Flow definitions** | `ui/tutorial/flows/` | One file per flow: its scenario (the data it starts with), its steps, and its actors (the scripted venue or party). Pure data, no Compose. |
| **Engine** | `ui/tutorial/` | `TutorialRunner` moves through the steps and runs the actors; `TutorialHost` shows the real home over the sandbox; `TutorialOverlay` draws the banner and highlights the target. |
| **Targets** | `ui/tutorial/TutorialTarget.kt` | The UI elements a step can point at, set on real screens with `Modifier.tutorialTarget(...)`, a no-op outside a tutorial. |

### Decision 1: one app container, read from a CompositionLocal

Today each `XViewModel.factory(...)` reads providers. After this change it
takes the container as a **required** parameter, and its call site passes
`LocalAppContainer.current`:

```kotlin
// Before
viewModel(factory = VenuePageViewModel.factory(venueId, explorerUid))
// After
viewModel(factory = VenuePageViewModel.factory(LocalAppContainer.current, venueId, explorerUid))
```

- **Safe by construction.** A factory with no default can't fall back to
  Firebase, so a screen added later works in tutorials without anyone thinking
  about it. A `checkProvidersOnlyInContainer` task, wired into `check` like
  `checkNoFakesInMain`, fails if a `*Provider` is referenced outside
  `FirebaseAppContainer`, the background classes (`ProofUploadWorker`,
  `AroundMessagingService`) and the providers themselves
  (`NotificationTokenRegistrarProvider` builds the registrar from three others).
- **Not only factories read providers.** Besides the ViewModel factories
  (`MapViewModel`'s builds its dependencies inline), these read them directly:
  `MainActivity` (about fifteen uses: auth, presence, notification
  registration, and the per-uid stores), `RegistrationFlow`, `SessionNavigation`,
  `VenueEntry`, `VenueEntryNavigation`, `ReservationChatContent` and
  `VenueChatScreen`. `VenueDestinations` reached them through default factory
  parameters (`defaultReviewProofFactory`, `CreateQuestViewModel::factory`),
  which are gone: `VenueEntryNavigation` passes the factories. None of these
  goes on the check's list: `MainActivity` builds the `FirebaseAppContainer`
  once per activity and provides `LocalAppContainer`, and the others read that.
  T1 moved all these sites, which is more work than the factories alone (PO
  answer 4). The container also holds what they read that has no provider:
  the notification members (`notificationTokens`, `notificationRegistration`,
  `notificationShade`, `startNotificationRegistration()`) and the phone's
  stores (`notificationPrompts`, `onboarding`, `pendingRoles`).
- **Providers that take a `Context` or a uid.** Not every provider is a plain
  `repository`: `LocationRepositoryProvider.repository(context)`,
  `ProofUploadQueueProvider.queue(context)`,
  `UserPictureRepositoryProvider.repository(context)` and `venueRepository(context)`,
  and the per-uid stores `RefusedWritesProvider.refusedWrites(context, uid)`
  and `RefusedQuestWritesProvider.refusedWrites(context, uid)`, with their
  `forget(...)` calls at sign-out. `FirebaseAppContainer(context)` takes the
  application `Context` once, and the interface exposes `locations`,
  `proofUploadQueue`, `userPictures` and `venuePictures` with no arguments. The
  per-uid stores stay functions of the uid, `refusedWrites(uid)` and
  `refusedQuestWrites(uid)`, because the container is built once per activity,
  not per signed-in user: the sign-in and registration screens run before any
  uid exists and read it too. Signing out forgets them through the container
  too: `forgetRefusedWrites(uid)` and `forgetRefusedQuestWrites(uid)`.
- **No threading.** The Map tab's ViewModels, `reviewProofFactory` and
  `editQuestFactory` are not passed down today. With the container they need
  no new parameters.
- **Tests get simpler.** `TestAppContainer` in `testSupport` builds every fake
  once; a screen test provides it instead of passing five factories.
- **No new library.** It is manual dependency injection, as in the Android
  guide; Hilt would be a bigger change for the same result.

`CreationExtras` was considered instead (factories reading the container from
the ViewModel's creation extras), but a NavHost destination's
`NavBackStackEntry` doesn't pass custom extras on, so screens inside the
NavHosts would silently get the default.

### Decision 2: an isolated ViewModel store per tutorial

`TutorialHost` provides its own `LocalViewModelStoreOwner`, and the NavHosts
inside it keep their back-stack ViewModels there. The store lives in an
Activity-scoped `TutorialSessionViewModel` (keyed by uid), so a tutorial
survives rotation, and is cleared when the tutorial ends. Nothing it created
outlives it, and nothing collides with the real app's instances.

### Decision 3: steps finish on what happened, not on taps

A step's condition reads a snapshot, never a screen's callback:

```kotlin
data class TutorialState(
    val world: SandboxSnapshot,           // venues, quests, reservations, completions
    val visible: Set<TutorialTarget>,     // targets on screen right now
)
```

"The quest page is open" is `ACCEPT_QUEST in visible`; "accepted" is
`world.reservations.isNotEmpty()`. The screens don't know about tutorials, and a
flow survives a redesign as long as its targets exist. Steps only move
forward: once a condition holds, that step is done.

### Decision 4: flows are Kotlin data, not JSON

A Kotlin DSL is checked by the compiler: strings are `R.string` ids, targets
are enum values, conditions are typed. JSON would need a parser, a schema and
runtime errors for typos, with nothing gained, since flows ship with the app.

### Decision 5: actors play the other side

The other person (the venue for an explorer, the party for a venue) is an
**actor**: a rule that watches the world and acts on it after a delay, through
the world's server-side actions (approve, submit), not through the user's
repositories. Delays use the runner's clock, so tests run them in virtual
time.

## A flow, as a developer writes it

```kotlin
// ui/tutorial/flows/ExplorerFirstQuest.kt, shortened
val ExplorerFirstQuest =
    tutorial(id = "explorer-first-quest", version = 1, role = Role.EXPLORER) {
      title(R.string.tutorial_explorer_first_quest)
      scenario { origin, player, string -> practiceQuestNearby(origin, player, string) }
      actors {
        venueApprovesBookings(after = 1.5.seconds)
        venueApprovesProofs(after = 1.5.seconds)
      }
      step(R.string.tutorial_explorer_open_map, MAP_TAB, perform = tap(MAP_TAB)) {
        NEARBY_QUESTS in visible || nearbyListed()
      }
      // … list the quests nearby, open the practice quest …
      step(R.string.tutorial_explorer_accept, ACCEPT_QUEST, perform = tap(ACCEPT_QUEST)) {
        world.reservations.isNotEmpty()
      }
      step(R.string.tutorial_explorer_wait_for_venue) {
        world.reservations.any { it.status == ReservationStatus.APPROVED }
      }
      step(
          R.string.tutorial_explorer_send_proof,
          SUBMIT_PROOF,
          perform =
              listOf(tap(SUBMIT_PROOF), type(PROOF_ANSWER, "A pumpkin latte"), tap(SEND_PROOF)),
      ) {
        world.completions.isNotEmpty()
      }
      step(R.string.tutorial_explorer_reward) {
        world.completions.any { it.status == CompletionStatus.APPROVED }
      }
    }
```

The scenario builds the world around `origin` (the phone's position, or the
map's default), with `player` the user's uid and `string` reading the names of
what it holds. Each step has: the instruction shown in the banner, an optional
target to highlight, `perform` (what a user does to finish it, played by the
flow tests and readable as documentation), and its condition. A step the user
can skip, as opening the quest when they accept from its card, must also hold
after it (see `TutorialStep`). The flow is registered in `TutorialCatalog`,
which lists the flows per role. `VenueFirstQuest` is the venue's.

## Safety invariants

Each one is checked by the build, not by review:

| Invariant | Check |
| --- | --- |
| Screens never reach Firebase, FCM or WorkManager on their own | `checkProvidersOnlyInContainer` in `check`: no provider is read outside the container, so a screen in a tutorial has no way to a real repository. This is what covers reads |
| A tutorial never writes to Firestore or Storage, and never enqueues work | `TutorialIsolationDeviceTest` plays every flow over the real `FirebaseAppContainer`, on the Auth and Firestore emulators, signed in as a user of the flow's role and under rules that allow every write (the real ones refuse most writes about the sandbox's data, which would hide them), and asserts no Firestore document changed and no WorkManager work was queued. Proof photos reach Storage only through that work |
| Every flow can be finished | `TutorialFlowsDeviceTest` plays every flow in `TutorialCatalog` by its `perform` actions, step by step (on a device, since the explorer's flow uses the real map). `PlayFlowsTest` plays them on Robolectric, in `./gradlew check` |
| Every target a flow uses exists on its screen | same tests: each step's target must be in the overlay's registry before its actions |
| Sandbox repositories behave like the Firestore ones for what screens rely on (live updates, statuses, ids) | `Sandbox*RepositoryTest` unit tests |
| No fakes ship | `checkNoFakesInMain` (sandbox classes are named `Sandbox*`, are production code, and have no test switches) |

## What stays outside the sandbox

Things the real screens do through Android itself, not repositories:

- **Permissions:** location permission requests are real, which is wanted:
  the user learns them.
- **Clipboard and share sheet:** copying or sharing the practice party code
  works; the code is clearly a practice one.
- **Proof photos:** the picker copies photos into `filesDir/proofs`. The first
  flows use text proofs; a photo flow needs `PhotoFiles` behind the container
  too. Today `CompletionViewModel` builds `PhotoFiles(app)` itself, as do
  `ProofPhotoPicker` and `ProfileSetupScreen`, and `ProofUploadQueueProvider`
  and `ProofUploadWorker` build one for the upload queue.
- **Notification tray:** `ReviewProofDestination` dismisses a notification by
  completion id. It moves behind a `NotificationShade` in the container, a
  no-op in the sandbox.
- **Location:** `TutorialSessionViewModel` waits up to 5 s for the phone's
  position, else uses the map's default, builds the world around it, and gives
  the sandbox a `FixedLocationRepository` at that position for the whole
  tutorial, so the practice venue stays next to the user. Offline, map tiles
  don't load, but pins and the list still work.

## Progress and entry points

- `OnboardingStore`, which remembers who saw the intro pages, also keeps, per
  uid, the flows done and their version.
- **First run:** the role's intro pages (`OnboardingGate`; the venue's come
  through `homeGate` on `VenueEntry`), whose last page offers "Try a practice
  quest", which starts the role's first flow in `TutorialCatalog`, above "Get
  started".
- **Later** (PO answers 2 and 3, not in the first release): a "Tutorials" row
  on Profile to replay any flow, and offering a flow again when its version
  goes up. The store keeps each flow's version, so neither needs a migration.
- A tutorial interrupted by process death starts over: its world is in memory
  only.

### Leaving a tutorial

The banner has "Leave" at every step (#803). Decided (PO answer 6):

- **Leaving ends the session.** The runner stops, `TutorialSessionViewModel`
  clears the sandbox's ViewModel store, and the world is dropped. Nothing else
  was written anywhere, so nothing else needs undoing.
- **The flow is not marked done**, so a replay (PO answer 2) starts it
  from step 1.
- **The first-run offer counts as seen**, so the user isn't asked again.
- **The user goes back to where they started it:** the real home after the
  intro pages, or Profile after a replay.

## Adding or changing a flow

1. Write `ui/tutorial/flows/<Name>.kt` with `tutorial(...)` and register it in
   `TutorialCatalog`.
2. Put its texts in `res/values/tutorial_strings.xml`, under a comment naming
   the flow.
3. If a step points at something new, add it to `TutorialTarget` (with the
   element's test tag) and put `Modifier.tutorialTarget(...)` on it, or
   `Modifier.testTagAndTarget(tag)` on a shared component that takes its tag.
4. If the flow needs data the sandbox doesn't hold yet, extend `SandboxWorld`
   and the `Sandbox*Repository` concerned, with unit tests.
5. Changing what a flow asks of the user? Bump its `version`.
6. Run `./gradlew check`, where `PlayFlowsTest` plays it, then
   `connectedDebugAndroidTest` with the Firebase emulators, where
   `TutorialFlowsDeviceTest` and `TutorialIsolationDeviceTest` play it from
   start to end on a device. They pick it up from `TutorialCatalog`.

The `tutorial-flows` skill (`.github/skills/tutorial-flows/SKILL.md`) is the
same list as a checklist for agents.

## Rollout

| # | Task | About |
| --- | --- | --- |
| T1 (#790) | `AppContainer`, `FirebaseAppContainer`, `LocalAppContainer`, `TestAppContainer`; every factory takes the container; the other places that read providers (`MainActivity` and six more) move to it; `checkProvidersOnlyInContainer` | 9 h in two PRs (PO answer 4): the container with the factories, then the other sites and the check; `large-change` but mechanical |
| T2 (#791) | `SandboxWorld` and the sandbox repositories, location, connectivity, upload queue and refused writes, with tests | 8 h |
| T3 (#792) | Engine: DSL, `TutorialRunner`, `TutorialHost` with its own store, overlay, targets, the flows done in `OnboardingStore` | 8 h |
| T4 (#793) | The explorer and venue first-quest flows, their targets and strings; the venue's intro pages (from the prototype's `homeGate`) and "Try a practice quest" on the last intro page of both roles | 7 h in at most two PRs (PO answer 5): the flows, then the intro pages and the button |
| T5 (#794) | Flow and isolation device tests, this doc and the skill's status set to "built", a line in `AGENTS.md` | 3 h |
| T6 (#795, done) | Figma: banner and highlight, light and dark | 1–2 h |

T1 and T2 can run in parallel; T3 needs T1; T4 needs T2 and T3.

## PO answers

The product owner's answers to the questions this design raised, given on 14 December 2026 in review of #1057:

1. **The venue practises on "Practice Café"**, not a copy of its own venue.
   Copying its real name and area into the sandbox would put real data in a
   tutorial. A copy can come later if venues ask for it.
2. **No "Tutorials" row on Profile in the first release.** It is a new button,
   so it waits until after the first flows ship.
3. **A flow is not offered again when its version goes up**, for now. The
   store still records each flow's version, so adding it later needs no
   migration.
4. **T1 is 9 h, in two PRs:** the container with the factories, then the other
   provider sites and `checkProvidersOnlyInContainer`. #790 is updated to
   match.
5. **The venue's intro pages and "Try a practice quest" are part of T4
   (#793)**, not a new task: T4 goes from 4 h to 7 h, in at most two PRs (the
   flows, then the intro pages and the button). G5 is about 38 h in total.
   #793 is updated to match.
6. **Leaving a tutorial counts as having seen the first-run offer**, so a user
   who leaves isn't asked again on every launch.
