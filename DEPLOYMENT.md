# Deployment

LeaveDesk runs on [Render](https://render.com) as one Docker web service, defined in [`render.yaml`](render.yaml),
connected to a [Supabase](https://supabase.com) PostgreSQL database through Supabase's session pooler.

## Architecture

```
Browser ──HTTPS──▶ Cloudflare / Render edge (TLS) ──▶ leavedesk (Docker, Spring Boot, port 10000, Singapore)
                                                        ├── /api/**       REST API
                                                        ├── /actuator/**  health probes
                                                        └── /**           React build, index.html for client routes
                                                                │ TLS, session pooler (port 5432)
                                                                ▼
                                                        Supabase PostgreSQL 17 (Tokyo, ap-northeast-1)
```

- **One same-origin service.** The React build is copied into the Spring Boot jar at image build time, so the API
  and the app share an origin: no CORS, `SameSite=Lax` session cookies just work, and there is one thing to deploy,
  scale and roll back.
- **PostgreSQL holds all state**, including HTTP sessions (Spring Session JDBC). The web container is stateless and
  its filesystem is disposable, so redeploys and restarts never sign anyone out.
- **Supabase session pooler.** Render cannot reach Supabase's IPv6-only direct host, and the transaction pooler
  (port 6543) breaks the prepared statements the JDBC driver uses, so `DATABASE_URL` must be the *session pooler*
  URI (port 5432). Flyway creates every table in the empty database on the first start.
- **Latency.** The database is in Tokyo and the app in Singapore, so each query adds about 0.15–0.25 s; pages take
  about 1–1.7 s. A Supabase project in Singapore (`ap-southeast-1`) would cut that to a few milliseconds per query.
- **Version.** Production runs PostgreSQL 17; the automated tests run on PostgreSQL 18 in Testcontainers. Every
  feature the schema uses (generated columns, exclusion constraints, `citext`, `btree_gist`) exists in both.

The [`Dockerfile`](Dockerfile) has three stages: Node builds the frontend, the JDK builds the jar and extracts its
Spring Boot layers, and the final JRE image (non-root user `leavedesk`, uid 10001) contains only the extracted app.
Dependencies, the loader and the application are separate image layers, so a typical code change ships a layer of
about 0.5 MB. Base images are pinned by digest; Dependabot proposes updates weekly.

## Costs

| Item | Plan | Monthly |
|---|---|---|
| Web service `leavedesk` | Render Starter `0.5c-512mb` (0.5 CPU, 512 MB) | $7 |
| Database | Supabase free tier (500 MB) | $0 |
| **Total** | | **$7** |

A free Supabase project **pauses after seven days without activity**; the site then fails until the project is
resumed from the Supabase dashboard. Open the site at least once a week, or move to a paid Supabase plan.

## First deploy

1. **Create the database.** In Supabase, create a project (pick the region closest to the Render service), then
   *Connect → Session pooler* and copy the URI (`postgresql://postgres.<ref>:<password>@aws-…pooler.supabase.com:5432/postgres`).
2. **Give Render access to the repository.** Connect GitHub to Render and, in the Render GitHub app's settings on
   GitHub, grant it access to this private repository.
3. **Create the service.** *New → Blueprint* (or *New → Web Service*, Docker runtime), choose the repository and
   the `main` branch. Render reads `render.yaml`.
4. **Fill in the prompted values.** Variables marked `sync: false` are asked for once, at creation:

   | Variable | Value |
   |---|---|
   | `DATABASE_URL` | The Supabase session pooler URI from step 1 |
   | `APP_BASE_URL` | The public URL, e.g. `https://leavedesk.onrender.com` (used in email links) |
   | `BOOTSTRAP_ADMIN_EMAIL` | Email of the first administrator |
   | `BOOTSTRAP_ADMIN_PASSWORD` | A long passphrase that satisfies the password policy |
   | `DEMO_PASSWORD` | Password for every demo account (demo data is on: `APP_SEED_DEMO=true`) |

   Email is optional and not prompted: to send password-reset emails, add `MAIL_HOST`, `MAIL_PORT`,
   `MAIL_USERNAME`, `MAIL_PASSWORD` and `MAIL_FROM` under *Environment* later. Without them, administrators issue
   reset links from *Users*. The service URL is only known after creation; if you guessed `APP_BASE_URL` wrong, correct it under
   *Environment* afterwards.
5. **Apply.** Render builds the image (about 3–5 minutes the first time) and
   starts the service. Flyway migrates the empty database during startup.
6. **Verify.**
   ```bash
   curl -s https://<service>.onrender.com/actuator/health/readiness   # {"status":"UP"}
   curl -s https://<service>.onrender.com/actuator/health/liveness    # {"status":"UP"}
   curl -s -o /dev/null -w '%{http_code}\n' https://<service>.onrender.com/api/auth/me   # 401
   ```
   Open the URL, sign in as the bootstrap administrator and change the password. Reload a deep link such as
   `/leave` to confirm client routes are served.
7. **Remove the bootstrap password.** After the first sign-in delete `BOOTSTRAP_ADMIN_PASSWORD` from the
   service's environment (and set `APP_SEED_DEMO=false` for a real organisation). Saving environment changes
   triggers a redeploy.

From then on every push to `main` deploys automatically once the GitHub checks pass (`autoDeployTrigger:
checksPass`). Changes that touch only documentation, `e2e/`, `scripts/` or `.github/` do not trigger a deploy.

## Environment variables

[`.env.example`](.env.example) lists every variable with a placeholder. Render sets `PORT` (10000) and
`DATABASE_URL` (from the database) itself.

| Variable | Default | Purpose |
|---|---|---|
| `DATABASE_URL` | — | `postgresql://user:pass@host:5432/db`; converted to JDBC settings at startup |
| `JDBC_DATABASE_URL`, `JDBC_DATABASE_USERNAME`, `JDBC_DATABASE_PASSWORD` | local database | Explicit JDBC settings; win over `DATABASE_URL` |
| `DB_POOL_SIZE` | `5` | Maximum database connections |
| `SPRING_PROFILES_ACTIVE` | `prod` in the image | `prod`: Secure cookies, ECS JSON logs, no Swagger |
| `PORT` | `10000` in the image, `8080` otherwise | HTTP port (all interfaces) |
| `APP_BASE_URL` | `http://localhost:5173` | Public URL used in email links |
| `CLIENT_IP_HEADER` | empty | Header with the real client address; `True-Client-IP` on Render |
| `COOKIE_SECURE` | `true` under `prod`, `false` otherwise | Secure session and CSRF cookies; set `false` only for plain-HTTP local runs |
| `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_PASSWORD` | empty | First administrator, created at startup |
| `APP_SEED_DEMO`, `DEMO_PASSWORD` | `false`, empty | Demo organisation and the password of its accounts |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM` | empty, `587` | SMTP (STARTTLS); no email without `MAIL_HOST` |
| `JAVA_TOOL_OPTIONS` | see below | JVM flags |

Render passes every environment variable to the Docker build as a build argument. The Dockerfile declares no
`ARG`s, so none of them end up in the image, and secrets must never be added as build arguments.

## Running locally

**Full stack in Docker** (the production image, a 512 MB cap and a Render-style `DATABASE_URL`):

```bash
docker compose up --build        # http://localhost:8080
docker compose down              # keep data;  docker compose down -v  to wipe it
```

To get demo data, put `APP_SEED_DEMO=true` and `DEMO_PASSWORD=…` (or the bootstrap variables) in a `.env` file
next to `docker-compose.yml`. The `prod` profile defaults to Secure cookies, which browsers drop on
`http://localhost`, so compose sets `COOKIE_SECURE=false`.

**Development mode** (hot reload):

```bash
docker compose up -d db                                  # PostgreSQL on 127.0.0.1:5432, user/password leavedesk
cd backend && ./mvnw spring-boot:run                     # API on http://localhost:8080 (default profile)
cd frontend && npm ci && npm run dev                     # app on http://localhost:5173
```

The Vite dev server proxies `/api` and `/actuator` to port 8080, so the browser still sees one origin.

## Database migrations

Flyway runs every pending migration in `backend/src/main/resources/db/migration` during startup, before the service
reports ready. On a fresh database it creates the whole schema (verified against empty PostgreSQL 18 in tests and the empty Supabase PostgreSQL 17 database in production).

- A failing migration stops the application. The new instance never becomes ready, Render keeps routing traffic to
  the previous deploy, and the deploy is marked failed. Fix forward with a new migration.
- Migrations are forward-only and applied migrations are never edited. Because the old version keeps running while
  the new one starts, write migrations that the previous release can live with (add columns before using them,
  drop them a release later).

## Rollbacks

In the service's *Events* page choose *Rollback* on an earlier successful deploy. Render redeploys that image; it
does not undo migrations, which is why migrations must stay compatible with the previous release. Turn
auto-deploy off (*Settings → Auto-Deploy*) while investigating, so the next push does not redeploy the bad commit.

Database backups: Supabase takes daily backups on paid plans (*Database → Backups*); on the free plan, export with
`pg_dump` against the session pooler URI before risky changes.

## Logs and health

- Logs are ECS JSON on standard output: *Logs* tab of the service, or the Render CLI
  (`render logs`). Filter by `log.level` or `log.logger`.
- `/actuator/health/liveness` tells whether the process is healthy; `/actuator/health/readiness` (Render's health
  check) whether it can take traffic. Neither exposes details.
- Shutdown: Render sends SIGTERM, Spring stops accepting requests, lets in-flight requests finish for up to 25 s,
  closes the connection pool and exits; Render sends SIGKILL after `maxShutdownDelaySeconds` (30 s).

## Memory on 512 MB

The image's default JVM flags:

```
-XX:MaxRAMPercentage=60 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xss512k
-XX:ReservedCodeCacheSize=64m -XX:MaxMetaspaceSize=160m -XX:+ExitOnOutOfMemoryError
```

Measured with `docker run -m 512m --cpus 0.5` against PostgreSQL 18 (Render Starter's limits):

| | C1 only (`TieredStopAtLevel=1`, chosen) | Default tiered (C1 + C2) |
|---|---|---|
| Startup (`Started … in`) | 8.3–8.7 s | 25–28 s |
| Resident memory, idle | 258 MB | 293–299 MB |
| Resident memory after 2,000 requests | 279 MB | 324–327 MB |
| Resident memory after 8,000 requests | 285 MB | 343 MB |
| 2,000 mixed requests, 10 concurrent (1st / 4th batch) | 6.5–7.3 s / 4.5 s | 12.9–14.2 s / 6.6 s |
| Failed sign-in (BCrypt cost 12) | 0.76–0.79 s | 0.66 s |

With half a CPU, the C2 compiler competes with the application for the only core, so it triples startup and keeps
requests slower for thousands of requests; it only wins on CPU-bound BCrypt (about 15 %). C1-only is the better
trade on this plan. Remove `-XX:TieredStopAtLevel=1` (set `JAVA_TOOL_OPTIONS` on the service) when moving to a plan
with at least one full CPU.

The heap may grow to 60 % of the container (about 308 MB); metaspace, code cache and thread stacks are capped so the
total stays well under 512 MB. `ExitOnOutOfMemoryError` makes the JVM exit, and Render restart it, instead of
limping on after an out-of-memory error. Keep `DB_POOL_SIZE` small: the Supabase session pooler limits clients
per project, and each connection costs memory on both sides.

## Free-tier caveats

- A free Supabase project pauses after seven days without activity; resume it from the Supabase dashboard.
- The web service uses Render's paid Starter plan on purpose: free web services sleep after 15 minutes without traffic; the next request waits for a full cold start
  (image pull plus JVM startup).

## Troubleshooting

| Symptom | Cause and fix |
|---|---|
| Deploy fails, logs show `DATABASE_URL must use the postgres:// or postgresql:// scheme` | Paste the Supabase *session pooler* URI exactly as shown, or set the `JDBC_DATABASE_*` variables instead |
| `Connection refused` / timeout to the database | Use the session pooler host (`…pooler.supabase.com:5432`), not the IPv6-only direct host; check the project is not paused |
| `prepared statement "S_1" already exists` | The URI points at the transaction pooler (port 6543); use the session pooler on port 5432 |
| Health check never passes | Read the startup logs: a failed Flyway migration or a missing required variable stops the app before it is ready |
| Signed in, but every request returns 401 | The browser dropped Secure cookies on plain HTTP; use HTTPS, or `COOKIE_SECURE=false` locally |
| Sign-in rate limit hits everyone at once | `CLIENT_IP_HEADER` is not `True-Client-IP`, so all users share the proxy's address |
| Container restarts with exit code 3 or `OutOfMemoryError` in the logs | Heap exhausted: check for a runaway query or report, lower `DB_POOL_SIZE`, or move to the `1c-2g` plan |
| Email links point to the wrong host | Set `APP_BASE_URL` to the public URL |
| `Picked up JAVA_TOOL_OPTIONS` line in the logs | Expected: the JVM prints it once at startup |
