# Resume — Ruo AI Phase 1 (deadline mode)

**Main at last verification:** `71720ab` (PR **#32** Day 2 NLP/Study Mode/UTC timestamps merged). **Day 3 branch (`feat/day3-history-actions-privacy-offline`):** conversation rename & delete (drawer + History), assistant regenerate & user edit/resend (`parent_message_id`), persistent offline banner, one-time Gemini free-tier privacy notice sheet, and Settings Privacy & About screens (English + Filipino). **No secrets in this file.**

## Composer attachments & voice status (2026-12-08)
- **Android (`feat/composer-attachments-mic`):** `ChatTopBar` upper-right `+` removed; `FloatingComposer` two-row layout with `+` menu (`Camera`, `Photos`, `Files`) on left and `Mic` + `Send`/`Stop` inline on far right; `MediaApiClient` + `RuoSessionCoordinator` chunked upload + `/v1/audio/transcribe` (review-before-send); `MediaApiClientTest` + English/Filipino strings.

## Day 3 status (2026-12-08)
- **Android (`android/`):** `HistoryScreen`/`HistoryViewModel` & `ChatScreen`/`ChatViewModel` (rename, delete, regenerate, edit & resend, offline banner, one-time privacy notice sheet), `RuoSessionCoordinator.isOffline`, `SessionPreferences.privacyNoticeAccepted`, `SettingsScreen` (`PrivacySettingsScreen`, `AboutSettingsScreen`), and English + Filipino `strings.xml`.

## Day 2 status (2026-12-08)
- **Backend (`ai-service/`):** `app/nlp/` (`language.py`, `study.py`, `prompts.py`), `0003_lang_locked` (`conversations.language_locked`), `GET`/`PATCH /v1/me` (`ui_lang`, `preferred_ai_lang`), `tests/test_nlp_and_study.py`, and `evals/` (`prompts.json` + `test_evals.py`).
- **Android (`android/`):** `LanguageOptions`, `SessionPreferences` (`uiLang`, `studyModeDefault`), `AuthApiClient` + `RuoSessionCoordinator` `/v1/me` sync, `MainActivity` `en`/`fil` locale context, `ChatScreen`/`ChatViewModel` (Study pill, `Hint X of 3` badge, `Show full solution`), and `SettingsScreen` (`Study mode default`, `App language`), plus English + Filipino strings and `LanguageOptionsTest`.

## Day 1 status (2026-12-07)
- **Merged PR #29 (`b07615f`) + PR #30 (`6bab322`, CI `47844137366` 4/4 green):** `GEMINI_CHAT_MODEL=gemini-3.5-flash-lite` + `GEMINI_FALLBACK_MODEL=gemini-3.5-flash` (`MINIMAL` thinking) + SSE `status` keep-alive (`SSE_KEEPALIVE_INTERVAL_SECONDS=15`). Local `ruo-backend` running on `:8000` with `MODEL_PROVIDER=gemini`; live SSE smoke test passed (`first_delta=0.95s`, `total=1.16s`). Backend `ruff` clean, `pytest -q` **32 passed** (`ruo_test`).
- **Day 1 Android (`feat/day1-ui-auth-chat`):**
  - `:core:ui`: `RuoTheme` (light/dark tokens, Plus Jakarta Sans explicit weights, shapes/spacing/motion), §10 components (`RuoRoundIconButton`, `RuoPrimaryButton`, `RuoSecondaryButton`, `RuoCard`, `RuoSectionHeader`, `RuoChip`, `RuoGroupedList`, `RuoListRow`, `RuoCheckRow`, `RuoToggle`, `RuoSearchField`, `RuoTextField`, `RuoBottomSheet`, `RuoConfirmDialog`, `RuoSnackbar`, `RuoEmptyState`, `RuoTypingDots`), pure-Compose `RuoMarkdownText`, 20 additional Solar outline drawables, and `ic_ruo_mark.xml` / adaptive launcher icon from owner's `r.` logo.
  - `:app`: `SessionPreferences` (Keystore AES-GCM wrapped tokens), `AuthApiClient` (HTTPS enforced in release, debug loopback allowed), `RuoSessionCoordinator` (lazy `RuoClient.open` on `Dispatchers.IO`, `UNAUTHENTICATED` refresh+retry, `signOutAndWipeLocalData`), `SignInScreen`/`VerifyCodeScreen`, `ChatScreen` (drawer, pinned top bar, empty greeting, 40ms batched streaming, waiting dots, Stop via `cancelStream`, copy, scroll-to-bottom), `HistoryScreen`, `SettingsScreen` + `ThemeSettingsScreen` (Automatic/Light/Dark, no-flash startup, destructive sign-out), English + Filipino `strings.xml`.
  - **Verification:** `:core:ui:testDebugUnitTest :core:ui:lintDebug :core:rustbridge:testDebugUnitTest :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest --no-daemon` (`BUILD SUCCESSFUL`). Installed `app-debug.apk` on physical `RKY-LX2` (API 34) with `adb reverse tcp:8000 tcp:8000`; `SignInScreen` rendered cleanly (`day1_signin` verified).
  - **Device instrumented test note:** `:app:connectedDebugAndroidTest` on `RKY-LX2` failed on pre-existing `SqlCipherInstrumentedTest` line 90 (`RuoCore.open(db, byteArrayOf())` threw `CoreException.KeyUnavailable` instead of `CoreException.InvalidKey` on an existing DB per Rust PR #13 behavior).

## Day 0 status (2026-12-07)
- **Baseline checks passed locally:** backend `ruff check .`, `ruff format --check .`, Postgres `pytest -q` (**30 passed** on `ruo_test`); Android `:app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest :core:rustbridge:testDebugUnitTest` (`BUILD SUCCESSFUL`). `libruo_core.so` downloaded from CI run `47821879364`. Physical phone (`adb-AYKG9X3106G00703-zswzEU._adb-tls-connect._tcp`) connected; `gh` authenticated (`luoijin`).
- **HTTPS release check verified:** `core-rust/ruo_core/src/lib.rs` (`validate_base_url`) rejects non-HTTPS outside `cfg!(debug_assertions) && allow_cleartext_debug && loopback`, tested in CI by `release_build_rejects_cleartext_even_when_override_is_true`; `android/app/src/main/AndroidManifest.xml` sets `usesCleartextTraffic="false"`.
- **Live Gemini latency probe (`ruo-backend`, `x-goog-api-key`):** `gemini-4-hydrogen` (`503` / `400` on `MINIMAL`), `gemini-3.8-flash` (`503`), `gemini-3.7-flash` (`503`), `gemini-2.5-flash`/`lite` (`404` deprecated). Fastest healthy models: **`gemini-3.5-flash-lite`** (TTFT **0.87–1.20 s**, total **0.96–1.51 s**) and **`gemini-3.5-flash`** with `thinkingLevel=MINIMAL` (TTFT **1.65 s**, total **2.28 s** vs 5.71 s default with 888 thought tokens). Recommended: `GEMINI_CHAT_MODEL=gemini-3.5-flash-lite`, fallback `gemini-3.5-flash` (`MINIMAL`).
- **Day 0 UI PR (`feat/day0-ui-style-and-assets`):** commits `docs/UI_STYLE.md`, `docs/ANDROID_CLIENT.md` link update, `.gitignore` (`design-assets/`), `:core:ui` module with static Plus Jakarta Sans TTFs (`regular`, `medium`, `semibold`, `bold`; SIL OFL 1.1 verified), 10 v1 Solar vector drawables from `design-assets/solar-icons/` (CC BY 4.0 via 480 Design), and `docs/third-party/` notices. ~15 remaining Solar icons from `UI_STYLE.md` §11 were not in `design-assets/solar-icons/` (flagged to owner).
- **Local backend:** `ruo-backend` container running on `:8000` (currently `MODEL_PROVIDER=fake`, `GEMINI_API_KEY` present). Pending Day 0 owner confirmation to switch `infra/.env` to `MODEL_PROVIDER=gemini` + `GEMINI_CHAT_MODEL=gemini-3.5-flash-lite` (and implement `thinkingConfig` + fallback in `GeminiProvider` on Day 1).

## What is on `main`, and where verified
- **Integration order:** PR **#17** UniFFI; **#24** Android `CoreException` + CI test; **#18** input-free validation; **#19** aware-UTC keyset cursors + production fix; **#20** `parent_message_id`; **#21** non-final status; **#22** OTP log guard; **#23** docs-only SSE proposal; **Rust `agent/rust/gate3a-pr4-retry` `STREAM_BUSY`**; **#25** docs. Earlier merged PRs remain. Conflicts: status + CHANGELOG union; Rust `STREAM_BUSY`/`STREAM_IN_PROGRESS`, `repository`, `error`, docs; no code dropped.
- **Contract:** server `STREAM_IN_PROGRESS`, retryable + `retry_after_sec`, same `client_msg_id`; Rust `CoreError::StreamBusy`, `STREAM_BUSY`, bounded retry + `retry_after_sec`, not `CONFLICT`; Android `CoreException.StreamBusy`, `CoreFailureCode.STREAM_BUSY`, retryable; unknown `CoreException`/`Throwable` only -> non-retryable `INTERNAL`; `CONFLICT` reserved. Request-validation 422 = input-free `VALIDATION_ERROR`; invalid/out-of-range/mispaired cursors = 4xx `INVALID_CURSOR`, never 500. PR23 `status` keep-alive proposal not implemented.
- **Fix in integration:** `_naive_utc` catches `OSError` / `OverflowError` / `ValueError`, returns `INVALID_CURSOR`, test `test_out_of_range_aware_cursor_is_invalid_cursor_not_server_error`. Explicit Android `STREAM_BUSY`, test `streamBusyKeepsRetryableStreamBusyMapping`.
- **Verification on Windows host:** backend `ruff check .`, `ruff format --check .`, Postgres `pytest` **30 passed** on `ruo-db` + migrated test DB `ruo_db_round6_test`, `ENVIRONMENT=test`; Rust `cargo fmt --check`, plain-SQLite **35 + 3 passed**, Clippy `-D warnings`; Android Studio JDK 17 + local SDK rustbridge test **passed**; generated `CoreException.StreamBusy`; `git diff --check`. **Integration CI `47813735144`, exact head `b794915...`, 4/4; main CI `47814997533`, 4/4.** Non-blocking `Node.js 20` annotations. Source PR check runs listed in PHASE-1.
- **Physical device:** Gate 3B Android assertion map; run `45832207568`; **RKY-LX2; API 34**; physical arm64. **Not tested:** minSdk 26; low-RAM; release-build cleartext; Gate 4A; release/Play App Signing; other Android versions. Filipino shell strings remain provisional.
- **Gate 4A secrets (names only):** `RUO_DEBUG_KEYSTORE_BASE64`, `RUO_DEBUG_STORE_PASSWORD`, `RUO_DEBUG_KEY_ALIAS`, `RUO_DEBUG_KEY_PASSWORD`; **all four exist**; key already in CI; values not read. `GOOGLE_CLIENT_ID`, `JWT_SECRET_KEY`, `GEMINI_API_KEY`, `MODEL_PROVIDER`, `GEMINI_CHAT_MODEL`, `ENVIRONMENT`, `DATABASE_URL`, `SYNC_DATABASE_URL`, email/provider vars as configured locally; **backend secrets only in backend `infra/.env`, never repo/app**. Four GitHub signing secrets are GitHub Actions secrets, not app secrets.
- **Printed public signing key:** CI run `47093468211`, job `144208170479`, `success`, `apksigner verify --print-certs`, verified vs keystore in CI. **SHA-1 `ac504953ca79d0824cb816985514d090be25ec38`.** Printed SHA-256 `d13db0c3f3f86f26bb0c0a52f6b2ae5e83757713a46ef54d0747aed0a4652bf1`. Register SHA-1 in Google Android OAuth package `io.luoijin.ruo.debug`; matching keystore recovery + registration **unverified**. Google OAuth checklist in PHASE-1.

## Not done
- **Gate 4A NOT approved.** No auth/chat UI added; no live Gemini; no new permissions/services/features; no SQLCipher local Windows build; no physical Gate4A; no minSdk/lowRAM/release-cleartext; no release key registration; no production verification. Owner matching keystore + OAuth + `GOOGLE_CLIENT_ID` + `ENVIRONMENT=production` + device + Filipino + approval required.
- **Production finding:** `ENVIRONMENT` defaults `development`; repo production compose does not explicitly set `production`; production `.env` not inspected. Console OTP runs only in `development`/`test`; real transactional email provider not implemented; production must set `ENVIRONMENT=production`, not rely on default.
- **PR23 open contract proposal:** approve `status` event; `SSE_KEEPALIVE_INTERVAL_SECONDS`, default **15**, `0` disables; confirm proxy buffering/coalescing + best-effort semantics; then contract + implementation + Rust/Android ignore/use. No implementation under current approval.
- **Rust PR4 source branch** `agent/rust/gate3a-pr4-retry` has no separate PR; merged into integration PR #26. Other Rust `gate3a-pr2`, `pr3`, `pr5` are not inferred merged. Stale local work not landed.
- **Untracked not included:** `docs/UI_STYLE.md`, `design-assets/`, other worktree files; no deletions.
- **Known issues:** Gemini first-chunk latency **4 to 29 s**; **a 503 once**; SQLCipher Windows local blocked (no Perl); CI ~12–16 min; Node20 annotations. Full repo test baseline + contract/risk list in `docs/PHASE-1-STATUS.md`.

## Backend commands (PowerShell; repo root unless noted)
```powershell
# Full stack; requires private infra/.env; never print it
docker compose -f infra/docker-compose.yml up -d

# Or database only + local backend
docker compose -f infra/docker-compose.yml up -d db

# In ai-service, for local backend source mode, set only real local values in process env
$env:ENVIRONMENT = 'development'
$env:DATABASE_URL = 'postgresql+asyncpg://<user>:<password>@localhost:5432/<db>'
$env:SYNC_DATABASE_URL = 'postgresql://<user>:<password>@localhost:5432/<db>'
$env:JWT_SECRET_KEY = '<local secret at least 32 chars>'
$env:GOOGLE_CLIENT_ID = '<Google web OAuth client id>'
$env:GEMINI_API_KEY = '<backend-only key>'   # omit + MODEL_PROVIDER=fake for no live calls
$env:MODEL_PROVIDER = 'fake'
alembic upgrade head
uvicorn app.main:app --reload --host 0.0.0.0 --port 8000
```
Backend `.env` belongs only in `infra/` (`infra/.env`, copied from `infra/.env.example`, filled locally); compose DB defaults are local scaffolding—set real process values instead of printing any existing file.

### Backend tests + lint (in `ai-service/`)
```powershell
$env:ENVIRONMENT = 'test'
$env:DATABASE_URL = 'postgresql+asyncpg://<user>:<password>@localhost:5432/<test-db>'
$env:SYNC_DATABASE_URL = 'postgresql://<user>:<password>@localhost:5432/<test-db>'
$env:JWT_SECRET_KEY = 'test-secret-key-at-least-32-chars-long-for-tests'
$env:GOOGLE_CLIENT_ID = 'test-google-client-id-for-testing'
alembic upgrade head
pytest -q

ruff check .
if ($?) { ruff format --check . }
```
Tests need **PostgreSQL + pgvector**, migrated **test** DB; do not run against production data. `docker compose ... up -d db` supplies local Postgres only if configured. No live Gemini.

## Rust tests (in `core-rust/`; Windows local = plain SQLite debug only)
```powershell
cargo fmt --check
cargo test --all --no-default-features --features plain-sqlite-tests
cargo clippy --all-targets --no-default-features --features plain-sqlite-tests -- -D warnings
```
**SQLCipher tests + release transport + Android SQLCipher builds run in CI**, not local Windows here (no Perl); CI `cargo test --all --no-default-features --features sqlcipher`, `cargo test --release ... release_build_rejects_cleartext_even_when_override_is_true`, Clippy `sqlcipher`. No Android/release plain-SQLite.

## Android build (repo root; physical arm64; no emulator; no Gate4A approval implied)
```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'  # Android Studio JDK 17; adjust install path
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME

# Fetch CI arm64 libruo_core.so; gh auth login; do not print secrets
.\scripts\download-gate2-so.ps1 -Branch main

# If generated UniFFI Kotlin is not already present, in core-rust/:
#   cargo run --locked --no-default-features --features bindgen-cli,sqlcipher --bin uniffi-bindgen -- generate `
#     ../android/core/rustbridge/src/main/jniLibs/arm64-v8a/libruo_core.so --language kotlin --no-format `
#     --out-dir ../android/core/rustbridge/build/generated/uniffi

.\android\gradlew.bat -p android `
    :app:assembleDebug `
    :app:testDebugUnitTest `
    :app:lintDebug `
    :app:assembleDebugAndroidTest `
    :core:rustbridge:testDebugUnitTest `
    --no-daemon

# Physical device
adb devices
adb reverse tcp:8000 tcp:8000       # debug local backend http://localhost:8000; release is TLS-only
```
App `setSession`, when called by next agent, uses `http://localhost:8000` + `allowCleartextDebug=true` only for local **debug** after `adb reverse`. No app session wiring added in Gate4A. Build outputs stay ignored; generated UniFFI + `.so` not committed. `gradle` on PATH is insufficient; use committed wrapper + Android Studio JDK.

## CI
```powershell
gh auth login
gh pr checks <PR-number>
gh run watch <run-id>
gh run view <run-id> --log-failed
```
CI `.github/workflows/ci.yml`; `pull_request` + `push` main; no path filters; full **4 jobs**, ~12–16 min. `scripts/download-gate2-so.ps1` requires `gh`. GitHub Actions secrets (names only) shown above; no values. `GOOGLE_CLIENT_ID` etc are backend env, not printed. Commits: owner identity only; no Co-authored-by / Generated by.

## Stale branches + worktrees (listed only; nothing deleted)
**Current worktree:** `C:\Github\ruo-ai-wt\dev` `agent/dev/docs-resume`. **Do not work in `C:\Github\ruo-ai`.** Other worktrees: `lead` `agent/lead/round4-merge-queue`, `backend` `agent/backend/sse-keepalive-proposal`, `rust` `agent/rust/gate3a-pr4-retry`, `android` `agent/android/coreerror-forward-compat`, `review` `agent/review/base`, plus `C:\Github\ruo-ai` `main`. `C:\Github\ruo-ai-wt\lead` has separate Round5 PR25 checkout; not main.

**Integrated but not necessarily deleted local/remote branches:** `agent/rust/gate3a-pr1-ids-keys-session`, `agent/rust/gate3a-pr2-errors-streams`, `agent/rust/gate3a-pr3-sync`, `agent/rust/gate3a-pr4-retry`, `agent/rust/gate3a-pr5-android-docs`, `agent/rust/gate3a-pr6-uniffi-defaults`, `agent/backend/error-hygiene`, `agent/backend/sync-cursor-tests`, `agent/backend/parent-message-tests`, `agent/backend/non-final-status-tests`, `agent/backend/otp-log-guard`, `agent/backend/sse-keepalive-proposal`, `agent/android/coreerror-forward-compat`, `agent/lead/round5-6-docs`, `agent/lead/round4-merge-queue`, `agent/lead/round2-docs`, `agent/lead/status-docs`, `agent/backend/gate3-retry-tests`, `agent/backend/gate3-retry-tests-v2`, `agent/backend/phase1-hardening`, `agent/android/gate4-prep`, `agent/android/gradle-wrapper`, `agent/rust/phase1-interface`, `docs/*`, `feat/*`, `mainreview`, `pr13`, `pr16review`, `pr17`, `main`, `agent/dev/base`, `agent/dev/integration`. Full current listing is `git --no-pager branch -a`; worktrees `git worktree list`. No cleanup performed.

## Open decisions
- Owner **Gate 4A** signing keystore + OAuth + `GOOGLE_CLIENT_ID` + printed SHA-1 + matching keystore + physical + Filipino; **not approved**.
- Production `ENVIRONMENT=production`, real transactional email, actual proxy + provider + backend verification, release/Play App Signing.
- **PR23** contract + interval + proxy; no implementation. **Gemini model/free-tier verification**, first-chunk latency + 503 investigation; no live calls. **Rust freeze** not approved. **CI test-step policy** recorded; review ownership remains Lead + Reviewer + Lead merge. Reviewer verdicts invalid/missing are advisory; this integration relies on recorded **2026-12-07 owner waiver** only for listed PRs + integration/follow-up docs. See `docs/PHASE-1-STATUS.md` verbatim.
