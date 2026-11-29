# 17. Simulate the payment gateway with WireMock

Date: 2026-11-29

## Status

Accepted

## Context

`payment-service` charges customers through a payment gateway, an external
system the project does not own. The demo needs a gateway that behaves like
a real external dependency: reachable over the network, with variable
latency, declined cards and outages.

The options considered were:

- A simulated gateway inside `payment-service`, behind an interface.
- **A separate mock server running WireMock**, reached over HTTP.

The in-process option is simpler, but it hides the network hop, so gateway
latency and failures would have to be faked in code.

## Decision

The gateway is a WireMock container in the local stack, configured with stub
mappings stored in the repository. `payment-service` talks to it over HTTP,
like it would talk to a real provider.

The gateway exposes two operations:

- `POST /v1/charges` charges a card and returns approved or declined.
- `POST /v1/charges/{id}/refunds` refunds a charge.

Cards are represented by test tokens (such as `tok_approved` and
`tok_declined`), so nothing resembling real card data exists in the project.

## Consequences

- Calls to the gateway go through a real HTTP client, so latency and errors
  are measured by the automatic HTTP client metrics, with no custom timer.
- WireMock's admin API can change the gateway's behavior at runtime (slow
  responses, errors, dropped connections), which enables chaos scenarios
  without restarting anything.
- The stack gains one more container.
- The stubs are stateless: refunds always succeed and charges are not
  remembered. Behavior that depends on gateway state is out of scope.
- Tests for the gateway client follow ADR 16 and use a lightweight HTTP
  server; WireMock is used for the running stack.