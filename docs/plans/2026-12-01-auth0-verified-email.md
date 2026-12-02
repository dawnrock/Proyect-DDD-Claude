# Plan: Auth0 sign-up only with a verified e-mail

- **Issue:** [#233](https://github.com/dawnrock/Proyect-DDD-Claude/issues/233)
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-01
- **Status:** in progress
- **Total estimate:** ~55 min (6 tasks)

## Goal

In production the sign-up goes through Auth0 (#198), but monA Bank never checks whether Auth0 verified the e-mail it sends (`email_verified` claim), and the wizard even lets the customer type another one. Anyone can sign up in Auth0 with an e-mail that is not theirs and become a customer with it (OWASP A07; accepted risk of ADR 0012 for the classic sign-up). **Expected:** the Auth0 sign-up only completes with an e-mail Auth0 has verified, and that e-mail is the customer's, fixed (the user's decision of 2026-12-01: "fixed to Auth0's", shown read-only). Linking an existing user (#196) does not change: it is proved with the password, never with the e-mail (ADR 0024).

### Out of scope

- The classic sign-up with a password (local mode and tests only, #199): still without e-mail verification (ADR 0012).
- Sending or resending the verification e-mail: Auth0 does it (Database connection); monA Bank only tells the customer to confirm it and sign in again.
- Changing the e-mail after the sign-up (no such use case yet).

## Context

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `adapter.in` | `PendingIdentity.java` | New component `emailVerified`: true only when Auth0 says `email_verified=true` and the e-mail is not blank |
| `adapter.in` | `LinkedOidcUserService.java` | Fills `emailVerified` from `OidcUser.getEmailVerified()` |
| `adapter.in.web` | `PendingIdentitySession.java` | `renew` keeps `emailVerified` |
| `adapter.in` | `UnverifiedEmailException.java` (new), `CustomerRegistration.java` | `registerWithExternalIdentity` rejects an unverified identity before reserving anything, and the command's e-mail is always the pending identity's |
| `adapter.in.web` | `SignUpController.java`, `SignUpForm.java`, `templates/signup/data.html`, new `templates/signup/verify-email.html` | `GET /signup?auth0` with an unverified identity shows how to confirm it; the e-mail field is read-only in Auth0 mode and a posted value is ignored |
| `resources` | `i18n/messages*.properties` | `error.identity.unverified-email` (es, en), with its sample in `ErrorCatalogueTests` |
| `docs` | `docs/contracts/auth0-sign-up.md`, ADR 0024, `docs/ia/*` | Contract amended (decision log), ADR note, pending item removed for the Auth0 path |

The 15 places that build a `PendingIdentity` (2 in production, 13 in tests) get the new component.

## Tasks

### [x] T1 — The pending identity knows if the e-mail is verified (~10 min)

- **Layer:** adapter.in
- **Files:** `PendingIdentity.java`, `LinkedOidcUserService.java`, `web/PendingIdentitySession.java`, their tests and the test builders
- **Depends on:** —
- **What to do:**
  1. Test first in `LinkedOidcUserServiceTests`: an unlinked identity with `email_verified=true` gives a pending identity marked verified; with `false`, without the claim or without an e-mail, not verified.
  2. Add the component, fill it in `LinkedOidcUserService`, keep it in `PendingIdentitySession.renew` (test), and update the other constructions.
- **Acceptance criteria:**
  - [x] The new tests fail first and pass; the rest stay green.

### [x] T2 — The registration refuses an unverified e-mail and uses Auth0's (~10 min)

- **Layer:** adapter.in
- **Files:** `UnverifiedEmailException.java`, `CustomerRegistration.java`, `CustomerRegistrationExternalIdentityTests.java`, `i18n/messages*.properties`, `ErrorCatalogueTests.java`
- **Depends on:** T1
- **What to do:**
  1. Tests first: an unverified pending identity → `UnverifiedEmailException`, no sign-up slot reserved, no customer, user or link; a verified one with another e-mail in the command → the customer is stored with Auth0's e-mail.
  2. `UnverifiedEmailException` (Translatable, code `error.identity.unverified-email`) and the check in `registerWithExternalIdentity`, next to the expiry check (it does not count for the limits); the command is rebuilt with `pending.email()`.
- **Acceptance criteria:**
  - [x] Tests green after red; the new key exists in Spanish and English and `ErrorCatalogueTests` has its sample.

### [x] T3 — The wizard tells the customer to confirm the e-mail (~10 min)

- **Layer:** adapter.in.web
- **Files:** `SignUpController.java`, `templates/signup/verify-email.html`, `SignUpAuth0Tests.java`
- **Depends on:** T2
- **What to do:**
  1. Test first: `GET /signup?auth0` with an unverified pending identity shows the confirm-your-e-mail page (no form), with a way back to Auth0 to sign in again; a verified one starts the wizard as today. If the registration still throws `UnverifiedEmailException` (identity changed in between), the same page.
  2. Implement it; the page follows the brand UI (ADR 0023).
- **Acceptance criteria:**
  - [x] MockMvc tests green after red. The Auth0-only failures (expired, unverified, already linked) moved from `register` to `registerWithAuth0`, so `register` stays under PMD's cyclomatic-complexity limit.

### [x] T4 — The e-mail is fixed in Auth0 mode (~5 min)

- **Layer:** adapter.in.web
- **Files:** `SignUpForm.java`, `SignUpController.java`, `templates/signup/data.html`, `SignUpAuth0Tests.java`
- **Depends on:** T3
- **What to do:**
  1. Test first: in Auth0 mode the e-mail input is read-only with the new help text, and posting another e-mail does not change the one stored (it is Auth0's).
  2. Read-only input and help text («Es el correo verificado de tu cuenta de Auth0»); the controller keeps Auth0's e-mail in the form whatever is posted.
- **Acceptance criteria:**
  - [x] Tests green after red; the classic wizard is unchanged (its tests stay green).

### [x] T5 — Docs (~10 min)

- **Layer:** docs
- **Files:** `docs/contracts/auth0-sign-up.md`, `docs/adr/0024-oauth2-oidc-auth0.md`, `docs/ia/pendientes.md`, `docs/ia/decisiones.md`, `docs/deploy/render.md`
- **Depends on:** T4
- **What to do:**
  1. Contract: e-mail verified and fixed (decision log entry of 2026-12-01, by the user); ADR 0024: amendment.
  2. `pendientes.md`: the "no e-mail verification" risk stays only for the classic sign-up; owner check that the Auth0 Database connection sends the verification e-mail.
  3. `decisiones.md` and, in the deploy guide, the Auth0 setting to check.
- **Acceptance criteria:**
  - [x] No document says any more that the Auth0 sign-up takes an editable or unverified e-mail (only the historical review-round entry of the contract's change log, now superseded by the 2026-12-01 entry).

### [x] T6 — Review fixes (~10 min)

- **Layer:** adapter.in.web
- **Files:** `SignUpController.java`, `SignUpForm.java`, `SignUpAuth0Tests.java`
- **Depends on:** T5
- **What to do:** the `revisor-ddd` review found no blocking issue (no Auth0 path creates a customer, user or link with an unverified or different e-mail); its improvements:
  1. In Auth0 mode, step 1 ignores the errors of the e-mail the browser sends (`SignUpForm.hasErrorsToFix`): it is Auth0's, read-only, so an empty or tampered value can no longer leave an error the customer cannot fix.
  2. Step 1 reads the pending identity once and goes to `/login?link-expired` if it expired in between (no `NullPointerException`).
  3. Tests for an identity without an e-mail (the page asks to confirm one in Auth0) and for an empty e-mail posted in step 1; imports in alphabetical order. The rule moved to `SignUpForm` keeps `SignUpController` under PMD's `GodClass` limit.
- **Acceptance criteria:**
  - [x] New tests green; `./mvnw verify` green (PMD included).

## Global acceptance criteria

**Specific:**

- [ ] An Auth0 sign-up with `email_verified` false or absent never creates a customer, a user or a link, and reserves no sign-up slot (tests).
- [ ] A completed Auth0 sign-up always stores Auth0's verified e-mail (tests).
- [ ] Linking an existing user and the classic sign-up behave as before.

**Fixed:**

- [ ] All tasks and their criteria are checked.
- [ ] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [ ] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [ ] The phase architecture is respected (dependencies point to the hexagon), verified by ArchUnit.
- [ ] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit: n/a (no domain changes).
- [ ] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [ ] No dependencies added beyond the planned ones (or justified in an ADR).
- [ ] If the API changes: n/a (web only; the REST sign-up is the classic one).
- [ ] Any new business term is in `docs/dominio/glosario.md`: n/a.
- [ ] Documentation written or changed by this plan is in English.
- [ ] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **Decided by the user (2026-12-01):** the e-mail is fixed to Auth0's verified one (option "Fijo al de Auth0"), not editable.
- **Auth0 setting:** if the tenant's Database connection does not send the verification e-mail, nobody can sign up; the owner checks it on Render after the deploy (`pendientes.md`).
- **Social connections:** some identity providers mark the e-mail as verified themselves; Auth0 passes their `email_verified` on, so the rule is the same.
