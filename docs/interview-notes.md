# Interview notes

Questions this project lets me answer from experience, with the file that proves it.
One section per day; add to it as each piece is built.

## Day 2 · DTOs (`CreateOrderRequest`, `OrderResponse`)

### Why not return the JPA entity from the controller?
- The API becomes a mirror of the table: rename a column and every client breaks.
- Fields I never meant to expose leak out as soon as they're added to the entity.
- With relationships, serializing entities triggers lazy loading (extra queries or
  `LazyInitializationException` with `open-in-view: false`) or infinite recursion (order → item → order).
- **One line:** "Entities model the table, DTOs model the API contract; I keep them separate so each can change on its own."
- Proof: `OrderResponse.from(Order)` is the only place an entity becomes JSON.

### Why a separate request DTO? (mass assignment)
- If the endpoint bound JSON straight into `Order`, a client could send `"status": "CONFIRMED"` or an `id`.
- `CreateOrderRequest` has only `totalAmount`, so that is all a client can influence; the service sets `PLACED`,
  the DB sets `id` and `created_at`.
- Name of the attack: **mass assignment / over-posting** (OWASP API Security Top 10: "Broken Object Property Level Authorization").

### "Why not just ignore `id` on the entity instead of a whole DTO?" (blacklist vs whitelist)
- Possible: `@JsonProperty(access = READ_ONLY)` on `Order.id` makes Jackson skip it in requests.
- But that's a **blacklist** (opt-out): every field is client-writable unless someone remembers to block it.
  Add `discount` to the entity later, forget the annotation → clients set their own discount. Silent hole.
- A request DTO is a **whitelist** (opt-in): only fields listed in the record can be set; a new entity
  field is protected by default. Forgetting means a missing feature, not a security bug.
- Also: different endpoints need different inputs (one small record each), validation stays off the entity,
  and Swagger shows the request shape instead of entity internals.
- **One line:** "Ignoring fields is opt-out, so every new field is exposed by default; a request DTO is opt-in, so safe is the default."

### Where does validation happen, and why in more than one place?
```
client ──► @Valid on DTO (400, readable message) ──► domain rules (409) ──► DB constraints (last line of defense)
```
- Bean Validation on the request gives the client a clear 400 before any work is done.
- The domain enforces business rules (e.g. a terminal order can't be cancelled).
- `NOT NULL` / `CHECK (total_amount >= 0)` in Flyway V1 catch anything that slips past code (another service, a bug, a manual insert).
- The API is stricter than the DB on purpose: `@Positive` (no zero-value orders) vs the DB's `>= 0`.

### What makes `@NotNull` etc. actually run?
- `@Valid` on the controller parameter. Without it the annotations are just decoration and bad input reaches the service.
- Failure throws `MethodArgumentNotValidException` → mapped to a 400 `ProblemDetail` by the global handler (Day 2, step 5).
- Follow-up they may ask: `@Valid` vs `@Validated` — `@Validated` (Spring) also supports validation groups and
  method-level validation on services.

### Why `BigDecimal` for money, not `double`?
- `double` is binary floating point: `0.1 + 0.2 = 0.30000000000000004`. Money needs exact decimal arithmetic.
- `@Digits(integer = 10, fraction = 2)` keeps input inside the column's `NUMERIC(12, 2)`, so the DB never has to round or reject it.
- Follow-up: compare with `compareTo`, not `equals` (`2.0` and `2.00` are not `equals`).

### Why Java `record`s for DTOs?
- Immutable, no boilerplate: constructor, accessors, `equals`/`hashCode`/`toString` generated.
- DTOs only carry data, so immutability is free safety (no one mutates a request halfway through).
- Accessors are `totalAmount()`, not `getTotalAmount()`; Jackson handles records natively.
- Follow-up: why not a record for the **entity**? JPA needs a no-arg constructor and mutable fields (Hibernate sets them after construction, and uses proxies) — records are final and immutable.

### Who should calculate the order total? (security)
- Today the client sends `totalAmount` — a stepping stone. A client choosing its own price is a real vulnerability.
- Day 5: the client sends items (product + quantity); the server looks up prices and computes the total.
- **One line:** "The server never trusts money from the client."

### Where should mapping code live?
- `OrderResponse.from(Order)` on the DTO: dependencies point web → domain; the entity knows nothing about the API.
- At scale: a mapper class or MapStruct (compile-time generated mappers, no reflection).

## Day 2 · Order lifecycle (`OrderStatus.canTransitionTo`, `Order.cancel`)

### Where do business rules live? (rich domain model)
- In the domain: `OrderStatus` knows the legal transitions, `Order` enforces them. No `setStatus`, so the
  only way to change status is a named action (`cancel()`), which always checks the rule.
- Contrast: an "anemic" model (entity = getters/setters, rules as `if (status == ...)` scattered in services):
  any new code path can skip the check.
- **One line:** "The entity guards its own invariants; services orchestrate, they don't re-implement rules."

### State pattern
- `PLACED → CONFIRMED | REJECTED | CANCELLED`; terminal states allow nothing.
- Same idea as the State pattern in my SER 515 Scrum Simulator, done with an enum + switch instead of a
  class per state: lighter, and enough when states only differ in allowed transitions, not behaviour.
- Exhaustive `switch` expression (Java 21): adding a status constant without deciding its transitions is a
  **compile error**, not a runtime surprise.

### Why a custom exception instead of `IllegalStateException`?
- The global handler maps it to **409 Conflict** ("request is valid, but conflicts with the resource's current state").
- Mapping all `IllegalStateException`s to 409 would also turn unrelated bugs from Spring/Hibernate/our code into a
  misleading 409 instead of a 500 that gets noticed.
- It's unchecked (`RuntimeException`): `@Transactional` rolls back on unchecked exceptions by default, not on checked ones.

### 400 vs 404 vs 409
- 400: the request itself is malformed/invalid (`totalAmount: -5`) — fails `@Valid`.
- 404: the order id doesn't exist.
- 409: the request is fine, but the order's state forbids it (cancel a CONFIRMED order).

## Day 2 · Service layer (`OrderService`, `OrderNotFoundException`)

### Why a service layer between controller and repository?
- Controller = HTTP (paths, status codes, `@Valid`). Service = use cases + **transaction boundary**.
  Repository = data access. Entity = business rules.
- The same use case can later be called from a Kafka listener (Day 8) without going through HTTP.

### `@Transactional`: what it does and when it fails
- Spring wraps the bean in a **proxy**; the proxy opens a transaction before the method and commits after
  (or rolls back on an unchecked exception).
- Fails silently when:
  1. **Self-invocation**: `this.cancel()` from inside the same class skips the proxy → no transaction.
  2. **Non-public methods**: the proxy only intercepts public calls.
  3. **Checked exceptions**: no rollback by default (needs `rollbackFor`). Our exceptions are unchecked on purpose.
  4. The bean isn't Spring-managed (created with `new`).
- Class-level `@Transactional(readOnly = true)` + `@Transactional` on writes: a safe default; `readOnly`
  lets Hibernate skip dirty checking and lets the driver/DB optimise.

### Dirty checking: why `cancel()` never calls `save()`
- Inside a transaction, a loaded entity is **managed** by the persistence context. Hibernate keeps a snapshot,
  compares it at commit, and issues the `UPDATE` itself.
- Seen in the logs: `select ... where id=?` then `update orders set status=?,total_amount=? where id=?`, with no `save()` in the code.
- Follow-up: the UPDATE sets **all** columns, not just `status` (Hibernate's default; `@DynamicUpdate` changes that).
- Follow-up: outside a transaction (or after it ends) the entity is **detached** and changes are lost.

### Bug I hit: `createdAt` was `null` right after create
- `created_at` is filled by the DB (`DEFAULT now()`); `insertable = false` stops Hibernate writing it, but
  Hibernate also never **read it back**, so `create()` returned `createdAt: null` while `GET /orders/{id}` showed it.
- Found with a throwaway test against Testcontainers Postgres before wiring the controller.
- Fix: `@Generated` on the field → Hibernate fetches it in the same statement: `insert ... returning id, created_at`.
- **Lesson:** DB-generated values and the in-memory entity can disagree; know which values the ORM re-reads (the IDENTITY id, yes; defaults, only if told).

### Why the service returns DTOs, not entities
- Entities stay inside the transaction. With `open-in-view: false`, touching a lazy relation in the controller
  would throw `LazyInitializationException`; converting inside the service avoids that class of bug.

### `Optional.orElseThrow` → 404
- `findById` returns `Optional<Order>`; `orElseThrow(() -> new OrderNotFoundException(id))` turns "missing" into a
  domain exception, which the global handler (step 5) maps to 404. No `null` checks, no `if (order == null)`.

## Day 2 · Controller (`OrderController`)

| Method | Path | Success | Errors (after step 5) |
|---|---|---|---|
| GET | `/orders` | 200 list | |
| GET | `/orders/{id}` | 200 | 404 unknown id |
| POST | `/orders` | **201** + `Location: /orders/{id}` | 400 invalid body |
| POST | `/orders/{id}/cancel` | 200 | 404, 409 already terminal |

### Why 201 + `Location` for POST?
- HTTP semantics: 201 Created says a resource now exists; `Location` tells the client its URL, so it never
  has to build URLs itself. Verified: `POST` → `201`, `Location: http://localhost:8082/orders/3`.
- `ServletUriComponentsBuilder.fromCurrentRequest()` builds it from the actual request (host, port, path),
  so it stays correct behind the gateway later.

### Why `POST /orders/{id}/cancel` instead of `PUT`/`PATCH` status or `DELETE`?
- Cancelling is a business **action** with rules, not a field edit. `PATCH {"status": "CANCELLED"}` invites
  clients to send `CONFIRMED` too, and the server would have to reverse-engineer intent.
- `DELETE` would destroy history; real systems keep cancelled orders (audit, refunds, reporting).
- Trade-off: it's less "pure REST" (a verb in the URL). Common in practice (Stripe: `POST /v1/payment_intents/{id}/cancel`).

### Thin controller
- No business logic and no try/catch: it translates HTTP ↔ service calls. Errors bubble up to the global
  exception handler, so error format is defined once (step 5).
- Constructor injection of `OrderService`, not the repository: the controller can't bypass the transaction boundary.

### Proof that the request DTO blocks mass assignment
- Sent `{"totalAmount": 1.00, "status": "CONFIRMED", "id": 1}` → got `201`, `id: 4`, `status: PLACED`.
  The extra fields had nowhere to go and were dropped.
- Follow-up: should unknown fields be **rejected** (400) instead of ignored? Strict
  (`FAIL_ON_UNKNOWN_PROPERTIES`) catches client typos; lenient lets old clients keep working when the API
  evolves. Lenient is Spring's default and the usual choice for public APIs.

### Before the exception handler (why step 5 exists)
- Cancel twice → **500** "Internal Server Error" (should be 409). Unknown id → **500** (should be 404).
  Bad input → 400 but with no detail about which field. A client can't tell its own mistake from a server bug.

## Day 2 · Global exception handler (`GlobalExceptionHandler`)

### How do you handle errors in a Spring REST API?
- One `@RestControllerAdvice` class; `@ExceptionHandler` methods map exception types → HTTP responses.
  Controllers and services just throw; nobody writes try/catch for HTTP concerns.
```
controller/service throws ─► DispatcherServlet ─► @RestControllerAdvice ─► ProblemDetail JSON
OrderNotFoundException        404  "Order not found"
InvalidOrderStateException    409  "Invalid order state"
@Valid fails                  400  "Validation failed" + errors[{field, message}]
anything else                 500  generic message, full stack trace logged
```

### What is `ProblemDetail` / RFC 9457?
- The IETF standard JSON shape for HTTP API errors: `type`, `title`, `status`, `detail`, `instance`, plus
  custom properties (we add `errors`). Built into Spring 6+; clients can parse every error the same way.
- Real output: `{"title":"Validation failed","status":400,"errors":[{"field":"totalAmount","message":"must be greater than 0"}]}`

### Why extend `ResponseEntityExceptionHandler`?
- It already maps Spring MVC's own exceptions (malformed JSON, `/orders/abc`, unknown path, wrong method)
  to ProblemDetail, so *every* error has one format. Verified: broken JSON → 400, `/orders/abc` → 400, `/nope` → 404.
- Override `handleMethodArgumentNotValid` to add the per-field list instead of re-implementing it.

### Why does the catch-all 500 hide the message?
- `ex.getMessage()` from a deep exception can contain SQL, table/class names or user data: information leakage
  (OWASP: security misconfiguration / improper error handling).
- Client gets a generic message; the stack trace goes to the **log**, where we can see it.
- Follow-up: in production add a correlation/trace id to both the log line and the response so support can match them.

### Before → after (measured on this service)
| Request | Before | After |
|---|---|---|
| cancel twice | 500 | 409 + reason |
| unknown id | 500 | 404 |
| `totalAmount: -5` | 400, no detail | 400 + `field: totalAmount, must be greater than 0` |

### Record vs `Map` for small payloads (`GlobalExceptionHandler.FieldErrorDetail`)
- First version built each validation error with `Map.of("field", ..., "message", ...)`. `Map.of` has no defined
  iteration order, so the JSON came out as `{"message": ..., "field": ...}` and could differ between runs.
- Replaced with `record FieldErrorDetail(String field, String message)`: Jackson writes record components in
  declaration order, the compiler catches a typo'd key, and the type documents the response shape.
- Why the handler itself isn't a record: records implicitly extend `java.lang.Record` and can't extend another
  class (we extend `ResponseEntityExceptionHandler`), and records are for data, not behaviour.
