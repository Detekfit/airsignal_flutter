# Airsignal Flutter Example

## Configure

Edit `example/.env.example` (loaded as a Flutter asset):

```env
AIRSIGNAL_APP_ID=app_your_id_here
```

- `appId` is a **public** client id from the Airsignal dashboard.
- The SDK always uses `https://api.airsignal.dev`.
- **Never** put `nsk_...` REST keys in the example app.
- Do not commit a real app id; keep the placeholder in git and set your id locally when testing.

## Run

```bash
flutter run
```

```dart
await Airsignal.initialize(appId: 'app_...'); // uses https://api.airsignal.dev
await Airsignal.user.setExternalId('user_123');
await Airsignal.optOut();
```

> **Note:** Push is implemented on **Android** today. iOS is a stub until APNs lands.
