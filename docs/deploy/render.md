# Deploy on Render

How to publish this branch as a web service on [Render](https://render.com)'s free plan (#85). The layered monolith is deployed the same way from branch `Monolithic` (#86), as a second, separate service.

Render runs Java only through Docker, so the repository has a [`Dockerfile`](../../Dockerfile). The application code is the same as in local: everything that changes for the deployment is set by the image or by environment variables.

| What | Set by | Value |
| ---- | ------ | ----- |
| Demo data | image (`SPRING_PROFILES_ACTIVE`) | `demo` profile: three accounts and their operations, loaded when the database has no accounts |
| Database (`Hexagonal`) | you, in Render (`SPRING_PROFILES_ACTIVE=demo,prod` and `SPRING_DATASOURCE_*`) | PostgreSQL on Neon, so data survives restarts (#150, ADR 0019); without them, H2 in memory |
| Port | Render (`PORT`) | The container listens on `PORT` (8080 when it is not set) |
| Memory | image (`JAVA_TOOL_OPTIONS`) | The JVM uses up to 75 % of the container (512 MB on the free plan) |
| H2 console | image (`SPRING_H2_CONSOLE_ENABLED=false`) | Off: on a public URL it could run code on the server |
| Users and passwords | you, in Render (`APP_SECURITY_USERS_*`) | Your own password instead of `demo` |
| API token secret | you, in Render (`APP_JWT_SECRET`, `Hexagonal` only) | A random value of at least 32 bytes (#122, ADR 0015) |
| Sign in with Auth0 | you, in Auth0 and in Render (`APP_AUTH_AUTH0_*`, `Hexagonal` only) | **Required with `prod`** since #199 (realistic mode: only Auth0, all five variables); optional without `prod`: the «Entrar con Auth0» button (#196, ADR 0024) and, with the audience, Auth0 tokens on the API and in Swagger UI (#197) |
| Telegram alerts | you, in Render (`APP_ALERTS_TELEGRAM_*`, `Hexagonal` only) | Optional: a burst of security events (#232, ADR 0031) and the events that could not be delivered (#298, ADR 0021) alert on Telegram, with the same bot and chat as CI; without them, both are only logged, and the undelivered events are still on the ledger page |
| Time zone of the web | you, in Render (`APP_DISPLAY_TIME_ZONE`, `Hexagonal` only) | Optional: the zone in which the web shows dates (#238); `Europe/Madrid` by default, so it is not needed for Madrid |

**Live services** (given by the user, 2026-11-17): `Hexagonal` at <https://proyect-ddd-claude.onrender.com> (also in the `servers` of `docs/api/openapi.yaml`) and `Monolithic` at <https://mon-e-bank-monolithic.onrender.com>. On the free plan they sleep when idle, so the first request may take about a minute. The image also serves the API documentation: Swagger UI at `/api-docs` over the contract at `/openapi.yaml` (#111; the `Dockerfile` copies `docs/api/openapi.yaml` into the build). While a service sleeps its scheduled tasks do not run and are not caught up when it wakes: the daily revaluation of the foreign-currency position (#261, 17:00 Madrid) only runs if the service is awake then, so on Render the administrator revalues with «Revalorizar ahora» on «Libro mayor» (the user's decision, 2026-12-08).

## 1. Choose a password and get its hash

The `demo` password is in the README: on a public URL anyone could sign in. Choose your own password and get its **BCrypt hash** (the application only stores hashes). **With the `prod` profile the application refuses to start** while any configured user (`APP_SECURITY_USERS_*` or `APP_ADMIN_PASSWORD`) can sign in with `demo` (#242). The log names the users: «Con el perfil prod no se arranca con la contraseña de demostración: la usan [admin, …]». Any of these works:

```bash
htpasswd -nbBC 10 "" 'your-password' | tr -d ':\n'
```

```bash
docker run --rm httpd:2.4-alpine htpasswd -nbBC 10 "" 'your-password' | tr -d ':\n'
```

```bash
pip install bcrypt
```

```bash
python -c "import bcrypt; print(bcrypt.hashpw(b'your-password', bcrypt.gensalt(10)).decode())"
```

The result starts with `$2y$10$` or `$2b$10$` and is about 60 characters long. Run it on your own computer: do not paste the password into a website.

## 2. Create the web service

1. Sign up at Render with your GitHub account (the free plan needs no card).
2. **New → Web Service**, and pick this repository.
3. Settings:

   | Field | Value |
   | ----- | ----- |
   | Name | e.g. `ddd-hexagonal` (it becomes `https://ddd-hexagonal.onrender.com`; Render adds a suffix if the name is taken) |
   | Branch | `Hexagonal` (`Monolithic` for the phase-1 service) |
   | Language / Runtime | Docker |
   | Instance type | Free |
   | Health check path (Advanced) | `/actuator/health` |

4. **Environment variables.** Add the twelve below (Render's **Add from .env** accepts them pasted all at once), with your hash in the four `PASSWORDHASH` lines:

   ```text
   APP_SECURITY_USERS_0_USERNAME=admin
   APP_SECURITY_USERS_0_PASSWORDHASH=<hash>
   APP_SECURITY_USERS_0_ROLE=ADMIN
   APP_SECURITY_USERS_1_USERNAME=ada
   APP_SECURITY_USERS_1_PASSWORDHASH=<hash>
   APP_SECURITY_USERS_1_ROLE=USER
   APP_SECURITY_USERS_2_USERNAME=grace
   APP_SECURITY_USERS_2_PASSWORDHASH=<hash>
   APP_SECURITY_USERS_2_ROLE=USER
   APP_SECURITY_USERS_3_USERNAME=alan
   APP_SECURITY_USERS_3_PASSWORDHASH=<hash>
   APP_SECURITY_USERS_3_ROLE=USER
   ```

   - **All twelve are needed.** Spring Boot replaces the whole user list when a variable sets any part of it: with only the hashes the users would have no name and the application would not start.
   - **Keep the four user names.** (Customers who sign up on the site get their own user and need no variable.) The demo accounts belong to `admin`, `ada`, `grace` and `alan`; with other names the customers would see no account. Each user may have a different hash.
   - Optional: `APP_ADMIN_USERNAME` and `APP_ADMIN_PASSWORD` add one more administrator (the password in plain text, stored in Render).
   - **`Hexagonal` only: `APP_JWT_SECRET`**, the secret that signs the API tokens (#122). Use Render's **Generate** button, or `openssl rand -base64 48` on your computer; it must be at least 32 bytes. Without it the service starts with a random key and every token stops working when it sleeps or restarts. Changing it invalidates every token at once. **Never deploy without it:** the image runs the `demo` profile, whose development secret is public in the repository, so anyone could forge an administrator token.

   - **`Hexagonal` only, once the Neon database exists ([section 2 bis](#2-bis-database-on-neon-hexagonal)):** `SPRING_PROFILES_ACTIVE=demo,prod` and the three `SPRING_DATASOURCE_*` variables.

5. **Create Web Service.** The first build takes a few minutes (Maven downloads the dependencies); the service is live when the health check answers `UP`.

## 2 bis. Database on Neon (`Hexagonal`)

Since #150 (ADR 0019) the `Hexagonal` service keeps users, customers, accounts and transactions in PostgreSQL managed by [Neon](https://neon.com), on its free plan. Without this section the service still works, with H2 in memory as before. `Monolithic` does not change.

1. **Sign up at Neon** (GitHub or Google account; the free plan needs no card).
2. **Create a project** in the region **AWS Europe Central 1 (Frankfurt), `eu-central-1`**, the same as the Render services, so every query stays inside Frankfurt. The default PostgreSQL version and the database `neondb` are fine.
3. **Get the connection details:** in the project dashboard, **Connect**, with **Connection pooling off** (the direct connection: the pooled one, PgBouncer in transaction mode, does not get on with JDBC prepared statements). The connection string looks like `postgresql://USER:PASSWORD@ep-xxxx.eu-central-1.aws.neon.tech/neondb?sslmode=require`. Keep the values in a password manager; never in the repository or a chat.
4. **In Render, Environment of the `Hexagonal` service**, add:

   ```text
   SPRING_PROFILES_ACTIVE=demo,prod
   SPRING_DATASOURCE_URL=jdbc:postgresql://ep-xxxx.eu-central-1.aws.neon.tech/neondb?sslmode=require
   SPRING_DATASOURCE_USERNAME=<user, usually neondb_owner>
   SPRING_DATASOURCE_PASSWORD=<password>
   ```

   The URL is the connection string with `jdbc:` in front and without the user and password. **Add them only once the deployed code includes #150:** older code also reads `SPRING_DATASOURCE_URL` and would fail to start without the PostgreSQL driver.
   Do not add timeouts to the URL: the `prod` profile sets them (see below).
5. **Save, rebuild and deploy.** On the first start Flyway creates the tables and the `demo` profile loads the demo data; later starts find the accounts and load nothing. The `prod` profile has no defaults: if a variable is missing, the service does not start instead of silently using H2.

**Connection timeouts (#156).** By default the PostgreSQL driver waits forever while it logs in and while it reads; on 2026-11-23 the first deploy hung with no error while Neon's compute woke up, until Render gave up after 15 minutes. `application-prod.properties` sets them as driver properties, so they apply whatever the URL says:

| Setting | Value | What it bounds |
| ------- | ----- | -------------- |
| `connectTimeout` | 15 s | TCP connection and SSL handshake |
| `loginTimeout` | 30 s | The whole connection attempt (Neon's cold start takes about 7 s) |
| `socketTimeout` | 120 s | Any read, so a query never waits forever |
| Hikari `connection-timeout` | 30 s | A request waiting for a pool connection |
| Hikari `initialization-fail-timeout` | 1 ms | One connection attempt at start: if it fails, the start fails |
| Hikari `keepalive-time` | 2 min | Pings the idle connection, below Neon's 5-minute suspension |

If they run out, the start stops with a stack trace instead of hanging: `PSQLException: Connection attempt timed out.` (login), a `SocketTimeoutException` (connect or read), followed by Spring's `Application run failed`, and Render keeps the previous version. A parameter in the URL wins over these values, so to change one for a test add it there (for example `…?sslmode=require&loginTimeout=60`).

The configured users (`APP_SECURITY_USERS_*`, `APP_ADMIN_*`) are written to the database on every start: changing a hash in Render still changes that user's password. Users who signed up are kept.

## 2 ter. Sign in with Auth0 (`Hexagonal`; required with `prod` since #199)

Since #196 (ADR 0024) the web can sign customers in with [Auth0](https://auth0.com) (OpenID Connect). With the `prod` profile (realistic mode, #199) Auth0 is the **only** way in and all five variables of this section are required: see «Realistic mode» at its end. Without `prod` and without this section nothing changes: the variables are absent, the application starts without contacting Auth0 and the login page has no Auth0 button. With only some of the three variables the service does **not** start and the log names the missing ones.

1. **In the Auth0 dashboard** (your tenant), *Applications → Create Application → Regular Web Application*. In its *Settings*:
   - **Allowed Callback URLs:** `https://proyect-ddd-claude.onrender.com/login/oauth2/code/auth0` (for local runs, add `, http://localhost:8080/login/oauth2/code/auth0`).
   - **Allowed Logout URLs:** `https://proyect-ddd-claude.onrender.com/login?logout` (locally, add `, http://localhost:8080/login?logout`).
   - **Allowed Web Origins:** empty (the sign-in runs on the server).
   - *Save Changes*. Write down the **Domain** and the **Client ID**; keep the **Client Secret** in a password manager, never in the repository or a chat.
2. **E-mail verification (#233):** the Auth0 sign-up of monA Bank only completes with a verified e-mail. Check in *Authentication → Database → Username-Password-Authentication* that sign-ups are allowed and in *Branding → Email Templates → Verification Email* that the template is enabled, so Auth0 sends the verification e-mail to new users.
3. **In the tenant's *Settings → Advanced*,** turn on **RP-Initiated Logout End Session Endpoint Discovery**, so that logging out of monA Bank also ends the Auth0 session (`/oidc/logout`).
4. **In Render, Environment of the `Hexagonal` service**, add:

   ```text
   APP_AUTH_AUTH0_DOMAIN=<your-tenant>.<region>.auth0.com
   APP_AUTH_AUTH0_CLIENT_ID=<client id>
   APP_AUTH_AUTH0_CLIENT_SECRET=<client secret>
   ```

   The domain may be written with or without `https://`. **Add them only once the deployed code includes #196.**
5. **Save, rebuild and deploy.**

**Manual check** (CI only tests against an imaginary tenant):

1. `https://proyect-ddd-claude.onrender.com/login?form` shows «Entrar con Auth0» below the form.
2. The button goes to Auth0's login page; sign up or sign in there.
3. Back in monA Bank, the first time, the link page asks once for a monA Bank username and password (for example a demo user). After «Vincular» the browser goes to Auth0 and back without asking again and lands on that user's accounts.
4. Sign out and sign in with Auth0 again: no link page this time.
5. «Cerrar sesión» goes through Auth0 and back to the login page with «Has cerrado la sesión». If Auth0 shows an error about the logout URL instead, its value in *Allowed Logout URLs* does not match `post_logout_redirect_uri` (the query string `?logout` included): copy the URL from the error into that field.
6. **Expired session (#294):** sign in, leave the page open for more than 30 minutes and press «Cerrar sesión». Auth0 asks to confirm; after accepting, the login page shows «Has cerrado la sesión» and signing in asks for the password again.

A failed Auth0 sign-in (wrong callback URL, a disabled user…) lands on the login form with «No se pudo iniciar sesión con Auth0». A link is permanent (no screen to undo it yet): it lives in the `external_identity` table.

**Sign-up through Auth0 (#198), manual check:** with an Auth0 account that was never used in monA Bank, «Entrar con Auth0» → the link page → «Date de alta» → the three steps (no password on step 2) → the browser goes through Auth0 without asking again and lands on the new account. That user cannot sign in with a password: it only enters with Auth0.

### The API with Auth0 tokens (#197, optional)

With the section above done, the API can also accept **access tokens issued by Auth0**, and Swagger UI (`/api-docs`) gets «Authorize» with Auth0. Without these two variables the API keeps accepting only its own tokens.

1. **Create the API in Auth0:** *Applications → APIs → Create API*. Name `monA Bank API`; **Identifier** (it becomes the audience; any URL-like text, it is never called), for example `https://proyect-ddd-claude.onrender.com/api`; signing algorithm **RS256**.
2. **Create the application of Swagger UI:** *Applications → Create Application → Single Page Application* (it runs in the browser and has no secret). In its *Settings*:
   - **Allowed Callback URLs:** `https://proyect-ddd-claude.onrender.com/api-docs/oauth2-redirect.html` (locally, add `, http://localhost:8080/api-docs/oauth2-redirect.html`).
   - **Allowed Web Origins:** `https://proyect-ddd-claude.onrender.com` (locally, add `, http://localhost:8080`): the browser asks Auth0's token endpoint directly.
   - *Save Changes* and write down its **Client ID**.
   - In its **API Access** tab, on the row of `monA Bank API`: **Edit → User-Delegated Access → Grant Access**, without ticking any permission (the API defines none), and close. A *Grant ID* appears. Without it, an API with per-app authorization does not give this application tokens. (The *Auth0 Management API* row may show «All permissions granted» that cannot be removed per application: that is the tenant's policy for its system API, limited to `*:current_user*` scopes; Swagger UI never asks for it.)
3. **In Render, Environment of the `Hexagonal` service**, add:

   ```text
   APP_AUTH_AUTH0_AUDIENCE=<identifier of the API, exactly as in Auth0>
   APP_AUTH_AUTH0_API_DOCS_CLIENT_ID=<client id of the Single Page Application>
   ```

   Neither is secret. Both need the three `APP_AUTH_AUTH0_*` of the web: without them the service does not start. **Add them only once the deployed code includes #197.**

**Manual check:** sign in on the web with Auth0 once, so the identity is linked. Open `https://proyect-ddd-claude.onrender.com/api-docs`, **Authorize** → section `auth0` → **Authorize** (the client id is filled in), sign in with Auth0, close the dialog and try `GET /api/accounts`: it answers with that user's accounts. An identity that was never linked answers 401 with «La identidad de Auth0 no está vinculada a ningún usuario…». The `bearerAuth` section works with the API's own token only in the local mode (without `prod`).

### Realistic mode (#199)

The `prod` profile sets `app.auth.local=false`: the service only lets people in through Auth0 (ADR 0024).

| | Local mode (no `prod`) | Realistic mode (`prod`) |
| --- | --- | --- |
| Web login | Form, plus «Entrar con Auth0» if configured | Only Auth0: both doors of `/login` go there |
| Sign-up | Classic wizard with a password, and through Auth0 if configured | Only through Auth0 (`/login/link` → «Date de alta»); `/signup` goes to Auth0 |
| API | Own tokens (`POST /api/auth/token`) and Auth0 tokens if configured | Only Auth0 access tokens; `POST /api/auth/token` and `POST /api/customers` answer 404 |

**Order to turn it on** (done on 2026-11-27 for the live service):

1. The web login (the first part of this section) and the API with Auth0 tokens (the previous subsection) are set up and checked: the service has the five variables `APP_AUTH_AUTH0_DOMAIN`, `_CLIENT_ID`, `_CLIENT_SECRET`, `_AUDIENCE` and `_API_DOCS_CLIENT_ID`.
2. Deploy the code that includes #199. With `SPRING_PROFILES_ACTIVE=demo,prod` it starts in realistic mode; if one of the five variables is missing, it does not start and the log says «Sin autenticación local (app.auth.local=false) hace falta Auth0: faltan …» (Render keeps the previous version running).

**What changes for users:** existing users (the demo customers, the administrator of `APP_SECURITY_USERS_*`) sign in with Auth0 and, the first time, link their monA Bank user on `/login/link` with its password; from then on, only Auth0. **In this mode those passwords are the only thing that protects the link:** anyone with an Auth0 account who knows one can link that user to themselves (the administrator included). A `prod` deployment with the README's `demo` password does not start (#242): set your own hashes (section 1). New customers sign up through Auth0. The local password is never used again to sign in or to get tokens.

**Manual check:** `/login` shows only Auth0 doors and `/login?form` only «Entrar con Auth0»; `POST /api/auth/token` answers 404; a linked user enters with Auth0 on the web and in Swagger UI (`auth0` section).

**Rollback:** add `APP_AUTH_LOCAL=true` to the service's environment and redeploy: the local mode comes back (form login, own tokens, sign-up with a password) without changing code. Remove it to go back to the realistic mode.

**Diagnosing a failed Auth0 sign-in:** look for `event=AUTH0_LOGIN_FAILED` in the log (see section 2 quater); its `reason` is the OAuth2 error code (for example `authorization_request_not_found` when the browser comes back to an instance that does not have the session where the sign-in started, which can happen during a redeploy; trying again works). Since #232 it replaces the former line «Falló el retorno de Auth0: <code>».

## 2 quater. Security events and alerts (`Hexagonal`, optional)

Since #232 (ADR 0031) the application writes one `WARN` line per security event in the `security` logger, with no user, IP, e-mail or token:

```
WARN ... security : event=LOGIN_LOCKED origin=3f9a1c07b2de reason=too-many-failures
```

- **Reading them:** in Render, *Logs*, search for `event=`, or for one type, such as `event=API_TOKEN_REJECTED`. The eight types and their reasons are in ADR 0031. `origin` is a pseudonym of the client's IP: the same value within one run means the same client, but it changes on every restart.
- **Alerts:** when one type repeats 10 times in 10 minutes (`app.security.alerts.threshold` and `.window`), the application sends **one** Telegram message «🚨 Seguridad · <TYPE> se ha repetido <n> veces en 10 min» and stays silent for that type for 10 minutes. Counters are lost on restart.
- **Turning them on:** in the service's *Environment*, add the two variables with the **same values** as the repository's `TELEGRAM_BOT_TOKEN` and `TELEGRAM_CHAT_ID` secrets (the bot of CI and Claude Code, the user's decision):

  ```
  APP_ALERTS_TELEGRAM_BOT_TOKEN=<the bot's token>
  APP_ALERTS_TELEGRAM_CHAT_ID=<the chat id>
  ```

  Without them, events are only logged. With only one of them, the service does **not** start and the log says which is missing (Render keeps the previous version running).
- **Rotating the token:** the same token lives in three places: the repository's secret `TELEGRAM_BOT_TOKEN`, this variable in Render and `.claude/settings.local.json`. A new token from BotFather must be set in all three.
- **Manual check:** with the variables set, send ten requests with an invalid token, for example `curl -H "Authorization: Bearer x" https://<your-service>.onrender.com/api/accounts` ten times: all answer 401, the log has ten `event=API_TOKEN_REJECTED` lines and the chat gets one alert.

## 3. Check it

```bash
curl https://<your-service>.onrender.com/actuator/health
```

```bash
TOKEN=$(curl -s -X POST https://<your-service>.onrender.com/api/auth/token -H 'Content-Type: application/json' -d '{"username":"admin","password":"your-password"}' | sed -E 's/.*"accessToken":"([^"]+)".*/\1/')
```

```bash
curl -H "Authorization: Bearer $TOKEN" https://<your-service>.onrender.com/api/accounts
```

The first answers `{"status":"UP",...}`; the other two get a token and list the three demo accounts (on `Monolithic` the API still uses HTTP Basic: `curl -u admin:'your-password' .../api/accounts`). With the twelve variables set, asking for a token with `admin`/`demo` must answer `401`. In the browser, `https://<your-service>.onrender.com` shows the login page: `admin` sees every account, `ada`, `grace` and `alan` only their own.

## What to expect on the free plan

Render's free conditions change from time to time: check the current plan on its website. At the time of writing:

- **Sleep.** After about 15 minutes without requests the service sleeps; the next request wakes it up, which takes about a minute.
- **Data.** With Neon (`Hexagonal`, [section 2 bis](#2-bis-database-on-neon-hexagonal)) users, customers, accounts and transactions survive sleeps and redeploys; to check it, sign up a test customer, restart the service (**Manual Deploy → Restart service**) and log in with that customer. Without Neon, and always on `Monolithic`, data lives in memory: every start rebuilds the demo data and what was done on the site disappears.
- **Neon also sleeps.** Its compute suspends after about 5 minutes idle; the first request after a pause pays that start (about a second) on top of Render's. The free plan's storage (about 1 GB at the time of writing) is far more than the demo needs.
- **Monthly hours.** The free instance hours are shared by every free service of the account; two services that sleep when idle fit in them.

## Redeploy and stop

- **Redeploy:** every push (or merge) to the service's branch deploys again (*Auto-Deploy*, on by default). **Manual Deploy** redeploys by hand.
- **Change the password:** edit the variables in **Environment**; Render restarts the service.
- **Stop:** **Settings → Suspend Web Service** (it can be resumed) or **Delete Web Service**.

## Build the image locally (optional)

With Docker installed:

```bash
docker build -t ddd-hexagonal .
```

```bash
docker run --rm -p 10000:10000 -e PORT=10000 ddd-hexagonal
```

Then open `http://localhost:10000` (users with password `demo`, since no `APP_SECURITY_USERS_*` variable is set).
