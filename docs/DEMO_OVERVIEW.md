# Ruo AI demo overview

- **Purpose:** Give presenters and reviewers a concise description of Ruo AI, the current demo build, and its boundaries.
- **Audience:** Demo participants, reviewers, and maintainers.
- **Status:** Demo reference
- **Last updated:** 2026-12-09
- **Related docs:** [Product](PRODUCT.md), [Architecture](ARCHITECTURE.md), [Demo operations](DEMO_OPERATIONS.md), [Demo script](DEMO_SCRIPT.md)

## Product context

Ruo AI is an Android AI study partner for students and self-learners, especially bilingual users who switch between English, Filipino, Taglish, and Bisaya-English. The app combines a chat interface with study guidance and image, file, and voice input. The design is intentionally monochrome and targets everyday Android phones and imperfect network connections.

The app is a client for a separately running FastAPI service. The service handles accounts, conversation history, attachment processing, and AI requests; PostgreSQL with pgvector stores server-side data. The AI provider is configured on the backend, not in the APK. A demo therefore needs both a compatible backend and an invited account.

## What is in the demo

- **Chat and history:** streamed replies, conversation search, rename/delete, and edit/resend or regenerate actions.
- **Study mode:** a three-step hint flow and a full walkthrough option.
- **Photos and files:** attach photos or supported files, see sent attachments in chat, preview images and PDFs, download originals, copy extracted text, and export text/PDF.
- **Voice:** record for transcription; the transcript is returned to the composer for review and is not sent automatically.
- **Language and appearance:** English/Filipino app language, automatic response-language behavior, and System/Light/Dark theme options.
- **Account and privacy:** invite-gated email/Google sign-in, account-backed attachments across sign-out, and account deletion from Settings.

Attachments are surfaced in their conversations in this demo; there is no separate Library screen. The AI can make mistakes, so verify important information.

## Current demo APK

The current demo APK is the `app-debug.apk` from the successful [main CI run 48141651945](https://github.com/luoijin/Ruo-AI/actions/runs/48141651945), built from merged `main` commit `7a613685947b69c3e34d4465080cf386b92c6d8f`. The `gate3b-instrumentation-apks` artifact contains `debug/app-debug.apk` and a separate Android instrumentation APK.

Download it with GitHub CLI:

```powershell
gh run download 48141651945 --repo luoijin/Ruo-AI `
  --name gate3b-instrumentation-apks `
  --dir .\demo-apks
Get-FileHash .\demo-apks\debug\app-debug.apk -Algorithm SHA256
```

The debug APK uses application ID `io.luoijin.ruo.debug` and targets arm64 devices. It is for demos and testing only, not a Play Store/release build. Use the same CI-signed APK for updates to an installation signed by CI; a locally built APK may have a different debug signing key. APKs are intentionally excluded from Git, so the Actions artifact is the distribution copy.

The CI APK is 27,554,285 bytes; SHA-256: `E2F7D397B5B2D809CEC27AA3EE6B403D009FFB95054CA6798AB3D584F2C67816`.

To rebuild locally, follow [AGENTS.md](../AGENTS.md)'s Android build command. The normal output is `android\app\build\outputs\apk\debug\app-debug.apk`; a local build requires the Rust bridge library and generated UniFFI bindings.

## Demo limitations

- The APK is a debug build; it is not a production/release build and should only be installed on demo/test devices.
- Sign-in is invitation-gated. In the current backend, the console OTP sender is available only in development/test. A production transactional email sender is not implemented here.
- Account deletion removes the account and related records from the active database. Database-backup retention is not finalized; do not describe the action as immediate deletion from every backup.
- Responses and attachment features depend on backend availability, network access, and configured provider behavior. Do not promise latency or answer accuracy.
- The privacy policy and terms are demo drafts and are not legal advice.
