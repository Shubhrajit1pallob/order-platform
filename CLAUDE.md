# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

# Order Processing Platform (Java backend sprint)

## Who I am and why this project exists

I'm Shubhrajit Pallob: M.S. Software Engineering (ASU, Dec 2025). My background is cloud/DevOps (AWS, Terraform, Kubernetes, CI/CD).
I'm applying for Java backend engineer roles. I have small Spring projects but no professional Java experience.
This project closes that gap: a deployed, tested Java microservices system I can explain end to end in interviews.

Deadline: Day 1 = Thu Dec 3, 2026 · Day 14 = Wed Dec 16, 2026 · about 7 focused hours a day.

## How we work together (read this first)

- Claude writes the application code (entities, repositories, services, controllers, tests); I review it. (Changed Dec 7; Days 0–1 code was hand-written.)
  - Work one step at a time and stop for my review before the next step; explain the role of each new file in the request flow.
  - For each piece, add the interview angles to `docs/interview-notes.md` (question, short answer, the file that proves it).
- You may also create and edit: folder structure, Gradle build files, compose.yaml, Dockerfiles, CI workflows, k8s manifests, docs, and run commands.
- Before you change or delete anything I wrote by hand, say what and why and wait for my yes.
- Keep explanations short: a few lines and a small ASCII diagram beat long text.
- When you explain a concept, tie it to a likely interview question.
- Be honest about what's done. Never invent metrics; resume numbers must come from real measurements (k6, test counts, coverage).
- Commit/push only when I ask. One branch and PR per day (e.g. `day-03-auth-service`) off `main`; merge only when CI is green.
- Keep this file current as the project progresses (status, commands, decisions) — standing permission.

## My environment

- macOS, Apple Silicon (arm64), zsh.
- Java 21 active (`JAVA_HOME=$(/usr/libexec/java_home -v 21)`); JDKs 18, 21 and 24 are also installed. Temurin 21 is installed too.
- Editor: Neovim with LazyVim (lang.java extra → nvim-jdtls, java-debug-adapter, java-test via Mason; dap.core; vim-dadbod-ui for SQL). No IntelliJ — give terminal/Gradle commands, not IDE steps.
- Docker Compose v5.5.1. GitHub CLI logged in as Shubhrajit1pallob (SSH).
- I already run a 3-node k3s cluster (2 cloud VPS + 1 home Ubuntu node) over Tailscale, with Argo CD and Cloudflare Tunnel ingress. Deploy target for Day 12.

## Commands

Fill in / correct as the build grows.

```sh
./gradlew build                                          # compile + test all modules
./gradlew :order-service:build                           # one module
./gradlew :order-service:test                            # one module's tests
./gradlew :order-service:test --tests '*OrderServiceTest.someMethod'   # single test
./gradlew :order-service:bootRun                         # run one service locally
docker compose -f deploy/compose/compose.yaml up -d      # Postgres, Kafka, Kafka UI
docker compose -f deploy/compose/compose.yaml down -v    # stop + wipe volumes
```

## Local infrastructure (deploy/compose)

| What | Host address | Notes |
|---|---|---|
| Postgres 18 | `localhost:5432` | superuser `postgres`/`postgres`; DBs `auth_db`, `order_db`, `inventory_db`, each owned by `<svc>_user` (passwords `auth`/`order`/`inventory`) |
| Kafka 4.4 (KRaft) | `localhost:9092` | containers use `kafka:29092` |
| Kafka UI (kafbat) | http://localhost:8090 | |

- Per-service DBs/roles are made by `deploy/compose/postgres-init/01-create-databases.sh`, which **only runs on an empty volume**. After changing it, run `down -v` and then `up`.
- Each service role has CONNECT only on its own DB: `order_user` cannot open `inventory_db`, so DB-per-service is enforced, not just a convention.
- Dev-only default credentials; override in `deploy/compose/.env` (gitignored).
- Planned service ports (keep 8080 for the gateway): gateway 8080, auth 8081, order 8082, inventory 8083.
- The generated Testcontainers configs use `postgres:latest` / `apache/kafka-native:latest`; pin them to the Compose versions when writing real tests (Day 10).

CI (`.github/workflows/ci.yml`): push to `main` + all PRs → Temurin 21 → `gradle/actions/setup-gradle` (cache + wrapper validation) → `./gradlew build` (Testcontainers uses the runner's Docker) → upload test reports on failure.

## What we're building

A small online-store backend: users log in, place orders, stock updates follow.

```
Client
  │
[API Gateway]  Spring Cloud Gateway (WebMVC) · JWT check · routing
  │
  ├─► [Auth svc]   register, login, issue JWT ─────────── Postgres
  ├─► [Order svc]  orders, idempotency key ────────────── Postgres
  │      │ REST (OpenFeign + Resilience4j)
  │      ├──────────► [Inventory svc] stock, @Version lock ── Postgres
  │      │
  │      └─ OrderPlaced event ─► Kafka (topic: order-events) ─► Inventory consumes
  │
All on k3s · Argo CD deploy · GitHub Actions CI
```

One database per service; consistency through the REST call + Kafka event, never shared tables.

## Design decisions

### Stock: reserve over REST, confirm over Kafka (Option A, decided Dec 2)

```
POST /orders
  └─ Order ──REST (Feign)──► Inventory: reserve(items)     sync: instant yes/no
       │                       available -= qty, reserved += qty
       ├─ no stock / Inventory down → order REJECTED (no event)
       └─ save order (PLACED) → commit → OrderPlaced ─► Kafka ─► Inventory: confirm(orderId)
                                                              reserved -= qty  (stock is gone for good)
```
- The REST call and the event never both decrement: REST moves stock to *reserved*, the event *confirms* it.
- If the order fails after a successful reserve (e.g. save fails), the reservation must be released (compensation, Saga-style). Minimum: an explicit release call; stretch: reservation expiry.
- Rejected alternatives: B (REST checks, event decrements: stock can run out between check and event) and C (REST decrements, event is notification-only: Kafka adds nothing to the story).
- Write this up as `docs/adr/0002-reserve-then-confirm-stock.md`.

### Kafka code rules

1. **Kafka stays out of domain services.** `OrderService`/`InventoryService` never import Kafka types. Order publishes through an adapter (`OrderEventPublisher`); Inventory receives in an adapter (`@KafkaListener` class) that calls `InventoryService`. Unit tests (Mockito) need no broker; only adapter tests use Testcontainers.
2. **Publish only after the DB commit.** Never call `kafkaTemplate.send` inside an `@Transactional` method (dual-write problem: event goes out, commit fails). Use `@TransactionalEventListener(phase = AFTER_COMMIT)`. Production answer: Transactional Outbox (event row saved in the same transaction, a relay publishes it).

Kafka footprint: 1 topic `order-events` (key = `orderId`) + `order-events.DLT`, 1 event `OrderPlacedEvent`, 1 producer (order), 1 consumer group `inventory`, idempotency via a `processed_events` table in inventory_db. Boot 4 uses Jackson 3, so Spring Kafka JSON serializer names differ from Boot 3 tutorials: check current docs on Day 8.

## Versions and stack

- Java 21 · **Spring Boot 4.0.10** · **Spring Cloud 2025.1.5** (what start.spring.io pairs with 4.0.10, checked Dec 2, 2026) · Gradle multi-module (one wrapper at the root).
  - start.spring.io now defaults to Boot 4.2.0 / Cloud 2026.0.0 — always pass `bootVersion=4.0.10` so services don't drift.
- Spring Web, Spring Data JPA/Hibernate, Spring Security + JWT, Bean Validation, Flyway, springdoc OpenAPI, Actuator.
- OpenFeign, Resilience4j, Spring for Apache Kafka (KRaft, no ZooKeeper).
- JUnit 5, Mockito, Testcontainers (Postgres, Kafka).
- Docker (multi-stage builds), GitHub Actions (build, test, Trivy, push to GHCR), k3s + Argo CD, Actuator + Prometheus.

Boot 4 caveat: most tutorials show Boot 3. Check current docs when a starter or import name doesn't match. Don't guess versions — check what start.spring.io generates. Versioned libraries outside the Boot BOM:
- springdoc-openapi `3.0.3` (order-service). springdoc 3.0.x is built on Boot 4.0, 3.1 on 4.1, 3.2 on 4.2; keep it on the line that matches Boot. UI at `/swagger-ui.html`, spec at `/v3/api-docs`.

Known renames:
- Initializr `cloud-gateway` = servlet gateway → `spring-cloud-starter-gateway-server-webmvc` (`cloud-gateway-reactive` is the WebFlux one; we use WebMVC to match the other services).

## Target repo layout

```
order-platform/
├─ settings.gradle        includes the 4 services
├─ build.gradle           shared config (Java 21 toolchain, Spring Cloud BOM)
├─ gradlew, gradle/       ONE wrapper for the whole build
├─ gateway/
├─ auth-service/
├─ order-service/
├─ inventory-service/
├─ deploy/compose/compose.yaml   Postgres (one DB per service), Kafka (KRaft), Kafka UI
├─ deploy/k8s/
├─ docs/adr/              short decision records (why Kafka, why DB-per-service…)
├─ .github/workflows/ci.yml   ./gradlew build on push and PR
└─ README.md              what it is, architecture, how to run, design decisions
```

## Generating the services (start.spring.io)

Run from the repo root:

```sh
gen() {
  curl -s https://start.spring.io/starter.tgz \
    -d type=gradle-project -d language=java -d javaVersion=21 -d bootVersion=4.0.10 \
    -d groupId=dev.shubhrajit -d artifactId=$1 -d name=$1 -d baseDir=$1 \
    -d packageName=dev.shubhrajit.${1//-/} -d dependencies=$2 | tar -xzf -
}
COMMON=web,data-jpa,postgresql,flyway,validation,actuator,testcontainers
gen gateway           cloud-gateway,actuator
gen auth-service      $COMMON,security
gen order-service     $COMMON,cloud-feign,cloud-resilience4j,kafka
gen inventory-service $COMMON,kafka
```

Then join them into one multi-module build: root `settings.gradle` + root wrapper; remove each service's own wrapper and settings file. Done when `./gradlew build` passes from the root. (Done Dec 2.)

### How the build is wired (current)

- Gradle 9.9.3 wrapper at the root only.
- Root `build.gradle`: Boot/dependency-management plugins (`apply false`), then a `subprojects {}` block with the Java 21 toolchain, mavenCentral, the Spring Cloud BOM, the JUnit platform and group/version. Bump versions here only.
- Each `<service>/build.gradle` holds only its `dependencies {}`.
- Generated `*ApplicationTests.contextLoads` tests start Postgres/Kafka through Testcontainers (`TestcontainersConfiguration`), so **Docker must be running for `./gradlew build`**.
- `Test<Name>Application` (in `src/test`) runs a service locally with Testcontainers-backed DBs: `./gradlew :order-service:bootTestRun`.

## Day 0 (Dec 2) — done when

- [x] Step 0: existing project reviewed — none exists (the given path is this empty repo). Decision: start fresh.
- [x] Repo skeleton above created and pushed to a public GitHub repo (MIT license): https://github.com/Shubhrajit1pallob/order-platform
- [x] `./gradlew build` passes from the root (4 modules, 4 contextLoads tests green, Dec 2)
- [x] `docker compose up` starts Postgres (+ Kafka, Kafka UI) — verified Dec 2: all healthy, DB isolation works, Kafka topic round trip OK, Kafka UI sees 1 broker
- [x] CI workflow runs `./gradlew build` and is green (first run on push of 1964a16: success, build job 103s)
- [x] LICENSE (MIT) added
- [x] 14 issues created, label `sprint-day`: **issue #N = Day N**, each with build, done-when and branch name `day-NN-<slug>`. Daily PR body: `Closes #N`.
- [x] PR template: `.github/pull_request_template.md` (active once committed to `main`)
- [x] GitHub Project board "Order Platform Sprint" (public, linked to repo), all 14 issues in Todo: https://github.com/users/Shubhrajit1pallob/projects/1
  - Daily: move issue #N to In Progress (`gh project item-edit` or web UI) → PR with `Closes #N` → merge → card goes to Done.
- [x] `docs/adr/0001-why-microservices.md` written (drafted Dec 9, goes in the Day 2 PR)

## 14-day plan

| Day | Date | Build | Done when |
|---|---|---|---|
| 1 | Thu Dec 3 | Order svc skeleton, Postgres in Compose | GET /orders returns from Postgres ✅ (Dec 4: 2 seeded rows, HTTP 200) |
| 2 | Fri Dec 4 | Order CRUD, JPA, Flyway, validation, global exception handler, springdoc | Swagger lists endpoints; bad input → clean 400 ✅ (Dec 9: 4 endpoints in Swagger; 400/404/409 as ProblemDetail; PR pending) |
| 3 | Sat Dec 5 | Auth svc: register, login, BCrypt, JWT | Login returns a signed JWT |
| 4 | Sun Dec 6 | Gateway: routes, JWT validation, USER/ADMIN roles | No token → 401 at gateway |
| 5 | Mon Dec 7 | Inventory svc; Order → Inventory via OpenFeign (reserve) | Placing an order reserves stock; no stock → order rejected |
| 6 | Tue Dec 8 | Resilience4j retry/timeout/circuit breaker; idempotency key on POST /orders | Inventory down → fallback; repeat POST → no duplicate |
| 7 | Wed Dec 9 | Buffer; @Version optimistic locking | Two parallel orders for last item → exactly one succeeds |
| 8 | Thu Dec 10 | Kafka: Order publishes OrderPlaced (after commit), Inventory confirms reservation | Event flows end to end; reserved → confirmed |
| 9 | Fri Dec 11 | Key by orderId; idempotent consumer; dead-letter topic | Replayed event changes nothing; bad event → DLT |
| 10 | Sat Dec 12 | JUnit 5 + Mockito; Testcontainers (Postgres, Kafka) | `./gradlew test` passes; coverage report |
| 11 | Sun Dec 13 | Dockerfiles; full Compose stack; CI: build, test, Trivy, GHCR | One command runs stack; CI green |
| 12 | Mon Dec 14 | k3s manifests, Secrets, Argo CD; Actuator + Prometheus | Stack runs on k3s |
| 13 | Tue Dec 15 | README, diagram, k6 load test, resume numbers | README explains each design choice |
| 14 | Wed Dec 16 | Buffer + mock interview | I can whiteboard the system in 5 min |

Cut order if behind (cut from the top): k6 load test → Argo CD (use kubectl apply) → dead-letter topic → Gateway (JWT check in each service) → Kafka (keep REST). Never cut: security, inter-service calls, tests. No new features after Day 11.

## Interview angle

I'll be asked about: @Transactional and when it fails, N+1 queries, the Security filter chain, what happens when Inventory is down, duplicate Kafka messages, why partitions are keyed by orderId, how the gateway trusts a request, and scaling to 10x. Help me hit these problems for real while building, so my answers come from experience.

I also have talking points linking this to my SER 515 team project (a Java 21 Swing "Scrum Simulator" using State/Factory/Singleton patterns, JSON file storage, JUnit 5 + SpotBugs in CI). Useful contrasts: State pattern → order status lifecycle; hand-built factories/singletons → Spring DI; JSON file → Postgres + transactions.

## Where the plan lives

My plan doc and tracker are on claude.ai (you can't open them): "Java Backend Sprint: 14-Day Plan" and "Java Backend Sprint Tracker". Everything you need is in this file; I'll update status in the tracker myself.
