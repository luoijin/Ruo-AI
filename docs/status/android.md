# Android Status

**Current Gate:** Gate 4A (app shell/signing setup). Gate 4 screens remain unapproved except for the owner-approved scope of PR #37.

**Owner approvals (dated):**
- ADR-0001 (Android only, minSdk 26) accepted
- ADR-0002 (Kotlin + Compose; headless Rust core) accepted
- Gate 2 SQLCipher/UniFFI Android spike accepted
- Gate 3A interface proposal accepted with 7 must-fix and 4 should-fix conditions
- `android.permission.INTERNET` approved
- One-time uninstall of `io.luoijin.ruo.debug` and its test package allowed on a signature mismatch
- Gate 3B on-device tests passed but the report was lost: recorded as "owner-reported, evidence pending"
- Gradle wrapper first-use download (exact 9.5.0, sha256-verified) + Maven/Google deps approved (Round 6)

**Open PRs:** [PR #39](https://github.com/luoijin/Ruo-AI/pull/39) (`agent/android/chat-media-viewer`); CI and Lead checklist pending. Owner waived the independent-reviewer requirement for PR #39 only.

**Owner approval (2026-12-08):** Owner approved PR #37 only for merge after exact-head review and CI pass. This is not Gate 4A approval.

**Owner approval (2026-12-09):** Owner approved retaining encrypted device-local originals until conversation deletion, with a 250 MB cache cap that blocks new uploads until space is freed. Recorded in [ADR-0011](../decisions/ADR-0011-encrypted-attachment-cache.md). This approves the attachment behavior only; Gate 4A remains unapproved.

**Current Android change (2026-12-09, `agent/android/chat-media-viewer`):** Added encrypted attachment caching, inline image previews, full-screen image/PDF viewers, download/copy/export actions, and loading/scroll-to-latest behavior when switching conversations. The local Android build, app unit tests, lint, instrumentation APK assembly, and Rust bridge unit tests passed. On RKY-LX2, the attachment-cache Keystore test passed; the existing SQLCipher instrumentation test failed because it expected `CoreException.InvalidKey` but received `CoreException.KeyUnavailable`. A follow-up device run could not start because ADB reported the phone offline. The debug APK was built, but a post-test app launch/smoke test is unverified. Local backend `/health` returned healthy, and `adb reverse tcp:8000 tcp:8000` was active before the device disconnected.

**Verified for PR #37:** Squash-merged at `c8ca319bba6e0fc97c36c6a19f51ef72a4cad733` from head `395f3d3420a20514caaf9284cfb0f1168b85c137`; CI run `48098347347` passed 4/4. Gradle 9.5.0 Android build, unit tests, lint, instrumentation APK assembly, and rustbridge unit tests passed locally; focused chat-ordering regression test passed (1 test, 0 failures); final debug APK installed and launched on physical RKY-LX2. No visual acceptance walkthrough performed.

**Blockers:** Gate 3B device evidence lost (re-run instrumentation tests from PR #5 artifacts). Gate 4 screens remain blocked until Gate 4A setup is recorded by Lead, except the owner-approved scope of PR #37.

**Requests to others:** Lead: decide CI workflow edit in PR #18 (adds `:core:rustbridge:testDebugUnitTest` step; Lead-owned path).

**Debug APK signing cert (public; from CI run 47093468211, main 09adcf8, success):**
- SHA-1: `ac504953ca79d0824cb816985514d090be25ec38`
- SHA-256: `d13db0c3f3f86f26bb0c0a52f6b2ae5e83757713a46ef54d0747aed0a4652bf1`
- Source: `apksigner verify --print-certs` output in GitHub Actions CI run https://github.com/luoijin/Ruo-AI/actions/runs/47093468211 (job "Android Rust, UniFFI, and APK Build")
