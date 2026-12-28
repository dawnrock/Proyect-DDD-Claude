# Plan: All-or-nothing sign-up: customer, user and Auth0 link in one transaction

- **Issue:** [#285](https://github.com/dawnrock/Proyect-DDD-Claude/issues/285)
- **Type:** fix
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-28
- **Status:** done
- **Total estimate:** ~45 min (5 tasks)

## Goal

**Now:** `CustomerRegistration` saves the customer with the account (one transaction), then the user and then the link with Auth0, each on its own. If the user or the link fails, what came before stays: the customer cannot sign in, and signing up again answers "username taken" or "already a customer". **Expected:** the three are saved in one transaction. If any of them fails, nothing remains and the customer can repeat the sign-up with the same data. It covers the Auth0 sign-up (production) and the classic one (local mode).

### Out of scope

- Customers already left half-way in production, if there are any: the plan stops new ones. The query found none (see «Risks and open questions»).
- The administrator's account opening (`openAccount`): it gives a customer a username without creating a user on purpose.
- Linking an existing user in `/login/link` (`ExternalIdentityLinking`): it writes a single row.
- `Monolithic`: frozen.

## Context

Checked on 2026-12-28 with a temporary integration test (H2) that makes `ExternalIdentities.link` fail once:

| Case | Rows left after the failure | Trying again |
| ---- | --------------------------- | ------------ |
| Today, the link fails | customer, account, user, role and 2 outbox events; no link | `UsernameTakenException`; with another username, `DuplicateCustomerException` |
| Today, classic sign-up, the user fails | customer, account and 2 outbox events; no user | not tried |
| The same call inside `UnitOfWork.execute` | none | works |

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `adapter.in` | `CustomerRegistration.java` | The three writes inside one `UnitOfWork.execute`; one place that gives the slot back |
| `application` | `UnitOfWork.java` | Only the Javadoc: units can be nested |
| tests | `SignUpAtomicityTests.java` (new), `CustomerRegistrationTests.java`, `CustomerRegistrationExternalIdentityTests.java`, `CustomerRegistrationRealisticModeTests.java`, `CustomerRegistrationSecurityEventsTests.java`, `TransactionalUnitOfWorkTests.java` | Rollback with the real database; new constructor argument; two rules that change |
| docs | ADR 0012, 0018, 0019 and 0024, `docs/contracts/auth0-sign-up.md`, threat model, project status | The accepted risk goes away |

**Decisions:**

- **`UnitOfWork`, not a `TransactionTemplate` of its own.** `TransactionalUnitOfWork` takes the global lock first and the database connection after. A transaction opened by the adapter would do it the other way round: it would hold a connection while waiting for the lock. The port is reentrant, so the unit of `AccountOpeningCommands.signUp` joins the outer one. The users (`JdbcUserDetailsManager`) and the links (`JdbcClient`) use the same `DataSource`, so they join the same transaction (seen in the test above).
- **`adapter.in` uses an output port of `application`.** Credentials and identities stay out of `application` (ADR 0008 and 0024), so the use case cannot do the three writes. The support in the root of `adapter.in` already coordinates them; now it also marks where the unit starts and ends. It is not a precedent for the REST and web adapters.
- **BCrypt stays outside the unit.** Hashing a password is slow on purpose, and the unit holds the lock of the whole application. The hash is worked out before.
- **A failed sign-up always gives its slot back.** The slot was kept because the customer had been created. Now nothing remains, which is the rule of ADR 0018 («failed sign-ups do not count»). For the same reason, a username taken at the last moment counts for the probing limit like any other.
- **The race of two tabs** (`IdentityAlreadyLinkedException` in the link) also undoes the second sign-up. The web does not change: it goes back to Auth0 and signs in with the user the other tab linked.

## Tasks

### [x] T1 — A failed outer unit undoes the inner one (~5 min)

- **Layer:** application · tests
- **Files:** `src/main/java/com/dawnrock/ddd/application/UnitOfWork.java`, `src/test/java/com/dawnrock/ddd/adapter/out/persistence/TransactionalUnitOfWorkTests.java`
- **Depends on:** —
- **What to do:**
  1. `TransactionalUnitOfWorkTests`: if the outer unit fails after the inner one has finished, what the inner one saved is undone. It is a characterization test: see it fail with `PROPAGATION_REQUIRES_NEW` and revert. (`UnitOfWorkContract` already checks that a nested unit does not block.)
  2. Say in the port's Javadoc that a nested unit joins the outer one: today only the adapter's says it.
- **Acceptance criteria:**
  - [x] The rollback of the outer unit undoes the inner one, and the test has been seen in red.

### [x] T2 — One unit for customer, user and link (~15 min)

- **Layer:** adapter.in
- **Files:** `src/main/java/com/dawnrock/ddd/adapter/in/CustomerRegistration.java`, `src/test/java/com/dawnrock/ddd/SignUpAtomicityTests.java`, the four `CustomerRegistration*Tests.java`
- **Depends on:** T1
- **What to do:**
  1. Red: `SignUpAtomicityTests` (`@SpringBootTest`, H2) with `@MockitoSpyBean` on `ExternalIdentities` and `UserDetailsManager`. Cases: the link fails in the Auth0 sign-up; the user fails in the classic one; the link finds the identity taken by another tab. Each one checks that `customer`, `customer_username`, `checking_account`, `account_owner`, `users`, `authorities`, `external_identity` and `domain_event_outbox` have the same rows as before. The first two also repeat the sign-up with the same data and see it work.
  2. Red: change the three unit tests that fix today's rule: `whenTheCustomerWasCreatedAndTheUserFailsTheSignUpStillCounts` (now the slot comes back), `aUsernameTakenWhileCreatingItDoesNotCountAsProbing` (now it counts) and `aLinkRaceReachesTheCallerAndUndoesNothing` (it reaches the caller; that it is undone is checked by `SignUpAtomicityTests`, because `InMemoryUnitOfWork` has no rollback).
  3. Green: `CustomerRegistration` receives `UnitOfWork`. Order: reserve the slot → check username and password → hash the password → `unitOfWork.execute(signUp, createUser, link)`. All of it inside the `try` that gives the slot back.
  4. Update the Javadoc of the class and of the two methods, and remove the comments that say nothing is undone.
- **Acceptance criteria:**
  - [x] A failure in any step leaves the eight tables as they were.
  - [x] Repeating the sign-up after the failure works, with the same document and username.
  - [x] A failed sign-up does not use the limit's quota.
  - [x] The password is hashed outside the unit.

### [x] T3 — Decisions, contract and threat model (~10 min)

- **Layer:** docs
- **Files:** `docs/adr/0012-customer-self-sign-up.md`, `docs/adr/0018-sign-up-limit.md`, `docs/adr/0019-real-persistence.md`, `docs/adr/0024-oauth2-oidc-auth0.md`, `docs/contracts/auth0-sign-up.md`, `docs/arquitectura/threat-model.md`
- **Depends on:** T2
- **What to do:**
  1. ADR 0019: amendment with the outer unit, why it uses the port and why BCrypt stays out. ADR 0012, 0018 and 0024: short «since #285» notes where they describe the old behaviour.
  2. Contract `auth0-sign-up.md`, step 5: the race undoes the sign-up and gives the slot back.
  3. Threat model: D14 also covers the sign-up, with `SignUpAtomicityTests`; «Last reviewed».
- **Acceptance criteria:**
  - [x] No document says that a failed sign-up leaves the customer or the user behind.

### [x] T4 — Project status (~10 min)

- **Layer:** docs
- **Files:** `docs/ia/estado-del-proyecto.md`, `docs/ia/decisiones.md`, `docs/ia/pendientes.md`, `docs/ia/historial.md`
- **Depends on:** T3
- **What to do:**
  1. `pendientes.md`: remove «Half-finished sign-up» (#198), the failed user creation in «Customer sign-up» (#103) and «Users vs. customers» (#150). The owner check was done during the implementation.
  2. `estado-del-proyecto.md`, `decisiones.md` and a row in `historial.md`.
- **Acceptance criteria:**
  - [x] The three entries are gone and the next step is still the voices of January (#192-#194).

### [x] T5 — Fixes from the review (~5 min)

- **Layer:** application (Javadoc), docs
- **Files:** `AccountOpeningService.java`, `docs/arquitectura/fase-2-hexagonal.md`, `docs/ia/pendientes.md`
- **Depends on:** T4
- **What to do:** what the `revisor-ddd` agent found: the Javadoc of `signUp` still said there is no rollback, the architecture document did not mention the unit, and the cost of BCrypt in failed sign-ups was not written down.
- **Acceptance criteria:**
  - [x] The three texts match the code.

## Global acceptance criteria

**Specific:**

- [x] If any step of the sign-up fails, nothing is saved: no customer, account, user, link or events.
- [x] After a failure, the customer can repeat the sign-up with the same data.
- [x] It holds for the Auth0 sign-up and for the classic one.
- [x] A failed sign-up does not use the sign-up limit's quota.

**Fixed:**

- [x] All tasks and their criteria are checked.
- [x] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit + static analysis).
- [x] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [x] The phase architecture is respected (dependencies point to the hexagon), verified by ArchUnit.
- [x] The domain only depends on the JDK (rule D1): n/a (the domain does not change).
- [x] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [x] No dependencies added beyond the planned ones.
- [x] If the API changes: n/a (`POST /api/customers` keeps its paths, bodies and codes).
- [x] Every new user-facing text has its key in every `messages*.properties` (ADR 0029): n/a (no new texts).
- [x] Public and protected production code has its Javadoc in Spanish (ADR 0036; Checkstyle).
- [x] `docs/arquitectura/threat-model.md` updated (ADR 0030).
- [x] Any new business term is in `docs/dominio/glosario.md`: n/a.
- [x] Documentation written or changed by this plan is in English.
- [x] Project status updated: `estado-del-proyecto.md`, `decisiones.md`, `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **PMD coupling:** `CustomerRegistration` gains a tenth collaborator. If it passes the threshold (20), the creation of the user with its link moves to its own class in `adapter.in`; the baseline is not touched.
- **PostgreSQL vs. H2:** after a failed statement, PostgreSQL rejects any other in the same transaction. Nothing may query inside the unit after a database error; the one query in `createUser`'s `catch` only runs after an `IllegalArgumentException`, which does not come from the database.
- **Customers already half-way in production:** none. Read-only query on Neon on 2026-12-28, at the user's request: the 5 customers have a user, a role and an account, and there are no accounts without an owner. The one customer who signed up without an Auth0 link did it before the Auth0 sign-up existed, so they have the password they chose.
