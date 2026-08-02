import 'package:airsignal_flutter_example/branding.dart';
import 'package:airsignal_flutter_example/example_home.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  testWidgets('renders Airsignal example home', (tester) async {
    await tester.pumpWidget(const AirsignalExampleApp(home: ExampleHome()));
    expect(find.text('Airsignal'), findsWidgets);
    expect(find.text('Request permission'), findsOneWidget);
  });
}
