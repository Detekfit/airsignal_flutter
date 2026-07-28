# Airsignal Flutter Example

## Configure env

Edit `example/.env.example` (this file is the Flutter **asset** used by the example):

```env
AIRSIGNAL_APP_ID=app_your_id_here
AIRSIGNAL_API_BASE_URL=https://airsignal.example.com
```

- `appId` is a **public** client id from the Airsignal dashboard.
- **Never** put `nsk_...` REST keys in the example app.
- Do **not** list a gitignored `.env` under `flutter: assets:` — CI fails with `asset_does_not_exist`.

## Run

```bash
flutter run
```

No `google-services.json` and no `firebase_messaging` — native loads FCM config from Airsignal `GET /v1/config/firebase`.

## Identity

```dart
await Airsignal.user.setExternalId('user_123'); // link externalId → current subscriberId
await Airsignal.optOut(); // push soft-unsubscribe only; keeps externalId
```
