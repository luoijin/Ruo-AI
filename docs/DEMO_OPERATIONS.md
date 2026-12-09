# Demo backend and account operations

- **Purpose:** Document local/demo backend health checks and invite-only email account operations.
- **Audience:** Authorized Ruo AI demo maintainers.
- **Status:** Demo-only operations guide
- **Last updated:** 2026-12-09
- **Related docs:** [Demo overview](DEMO_OVERVIEW.md), [Development setup](DEVELOPMENT_SETUP.md), [Security and privacy](SECURITY_PRIVACY.md)

> **Local/demo only:** These steps use the repository's Docker Compose stack and development console OTP sender. Do not use them to manage production accounts. Only authorized maintainers should read OTP logs or query account records. Never paste `.env` values, OTPs, tokens, or real account data into public chats, issues, or screenshots.

Run commands from the repository root in Windows PowerShell. A private `infra/.env` is required; do not print or commit it.

## Start, restart, and check the backend

Start the database and backend:

```powershell
docker compose -f .\infra\docker-compose.yml up -d
docker compose -f .\infra\docker-compose.yml ps
```

Restart only the running backend container:

```powershell
docker compose -f .\infra\docker-compose.yml restart backend
```

After restarting, check the API and database:

```powershell
Invoke-RestMethod -Uri 'http://localhost:8000/health'
docker compose -f .\infra\docker-compose.yml exec db pg_isready -U ruo_user -d ruo_db
docker compose -f .\infra\docker-compose.yml ps
```

The API health response should report `"status": "healthy"`, and `docker compose ps` should show the backend healthy and the database running. `/health` confirms that the HTTP app responds; the separate `pg_isready` check confirms the database accepts connections. If either check fails, inspect recent service logs:

```powershell
docker compose -f .\infra\docker-compose.yml logs --tail 100 backend
docker compose -f .\infra\docker-compose.yml logs --tail 50 db
```

To rebuild the backend image after changing backend code, use `docker compose -f .\infra\docker-compose.yml up -d --build backend`; `restart` alone does not rebuild the image. Logs in development may contain OTPs, so do not share raw logs.

## Allowlist a Gmail address and provide its OTP

1. Add an allowlist entry for an email address whose owner has agreed to join the demo. This does not create an account yet; the user must request an OTP and verify it.

   ```powershell
   docker compose -f .\infra\docker-compose.yml exec backend `
     python scripts/manage_invites.py create `
     --email demo.user@gmail.com `
     --days 7
   ```

   The command is under the container's `/app` working directory. Replace the sample address with the intended demo account. The invite's default lifetime is 30 days; this example explicitly uses seven days.

2. Ask the user to enter that same email in the app and request a sign-in code.

3. In development/test only, retrieve the matching code from recent backend logs and give it directly to the user over a private channel:

   ```powershell
   docker compose -f .\infra\docker-compose.yml logs --since 5m --no-color backend |
     Select-String -SimpleMatch '[DEV EMAIL SENDER]' |
     Select-String -SimpleMatch 'demo.user@gmail.com'
   ```

   The console sender logs the OTP and its ten-minute validity period (configured by `EMAIL_OTP_EXPIRE_MINUTES`, default 10). Treat the code like a password: share it only with the intended account owner and never capture it in a public demo recording. The code can be used once; repeated failed attempts are limited.

The current repository does not configure a production email delivery provider. The console sender refuses to run outside `development` and `test`; do not change a public service to development mode to make OTPs visible.

## List registered accounts

Only query accounts in a database you are authorized to administer. This reads account metadata, not conversation contents:

```powershell
docker compose -f .\infra\docker-compose.yml exec db `
  psql -U ruo_user -d ruo_db `
  -c "SELECT id, email, created_at FROM users ORDER BY created_at DESC;"
```

The Compose defaults are `ruo_user` and `ruo_db`. If the private local configuration uses different database names, use those configured values without displaying the environment file.

The invite utility is for managing invites, not user accounts:

```powershell
docker compose -f .\infra\docker-compose.yml exec backend python scripts/manage_invites.py list
```

Its output includes invite codes and account identifiers; keep it private.

## Confirm an account was deleted

Account deletion is requested by the signed-in user from **Settings → Delete account**. The app calls authenticated `DELETE /v1/me`; a successful response is `{"status":"ok"}`. This hard-deletes the user and cascades associated account data from the active database.

After the user completes deletion, an authorized maintainer can verify that the email is absent:

```powershell
docker compose -f .\infra\docker-compose.yml exec db `
  psql -U ruo_user -d ruo_db `
  -c "SELECT id, email FROM users WHERE lower(email) = lower('demo.user@gmail.com');"
```

No returned rows confirms there is no matching user row in the active database. Do not run manual `DELETE` statements to simulate account deletion; use the authenticated app flow. Backup-retention timing is not finalized, so this check does not prove that copies in database backups have expired.
