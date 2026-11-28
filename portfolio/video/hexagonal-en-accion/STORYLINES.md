# Storylines · Hexagonal architecture in action

Three different films for #190, in words only (HyperFrames `story.md`).

**Decision (user, 2026-11-28):** **A** is video 1 (`script.md`). **B** moves to video 2 ([#191](https://github.com/dawnrock/Proyect-DDD-Claude/issues/191)) as its second half, after the move from layers to hexagonal, so each video keeps one idea. C is not used. All three tell the realistic mode (Auth0 only) and use only facts from the repository.

**The one thing to remember:** the technology at the edge changes; the core stays the same.

**Facts every storyline can use** (checked on 2026-11-28):

- The demo profile opens the accounts of Ada Lovelace, Grace Hopper and Alan Turing; Grace transfers 300 € to Ada and Alan's 1,000 € withdrawal is rejected (`DomainModelRunner`).
- The web (`TransferWebController`), the API (`TransferController`, `POST /api/transfers` with an Auth0 access token) and the CLI build the same `TransferCommand` and call the same input port, `MoneyMovementCommands.transfer`.
- The Auth0 series and the CSP came in five pull requests (#200, #201, #202, #203, #216) that changed **zero** files in `domain` or `application` (`git diff` of each merge).
- 21 ArchUnit rules in `HexagonalArchitectureTests`, plus `DomainIsolationTests`.

---

## A · One transfer, three doors (picked for video 1)

*It follows one real example from start to end, with people the viewer can name, and it ends on a fact the repository proves.*

- **Device and form:** the worked example; one frame that rebuilds. The hexagon never leaves the screen: doors open around it, the transfer travels in, the core decides, the outputs light up.
- **What the viewer sees and feels:** Grace sends 300 € to Ada, three times, through three different doors, and every time the same thing happens inside. Calm, clear, a little satisfying when the three paths merge into one.
- **First two seconds:** the transfer card «Grace → Ada · 300,00 €» slides in, slanted like the web's buttons, over the dark ground; the empty outline of a hexagon draws itself behind it.
- **Beats:** Grace's transfer → the hexagon (domain, application, adapters) → three doors (web with Auth0, REST with an Auth0 token, CLI) merge into `MoneyMovementCommands` → the clock as a fourth door → security at the edge → the core decides (Alan's withdrawal rejected) → interchangeable outputs (Neon / H2 / memory, outbox, tax agency) → the proof (five PRs, zero files in the core) → ArchUnit keeps it so → the one idea and the logo.
- **Look:** the monA Bank ground `#212529`, Tektur titles, Sora labels, code in JetBrains Mono; the hexagon drawn with thin `#5b636b` lines, adapters as slanted parallelograms; turquoise for money in and the path that succeeds, coral for money out and the rejection.
- **Sound:** the user's voice carries it; a very low, steady pulse under it (optional); a soft tick when a door opens.
- **Length:** about 2:15-2:45.

## B · Change the edge, keep the core (moved to video 2, #191)

*The bold one: a before/after told with the project's own history.*

- **Device and form:** life before and after; match cuts. The hexagon holds still in the centre while everything around it is swapped.
- **What the viewer sees and feels:** the same app at three moments: the first version with a login form and H2, then Auth0, PostgreSQL on Neon and a CSP. With each change the edge flips like a card; the centre does not even blink. The viewer feels the stability.
- **First two seconds:** a split frame, «antes» / «ahora», the login form on the left and «Entrar con Auth0» on the right, both pointing at the same hexagon.
- **Beats:** before/now → the hexagon → swap 1: form login → Auth0 → swap 2: H2 → PostgreSQL (and the in-memory double in the tests) → swap 3: no CSP → CSP → the counter «archivos del dominio cambiados: 0» → ArchUnit → the one idea and the logo.
- **Look:** as in A, with a slow «flip» of the slanted parallelograms at each swap; the zero counter in Tektur, large.
- **Sound:** voice; a soft flip at each swap.
- **Length:** about 1:45-2:15. **Risk:** it shows less of how a request travels and leans on the history, which the viewer cannot see in the app.

## C · Inside one request

- **Device and form:** the object is the explanation; an endless zoom. The camera dives from the browser into the request, then into the core, then out to the database.
- **What the viewer sees and feels:** one HTTP request to `POST /api/transfers`, followed like a parcel: the Auth0 token is checked at the door, the request becomes a `TransferCommand`, the command enters the port, the aggregate decides, the outbox writes an event. Each zoom lands on the next layer.
- **First two seconds:** a phone screen with the «Transferir» button pressed; the camera dives into the button.
- **Beats:** the tap → the token at the door → the command → the port → `CheckingAccount` decides → repository and outbox → zoom out to the whole hexagon with the other doors → the one idea and the logo.
- **Look:** as in A, with depth (each layer a darker plane).
- **Sound:** voice; a soft whoosh at each dive.
- **Length:** about 2:00-2:30. **Risk:** one path only; the other doors (web, CLI, the clock) appear only at the end.
