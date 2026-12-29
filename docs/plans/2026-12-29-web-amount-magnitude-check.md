# Plan: Validate web amount magnitude before expanding it

- **Issue:** [#307](https://github.com/dawnrock/Proyect-DDD-Claude/issues/307)
- **Type:** fix
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-29
- **Status:** in progress
- **Total estimate:** ~45 min (6 tasks)

## Goal

A local pen test showed that web money amounts are expanded before their magnitude is checked. `CommandValidation.requireValidAmount` calls `amount.setScale(2, HALF_UP)` (and `requireValidForeignAmount` the same) **before** comparing against `MAX_AMOUNT`, and the web form DTOs constrain the amount with `@Positive` only. A ~12-byte scientific-notation value such as `1E50000000` forces a multi-million-digit `BigInteger`: a single request occupies a worker thread for tens of seconds, concurrent requests exhaust the heap (`OutOfMemoryError` observed on a 256 MB instance), and an extreme exponent throws an uncaught `ArithmeticException` → HTTP 500. The REST API is already protected by `@DecimalMin`/`@DecimalMax`/`@Digits`.

**Expected after the fix:** an out-of-range amount (by sign, scale, precision or magnitude) is rejected **cheaply**, with the existing `InvalidValueException` / field error, before any `setScale` expansion; the web forms carry the same bound as REST (decisions `decisiones.md` lines 33 and 53: web and REST must share the amount constraints). No `ArithmeticException` reaches the user, and a tiny crafted amount can no longer cause disproportionate CPU/heap work.

### Out of scope

- The REST API and its DTOs (already bounded) and `docs/api/openapi.yaml` (web forms are not part of the contract; REST behaviour does not change).
- `Monolithic` and `master`.
- A global request body-size cap and a per-operation rate limit on movement endpoints: useful defence in depth, but the root-cause fix below already closes the amplification. Noted as an open question for a separate issue.

## Context

The amount reaches `CommandValidation` through the command records' compact constructors (`DepositCommand`, `WithdrawCommand`, `TransferCommand`, `OpenAccountCommand`, `OpenAnotherAccountCommand`, `SignUpCommand`), shared by REST, web and the CLI. Only the **web** entry DTOs lack the magnitude/scale bound. `DepositWebController.toCommand` catches `InvalidValueException` (a subclass of `IllegalArgumentException`) and turns it into a field error, but `ArithmeticException` is not an `IllegalArgumentException`, so it escapes to a 500.

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `application` | `src/main/java/com/dawnrock/ddd/application/CommandValidation.java` | Range-check sign/scale/precision/magnitude with `compareTo` (no expansion) before `setScale`, in `requireValidAmount` and `requireValidForeignAmount`. |
| `application` (tests) | `src/test/java/com/dawnrock/ddd/application/CommandValidationTests.java` | Red test: a huge-exponent amount is rejected with `InvalidValueException`, never `ArithmeticException`, and within a time budget. |
| `adapter.in.web` | `MovementForm.java`, `TransferForm.java`, `SignUpForm.java`, `OpenAccountForm.java`, `AnotherAccountForm.java` | Add `@Digits(integer = 9, fraction = 2)` + `@DecimalMax("999999999.99")` to the amount / initial-deposit field, mirroring REST. |
| `adapter.in.web` (tests) | `DepositWebControllerTests.java`, `SignUpControllerTests.java` | A scientific-notation / over-scale amount is a field error, no 500 and no long processing. |
| `docs` | `docs/arquitectura/threat-model.md` | New availability row (A10:2025 / STRIDE D) for this threat and its measure. |
| `docs` | `docs/ia/estado-del-proyecto.md`, `historial.md` | Issue status and next step; history row. |

No new user-facing text: the codes `validation.amount.max` and `validation.initial-deposit.max` already exist in every `messages_*.properties`. No new business term. No API change.

## Tasks

### [x] T1 — Red test for huge-exponent amounts in `CommandValidation` (~10 min)

- **Layer:** tests
- **Files:** `src/test/java/com/dawnrock/ddd/application/CommandValidationTests.java`
- **Depends on:** —
- **What to do:**
  1. Add a test feeding `new BigDecimal("1E1000000000")` (overflow regime) and a large-but-non-overflow value (e.g. `new BigDecimal("1E50000000")`) to `requireValidMovement` and `requireValidInitialDeposit`.
  2. Assert it throws `InvalidValueException` (the over-max code), **not** `ArithmeticException`, and (optionally) returns within a short `assertTimeoutPreemptively` budget to pin the amplification.
- **Acceptance criteria:**
  - [x] The new test currently **fails** (today it throws `ArithmeticException` / takes long).
  - [x] Method name in English camelCase + `@DisplayName` in Spanish (`src/test/CLAUDE.md`).

### [x] T2 — Range-check before `setScale` in `CommandValidation` (~10 min)

- **Layer:** application
- **Files:** `src/main/java/com/dawnrock/ddd/application/CommandValidation.java`
- **Depends on:** T1
- **What to do:**
  1. In `requireValidAmount`, before `setScale`: reject `amount.signum() <= 0` (positive code) and reject when `amount.scale() < 0 || amount.scale() > digits || amount.precision() - amount.scale() > 9 || amount.compareTo(MAX_AMOUNT) > 0` (max code). Only then `setScale` for the normal range. `compareTo`/`scale`/`precision` do not expand the integer.
  2. Apply the same guard order in `requireValidForeignAmount` (`:117`).
  3. Keep the existing message codes and Spanish comments.
- **Acceptance criteria:**
  - [x] T1 passes; existing `CommandValidationTests` / `CommandValidationCodesTests` stay green.
  - [x] No behaviour change for valid amounts (0.005–999,999,999.99) and for the existing `0.001`→positive-error case.

### [x] T3 — Mirror the REST amount bound on the web form DTOs (~10 min)

- **Layer:** adapter.in (web)
- **Files:** `MovementForm.java`, `TransferForm.java`, `SignUpForm.java`, `OpenAccountForm.java`, `AnotherAccountForm.java`
- **Depends on:** —
- **What to do:**
  1. Mirror the REST DTOs exactly (`MovementRequest` et al. use `@DecimalMin("0.005")` + `@DecimalMax("999999999.99")`, not `@Digits` — `@Digits(fraction=2)` would wrongly reject the accepted `0.005`): replace `@Positive` with `@DecimalMin(value = "0.005", message = "{…positive}")` and `@DecimalMax(value = "999999999.99", message = "{…max}")` on each amount / `initialDeposit` field, keeping `@NotNull` and the validation groups.
- **Acceptance criteria:**
  - [x] The web binding rejects a scientific-notation / over-scale amount as a field error before it reaches the command.
  - [x] `dataCarriersAreRecords` and other ArchUnit rules stay green (forms are classes with Lombok getters/setters, unchanged).

### [x] T4 — Web binding tests (~5 min)

- **Layer:** tests
- **Files:** `DepositWebControllerTests.java`, `SignUpControllerTests.java`
- **Depends on:** T2, T3
- **What to do:**
  1. POST a deposit with `amount=1E50000000` and assert a field error (HTTP 200 re-render), not a 302 and not a 500, and that it returns promptly.
  2. POST the sign-up account step with `initialDeposit=1E1000000000` and assert a field error, not a 500.
- **Acceptance criteria:**
  - [x] Both tests pass; no `ArithmeticException` / 500 for either (sabotage confirmed: reverting both guards makes the sign-up test 500 with `ArithmeticException`).

### [x] T5 — Threat model row (~5 min)

- **Layer:** docs
- **Files:** `docs/arquitectura/threat-model.md`
- **Depends on:** T2, T3
- **What to do:**
  1. Add a row under the web flow (STRIDE **D**, OWASP A10:2025): "A crafted web amount forces disproportionate numeric work (DoS)", measure = magnitude/scale/precision checked before `setScale` and the same `@Digits`/`@DecimalMax` bound as REST on the web forms; status **covered**, linking `CommandValidation` and the form DTOs. Update the A10 map line if needed.
- **Acceptance criteria:**
  - [x] The new row is present and linked; the document stays consistent (English).

### [x] T6 — Project status (~5 min)

- **Layer:** docs
- **Files:** `docs/ia/estado-del-proyecto.md`, `docs/ia/historial.md`
- **Depends on:** T1–T5
- **What to do:**
  1. Note #307 closed and the next step in `estado-del-proyecto.md` (kept short); add the history row.
- **Acceptance criteria:**
  - [x] Status and history updated; CI status check passes.

### [x] T7 — Review corrections (`revisor-ddd`) (~15 min)

- **Layer:** application · adapter.in (web) · config · tests · docs
- **Files:** `CommandValidation.java`, `CommandValidationTests.java`, `ManualEntryForm.java`, `ManualEntryWebControllerTests.java`, `application.properties`, `FormPostSizeLimitTests.java`, `threat-model.md`, `pendientes.md`, `estado-del-proyecto.md`
- **Depends on:** T1–T6
- **What to do:**
  1. Extract the magic number `5L` in `CommandValidation` to a named constant (`ROUND_TO_ZERO_HALF`) — Checkstyle `MagicNumber` failed `./mvnw verify`; fix the comment typo «se redonda».
  2. Add threshold edge-case tests (`0.00499` rejected / `0.005` accepted, JPY `0.5` accepted / `0.49` rejected, foreign-amount round-to-zero).
  3. **Sibling DoS (the reviewer's main finding, user approved closing it now):** the binding parses `new BigDecimal(text)` before validation and that parse is quadratic (~70 s for 2 M digits); cap the form body with `server.tomcat.max-http-form-post-size=64KB` and pin it with `FormPostSizeLimitTests` (`@WebMvcTest` cannot exercise the real connector).
  4. **Sixth web form (user approved):** give `ManualEntryForm` (`amount` + `foreignAmount`) the same bound as `ManualEntryRequest`, with a binding test.
  5. Update W20, `pendientes.md` and the project status to match.
- **Acceptance criteria:**
  - [x] `./mvnw verify` is green (Checkstyle included).
  - [x] A 2 MB form body no longer reaches `new BigDecimal`; `FormPostSizeLimitTests` pins the 64 KB cap.
  - [x] `ManualEntryForm` rejects a huge-exponent amount as a field error (admin-only), service not called.

## Global acceptance criteria

**Specific:**

- [x] A ~12-byte crafted web amount (e.g. `1E50000000`, `1E1000000000`) no longer causes multi-second processing, `OutOfMemoryError` or an HTTP 500; it is a field error / `InvalidValueException`.
- [x] Web and REST apply the same amount bound (`decisiones.md` lines 33, 53).
- [x] A large plain numeric field can no longer tie up a thread: the form POST body is capped at 64 KB.

**Fixed:**

- [ ] All tasks and their criteria are checked.
- [ ] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit + static analysis).
- [ ] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [ ] The hexagonal architecture is respected (dependencies point to the hexagon), verified by ArchUnit.
- [ ] The domain only depends on the JDK (rule D1), verified by ArchUnit.
- [ ] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [ ] No dependencies added beyond the planned ones.
- [ ] API change: n/a (REST unchanged; web forms are not in the contract).
- [ ] New user-facing text: n/a (reuses existing `validation.amount.max` / `validation.initial-deposit.max`).
- [ ] Public and protected production code has its Javadoc in Spanish (the changed `CommandValidation` methods are package-private/private; no new public API).
- [ ] Security: `docs/arquitectura/threat-model.md` updated (ADR 0030).
- [ ] New business term: n/a.
- [ ] Documentation written by this plan is in English.
- [ ] Project status updated: `estado-del-proyecto.md`, `historial.md` (and `decisiones.md` if a decision is recorded).

## Risks and open questions

- The final implementation rejects by `signum`, a round-to-zero threshold (`0,5·10^-digits`, `ROUND_TO_ZERO_HALF`) and `compareTo(MAX_AMOUNT)` — all of which avoid expanding the value — instead of the `precision()`/`scale()` guard the draft sketched; the behaviour matches the old `setScale` version (checked for EUR, JPY and `digits = -1`).
- The request body-size cap landed in this PR as `server.tomcat.max-http-form-post-size=64KB` (T7), after the review showed the plain-number parse was an equal-or-worse DoS. It applies to every form; all of the bank's forms are a few KB.
- Still open, as a possible separate issue: a per-operation rate limit on the movement endpoints (defence in depth; only login and sign-up are limited today, and W13/D3 accept the single-instance, in-memory stance). `ConvertedDepositForm.amount` has no bound but is only a hidden pass-through.
