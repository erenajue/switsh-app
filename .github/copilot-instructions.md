# switsh-app – GitHub Copilot Instructions

> Keep this file in step with `CLAUDE.md` (this repo's guidance for Claude Code) and with the Switsh platform conventions in the workspace `CLAUDE.md`. Copilot can't see files outside this repo, so **Calling the backend** below carries the shared rules that apply to the app.

## General

`switsh-app` is the Switsh Android client (Kotlin, minSdk 33, targetSdk 37, Java 17). All UI experience is described in the application prototype, in the `prototype/` directory. The business requirements are in `specifications.md`; `task.md` lists what is done and what remains.

| Backend | Client |
|---|---|
| `switsh-onboarding` | `domains/onboarding/api/OnboardingApiClient.kt` |
| `switsh-account` | `domains/accounting/api/AccountingApiClient.kt` (contract in `accounting-api.yml`) |
| `switsh-pay` | None yet; `domains/payments` holds only a KYC limit placeholder |

## Code writing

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

Classes parsed by Gson stay plain data holders: no `lazy`, no initialized private properties, no `init` blocks, and nullable optional fields. See `docs/LEARNINGS.md`.

### Generated files

`assets/screens.json` and the `ic_*.xml` icons are generated from the prototype by `tools/prototype-converter` (`node convert.js`). Never edit them by hand.

## Technical stack

- SQLite as the internal database.
- Ktor as the REST client library (OkHttp engine, Gson serialization).
- Kotlin coroutines.

## Calling the backend

These follow the Switsh platform conventions:

- Every Ktor call has a 10-second request timeout.
- Every REST call requires an authentication token (`Authorization: Bearer <token>`). Tokens are meant to last no more than 7 minutes, so ask the token provider for one on each call rather than keeping it.
- Every call carries an `X-Correlation-Id` header, reads included.
- Every non-idempotent write carries an `Idempotency-Key`: a new UUID per user action, reused when the same action is retried.
- Never log the bearer token; the clients mask it.
- Error bodies differ by backend: onboarding answers RFC 9457 `problem+json`; account answers `{"error": {code, message, fields, severity}}`. Handle each in its client.
- Money is never a float.

## Testing

- JVM unit tests live in `app/src/test`; API clients are tested against `ktor-client-mock`.
- Every bug fix comes with a test that fails before the fix.
- Before a change is done: `./gradlew testDebugUnitTest assembleDebug`.

## Post task updates

- After a task from `task.md` is complete:
  - Mark the task as completed in `task.md`.
  - Update the `README.md` file if necessary.
- Record new crash causes and pitfalls in `docs/LEARNINGS.md`.

## Git

One branch per task from `main`, named `<type>/<task-ref>`; Conventional Commits (`feat(onboarding): add KYB status screen`); open a merge request to `main` and wait for manual approval.
