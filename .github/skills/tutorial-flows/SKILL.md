---
name: tutorial-flows
description: AroundApp tutorial flows (practice quests on the real app). Use when adding, changing or removing a tutorial flow, a tutorial target, or sandbox data.
---

<!-- Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com> -->
<!-- Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com> -->

# Tutorial flows

**Status: not built yet (#803).** The engine, the sandbox and the flow tests this checklist names don't exist until G5.2 to G5.6 (#790 to #794) merge. Until then, use it only to review the design in `docs/tutorials.md`, not to add a flow.

A tutorial runs the **real screens and ViewModels** against an in-memory
sandbox, never Firebase. Read `docs/tutorials.md` first: it explains the app
container, the sandbox, the engine and why each is built that way.

## Before you start
- [ ] You know the flow's role (explorer or venue), what the user practises, and its steps in plain words
- [ ] Each step ends on **something that happened** (sandbox data, or a target on screen), never on a tap callback

## Adding a flow
- [ ] One file, `ui/tutorial/flows/<Name>.kt`, built with `tutorial(id, version, role) { ... }`
- [ ] `id` is kebab-case and never reused; `version` starts at 1
- [ ] Registered in `TutorialCatalog` for its role
- [ ] `scenario` seeds only what the flow needs, placed relative to `origin`
- [ ] The other side (venue or party) is an **actor** acting through the world's server-side actions, with a delay
- [ ] Every step has an instruction string, a `perform` list a user would do, and a condition
- [ ] Texts in `res/values/tutorial_strings.xml`, under a comment naming the flow; practice data is visibly practice ("Practice Café")

## Targets
- [ ] A step points at a `TutorialTarget`, never at a test tag or coordinates directly
- [ ] A new target gets the element's existing test tag, and `Modifier.tutorialTarget(...)` on that element; nothing else in the screen changes

## Sandbox
- [ ] Screens get repositories only from `LocalAppContainer`; a new factory takes the container as a required parameter, never a provider
- [ ] New data goes into `SandboxWorld` and the `Sandbox*Repository` concerned, with unit tests
- [ ] Sandbox classes are production code: named `Sandbox*`, no test switches, no `Fake*` names

## Changing a flow
- [ ] Changing what it asks of the user? Bump its `version`
- [ ] Renaming or removing a target? Update every flow using it (the flow device test fails otherwise)

## Done
- [ ] `./gradlew ktfmtCheck check` passes, including `checkProvidersOnlyInContainer`
- [ ] `./gradlew connectedDebugAndroidTest` passes: `TutorialFlowsDeviceTest` plays every flow to its end, and `TutorialIsolationDeviceTest` finds nothing written to Firestore
- [ ] Light and dark screenshots of each new step in the PR
