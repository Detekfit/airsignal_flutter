# Contributing to airsignal_flutter

Thanks for helping improve the Flutter SDK for self-hosted Airsignal.

## Principles

1. **Host DX** — apps depend only on `airsignal_flutter` (no host `firebase_messaging`, no `google-services.json`).
2. **Thin Dart** — Dart is facade + MethodChannel only. Register / sessions / heartbeat / engagement / FCM bootstrap / HTTP live in **native**.
3. **Dart pubspec** — only `flutter` (no `http`, prefs, device_info, etc.).
4. **API host** — `initialize` requires `appId`; optional `apiDomain` defaults to `api.airsignal.dev`.
5. **camelCase only** — JSON bodies use camelCase (`externalId`, `fcmToken`, `pushEnabled`, `notifyNotificationId`, …).
6. **No REST keys in clients** — never ship `nsk_...`.
7. **Soft unsubscribe only** — no hard-delete APIs; prefer `?pushOnly=true` for push opt-out.
8. **Hide device UUID** — persist `subscriptionId` privately; expose only `subscriberId` to host apps.
9. **Stable wire protocol** — do **not** rename `X-Notify-App-Id`, `nsk_...`, `/v1` paths, or camelCase fields such as `notifyNotificationId`.

## Development setup

```bash
flutter pub get
cd example && flutter pub get && cd ..
flutter analyze
flutter test
```

## Project layout

| Path | Role |
|---|---|
| `lib/src/airsignal.dart` | Public facade (thin) |
| `lib/src/platform/` | MethodChannel bridge |
| `android/.../AirsignalSdk.kt` | Native coordinator (HTTP, storage, FCM sync) |
| `android/.../AirsignalApiClient.kt` | Collect + engagement: subscribers, tags, aliases, sessions, heartbeat, events |
| `ios/` | Stub / future APNs + HTTP |
| `test/` | Dart facade unit tests |
| `example/` | Runnable sample |

## Pull requests

- Keep PRs focused.
- Prefer extending native modules over growing Dart networking.
- Run `flutter analyze` and `flutter test` before opening a PR.
- Update `CHANGELOG.md` when behavior changes.

## Adding iOS / APNs

Implement the same MethodChannel contract as Android (`initialize`, `login`, `requestPermission`, `getPushSubscription`, `appResumed`, …) and keep JSON camelCase + App-ID auth.

## License

By contributing, you agree that your contributions will be licensed under the MIT License.
