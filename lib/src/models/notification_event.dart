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

  /// Custom key/values from the Airsignal send API `data` object only.
  ///
  /// Contract with Airsignal send:
  /// - User-provided send `data` → [additionalData]
  /// - If the sender provided no custom data → empty map
  /// - Reserved SDK keys (`airsignalNotificationId`, `launchUrl`, …) are typed fields
  /// - Platform transport keys are never host additionalData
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
    map.forEach((key, value) {
      if (key != null && key != 'data' && key != 'additionalData') {
        data.putIfAbsent(key.toString(), () => value);
      }
    });

    String? pick(String key) {
      final fromMap = map[key]?.toString();
      if (fromMap != null && fromMap.trim().isNotEmpty) {
        return fromMap;
      }
      final fromData = data[key]?.toString();
      if (fromData != null && fromData.trim().isNotEmpty) {
        return fromData;
      }
      return null;
    }

    // Host-facing additionalData: only custom keys from the Airsignal send `data`
    // map. Strip FCM/Google transport keys and SDK reserved fields.
    final additionalData = <String, dynamic>{};
    for (final entry in data.entries) {
      if (!_isPlatformOrReservedDataKey(entry.key)) {
        additionalData[entry.key] = entry.value;
      }
    }

    return AirsignalNotification(
      notificationId:
          pick('airsignalNotificationId') ??
          pick('notifyNotificationId') ??
          pick('notificationId'),
      title: pick('title') ?? pick('heading'),
      body: pick('body') ?? pick('content'),
      launchUrl: pick('launchUrl') ?? pick('url'),
      imageUrl: pick('imageUrl'),
      actionId: pick('actionId') ?? pick('notifyActionId'),
      additionalData: additionalData,
      rawPayload: map.map((key, value) => MapEntry(key.toString(), value)),
    );
  }

  /// Keys that are platform transport noise or Airsignal first-class fields —
  /// not custom send `data` for host apps.
  static bool _isPlatformOrReservedDataKey(String key) {
    final k = key.trim();
    if (k.isEmpty) {
      return true;
    }
    final lower = k.toLowerCase();

    // Platform transport extras (not host additionalData).
    if (lower == 'from' ||
        lower == 'collapse_key' ||
        lower == 'google.message_id' ||
        lower == 'gcm.message_id' ||
        lower.startsWith('google.') ||
        lower.startsWith('gcm.') ||
        lower.startsWith('com.google.')) {
      return true;
    }

    // Airsignal reserved (exposed as typed fields, not additionalData).
    const reserved = <String>{
      'title',
      'body',
      'heading',
      'content',
      'launchUrl',
      'url',
      'imageUrl',
      'actionId',
      'notifyActionId',
      'notificationId',
      'airsignalNotificationId',
      'notifyNotificationId',
      'androidButtons',
    };
    if (reserved.contains(k)) {
      return true;
    }

    // Plugin internal intent markers.
    if (lower.startsWith('airsignal_flutter')) {
      return true;
    }

    return false;
  }
}

/// Click / open event.
class AirsignalClickEvent {
  /// Creates a click event.
  const AirsignalClickEvent({required this.notification});

  /// Notification that was opened.
  final AirsignalNotification notification;
}

/// Foreground will-display event (Android).
///
/// When foreground tray is enabled (default), call [preventDefault] to suppress
/// the system tray for this notification.
class AirsignalForegroundWillDisplayEvent {
  /// Creates a foreground will-display event.
  AirsignalForegroundWillDisplayEvent({required this.notification})
    : _preventDefault = false;

  /// Notification about to display.
  final AirsignalNotification notification;

  bool _preventDefault;

  /// Whether [preventDefault] was called.
  bool get isPreventDefault => _preventDefault;

  /// Suppresses the system tray for this notification (Android, when tray
  /// would otherwise show in the foreground).
  ///
  /// Must be called **synchronously** inside the listener. Async work after an
  /// `await` cannot affect the tray decision.
  void preventDefault() {
    _preventDefault = true;
  }
}

/// Listener signatures.
typedef AirsignalClickListener = void Function(AirsignalClickEvent event);

/// Foreground will-display listener.
typedef AirsignalForegroundWillDisplayListener =
    void Function(AirsignalForegroundWillDisplayEvent event);
