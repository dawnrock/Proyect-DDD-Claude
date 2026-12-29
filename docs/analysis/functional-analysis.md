# Análisis funcional

> **Excepción de idioma:** este documento está en castellano a petición del usuario, como excepción a la convención de escribir la documentación en inglés. No se traduce.

> Estado de la rama `Hexagonal` (fase 2, puertos y adaptadores) a 28 de diciembre de 2026. La fuente de verdad de los términos y las reglas es el [glosario](../dominio/glosario.md); este documento los agrupa por dominio y explica cómo encajan las piezas. `Monolithic` tiene su propia versión de este análisis, para la fase 1.

## 1. Propósito de la aplicación

Una pequeña **aplicación bancaria de cuentas corrientes** del banco ficticio **monA Bank**. Un visitante se da de alta como cliente y abre su cuenta; después consulta su saldo y sus movimientos, ingresa (también en otra divisa), retira y transfiere dinero. Un administrador abre cuentas a los clientes y lleva el libro mayor del banco.

Las reglas de negocio viven en un modelo de dominio en Java puro construido con los patrones tácticos de DDD, en el centro de una arquitectura hexagonal.

Cuatro adaptadores de entrada llaman a los casos de uso:

- **Web** (Thymeleaf, renderizada en el servidor), para personas. En español, inglés, catalán y euskera.
- **API REST** (`/api/**`, documentada en [`openapi.yaml`](../api/openapi.yaml) y navegable en `/api-docs`), para máquinas.
- **Línea de comandos** (`DomainModelRunner`, perfil `demo`), que carga los datos de demostración.
- **Tareas programadas**: `SegmentReviewScheduler` revisa los segmentos cada día a las 3:00, y `GeneralLedgerRevaluationScheduler` revaloriza la posición en divisa a las 17:00, hora de Madrid.

## 2. Actores

| Actor | Rol | Qué puede hacer |
| ----- | --- | --------------- |
| Visitante | sin sesión | Darse de alta como cliente en tres pasos (datos, acceso, cuenta) |
| Cliente | `USER` | Ver y operar **solo sus** cuentas, abrir otra cuenta y transferir a cualquier cuenta existente indicando su IBAN |
| Administrador | `ADMIN` | Ver todas las cuentas y operar sobre ellas, abrir cuentas a un cliente nuevo o existente, cambiar un IBAN por otro generado y llevar el libro mayor |
| Sistema | `Caller.system()` interno | Cargar los datos de demostración y revalorizar la posición en divisa |
| Reloj | tarea programada, sin `Caller` | Revisar cada día el segmento de las cuentas a las que les toca |

Un cliente que pide una cuenta que no es suya recibe un **404** (no un 403), para no revelar que existen las cuentas de otras personas.

### 2.1 Cómo se entra: dos modos

| | Modo realista (producción) | Modo local (desarrollo y demo) |
| --- | --- | --- |
| Entrar en la web | Con Auth0 | Con usuario y contraseña, y con Auth0 si se configura |
| Alta en la web | Con una identidad de Auth0 de correo verificado; no se elige contraseña y el correo no se cambia | Con usuario y contraseña, o con Auth0 si se configura |
| Alta por la API (`POST /api/customers`) | No existe (404) | Sí |
| Token de la API | De Auth0 | De `POST /api/auth/token` (dura 15 minutos), o de Auth0 si se configura |

Quien ya tenía un usuario en el banco puede **vincularlo** una vez con su identidad de Auth0 (`/login/link`), demostrando que conoce su contraseña.

## 3. Dominios (áreas delimitadas)

El dominio principal son las cuentas corrientes. A su alrededor hay dos áreas de negocio más, el cambio de divisa y el libro mayor, y varias de apoyo que se quedan fuera de `domain` a propósito.

```
┌───────────────────────────────────────────────────────────────┐
│ Dominio principal: Cuentas corrientes                         │
│   CheckingAccount ─┬─ AccountHolder ─┬─ CustomerSegment       │
│                    │                 └─ TaxId                 │
│                    ├─ AccountNumber                           │
│                    ├─ MonetaryAmount                          │
│                    └─ Transaction ─┬─ TransactionType         │
│                                    ├─ TransactionStatus       │
│                                    └─ CurrencyConversion      │
│   Customer ─┬─ TaxId                                          │
│             └─ EmailAddress                                   │
│   MoneyTransferService · SegmentReviewService                 │
└───────────────────────────────────────────────────────────────┘
        ▲ ingreso convertido                │ eventos de dominio
        │                                   ▼
┌─────────────────────────────┐    ┌────────────────────────────┐
│ Cambio de divisa            │    │ Libro mayor                │
│   CurrencyQuote             │───▶│   JournalEntry             │
│    └─ ExchangeRate          │    │    └─ JournalLine          │
│                             │    │   Revaluation              │
└─────────────────────────────┘    └────────────────────────────┘
┌───────────────────────────────────────────────────────────────┐
│ Apoyo: identidad y acceso · agencia tributaria simulada ·     │
│        proveedor de tipos de cambio · datos de demostración   │
└───────────────────────────────────────────────────────────────┘
```

### 3.1 Cuentas corrientes

Todo lo relativo al dinero, los saldos, los clientes y las reglas que los protegen. No sabe nada de usuarios, HTTP, Spring ni bases de datos: lo que necesita de fuera lo pide por **puertos de salida**.

- **Transferencias:** una operación sobre **dos** cuentas, que no pertenece a ninguna de ellas. `MoneyTransferService` las coordina sin añadir reglas de saldo propias.
- **Revisión del segmento:** cuando a una cuenta le toca, `SegmentReviewService` vuelve a pedir los ingresos del titular por el puerto `IncomeVerifier`, y la cuenta conserva el segmento o vuelve a minorista.

### 3.2 Cambio de divisa

Ingresar dólares, libras o francos suizos en una cuenta en euros. El banco da una **cotización** con el tipo de mercado menos su margen (0,5 %), válida 30 segundos, y el cliente la acepta o la deja caducar. En producción, los tipos son los de referencia del Banco Central Europeo, a través de Frankfurter ([ADR 0032](../adr/0032-exchange-rate-provider.md)); en local son fijos.

### 3.3 Libro mayor

La contabilidad por partida doble del banco, en euros, que solo ve el administrador ([ADR 0033](../adr/0033-general-ledger.md)). Se rellena sola a partir de los eventos de dominio: cada ingreso, retirada y cambio de divisa deja su asiento. El administrador puede además hacer asientos manuales y anularlos ([ADR 0034](../adr/0034-manual-journal-entries.md)) y revalorizar la posición en divisa ([ADR 0035](../adr/0035-fx-position-revaluation.md)).

### 3.4 Identidad y acceso

Quién usa la aplicación y de quién es cada cuenta. **No forma parte del dominio** ([ADR 0008](../adr/0008-spring-security.md)):

- La autenticación y los roles se resuelven en los adaptadores de entrada. Hasta la aplicación solo llega el `Caller`: el usuario y si es administrador.
- El propietario de cada cuenta y el usuario de cada cliente se guardan detrás de dos puertos de `application`.
- El alta crea el cliente, su usuario y su cuenta a la vez (sección 5.1).

### 3.5 Datos de demostración

Con el perfil `demo` (el que usa por defecto `./mvnw spring-boot:run`), `DomainModelRunner` registra a tres clientes y les abre una cuenta mediante los casos de uso normales, así que cumplen las mismas reglas. Con una base de datos que conserva los datos, solo se cargan la primera vez.

| IBAN | Titular | Documento | Ingresos verificados | Segmento | Depósito inicial | Usuario |
| ---- | ------- | --------- | -------------------- | -------- | ---------------- | ------- |
| ES8099990001450000000001 | Ada Lovelace | 12345678Z | 40.000,00 € | `RETAIL` | 1.000,00 € | `ada` |
| ES1099990001410000000002 | Grace Hopper | 87654321X | 250.000,00 € | `HIGH_NET_WORTH` | 5.000,00 € | `grace` |
| ES8899990001440000000003 | Alan Turing | 11111111H | 25.000,00 € | `RETAIL` | 250,00 € | `alan` |

Después ingresa 200 € a Ada, retira 50 € de Alan (aprobada) y 1.000 € (rechazada) y transfiere 300 € de Grace a Ada. Saldos finales: Ada 1.500 €, Grace 4.700 €, Alan 200 €.

Grace es de alto patrimonio por sus ingresos (R20), aunque su depósito no llegue al patrimonio mínimo; su primera revisión es a los seis meses (R27).

## 4. Modelo de dominio

| Concepto | Clase | Tipo DDD | ¿Cambia? |
| -------- | ----- | -------- | -------- |
| Cuenta corriente | `CheckingAccount` | **Raíz del agregado** | Sí, solo con sus métodos de negocio |
| Cliente | `Customer` | **Raíz del agregado** | No |
| Cotización | `CurrencyQuote` | **Raíz del agregado** | Una vez, al canjearla |
| Asiento | `JournalEntry` | **Raíz del agregado** | Nunca: se anula con otro asiento |
| Titular | `AccountHolder` | Entidad de la cuenta | Sí: el nombre, y el segmento solo desde la cuenta |
| Movimiento | `Transaction` | Entidad de la cuenta | Solo su estado, una vez y solo desde la cuenta |
| Número de cuenta, documento, correo, importe | `AccountNumber`, `TaxId`, `EmailAddress`, `MonetaryAmount` | Objetos de valor | No |
| Tipo de cambio y conversión | `ExchangeRate`, `CurrencyConversion` | Objetos de valor | No |
| Línea de asiento, origen y revalorización | `JournalLine`, `JournalSource`, `Revaluation` | Objetos de valor | No |
| Totales del libro mayor | `GeneralLedgerReport` | Objeto de valor calculado | No |
| Segmento, tipo y estado de un movimiento, cuenta contable, lado | `CustomerSegment`, `TransactionType`, `TransactionStatus`, `LedgerAccount`, `EntrySide` | Enumerados | — |
| Factorías | `CheckingAccountFactory`, `CurrencyQuoteFactory` | Factoría | Sin estado |
| Transferencia y revisión del segmento | `MoneyTransferService`, `SegmentReviewService` | Servicio de dominio | Sin estado |

### 4.1 `CheckingAccount`

- **Creación:** solo a través de `CheckingAccountFactory`, que le da un IBAN del banco y decide el segmento inicial con los ingresos verificados. El depósito inicial queda registrado como un ingreso aprobado (R1, R2).
- **Comportamiento:**
  - `deposit(...)`: siempre se aprueba si el importe es positivo y está en la divisa de la cuenta (R3, R4). También admite un importe ya convertido (R37).
  - `tryWithdraw(amount)`: se aprueba si el saldo resultante está permitido; si no, el movimiento queda `REJECTED` y el saldo no cambia (R5-R9).
  - `tryWithdrawForTransfer(...)` y `depositFromTransfer(...)`: lo mismo dentro de una transferencia, con la otra cuenta como contrapartida.
  - `segmentReviewDue(...)` y `resolveSegmentReview(...)`: la revisión del segmento (R24-R27).
  - `reassignAccountNumber(...)`: solo otro IBAN de monA Bank distinto del actual (R32).
- **Lo que protege:** el depósito inicial mínimo de 50,00 €, una sola divisa y un descubierto solo para el alto patrimonio y hasta -1.000,00 €. Los movimientos no se pueden cambiar desde fuera (R10).
- Dentro, `AccountSegment` lleva las reglas del segmento y del descubierto, y `TransactionHistory`, los movimientos.

### 4.2 `AccountHolder` y el segmento

La persona a la que pertenece la cuenta, con el nombre y el documento del cliente y su **segmento**, que decide si puede quedar en descubierto:

- Al abrir, lo deciden los ingresos verificados (más de 100.000,00 €) o el saldo (R20, R23).
- Sube a alto patrimonio cuando un abono lleva el saldo a 100.000,00 € (R22).
- Un mes después de caer por debajo se revisa con los ingresos (R24-R27).

Cada cuenta tiene su titular: los saldos de un cliente no se suman.

### 4.3 `Customer`

El cliente de monA Bank: documento, nombre y correo. Un documento es de un único cliente (R30), que puede tener varias cuentas. No conoce a los usuarios.

### 4.4 `CurrencyQuote`

La oferta del banco para un ingreso en otra divisa: la cuenta, el importe original, el tipo de mercado, el margen, el importe convertido y cuándo caduca. `redeem(...)` la canjea **una sola vez**, antes de que caduque y solo en su cuenta (R35, R36), y registra cuánto ha ganado el banco (R40).

### 4.5 `JournalEntry`

Un asiento del libro mayor, con al menos dos líneas en euros que cuadran (R38). Es inmutable. Su origen (`JournalSource`) dice de dónde viene y evita asentar dos veces lo mismo.

| Asiento | Debe | Haber |
| ------- | ---- | ----- |
| Ingreso | Caja | Depósitos de clientes |
| Retirada | Depósitos de clientes | Caja |
| Cambio de divisa | Posición en divisa, a precio de mercado | Caja, por el importe convertido, y resultado por cambio, por el margen |
| Revalorización con ganancia | Posición en divisa | Ganancias no realizadas |
| Revalorización con pérdida | Pérdidas no realizadas | Posición en divisa |
| Manual | Lo que indique el administrador, nunca depósitos de clientes | Ídem |
| Anulación | Lo que estaba al haber en el asiento anulado | Lo que estaba al debe |

`LedgerAccount` tiene además las cuentas de gastos y de capital del banco, para los asientos manuales.

### 4.6 Objetos de valor

- **`AccountNumber`:** un IBAN español, `ES` + 22 dígitos, sin espacios y en mayúsculas (R14). Los que genera el banco llevan la entidad `9999`, la oficina `0001` y dígitos de control válidos (R31). Del IBAN de destino de una transferencia solo se comprueba el formato: después, la cuenta existe o no.
- **`TaxId`:** un DNI o un NIE con su letra de control comprobada (R28).
- **`EmailAddress`:** el correo del cliente, en minúsculas (R29).
- **`MonetaryAmount`:** un importe con su divisa, redondeado a sus decimales (R12). Combinar dos divisas es un error (R13).
- **`ExchangeRate`:** cuánto vale una divisa en otra, con la fecha del tipo (R33).

### 4.7 Eventos de dominio

Los agregados registran lo que les pasa y la aplicación publica los eventos por el puerto `DomainEventPublisher`. Se guardan junto con el agregado, en la misma transacción, y se entregan **después**, unos dos segundos más tarde: un fallo de un consumidor nunca llega al usuario, y se intenta hasta cinco veces a lo largo de media hora. Si ni así se entrega, el banco recibe un aviso por Telegram y el administrador puede reintentarlo desde el libro mayor.

| Evento | Cuándo | Va al libro mayor |
| ------ | ------ | ----------------- |
| `CheckingAccountOpened` | Se abre una cuenta | No |
| `MoneyDeposited` | Ingreso aprobado, incluidos el depósito inicial, el convertido y el abono de una transferencia | Sí |
| `MoneyWithdrawn` | Retirada aprobada, incluido el cargo de una transferencia | Sí |
| `WithdrawalRejected` | Retirada o transferencia rechazada | No |
| `CustomerSegmentChanged` | El titular sube a alto patrimonio o vuelve a minorista | No |
| `CurrencyExchanged` | Se canjea una cotización | Sí |

Los reciben la auditoría (`AuditLogListener`, todos), el aviso simulado al cliente (`CustomerNotificationListener`, que escribe en el log los ingresos, las retiradas, los rechazos y los cambios de segmento) y el libro mayor (`GeneralLedgerListener`). El alta de clientes y el cambio de IBAN no tienen eventos propios.

### 4.8 Errores de dominio

Heredan de `DomainException` y la API los responde con un **422**. Llevan un código, y el adaptador de entrada los traduce al idioma del usuario.

| Excepción | Regla |
| --------- | ----- |
| `InsufficientInitialDepositException` | R1 |
| `CurrencyMismatchException` | R4, R19 |
| `DuplicateAccountNumberException` | R16 (red de seguridad: el IBAN lo genera el banco) |
| `SameAccountTransferException` | R17 |
| `DuplicateCustomerException` | R30 |
| `UnsupportedCurrencyPairException`, `QuoteAmountTooSmallException` | R34 |
| `QuoteExpiredException` | R35 |
| `QuoteAlreadyRedeemedException` | R36 |
| `InvalidJournalEntryException` | R38, R43 |
| `EntryNotReversibleException` | R44 |

Un valor mal formado (un IBAN, un documento o un correo) es otra cosa: `InvalidValueException`, que la API responde con un **400**.

## 5. Casos de uso

Todos reciben el `Caller`, salvo el alta (no hay sesión) y la revisión diaria de segmentos (la dispara el reloj). Lo que cambia el dinero se guarda en una transacción: o se guarda todo o nada.

| Caso de uso | Quién | Web | REST | Resultado en la API |
| ----------- | ----- | --- | ---- | ------------------- |
| Alta de cliente | Visitante | `/signup`, `/signup/access`, `/signup/account` | `POST /api/customers` (modo local) | 201 |
| Obtener un token | Cliente o administrador | — | `POST /api/auth/token` (modo local) | 200 |
| Vincular la identidad de Auth0 | Cliente o administrador | `/login/link` | — | — |
| Listar cuentas | Administrador: todas · Cliente: las suyas | `GET /` | `GET /api/accounts` | 200 |
| Consultar una cuenta, con sus movimientos | Administrador / propietario | `GET /accounts/{id}` | `GET /api/accounts/{id}` | 200 |
| Abrir una cuenta a un cliente | Administrador | `/accounts/new` | `POST /api/accounts` | 201 |
| Abrir otra cuenta | Cliente | `/accounts/another` | — | — |
| Generar un IBAN nuevo | Administrador | `POST /accounts/{id}/account-number` | `POST /api/accounts/{id}/account-number` | 200 |
| Ingresar | Administrador / propietario | `POST /accounts/{id}/deposits` | `POST /api/accounts/{id}/deposits` | 201 |
| Cotizar un ingreso en otra divisa | Administrador / propietario | `POST /accounts/{id}/currency-quotes` | `POST /api/accounts/{id}/currency-quotes` | 201 |
| Aceptar la cotización | Administrador / propietario | `POST /accounts/{id}/converted-deposits` | `POST /api/accounts/{id}/converted-deposits` | 201 |
| Retirar | Administrador / propietario | `POST /accounts/{id}/withdrawals` | `POST /api/accounts/{id}/withdrawals` | 201, puede ser `REJECTED` |
| Transferir | Administrador / propietario del origen | `POST /accounts/{id}/transfers` | `POST /api/transfers` | 201, puede ser `REJECTED` |
| Ver el libro mayor | Administrador | `GET /bank/general-ledger` | `GET /api/bank/general-ledger` | 200 |
| Ver los asientos manuales | Administrador | en la misma página | `GET /api/bank/general-ledger/entries` | 200 |
| Hacer un asiento manual | Administrador | `POST /bank/general-ledger/entries` | `POST /api/bank/general-ledger/entries` | 201 |
| Anular un asiento manual | Administrador | `POST /bank/general-ledger/entries/{id}/reversal` | `POST /api/bank/general-ledger/entries/{entryId}/reversal` | 201 |
| Revalorizar la posición en divisa | Administrador; sistema, cada día | `POST /bank/general-ledger/revaluations` | `POST /api/bank/general-ledger/revaluations` | 200 |
| Ver y reintentar los eventos sin entregar | Administrador | `GET /bank/general-ledger`, `POST /bank/general-ledger/failed-events/retry` | — | — |
| Revisar segmentos | Reloj, cada día | — | — | — |

Antes de cada retirada y de cada transferencia se revisa el segmento de la cuenta de origen si le toca, así que el cargo se evalúa ya con el segmento correcto. La revisión se guarda aunque el cargo falle después.

### 5.1 Alta de un cliente

```
nombre, documento, correo, usuario, depósito   [CustomerRegistration]
   │
   ├─ con Auth0: ¿la identidad sigue vigente, con el correo verificado y sin vincular?
   ├─ ¿demasiadas altas seguidas? ......... TooManySignUpsException (429)
   ├─ ¿usuario ocupado? ................... UsernameTakenException (paso 2, 422)
   ├─ en local: ¿contraseña muy corta? .... menos de 8 caracteres → 400
   └─ en una sola transacción:
        ├─ preparar la cuenta ............. depósito o divisa no válidos → 422 (paso 3)
        ├─ ¿el documento ya es cliente? ... DuplicateCustomerException (paso 1, 422)
        ├─ guardar el cliente, su usuario y su cuenta
        └─ con Auth0: vincular su identidad
```

Si algo falla no se guarda nada. En modo local, el cliente queda con la sesión iniciada; con Auth0, vuelve a pasar por Auth0 y entra.

### 5.2 Transferencia

```
cuenta de origen, IBAN de destino, importe
   │
   ├─ cargar el origen .................... no existe o no es suyo → 404
   ├─ revisar su segmento si le toca
   ├─ buscar el destino por su IBAN ....... no existe → 404
   └─ MoneyTransferService.transfer
        ├─ ¿misma cuenta? ................. SameAccountTransferException (R17, 422)
        ├─ ¿otra divisa? .................. CurrencyMismatchException (R19, 422)
        ├─ retirar del origen
        └─ ¿aprobada? → ingresar en el destino   (si no, nada cambia: R18)
```

Se registra como una retirada en el origen y un ingreso en el destino, cada uno con la otra cuenta como contrapartida.

### 5.3 Ingreso en otra divisa

```
1. Cotizar: cuenta, importe y divisa
   ├─ ¿la misma divisa de la cuenta? ...... UnsupportedCurrencyPairException (R34, 422)
   ├─ pedir el tipo del día ............... proveedor caído → 503; divisa no admitida → 422
   └─ guardar la cotización, válida 30 segundos

2. Aceptar: cuenta y cotización
   ├─ ¿no existe o es de otra cuenta? ..... 404
   ├─ ¿caducada o ya usada? ............... 422 (R35, R36)
   └─ ingresar el importe convertido (R37)
        └─ después: asientos del cambio y del ingreso (R39, R42)
```

### 5.4 Revalorización

Las divisas que el banco ha recibido valen distinto cada día. La revalorización pide el tipo de cada una y asienta la diferencia con su valor en libros. Primero pide **todos** los tipos: si el proveedor falla, no asienta nada (R46). Después, cada divisa se asienta por separado. Repetirla con los mismos tipos no cambia nada, porque cada fecha de tipo se asienta una sola vez.

## 6. Reglas de negocio (resumen)

| Regla | Descripción |
| ----- | ----------- |
| R1 | Una cuenta no se abre con un depósito inicial inferior a 50,00 € |
| R2 | El depósito inicial queda registrado como un ingreso aprobado |
| R3 | Los importes de los ingresos y retiradas deben ser positivos |
| R4 | La cuenta solo opera en la divisa con la que se abrió |
| R5 | Una retirada con saldo suficiente se aprueba |
| R6 | Un cliente minorista no puede dejar la cuenta en descubierto |
| R7 | Un cliente de alto patrimonio puede dejar la cuenta en descubierto |
| R8 | Nadie puede bajar del límite de descubierto de -1.000,00 € |
| R9 | Una retirada rechazada no cambia el saldo |
| R10 | Los movimientos no pueden manipularse desde fuera del agregado |
| R11 | Un movimiento ya resuelto no puede volver a resolverse |
| R12 | Los importes se normalizan a los decimales de su divisa; mismo valor y divisa = importes iguales |
| R13 | Los importes son inmutables y siempre tienen divisa |
| R14 | El número de cuenta es un IBAN español normalizado |
| R15 | Un titular conserva su identidad aunque cambien sus atributos |
| R16 | Los números de cuenta son únicos (red de seguridad: los genera el banco) |
| R17 | Una transferencia a la misma cuenta se rechaza sin registrar movimientos |
| R18 | Si la retirada en origen se rechaza, no se ingresa nada en el destino |
| R19 | Una transferencia en una divisa distinta a la de las cuentas se rechaza antes de retirar |
| R20 | Al abrir, es de alto patrimonio quien tiene ingresos verificados por encima de 100.000,00 € |
| R21 | El nombre del titular es obligatorio |
| R22 | Un abono aprobado que lleva el saldo a 100.000,00 € convierte al titular en alto patrimonio |
| R23 | Una cuenta abierta con el patrimonio mínimo es de alto patrimonio desde el principio |
| R24 | Un mes después de caer bajo el patrimonio mínimo se revisan los ingresos: si no son altos, vuelve a minorista |
| R25 | Recuperar el patrimonio mínimo antes de la revisión la cancela |
| R26 | Con ingresos altos en la revisión conserva el segmento y se revisa cada seis meses |
| R27 | Quien abre como alto patrimonio por ingresos con saldo bajo el mínimo se revisa a los seis meses |
| R28 | El documento es un DNI o un NIE con la letra de control correcta |
| R29 | El correo del cliente tiene un formato válido y se guarda en minúsculas |
| R30 | Un documento es de un único cliente y un usuario también; un cliente puede tener varias cuentas |
| R31 | Todo IBAN lo asigna monA Bank y no se repite |
| R32 | El IBAN solo cambia por otro de monA Bank, y solo lo cambia un administrador |
| R33 | Un tipo de cambio es positivo, entre dos divisas distintas, con 12 decimales como mucho, y solo convierte importes de su divisa de origen |
| R34 | La cotización aplica el margen del banco y solo se da para una divisa admitida, distinta de la de la cuenta, y para un importe que no se convierta en cero |
| R35 | Una cotización caducada no se puede canjear |
| R36 | Una cotización se canjea una sola vez y solo en la cuenta para la que se dio |
| R37 | El ingreso convertido se hace en la divisa de la cuenta, al tipo cotizado, y conserva el importe original y el tipo aplicado |
| R38 | Un asiento tiene al menos dos líneas, con importes positivos en euros, y su debe es igual a su haber |
| R39 | Cada cambio de divisa se asienta una sola vez: al debe, la posición en divisa a precio de mercado; al haber, la caja y el resultado por cambio |
| R40 | El margen ganado es el importe original a precio de mercado menos el importe convertido, y nunca es negativo |
| R41 | Solo el administrador ve el libro mayor |
| R42 | Cada ingreso y cada retirada aprobados se asientan una sola vez contra la caja, así que los depósitos de clientes coinciden con la suma de los saldos |
| R43 | Un asiento manual lo hace solo el administrador, con un motivo de 500 caracteres como mucho, al menos dos líneas cuadradas y nunca sobre los depósitos de clientes; la línea de la posición en divisa lleva su importe en esa divisa, y ninguna otra |
| R44 | Solo se puede anular un asiento manual, una vez, con otro asiento inverso y un motivo; ningún asiento se borra ni se cambia |
| R45 | La revalorización asienta la diferencia entre el valor de la divisa al tipo del día y su valor en libros, como ganancia o como pérdida; sin diferencia no hay asiento |
| R46 | Una divisa se revaloriza una sola vez por fecha de tipo; si el proveedor falla no se asienta nada, y una divisa que no publica se salta |

El enunciado completo y el test que demuestra cada regla están en el [glosario](../dominio/glosario.md#business-rules). El CI comprueba que las dos listas tienen las mismas reglas.

## 7. Errores que ve el usuario

| Situación | REST | Web |
| --------- | ---- | --- |
| Regla de negocio incumplida (`DomainException`) | 422 `ProblemDetail` | Mensaje en el formulario |
| Recurso inexistente o ajeno (`NotFoundException`) | 404 | Página 404. Si lo que no existe es la cuenta de destino o la cotización, mensaje en el formulario |
| Entrada no válida (validación, `IllegalArgumentException`) | 400, con `errors` por campo si falla la validación | Errores de campo en el formulario |
| Falta el rol o no es cliente (`ForbiddenOperationException`, `NotACustomerException`) | 403 | Página 403 |
| Sin autenticar, o con la sesión caducada | 401 | Pantalla de acceso; si se estaba enviando un formulario sin htmx, página 403 |
| Demasiados intentos de acceso, demasiadas altas o demasiadas operaciones de dinero | 429, con `Retry-After` | Mensaje con los minutos de espera |
| Alta con un documento que ya es de un cliente | 422 | Vuelta al paso 1 |
| Alta con un usuario ocupado | 422 | Vuelta al paso 2 |
| Proveedor de tipos de cambio no disponible | 503 | Mensaje en el formulario |
| Fallo inesperado | 500, sin detalles internos | Página de error |
| Retirada o transferencia rechazada | **No es un error**: 201 con estado `REJECTED` | Mensaje de aviso |

## 8. Limitaciones funcionales conocidas

- En la práctica solo se pueden abrir cuentas en euros: el depósito mínimo y el límite de descubierto están en euros.
- Se puede ingresar en otra divisa, pero no retirar ni transferir en ella.
- «Abrir otra cuenta» y vincular la identidad de Auth0 solo existen en la web.
- El cliente no puede cambiar su nombre, su correo ni su usuario, ni darse de baja o cerrar una cuenta. En modo local tampoco puede cambiar ni recuperar su contraseña; en producción se encarga Auth0.
- La agencia tributaria y el aviso al cliente son simulados.
- En Render, la revisión de segmentos y la revalorización diarias no se hacen si el servicio está dormido a esa hora. El administrador puede revalorizar a mano desde el libro mayor.
- El libro mayor va unos segundos por detrás de las cuentas, el tiempo que tardan en entregarse los eventos. La página lo indica como «Pendiente de conciliar» y, si alguna entrega ha fallado, enseña los eventos sin entregar.
- Un cliente puede averiguar si un IBAN existe intentando una transferencia (riesgo aceptado en el [ADR 0008](../adr/0008-spring-security.md)).
