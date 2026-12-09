# Five-minute Ruo AI demo script

- **Purpose:** Provide a timed five-person presentation that fits a five-minute slot.
- **Audience:** Demo presenters.
- **Status:** Demo script
- **Last updated:** 2026-12-09
- **Related docs:** [Demo overview](DEMO_OVERVIEW.md), [Demo operations](DEMO_OPERATIONS.md)

## Before the demo

- Start the backend and verify its health using [Demo operations](DEMO_OPERATIONS.md).
- Install the current CI APK on an arm64 Android device and sign in to a consented, allowlisted demo account.
- Prepare a non-sensitive image and a short supported document. Use sample questions and conversations only.
- Confirm camera/microphone permissions and network access. Avoid showing account lists, OTP logs, real messages, or secrets.
- Do not confirm account deletion on an account that must be retained. Use a disposable demo account only if the owner approved its deletion.

## Run of show (5:00 total)

| Time | Member | Demo and suggested narration |
|---|---|---|
| 0:00–0:35 | **Member 1 — Host** | “Ruo AI is an Android study partner for learners who move between English, Filipino, Taglish, and Bisaya-English. We’ll show how chat, study guidance, and everyday media input work together.” Introduce the demo as a development build. |
| 0:35–1:20 | **Member 2 — Onboarding and settings** | Show the centered sign-in flow using the prepared account, then briefly show language and theme settings. “The beta is invite-gated, and the interface can use English or Filipino.” Do not read the OTP aloud or show it on screen. |
| 1:20–2:30 | **Member 3 — Chat and study mode** | Ask a short, prepared learning question. Let the reply stream, then enable Study mode and show a hint or full walkthrough. Briefly show one history action. “The learner stays in control of the prompt and can ask for more help step by step.” |
| 2:30–3:35 | **Member 4 — Attachments and voice** | Attach the prepared image or file, ask a question about it, and show its chat preview. If time permits, open the preview or demonstrate voice transcription and its editable composer draft. “Selected media is processed for the reply; voice transcripts are reviewed before sending.” |
| 3:35–4:30 | **Member 5 — Account and privacy** | Show the attachment in the conversation and the account controls in Settings. Point out the delete-account confirmation without confirming it on a retained account. “Attachments follow the signed-in account; account deletion removes data from the active database. Backup retention is still being finalized.” |
| 4:30–5:00 | **Member 1 — Close** | “That’s Ruo AI: a multilingual study partner with chat, study hints, and multimodal input. This is a demo build, so answers should be checked and connectivity is required.” Invite one brief question if time remains. |

## If something goes wrong

- If the reply does not load, the host can move to a preloaded sample conversation and explain that the demo depends on the backend and network.
- If an attachment is unavailable, skip directly to the prepared chat preview; do not repeatedly retry a large upload.
- If sign-in fails, do not expose the OTP log. Pause and have the maintainer check the backend privately after the presentation.
- Keep each handoff to one sentence and move on at the time boundary to preserve the five-minute slot.
