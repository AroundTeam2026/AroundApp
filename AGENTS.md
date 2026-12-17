<!-- Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com> -->
# AGENTS.md

Durable rules for any AI agent working in this repository. Read this before acting.
Writing them down also helps the human team agree on how we build.

## The app

A Kotlin/Android Exploration/Social app (`com.github.aroundteam2026.aroundapp`), built with an **MVVM** architecture.

- `model/` holds the data and repositories (Firestore, Location, ...).
- `ui/` holds the screens and their **ViewModels**.
- `functions/` holds the Cloud Functions (TypeScript, Node 22) that send the notifications.
- `firestore.rules` and `storage.rules` protect the production database and bucket. `docs/firestore-schema.md` describes every collection and who may read or write it; `docs/architecture/` holds the architecture diagram.

## Architecture rules

- Keep the **MVVM** separation. **ViewModels never import Firebase** or a repository implementation; they depend on repository interfaces. Firebase lives only in the `model/` repositories.
- A ViewModel exposes its screen's state as one `val uiState: StateFlow<XUiState>`, an immutable data class, built with `MutableStateFlow` and `asStateFlow()` or with `stateIn`. A private flow behind a public one takes its name with an underscore, as Kotlin names backing properties: `private val _uiState` behind `val uiState`, `_form` behind `form`. Whenever the new state is computed from the current one, a `copy` or a guard such as `if (it.canContinue)`, compute it inside `_uiState.update { }`, never as `_uiState.value = uiState.value.copy(...)`: a write between that read and that write would be lost. Setting a whole new value, such as `_uiState.value = VenueEntryUiState.Loading`, stays a plain assignment. An event that must not replay when the screen comes back, such as "a chat was started, open it", is a `SharedFlow` instead. Rules live in the ViewModel or `model/`, not in composables, so unit tests can check them.
- Each ViewModel has a `companion object` with a `fun factory(container: AppContainer, ...): ViewModelProvider.Factory` (`viewModelFactory { initializer { ... } }`) that passes the container's repositories (`container.quests`). Its call site passes `LocalAppContainer.current`. Only `FirebaseAppContainer`, the background classes (`ProofUploadWorker`, `AroundMessagingService`) and `NotificationTokenRegistrarProvider`, which builds on three others, name an `XRepositoryProvider`: `./gradlew check` fails otherwise (`checkProvidersOnlyInContainer`). Tests build the ViewModel on fakes, or provide a `TestAppContainer` with `WithAppContainer`.
- A screen is two composables: `XScreen` takes the ViewModel and reads `uiState` with `collectAsStateWithLifecycle()`, and a stateless `XContent` takes the state and callbacks, which UI tests draw directly (e.g. `ui/chat/MyChatsScreen.kt`).
- Navigation lives in `ui/navigation/`. Route names and arguments are in `Routes`; the explorer's routes are registered in `AroundApp`'s NavHost, the venue's in `VenueEntryNavigation` through `venueDestinations`. A screen with a route registers it with a `NavGraphBuilder.xDestination(...)` function and is opened with `NavController.navigateToX(...)`, both next to the screen (e.g. `ui/chat/ChatDestination.kt`). Screens never take a `NavController`; they take callbacks such as `onBack`.
- Use the theme in `ui/theme/`, never literal values: colours from `MaterialTheme.colorScheme` or `AroundTheme.colors`, spacing from `AroundSpacing`, corners from `AroundShapes` and `AroundCorners`, text from `MaterialTheme.typography` or `AroundTextStyles`, and `AroundButton`, `AroundTextButton` and `aroundFieldColors` for buttons and text fields. Check both modes: the app has a light and a dark theme.
- Reuse the shared composables before writing a new one: those in `ui/` itself (`FullScreenColumn`, `FullHeightScrollColumn`, `StatusBanner`, `OfflineHint`, `IconTile`, `RoundBackButton`, `ProfilePhoto`, ...) and in `ui/theme/`. If one almost fits, extend it rather than copy it. A new shared composable takes a `modifier: Modifier = Modifier` parameter.
- Screens follow the Figma design linked in the README's "Design".

## Definition of done

- The feature works and matches its acceptance criteria (the acceptance criteria of the user story).
  - Check each "Done when" criterion of the issue against the code, and tick its box on the issue once it holds.
- SonarCloud reports no new issue on the PR. Fix every one, even the ones that look trivial (PR #376, PR #484). If one is a false positive, put `// NOSONAR` on the line, with a comment above it that says why (e.g. `ObserveProfiles.kt`).
- No duplicated code. Before writing a function or component, look for an existing one to reuse or extend, as for the shared composables above (PR #263's auth `BackButton` copied the venue page's back-button styling; PR #378's `acceptedReservationsOf` repeated `acceptedPartiesOf`).
- **All new code comes with unit tests.**
  - A fake goes next to the tests that use it: in `app/src/testSupport/java` if device tests (`androidTest`) use it too, since both test source sets compile that folder, or in `app/src/test` if only unit tests do. Never in a source set that ships, such as `app/src/main` or `app/src/debug` (the released APK is a debug build): `./gradlew check` fails if one is there.
- `./gradlew check` is green (unit tests + lint) and `./gradlew ktfmtCheck` passes (formatting) before you submit.
- Features covered by instrumented tests (under `androidTest/`, e.g. the Firestore repository) must also pass `./gradlew connectedDebugAndroidTest`, with an Android emulator and the Firebase emulator running.
  - The emulators need the Firebase CLI (`npm install -g firebase-tools@15`; 16 needs Java 25) and Java 21, as the CI installs them. Start them from the repository root as the CI does: `NODE_OPTIONS="--require ./.github/scripts/keep-emulator-connections.cjs" firebase emulators:start --only auth,firestore,storage --project demo-project` (PowerShell: run `$env:NODE_OPTIONS = "--require ./.github/scripts/keep-emulator-connections.cjs"` first, then `firebase emulators:start --only auth,firestore,storage --project demo-project`). They load `firestore.rules` and `storage.rules`. Keep `--project demo-project`: the tests connect to `demo-project`, and without it the emulators take `around-67942` from `.firebaserc`. Keep `NODE_OPTIONS` too: without it, an Auth call made about 5 s after the previous one can fail with "unexpected end of stream"; the script says why.
  - Tests that use Firebase call `FirebaseEmulator.connect()` (in `androidTest/.../testing/`) in their setup, never the real project. They reach the emulators at `127.0.0.1` through `adb reverse`, which `connectedDebugAndroidTest` sets up itself (`reverseFirebaseEmulatorPorts`); never `10.0.2.2`, which Android 17 blocks as local network. Running device tests from Android Studio's gutter icons skips that step, so run `./gradlew reverseFirebaseEmulatorPorts` once after starting an emulator.
  - A change to `firestore.rules` comes with a test in `FirestoreRulesTest`, and a change to `storage.rules` with one in `StorageRulesTest`.
  - Firestore repository tests get clients from `emulatorClient` and users from `signInNewUser` (in `androidTest/.../testing/`). Don't terminate those clients in `@After`: they stay open across tests, because a new client costs about a second per test on CI. Terminate only a client the test needs closed, under an app name of its own.
- A change to `functions/` comes with tests in `functions/test/`, and passes these, run from `functions/`: `npm ci`, `npm run typecheck`, `npm run build`, `npm run test:emulator` and `npm run test:coverage`. `test:emulator` starts the Firestore emulator (it needs the Firebase CLI and Java 21, like the emulators above), runs the Jest tests and stops it; `npm test` runs them against emulators you already started. `test:coverage` also enforces the 90 % line and branch bar in `jest.config.js`, which neither the CI nor Sonar measures for `functions/`.
  - A new function goes in its own file under `functions/src/` and is exported from `functions/src/index.ts` (see the README's "Cloud Functions").
  - Its tests mock only `sendToUser` and keep the rest of the module: `jest.mock("../src/notify", () => ({ ...jest.requireActual("../src/notify"), sendToUser: jest.fn() }))`. Mocking the whole module leaves helpers such as `textOf` and `UNNAMED_LEADER` undefined.
  - They take their setup and test data (`initTestApp`, `seedQuest`, `EXPLORER`, `LEADER`, ...) from `functions/test/fixtures.ts` instead of redefining them.
- The CI runs the whole test suite on every pull request and every push to `main`: the Android checks, the instrumented tests and the functions' tests. There are no flags to skip any of it.

## Deploying to Firebase

The CI deploys nothing. Production (`around-67942`) only gets new rules, indexes and functions when a team member deploys them by hand, with the commands in the README's "Cloud Functions" and "Security rules" sections.

- Deploy only when the developer asks you to, after the PR is merged, from an up-to-date `main` (a clean checkout, never a feature branch).
- Before deploying rules, compare the rules live in the Firebase console with the history of `firestore.rules` and `storage.rules` on `main`, so nothing deployed early from a branch is lost, and say what the deploy adds.
- If a rules change refuses data that the released APK still writes, release an APK with the change first and deploy the rules after. Otherwise that write fails on every phone running the old release.
- Deploying needs the Owner or Editor role on the project, as the README's "Who" says, except for a scheduled function such as `notifyChatClosing`. Its deploy also sets who may invoke it, which needs permission to change IAM policies: Owner has it, Editor doesn't, so with Editor that function's deploy fails while the others succeed.
- Composite indexes are in `firestore.indexes.json`, which `firebase.json` names. The emulator doesn't check them, so a query that passes every test can still fail in production. Deploy a changed index with the README's "Indexes" command, under the rules above.
- TTL policies are managed in the console (see the README's "Firebase configuration"), and the repository doesn't track them. Firestore stores them as field overrides, and `firestore.indexes.json` lists none, so an index deploy can offer to delete them, with any index made in the console. Before deploying indexes, compare the file with `firebase firestore:indexes --project around-67942`, answer no to any prompt to delete, and never pass `--force`, which deletes without asking.

## How to work

- Make one **bounded, reviewable** change per PR. If it sprawls across unrelated files, split it.
- Read the failing tests carefully and iterate until `./gradlew check` passes.
- Stage only the files you changed; never `git add .` or `git add -A` (it can pull in local config like `local.properties`).
- Dependencies are locked. After adding or changing a dependency or plugin version in `gradle/libs.versions.toml`, run `./gradlew :app:dependencies --write-locks` and commit the updated `*.lockfile` files with the change; otherwise the build fails with "Dependency version enforced by Dependency Locking".
- Commit messages follow Conventional Commits: `type(scope): subject`, with type one of `feat`, `fix`, `chore`, `docs`, `test`, `refactor`, `style`, `ci`. The subject is lowercase, imperative, at most 50 characters after the prefix, with no trailing period (e.g. `feat(auth): add user authentication`). Add a blank line to separate it from the body. Add a body wrapped at 72 characters when the subject is not enough.
- **Acknowledge your contributors** at the top of the file: credit the AI that wrote it with a `Co-authored-by` line. Acknowledge contributions on commit messages as well with a `Co-authored-by` line at the end of the commit message. An AI agent is a contributor, so credit it.

## Pull requests

- Branch from an up-to-date `main`. Name the branch `type/short-desc`, after the kind of change (`feature`, `fix`, `refactor`, `test`, `docs` or `chore`) and what it does. The issue number is optional: `feature/chat-screen` and `feature/735-chat-route` are both fine.
- Fill in the PR template (`.github/pull_request_template.md`, which GitHub puts in the description): `Closes #<issue>`, what changed, how to test, and its checklist. The PR title follows the commit format.
- The PR's author is its assignee: assign yourself when you open it.
- Line coverage of the new Android code is at least 95 %, as SonarCloud's "Line coverage on new code" for the PR measures it (the Sonar bot's comment counts branches too, so it can show less). If it is lower, the description says why. `functions/` has its own 90 % bar, above.
- A large change (over about 15 files, shared architecture, or renames and moves) gets the `large-change` label and two reviewers, as the template's checklist says.
- A UI change comes with screenshots of the changed screens, in light and dark mode.
- Answer every review comment. The reviewer resolves their own comment once its fix is pushed and checked, or the answer settles it; the author doesn't. Never merge a PR with an unresolved comment: GitHub doesn't block it, so check.

## Skills

`.github/skills/` holds the team's agent skills, one folder per skill with a `SKILL.md`. `pr-review` is the PR checklist: go through it before opening a PR and when reviewing one. `tutorial-flows` is the checklist for adding or changing a tutorial flow, a tutorial target or sandbox data; `docs/tutorials.md` explains how tutorials are built. If your tool doesn't load skills from `.github/skills/`, read the `SKILL.md` yourself.

## Code style

- Use **camelCase** for functions, variables and properties (e.g. `userName`, `fetchTasks()`).
- Use PascalCase for classes, objects and composables (e.g. `TaskViewModel`, `TaskScreen`).
- Use UPPER_SNAKE_CASE for constants (e.g. `MAX_RETRIES`).

## Your role

You provide the goal, the context, the acceptance criteria and the permissions. The agent plans, acts and observes. **You review the diff, and you own every line you submit.** "The agent wrote it" is not a defence.
