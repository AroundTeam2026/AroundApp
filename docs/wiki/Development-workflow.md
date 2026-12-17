<!-- Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com> -->

# Development workflow

This page follows one task from the board to an APK on a phone: how we plan a sprint, pick a task, branch, test, open a PR, get it through CI, SonarCloud and review, merge it, and release it. The steps are short and link the files with the details, so they stay true when the rules change:

- [`AGENTS.md`](https://github.com/AroundTeam2026/AroundApp/blob/main/AGENTS.md): the rules for everyone who writes code here, people and agents.
- The README's [Contributing](https://github.com/AroundTeam2026/AroundApp#contributing): the short version of this page.
- [The agentic pipeline](https://github.com/AroundTeam2026/AroundApp/wiki/Agentic-pipeline): how we use AI agents at each step.

```mermaid
flowchart LR
    A["Sprint planning<br/>issues + tracker"] --> B["Pick a<br/>green box"]
    B --> C["Branch from<br/>main"]
    C --> D["Code and test<br/>locally"]
    D --> E["Pull request"]
    E --> F["CI and<br/>SonarCloud"]
    E --> G["Pre-assigned<br/>reviewer"]
    F -->|red| D
    G -->|comments| D
    F --> H["Merge into main"]
    G --> H
    H --> I["Deploy rules or<br/>functions, if changed"]
    H --> J["Release the APK"]
```

## 1. Sprint planning

A sprint usually lasts one week, from one Friday meeting to the next. The Product Owner splits the sprint's user stories into tasks, each a GitHub issue made from the [Task template](https://github.com/AroundTeam2026/AroundApp/blob/main/.github/ISSUE_TEMPLATE/task.md):

- **Part of:** the user story it belongs to
- **Type:** must have, should have or stretch, and an **Estimate** in hours
- **Description:** what to do and why
- **Done when:** the acceptance criteria, as boxes the work is checked against

The issues go on the [Scrum board](https://github.com/orgs/AroundTeam2026/projects/1), where the [Sprint Backlog](https://github.com/orgs/AroundTeam2026/projects/1/views/3) view shows the current sprint with its Status, Priority, Task Type, Estimated Time and assignee. Each task is small enough for one reviewable PR. A vague issue gives a vague PR, with an agent even more than with a person.

## 2. The sprint tracker

On top of the board, we follow the sprint on a tracker that [Ferit](https://github.com/ferido1510) built. Its tagline says how to use it: *"Grab a green box, turn it grey, unblock your friends."*

<img src="https://github.com/user-attachments/assets/37449635-9746-4aa2-8b66-d8760e54e9f6" width="1000" alt="The sprint tracker in Sprint 9, with the card of #886 open">


- **The grid:** one row per assignee, one column per reviewer. Every issue is a box at the crossing of who does it and who reviews it, so **each issue has its reviewer from the start**. Reviewers are spread so that everyone reviews about as much (the counts under each name). Tasks with no code, such as a bug-bash, go in the **No review** column, and their assignee marks them done.
- **The colours:**

  | Colour | Means |
  |---|---|
  | Green | Free: you can start it now |
  | Red | Blocked by a task that isn't done |
  | Yellow | In progress |
  | Blue | In review |
  | Grey ✓ | Done |

- **The card:** hovering a box shows what blocks it and what it blocks, each with the reason, the files it touches, and a verdict such as "You can start it now, but it can only be completed once #873, #874 are done". A ⚠ on a box flags a blocker that still stands.
- **Soft and hard blocks:** a **soft** block means you can start against the placeholder or the interface written in both issues, and merge after the blocking task. A **hard** block means you wait for it.
- **The overview:** sprint progress (done, in progress, in review), the must-haves done, counters for blocked, free, in progress, in review, done and deferred tasks, and a leaderboard of who finished what.

### Raising a blocker

The tracker shows what is blocked, but a person raises it: **at the standup**, or **on the team's WhatsApp** if it can't wait for the next one. Say which task is blocked and by what. The owner of the blocking task answers with when it will be done, or agrees on a placeholder so the other can start against it. When plans change (a swap, a new task, a new estimate), the tracker's data is updated from the board, as in [#780](https://github.com/AroundTeam2026/AroundApp/issues/780).

## 3. Pick a task

1. Take a **green box** in your row. Must-haves come before stretch tasks.
2. Assign the issue to yourself on GitHub if it isn't already, and move it to **In progress** on the board.
3. Note your reviewer: the column your box is in.
4. Read the issue's "Done when" list. If a point is unclear, ask in the issue or at the standup before writing code.

## 4. Create a branch

Branch from an up-to-date `main`:

```sh
git switch main
git pull
git switch -c fix/853-explore-quests-from-my-chats
```

Name the branch `type/short-desc`, after the kind of change (`feature`, `fix`, `refactor`, `test`, `docs` or `chore`) and what it does. The issue number is optional: `feature/chat-screen` and `feature/735-chat-route` are both fine.

## 5. Code and test

Write the change and its tests, following [`AGENTS.md`](https://github.com/AroundTeam2026/AroundApp/blob/main/AGENTS.md): its "Architecture rules" for where the code goes and its "Definition of done" for what has to be true before you open the PR. If you work with an agent, the [agentic pipeline](https://github.com/AroundTeam2026/AroundApp/wiki/Agentic-pipeline) shows how to prompt it, agree on its plan and review its diff.

Run the checks the CI runs, before you push:

| You changed | Run |
|---|---|
| Any Kotlin code | `./gradlew ktfmtCheck check` (formatting, unit tests, lint, and no fakes in `app/src/main`). `./gradlew ktfmtFormat` fixes the formatting. |
| Code covered by device tests (`androidTest/`: repositories, rules, maps, end-to-end journeys) | `./gradlew connectedDebugAndroidTest`, with an Android emulator and the Firebase emulators running. See the README's [Firebase emulators](https://github.com/AroundTeam2026/AroundApp#firebase-emulators) for the exact command. |
| `firestore.rules` or `storage.rules` | A test in `FirestoreRulesTest` or `StorageRulesTest`, then the device tests above |
| `functions/` | From `functions/`: `npm ci`, `npm run typecheck`, `npm run build`, `npm run test:emulator` and `npm run test:coverage` (90 % bar) |
| A dependency in `gradle/libs.versions.toml` | `./gradlew :app:dependencies --write-locks`, and commit the `*.lockfile` files |

## 6. Commit

Commit messages follow Conventional Commits: `type(scope): subject`, lowercase, imperative, at most 50 characters after the prefix, no trailing period. Credit AI help with a `Co-authored-by` line at the end of the message, and at the top of each file it helped write.

```text
fix(nav): show map from chat opened in my chats

Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
```

Stage only the files you changed (`git add <file>`), never `git add .`: it can pull in local files such as `local.properties`.

## 7. Open the pull request

Push the branch and open a PR to `main`. Do it early enough: the course asks for each PR to be **ready for review at least 24 h before the end of the sprint**, and merged before it ends.

1. **Title:** the commit format, e.g. `fix(nav): show map from chat opened in my chats`.
2. **Description:** GitHub fills in the [PR template](https://github.com/AroundTeam2026/AroundApp/blob/main/.github/pull_request_template.md). Fill in each part: `Closes #<issue>`, what changed, the review focus, how to test, and the checklist. Tick only the boxes that are true.
3. **Assignee:** yourself.
4. **Reviewer:** the one from your box's column on the tracker.
5. **Screenshots:** for a UI change, the changed screens in light and dark mode.
6. **Large change** (over about 15 files, shared architecture, or renames and moves): the `large-change` label and two reviewers, with the exception in the template.
7. Move the issue to **In review** on the board.

Before asking for a review, go through the [PR checklist](https://github.com/AroundTeam2026/AroundApp/blob/main/.github/skills/pr-review/SKILL.md) yourself: it is exactly what your reviewer will check. You own every line you submit, including those an agent wrote.

## 8. CI

[`ci.yml`](https://github.com/AroundTeam2026/AroundApp/blob/main/.github/workflows/ci.yml) runs on every push to a PR and every push to `main`. Its jobs run in parallel:

| Job | What it does |
|---|---|
| Format, lint and unit tests | `ktfmtCheck`, `check` (unit tests, lint, no fakes in the APK) |
| Cloud Functions | Type-checks, builds and tests the Cloud Functions on the Firestore emulator |
| Instrumented tests (4 shards) | Boots an Android emulator and the Firebase emulators, and runs the device tests, split over 4 jobs |
| **CI** | Waits for the others, merges their coverage and uploads it to SonarCloud. It is green only when all of them are, and it is the check `main` requires. |

A new push cancels the PR's older run. If CI is red, open the failed job's log. The usual causes are in [Troubleshooting](#troubleshooting). If a test fails on `main` too, or passes on a rerun, it is flaky: open an issue for it, as in [#800](https://github.com/AroundTeam2026/AroundApp/issues/800), instead of rerunning until it passes.

## 9. SonarCloud

The CI job uploads the coverage to [SonarCloud](https://sonarcloud.io/project/overview?id=AroundTeam2026_AroundApp), which comments on the PR. Before merging:

- **No new issue.** Fix every one, even the trivial ones. A false positive gets `// NOSONAR` on its line, with a comment above it that says why.
- **Line coverage on new code is at least 95 %**, as SonarCloud's "Line coverage on new code" measures it. The bot's comment counts branches too, so it can show less. If it is lower, the PR description says why.
- **No duplicated code.** Reuse or extend an existing function or composable.

## 10. Review

The [PR checklist](https://github.com/AroundTeam2026/AroundApp/blob/main/.github/skills/pr-review/SKILL.md) is also an agent skill (`pr-review`), and we update it every milestone with the new coverage bar and the coaches' feedback.

**The reviewer** goes through the [PR checklist](https://github.com/AroundTeam2026/AroundApp/blob/main/.github/skills/pr-review/SKILL.md), within 24 h of the PR being ready:

- Starts with what the PR does well, then leaves inline comments, each tagged with its kind (e.g. **Suggestion:**, **Nit:**), saying what is wrong, why, and how to fix it.
- Checks how the change fits the rest of the app, not only the diff.
- Approves only code they understand and could explain.
- Resolves their own comment once its fix is pushed and checked, or the answer settles it.

**The author:**

- Answers every comment, with the commit that fixes it, or why it stays as it is.
- Never resolves a reviewer's comment.
- Ticks each "Done when" box on the issue once the code meets it.

A push after an approval dismisses it, so the reviewer checks the fix and approves again.

## 11. Merge

The `protect-main` ruleset lets a PR into `main` only with:

- the **CI** check green, and
- **one approval** given after the last push.

GitHub does **not** block a merge with unresolved comments, so check them yourself: **never merge a PR with an unresolved comment.** The author merges. `Closes #<issue>` closes the issue, and the issue moves to **Done** on the board and turns grey on the tracker, which may turn a teammate's box green.

## 12. Deploy rules or functions

The CI deploys nothing. If the PR changed `firestore.rules`, `storage.rules`, `firestore.indexes.json` or `functions/`, production only gets the change when a team member with the Owner or Editor role deploys it by hand, after the merge, from an up-to-date `main`. The commands are in the README's [Cloud Functions](https://github.com/AroundTeam2026/AroundApp#cloud-functions), [Security rules](https://github.com/AroundTeam2026/AroundApp#security-rules) and [Indexes](https://github.com/AroundTeam2026/AroundApp#indexes). Announce the deploy on the team's WhatsApp, then check it in the Firebase console.

Read `AGENTS.md`'s [Deploying to Firebase](https://github.com/AroundTeam2026/AroundApp/blob/main/AGENTS.md#deploying-to-firebase) first: a rules change that refuses what the released APK still writes waits for a new APK, and an index deploy must not delete the TTL policies.

## 13. Release the APK

We release an APK from `main` at the end of each sprint:

1. **Bump the version** in a PR: `versionName` and `versionCode` in `app/build.gradle.kts`, e.g. `chore(release): bump to 0.1.5` ([#862](https://github.com/AroundTeam2026/AroundApp/pull/862)).
2. **Check the rules, indexes and functions on `main` are deployed**, so the new APK doesn't write what production refuses.
3. **Run the release:** in [Actions](https://github.com/AroundTeam2026/AroundApp/actions/workflows/release.yml), pick **Release APK**, then **Run workflow** on `main`. [`release.yml`](https://github.com/AroundTeam2026/AroundApp/blob/main/.github/workflows/release.yml) runs `check`, builds the APK with the team's shared debug keystore, tags it `v<versionName>` and publishes it on [Releases](https://github.com/AroundTeam2026/AroundApp/releases). It refuses a version that is already released.
4. **Try it on a real phone:** install it and sign in with Google.
5. **Update the wiki's [Home](https://github.com/AroundTeam2026/AroundApp/wiki):** its "APK — latest" section links the new release.

## A real example: #853, from issue to v0.1.5

On 3 Dec, a bug: "Explore quests" in a chat opened from **My chats** didn't show the map.

1. **Issue:** [#853](https://github.com/AroundTeam2026/AroundApp/issues/853) described the cause and a fix to check, and four "Done when" boxes, including the test that must cover the path.
2. **Branch:** `fix/853-explore-quests-from-my-chats`, from `main`.
3. **PR:** [#854](https://github.com/AroundTeam2026/AroundApp/pull/854), `fix(nav): show map from chat opened in my chats`, opened 16 minutes after the issue, with the template filled in and the author assigned.
4. **Review:** the reviewer approved, with a suggestion that caught a real bug: [from another tab, the Map tab's saved back stack came back](https://github.com/AroundTeam2026/AroundApp/pull/854#discussion_r4790435131), so "Explore quests" could still land on **My chats**.
5. **Fix:** the author answered the comment and pushed `51de8921`. The push dismissed the first approval, and the reviewer checked the fix and approved again.
6. **Merge:** with CI green and every "Done when" box ticked, less than two hours after the issue was opened.
7. **Release:** the version bump [#862](https://github.com/AroundTeam2026/AroundApp/pull/862) was merged and **Release APK** run on `main` the same night, and the fix shipped in [v0.1.5](https://github.com/AroundTeam2026/AroundApp/releases/tag/v0.1.5).

## Your first contribution

1. Get access: send your email to [Ferit](https://github.com/ferido1510), who adds your row to the tracker and sends you its link, and ask the Scrum Master to add you to the GitHub organization and the team's WhatsApp group.
2. Set up the project with the README's [Getting started](https://github.com/AroundTeam2026/AroundApp#getting-started), and run `./gradlew check` once to see it green.
3. Read [`AGENTS.md`](https://github.com/AroundTeam2026/AroundApp/blob/main/AGENTS.md) and the [PR checklist](https://github.com/AroundTeam2026/AroundApp/blob/main/.github/skills/pr-review/SKILL.md).
4. On the tracker, find a green box in your row, and check its card for blockers.
5. Follow steps 3 to 11 above.
6. Stuck? Say so at the standup or on WhatsApp, not at the end of the sprint.

### If you're an agent

The tracker and WhatsApp are for people. An agent works through GitHub:

1. **Start** from an issue number a human gives you, and read it with `gh issue view <number>`. Picking the box on the tracker is the human's job.
2. **Follow the rules** in [`AGENTS.md`](https://github.com/AroundTeam2026/AroundApp/blob/main/AGENTS.md) and the [`pr-review` skill](https://github.com/AroundTeam2026/AroundApp/blob/main/.github/skills/pr-review/SKILL.md), then steps 4 to 9 above.
3. **Raise a blocker** in a comment on the issue or the PR, saying what is blocked and by what. The human brings it to the standup or WhatsApp.

## Troubleshooting

| Symptom | Fix |
|---|---|
| `ktfmtCheck` fails | `./gradlew ktfmtFormat`, then commit |
| "Dependency version enforced by Dependency Locking" | `./gradlew :app:dependencies --write-locks`, and commit the `*.lockfile` files |
| `check` fails on `checkNoFakesInMain` | A fake is in a source set that ships. Move it to `app/src/testSupport/java` (used by unit and device tests) or `app/src/test` |
| Device tests can't reach the emulators | Start them with `--project demo-project`, and run `./gradlew reverseFirebaseEmulatorPorts` if you test from Android Studio's gutter icons |
| An Auth call fails with "unexpected end of stream" | Start the emulators with the `NODE_OPTIONS` from the README |
| SonarCloud reports a new issue | Fix it, or for a false positive, `// NOSONAR` with a comment saying why |
| Coverage on new code under 95 % | Add tests for the uncovered lines, or say in the description why they can't be tested |
| A test fails, then passes on a rerun | It's flaky: open an issue for it (see [#800](https://github.com/AroundTeam2026/AroundApp/issues/800)) |
