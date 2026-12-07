# Android Status

**Current Gate:** Gate 4A (app shell/signing setup). Gate 4 screens NOT approved.

**Owner approvals (dated):**
- ADR-0001 (Android only, minSdk 26) accepted
- ADR-0002 (Kotlin + Compose; headless Rust core) accepted
- Gate 2 SQLCipher/UniFFI Android spike accepted
- Gate 3A interface proposal accepted with 7 must-fix and 4 should-fix conditions
- `android.permission.INTERNET` approved
- One-time uninstall of `io.luoijin.ruo.debug` and its test package allowed on a signature mismatch
- Gate 3B on-device tests passed but the report was lost: recorded as "owner-reported, evidence pending"
- Gradle wrapper first-use download (exact 9.5.0, sha256-verified) + Maven/Google deps approved (Round 6)

**Open PRs:** #18 (forward-compat CoreError mapping; opened Round 6) — pending review/CI

**Blockers:** Gate 3B device evidence lost (re-run instrumentation tests from PR #5 artifacts). Gate 4 screens blocked until Gate 4A setup recorded by Lead.

**Requests to others:** Lead: decide CI workflow edit in PR #18 (adds `:core:rustbridge:testDebugUnitTest` step; Lead-owned path).

**Debug APK signing cert (public; from CI run 47093468211, main 09adcf8, success):**
- SHA-1: `ac504953ca79d0824cb816985514d090be25ec38`
- SHA-256: `d13db0c3f3f86f26bb0c0a52f6b2ae5e83757713a46ef54d0747aed0a4652bf1`
- Source: `apksigner verify --print-certs` output in GitHub Actions CI run https://github.com/luoijin/Ruo-AI/actions/runs/47093468211 (job "Android Rust, UniFFI, and APK Build")
