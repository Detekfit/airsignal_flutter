/// Push subscription snapshot from native.
library;

/// Snapshot of the local push subscription (owned by native).
///
/// Does **not** include push tokens or SDK-internal subscription UUIDs.
class AirsignalPushSubscription {
  /// Creates a subscription snapshot.
  const AirsignalPushSubscription({this.subscriberId, this.optedIn = false});

  /// Public Airsignal subscriber UUID (send targeting / dashboard).
  final String? subscriberId;

  /// Whether push is enabled (`pushEnabled` on the server).
  final bool optedIn;

  /// Whether a subscriber id is known locally.
  bool get isRegistered => subscriberId != null && subscriberId!.isNotEmpty;

  /// Parses a MethodChannel map (camelCase).
  factory AirsignalPushSubscription.fromMap(Map<Object?, Object?> map) {
    return AirsignalPushSubscription(
      subscriberId: map['subscriberId']?.toString(),
      optedIn: map['optedIn'] == true || map['subscribed'] == true,
    );
  }
}
