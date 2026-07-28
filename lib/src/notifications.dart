/// Notifications permission + listener namespace.
library;

import 'errors.dart';
import 'models/notification_event.dart';
import 'platform/airsignal_platform.dart';

/// OneSignal-like notifications namespace.
class AirsignalNotifications {
  /// Creates the notifications module.
  AirsignalNotifications({
    required AirsignalPlatform Function() platform,
    required bool Function() isInitialized,
  })  : _platform = platform,
        _isInitialized = isInitialized;

  final AirsignalPlatform Function() _platform;
  final bool Function() _isInitialized;

  final List<AirsignalClickListener> _clickListeners = <AirsignalClickListener>[];
  final List<AirsignalForegroundWillDisplayListener> _foregroundListeners =
      <AirsignalForegroundWillDisplayListener>[];

  /// Clicks that arrived before any listener was registered (cold start).
  final List<AirsignalClickEvent> _pendingClicks = <AirsignalClickEvent>[];

  /// Requests OS notification permission.
  ///
  /// On grant, native registers the push token with `pushEnabled: true`.
  /// On deny, native soft-unsubscribes push (`?pushOnly=true`).
  Future<bool> requestPermission([bool fallbackToSettings = true]) async {
    _ensureInitialized();
    return _platform().requestPermission(
      fallbackToSettings: fallbackToSettings,
    );
  }

  /// Current OS permission status from native.
  Future<String> getPermissionStatus() async {
    _ensureInitialized();
    return _platform().getPermissionStatus();
  }

  /// Adds a click / open listener.
  ///
  /// Immediately delivers any click that opened the app from a killed state
  /// before this listener was registered.
  void addClickListener(AirsignalClickListener listener) {
    _clickListeners.add(listener);
    if (_pendingClicks.isNotEmpty) {
      final pending = List<AirsignalClickEvent>.from(_pendingClicks);
      _pendingClicks.clear();
      for (final event in pending) {
        listener(event);
      }
    }
  }

  /// Removes a previously added click listener.
  void removeClickListener(AirsignalClickListener listener) {
    _clickListeners.remove(listener);
  }

  /// Adds a foreground will-display listener.
  void addForegroundWillDisplayListener(
    AirsignalForegroundWillDisplayListener listener,
  ) {
    _foregroundListeners.add(listener);
  }

  /// Removes a foreground will-display listener.
  void removeForegroundWillDisplayListener(
    AirsignalForegroundWillDisplayListener listener,
  ) {
    _foregroundListeners.remove(listener);
  }

  /// Dispatches a click event to listeners (used by the facade).
  ///
  /// If no listeners are registered yet (common on cold start), the event is
  /// queued until [addClickListener].
  void dispatchClick(AirsignalClickEvent event) {
    if (_clickListeners.isEmpty) {
      _pendingClicks
        ..clear()
        ..add(event);
      return;
    }
    for (final listener in List<AirsignalClickListener>.from(_clickListeners)) {
      listener(event);
    }
  }

  /// Dispatches a foreground event to listeners (used by the facade).
  void dispatchForeground(AirsignalForegroundWillDisplayEvent event) {
    for (final listener in List<AirsignalForegroundWillDisplayListener>.from(
      _foregroundListeners,
    )) {
      listener(event);
    }
  }

  /// Clears listeners (tests).
  void clearListeners() {
    _clickListeners.clear();
    _foregroundListeners.clear();
    _pendingClicks.clear();
  }

  void _ensureInitialized() {
    if (!_isInitialized()) {
      throw const AirsignalNotInitializedException();
    }
  }
}
