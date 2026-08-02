# Airsignal Flutter Example

## Run

```bash
cd example
flutter pub get
flutter run
```

The example uses a hardcoded public demo `appId` in `lib/main.dart`. Swap it for your own dashboard app id when needed. Never put `nsk_...` REST keys in the app.

```dart
await Airsignal.initialize(appId: 'app_...');
await Airsignal.login('user_123');
await Airsignal.optOut();
```

> **Note:** Push is implemented on **Android** today. iOS is a stub until APNs lands.
