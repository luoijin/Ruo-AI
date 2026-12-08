# ADR-0011: Encrypted device attachment cache

- **Purpose:** Define on-device retention for original chat attachments.
- **Audience:** Engineers, agents, owner.
- **Status:** Accepted
- **Last updated:** 2026-12-09
- **Related docs:** [ADR guide](README.md), [DATA_MODEL](../DATA_MODEL.md), [SECURITY_PRIVACY](../SECURITY_PRIVACY.md)

**ADR status:** Accepted 2026-12-09 with owner approval for retention until conversation deletion and a 250 MB (250,000,000-byte) storage cap.

## Context

The chat UI needs the original images and PDFs after upload to render previews and allow downloads. The backend purges raw upload chunks after processing; it does not provide an endpoint to retrieve those original bytes. Keeping originals on the device changes local attachment retention and requires a bounded, encrypted cache.

## Decision

- Retain uploaded originals in an app-private cache under `noBackupFilesDir`. Encrypt each file and its metadata manifest with AES-256-GCM; keep the encryption key in Android Keystore.
- Record each attachment's server ID, conversation ID, client message ID, filename, MIME type, and encrypted byte count in the encrypted manifest.
- Cap the cache at 250 MB (250,000,000 bytes). Check capacity before upload; when full, block new attachment uploads until the user removes attachments by deleting a conversation. Do not silently evict retained files.
- Delete a conversation's cached files when that conversation is deleted. Clear the cache on sign-out.
- Preserve existing server retention: raw uploaded chunks are still purged after processing or within 24 hours. This ADR does not change provider data handling.
- Use Android's Storage Access Framework for user-initiated downloads; do not add broad storage permissions.

## Consequences

- Original attachments remain available for previews and downloads while their conversation remains on the device.
- Cache capacity failures are visible to the user before the upload is sent.
- The attachment manifest is an app-side encrypted data model, separate from the Rust SQLCipher schema.
- Gate 4A remains unapproved; this decision approves only the attachment-retention and cache behavior above.
