# Wallet & Ledger Service

**Live demo:** https://wallet-ledger-service-dgzh.onrender.com/swagger-ui.html (free instance, so the first request may take about a minute to wake up)

A backend service that holds wallets and moves money between them safely. It is built with **Java 21, Spring Boot 3, PostgreSQL and Redis**, and it keeps balances correct under concurrent requests and client retries.

Money is easy to get wrong: two requests can spend the same funds, a retried request can pay twice, and a crash halfway through can leave one side debited and the other not. This project is a small, readable answer to those problems.

## Features

- **Double-entry ledger.** Every movement writes an immutable debit and credit line. A database trigger blocks any update or delete on ledger rows.
- **Concurrency-safe transfers.** One database transaction per transfer, with `SELECT ... FOR UPDATE` row locks taken in a fixed order so opposite transfers (A to B and B to A) cannot deadlock.
- **Idempotent API.** The `Idempotency-Key` header makes retries safe. PostgreSQL (unique key, `INSERT ... ON CONFLICT DO NOTHING`) is the source of truth, and Redis is a fast first check.
- **Integer money.** Amounts are `BIGINT` minor units (paise or cents), never floating point. A `CHECK (balance >= 0)` constraint is a second safety net behind the application checks.
- **Redis rate limiting** on the transfer endpoint, failing open if Redis is down.
- **Validation and error handling.** Bean Validation on every request; errors are returned as RFC 7807 problem responses with correct status codes (400, 404, 409, 422, 429).
- **Pagination, sorting and filtering** on accounts and on the ledger, with an allow-list of sortable fields.
- **Observability.** Spring Actuator health, Prometheus metrics (including `wallet.transfers` counters), and structured logging.
- **OpenAPI / Swagger UI**, Flyway migrations, Docker Compose, GitHub Actions CI, JaCoCo coverage.

## Tech stack

| Area | Technology |
|---|---|
| Language / framework | Java 21, Spring Boot 3.3, Spring Data JPA (Hibernate) |
| Database | PostgreSQL 16, Flyway migrations, HikariCP connection pool |
| Cache / rate limit | Redis 7 (Spring Data Redis) |
| API docs | springdoc-openapi (Swagger UI) |
| Monitoring | Spring Actuator, Micrometer, Prometheus |
| Testing | JUnit 5, AssertJ, MockMvc, Testcontainers (real PostgreSQL and Redis), JaCoCo |
| DevOps | Docker, Docker Compose, GitHub Actions, k6 |

A frontend is intentionally not included: the project is about backend correctness, and Swagger UI plus the Postman collection are enough to exercise it.

## Architecture

```mermaid
flowchart LR
    Client -->|POST /api/v1/transfers| RL[Rate limit filter]
    RL -->|counter| Redis[(Redis)]
    RL --> TC[TransferController]
    TC --> TF[TransferFacade]
    TF -->|1. fast replay check| Redis
    TF -->|2. execute| TS[TransferService<br/>one DB transaction]
    TS -->|claim key, lock rows,<br/>write balances + ledger| PG[(PostgreSQL)]
    App[Spring Boot app] -->|/actuator/prometheus| Prom[Prometheus]
```

**What happens on `POST /api/v1/transfers`:**

1. The rate limit filter counts the request per client address in Redis.
2. `TransferFacade` validates the idempotency key and checks Redis for an earlier result.
3. On a miss, `TransferService` opens one transaction: it claims the key with `INSERT ... ON CONFLICT DO NOTHING`, locks both accounts in sorted-ID order, debits and credits them, writes the transfer and two ledger lines, and stores the response against the key.
4. If anything fails, the whole transaction rolls back, so no money moves and no partial state remains.
5. A retry with the same key returns the stored response (`200` and `Idempotent-Replayed: true`). The same key with a different payload returns `409`.

## Project structure

```
wallet-ledger/
├── pom.xml
├── Dockerfile
├── docker-compose.yml
├── .env.example
├── docker/prometheus.yml
├── k6/transfer-load.js
├── postman/wallet-ledger.postman_collection.json
├── .github/workflows/ci.yml
└── src/
    ├── main/java/com/swayam/wallet/
    │   ├── WalletApplication.java
    │   ├── account/       Account entity, repository, service, controller, DTOs
    │   ├── ledger/        LedgerEntry entity, repository, DTOs
    │   ├── transfer/      TransferService, TransferFacade, IdempotencyCache, controller, DTOs
    │   ├── idempotency/   IdempotencyRecord and repository
    │   ├── ratelimit/     RateLimitFilter (Redis)
    │   ├── common/        Exceptions, ApiExceptionHandler, PageResponse, SortValidator
    │   └── config/        OpenApiConfig
    ├── main/resources/
    │   ├── application.yml, application-dev.yml
    │   └── db/migration/  V1 accounts, V2 transfers + ledger, V3 idempotency keys
    │   └── db/seed/       V100 demo accounts (dev profile only)
    └── test/java/com/swayam/wallet/
        ├── AbstractIntegrationTest.java   Testcontainers PostgreSQL + Redis
        ├── account/AccountTest.java
        ├── transfer/  TransferRequestHashTest, TransferConcurrencyIT, IdempotencyIT, WalletApiIT
        └── ratelimit/RateLimitIT.java
```

## Database schema

| Table | Purpose | Key constraints |
|---|---|---|
| `accounts` | Wallets and their current balance | `CHECK (balance >= 0)` |
| `transfers` | One row per completed transfer | `amount > 0`, `from_account_id <> to_account_id`, foreign keys |
| `ledger_entries` | Append-only debit and credit lines | `direction IN ('DEBIT','CREDIT')`, `amount > 0`, update/delete trigger blocks changes |
| `idempotency_keys` | Stored outcome per `Idempotency-Key` | primary key on the key |

Indexes: `accounts(created_at DESC)`, `transfers(from_account_id)`, `transfers(to_account_id)`, `ledger_entries(account_id, created_at DESC)`, `ledger_entries(transfer_id)`, `idempotency_keys(created_at)`.

## API

Interactive docs: <http://localhost:8080/swagger-ui.html> (OpenAPI JSON at `/v3/api-docs`).

| Method | Path | Description | Success |
|---|---|---|---|
| POST | `/api/v1/accounts` | Create an account | 201 |
| GET | `/api/v1/accounts` | List accounts (`owner`, `page`, `size`, `sort`) | 200 |
| GET | `/api/v1/accounts/{id}` | Get one account | 200 |
| POST | `/api/v1/accounts/{id}/deposit` | Deposit funds | 200 |
| GET | `/api/v1/accounts/{id}/ledger` | Ledger (`direction`, `page`, `size`, `sort`) | 200 |
| POST | `/api/v1/transfers` | Transfer funds (needs `Idempotency-Key`) | 201 / 200 replay |
| GET | `/actuator/health` | Health | 200 |
| GET | `/actuator/prometheus` | Metrics | 200 |

Sortable fields: accounts `createdAt`, `ownerName`, `balance`; ledger `createdAt`, `amount`, `balanceAfter`.

Error statuses: `400` validation or malformed input, `404` unknown account, `409` idempotency key reused with a different payload, `422` insufficient funds, `429` rate limit exceeded.

### Example requests

The `dev` profile loads three demo accounts:
`a0000000-0000-4000-8000-000000000001` (Alice, 500000), `...0002` (Bob, 250000) and `...0003` (Chitra, 100000), in paise.

```bash
# Create an account
curl -s -X POST localhost:8080/api/v1/accounts \
  -H 'Content-Type: application/json' -d '{"ownerName":"Demo User"}'

# Deposit 10000 (100.00)
curl -s -X POST localhost:8080/api/v1/accounts/a0000000-0000-4000-8000-000000000001/deposit \
  -H 'Content-Type: application/json' -d '{"amount":10000,"description":"Top up"}'

# Transfer 50000 from Alice to Bob (safe to retry with the same key)
curl -s -X POST localhost:8080/api/v1/transfers \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: order-1001' \
  -d '{"fromAccountId":"a0000000-0000-4000-8000-000000000001","toAccountId":"a0000000-0000-4000-8000-000000000002","amount":50000}'
```

Response (`201 Created`; a retry returns `200` with header `Idempotent-Replayed: true` and the same body):

```json
{
  "transferId": "6f2c1a64-9d4e-4c61-8f0c-1b6d2f5e7a90",
  "fromAccountId": "a0000000-0000-4000-8000-000000000001",
  "toAccountId": "a0000000-0000-4000-8000-000000000002",
  "amount": 50000,
  "fromBalanceAfter": 450000,
  "toBalanceAfter": 300000,
  "createdAt": "2026-01-15T10:30:00.123456Z"
}
```

Insufficient funds (`422`, `application/problem+json`):

```json
{
  "title": "Insufficient funds",
  "status": 422,
  "detail": "Insufficient funds in account a0000000-0000-4000-8000-000000000003: requested 999999999, available 100000"
}
```

A Postman collection is in `postman/`.

## Run locally (VS Code)

Requirements: JDK 21, Maven 3.9+, Docker.

```bash
cp .env.example .env            # then set DB_PASSWORD in .env
docker compose up -d postgres redis
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

The app reads `.env` automatically. Open <http://localhost:8080/swagger-ui.html>.

## Run everything with Docker

```bash
cp .env.example .env            # then set DB_PASSWORD in .env
docker compose up --build
```

- API and Swagger UI: <http://localhost:8080/swagger-ui.html>
- Prometheus: <http://localhost:9090>

Compose starts the app with the `dev` profile (demo accounts). Set `SPRING_PROFILES_ACTIVE=` to an empty value or another profile to skip the seed data.

## Testing

```bash
mvn verify
```

This runs the unit tests and the integration tests, and writes a JaCoCo report to `target/site/jacoco/index.html`. Integration tests start real PostgreSQL and Redis containers with Testcontainers, so **Docker must be running**.

What the tests cover:

- **Concurrency:** 200 random transfers on 32 threads across 5 accounts. The total balance is unchanged, no balance goes negative, and each balance equals its ledger credits minus debits.
- **Deadlocks:** 500 simultaneous A-to-B and B-to-A transfers all succeed.
- **Idempotency:** 20 parallel requests with one key move money exactly once; reusing a key with a different payload is rejected.
- **API behaviour:** the transfer flow with replay, insufficient funds, validation errors, missing header, unknown accounts, filtering, sorting, pagination, health and OpenAPI.
- **Rate limiting:** requests over the limit receive `429` with `Retry-After`.

## Load testing

With [k6](https://k6.io) installed, raise the rate limit and run:

```bash
RATE_LIMIT_TRANSFERS_PER_MINUTE=1000000 docker compose up -d --build
k6 run k6/transfer-load.js
```

k6 prints requests per second and latency percentiles for your machine. Results depend on hardware, so measure them yourself before quoting any numbers.

## Configuration

All settings come from environment variables (or `.env`); see `.env.example`. There are no credentials in the repository.

| Variable | Default | Meaning |
|---|---|---|
| `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER` | `localhost`, `5432`, `wallet`, `wallet` | PostgreSQL connection |
| `DB_PASSWORD` | none (required) | PostgreSQL password |
| `DB_POOL_SIZE` | `20` | HikariCP maximum pool size |
| `REDIS_HOST`, `REDIS_PORT` | `localhost`, `6379` | Redis connection |
| `RATE_LIMIT_TRANSFERS_PER_MINUTE` | `120` | Per-client limit on `POST /api/v1/transfers` |

## Design notes and limitations

- **No authentication.** The API is open so it can be explored easily. A real deployment would add authentication and tie each wallet to its owner.
- **Single currency.** Amounts are integers in one currency's minor unit.
- **Rate limit** is a fixed one-minute window keyed by client address. Behind a proxy, configure forwarded headers so the real address is used.
- **Failed transfers are not stored.** A rejected transfer (for example insufficient funds) rolls back its idempotency record, so the client can retry the same key after fixing the cause.
- **Idempotency records** are kept indefinitely. A scheduled cleanup using `idempotency_keys.created_at` would be the next step.

## License

MIT, see [LICENSE](LICENSE).
