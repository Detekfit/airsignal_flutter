/// Top-level Airsignal facade — thin MethodChannel client.
library;

import 'dart:async';

import 'package:flutter/widgets.dart';

import 'debug.dart';
import 'errors.dart';
import 'models/notification_event.dart';
import 'models/push_subscription.dart';
import 'notifications.dart';
import 'platform/airsignal_platform.dart';
import 'user.dart';

/// Entry point for the Airsignal Flutter SDK.
///
/// Dart only validates args and forwards to native. Native owns push delivery,
/// Airsignal collect HTTP (camelCase, App ID auth), persistence, sessions,
/// heartbeats, and engagement events.
///
/// ```dart
/// await Airsignal.initialize(appId: 'app_...');
/// ```
class Airsignal with WidgetsBindingObserver {
  Airsignal._();

  /// Fixed Airsignal collect origin (internal — not host-facing).
  static const String _apiBaseUrl = 'https://api.airsignal.dev';

  static final Airsignal _instance = Airsignal._();

  /// Shared singleton (internal). Public API is static for a simple host DX.
  static Airsignal get instance => _instance;

  static AirsignalPlatform _platform = AirsignalPlatform.instance;
  static bool _initialized = false;
  static Completer<void>? _initCompleter;
  static String? _appId;
  static AirsignalPushSubscription _subscription =
      const AirsignalPushSubscription();

  static final AirsignalUser _user = AirsignalUser(
    platform: () => _platform,
    isInitialized: () => _initialized,
    subscriberId: () => _subscription.subscriberId,
  );

  static final AirsignalNotifications _notifications = AirsignalNotifications(
    platform: () => _platform,
    isInitialized: () => _initialized,
  );

  /// Debug / logging controls.
  static AirsignalDebug get debug => AirsignalDebug.instance;

  /// User identity namespace.
  static AirsignalUser get user => _user;

  /// Permission + notification listeners.
  static AirsignalNotifications get notifications => _notifications;

  /// Whether [initialize] has completed successfully.
  static bool get isInitialized => _initialized;

  /// App id from the last successful [initialize], if any.
  static String? get appId => _appId;

  /// Cached push subscription snapshot (updated from native events / getters).
  static AirsignalPushSubscription get pushSubscription => _subscription;

  /// Initializes the SDK.
  ///
  /// [appId] is required. The SDK always talks to Airsignal's hosted API
  /// (fixed; not configurable by the host app).
  ///
  /// [showNotificationOnForeground] defaults to `true`: while the app is
  /// open, pushes still fire Dart will-display listeners and also post a
  /// system tray banner. Set `false` to receive foreground pushes without
  /// a tray banner (background/killed always show when the OS delivers them).
  ///
  /// Body-click `https` `launchUrl` values always open in the system browser
  /// (not configurable).
  static Future<void> initialize({
    required String appId,
    bool showNotificationOnForeground = true,
    @visibleForTesting AirsignalPlatform? platform,
  }) async {
    if (_initialized) {
      return;
    }
    if (_initCompleter != null) {
      return _initCompleter!.future;
    }
    final completer = Completer<void>();
    _initCompleter = completer;

    try {
      final trimmedAppId = appId.trim();
      if (trimmedAppId.isEmpty) {
        throw ArgumentError.value(appId, 'appId', 'must be a non-empty string');
      }

      if (platform != null) {
        _platform = platform;
        AirsignalPlatform.instance = platform;
      }

      _platform.setEventHandlers(
        onClick: _notifications.dispatchClick,
        onForeground: _notifications.dispatchForeground,
        onSubscriptionChanged: (subscription) {
          _subscription = subscription;
        },
      );

      // Apply log level before native bootstrap so early sync logs respect it.
      AirsignalDebug.instance.nativeForwarder = (level) {
        unawaited(_platform.setLogLevel(level));
      };
      await _platform.setLogLevel(AirsignalDebug.instance.logLevel);
      await _platform.initialize(
        appId: trimmedAppId,
        apiBaseUrl: _apiBaseUrl,
        logLevel: AirsignalDebug.instance.logLevel,
        showNotificationOnForeground: showNotificationOnForeground,
      );

      try {
        _subscription = await _platform.getPushSubscription();
      } catch (_) {
        // Best-effort; native may still be warming up.
      }

      // Cold-start: deliver notification that opened the app (before listeners).
      try {
        final launch = await _platform.getLaunchNotification();
        if (launch != null) {
          _notifications.dispatchClick(
            AirsignalClickEvent(notification: launch),
          );
        }
      } catch (_) {
        // Best-effort.
      }

      _appId = trimmedAppId;
      WidgetsBinding.instance.addObserver(_instance);

      _initialized = true;
      // Open the first session / heartbeat without waiting for the first upsert.
      unawaited(_platform.appResumed());
      AirsignalDebug.instance.initialized('initialized appId=$trimmedAppId');
      completer.complete();
    } catch (e, st) {
      _initCompleter = null;
      if (!completer.isCompleted) {
        completer.completeError(e, st);
      }
    }

    return completer.future;
  }

  /// Soft-unsubscribes from push (`?pushOnly=true`). Keeps `externalId` / `subscriberId`.
  static Future<void> optOut() async {
    _ensureInitialized();
    await _platform.optOut();
    _subscription = await _platform.getPushSubscription();
  }

  /// Re-enables push after [optOut] when permission is still granted.
  static Future<void> optIn() async {
    _ensureInitialized();
    await _platform.optIn();
    _subscription = await _platform.getPushSubscription();
  }

  /// Switches user context to the account identified by [externalId].
  ///
  /// Moves this device's push subscription under that account.
  static Future<void> login(String externalId) async {
    _ensureInitialized();
    final trimmed = externalId.trim();
    if (trimmed.isEmpty) {
      throw ArgumentError.value(externalId, 'externalId', 'must be non-empty');
    }
    await _platform.login(trimmed);
    _user.setCachedExternalId(trimmed);
    _subscription = await _platform.getPushSubscription();
  }

  /// Leaves the identified account; this device becomes a new anonymous user.
  ///
  /// Does **not** soft-unsubscribe — call [optOut] if pushes should stop.
  static Future<void> logout() async {
    _ensureInitialized();
    await _platform.logout();
    _user.setCachedExternalId(null);
    _subscription = await _platform.getPushSubscription();
  }

  /// Refreshes [pushSubscription] from native.
  static Future<AirsignalPushSubscription> refreshPushSubscription() async {
    _ensureInitialized();
    _subscription = await _platform.getPushSubscription();
    return _subscription;
  }

  /// Visible for tests — resets singleton state.
  @visibleForTesting
  static Future<void> resetForTest({AirsignalPlatform? platform}) async {
    try {
      WidgetsBinding.instance.removeObserver(_instance);
    } catch (_) {}
    _initialized = false;
    _initCompleter = null;
    _appId = null;
    _subscription = const AirsignalPushSubscription();
    _user.clearCache();
    _notifications.clearListeners();
    AirsignalDebug.instance.nativeForwarder = null;
    AirsignalDebug.instance.logLevel = AirsignalLogLevel.warn;
    if (platform != null) {
      _platform = platform;
      AirsignalPlatform.instance = platform;
    } else {
      _platform = MethodChannelAirsignalPlatform();
      AirsignalPlatform.instance = _platform;
    }
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (!_initialized) {
      return;
    }
    if (state == AppLifecycleState.resumed) {
      unawaited(_platform.appResumed());
    } else if (state == AppLifecycleState.paused ||
        state == AppLifecycleState.hidden) {
      unawaited(_platform.appPaused());
    } else if (state == AppLifecycleState.detached) {
      unawaited(_platform.flushSessionEnd());
    }
  }

  static void _ensureInitialized() {
    if (!_initialized) {
      throw const AirsignalNotInitializedException();
    }
  }
}
