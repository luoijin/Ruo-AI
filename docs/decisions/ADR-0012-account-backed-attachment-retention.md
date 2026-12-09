# ADR-0012: Account-backed attachment originals

- **Purpose:** Restore sent attachment previews across sign-out and account reauthentication.
- **Audience:** Engineers, agents, owner.
- **Status:** Accepted
- **Last updated:** 2026-12-09
- **Related docs:** [ADR-0005](ADR-0005-zero-cost-infrastructure.md), [ADR-0011](ADR-0011-encrypted-attachment-cache.md), [DATA_MODEL](../DATA_MODEL.md), [SECURITY_PRIVACY](../SECURITY_PRIVACY.md)

**ADR status:** Accepted with owner approval for account-backed retention and a 250 MB cumulative per-account cap.

## Context

The device-only attachment cache is cleared on sign-out, and the backend previously discarded raw upload chunks after extraction. Chat message rows also did not retain attachment links, so the app could not restore sent-file previews after signing in again.

## Decision

- Retain uploaded original bytes in PostgreSQL `upload_chunks` after successful processing. This changes their role from temporary processing data to account-owned originals; no Redis, S3, or new hosting service is introduced.
- Enforce a cumulative 250,000,000-byte per-account limit, including in-progress uploads, alongside the existing 15 MiB per-file limit. Serialize reservations by locking the user row. The separately documented 5 uploads/day target is not enforced by this change.
- Link each sent attachment to its user message and conversation. Authenticated conversation attachment metadata and original-download endpoints must enforce account ownership.
- Delete the retained original when its conversation is deleted, when its attachment is explicitly deleted, or when the account is deleted. `DELETE /me` removes the account and cascades to attachments, chunks, conversations, messages, and attachment links.
- Keep the existing 250 MB AES-GCM/Keystore device cache as a bounded convenience cache. It remains excluded from backups and is cleared on sign-out; the server copy is used to restore previews after reauthentication.
- Attachments already uploaded before this decision have no server originals or persisted message links and cannot be recovered retroactively.
- The database's backup retention and public-web account deletion path remain release items; the in-app delete flow does not resolve either.

## Consequences

- Sent originals can be viewed/downloaded from any signed-in session while retained on the account.
- Account storage is bounded and upload attempts over the limit fail explicitly.
- Active database deletion cascades to stored originals; backup retention must be finalized before public release.
- The request does not change Gemini data handling or the existing file-processing pipeline.
