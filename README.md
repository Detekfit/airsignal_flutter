# airsignal_flutter

![Airsignal Flutter](images/airsignal-flutter.png)

Flutter SDK for **Airsignal** push notifications.

Maintained by [Detekfit](https://github.com/Detekfit).

**Android** is supported. **iOS** is not ready yet — do not rely on push there.

Host apps need **only this package** — Airsignal owns push setup for you.

## Install

```yaml
dependencies:
  airsignal_flutter: ^0.5.0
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

On a bad / unknown app id, `initialize` throws `AirsignalCollectAuthException` (`appNotFound`, `invalidAppId`, or `appDisabled`) — switch on `e.code` / `AirsignalErrorCode`, not the message text.
```dart
await Airsignal.notifications.requestPermission();
await Airsignal.login('user_123');
await Airsignal.user.addTags({'plan': 'pro'});
await Airsignal.optOut();
// Leave account (still subscribed unless you also optOut):
// await Airsignal.logout();
```

### `initialize` options

| Argument | Default | Purpose |
| -------- | ------- | ------- |
| `appId` | required | Public app id from the Airsignal dashboard |
| `showNotificationOnForeground` | `true` | Show a tray banner while the app is open |

Talks only to Airsignal’s hosted API (fixed; not host-configurable). Body-click `https` `launchUrl` values always open in the system browser.

### Foreground tray

| App state | Dart listener | System tray |
| --------- | ------------- | ----------- |
| Background / killed | — | Shown |
| Foreground | `addForegroundWillDisplayListener` | Shown by default (`showNotificationOnForeground: true`) |

Call `event.preventDefault()` **synchronously** in the foreground listener to suppress the tray when it would otherwise show.

## License

Modified MIT — see [LICENSE](LICENSE).

You may use, modify, and contribute to this SDK, but substantial portions may
only be used in connection with **Airsignal** services (Detekfit).
