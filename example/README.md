# Airsignal Flutter Example

## Configure `.env`

```bash
cp .env.example .env
```

Edit `example/.env`:

```env
AIRSIGNAL_APP_ID=app_your_id_here
AIRSIGNAL_API_BASE_URL=https://airsignal.example.com
```

- `appId` is a **public** client id from the Airsignal dashboard.
- **Never** put `nsk_...` REST keys in `.env` or the app.
- `.env` is gitignored; commit only `.env.example`.

## Run

```bash
flutter run
```

No `google-services.json` and no `firebase_messaging` — native loads FCM config from Airsignal `GET /v1/config/firebase`.
