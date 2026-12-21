# Design: receipt capture to accounting
Scope: synthetic structured capture, simulated primary/fallback, validation (minor units and tax bounded by gross),
transactionally persist receipt + outbox, synchronous test-triggered worker, transactionally post ledger + mark done.
A failed worker rolls back its ledger write before retry metadata; three failures dead-letter.
A local single JVM serializes writes. The outbox is a relational table, not Kafka. Idempotency keys are uniquely constrained; changed business inputs conflict.
Payment token is excluded from both provider and persisted columns. This is a local exercise, not a privacy certification.
Tests use real Spring HTTP routing, H2 and transaction boundaries. Run tests, package, then smoke test the actual service.
