import 'package:airsignal_flutter/airsignal_flutter.dart';
import 'package:airsignal_flutter/src/platform/airsignal_platform.dart';
import 'package:flutter_test/flutter_test.dart';

class _FakePlatform extends AirsignalPlatform {
  String? lastAppId;
  String? lastApiBaseUrl;
  final List<String> calls = <String>[];
  AirsignalPushSubscription subscription = const AirsignalPushSubscription(
    subscriberId: 'sub-1',
    token: 'tok',
    optedIn: true,
  );

  @override
  Future<void> initialize({
    required String appId,
    required String apiBaseUrl,
  }) async {
    calls.add('initialize');
    lastAppId = appId;
    lastApiBaseUrl = apiBaseUrl;
  }

  @override
  Future<void> setExternalId(String externalId) async =>
      calls.add('setExternalId:$externalId');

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
      calls.add('removeTags:keys=${keys?.join(',')} values=${values?.join(',')}');

  @override
  Future<void> addAlias(String key, String value) async =>
      calls.add('addAlias:$key=$value');

  @override
  Future<void> addAliases(Map<String, String> aliases) async =>
      calls.add('addAliases:${aliases.entries.map((e) => '${e.key}=${e.value}').join(',')}');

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
    void Function(AirsignalPushSubscription subscription)? onSubscriptionChanged,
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
      () => Airsignal.setExternalId('user'),
      throwsA(isA<AirsignalNotInitializedException>()),
    );
  });

  test('initialize validates required fields without calling native', () async {
    await expectLater(
      Airsignal.initialize(appId: '', apiBaseUrl: 'https://airsignal.example.com'),
      throwsArgumentError,
    );
    expect(fake.calls, isEmpty);

    await Airsignal.resetForTest(platform: fake);
    await expectLater(
      Airsignal.initialize(appId: 'app_1', apiBaseUrl: 'not-a-url'),
      throwsArgumentError,
    );
    expect(fake.calls, isEmpty);
  });

  test('initialize strips trailing slash and forwards to native', () async {
    await Airsignal.initialize(
      appId: ' app_demo ',
      apiBaseUrl: 'https://airsignal.example.com/',
      platform: fake,
    );

    expect(fake.lastAppId, 'app_demo');
    expect(fake.lastApiBaseUrl, 'https://airsignal.example.com');
    expect(fake.calls, contains('initialize'));
    expect(Airsignal.isInitialized, isTrue);
    expect(Airsignal.pushSubscription.subscriberId, 'sub-1');
    expect(Airsignal.user.subscriberId, 'sub-1');
  });

  test('setExternalId/logout/permission/profile/tags/aliases delegate to native', () async {
    await Airsignal.initialize(
      appId: 'app_1',
      apiBaseUrl: 'https://airsignal.example.com',
      platform: fake,
    );

    await Airsignal.setExternalId('user_123');
    await Airsignal.user.setEmail('a@b.com');
    await Airsignal.user.setName('Ami');
    await Airsignal.user.setPhone('+8801');
    await Airsignal.user.addTags({'plan': 'pro'});
    await Airsignal.user.addTags(['vip', 'beta']);
    await Airsignal.user.addTag(key: 'tier', value: 'gold');
    await Airsignal.user.removeTags(keys: ['plan']);
    await Airsignal.user.addAlias(key: 'facebookId', value: '102938');
    await Airsignal.user.addAliases({'shopifyId': '55'});
    await Airsignal.user.removeAlias('facebookId');
    await Airsignal.notifications.requestPermission();
    await Airsignal.logout();

    expect(
      fake.calls,
      containsAll(<String>[
        'setExternalId:user_123',
        'setEmail:a@b.com',
        'setName:Ami',
        'setPhone:+8801',
        'addTagsMapped:plan',
        'addTagValues:vip,beta',
        'addTagsMapped:tier',
        'removeTags:keys=plan values=null',
        'addAlias:facebookId=102938',
        'addAliases:shopifyId=55',
        'removeAlias:facebookId',
        'requestPermission',
        'logout',
      ]),
    );
  });

  test('notification models prefer notifyNotificationId', () {
    final notification = AirsignalNotification.fromMap(<Object?, Object?>{
      'notifyNotificationId': 'nid-1',
      'notificationId': 'fcm-msg',
      'title': 'Hello',
      'body': 'World',
      'data': <Object?, Object?>{'orderId': '1043', 'launchUrl': 'https://x'},
    });
    expect(notification.notificationId, 'nid-1');
    expect(notification.launchUrl, 'https://x');
    expect(notification.additionalData['orderId'], '1043');
  });

  test('sdk version constant is semver-ish', () {
    expect(airsignalSdkVersion, matches(RegExp(r'^\d+\.\d+\.\d+')));
  });
}
