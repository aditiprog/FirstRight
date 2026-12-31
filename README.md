# FirstRight

> Prototype. It does not replace 112, trained dispatchers, doctors or hospital beds.

This folder has **Part 1: Server Core & Security**. The other five parts plug into it.

## Start it (Windows, PowerShell)

You need Docker Desktop and Python 3.12 or newer.

```powershell
cd C:\Aditya\Firstright
docker compose up -d

cd backend
python -m venv .venv
.venv\Scripts\activate
pip install -r requirements.txt
python scripts/make_keys.py --write
alembic upgrade head
python scripts/seed.py
uvicorn app.main:app --reload
```

Open http://127.0.0.1:8000/docs. `seed.py` prints the demo phone numbers and their password.
To try a route that needs login: run `/auth/login`, copy the `access_token`, press **Authorize** and paste it.

- If `activate` is blocked, run `Set-ExecutionPolicy -Scope Process RemoteSigned` first.
- `make_keys.py --write` makes `.env`. Do not share or commit it. If you lose `FIELD_KEY`, saved phones and
  addresses cannot be read again.
- Run only one server process. Login limits and live updates are kept in memory.

## Test it

```powershell
python -m pytest -q
```

The tests use their own database, `firstright_test`. Your data is not touched.
`test_joined.py` is skipped until Part 2 adds `app/incidents.py`.

## Add another part

Put your file in `backend/app/` with the name from the guide, such as `incidents.py`. Give it a `router`.
`main.py` finds it by itself, so do not edit `main.py`.

```python
router = APIRouter()

@router.post("/incidents/{incident_id}/claim")
def claim_incident(
    incident_id: uuid.UUID,
    user: User = Depends(require_role(Role.DISPATCHER)),
    db: Session = Depends(get_db),
) -> IncidentResponse:
    incident = get_incident_for(db, user, incident_id, lock=True)  # lock before a change
    ...
    log_event(db, user, "INCIDENT_CLAIMED", "incident", incident.id, incident.id)
    db.commit()
    notify(db, "INCIDENT_CLAIMED", incident)  # always after commit
    return incident
```

- Settings for every part are in `app/config.py`. Use `settings.ors_api_key`, `settings.offer_timeout_sec` and so on.
- `tests/conftest.py` has `client`, `db`, `auth`, `make_user`, `make_ambulance` and `make_incident` for your tests.
- Never put a name, phone or address in `log_event`. Log rows cannot be deleted.

The guide does not say what these routes answer with. The app expects:

| Function | Answer |
|---|---|
| `claimIncident`, `updateStatus` | `IncidentResponse` |
| `decideItem` | `ChecklistItemResponse` |
| `updateLocation` | `AmbulanceResponse` |
| `sendOffer`, `respondToOffer` | `OfferResponse` |
| `listIncidents`, `findMatches`, `listAmbulances`, `myOffers`, `getAlerts`, `nearbyHospitals`, `getEtaMinutes` | a plain list |

## Android

The four Kotlin files are in `android/`. They compile after Part 4 adds the Android project there. Part 4 needs:

- OkHttp, Kotlin serialization (library and plugin), coroutines and DataStore Preferences.
- `buildConfig` turned on, with `BASE_URL`.
- `android:allowBackup="false"` in the manifest, so sign-in tokens are not copied to a backup.

```kotlin
val sessionStore = SessionStore(context)
val api = ApiService(sessionStore)
val liveSocket = LiveSocket(sessionStore, api)
```

`login` and `signup` save the session by themselves. Colours and components are in "Shared design" in the guide.

## After the hackathon

Delete all test reports (their checklists, offers and alerts go with them):

```powershell
docker compose exec db psql -U firstright -c "DELETE FROM incidents"
```
