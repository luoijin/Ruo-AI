# Starting the local backend (no more "Connection lost")

- **Purpose:** Start the backend correctly and connect a physical phone so the debug app can reach it.
- **Audience:** Owner and agents running the demo locally.
- **Status:** Working notes (verified against `infra/docker-compose.yml`, 2026-12-09)
- **Related docs:** [Demo operations](DEMO_OPERATIONS.md), [Development setup](DEVELOPMENT_SETUP.md)

> If the app shows **"Connection lost. Check your network and try again."** the phone cannot reach `http://localhost:8000`. In 9 out of 10 cases the backend is running but `adb reverse` is missing, or the app is a release build. Work through the steps below in order.

## 1. Prerequisites (once)

- Docker Desktop running.
- Physical phone with USB debugging on; `adb devices` lists it.
- A private `infra\.env` file (never commit or print it):

```powershell
if (-not (Test-Path .\infra\.env)) { Copy-Item .\infra\.env.example .\infra\.env }
```

Fill these values in `infra\.env`:

| Variable | Local dev value |
|---|---|
| `ENVIRONMENT` | `development` (empty defaults to development, but set it explicitly so console OTP works) |
| `MODEL_PROVIDER` | `fake` for no AI calls, or `gemini` for real replies |
| `GEMINI_API_KEY` | only if `MODEL_PROVIDER=gemini` (backend-only) |
| `JWT_SECRET_KEY` | any local string, at least 32 chars |

The compose file already wires `DATABASE_URL` / `SYNC_DATABASE_URL` to the `db` service, so you do not need to set them for the Docker path.

## 2. Start the stack

From the repo root:

```powershell
docker compose -f .\infra\docker-compose.yml up -d
docker compose -f .\infra\docker-compose.yml ps
```

Wait until `ruo-backend` shows `(healthy)`. The backend container runs `alembic upgrade head` on start, so the schema is created automatically on first run.

## 3. Verify the API from the laptop

```powershell
Invoke-RestMethod http://localhost:8000/health
```

Expected: `status = healthy`. If this fails, the problem is the backend, not the phone:

```powershell
docker compose -f .\infra\docker-compose.yml logs --tail 100 backend
```

## 4. Connect the phone (the step that fixes "Connection lost")

The debug app's base URL is `http://localhost:8000` (`SessionPreferences.DEFAULT_DEBUG_BASE_URL`). On a phone, `localhost` is the phone itself, so you must forward the port over USB:

```powershell
adb devices
adb reverse tcp:8000 tcp:8000
adb reverse --list
```

`adb reverse --list` should show `tcp:8000 tcp:8000`. Re-run it after every phone reconnect or reboot. Then launch the **debug** build of the app.

> Release builds ignore this: they use `https://api.ruo.ai` and refuse cleartext. Local testing must use the debug APK.

## 5. Sign in (invite-only)

The backend only lets allowlisted emails request a code.

```powershell
# allowlist an email (does not create the account yet)
docker compose -f .\infra\docker-compose.yml exec backend `
  python scripts/manage_invites.py create --email you@gmail.com --days 7
```

Enter that email in the app, tap to request the code, then read the code from the backend logs (development/test only):

```powershell
docker compose -f .\infra\docker-compose.yml logs --since 5m --no-color backend |
  Select-String -SimpleMatch '[DEV EMAIL SENDER]' | Select-String -SimpleMatch 'you@gmail.com'
```

The code is valid for 10 minutes and can be used once. Treat it like a password.

## 6. Restart / rebuild when things change

| Change | Command |
|---|---|
| Restart backend only | `docker compose -f .\infra\docker-compose.yml restart backend` |
| Backend code changed | `docker compose -f .\infra\docker-compose.yml up -d --build backend` |
| `infra\.env` changed | `docker compose -f .\infra\docker-compose.yml up -d` (recreates with new env) |
| Phone reconnected | `adb reverse tcp:8000 tcp:8000` |

`restart` does **not** rebuild the image.

## 7. Stop

```powershell
docker compose -f .\infra\docker-compose.yml down          # stop, keep data
docker compose -f .\infra\docker-compose.yml down -v       # stop and wipe the DB volume
```

## Troubleshooting "Connection lost"

| Check | Fix |
|---|---|
| `Invoke-RestMethod http://localhost:8000/health` fails on laptop | Start/rebuild the stack; check `logs backend` |
| `adb reverse --list` empty | Run `adb reverse tcp:8000 tcp:8000` again |
| App is a release build | Install the debug APK (`:app:assembleDebug`), it allows localhost cleartext |
| Phone on a different network is not the issue | Do **not** use the phone's Wi-Fi + laptop IP; the app hardcodes `localhost`, so USB `adb reverse` is required |
| Still offline after a restart | `adb reverse tcp:8000 tcp:8000` is cleared on reconnect/reboot; re-run it |
