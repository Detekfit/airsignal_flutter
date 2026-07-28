/// MethodChannel bridge — Dart never talks to Airsignal HTTP directly.
library;

import 'package:flutter/services.dart';

import '../debug.dart';
import '../errors.dart';
import '../models/notification_event.dart';
import '../models/push_subscription.dart';

/// Native push / Airsignal collect bridge.
abstract class AirsignalPlatform {
  /// Default bridge used by the SDK (swap in tests).
  static AirsignalPlatform instance = MethodChannelAirsignalPlatform();

  /// Starts native SDK: FCM/APNs + Airsignal collect sync.
  Future<void> initialize({
    required String appId,
    required String apiBaseUrl,
  }) {
    throw UnimplementedError('initialize() has not been implemented.');
  }

  /// Associates the device with [externalId] and enables push (`pushEnabled: true`).
  Future<void> login(String externalId) {
    throw UnimplementedError('login() has not been implemented.');
  }

  /// Soft-unsubscribes push (`?pushOnly=true`). Keeps externalId / subscriberId.
  Future<void> logout() {
    throw UnimplementedError('logout() has not been implemented.');
  }

  /// Requests notification permission; native registers on grant.
  Future<bool> requestPermission({bool fallbackToSettings = true}) {
    throw UnimplementedError('requestPermission() has not been implemented.');
  }

  /// Current OS permission: `granted`, `denied`, or `notDetermined`.
  Future<String> getPermissionStatus() {
    throw UnimplementedError('getPermissionStatus() has not been implemented.');
  }

  /// Sets subscriber email (native upsert; server sets emailSubscribed).
  Future<void> setEmail(String email) {
    throw UnimplementedError('setEmail() has not been implemented.');
  }

  /// Sets display name (native upsert).
  Future<void> setName(String name) {
    throw UnimplementedError('setName() has not been implemented.');
  }

  /// Sets phone (native upsert; forward-compatible for SMS later).
  Future<void> setPhone(String phone) {
    throw UnimplementedError('setPhone() has not been implemented.');
  }

  /// Key-mapped tags: `PUT .../tags { "tags": { ... } }`.
  Future<void> addTagsMapped(Map<String, String> tags) {
    throw UnimplementedError('addTagsMapped() has not been implemented.');
  }

  /// Value-only tags: `PUT .../tags { "values": [...] }`.
  Future<void> addTagValues(List<String> values) {
    throw UnimplementedError('addTagValues() has not been implemented.');
  }

  /// `DELETE .../tags` with `keys` or `values`.
  Future<void> removeTags({List<String>? keys, List<String>? values}) {
    throw UnimplementedError('removeTags() has not been implemented.');
  }

  /// `PUT .../aliases/{key} { "value": ... }`.
  Future<void> addAlias(String key, String value) {
    throw UnimplementedError('addAlias() has not been implemented.');
  }

  /// `PUT .../aliases { "aliases": { ... } }`.
  Future<void> addAliases(Map<String, String> aliases) {
    throw UnimplementedError('addAliases() has not been implemented.');
  }

  /// `DELETE .../aliases/{key}`.
  Future<void> removeAlias(String key) {
    throw UnimplementedError('removeAlias() has not been implemented.');
  }

  /// Soft unsubscribe push channel only (native).
  Future<void> optOut() {
    throw UnimplementedError('optOut() has not been implemented.');
  }

  /// Re-enable push when permission still granted (native).
  Future<void> optIn() {
    throw UnimplementedError('optIn() has not been implemented.');
  }

  /// Subscription snapshot from native storage (no device UUID).
  Future<AirsignalPushSubscription> getPushSubscription() {
    throw UnimplementedError('getPushSubscription() has not been implemented.');
  }

  /// Forwards Dart log level to native.
  Future<void> setLogLevel(AirsignalLogLevel level) {
    throw UnimplementedError('setLogLevel() has not been implemented.');
  }

  /// App resumed — native session start + heartbeat.
  Future<void> appResumed() {
    throw UnimplementedError('appResumed() has not been implemented.');
  }

  /// App paused — native session end with duration.
  Future<void> appPaused() {
    throw UnimplementedError('appPaused() has not been implemented.');
  }

  /// Returns a notification that launched the app (cold start), if any.
  Future<AirsignalNotification?> getLaunchNotification() {
    throw UnimplementedError('getLaunchNotification() has not been implemented.');
  }

  /// Registers handlers for native → Dart push events.
  void setEventHandlers({
    void Function(AirsignalClickEvent event)? onClick,
    void Function(AirsignalForegroundWillDisplayEvent event)? onForeground,
    void Function(AirsignalPushSubscription subscription)? onSubscriptionChanged,
  }) {
    throw UnimplementedError('setEventHandlers() has not been implemented.');
  }
}

/// Default MethodChannel implementation.
class MethodChannelAirsignalPlatform extends AirsignalPlatform {
  /// Creates the channel bridge.
  MethodChannelAirsignalPlatform({MethodChannel? methodChannel})
      : _channel = methodChannel ??
            const MethodChannel('com.detekfit.airsignal_flutter/methods');

  final MethodChannel _channel;

  void Function(AirsignalClickEvent event)? _onClick;
  void Function(AirsignalForegroundWillDisplayEvent event)? _onForeground;
  void Function(AirsignalPushSubscription subscription)? _onSubscriptionChanged;
  bool _handlerAttached = false;

  void _ensureHandler() {
    if (_handlerAttached) {
      return;
    }
    _handlerAttached = true;
    _channel.setMethodCallHandler(_onMethodCall);
  }

  Future<dynamic> _onMethodCall(MethodCall call) async {
    switch (call.method) {
      case 'onNotificationClick':
        final args = _asMap(call.arguments);
        _onClick?.call(
          AirsignalClickEvent(notification: AirsignalNotification.fromMap(args)),
        );
        return null;
      case 'onForegroundWillDisplay':
        final args = _asMap(call.arguments);
        final event = AirsignalForegroundWillDisplayEvent(
          notification: AirsignalNotification.fromMap(args),
        );
        _onForeground?.call(event);
        return <String, dynamic>{'preventDefault': event.isPreventDefault};
      case 'onSubscriptionChanged':
        final args = _asMap(call.arguments);
        _onSubscriptionChanged?.call(AirsignalPushSubscription.fromMap(args));
        return null;
      default:
        throw MissingPluginException(
          'No handler for method ${call.method} on airsignal_flutter',
        );
    }
  }

  Future<T?> _invoke<T>(String method, [Map<String, dynamic>? args]) async {
    try {
      return await _channel.invokeMethod<T>(method, args);
    } on PlatformException catch (e) {
      throw AirsignalPlatformException(
        e.message ?? 'Platform call failed: $method',
        code: e.code,
        cause: e,
      );
    } on MissingPluginException catch (e) {
      throw AirsignalPlatformException(
        'airsignal_flutter native plugin is not registered',
        cause: e,
      );
    }
  }

  @override
  Future<void> initialize({
    required String appId,
    required String apiBaseUrl,
  }) async {
    _ensureHandler();
    await _invoke<void>('initialize', <String, dynamic>{
      'appId': appId,
      'apiBaseUrl': apiBaseUrl,
      'sdkVersion': airsignalSdkVersion,
    });
  }

  @override
  Future<void> login(String externalId) async {
    await _invoke<void>('login', <String, dynamic>{'externalId': externalId});
  }

  @override
  Future<void> logout() async {
    await _invoke<void>('logout');
  }

  @override
  Future<bool> requestPermission({bool fallbackToSettings = true}) async {
    final result = await _invoke<bool>(
      'requestPermission',
      <String, dynamic>{'fallbackToSettings': fallbackToSettings},
    );
    return result ?? false;
  }

  @override
  Future<String> getPermissionStatus() async {
    return await _invoke<String>('getPermissionStatus') ?? 'notDetermined';
  }

  @override
  Future<void> setEmail(String email) async {
    await _invoke<void>('setEmail', <String, dynamic>{'email': email});
  }

  @override
  Future<void> setName(String name) async {
    await _invoke<void>('setName', <String, dynamic>{'name': name});
  }

  @override
  Future<void> setPhone(String phone) async {
    await _invoke<void>('setPhone', <String, dynamic>{'phone': phone});
  }

  @override
  Future<void> addTagsMapped(Map<String, String> tags) async {
    await _invoke<void>('addTags', <String, dynamic>{'tags': tags});
  }

  @override
  Future<void> addTagValues(List<String> values) async {
    await _invoke<void>('addTags', <String, dynamic>{'values': values});
  }

  @override
  Future<void> removeTags({List<String>? keys, List<String>? values}) async {
    await _invoke<void>('removeTags', <String, dynamic>{
      if (keys != null) 'keys': keys,
      if (values != null) 'values': values,
    });
  }

  @override
  Future<void> addAlias(String key, String value) async {
    await _invoke<void>('addAlias', <String, dynamic>{
      'key': key,
      'value': value,
    });
  }

  @override
  Future<void> addAliases(Map<String, String> aliases) async {
    await _invoke<void>('addAliases', <String, dynamic>{'aliases': aliases});
  }

  @override
  Future<void> removeAlias(String key) async {
    await _invoke<void>('removeAlias', <String, dynamic>{'key': key});
  }

  @override
  Future<void> optOut() async {
    await _invoke<void>('optOut');
  }

  @override
  Future<void> optIn() async {
    await _invoke<void>('optIn');
  }

  @override
  Future<AirsignalPushSubscription> getPushSubscription() async {
    final raw = await _invoke<Map<Object?, Object?>>('getPushSubscription');
    return AirsignalPushSubscription.fromMap(raw ?? <Object?, Object?>{});
  }

  @override
  Future<void> setLogLevel(AirsignalLogLevel level) async {
    await _invoke<void>('setLogLevel', <String, dynamic>{
      'level': level.name,
    });
  }

  @override
  Future<void> appResumed() async {
    await _invoke<void>('appResumed');
  }

  @override
  Future<void> appPaused() async {
    await _invoke<void>('appPaused');
  }

  @override
  Future<AirsignalNotification?> getLaunchNotification() async {
    final raw = await _invoke<Map<Object?, Object?>>('getLaunchNotification');
    if (raw == null || raw.isEmpty) {
      return null;
    }
    return AirsignalNotification.fromMap(raw);
  }

  @override
  void setEventHandlers({
    void Function(AirsignalClickEvent event)? onClick,
    void Function(AirsignalForegroundWillDisplayEvent event)? onForeground,
    void Function(AirsignalPushSubscription subscription)? onSubscriptionChanged,
  }) {
    _ensureHandler();
    _onClick = onClick;
    _onForeground = onForeground;
    _onSubscriptionChanged = onSubscriptionChanged;
  }

  static Map<Object?, Object?> _asMap(Object? value) {
    if (value is Map) {
      return value.map((key, v) => MapEntry(key, v));
    }
    return <Object?, Object?>{};
  }
}
