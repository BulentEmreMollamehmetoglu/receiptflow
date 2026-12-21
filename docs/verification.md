# Verification

- Java 21, Maven 3.9.11, Spring Boot 3.5.10.
- Red (controller/service absent): seven tests failed with the expected missing-endpoint HTTP 404.
- Green (implementation restored): seven tests passed, zero failures, zero errors, zero skipped.
- Embedded Tomcat HTTP smoke verified fallback, duplicate capture, rollback/retry, duplicate worker, one ledger entry, and delivery of the demo HTML.
- Browser viewport and click-level visual checks were not performed.
- Reproduce with `mvn test`, then `mvn spring-boot:run` and `python scripts/smoke.py` in a second terminal.
