import 'package:flutter_test/flutter_test.dart';
import 'package:integration_test/integration_test.dart';

import 'package:airsignal_flutter_example/main.dart' as app;

void main() {
  IntegrationTestWidgetsFlutterBinding.ensureInitialized();

  testWidgets('example app boots', (tester) async {
    app.main();
    await tester.pumpAndSettle();
    expect(find.textContaining('Self-hosted Airsignal'), findsOneWidget);
  });
}
