# 16. Testing strategy and coverage floor

Date: 2026-11-29

## Status

Accepted

## Context

Services now contain business rules, concurrency, time-based behavior and
calls to other services. These need automated tests that are fast, reliable
and meaningful, and the project needs a way to keep test coverage from
silently degrading as code grows.

Several choices had to be made: what to replace with test doubles, how to
test time-dependent logic without waiting, how to test HTTP clients
including their timeouts, and whether to enforce a coverage threshold.

## Decision

**Test layers**

- **Unit tests** cover repositories and services without starting Spring.
- **Slice tests** (`@WebMvcTest`) cover the HTTP layer: status codes,
  validation and the Problem Details contract (ADR 10).
- The full application context is loaded only by a single smoke test.

**Test doubles**

- Only dependencies that cross the network are replaced with mocks.
- In-memory collaborators, such as repositories, are used for real.
- Time is controlled through an injected `Clock`, so expiration rules are
  tested by advancing the clock instead of waiting.
- Business metrics are verified against a `SimpleMeterRegistry`, so tests
  also check the guarantees of ADR 15.

**HTTP clients**

Clients are tested against a real lightweight HTTP server from the JDK,
started on a random port. Mocking the request factory would bypass the
client's own timeout configuration, which is one of the behaviors that most
needs testing.

**Coverage**

JaCoCo measures coverage, and `./mvnw verify` fails below 90% line coverage
or 80% branch coverage per service. The threshold works as a floor against
regressions, not as a target to chase.

## Consequences

- The test suite runs in seconds and does not depend on other services.
- Concurrency is tested with real threads, but some race-only paths cannot
  be reached deterministically and stay uncovered by design.
- New code without tests can lower coverage below the floor and fail the
  build, which is intended.
- Mockito is loaded as a Java agent, so test runs keep working as the JDK
  restricts dynamic agent loading.
- Each new service is expected to follow this strategy from the start.