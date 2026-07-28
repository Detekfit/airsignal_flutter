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
  Future<void> addAliases(Map<String, String> aliases) async =>
      calls.add(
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
      () => Airsignal.user.setExternalId('user'),
      throwsA(isA<AirsignalNotInitializedException>()),
    );
  });

  test('initialize requires appId only', () async {
    await expectLater(
      Airsignal.initialize(appId: ''),
      throwsArgumentError,
    );
    expect(fake.calls, isEmpty);
  });

  test('initialize defaults apiDomain to api.airsignal.dev', () async {
    await Airsignal.initialize(appId: ' app_demo ', platform: fake);

    expect(fake.lastAppId, 'app_demo');
    expect(fake.lastApiBaseUrl, 'https://api.airsignal.dev');
    expect(Airsignal.apiDomain, 'api.airsignal.dev');
    expect(Airsignal.apiBaseUrl, 'https://api.airsignal.dev');
    expect(Airsignal.isInitialized, isTrue);
    expect(Airsignal.pushSubscription.subscriberId, 'sub-1');
  });

  test('initialize uses custom apiDomain host or full URL', () async {
    await Airsignal.initialize(
      appId: 'app_1',
      apiDomain: 'api.example.com/',
      platform: fake,
    );
    expect(fake.lastApiBaseUrl, 'https://api.example.com');
    expect(Airsignal.apiDomain, 'api.example.com');

    await Airsignal.resetForTest(platform: fake);
    await Airsignal.initialize(
      appId: 'app_1',
      apiDomain: 'http://10.0.2.2:3001',
      platform: fake,
    );
    expect(fake.lastApiBaseUrl, 'http://10.0.2.2:3001');
    expect(Airsignal.apiDomain, '10.0.2.2');
  });

  test('user APIs and optOut/optIn delegate to native (single path each)', () async {
    await Airsignal.initialize(appId: 'app_1', platform: fake);

    await Airsignal.user.setExternalId('user_123');
    await Airsignal.user.setEmail('a@b.com');
    await Airsignal.user.setName('Ami');
    await Airsignal.user.setPhone('+8801');
    await Airsignal.user.addTags({'plan': 'pro'});
    await Airsignal.user.addTags(['vip', 'beta']);
    await Airsignal.user.removeTags(keys: ['plan']);
    await Airsignal.user.addAliases({'facebookId': '102938', 'shopifyId': '55'});
    await Airsignal.user.removeAlias('facebookId');
    await Airsignal.notifications.requestPermission();
    await Airsignal.optOut();
    await Airsignal.optIn();

    expect(
      fake.calls,
      containsAll(<String>[
        'setExternalId:user_123',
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
