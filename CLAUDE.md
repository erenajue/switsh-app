# CLAUDE.md

Guidance for Claude Code when working in this repository.

The Switsh-wide conventions are in the workspace `CLAUDE.md`, one directory up (`../CLAUDE.md`): HTTP headers, idempotency, timeouts and retries, error format, security and the git workflow. Claude Code loads it automatically. This file adds only what is specific to switsh-app.

## Project overview

`switsh-app` is the Switsh Android client. All UI experience is described in the application prototype, in the `prototype/` directory. The business requirements are in `specifications.md` (v4.1; `.github/specifications.md` is an identical copy). `task.md` lists what is done and what remains.

| Backend | Client | Status |
|---|---|---|
| `switsh-onboarding` | `domains/onboarding/api/OnboardingApiClient.kt` | Registration through KYC/KYB status |
| `switsh-account` | `domains/accounting/api/AccountingApiClient.kt` (contract in `accounting-api.yml`) | Wallets, sub-accounts |
| `switsh-pay` | None yet | `domains/payments` holds only a KYC limit placeholder |

## Tech stack

- Kotlin on Android (minSdk 33, targetSdk 37), Java 17.
- SQLite as the internal database (`data/LastConnectionDatabase.kt`).
- Ktor as the REST client library (OkHttp engine, Gson serialization), with `ktor-client-mock` in tests.
- Kotlin coroutines.
- Screens are generated from the prototype: `tools/prototype-converter` (`node convert.js`) writes `assets/screens.json` and the `ic_*.xml` icons.

## Repository layout

```
app/src/main/java/com/switsh/app/
  domains/               # one package per backend domain: onboarding/, accounting/, payments/
    */api/               # Ktor clients and their contracts
  screens/               # fragments and navigation
  ui/                    # block renderer, UI kit
  model/                 # screen models parsed by Gson
  data/                  # SQLite
app/src/test/java/       # JVM unit tests; API client tests in com/switsh/clients/
prototype/               # HTML prototype, the source of the UI
tools/prototype-converter/   # generates screens.json and icons from the prototype
docs/LEARNINGS.md        # crash causes and pitfalls met so far
specifications.md, task.md, README.md, RUNME.md
```

## Common commands

```bash
./gradlew assembleDebug        # build
./gradlew installDebug         # install on a connected device or emulator
./gradlew testDebugUnitTest    # JVM unit tests
cd tools/prototype-converter && node convert.js   # regenerate screens and icons
```

`RUNME.md` covers the local setup.

## Coding conventions

### Split into separate files

- Any large class, or one with real logic (a ViewModel, repository, service, or Activity/Fragment). Each gets its own file named after it.
- Unrelated classes that just happen to be used in the same screen or feature.
- Anything that grows past a few hundred lines, where finding things starts to get tedious.
- Public types that other modules or features depend on, so they are easy to find by name.

### Naming

- A file with a single class is named after that class (`UserRepository.kt`).
- A file with several declarations gets a descriptive UpperCamelCase name for its contents, such as `UserModels.kt` or `NetworkErrors.kt`.
- Variables use camelCase (`accountId`), not snake_case.

### Gson models

Classes parsed by Gson stay plain data holders: no `lazy`, no initialized private properties, no `init` blocks, and nullable optional fields. `docs/LEARNINGS.md` explains why.

## Calling the backend

The shared HTTP rules apply. In this app:

- Ktor calls have a 10-second request timeout.
- Every REST call requires an authentication token (`Authorization: Bearer <token>`). Tokens are meant to last no more than 7 minutes, so ask the token provider for one on each call rather than keeping it.
- Every call carries an `X-Correlation-Id` header, reads included.
- Every non-idempotent write carries an `Idempotency-Key`. Use a new UUID per user action, and reuse it when the same action is retried. Account's API doesn't declare one yet.
- Never log the bearer token. The clients mask it.
- Error bodies differ by backend: onboarding answers `problem+json`, and account answers `{"error": {code, message, fields, severity}}`. Handle each in its client.

## Testing

- JVM unit tests live in `app/src/test`. API clients are tested against `ktor-client-mock`.
- Reproduce parsing and model crashes as JVM unit tests: it's faster than a device run.
- Every bug fix comes with a test that fails before the fix.
- Before saying a task is finished, run `./gradlew testDebugUnitTest assembleDebug`.

## Do / don't for Claude

**Do**
- After a task from `task.md` is complete:
  - mark the task as completed in `task.md`;
  - update `README.md` if necessary.
- Record new crash causes and pitfalls in `docs/LEARNINGS.md`. This repo has no `NOTES.md`.
- Keep changes small and focused; one concern per change.

**Don't**
- Don't edit `assets/screens.json` or the generated `ic_*.xml` icons by hand. Rerun the converter.
- Don't build UI that departs from the prototype without asking.

## Git

- Branches, commits and merge requests follow the shared workflow.
- There is no CI workflow (`.github/` holds docs and a modernization assessment). The checks under Testing are the gate.

## Useful references

- Platform-wide conventions: `../CLAUDE.md`
- Requirements: `specifications.md`; tasks: `task.md`
- UI: `prototype/`
- Local setup: `RUNME.md`
- Pitfalls: `docs/LEARNINGS.md`
- Backend contracts: `domains/accounting/api/accounting-api.yml`; onboarding's `openapi.yaml` in `../switsh-onboarding`
