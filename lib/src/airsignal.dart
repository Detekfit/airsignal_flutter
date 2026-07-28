/// Top-level OneSignal-like facade — thin MethodChannel client.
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
/// Dart only validates args and forwards to native. Native owns FCM/APNs,
/// Airsignal `/v1` HTTP (camelCase, App ID auth), persistence, sessions,
/// heartbeats, and engagement events.
///
/// ```dart
/// await Airsignal.initialize(
///   appId: 'app_...',
///   apiBaseUrl: 'https://airsignal.example.com',
/// );
/// ```
class Airsignal with WidgetsBindingObserver {
  Airsignal._();

  static final Airsignal _instance = Airsignal._();

  /// Shared singleton (internal). Public API is static for OneSignal-like DX.
  static Airsignal get instance => _instance;

  static AirsignalPlatform _platform = AirsignalPlatform.instance;
  static bool _initialized = false;
  static Completer<void>? _initCompleter;
  static String? _appId;
  static String? _apiBaseUrl;
  static AirsignalPushSubscription _subscription = const AirsignalPushSubscription();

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

  /// API base URL from the last successful [initialize], if any.
  static String? get apiBaseUrl => _apiBaseUrl;

  /// Cached push subscription snapshot (updated from native events / getters).
  static AirsignalPushSubscription get pushSubscription => _subscription;

  /// Initializes the SDK. Requires both [appId] and [apiBaseUrl].
  ///
  /// Values are passed to native; native performs all network I/O.
  static Future<void> initialize({
    required String appId,
    required String apiBaseUrl,
    AirsignalPlatform? platform,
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

      var base = apiBaseUrl.trim();
      if (base.isEmpty) {
        throw ArgumentError.value(
          apiBaseUrl,
          'apiBaseUrl',
          'must be a non-empty self-hosted API origin',
        );
      }
      while (base.endsWith('/')) {
        base = base.substring(0, base.length - 1);
      }
      final uri = Uri.tryParse(base);
      if (uri == null || !uri.hasScheme || uri.host.isEmpty) {
        throw ArgumentError.value(
          apiBaseUrl,
          'apiBaseUrl',
          'must be an absolute http(s) URL (e.g. https://airsignal.example.com)',
        );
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

      await _platform.initialize(appId: trimmedAppId, apiBaseUrl: base);
      await _platform.setLogLevel(AirsignalDebug.instance.logLevel);

      try {
        _subscription = await _platform.getPushSubscription();
      } catch (_) {
        // Best-effort; native may still be warming up.
      }

      // Cold-start: deliver notification that opened the app (before listeners).
      try {
        final launch = await _platform.getLaunchNotification();
        if (launch != null) {
          _notifications.dispatchClick(AirsignalClickEvent(notification: launch));
        }
      } catch (_) {
        // Best-effort.
      }

      _appId = trimmedAppId;
      _apiBaseUrl = base;
      WidgetsBinding.instance.addObserver(_instance);

      _initialized = true;
      AirsignalDebug.instance.info(
        'initialized appId=$trimmedAppId apiBaseUrl=$base',
      );
      completer.complete();
    } catch (e, st) {
      _initCompleter = null;
      if (!completer.isCompleted) {
        completer.completeError(e, st);
      }
    }

    return completer.future;
  }

  /// Links [externalId] to the current device subscriber (identity, not auth).
  ///
  /// Prefer this over any login-style API — see [AirsignalUser.setExternalId].
  static Future<void> setExternalId(String id) => _user.setExternalId(id);

  /// Soft-unsubscribes from push (`?pushOnly=true`). Keeps externalId / subscriberId.
  /// Call [optIn] or request permission again to re-enable push.
  static Future<void> logout() => _user.logout();

  /// Soft-unsubscribes from push (same pushEnabled=false semantics as [logout]).
  static Future<void> optOut() async {
    _ensureInitialized();
    await _platform.optOut();
    _subscription = await _platform.getPushSubscription();
  }

  /// Re-enables push after [optOut]/[logout] when permission is still granted.
  static Future<void> optIn() async {
    _ensureInitialized();
    await _platform.optIn();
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
    _apiBaseUrl = null;
    _subscription = const AirsignalPushSubscription();
    _user.clearCache();
    _notifications.clearListeners();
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
    } else if (state == AppLifecycleState.paused) {
      unawaited(_platform.appPaused());
    }
  }

  static void _ensureInitialized() {
    if (!_initialized) {
      throw const AirsignalNotInitializedException();
    }
  }
}
