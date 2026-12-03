# Rust Status

**Current Gate:** Gate 3A condition remediation (Round 2)

**Owner approvals (dated):** (see PHASE-1-STATUS.md)

**Ponytail shortcuts:** none (no `ponytail:` comments in this work).

**Local verification note:** this machine has no Perl, so the SQLCipher suite cannot build locally; plain-SQLite host tests only (`cargo test --all --no-default-features --features plain-sqlite-tests`). Encryption proof comes from the CI SQLCipher job — run id pasted in the PR description.

## Gate 3A condition audit (2026-11-26)

| # | Condition | File | Test | Status |
|---|---|---|---|---|
| 1 | Idempotent client-generated conversation ids | core-rust/ruo_core/src/lib.rs:232 | repeat_create_with_client_generated_id_is_idempotent; conversation_id_conflict_maps_to_conflict | done |
| 2 | client_msg_id as stream handle (stream_message/cancel_stream/callbacks) | core-rust/ruo_core/src/lib.rs:490,569 | integration_tests | done |
| 3 | Sync scope: paged conversations newest first; bounded recent messages; deletions propagate; keyset pagination (updated_at,id) | core-rust/ruo_core/src/db/repository.rs (purge_conversation_data), lib.rs sync_history | sync_history_walks_keyset_pages_and_purges_tombstoned_conversation_data; history_sync_requests_and_persists_server_tombstones; sync_history_respects_configured_offline_cache_bounds; local_delete_purges_messages_drafts_and_outbox_but_keeps_tombstone; server_tombstone_upsert_purges_conversation_data | done |
| 4 | clear_session + sign-out policy (wipe DB; key loss distinct error; no silent new DB) | core-rust/ruo_core/src/lib.rs:211, db/repository.rs:16 | clear_session_cancels_active_stream_releases_slot_and_keeps_local_data; missing_key_for_existing_database_is_distinct_and_never_recreates_it; missing_key_never_creates_a_new_database_file | done |
| 5 | CoreError.details never contains content/tokens/keys | core-rust/ruo_core/src/error.rs:63, lib.rs:738 | server_error_body_echo_is_never_returned_in_core_error; unauthorized_response_is_unauthenticated_without_server_body; rate_limited_and_internal_error_bodies_never_leak_into_details; sse::ignores_server_error_message_and_parses_only_machine_fields | done |
| 6 | Enums for role/status | core-rust/ruo_core/src/models.rs | compile | done |
| 7 | UniFFI defaults for optional fields | core-rust/ruo_core/src/models.rs | compile | partial (not in Round 2 scope per owner's ordered list) |
| 8 | non-https base_url rejected in release (cleartext debug only) | core-rust/ruo_core/src/lib.rs:1074 | set_session_rejects_non_https_except_explicit_debug_loopback; release_build_rejects_cleartext_even_when_override_is_true (CI release profile step) | done |
| 9 | One active stream per conversation returns Conflict | core-rust/ruo_core/src/lib.rs:490 | stream_conflict_is_scoped_per_conversation_and_released_after_done; stream_cancel_notifies_listener_and_releases_conversation_slot | done |
| 10 | Mid-stream retry: one user msg, replayed reply replaces partial | core-rust/ruo_core/src/lib.rs (run_stream), error.rs (STREAM_IN_PROGRESS -> STREAM_BUSY) | mid_stream_drop_retries_with_same_id_and_keeps_one_message_pair; stream_in_progress_waits_retry_after_then_completes_with_one_message_pair; stream_in_progress_retries_are_bounded_and_surface_rate_limited; stream_in_progress_maps_to_retryable_stream_busy_with_retry_after; test_sse_mock_stream_and_cancel_mid_flight (cancel returns true, CANCELLED) | done |

**Open PRs:** PR1 #13 (conditions 1 and 4) awaiting Reviewer verdict; PR2 (conditions 5, 8, 9), PR3 (condition 3), PR4 (condition 10 + STREAM_BUSY) and PR5 (Android docs) prepared locally, each opens after the previous merges
**Blockers:** None
**Requests to others:** REQUEST to Android B (STREAM_BUSY, below) — must land for PR4's android CI job to compile; Reviewer: PR13 verdict on head 1814360; Backend: no STREAM_IN_PROGRESS REQUEST exists yet in docs/status/backend.md — Rust used docs/API_CONTRACT.md (mid-stream retry paragraph) and ai-service/app/conversations/service.py (retryable=true, retry_after_sec=1) as the server contract; confirm the server code stays `STREAM_IN_PROGRESS` with `retryable=true` and `retry_after_sec` (Rust maps it to client code `STREAM_BUSY`, not `RATE_LIMITED`); Android (integration notes)

## REQUEST to Android B (filed 2026-12-03, Rust Round 4): STREAM_BUSY in RuoClient

Rust adds `CoreError::StreamBusy { details, retry_after_sec }` (server `STREAM_IN_PROGRESS` maps here; retryable). The generated `sealed class CoreException` gains a variant, so `RuoClient.toSafeError`'s exhaustive `when` stops compiling until Android updates `android/core/rustbridge/src/main/kotlin/io/luoijin/ruo/core/rustbridge/RuoClient.kt`:

1. Add `STREAM_BUSY` to `enum class CoreFailureCode`.
2. Add the branch (field name as generated; verify against the regenerated bindings):

```kotlin
    is CoreException.StreamBusy -> safe(CoreFailureCode.STREAM_BUSY, true, retryAfterSec)
```

Ordering note for the owner: the branch only compiles once bindings contain `CoreException.StreamBusy` (i.e. after the Rust PR merges), while the Rust PR's android CI job fails until a branch for the variant exists. To keep both sides green, Android can first land an interim `else -> safe(CoreFailureCode.INTERNAL, retryable = false)` on current bindings (still compiles today), then after the Rust PR merges replace it with the `StreamBusy` branch. Owner to confirm the order.
