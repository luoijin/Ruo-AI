![Ruo AI — your AI study partner, in your language](docs/assets/ruo-banner-dark.png)

# Ruo AI

Ruo AI is an Android study partner for students and self-learners. It supports English, Filipino, Taglish, and Bisaya-English conversations in a calm, monochrome interface.

> **Demo build:** Download `app-debug.apk` from the [current main CI run](https://github.com/luoijin/Ruo-AI/actions/runs/48141651945). This is an arm64 debug APK, not a Play release. See the [demo overview](docs/DEMO_OVERVIEW.md) for its source commit, download command, and limitations.

## What the demo includes

- Streaming AI chat, searchable conversation history, rename/delete, and edit or regenerate actions.
- Study mode with step-by-step hints and a full walkthrough.
- Camera, photo, and file attachments, with image/PDF previews and text/PDF export.
- Voice transcription that places a draft in the composer for review before sending.
- English/Filipino app settings, theme choices, legal information, and account deletion.
- Account-backed attachment retention across sign-out and sign-in.

## Run locally

The backend runs with Docker Compose and requires a private `infra/.env` file. Never commit or print it.

```powershell
if (-not (Test-Path .\infra\.env)) {
    Copy-Item .\infra\.env.example .\infra\.env
}
# Fill the required local values in infra\.env, then:
docker compose -f infra\docker-compose.yml up -d
Invoke-RestMethod http://localhost:8000/health
```

For restart, health-check, demo account, and OTP instructions, see [Backend and demo account operations](docs/DEMO_OPERATIONS.md). The Android app requires a reachable backend and an invited/allowlisted account.

## Architecture

- **Android:** Kotlin, Jetpack Compose, and a headless Rust core through UniFFI.
- **Backend:** Python FastAPI and PostgreSQL with pgvector.
- **AI:** Gemini behind a backend-only provider interface.

See [Architecture](docs/ARCHITECTURE.md) and [Product](docs/PRODUCT.md) for system boundaries and the full v1 scope.

## Project guides

| Guide | What it covers |
|---|---|
| [Demo overview](docs/DEMO_OVERVIEW.md) | Product context, shipped demo features, current APK, and limitations |
| [Backend operations](docs/DEMO_OPERATIONS.md) | Start/restart, health checks, invite/OTP, account listing, and deletion checks |
| [Five-minute demo script](docs/DEMO_SCRIPT.md) | Timed presentation for five members |
| [Development setup](docs/DEVELOPMENT_SETUP.md) | Local development environment |
| [Security and privacy](docs/SECURITY_PRIVACY.md) | Data handling and release considerations |
| [Agent entry point](AGENTS.md) | Repository rules and validation commands |

## Repository

| Directory | Purpose |
|---|---|
| `android/` | Android app and Rust bridge |
| `core-rust/` | Headless Rust client core |
| `ai-service/` | FastAPI service |
| `infra/` | Docker Compose configuration |
| `docs/` | Product, architecture, phase, and operations documentation |

Ruo AI is under active development. Demo/legal notices are drafts, AI answers can be wrong, and this debug APK is not approved for public release.
