# 18. Retry confirmation, compensate with refunds and reconcile uncertain outcomes

Date: 2026-11-29

## Status

Accepted

## Context

A payment involves two services: the gateway charges the card, then
`booking-service` confirms the reservation. There is no transaction spanning
both, so each step can succeed while the next one fails.

Confirmation can fail in three ways:

- **Business:** the reservation has expired or does not exist. The outcome is
  known, and trying again will not change it.
- **Technical, transient:** `booking-service` is briefly slow or unavailable.
  Trying again may succeed, and it is safe because confirmation is idempotent
  (ADR 14).
- **Technical, uncertain:** every attempt fails, but some of them may have
  reached `booking-service` and confirmed the reservation before the response
  was lost. From the payment side, it is impossible to know whether the
  reservation was confirmed.

Refunding in the uncertain case could give the seat away for free; not
refunding could leave the customer charged without a seat. Neither decision
is safe while the outcome is unknown.

## Decision

**Charging**

- A declined card returns **402**, with no call to `booking-service`. It is an
  expected business outcome, not a failure.
- An unavailable gateway returns **503**, and nothing is charged.

**Confirming**

- After an approved charge, confirmation is retried on technical failures
  only (timeouts, 5xx, refused connections), with a few attempts and
  exponential backoff. Retries belong to the booking client, not to the
  payment logic.
- If the reservation has expired or does not exist, the charge is
  **refunded** (a compensating action), returning **409** or **404**.

**Reconciling**

- If confirmation still fails for technical reasons after the retries, the
  payment does not decide in the dark. It is stored as
  **`CONFIRMATION_PENDING`** and the request returns **202 Accepted**.
- A scheduled reconciliation task periodically retries confirmation of
  pending payments. Because confirmation is idempotent, the answer reveals the
  real state:
  - confirmed (now or earlier, with a lost response) → **completed**
  - expired or unknown → **refunded**
  - still unavailable → stays pending until the next run
- Payments pending for longer than a configured limit move to
  **`MANUAL_REVIEW`**, without a refund, since their outcome is still unknown.
- A refund that fails also moves the payment to **`MANUAL_REVIEW`**.

## Consequences

- No payment is refunded or completed based on a guess: uncertain outcomes
  wait until `booking-service` can answer.
- Customers are never left charged without a seat, and seats are never given
  away for free, as long as `booking-service` recovers within the pending limit.
- Clients must handle **202** and check the payment later, as many real
  payment flows do ("payment processing").
- The system is eventually consistent: for a while, a payment may be pending
  while the reservation is already confirmed.
- Pending payments, refunds and manual reviews become business signals:
  they measure how often the journey is uncertain or broken, and are exposed
  as metrics.
- Payments in `MANUAL_REVIEW` need a human, and should trigger an alert.
- A timeout while **charging** has the same uncertainty, on the gateway side.
  For now it is treated as a failed charge; sending an idempotency key to the
  gateway would allow safe retries and is a possible future improvement.