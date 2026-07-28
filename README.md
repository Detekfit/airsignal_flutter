# airsignal_flutter

Production Flutter SDK for **Airsignal** — a OneSignal-like push platform (FCM-focused).

Maintained by [Detekfit](https://github.com/Detekfit).

## Architecture (OneSignal-style)

| Layer | Responsibility |
|---|---|
| **Dart** | Thin facade + MethodChannel only |
| **Android / iOS native** | FCM/APNs, HTTPS to Airsignal `/v1`, persist `subscriberId` + internal device UUID, sessions, heartbeats, engagement |

Host apps depend on **only this package**. You do **not** add `firebase_messaging`, `firebase_core`, `google-services.json`, or the Google Services Gradle plugin.

## Install

```yaml
dependencies:
  airsignal_flutter: ^0.3.2
  # Do NOT add firebase_messaging / firebase_core for receiving pushes
```

## Quickstart

```dart
import 'package:flutter/widgets.dart';
import 'package:airsignal_flutter/airsignal_flutter.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();

  await Airsignal.initialize(appId: 'app_...'); // → https://api.airsignal.dev

  // Optional custom API host / origin:
  // await Airsignal.initialize(appId: 'app_...', apiDomain: 'api.my-company.com');

  runApp(const MyApp());
}
```

| Argument | Required | Default | Purpose |
|---|---|---|---|
| `appId` | yes | — | Public app id from the Airsignal dashboard |
| `apiDomain` | no | `api.airsignal.dev` | API host or full origin (`https://…`) |

Resolved origin is available as `Airsignal.apiBaseUrl` (e.g. `https://api.airsignal.dev`).

Optional after init:

```dart
await Airsignal.notifications.requestPermission(true);
await Airsignal.user.setExternalId('user_123');
await Airsignal.user.addTags({'plan': 'pro'});
await Airsignal.user.addAliases({'facebookId': '102938'});
await Airsignal.optOut();
```

## IDs

| ID | Visibility | Use |
|---|---|---|
| `subscriberId` | **Public** (`Airsignal.user.subscriberId`) | Send targeting, dashboard |
| Device UUID (`subscriptionId` in JSON) | **SDK-internal only** | Device uniqueness |
| `externalId` | Public (optional) | App user id; many devices → one subscriber |

## Security

| Caller | Credential | Purpose |
|---|---|---|
| Flutter SDK → Airsignal | Public **`appId`** | Collect / engagement |
| Dashboard / your backend | Project REST key `nsk_...` | **Send** only |

**Never** embed `nsk_...` in release apps.

## Public API overview

```dart
Airsignal.initialize(appId:, apiDomain?) // apiDomain optional → api.airsignal.dev
Airsignal.user.setExternalId(id)
Airsignal.user.setEmail / setName / setPhone
Airsignal.user.addTags({'plan': 'pro'}) | addTags(['vip'])
Airsignal.user.addAliases({'facebookId': '102938'})
Airsignal.user.removeTags / removeAlias
Airsignal.notifications.requestPermission
Airsignal.notifications.addClickListener
Airsignal.optIn / Airsignal.optOut
Airsignal.pushSubscription
```

## HTTP contract (native)

Base: `https://{apiDomain}/v1` (default `https://api.airsignal.dev/v1`)  
Auth: `X-Notify-App-Id: {appId}` only — **never** `nsk_...`  
Bodies: camelCase

## Development

```bash
flutter analyze
flutter test
```

## License

MIT — see [LICENSE](LICENSE).
