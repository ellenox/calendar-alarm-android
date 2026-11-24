# AGENTS.md

Standalone Android project instructions. This folder contains its own Gradle build, wrapper, tools, and contributor/release documents. No parent or sibling checkout is required.

Read this first. Then read only the focused document relevant to the task:

- product scope and behaviour -> `PRODUCT.md`
- Android architecture, permissions, lifecycle, reliability, testing -> `architecture.md`

Do not duplicate those documents here.

---

## Product invariants

This is a local-first Android calendar alarm utility.

Unless an approved product change says otherwise:

- no account or OAuth,
- no backend or cloud sync,
- no analytics/advertising SDK,
- no `INTERNET`,
- no `WRITE_CALENDAR`,
- no calendar editing,
- no permanent foreground calendar-observer service,
- no accessibility/overlay workaround,
- no AI meeting classifier.

Android Calendar Provider is the calendar source of truth.

Calendar Alarm owns its alarm lead time.

Calendar reconciliation cancels alarms for occurrences returned as cancelled or declined.

---

## Working process

Before coding:

1. understand the current flow end-to-end,
2. inspect nearby code/tests,
3. read only relevant docs,
4. identify the smallest correct change,
5. write/update behaviour tests,
6. implement,
7. run relevant checks,
8. inspect the diff.

Do not mix unrelated refactors into feature work.

Do not create speculative architecture or TODO frameworks.

Preserve established conventions unless the task intentionally changes them.

For new UI-heavy work, prefer:

```text
UI with fixtures
→ contracts/domain behaviour
→ platform implementation
→ integration/regression tests
```

---

## Coding style

Choose:

```text
simple
→ explicit
→ testable
→ reversible
```

- small functions,
- one clear job per function,
- early returns when clearer,
- intent-revealing names,
- immutable domain values,
- explicit state transitions,
- no hidden global mutable state.

Prefer plain functions for domain behaviour.

Use classes when Android/framework integration or real instance state requires them (`Activity`, `ViewModel`, `Receiver`, `Worker`, `Service`, platform adapters).

Do not create classes merely to group functions.

Avoid generic `Manager`, `Helper`, `Utils`, `Common`, or `Base` abstractions.

Comments explain **why**, a platform constraint, or a non-obvious product rule.

### Kotlin strictness

- keep compiler/static-analysis warnings clean,
- prefer explicit null handling,
- avoid `!!`,
- avoid unchecked casts,
- do not suppress warnings merely to make CI green,
- model meaningful states explicitly rather than with unrelated booleans/nullables.

A suppression or unsafe assertion needs a concrete boundary reason.

---

## Architecture boundaries

```text
UI
 ↓
application use cases
 ↓
pure domain
 ↑
Android platform adapters
```

Rules:

- domain must not import Android APIs,
- UI must not use `ContentResolver`, `AlarmManager`, or DataStore directly,
- receivers/services/workers stay thin,
- `Cursor` never escapes the calendar adapter,
- WorkManager reconciles; it never delivers the exact meeting alarm,
- `ContentObserver` is an optimization while the process lives, not the reliability foundation.

Do not collapse boundaries for convenience. Do not invent layers with no responsibility.

No Hilt/Koin without a demonstrated wiring problem and architecture change. Use the explicit app container in `architecture.md`.

---

## Calendar + alarm rules

Use Android `CalendarContract` only.

- query concrete `CalendarContract.Instances`,
- do not implement recurrence logic,
- run provider queries off the main thread,
- read only fields the feature needs,
- keep meeting classification deterministic and pure,
- do not add hidden title/description/organizer heuristics to fix provider edge cases.

For alarms:

- use `AlarmManager` for the exact trigger,
- use deterministic identity from event ID + instance start,
- make scheduling idempotent,
- make stale triggers harmless,
- evaluate calendar state during reconciliation,
- keep long-lived `PendingIntent` extras minimal,
- run the ringing foreground service only while actively ringing,
- never bypass full-screen intent restrictions with overlays/accessibility.

Do not claim exact timing when exact-alarm access is unavailable.

---

## Permissions + privacy

Least privilege is an invariant.

Any new permission requires:

1. a real product requirement,
2. architecture/doc update,
3. manifest-check update,
4. user explanation where appropriate.

`INTERNET` and `WRITE_CALENDAR` are forbidden by default.

Do not persist or production-log meeting content merely for convenience, including:

- title,
- description,
- attendees,
- location,
- conferencing URL.

Prefer operational counts/status codes.

Store app settings, not a duplicate calendar database.

---

## Dependencies

Every dependency has maintenance and privacy cost.

Before adding one ask:

1. does Android/AndroidX already provide this?
2. can it be implemented clearly in a small amount of code?
3. does the dependency materially simplify the system?
4. is it maintained?
5. does it add permissions, network access, startup work, services, or data collection?

Do not add competing libraries for the same concern.

No Room until persistent relational state is actually required.

No Retrofit/OkHttp while the product has no network stack.

---

## Errors

Expected platform outcomes are explicit application states.

Examples:

- calendar permission denied,
- notifications denied,
- exact alarms unavailable,
- full-screen intent unavailable,
- provider unavailable.

Catch errors only to recover, add useful context, clean up, or translate them into a stable result.

Never silently swallow `SecurityException` or scheduling failure.

Do not use raw exception strings as application contracts.

---

## Tests

Tests are part of implementation.

For core behaviour:

```text
failing test
→ smallest implementation
→ passing test
→ refactor
```

Prioritize tests for:

- meeting classification,
- provider-to-domain mapping,
- trigger-time calculation,
- stable alarm identity,
- reconciliation idempotency,
- moved/cancelled/declined meetings,
- stale-alarm validation,
- snooze/dismiss,
- permission states,
- privacy/manifest invariants.

Test behaviour, not private implementation trivia.

Every meaningful production bug gets a regression test unless explicitly waived.

Use real Android/instrumented tests at platform boundaries when mocks would hide the behaviour being verified.

---

## Repository checks

`./gradlew check` is the canonical local/CI health gate.

It should include:

- formatting,
- static analysis,
- Android Lint,
- unit tests,
- enforced coverage,
- architecture/import checks where practical,
- merged-manifest permission checks,
- build verification.

Use narrow tests while iterating; run the broader gate before completion when practical.

Never claim an unrun check passed.

Before finishing:

1. inspect the diff,
2. remove debug code,
3. verify no secrets/calendar content entered fixtures or logs,
4. verify no unexpected permissions appeared,
5. run relevant checks.

Report files changed, commands/results, skipped checks, and known device/platform limitations.

---

## Decision rule

When uncertain:

```text
smaller change
→ explicit behaviour
→ native platform capability
→ deterministic logic
→ easy test
→ easy rollback
```

Build the smallest correct version of the product defined in `PRODUCT.md`.

## Area checks and release

Run `./scripts/check.sh` from this project (the script also resolves its own path when invoked elsewhere). It runs the canonical local Gradle check plus device-test compilation, release AAB build, and coverage reporting. The app is the root Gradle project; pure domain source/tests live in src/main and src/test. Read DECISIONS.md for agreed scenarios and keep their native tests consistent across projects. Android package/application identity remains unchanged.

Follow `CONTRIBUTING.md` and `RELEASE.md`. Real device/emulator tests, Doze/reboot/OEM behavior, secure signing, Play declarations, privacy/support links, metadata, and license/notice review are separate release requirements. CI release outputs are unsigned unless publisher signing was deliberately configured. Never claim that an AAB build is a Play-ready or approved release.
