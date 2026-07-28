/// Notification event models for click / foreground listeners.
library;

/// Payload delivered with a push notification.
class AirsignalNotification {
  /// Creates a notification payload.
  const AirsignalNotification({
    this.notificationId,
    this.title,
    this.body,
    this.launchUrl,
    this.imageUrl,
    this.actionId,
    this.additionalData = const <String, dynamic>{},
    this.rawPayload = const <String, dynamic>{},
  });

  /// Server notification id when present.
  final String? notificationId;

  /// Display title.
  final String? title;

  /// Display body.
  final String? body;

  /// Optional launch / deep link URL from the send API.
  final String? launchUrl;

  /// Optional big-picture image URL.
  final String? imageUrl;

  /// Android action button id when the user tapped an action.
  final String? actionId;

  /// Custom `data` map from the send API.
  final Map<String, dynamic> additionalData;

  /// Full platform payload for advanced handling.
  final Map<String, dynamic> rawPayload;

  /// Parses a MethodChannel map (camelCase preferred).
  factory AirsignalNotification.fromMap(Map<Object?, Object?> map) {
    final data = <String, dynamic>{};
    final rawData = map['data'] ?? map['additionalData'];
    if (rawData is Map) {
      rawData.forEach((key, value) {
        data[key.toString()] = value;
      });
    }

    String? fromData(String key) {
      final v = data[key] ?? map[key];
      return v?.toString();
    }

    return AirsignalNotification(
      notificationId: fromData('notifyNotificationId') ??
          map['notifyNotificationId']?.toString() ??
          map['notificationId']?.toString() ??
          map['google.message_id']?.toString(),
      title: map['title']?.toString() ?? map['heading']?.toString(),
      body: map['body']?.toString() ?? map['content']?.toString(),
      launchUrl: fromData('launchUrl'),
      imageUrl: fromData('imageUrl'),
      actionId: fromData('actionId') ?? fromData('notifyActionId'),
      additionalData: data,
      rawPayload: map.map((key, value) => MapEntry(key.toString(), value)),
    );
  }
}

/// Click / open event.
class AirsignalClickEvent {
  /// Creates a click event.
  const AirsignalClickEvent({required this.notification});

  /// Notification that was opened.
  final AirsignalNotification notification;
}

/// Foreground display decision event (OneSignal-like).
class AirsignalForegroundWillDisplayEvent {
  /// Creates a foreground will-display event.
  AirsignalForegroundWillDisplayEvent({required this.notification})
      : _preventDefault = false;

  /// Notification about to display.
  final AirsignalNotification notification;

  bool _preventDefault;

  /// Whether [preventDefault] was called.
  bool get isPreventDefault => _preventDefault;

  /// Prevents the default system tray display (when supported).
  void preventDefault() {
    _preventDefault = true;
  }
}

/// Listener signatures.
typedef AirsignalClickListener = void Function(AirsignalClickEvent event);

/// Foreground will-display listener.
typedef AirsignalForegroundWillDisplayListener = void Function(
  AirsignalForegroundWillDisplayEvent event,
);
