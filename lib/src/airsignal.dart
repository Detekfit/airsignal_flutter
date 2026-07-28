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
/// await Airsignal.initialize(appId: 'app_...');
/// // optional override:
/// await Airsignal.initialize(appId: 'app_...', apiDomain: 'api.my-company.com');
/// ```
class Airsignal with WidgetsBindingObserver {
  Airsignal._();

  /// Default API host when [initialize] omits [apiDomain].
  static const String defaultApiDomain = 'api.airsignal.dev';

  static final Airsignal _instance = Airsignal._();

  /// Shared singleton (internal). Public API is static for OneSignal-like DX.
  static Airsignal get instance => _instance;

  static AirsignalPlatform _platform = AirsignalPlatform.instance;
  static bool _initialized = false;
  static Completer<void>? _initCompleter;
  static String? _appId;
  static String? _apiBaseUrl;
  static String? _apiDomain;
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

  /// API host used after [initialize] (e.g. `api.airsignal.dev`).
  static String? get apiDomain => _apiDomain;

  /// Resolved API origin after [initialize] (e.g. `https://api.airsignal.dev`).
  static String? get apiBaseUrl => _apiBaseUrl;

  /// Cached push subscription snapshot (updated from native events / getters).
  static AirsignalPushSubscription get pushSubscription => _subscription;

  /// Initializes the SDK.
  ///
  /// [appId] is required. [apiDomain] is optional — defaults to
  /// [defaultApiDomain] (`api.airsignal.dev`). Pass a host like
  /// `api.example.com` or a full origin `https://api.example.com`.
  static Future<void> initialize({
    required String appId,
    String? apiDomain,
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

      final resolved = _resolveApiBaseUrl(apiDomain);
      final base = resolved.baseUrl;
      final domain = resolved.domain;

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
      _apiDomain = domain;
      _apiBaseUrl = base;
      WidgetsBinding.instance.addObserver(_instance);

      _initialized = true;
      AirsignalDebug.instance.info(
        'initialized appId=$trimmedAppId apiDomain=$domain apiBaseUrl=$base',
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

  /// Resolves optional [apiDomain] to HTTPS origin + host.
  static ({String baseUrl, String domain}) _resolveApiBaseUrl(String? apiDomain) {
    var raw = apiDomain?.trim() ?? '';
    if (raw.isEmpty) {
      raw = defaultApiDomain;
    }
    while (raw.endsWith('/')) {
      raw = raw.substring(0, raw.length - 1);
    }

    final withScheme = raw.contains('://') ? raw : 'https://$raw';
    final uri = Uri.tryParse(withScheme);
    if (uri == null || !uri.hasScheme || uri.host.isEmpty) {
      throw ArgumentError.value(
        apiDomain,
        'apiDomain',
        'must be a host (api.example.com) or absolute http(s) URL',
      );
    }
    if (uri.scheme != 'http' && uri.scheme != 'https') {
      throw ArgumentError.value(
        apiDomain,
        'apiDomain',
        'must use http or https',
      );
    }

    return (baseUrl: uri.origin, domain: uri.host);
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
    _apiDomain = null;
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
