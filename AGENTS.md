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

## Definition of done

- The feature works and matches its acceptance criteria (the acceptance criteria of the user story).
- **All new code comes with unit tests.**
  - A fake goes next to the tests that use it: in `app/src/testSupport/java` if device tests (`androidTest`) use it too, since both test source sets compile that folder, or in `app/src/test` if only unit tests do. Never in a source set that ships, such as `app/src/main` or `app/src/debug` (the released APK is a debug build): `./gradlew check` fails if one is there.
- `./gradlew check` is green (unit tests + lint) and `./gradlew ktfmtCheck` passes (formatting) before you submit.
- Features covered by instrumented tests (under `androidTest/`, e.g. the Firestore repository) must also pass `./gradlew connectedDebugAndroidTest`, with an Android emulator and the Firebase emulator running.
  - Start the Firebase emulators from the repository root as the CI does: `NODE_OPTIONS="--require ./.github/scripts/keep-emulator-connections.cjs" firebase emulators:start --only auth,firestore,storage --project demo-project` (PowerShell: run `$env:NODE_OPTIONS = "--require ./.github/scripts/keep-emulator-connections.cjs"` first, then `firebase emulators:start --only auth,firestore,storage --project demo-project`). They load `firestore.rules` and `storage.rules`. Keep `--project demo-project`: the tests connect to `demo-project`, and without it the emulators take `around-67942` from `.firebaserc`. Keep `NODE_OPTIONS` too: without it, an Auth call made about 5 s after the previous one can fail with "unexpected end of stream"; the script says why.
  - Tests that use Firebase call `FirebaseEmulator.connect()` (in `androidTest/.../testing/`) in their setup, never the real project. They reach the emulators at `127.0.0.1` through `adb reverse`, which `connectedDebugAndroidTest` sets up itself (`reverseFirebaseEmulatorPorts`); never `10.0.2.2`, which Android 17 blocks as local network. Running device tests from Android Studio's gutter icons skips that step, so run `./gradlew reverseFirebaseEmulatorPorts` once after starting an emulator.
  - A change to `firestore.rules` comes with a test in `FirestoreRulesTest`, and a change to `storage.rules` with one in `StorageRulesTest`.
  - Firestore repository tests get clients from `emulatorClient` and users from `signInNewUser` (in `androidTest/.../testing/`). Don't terminate those clients in `@After`: they stay open across tests, because a new client costs about a second per test on CI. Terminate only a client the test needs closed, under an app name of its own.
- A change to `functions/` comes with tests in `functions/test/`, and passes these, run from `functions/`: `npm ci`, `npm run typecheck`, `npm run build` and `npm run test:emulator`. The last one starts the Firestore emulator, runs the Jest tests and stops it; `npm test` runs them against emulators you already started. A new function goes in its own file under `functions/src/` and is exported from `functions/src/index.ts`, and its tests mock `../src/notify` (see the README's "Cloud Functions").
- The CI runs the whole test suite on every pull request and every push to `main`: the Android checks, the instrumented tests and the functions' tests. There are no flags to skip any of it.

## Deploying to Firebase

The CI deploys nothing. Production (`around-67942`) only gets new rules and functions when a team member deploys them by hand, with the commands in the README's "Cloud Functions" and "Security rules" sections.

- Deploy only when the developer asks you to, after the PR is merged, from an up-to-date `main` (a clean checkout, never a feature branch).
- Before deploying rules, compare the rules live in the Firebase console with the history of `firestore.rules` and `storage.rules` on `main`, so nothing deployed early from a branch is lost, and say what the deploy adds.
- If a rules change refuses data that the released APK still writes, release an APK with the change first and deploy the rules after. Otherwise that write fails on every phone running the old release: #758 made a proof's time the server's, and proofs sent from v0.1.4 failed until v0.1.5 came out.
- Deploying a scheduled function, such as `notifyChatClosing`, also sets who may invoke it, which needs `roles/functions.admin` or Owner on the project. Without it, that function's deploy fails while the others succeed.
- TTL policies are set in the Google Cloud console, as the README's "Firebase configuration" says. The repository has no `firestore.indexes.json`, so never deploy `firestore:indexes`: it could delete production's indexes.

## How to work

- Make one **bounded, reviewable** change per PR. If it sprawls across unrelated files, split it.
- Read the failing tests carefully and iterate until `./gradlew check` passes.
- Stage only the files you changed; never `git add .` or `git add -A` (it can pull in local config like `local.properties`).
- Dependencies are locked. After adding or changing a dependency or plugin version in `gradle/libs.versions.toml`, run `./gradlew :app:dependencies --write-locks` and commit the updated `*.lockfile` files with the change; otherwise the build fails with "Dependency version enforced by Dependency Locking".
- Commit messages follow Conventional Commits: `type(scope): subject`, with type one of `feat`, `fix`, `chore`, `docs`, `test`, `refactor`, `style`, `ci`. The subject is lowercase, imperative, at most 50 characters after the prefix, with no trailing period (e.g. `feat(auth): add user authentication`). Add a blank line to separate it from the body. Add a body wrapped at 72 characters when the subject is not enough.
- **Acknowledge your contributors** at the top of the file: credit the AI that wrote it with a `Co-authored-by` line. Acknowledge contributions on commit messages as well with a `Co-authored-by` line at the end of the commit message. An AI agent is a contributor, so credit it.

## Code style

- Use **camelCase** for functions, variables and properties (e.g. `userName`, `fetchTasks()`).
- Use PascalCase for classes, objects and composables (e.g. `TaskViewModel`, `TaskScreen`).
- Use UPPER_SNAKE_CASE for constants (e.g. `MAX_RETRIES`).

## Your role

You provide the goal, the context, the acceptance criteria and the permissions. The agent plans, acts and observes. **You review the diff, and you own every line you submit.** "The agent wrote it" is not a defence.
