# airsignal_flutter

Flutter SDK for **Airsignal** push notifications.

Maintained by [Detekfit](https://github.com/Detekfit).

**Android** is supported. **iOS** is not ready yet — do not rely on push there.

Host apps need **only this package** — Airsignal owns push setup for you.

## Install

```yaml
dependencies:
  airsignal_flutter: ^0.4.0
```

## Quickstart

```dart
import 'package:flutter/widgets.dart';
import 'package:airsignal_flutter/airsignal_flutter.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();

  // Register listeners before initialize so cold-start opens are delivered.
  Airsignal.notifications.addClickListener((event) {
    // User opened a notification.
  });

  Airsignal.notifications.addForegroundWillDisplayListener((event) {
    // Push arrived while the app is open.
  });

  await Airsignal.initialize(appId: 'app_...');

  runApp(const MyApp());
}
```

```dart
await Airsignal.notifications.requestPermission();
await Airsignal.user.setExternalId('user_123');
await Airsignal.user.addTags({'plan': 'pro'});
await Airsignal.optOut();
```

### `initialize` options

| Argument | Default | Purpose |
| -------- | ------- | ------- |
| `appId` | required | Public app id from the Airsignal dashboard |
| `showNotificationOnForeground` | `false` | Also show a tray banner while the app is open |
| `openLaunchUrlAutomatically` | `true` | Open https `launchUrl` in the browser after a body click |

API host is always `https://api.airsignal.dev`.

### Foreground tray

| App state | Dart listener | System tray |
| --------- | ------------- | ----------- |
| Background / killed | — | Shown |
| Foreground | `addForegroundWillDisplayListener` | Only if `showNotificationOnForeground: true` |

Call `event.preventDefault()` **synchronously** in the foreground listener to suppress the tray when it would otherwise show.

## Identity

| ID | Visibility | Use |
| -- | ---------- | --- |
| `subscriberId` | Public (`Airsignal.user.subscriberId`) | Send targeting |
| `externalId` | Public (optional) | Your app user id |
| Device UUID | Internal only | Not exposed to host apps |

## Security

- Flutter SDK → Airsignal: public **`appId`** only
- Dashboard / backend send APIs: project REST key `nsk_...` — **never** ship in the app

## License

Modified MIT — see [LICENSE](LICENSE).

You may use, modify, and contribute to this SDK, but substantial portions may
only be used in connection with **Airsignal** services (Detekfit).
