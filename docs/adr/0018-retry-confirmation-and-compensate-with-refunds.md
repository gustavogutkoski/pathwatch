# 18. Retry confirmation and compensate with refunds

Date: 2026-11-29

## Status

Accepted

## Context

A payment involves two services: the gateway charges the card, then
`booking-service` confirms the reservation. There is no transaction spanning
both. If the charge succeeds and the confirmation fails, the customer pays
without getting a seat.

Confirmation can fail for two different reasons:

- **Business:** the reservation has expired or does not exist. Trying again
  will not change the result.
- **Technical:** `booking-service` is unavailable or slow. Trying again may
  succeed, and it is safe because confirmation is idempotent (ADR 14).

## Decision

- A declined card returns **402**, with no call to `booking-service`. It is
  an expected business outcome, not a failure.
- An unavailable gateway returns **503**.
- After an approved charge, the confirmation is **retried on technical
  failures only** (timeouts, 5xx, refused connections), with a small number
  of attempts and exponential backoff. Business failures are never retried.
- If the confirmation does not succeed, the charge is **refunded**
  (a compensating action) and the response reflects the cause: **409** for
  an expired reservation, **404** for an unknown one, **503** when
  `booking-service` is unavailable.
- If the refund itself fails, the payment is marked as requiring manual
  action and the failure is logged as an error.

## Consequences

- Customers are never left charged without a confirmed seat, as long as the
  refund succeeds.
- Retries use the idempotency of confirmation, so a confirmation whose
  response was lost is not applied twice.
- Refunds become a business signal: they measure how often the journey
  almost broke, and are exposed as a metric with the reason as a label.
- A failed refund cannot be compensated automatically and needs a human.
- A timeout while charging leaves the charge outcome unknown. For now it is
  treated as a failed charge; sending an idempotency key to the gateway would
  allow safe retries and is a possible future improvement.