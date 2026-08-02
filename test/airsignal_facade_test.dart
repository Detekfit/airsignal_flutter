import 'dart:async';

import 'package:airsignal_flutter/airsignal_flutter.dart';
import 'package:airsignal_flutter/src/debug.dart';
import 'package:airsignal_flutter/src/platform/airsignal_platform.dart';
import 'package:flutter_test/flutter_test.dart';

class _FakePlatform extends AirsignalPlatform {
  String? lastAppId;
  String? lastApiBaseUrl;
  final List<String> calls = <String>[];
  AirsignalPushSubscription subscription = const AirsignalPushSubscription(
    subscriberId: 'sub-1',
    optedIn: true,
  );

  @override
  Future<void> initialize({
    required String appId,
    required String apiBaseUrl,
    AirsignalLogLevel? logLevel,
    bool showNotificationOnForeground = true,
  }) async {
    calls.add('initialize');
    if (logLevel != null) {
      calls.add('initialize.logLevel:${logLevel.name}');
    }
    if (showNotificationOnForeground) {
      calls.add('initialize.showNotificationOnForeground:true');
    } else {
      calls.add('initialize.showNotificationOnForeground:false');
    }
    lastAppId = appId;
    lastApiBaseUrl = apiBaseUrl;
  }

  @override
  Future<void> login(String externalId) async => calls.add('login:$externalId');

  @override
  Future<void> logout() async => calls.add('logout');

  @override
  Future<bool> requestPermission({bool fallbackToSettings = true}) async {
    calls.add('requestPermission');
    return true;
  }

  @override
  Future<String> getPermissionStatus() async => 'granted';

  @override
  Future<void> setEmail(String email) async => calls.add('setEmail:$email');

  @override
  Future<void> setName(String name) async => calls.add('setName:$name');

  @override
  Future<void> setPhone(String phone) async => calls.add('setPhone:$phone');

  @override
  Future<void> addTagsMapped(Map<String, String> tags) async =>
      calls.add('addTagsMapped:${tags.keys.join(',')}');

  @override
  Future<void> addTagValues(List<String> values) async =>
      calls.add('addTagValues:${values.join(',')}');

  @override
  Future<void> removeTags({List<String>? keys, List<String>? values}) async =>
      calls.add(
        'removeTags:keys=${keys?.join(',')} values=${values?.join(',')}',
      );

  @override
  Future<void> addAliases(Map<String, String> aliases) async => calls.add(
    'addAliases:${aliases.entries.map((e) => '${e.key}=${e.value}').join(',')}',
  );

  @override
  Future<void> removeAlias(String key) async => calls.add('removeAlias:$key');

  @override
  Future<void> optOut() async => calls.add('optOut');

  @override
  Future<void> optIn() async => calls.add('optIn');

  @override
  Future<AirsignalPushSubscription> getPushSubscription() async => subscription;

  @override
  Future<void> setLogLevel(AirsignalLogLevel level) async =>
      calls.add('setLogLevel:${level.name}');

  @override
  Future<void> appResumed() async => calls.add('appResumed');

  @override
  Future<void> appPaused() async => calls.add('appPaused');

  @override
  Future<AirsignalNotification?> getLaunchNotification() async => null;

  @override
  void setEventHandlers({
    void Function(AirsignalClickEvent event)? onClick,
    void Function(AirsignalForegroundWillDisplayEvent event)? onForeground,
    void Function(AirsignalPushSubscription subscription)?
    onSubscriptionChanged,
  }) {}
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  late _FakePlatform fake;

  setUp(() async {
    fake = _FakePlatform();
    await Airsignal.resetForTest(platform: fake);
  });

  tearDown(() async {
    await Airsignal.resetForTest();
  });

  test('APIs throw before initialize', () {
    expect(
      () => Airsignal.login('user'),
      throwsA(isA<AirsignalNotInitializedException>()),
    );
  });

  test('initialize requires appId only', () async {
    await expectLater(Airsignal.initialize(appId: ''), throwsArgumentError);
    expect(fake.calls, isEmpty);
  });

  test('initialize uses fixed Airsignal hosted API', () async {
    await Airsignal.initialize(appId: ' app_demo ', platform: fake);

    expect(fake.lastAppId, 'app_demo');
    expect(fake.lastApiBaseUrl, isNotEmpty);
    expect(fake.lastApiBaseUrl, startsWith('https://'));
    expect(Airsignal.isInitialized, isTrue);
    expect(Airsignal.pushSubscription.subscriberId, 'sub-1');
    expect(fake.calls.first, 'setLogLevel:warn');
    expect(fake.calls.contains('initialize'), isTrue);
    expect(
      fake.calls.indexOf('setLogLevel:warn'),
      lessThan(fake.calls.indexOf('initialize')),
    );
    expect(
      fake.calls.contains('initialize.showNotificationOnForeground:true'),
      isTrue,
    );
  });

  test('initialize can disable foreground tray notifications', () async {
    await Airsignal.initialize(
      appId: 'app_1',
      showNotificationOnForeground: false,
      platform: fake,
    );
    expect(
      fake.calls.contains('initialize.showNotificationOnForeground:false'),
      isTrue,
    );
  });

  test(
    'login/logout and user APIs delegate to native (single path each)',
    () async {
      await Airsignal.initialize(appId: 'app_1', platform: fake);

      await Airsignal.login('user_123');
      await Airsignal.logout();
      await Airsignal.login('user_456');
      await Airsignal.user.setEmail('a@b.com');
      await Airsignal.user.setName('Ami');
      await Airsignal.user.setPhone('+8801');
      await Airsignal.user.addTags({'plan': 'pro'});
      await Airsignal.user.addTags(['vip', 'beta']);
      await Airsignal.user.removeTags(keys: ['plan']);
      await Airsignal.user.addAliases({
        'facebookId': '102938',
        'shopifyId': '55',
      });
      await Airsignal.user.removeAlias('facebookId');
      await Airsignal.notifications.requestPermission();
      await Airsignal.optOut();
      await Airsignal.optIn();

      expect(
        fake.calls,
        containsAll(<String>[
          'login:user_123',
          'logout',
          'login:user_456',
          'setEmail:a@b.com',
          'setName:Ami',
          'setPhone:+8801',
          'addTagsMapped:plan',
          'addTagValues:vip,beta',
          'removeTags:keys=plan values=null',
          'addAliases:facebookId=102938,shopifyId=55',
          'removeAlias:facebookId',
          'requestPermission',
          'optOut',
          'optIn',
        ]),
      );
      expect(Airsignal.user.externalId, 'user_456');
    },
  );

  test('login failure does not cache externalId', () async {
    final failing = _FailingLoginPlatform();
    await Airsignal.initialize(appId: 'app_1', platform: failing);

    await expectLater(
      Airsignal.login('user_fail'),
      throwsA(isA<AirsignalPlatformException>()),
    );
    expect(Airsignal.user.externalId, isNull);
  });

  test('login success caches externalId; logout clears it', () async {
    await Airsignal.initialize(appId: 'app_1', platform: fake);

    await Airsignal.login('user_ok');
    expect(Airsignal.user.externalId, 'user_ok');

    await Airsignal.logout();
    expect(Airsignal.user.externalId, isNull);
  });

  test('notification models prefer airsignalNotificationId', () {
    final notification = AirsignalNotification.fromMap(<Object?, Object?>{
      'airsignalNotificationId': 'nid-1',
      'notifyNotificationId': 'legacy-nid',
      'notificationId': 'fcm-msg',
      'title': 'Hello',
      'body': 'World',
      'data': <Object?, Object?>{
        'orderId': '1043',
        'launchUrl': 'https://x',
        'from': '123456789',
        'collapse_key': 'do_not_collapse',
        'gcm.n.analytics_data': 'noise',
        'google.message_id': '0:abc',
      },
    });
    expect(notification.notificationId, 'nid-1');
    expect(notification.title, 'Hello');
    expect(notification.body, 'World');
    expect(notification.launchUrl, 'https://x');
    expect(notification.additionalData, <String, dynamic>{'orderId': '1043'});
    expect(notification.additionalData.containsKey('from'), isFalse);
    expect(notification.additionalData.containsKey('launchUrl'), isFalse);
    expect(
      notification.additionalData.containsKey('airsignalNotificationId'),
      isFalse,
    );
  });

  test('notification models dual-read legacy notifyNotificationId', () {
    final notification = AirsignalNotification.fromMap(<Object?, Object?>{
      'notifyNotificationId': 'legacy-nid',
      'title': 'Hi',
    });
    expect(notification.notificationId, 'legacy-nid');
  });

  test('sdk version constant is semver-ish', () {
    expect(airsignalSdkVersion, matches(RegExp(r'^\d+\.\d+\.\d+')));
  });

  test('debug logs redact collect host and paths', () {
    final logs = <String>[];
    final previous = Airsignal.debug.logLevel;
    Airsignal.debug.logLevel = AirsignalLogLevel.error;
    runZoned(
      () {
        AirsignalSdkLog.error(
          'fail https://api.airsignal.dev/v1/subscribers '
          'and path /v1/config/push api.airsignal.dev',
        );
      },
      zoneSpecification: ZoneSpecification(
        print: (self, parent, zone, line) => logs.add(line),
      ),
    );
    Airsignal.debug.logLevel = previous;
    expect(logs, hasLength(1));
    expect(logs.single, isNot(contains('api.airsignal.dev')));
    expect(logs.single, isNot(contains('/v1/')));
    expect(logs.single, contains('[host]'));
    expect(logs.single, contains('[path]'));
  });

  test('collect auth error codes are stable camelCase', () {
    expect(AirsignalErrorCode.invalidAppId, 'invalidAppId');
    expect(AirsignalErrorCode.appNotFound, 'appNotFound');
    expect(AirsignalErrorCode.appDisabled, 'appDisabled');
    expect(AirsignalErrorCode.isCollectAuth('appNotFound'), isTrue);
    expect(AirsignalErrorCode.isCollectAuth('app_not_found'), isFalse);

    final err = const AirsignalCollectAuthException(
      code: AirsignalErrorCode.appNotFound,
      message: 'Airsignal app not found for the given app id.',
    );
    expect(err.isAppNotFound, isTrue);
    expect(err.isInvalidAppId, isFalse);
    expect(err.code, AirsignalErrorCode.appNotFound);
  });

  test('initialize surfaces collect auth failure from platform', () async {
    final failing = _FailingAuthPlatform();
    await expectLater(
      Airsignal.initialize(appId: 'app_missing', platform: failing),
      throwsA(
        isA<AirsignalCollectAuthException>().having(
          (e) => e.code,
          'code',
          AirsignalErrorCode.appNotFound,
        ),
      ),
    );
    expect(Airsignal.isInitialized, isFalse);
  });
}

class _FailingLoginPlatform extends _FakePlatform {
  @override
  Future<void> login(String externalId) async {
    throw const AirsignalPlatformException('login failed: SDK not configured');
  }
}

class _FailingAuthPlatform extends _FakePlatform {
  @override
  Future<void> initialize({
    required String appId,
    required String apiBaseUrl,
    AirsignalLogLevel? logLevel,
    bool showNotificationOnForeground = true,
  }) async {
    throw const AirsignalCollectAuthException(
      code: AirsignalErrorCode.appNotFound,
      message: 'Airsignal app not found for the given app id.',
    );
  }
}
