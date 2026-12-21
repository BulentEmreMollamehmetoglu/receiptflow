# ReceiptFlow — reliable expense ingestion
Java 21 + Spring Boot 3.5 + JDBC/H2. A synthetic backend prototype focused on financial correctness, not a replacement for an expense product.

## Try it
Prerequisites: JDK 21, Maven 3.9+, Python 3 (optional smoke test).
Run `mvn test` then `mvn spring-boot:run`. Open [http://127.0.0.1:8097](http://127.0.0.1:8097).
Choose **Provider failover**, **Duplicate request**, or **Interrupted posting**. Results are live JSON responses from the Java backend, not canned graphics.
In a second terminal, `python scripts/smoke.py`. Expected: HTTP smoke PASS; ledger increases by exactly one despite injected duplicate and timeout.
The database is in-memory by default; use `SPRING_DATASOURCE_URL=jdbc:h2:file:./receiptflow` for persistent local state (PowerShell: set `$env:SPRING_DATASOURCE_URL` first).
 
## Architecture
```mermaid
flowchart LR
  A[Receipt API] --> B[Simulated extraction provider]
  B --> V[Validate normalized amounts]
  V --> T[One DB transaction]
  T --> R[(Receipt)]
  T --> O[(Outbox)]
  O --> W[Manual worker]
  W --> L[(Ledger)]
  W --> O
```
The worker inserts the ledger row and completes its outbox event in the same transaction. An injected failure after the ledger insert rolls both back. Retry records use a separate transaction with an error code only; third consecutive failure moves the event to DEAD_LETTER. A repeated successful worker call is a no-op. Unique keys protect stored data; synchronized Java methods coordinate this single-JVM demonstration. Same key + different business fields returns HTTP 409. Minor units preserve exact arithmetic; tax cannot exceed gross. The card token fixture is excluded from provider and persistent storage.

## What the demo demonstrates

| Property | How it is verified |
|---|---|
| Duplicate prevention | Repeated API submission uses the original receipt and outbox row; altered payload returns HTTP 409 |
| Reliable posting | An intentionally interrupted transaction rolls back the ledger insert before retry |
| Terminal failure | Three simulated posting failures move the event into a dead-letter state |
| Financial arithmetic | Integer minor units; tax cannot exceed gross |
| Sensitive-data minimization | Synthetic payment-token fixture is deliberately never persisted or returned |
| Observability | Event attempts, state transitions and aggregate metrics |

## API
- `POST /receipts`: capture a structured synthetic receipt with an `Idempotency-Key` header.
- `GET /receipts/{id}`: normalized receipt and simulated extraction outcome.
- `GET /outbox/{id}`: posting event status and attempt count.
- `POST /worker/{id}`: manually invoke posting; `?fail=true` deliberately interrupts the transaction.
- `GET /metrics`: aggregate receipt, posting, fallback and failure counters.

See [design](docs/design.md) and [verification](docs/verification.md) for implementation boundaries and reproducible tests.

## Scope and limitations
This is an original, AI-assisted portfolio prototype intended for local demonstration with generated fixtures only. It does not call real OCR, LLM, payment, or accounting providers. It uses H2, not verified Kafka or PostgreSQL; there is no production deployment, service-level benchmark, authentication, multi-tenant permission service, encryption or complete privacy control. Do not expose the endpoints publicly or provide actual receipt/payment data.

In production, use durable storage, atomic worker claiming or database row locks, distributed-worker coordination, authentication, encrypted persistence, provider contracts, and an evaluation dataset. A process crash between rollback and retry bookkeeping can undercount attempts; the ledger transaction and primary key protect against duplicate posting. No external data or company systems were used.
