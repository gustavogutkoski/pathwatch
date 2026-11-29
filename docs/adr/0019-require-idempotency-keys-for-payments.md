# 19. Require idempotency keys for payments

Date: 2026-11-29

## Status

Accepted

## Context

`POST /payments` creates a new payment on every call. If a client retries
after a lost response, `payment-service` cannot tell a retry from a new
payment, and the customer may be charged twice.

The reservation ID cannot identify a payment: after a declined card, the
customer may legitimately try again with another card for the same
reservation.

The `Idempotency-Key` HTTP header, widely used by payment APIs and being
standardized by the IETF, lets the client identify a single logical
operation across retries.

## Decision

- `POST /payments` requires an `Idempotency-Key` header. Requests without it
  are rejected with **400**.
- The first request with a key is processed, and its response (status and
  body) is stored together with a fingerprint of the request body.
- A later request with the **same key and the same body** returns the stored
  response, without charging again.
- A request with the **same key and a different body** is rejected with
  **422**, since the key is being misused.
- A request with a key whose original request is **still in progress** is
  rejected with **409**.
- Keys are stored in memory and expire after 24 hours.

## Consequences

- Clients can retry payments safely: a key is charged at most once.
- A new attempt (for example, with another card) needs a new key.
- Concurrent requests with the same key are resolved with an atomic
  operation, the same technique used for seat holds (ADR 13).
- Stored keys are lost on restart, like all in-memory state (ADR 5). A
  persistent store would be needed in production.