# Contributing to airsignal_flutter

Thanks for helping improve the Flutter SDK for Airsignal.

## Principles

1. **Host DX** — apps depend only on `airsignal_flutter`.
2. **Thin Dart** — Dart is facade + MethodChannel only. Register / sessions / heartbeat / engagement / push bootstrap / HTTP live in **native**.
3. **Dart pubspec** — only `flutter` (no `http`, prefs, device_info, etc.).
4. **Fixed API host** — `initialize` requires `appId` only; the SDK always uses `https://api.airsignal.dev`.
5. **camelCase only** — JSON bodies use camelCase (`externalId`, `pushEnabled`, `airsignalNotificationId`, …).
6. **No REST keys in clients** — never ship `nsk_...`.
7. **Soft unsubscribe only** — no hard-delete APIs; prefer `?pushOnly=true` for push opt-out.
8. **Hide subscription UUIDs** — persist push `subscriptionId` privately; expose only `subscriberId` to host apps.
9. **Stable wire protocol** — coordinate backend before renaming `X-AirSignal-App-Id`, `/v1` paths, or camelCase fields such as `airsignalNotificationId` / `token` / `pushToken`.
10. **Android-first** — ship and test Android thoroughly; iOS is a future milestone (keep the MethodChannel contract stable).
11. **Airsignal branding** — public names and docs say Airsignal/push only; do not document delivery-stack vendors in README or host-facing text (see `AGENTS.md` §9 `T0`).
12. **Service-locked open source** — Modified MIT (see `LICENSE`): public contributions welcome; substantial use only with Airsignal services. See `AGENTS.md`.
13. **Comments** — prefer none in code diffs; only a short one-liner when the reason is high-priority and non-obvious (see `AGENTS.md` §11).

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
| `android/.../AirsignalSdk.kt` | Native coordinator (HTTP, storage, push sync) |
| `android/.../AirsignalApiClient.kt` | Collect + engagement: subscribers, tags, aliases, sessions, heartbeat, events |
| `ios/` | Stub / future iOS push + HTTP |
| `test/` | Dart facade unit tests |
| `example/` | Runnable sample |

## Pull requests

- Keep PRs focused.
- Prefer extending native modules over growing Dart networking.
- Run `flutter analyze` and `flutter test` before opening a PR.
- Update `CHANGELOG.md` when behavior changes.

## Adding iOS

Implement the same MethodChannel contract as Android (`initialize`, `login`, `logout`, `requestPermission`, `getPushSubscription`, `appResumed`, …) and keep JSON camelCase + App-ID auth. Until then, iOS methods should surface clear “not implemented” errors for mutating APIs rather than silent success.

## License

By contributing, you agree that your contributions are licensed under the same
**Modified MIT** terms as this project (see [LICENSE](LICENSE)): free use and
contribution, with the condition that substantial portions may only be used in
connection with Airsignal services (Detekfit).
