/// Flutter SDK for the Airsignal push platform.
///
/// Thin Dart facade over native Android. iOS is a stub until a future release.
/// Native owns Airsignal `/v1` HTTP (camelCase), persistence, sessions, and engagement.
///
/// ```dart
/// await Airsignal.initialize(appId: 'app_...');
/// ```
library;

export 'src/airsignal.dart'
    show Airsignal, AirsignalNotifications, AirsignalUser;
export 'src/debug.dart' show AirsignalDebug, AirsignalLogLevel;
export 'src/errors.dart';
export 'src/models/notification_event.dart';
export 'src/models/push_subscription.dart';
