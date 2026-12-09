# Changelog

- **Purpose:** Record every notable change. Format: Keep a Changelog; versioning: Semantic Versioning.
- **Audience:** Everyone.
- **Status:** Draft
- **Last updated:** 2026-12-09
- **Related docs:** [CONTRIBUTING.md](CONTRIBUTING.md), [AGENTS.md](AGENTS.md)

Every merged change updates this file under `[Unreleased]`.

## Categories
- **Added**: new features or files
- **Changed**: changes to existing behavior
- **Deprecated**: soon to be removed
- **Removed**: removed features
- **Fixed**: bug fixes
- **Security**: vulnerability fixes or hardening

## [Unreleased]
### Added
- Automation workflow: background attachment-processing worker (ADR-0013). The final chunk now enqueues a Postgres `processing_jobs` row and returns `queued`; an in-process asyncio worker claims jobs with `FOR UPDATE SKIP LOCKED` + leases, runs extraction/Vision OCR/topic classification/chunking/embedding/indexing, retries transient failures with backoff, reclaims stale leases, and sweeps expired uploads. Alembic `0006_processing_job_worker`; Android `MediaApiClient` polls `GET /attachments/{id}` until ready. Toggle with `ATTACHMENT_WORKER_ENABLED`.
- Demo documentation: current APK location and limits, backend health/restart and invite/OTP/account-deletion procedures, a five-person timed demo script, and a refreshed root README with the supplied Ruo AI banner.

### Fixed
- Sign-in and verification content is centered around the form, chat greeting is smaller, and Settings titles and selected theme/language indicators match the requested monochrome UI.
- Chat attachment previews now reload from the signed-in account after sign-out; retained originals are downloadable and are deleted when their conversation or account is deleted.
- Android chat history now keeps each prompt before its reply when both rows share a timestamp; the bottom composer gets a soft canvas fade, and reply actions align more closely with message content.

### Changed
- Android Settings labels are unified; About now uses the requested legal-link names, theme selection says System, and theme/language options no longer show circle indicators or unnecessary mode icons.

### Added
- Account-backed attachment originals in PostgreSQL with a 250 MB per-account quota, message-to-attachment links, authenticated original downloads, and an in-app account deletion flow.
- Android chat attachment previews and full-screen image/PDF viewers, original-file downloads through the Storage Access Framework, text copy/PDF export, and a Keystore-encrypted 250 MB local attachment cache retained until conversation deletion.
- Android About legal pages: Privacy Policy, Terms of Use, and Open Source Licenses; demo notices and scrollable English/Filipino draft documents are loaded from app resources without external links.
- Android composer attachments & voice input (`feat/composer-attachments-mic`): removed the upper-right `+` New Chat button from `ChatTopBar`, redesigned `FloatingComposer` into a two-row monochrome card with `+` on the left (opening a 3-option menu: `Camera`, `Photos`, `Files`) and inline `Mic` + `Send`/`Stop` on the far right, added `MediaApiClient` (<=2048px JPEG resize/EXIF-strip, 2 MB chunked `/v1/attachments/init` + `/v1/attachments/{id}/chunk`, and `/v1/audio/transcribe` placing transcripts into the composer for review-before-send per ADR-0006), and `MediaApiClientTest`.
- Backend AI pipeline (`ai-service/`): `pgvector` 768-dim `document_chunks` + GIN `tsvector` hybrid RAG search (Alembic `0004_rag_ocr_audio`), `GeminiProvider` + `FakeProvider` `embed`/`ocr_image`/`transcribe`/multimodal `images`, PDF/DOCX/TXT/CSV/image extraction with Vision OCR fallback, injection-isolation wrapper, topic classification intro (`Sports`, `Science`, etc.), `.txt`/`.pdf` extracted-text export (`GET /v1/attachments/{id}/export`), `POST /v1/audio/transcribe`, and `attachment_ids` + `citation` SSE events in chat (`tests/test_rag_ocr_audio.py`).
- Day 3 Android Phase 1 polish: conversation rename and delete (drawer & History long-press/menu + destructive delete confirmation), assistant reply regenerate and user message edit & resend (`parent_message_id`), persistent offline banner, one-time Gemini free-tier privacy notice bottom sheet, and Settings Privacy & About screens (English and Filipino).
- Day 2 multilingual NLP, language policy, and 3-step Study Mode backend + evals (`ai-service/app/nlp/`, Alembic `0003_lang_locked`, `GET`/`PATCH /v1/me`, `evals/` 24 multilingual + study non-leakage fixtures, `tests/test_nlp_and_study.py`).
- Day 2 Android Study Mode and App language controls: top-bar Study pill, 3-step `Hint X of 3` badge and `Show full solution` action, and Settings rows for Study mode default and App language (English/Filipino) synced with `/v1/me`.
- Monochrome `:core:ui` `RuoTheme` tokens, explicit Plus Jakarta Sans `FontFamily`, §10 shared Compose components, pure-Compose `RuoMarkdownText` renderer, 20 additional Solar outline drawables, and Ruo AI `r.` brand mark (`ic_ruo_mark.xml`) and adaptive launcher icon.
- Day 1 Android app screens and bridge integration: Keystore-encrypted `SessionPreferences`, `AuthApiClient` (with release HTTPS enforcement), `RuoSessionCoordinator` (lazy `RuoClient` + 401 refresh retry + wipe on sign-out), email-code `SignInScreen`/`VerifyCodeScreen`, `ModalNavigationDrawer` chat shell, `ChatScreen` (40ms batched streaming, waiting dots, Stop, copy, scroll-to-bottom), `HistoryScreen`, `SettingsScreen`/`ThemeSettingsScreen`, and English/Filipino `strings.xml`.
- Backend SSE `status` keep-alive event and `: keep-alive` comment (`SSE_KEEPALIVE_INTERVAL_SECONDS`, default `15`, `0` disables) documented in `docs/API_CONTRACT.md` and `infra/.env.example`.
- Authoritative monochrome UI design system spec (`docs/UI_STYLE.md`), `:core:ui` module skeleton with bundled static Plus Jakarta Sans fonts (`regular`, `medium`, `semibold`, `bold`), initial Solar vector drawables (`ic_*.xml`), and third-party license/attribution notices in `docs/third-party/`.
- **Deadline integration PR #26 + docs PRs #27-#28:** merged PRs #17-#25 + `agent/rust/gate3a-pr4-retry` in required order; conflict/status + CHANGELOG union; explicit Android `STREAM_BUSY`; invalid-cursor fix; contract corrections; `docs/PHASE-1-STATUS.md`, `docs/MULTI_AGENT.md`, `docs/RESUME.md`, `AGENTS.md`, `docs/API_CONTRACT.md` updates; current merge queue + verified sha/CI. No new feature; Gate 4A not approved.
- Add Postgres coverage for `parent_message_id` on fresh sends, replay and regenerate. *(PR #20)*
- Add Postgres coverage that non-final message rows expose `status` for refetch and are excluded from provider history. *(PR #21)*
- Add an SSE status keep-alive proposal (15 s configurable default; 0 disables; `SSE_KEEPALIVE_INTERVAL_SECONDS`; proxy best-effort); no implementation until owner approves contract change. *(PR #23)*
- Docs (Round 4): Lead-merge policy + "Merge queue" table in `docs/PHASE-1-STATUS.md`; corrected record (Gradle wrapper download actually occurred, Rust ran Gradle 9.6 and touched `android/app`, retrospective verdicts reclassified non-gating); ponytail per-user mode note. PR #13 merged after a corrected verdict naming current head `1814360`.
- Docs (Round 2): `docs/PHASE-1-STATUS.md` rebuilt from reality (origin/main sha, merged-PR + REVIEW VERDICT audit, CI run ids, per-gate status, corrected `7d37f43`/`2cdae61`/`ac7a8ad` forensics, verified Gemini `x-goog-api-key` + Gradle 9.5.0 + Target SDK 36 with sources, owner decision sheet); process-break + adopted merge rule + recorded owner decisions 2026-12-03 + CI diagnosis; `docs/MULTI_AGENT.md` "Plugins and tools"; `docs/API_CONTRACT.md` reconciles PR #12's 6 mismatches + `RATE_LIMIT_EXCEEDED`->`RATE_LIMITED` mapping.
- Backend foundation in `ai-service`: FastAPI modular monolith with health check, problem-details error handler, structured logging, and configuration via environment variables.
- Alembic database schema migrations for `users`, `invites`, `email_otps`, `refresh_tokens`, `conversations`, `messages` (unique `client_msg_id`), and `usage_logs`.
- Beta invite gate and CLI management script (`scripts/manage_invites.py`).
- Auth service: Google ID token verification, email one-time code (`EmailSender` abstraction with console/dev sender only), JWT access tokens, and rotating hashed refresh tokens.
- ModelProvider architecture with `FakeProvider` (Taglish sample) and `GeminiProvider` (reading models from configuration, with jittered retry on 429).
- Conversation & Chat SSE streaming with `client_msg_id` idempotency, daily message quotas in Postgres, and calm refusal moderation for self-harm crisis support.
- Headless Rust core `ruo_core`: SSE parser, reconnect backoff and jitter policy, SQLCipher/SQLite store migrations, outbox state types, stream cancellation, and UniFFI interface.
- GitHub Actions CI workflow for Rust and Backend test suites.
- Concurrency test suite on PostgreSQL verifying boundary race conditions and first-request-of-day concurrency.
- Architecture decision record [ADR-0009](docs/decisions/ADR-0009-uniffi-version-and-toolchain.md) establishing UniFFI 0.32.2 as the Android bridge baseline.
- Minimal Android `:app` / `:core:rustbridge` SQLCipher spike, arm64 NDK/UniFFI/APK CI build, and on-device instrumentation checks for encrypted storage and callbacks.
- Accepted [ADR-0010](docs/decisions/ADR-0010-sqlcipher-android-build.md), recording the verified Android SQLCipher/OpenSSL build, artifact size, and third-party notice requirements.
- Froze Phase 1 UniFFI interface v1 and implemented `:core:rustbridge` with Keystore-wrapped SQLCipher keys, Kotlin Flow adapters, and dispatcher hops; no Compose screens were added.
- Added the approved Gate 3 interface conditions: client-generated conversation IDs, keyset sync cursors and tombstones, stream ID semantics, sign-out/key-loss policy, safe errors, and Phase 1 online-only conversation edits.
- Added Postgres coverage that a completed reply replays as exactly `meta` + one full `delta` + `done` without a second user row, and that two concurrent first sends create one message pair and charge quota once.
- Added multi-agent Phase 1 status docs: `docs/PHASE-1-STATUS.md`, per-agent status files under `docs/status/`, and the updated Phase 1 Definition of Done and command cheat sheet in `AGENTS.md`.
- Added the Gate 4A launcher, localized Compose placeholder routes, design-token theme, and Hilt application setup without auth or chat functionality.
- Added stable debug-only signing from local properties or environment; CI confines the key to the Android build step, verifies APK fingerprints, deletes its temporary copy, and skips APK uploads when secrets are unavailable.
- Added Reviewer role (independent code/PR review): roles table row, merge rule, review protocol, worktree list and session-start check in `docs/MULTI_AGENT.md`; new `docs/status/reviewer.md`; no PR merges without an APPROVE verdict for its head commit. Recorded in `docs/PHASE-1-STATUS.md`.
- Rust Core: new `StreamBusy` CoreError variant (stable code `STREAM_BUSY`), retryable, carrying `retry_after_sec`; returned when a conversation's original stream is still in progress and the retry budget is exhausted.

### Changed
- Drawer navigation reworked: removed the "History" row and the "RECENT" label; the conversation list now shows the 9 most recent chats with an inline "See all" row that expands the rest in place (drawer scrolls, header and footer stay pinned), and the drawer search button pushes a dedicated Search screen (back + search field + live conversation results) which replaces the History screen (`SearchRoute`, `ui/search/`).
- Switched default `GEMINI_CHAT_MODEL` to `gemini-3.5-flash-lite` and `GEMINI_FALLBACK_MODEL` to `gemini-3.5-flash` (with `thinkingLevel: MINIMAL` and automatic 429/503 pre-first-chunk fallback in `GeminiProvider`).
- Superseded the earlier teal/amber visual direction in `docs/ANDROID_CLIENT.md` with a link to `docs/UI_STYLE.md`, and ignored local `design-assets/` staging files in `.gitignore`.
- Return input-free problem details for request validation errors instead of FastAPI's default 422 echo. *(PR #18)*
- Accept aware-UTC sync cursors by normalizing them to naive UTC before keyset comparison, with Postgres coverage. *(PR #19)*
- Refuse console OTP code logging outside development and test. *(PR #22)*
- Android bridge maps unknown future `CoreException`/throwable to non-retryable `INTERNAL`; explicit known mappings retained; `STREAM_BUSY` retryable; adds rustbridge test + CI test step. *(PR #24 + integration)*
- Record Round 5-6 findings, `STREAM_BUSY`, Gate 4A checklist, process policy, and merge order. *(PR #25)*
- Request-validation 422s are problem+json `VALIDATION_ERROR`; invalid + out-of-range + mispaired cursors return 4xx `INVALID_CURSOR`, never 500.
- Docs (Round 6): accepted Backend's six-PR batch (#18-#23; no new Backend PR until at least three merged); recorded merge order #18→#23, rebase guidance, #23 contract gate, Reviewer verdict reconciliation, invalid verdict sha findings, Android PR #24 CI test-step policy, PR #17 verdict status, and Gate 4A printed CI SHA-1 `ac504953ca79d0824cb816985514d090be25ec38` + matching keystore/OAuth checks; Gate 4A remains not approved.
- Docs (Round 5): recorded Gate 3B physical-device evidence, process findings, merged-PR verdict audit and Gate 4A owner checklist; clarified `STREAM_IN_PROGRESS` -> `STREAM_BUSY`, not `CONFLICT`, in `docs/API_CONTRACT.md`.
- Removed unverified default model name from `GEMINI_FALLBACK_MODEL` (remains unconfigured until verified).
- Added backend container healthcheck, database connection parameters, and automatic Alembic migration execution to `infra/docker-compose.yml`.
- Corrected the email sender description and tightened UniFFI, rusqlite, and Android toolchain verification notes.
- Recorded Gemini streaming latency trials and verified the documented thinking-level controls.
- Added the AndroidX annotation dependency required by generated UniFFI bindings and renamed exported Rust error payload fields to `details` to avoid Kotlin `Throwable.message` conflicts.
- Verified the Gate 2 SQLCipher/UniFFI build in CI and passed the key, encrypted-header, multilingual round-trip, and Kotlin callback test on a physical API 34 arm64 phone.
- Added an explicit host-debug plain-SQLite logic-test mode, compile guards against Android/release use, a Linux SQLCipher test job, and a `gh`-based latest-library download script.
- Preserved full server timestamp precision in local keyset pagination and added FFI instrumentation coverage for SQLCipher key errors, encrypted storage, callbacks, and stream cancellation.
- Made the local-change callback instrumentation subscribe before the draft write, use unique mock server IDs across streams, and report failures by safe event type.
- Published the two Android instrumentation APKs as a separate CI artifact so device verification can fetch them without downloading the Rust library.
- Added device coverage for concurrent-stream conflicts and assistant persistence after SSE `done`; added a release-mode test that rejects loopback HTTP even when `allow_cleartext_debug` is true.
- Kept the sync-only deleted-conversation flag out of Kotlin's `listConversations` API; the UI listing now returns active conversations only.
- Added the Gate 4 stable CI debug-signing-key plan, including repository-secret names, OAuth SHA-1 registration, and trusted-workflow handling. No signing key or workflow secret is committed.
- Added HTTP 401 error-mapping coverage, listener teardown policy, backup-rule parsing and configured offline-cache boundary tests; tracked UI, compatibility, offline-edit, API 26, and low-RAM acceptance gaps in their phase docs.
- Pinned Compose BOM 2026.06.01 and Navigation Compose 2.9.8 to keep Gate 4A compatible with the installed API 36 SDK.
- Rust Core: `STREAM_IN_PROGRESS` now maps to retryable `STREAM_BUSY` (bounded wait honoring `retry_after_sec`) instead of `CONFLICT`; `CONFLICT` is reserved for `CONFLICT`/`CONVERSATION_ID_CONFLICT`/`IDEMPOTENCY_CONFLICT`. This supersedes Round 2 #14's `STREAM_IN_PROGRESS`->`CONFLICT` mapping; `docs/API_CONTRACT.md` aligned + `CoreException.StreamBusy` + `CoreFailureCode.STREAM_BUSY`.

### Fixed
- Chat UI: pin the composer as a bottom layout sibling with `adjustResize`/IME insets, keep the last reply clear of it, tighten reply actions, align settings titles with back buttons, remove the duplicate Settings drawer row, and remove the redundant Settings privacy row and AI disclaimer.
- Camera and Photos attachments failed with `Unable to open image stream`: `prepareImageBytes` treated the `BitmapFactory.decodeStream` `inJustDecodeBounds` pass (which returns null by design) as a failed open, so every camera/photo upload threw before reaching the network. The bounds pass now opens the stream explicitly and only the decode pass is null-checked.
- Chat document UX: `RuoMarkdownText` strips leaked `<untrusted_document_data>` tags and renders `$`/`$$` math delimiters as plain monospace text; sent user messages now show their uploaded attachment chips with working `Export as text` / `Export as PDF` buttons (download via `GET /v1/attachments/{id}/export` and share through the app `FileProvider`). Media upload and transcription wait for privacy-notice acceptance, and discarded uploads are deleted server-side.
- Reject out-of-range aware sync cursor timestamps with 422 `INVALID_CURSOR` instead of `OverflowError` / 500. *(integration)*
- Fixed the Android CI debug APK signer check to compare against the certificate for the configured key alias instead of the first certificate in the keystore, which could block stable debug APK publication for Gate 4A device validation.
- Fixed quota check-then-act TOCTOU race condition using a single atomic conditional upsert (`ON CONFLICT ... DO UPDATE ... WHERE request_count < limit RETURNING; zero rows = exhausted`) so quota limits are strictly enforced under concurrency without over-counting or over-allowing.

### Security
- Enforced strict startup validation outside `ENVIRONMENT=development` to reject empty or dev placeholder values for `JWT_SECRET_KEY` and `GOOGLE_CLIENT_ID`.
- Rejected `test:` ID-token shortcuts outside `ENVIRONMENT=test`/`development`, so the dev-only auth path cannot be used as an auth bypass in production.
- Sent the Gemini API key in the documented `x-goog-api-key` header instead of the URL, and stopped logging raw provider response bodies and network-error text so keys and prompt content cannot leak into logs.
- Added coverage for SSE error hygiene (no user text/token echo), interrupted-generation discard-and-regenerate, `parent_message_id` persistence, dev OTP visibility, and header-based Gemini auth.

### Removed
- Removed unused, unenforced `HOURLY_RATE_LIMIT` configuration variable.


## [0.0.0] - 2026-11-23
- Repository initialized.
