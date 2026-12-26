# ADR 0001: Split the system into microservices

- **Status:** Accepted
- **Date:** 2026-12-09 (decided Dec 2, at project start)

## Context

The system has four concerns with different reasons to change: authentication, orders, stock, and request routing.
It is also a portfolio project: I need hands-on experience with problems that only appear between services
(network calls that fail, data consistency without shared transactions, events, deployment of several apps).

## Decision

Four Spring Boot services in one Gradle multi-module repo: **gateway, auth, order, inventory**.
Each service owns its own Postgres database (enforced with per-service roles, not just convention).
Services talk over REST (Order → Inventory to reserve stock) and Kafka (`OrderPlaced` to confirm it); never through shared tables.

## Consequences

- **Good:** each service can be deployed, scaled and reasoned about on its own; a slow Inventory can't block Auth;
  clear ownership of data.
- **Costs:** no cross-service transactions, so consistency needs a Saga (reserve → confirm / release, see ADR 0002);
  every call can fail, so timeouts, retries and circuit breakers are required (Resilience4j); more moving parts to run
  (Compose locally, k3s in production) and to debug (logs and traces span services).
- **Honest trade-off:** at this size a **modular monolith** would be simpler and faster to build. I chose
  microservices to learn and demonstrate the distributed-systems problems above. In a real team of this size I would
  start with a modular monolith and split out a service only when it needs independent scaling or deployment.
