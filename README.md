# airsignal_flutter

Production Flutter SDK for **self-hosted Airsignal** — a OneSignal-like push platform (FCM-focused).

Maintained by [Detekfit](https://github.com/Detekfit).

## Architecture (OneSignal-style)

| Layer | Responsibility |
|---|---|
| **Dart** | Thin facade + MethodChannel only (`initialize`, login, tags, aliases, permission, listeners) |
| **Android / iOS native** | FCM/APNs, HTTPS to Airsignal `/v1`, persist `subscriberId` + internal device UUID, sessions, heartbeats, engagement |

Host apps depend on **only this package**. You do **not** add `firebase_messaging`, `firebase_core`, `google-services.json`, or the Google Services Gradle plugin.

Dart dependencies: **`flutter`** only.

## Why `apiBaseUrl` is required

Airsignal is self-hosted. Initialization always needs:

| Argument | Example | Purpose |
|---|---|---|
| `appId` | `app_...` | Public app identity from the Airsignal dashboard |
| `apiBaseUrl` | `https://airsignal.example.com` | Your Airsignal API origin (**no trailing slash**) |

Both are validated in Dart, then passed to **native**, which performs all network I/O.

## Install

```yaml
dependencies:
  airsignal_flutter: ^0.3.0
  # Do NOT add firebase_messaging / firebase_core for receiving pushes
```

```bash
flutter pub get
```

## Quickstart

```dart
import 'package:flutter/widgets.dart';
import 'package:airsignal_flutter/airsignal_flutter.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();

  await Airsignal.initialize(
    appId: 'app_...', // from Airsignal dashboard
    apiBaseUrl: 'https://airsignal.example.com', // self-hosted origin
  );

  runApp(const MyApp());
}
```

Optional after init:

```dart
await Airsignal.notifications.requestPermission(true);
// granted → native registers FCM token with pushEnabled: true
// denied  → soft-unsubscribe push only (?pushOnly=true)

await Airsignal.setExternalId('user_123');
// links externalId to the current subscriberId (identity — not auth)

await Airsignal.user.addTag(key: 'plan', value: 'pro');
await Airsignal.user.addTags({'plan': 'pro', 'cohort': 'beta'});
await Airsignal.user.addTags(['vip', 'beta']);
await Airsignal.user.addAlias(key: 'facebookId', value: '102938');
await Airsignal.user.addAliases({'shopifyId': '55'});

await Airsignal.logout();
// soft-unsubscribe push only — externalId / subscriberId stay
```

## IDs

| ID | Visibility | Use |
|---|---|---|
| `subscriberId` | **Public** (`Airsignal.user.subscriberId` / `Airsignal.pushSubscription`) | Send targeting, dashboard |
| Device UUID (`subscriptionId` in JSON) | **SDK-internal only** | Device uniqueness; never for targeting or host APIs |
| `externalId` | Public (optional) | Login id; many devices → one subscriber |

## Security

| Caller | Credential | Purpose |
|---|---|---|
| Flutter SDK → Airsignal | Public **`appId`** (+ `apiBaseUrl`) | Register, heartbeat, sessions, tags, aliases, soft unsubscribe, engagement |
| Dashboard / your backend | Project REST key `nsk_...` | **Send** notifications only |

**Never** embed `nsk_...` in release apps. Soft unsubscribe only — the SDK does not hard-delete users.

All JSON fields are **camelCase** (`externalId`, `fcmToken`, `pushEnabled`, `notifyNotificationId`, …).

## Android / FCM (OneSignal-style — no host Google Services)

Host apps need **only** `airsignal_flutter`. Do **not** add:

- `firebase_messaging` / `firebase_core` to pubspec
- `google-services.json`
- the Google Services Gradle plugin

On `Airsignal.initialize`, native:

1. `GET /v1/config/firebase` with `X-Notify-App-Id`
2. `FirebaseApp.initializeApp(context, FirebaseOptions…)` programmatically
3. Fetches an FCM token and upserts it on `POST /v1/subscribers`

`minSdk` should be at least **24**.

## iOS (v0.2)

Android-first. The iOS plugin exposes the same MethodChannel methods as a stub so Dart calls are safe; full APNs + collect HTTP is planned. See [CONTRIBUTING.md](CONTRIBUTING.md).

## Public API overview

```dart
Airsignal.initialize(appId:, apiBaseUrl:)
Airsignal.setExternalId(id) / Airsignal.logout
Airsignal.user.subscriberId / externalId
Airsignal.user.setEmail / setName / setPhone
Airsignal.user.addTag(key: 'plan', value: 'pro') | addTags({'a': 'b'}) | addTags(['vip'])
Airsignal.user.removeTags(keys: [...]) | removeTags(values: [...])
Airsignal.user.addAlias(key: 'facebookId', value: '102938') | addAliases({...})
Airsignal.user.removeAlias(key)
Airsignal.notifications.requestPermission
Airsignal.notifications.addClickListener
Airsignal.notifications.addForegroundWillDisplayListener
Airsignal.optIn / Airsignal.optOut
Airsignal.debug.setLogLevel(AirsignalLogLevel.verbose)
Airsignal.pushSubscription  // subscriberId, token, optedIn — no device UUID
```

## Airsignal HTTP contract (native)

Base: `{apiBaseUrl}/v1`  
Auth: `X-Notify-App-Id: {appId}` only — **never** `nsk_...`  
Bodies: camelCase

| Route | Purpose |
|---|---|
| `GET /config/firebase` | Public FCM client config |
| `POST /subscribers` | Upsert (no tags/aliases); `pushEnabled` + internal `subscriptionId` |
| `PUT/DELETE /subscribers/{id}/tags` | Dedicated tags |
| `PUT/DELETE /subscribers/{id}/aliases` | Dedicated aliases |
| `POST /subscribers/{id}/heartbeat` | Last online + stale-push signal |
| `POST /subscribers/{id}/sessions` | `start` / `end` (+ duration) |
| `POST /subscribers/{id}/unsubscribe?pushOnly=true` | Soft push opt-out |
| `POST /notifications/{notifyNotificationId}/events` | `received` / `clicked` / `buttonClicked` |

Engagement events power dashboard Delivered confirmations, clicks, CTR, and performance charts. Every push data payload includes `notifyNotificationId`. `launchUrl` / `androidButtons` are still honored.

## Development

```bash
flutter analyze
flutter test
```

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

MIT — see [LICENSE](LICENSE).
