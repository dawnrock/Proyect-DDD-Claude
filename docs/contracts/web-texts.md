# Contract: Web texts by language

- **Issue:** [#225](https://github.com/dawnrock/Proyect-DDD-Claude/issues/225) · **Plan:** in the comments of issue [#225](https://github.com/dawnrock/Proyect-DDD-Claude/issues/225)
- **Status:** frozen in the T0 commit
- **Agreed by:** lead (implemented with `/implement-plan`, sequentially, at the user's choice; no team rounds)

Builds on `internationalization.md` (#223: locale per request, bundles, selector) and on #224 (errors translated with `ErrorMessages`). ADR 0029 records the rules.

## No application service

Nothing in `application` or the domain changes: the texts belong to the web adapter.
- **Templates** read their keys with `#{…}`.
- **The web controllers** build their outcome notices with the shared translator `adapter.in.ErrorMessages#text(key, args…)`. It is a bean of `LocaleConfiguration`, so every `@WebMvcTest` already has it.

## Keys

The keys are lower kebab case, with one prefix per screen or concept:

| Prefix | What |
| ------ | ---- |
| `layout.*`, `language.*` | header, selector (#223) |
| `form.*` | labels and buttons shared by several forms («Importe», «Divisa»…) |
| `login.*` | `login.html` (doors and form) |
| `link.*` | `login-link.html` (Auth0 identity linking) |
| `signup.*` | the three wizard steps and `progress.html` |
| `accounts.list.*`, `accounts.new.*`, `accounts.another.*`, `accounts.detail.*` | account screens |
| `transaction.*` | movement labels and statuses on the account detail |
| `segment.<CODE>` | customer segment labels (`RETAIL`, `HIGH_NET_WORTH`) |
| `notice.*` | outcome messages of the web controllers |
| `error-page.*` | 403 and 404 pages |

Texts with data use `{0}`, `{1}`… and double their apostrophes. The static text of a template stays as its prototype value.

**The markup does not change.**
- An element that only holds text gets `th:text="#{…}"`.
- Text that sits next to an icon (`</svg>Volver</a>`) uses Thymeleaf's inline `[[#{…}]]`, so no wrapping `<span>` is added. The existing tests pin that markup.

### Notices (built by the controllers)

| Key | Data | Controller | es |
| --- | ---- | ---------- | -- |
| `notice.deposit.approved` | amount | `DepositWebController` | Ingreso de {0} aprobado |
| `notice.withdrawal.approved` | amount | `WithdrawalWebController` | Retirada de {0} aprobada |
| `notice.withdrawal.rejected` | amount | `WithdrawalWebController` | Retirada de {0} rechazada: el saldo resultante no está permitido para esta cuenta |
| `notice.transfer.approved` | amount, target IBAN | `TransferWebController` | Transferencia de {0} a {1} aprobada |
| `notice.transfer.rejected` | amount, target IBAN | `TransferWebController` | Transferencia de {0} a {1} rechazada: el saldo resultante no está permitido para la cuenta de origen |
| `notice.account.opened` | IBAN, segment label | `OpenAccountWebController` | Cuenta {0} abierta correctamente como {1} |
| `notice.another-account.opened` | IBAN | `AnotherAccountWebController` | Nueva cuenta abierta. Tu IBAN es {0} |
| `notice.account-number.regenerated` | IBAN | `AccountNumberWebController` | Nuevo IBAN asignado: {0} |
| `notice.sign-up.welcome` | IBAN | `SignUpController` | Te damos la bienvenida a monA Bank. Tu IBAN es {0} |

Amounts are formatted by `WebFormat`. Their format by locale comes with #226.

### Labels built in Java

| Key | Used by | es |
| --- | ------- | -- |
| `segment.RETAIL`, `segment.HIGH_NET_WORTH` | `WebFormat.segment(code)`; an unknown code is shown as it is | Minorista, Alto patrimonio |
| `accounts.list.mine` | `AccountDetailView` (back link to the own accounts) | Mis cuentas |

`SegmentLabels` stays only for the CLI log (`DomainModelRunner`), which is internal and not translated.

### Screen keys

Each template task adds the keys of its screen to both bundles: T3 layout and error pages, T4 login and link, T5 sign-up, T6 list and openings, T7 detail. The Spanish text is the template's current text, copied exactly. The English text follows the glossary (`docs/dominio/glosario.md`): Holder, Transaction, Deposit, Withdrawal, Transfer, Retail, High net worth.

## Guard

`TemplatesTextTests` (T8) fails when a template has visible static text, or a `placeholder`/`title`/`aria-label`/`alt` with text, without its `th:` counterpart. Its allow-list covers what is never translated:
- the brand names `monA Bank` and `Auth0`;
- currency codes;
- separators such as `·`;
- prototype values (example IBANs, e-mails, amounts) that a `th:` attribute replaces.

## Changes

- 2026-12-02 (lead, T4): inline `[[#{…}]]` for text next to an icon, after the login tests showed that a wrapping `<span>` changed the pinned markup. T3's error pages were aligned.

- 2026-12-01 (lead, T0). The plan had T0 add every screen key at once, so that two agents could work in parallel without editing the same lines. Since the work runs sequentially, each template task adds its own keys instead. The contract freezes the convention, the notices and the Java labels.
