# Rust Status

**Current Gate:** Gate 3A interface audit (baseline)

**Owner approvals (dated):** (see PHASE-1-STATUS.md)

## Gate 3A condition audit (2026-11-26)

| # | Condition | File | Test | Status |
|---|---|---|---|---|
| 1 | Idempotent client-generated conversation ids | core-rust/ruo_core/src/lib.rs:231 | integration_tests | partial |
| 2 | client_msg_id as stream handle (stream_message/cancel_stream/callbacks) | core-rust/ruo_core/src/lib.rs:489,568 | integration_tests | done |
| 3 | Sync scope: paged conversations newest first; bounded recent messages; deletions propagate; keyset pagination (updated_at,id) | core-rust/ruo_core/src/lib.rs:360-435 | integration_tests | partial |
| 4 | clear_session + sign-out policy (wipe DB; key loss distinct error; no silent new DB) | core-rust/ruo_core/src/lib.rs:211 | integration_tests | partial |
| 5 | CoreError.details never contains content/tokens/keys | core-rust/ruo_core/src/error.rs | integration_tests | partial |
| 6 | Enums for role/status | core-rust/ruo_core/src/models.rs | compile | done |
| 7 | UniFFI defaults for optional fields | core-rust/ruo_core/src/models.rs | compile | partial |
| 8 | non-https base_url rejected in release (cleartext debug only) | core-rust/ruo_core/src/validate.rs | integration_tests | partial |
| 9 | One active stream per conversation returns Conflict | core-rust/ruo_core/src/lib.rs:489 | integration_tests | partial |
| 10 | Mid-stream retry: one user msg, replayed reply replaces partial | core-rust/ruo_core/src/net/sse.rs | integration_tests | partial |

**Open PRs:** None
**Blockers:** None
**Requests to others:** Backend (sync shape); Android (integration notes)
