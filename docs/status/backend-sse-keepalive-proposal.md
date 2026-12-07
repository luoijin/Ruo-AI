# SSE Status / Keep-Alive Proposal

- **Status:** PROPOSAL ONLY. No implementation until the owner approves the contract change.
- **Owner:** Backend
- **Related docs:** [API_CONTRACT](../API_CONTRACT.md), [PHASE-1-STATUS](../PHASE-1-STATUS.md)
- **Last updated:** 2026-12-07

## Problem
`POST /v1/conversations/{id}/messages` streams SSE with no traffic while the provider is thinking
or between slow chunks. Mobile networks and reverse proxies can close an idle response, and some
proxies buffer or coalesce SSE output. The client then sees a stalled stream even though the backend
is still working.

Current response headers already send `Cache-Control: no-cache`, `Connection: keep-alive` and
`X-Accel-Buffering: no`, but those only cover some proxies and do not produce traffic.

## Proposal (additive `/v1` change)
Emit a named keep-alive event while the stream is idle:

```
event: status
data: {"state":"working","assistant_message_id":"...","elapsed_sec":15}
```

- Sent only when no `delta` has been written for the interval, so it never adds noise to a fast stream.
- Not sent after `done`/`error`; the stream ends normally.
- Payload contains no message content, tokens, keys or user identifiers beyond the existing
  `assistant_message_id`.
- Additive event: per the versioning rules, clients already ignore unknown SSE events and fields.
  Rust/Android must ignore `status` until they choose to use it.
- It is not persisted and does not change message rows or sync state.

## Interval
`SSE_KEEPALIVE_INTERVAL_SECONDS`, configurable, default **15**. `0` disables the event.
The interval is a starting point to tune, not a guaranteed proxy timeout.

## Proxy buffering (important limitation)
- An SSE comment (`: keep-alive`) is spec-valid and invisible to clients, but a buffering proxy can
  hold it until the buffer fills or the response ends, so it may provide no keep-alive benefit.
- A named `status` event is observable by the client but has the same buffering problem: a proxy that
  buffers until a size/time threshold can delay or coalesce it.
- `X-Accel-Buffering: no` helps nginx; it does not control arbitrary CDNs, corporate proxies or HTTP/2
  intermediaries. Keep-alives are best-effort only. The client must still keep its own idle timeout
  and reconnect policy; a missing `status` event must not be treated as a completed stream.
- Before relying on this in production, verify it against the actual deployment proxy (buffering,
  compression, idle timeout).

## Rejected / deferred
- Comment-only heartbeat: not observable by the client and equally exposed to buffering; kept as a
  possible companion, not the contract.
- Changing the response to chunked JSON or WebSockets: not additive and out of scope for v1.

## Decision needed from the owner
1. Approve adding the `status` event to `docs/API_CONTRACT.md`.
2. Approve `SSE_KEEPALIVE_INTERVAL_SECONDS` with default 15 (0 disables).
3. Confirm the deployment proxy behavior, or accept that keep-alives are best-effort.

After approval: Lead updates the contract first, then Backend implements and tests the interval and
the no-after-`done` behavior; Rust/Android add the event to their ignore list.
