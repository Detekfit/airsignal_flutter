/// User identity namespace — delegates to native.
library;

import 'errors.dart';
import 'platform/airsignal_platform.dart';

/// OneSignal-like user namespace.
///
/// Public surface: [subscriberId], [externalId], tags, aliases, profile.
/// Device UUID (`subscriptionId`) is **not** exposed.
///
/// Single key/value uses named params; bulk uses maps:
/// ```dart
/// await Airsignal.user.addTag(key: 'plan', value: 'pro');
/// await Airsignal.user.addTags({'plan': 'pro', 'cohort': 'beta'});
/// await Airsignal.user.addAlias(key: 'facebookId', value: '102938');
/// await Airsignal.user.addAliases({'facebookId': '102938', 'shopifyId': '55'});
/// ```
class AirsignalUser {
  /// Creates the user module.
  AirsignalUser({
    required AirsignalPlatform Function() platform,
    required bool Function() isInitialized,
    required String? Function() subscriberId,
  })  : _platform = platform,
        _isInitialized = isInitialized,
        _subscriberId = subscriberId;

  final AirsignalPlatform Function() _platform;
  final bool Function() _isInitialized;
  final String? Function() _subscriberId;

  String? _externalId;
  String? _email;
  String? _name;
  String? _phone;

  /// Public Airsignal subscriber UUID (send targeting / dashboard).
  String? get subscriberId => _subscriberId();

  /// Last known external user id (cached after [setExternalId]; kept across logout).
  String? get externalId => _externalId;

  /// Last known email (cached).
  String? get email => _email;

  /// Last known display name (cached).
  String? get name => _name;

  /// Last known phone (cached; collect now, SMS send later).
  String? get phone => _phone;

  /// Links [externalId] to the **current** device subscriber.
  ///
  /// Does **not** change push opt-in. Native upsert always includes persisted
  /// `subscriberId` + internal `subscriptionId` (+ `fcmToken` when known) so the
  /// server can resolve identity without treating [externalId] as the only key.
  ///
  /// ```dart
  /// await Airsignal.user.setExternalId('user_123');
  /// ```
  Future<void> setExternalId(String id) async {
    _ensureInitialized();
    final trimmed = id.trim();
    if (trimmed.isEmpty) {
      throw ArgumentError.value(id, 'id', 'must be non-empty');
    }
    await _platform().setExternalId(trimmed);
    _externalId = trimmed;
  }

  /// Soft-unsubscribes push only. Does **not** clear [externalId] / profile.
  Future<void> logout() async {
    _ensureInitialized();
    await _platform().logout();
  }

  /// Sets subscriber email (native sync; server sets `emailSubscribed`).
  Future<void> setEmail(String email) async {
    _ensureInitialized();
    final trimmed = email.trim();
    await _platform().setEmail(trimmed);
    _email = trimmed.isEmpty ? null : trimmed;
  }

  /// Sets display name (native sync).
  Future<void> setName(String name) async {
    _ensureInitialized();
    final trimmed = name.trim();
    await _platform().setName(trimmed);
    _name = trimmed.isEmpty ? null : trimmed;
  }

  /// Sets phone (native sync; forward-compatible).
  Future<void> setPhone(String phone) async {
    _ensureInitialized();
    final trimmed = phone.trim();
    await _platform().setPhone(trimmed);
    _phone = trimmed.isEmpty ? null : trimmed;
  }

  /// Adds tags via the dedicated tags API (not upsert).
  ///
  /// Key-mapped bulk:
  /// ```dart
  /// await Airsignal.user.addTags({'plan': 'pro', 'cohort': 'beta'});
  /// ```
  /// Value-only:
  /// ```dart
  /// await Airsignal.user.addTags(['vip', 'beta']);
  /// ```
  Future<void> addTags(Object tagsOrValues) async {
    _ensureInitialized();
    if (tagsOrValues is Map) {
      final mapped = _asStringMap(tagsOrValues, 'tagsOrValues');
      await _platform().addTagsMapped(mapped);
      return;
    }
    if (tagsOrValues is List) {
      final values = tagsOrValues
          .map((e) => e?.toString().trim() ?? '')
          .where((e) => e.isNotEmpty)
          .toList();
      if (values.isEmpty) {
        throw ArgumentError.value(
          tagsOrValues,
          'tagsOrValues',
          'list must not be empty',
        );
      }
      await _platform().addTagValues(values);
      return;
    }
    throw ArgumentError.value(
      tagsOrValues,
      'tagsOrValues',
      'must be Map<String,String> or List<String>',
    );
  }

  /// Single key-mapped tag: `PUT .../tags { "tags": { key: value } }`.
  ///
  /// ```dart
  /// await Airsignal.user.addTag(key: 'plan', value: 'pro');
  /// ```
  Future<void> addTag({required String key, required String value}) async {
    _ensureInitialized();
    final k = key.trim();
    final v = value.trim();
    if (k.isEmpty || v.isEmpty) {
      throw ArgumentError('key and value must be non-empty');
    }
    await _platform().addTagsMapped(<String, String>{k: v});
  }

  /// Removes tags by [keys] (key-mapped) or [values] (value-only).
  Future<void> removeTags({List<String>? keys, List<String>? values}) async {
    _ensureInitialized();
    if ((keys == null || keys.isEmpty) && (values == null || values.isEmpty)) {
      throw ArgumentError('Provide keys or values');
    }
    await _platform().removeTags(keys: keys, values: values);
  }

  /// Single alias: `PUT .../aliases/{key} { "value": value }`.
  ///
  /// ```dart
  /// await Airsignal.user.addAlias(key: 'facebookId', value: '102938');
  /// ```
  Future<void> addAlias({required String key, required String value}) async {
    _ensureInitialized();
    final k = key.trim();
    final v = value.trim();
    if (k.isEmpty || v.isEmpty) {
      throw ArgumentError('key and value must be non-empty');
    }
    await _platform().addAlias(k, v);
  }

  /// Bulk aliases as a key → value map.
  ///
  /// ```dart
  /// await Airsignal.user.addAliases({
  ///   'facebookId': '102938',
  ///   'shopifyId': '55',
  /// });
  /// ```
  Future<void> addAliases(Map<String, String> aliases) async {
    _ensureInitialized();
    final mapped = _asStringMap(aliases, 'aliases');
    await _platform().addAliases(mapped);
  }

  /// `DELETE .../aliases/{key}`.
  Future<void> removeAlias(String key) async {
    _ensureInitialized();
    final k = key.trim();
    if (k.isEmpty) {
      throw ArgumentError.value(key, 'key', 'must be non-empty');
    }
    await _platform().removeAlias(k);
  }

  /// Clears local identity cache (e.g. after [Airsignal.resetForTest]).
  void clearCache() {
    _externalId = null;
    _email = null;
    _name = null;
    _phone = null;
  }

  Map<String, String> _asStringMap(Map<dynamic, dynamic> input, String name) {
    final mapped = <String, String>{};
    input.forEach((key, value) {
      if (key == null || value == null) {
        return;
      }
      final k = key.toString().trim();
      final v = value.toString().trim();
      if (k.isEmpty || v.isEmpty) {
        return;
      }
      mapped[k] = v;
    });
    if (mapped.isEmpty) {
      throw ArgumentError.value(input, name, 'map must not be empty');
    }
    return mapped;
  }

  void _ensureInitialized() {
    if (!_isInitialized()) {
      throw const AirsignalNotInitializedException();
    }
  }
}
