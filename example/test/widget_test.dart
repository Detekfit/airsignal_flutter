import 'package:flutter_test/flutter_test.dart';
import 'package:airsignal_flutter_example/main.dart';

void main() {
  testWidgets('renders Airsignal example home', (tester) async {
    await tester.pumpWidget(
      const AirsignalExampleApp(
        appId: 'app_test',
        apiBaseUrl: 'https://airsignal.example.com',
      ),
    );
    expect(find.text('Airsignal Flutter'), findsOneWidget);
    expect(find.text('1. Request permission (gets FCM token)'), findsOneWidget);
  });
}
