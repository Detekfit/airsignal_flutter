/// Production Flutter SDK for the self-hosted Airsignal push platform.
///
/// Thin OneSignal-like Dart facade. Native Android/iOS owns FCM/APNs,
/// Airsignal `/v1` HTTP (camelCase), persistence, sessions, and engagement.
///
/// ```dart
/// await Airsignal.initialize(
///   appId: 'app_...',
///   apiBaseUrl: 'https://airsignal.example.com',
/// );
/// ```
library;

export 'src/airsignal.dart' show Airsignal;
export 'src/debug.dart' show AirsignalDebug, AirsignalLogLevel, airsignalSdkVersion;
export 'src/errors.dart';
export 'src/models/notification_event.dart';
export 'src/models/push_subscription.dart';
export 'src/notifications.dart' show AirsignalNotifications;
export 'src/user.dart' show AirsignalUser;
