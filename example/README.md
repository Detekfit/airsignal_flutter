# Airsignal Flutter Example

## Configure

Edit `example/.env.example`:

```env
AIRSIGNAL_APP_ID=app_your_id_here
# Optional — defaults to api.airsignal.dev
# AIRSIGNAL_API_DOMAIN=api.airsignal.dev
```

- `appId` is a **public** client id from the Airsignal dashboard.
- **Never** put `nsk_...` REST keys in the example app.
- Do **not** list a gitignored `.env` under `flutter: assets:`.

## Run

```bash
flutter run
```

```dart
await Airsignal.initialize(appId: 'app_...'); // uses https://api.airsignal.dev
await Airsignal.user.setExternalId('user_123');
await Airsignal.optOut();
```
