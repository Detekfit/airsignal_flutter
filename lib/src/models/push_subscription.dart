/// Push subscription snapshot from native.
library;

/// Snapshot of the local push subscription (owned by native).
///
/// Does **not** include SDK-internal subscription UUIDs (push/email `subscriptionId`).
class AirsignalPushSubscription {
  /// Creates a subscription snapshot.
  const AirsignalPushSubscription({
    this.subscriberId,
    this.token,
    this.optedIn = false,
  });

  /// Public Airsignal subscriber UUID (send targeting / dashboard).
  final String? subscriberId;

  /// Current push token.
  final String? token;

  /// Whether push is enabled (`pushEnabled` on the server).
  final bool optedIn;

  /// Whether a subscriber id is known locally.
  bool get isRegistered => subscriberId != null && subscriberId!.isNotEmpty;

  /// Parses a MethodChannel map (camelCase).
  factory AirsignalPushSubscription.fromMap(Map<Object?, Object?> map) {
    final token =
        map['token']?.toString() ??
        map['pushToken']?.toString() ??
        map['fcmToken']?.toString();
    return AirsignalPushSubscription(
      subscriberId: map['subscriberId']?.toString(),
      token: token,
      optedIn: map['optedIn'] == true || map['subscribed'] == true,
    );
  }
}
