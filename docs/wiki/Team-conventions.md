<!-- Co-authored-by: OpenAI Codex <noreply@openai.com> -->
<!-- Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com> -->

# Team conventions

Practical coding conventions for AroundApp, with examples from the app itself. Part of [#879](https://github.com/AroundTeam2026/AroundApp/issues/879).

**Start with [AGENTS.md][agents].** Its architecture, testing and contribution rules are mandatory. The [PR checklist][review] adds review requirements. The UI examples below describe existing project patterns rather than introducing new build-enforced rules.

Examples were checked against `main` at [`3717c3e8`][snapshot]; code links are pinned to that revision so their line numbers remain useful. Consult current `AGENTS.md` when making a change. The [development workflow](https://github.com/AroundTeam2026/AroundApp/wiki/Development-workflow) covers the issue-to-release workflow, and the [agentic pipeline](https://github.com/AroundTeam2026/AroundApp/wiki/Agentic-pipeline) how we use AI agents in it.

## Naming and packages

| Kind | Convention from AGENTS.md | Existing example |
|---|---|---|
| Functions, variables and properties | `camelCase` | `onEmailChange(email)` in [AuthViewModel][auth-vm] |
| Classes, objects and composables | `PascalCase` | `AuthViewModel`, `AuthInputValidation`, [AroundAppTheme][theme] |
| Constants | `UPPER_SNAKE_CASE` | `MIN_PASSWORD_LENGTH` in [AuthInputValidation][validation] |

Keep data and repository code in `model/`; keep screens and their ViewModels in the corresponding feature under `ui/`. For example, `model/auth/AuthRepository` and `ui/auth/AuthViewModel` share a feature without mixing their responsibilities.

Use the existing business limit instead of repeating its number: `AuthInputValidation.MIN_PASSWORD_LENGTH` gives the password rule one owner. Name a new value for its purpose; do not create a second constant for the same rule.

## MVVM boundaries

**Rule:** ViewModels depend on repository interfaces, never Firebase or repository implementations. Firebase belongs in the model repositories.

[AuthViewModel][auth-vm] receives an `AuthRepository` in its constructor. [AuthRepository][auth-repo] defines operations and session state without exposing Firebase types. The screen observes the ViewModel's state:

```kotlin
val state by viewModel.uiState.collectAsStateWithLifecycle()
```

That line is from [AuthScreen][auth-screen]. The ViewModel owns form state and validation; the repository owns authentication. This lets tests replace the service without replacing the screen's behaviour.

Keep platform UI effects in the appropriate UI layer: for example, the Google account chooser returns a credential result to the auth ViewModel. It does not make Firebase calls from that ViewModel. The [architecture on Home](https://github.com/AroundTeam2026/AroundApp/wiki/Home) describes the app's platform-specific interactions and exceptions.

**Documentation:** the PR checklist asks for KDoc on public classes and functions. Describe contracts and failure behaviour, not just the function name. [AuthRepository.signInWithEmail][auth-repo] documents email normalisation, case-sensitive passwords and its possible errors.

## Fakes and test source sets

**Rule:** new code comes with unit tests. Reuse an existing fake where it fits, and keep it out of any source set that ships.

| Used by | Location | Existing example |
|---|---|---|
| Unit tests only | `app/src/test/java` | [FakeNotificationRegistration][local-fake] |
| Unit and device tests | `app/src/testSupport/java` | [FakeAuthRepository][shared-fake] |
| Production APK | Never `Fake*.kt` in `main` or `debug` | [checkNoFakesInMain][fake-check] enforces the source-set restriction |

Screens and ViewModel factories read their repositories from the `AppContainer` (`LocalAppContainer.current`), never from a `*Provider`, so a test provides a `TestAppContainer` of fakes with `WithAppContainer`. `checkProvidersOnlyInContainer` in `check` enforces it.

The [Gradle source-set configuration][source-sets] compiles `testSupport` into both test source sets. The release APK is a debug build, so `src/debug` is not a place for test fakes.

In [AuthScreenTest][auth-test], the test creates `FakeAuthRepository`, passes it to `AuthViewModel`, and draws the real `AuthScreen` inside `AroundAppTheme`. No second authentication implementation is added to production to support the test.

**Review requirement:** each test should catch a specific regression. Subscribe before acting on asynchronous flows, use a timeout rather than an unbounded wait, and avoid arbitrary sleeps. Test observable results and failure paths, not only whether an action was clicked.

For example, `failedSignInShowsReadableErrorAndAllowsRetry` in [AuthScreenTest][auth-test] checks the network error, that submission is enabled again, and that retry signs in the expected user. It would catch a form that remains locked after failure.

## UI test tags and accessible semantics

**Project pattern:** keep reusable tags in [C.Tag][tags], apply them to the intended controls, and use them for test actions. Do not scatter copies of tag strings through screens and tests.

The email tag is defined once:

```kotlin
const val AUTH_EMAIL = "auth_email"
```

[AuthScreenTest][auth-test] uses the same identifier:

```kotlin
compose.onNodeWithTag(C.Tag.AUTH_EMAIL).performTextInput("ada@around.test")
```

A tag gives tests a stable target; it does not replace accessibility labels or state. [AuthScreen][auth-copy] also marks its account-type title with `heading()`. Assert visible text when the copy itself is what the test protects.

## Strings, theme tokens and shared UI

**Project pattern:** put user-facing copy in the appropriate `res/values/*.xml` file and read it with `stringResource`; use resource formatting/plurals when needed. Do not embed the English copy in a composable.

[auth_strings.xml][auth-strings] defines `auth_account_type_prompt`. [AuthScreen][auth-copy] renders it with shared typography and a semantic colour:

```kotlin
Text(
    stringResource(R.string.auth_account_type_prompt),
    style = MaterialTheme.typography.titleLarge,
    color = MaterialTheme.colorScheme.onBackground,
)
```

Use `MaterialTheme.colorScheme` for Material roles and [AroundTheme.colors][brand-roles] for Figma roles without a direct Material equivalent. [AroundAppTheme][theme] provides the light/dark palettes; avoid choosing a literal light-only colour inside a screen.

Reuse existing components and tokens before adding another button style or number. [WelcomeContent][welcome] uses `AroundButton`, `AroundTextStyles`, `AroundSpacing` and `AroundTheme.colors.accentText`. [Spacing.kt][spacing] explicitly keeps screen-specific geometry with its screen: not every numeric value needs to become a shared token.

For UI changes, the PR checklist requires matching Figma; the PR template asks for screenshots. Check both light and dark when the component supports both.

## Formatting and verification

**Rule:** run the repository formatter, then the required checks from the app repository root:

```sh
./gradlew ktfmtFormat
./gradlew ktfmtCheck check
```

Instrumented features must also pass `connectedDebugAndroidTest`. Start the Android device/emulator and, for Firebase-backed tests, start Firebase from the repository root in another terminal:

```sh
NODE_OPTIONS="--require ./.github/scripts/keep-emulator-connections.cjs" firebase emulators:start --only auth,firestore,storage --project demo-project
```

Keep `--project demo-project`: the tests connect to `demo-project`, and without it the emulators take the production project from `.firebaserc`.

Then run `./gradlew connectedDebugAndroidTest`. See the [README][readme] for setup. Firebase tests call `FirebaseEmulator.connect()` and use the emulators, never the real project. The Gradle task reverses their ports to device `127.0.0.1`; do not replace this with `10.0.2.2`.

Reuse the shared `emulatorClient` and `signInNewUser` helpers for Firestore tests; do not terminate shared clients in `@After`. A change to `firestore.rules` needs a test in `FirestoreRulesTest`, and a change to `storage.rules` one in `StorageRulesTest`. A change to `functions/` comes with tests in `functions/test/` and has its own 90 % line and branch bar. These are explicit [AGENTS.md][agents] requirements.

When dependency/plugin versions change in `gradle/libs.versions.toml`, run `./gradlew :app:dependencies --write-locks` and include the changed lockfiles. Do not update dependencies for an unrelated task.

The [review checklist][review] requires at least **95% line coverage on new code**, or a justification in the description. Sonar's bot also reports a combined coverage metric that includes branches; read the named line-coverage metric. Report what actually ran, including any missing device or platform verification.

## Commits, scope and contributor credit

**Rule:** make one bounded, reviewable change per PR. Stage explicit filenames, never `git add .` or `git add -A`, so local configuration is not accidentally included.

Branch names: `type/short-desc`, after the kind of change (`feature`, `fix`, `refactor`, `test`, `docs` or `chore`) and what it does. The issue number is optional: `feature/chat-screen` and `feature/735-chat-route` are both fine.

Commit format: `type(scope): subject`. Allowed types are `feat`, `fix`, `chore`, `docs`, `test`, `refactor`, `style` and `ci`. The subject is lowercase, imperative, no trailing period, and at most 50 characters after the prefix. Separate a necessary body with a blank line and wrap it at 72 characters.

A real example is [the profile-picture refactor][commit-example]:

```text
refactor(ui): load profile pictures in viewmodels
```

Credit contributors in the file and commit. Kotlin uses a comment such as `// Co-authored-by: OpenAI Codex <noreply@openai.com>`; Markdown uses an HTML comment, as at the top of this page. The existing commit example and [agentic pipeline](https://github.com/AroundTeam2026/AroundApp/wiki/Agentic-pipeline) use the standard trailer:

```text
Co-authored-by: OpenAI Codex <noreply@openai.com>
```

The [PR template][pr-template] also requires AI acknowledgement in the description. Say what the agent helped with and what was verified. The author still reviews the diff and owns every submitted line.

[agents]: https://github.com/AroundTeam2026/AroundApp/blob/main/AGENTS.md
[review]: https://github.com/AroundTeam2026/AroundApp/blob/main/.github/skills/pr-review/SKILL.md
[snapshot]: https://github.com/AroundTeam2026/AroundApp/commit/3717c3e8762e3d8a8a4c694b0b42411be50209c6
[auth-vm]: https://github.com/AroundTeam2026/AroundApp/blob/3717c3e8762e3d8a8a4c694b0b42411be50209c6/app/src/main/java/com/github/aroundteam2026/aroundapp/ui/auth/AuthViewModel.kt#L85-L109
[validation]: https://github.com/AroundTeam2026/AroundApp/blob/3717c3e8762e3d8a8a4c694b0b42411be50209c6/app/src/main/java/com/github/aroundteam2026/aroundapp/model/auth/AuthInputValidation.kt#L4-L12
[auth-repo]: https://github.com/AroundTeam2026/AroundApp/blob/3717c3e8762e3d8a8a4c694b0b42411be50209c6/app/src/main/java/com/github/aroundteam2026/aroundapp/model/auth/AuthRepository.kt#L7-L39
[auth-screen]: https://github.com/AroundTeam2026/AroundApp/blob/3717c3e8762e3d8a8a4c694b0b42411be50209c6/app/src/main/java/com/github/aroundteam2026/aroundapp/ui/auth/AuthScreen.kt#L125-L132
[auth-copy]: https://github.com/AroundTeam2026/AroundApp/blob/3717c3e8762e3d8a8a4c694b0b42411be50209c6/app/src/main/java/com/github/aroundteam2026/aroundapp/ui/auth/AuthScreen.kt#L230-L248
[auth-test]: https://github.com/AroundTeam2026/AroundApp/blob/3717c3e8762e3d8a8a4c694b0b42411be50209c6/app/src/test/java/com/github/aroundteam2026/aroundapp/ui/auth/AuthScreenTest.kt#L35-L109
[local-fake]: https://github.com/AroundTeam2026/AroundApp/blob/3717c3e8762e3d8a8a4c694b0b42411be50209c6/app/src/test/java/com/github/aroundteam2026/aroundapp/model/notification/FakeNotificationRegistration.kt#L6-L25
[shared-fake]: https://github.com/AroundTeam2026/AroundApp/blob/3717c3e8762e3d8a8a4c694b0b42411be50209c6/app/src/testSupport/java/com/github/aroundteam2026/aroundapp/model/auth/FakeAuthRepository.kt#L9-L19
[fake-check]: https://github.com/AroundTeam2026/AroundApp/blob/3717c3e8762e3d8a8a4c694b0b42411be50209c6/app/build.gradle.kts#L287-L314
[source-sets]: https://github.com/AroundTeam2026/AroundApp/blob/3717c3e8762e3d8a8a4c694b0b42411be50209c6/app/build.gradle.kts#L97-L102
[tags]: https://github.com/AroundTeam2026/AroundApp/blob/3717c3e8762e3d8a8a4c694b0b42411be50209c6/app/src/main/java/com/github/aroundteam2026/aroundapp/resources/C.kt#L81-L96
[auth-strings]: https://github.com/AroundTeam2026/AroundApp/blob/3717c3e8762e3d8a8a4c694b0b42411be50209c6/app/src/main/res/values/auth_strings.xml#L11-L13
[theme]: https://github.com/AroundTeam2026/AroundApp/blob/3717c3e8762e3d8a8a4c694b0b42411be50209c6/app/src/main/java/com/github/aroundteam2026/aroundapp/ui/theme/Theme.kt#L13-L48
[brand-roles]: https://github.com/AroundTeam2026/AroundApp/blob/3717c3e8762e3d8a8a4c694b0b42411be50209c6/app/src/main/java/com/github/aroundteam2026/aroundapp/ui/theme/ThemeColors.kt#L11-L49
[welcome]: https://github.com/AroundTeam2026/AroundApp/blob/3717c3e8762e3d8a8a4c694b0b42411be50209c6/app/src/main/java/com/github/aroundteam2026/aroundapp/ui/auth/WelcomeContent.kt#L53-L89
[spacing]: https://github.com/AroundTeam2026/AroundApp/blob/3717c3e8762e3d8a8a4c694b0b42411be50209c6/app/src/main/java/com/github/aroundteam2026/aroundapp/ui/theme/Spacing.kt#L6-L26
[readme]: https://github.com/AroundTeam2026/AroundApp#readme
[commit-example]: https://github.com/AroundTeam2026/AroundApp/commit/c759b628
[pr-template]: https://github.com/AroundTeam2026/AroundApp/blob/main/.github/pull_request_template.md
