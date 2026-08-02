import 'package:airsignal_flutter_example/main.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  testWidgets('renders Airsignal example home', (tester) async {
    await tester.pumpWidget(const AirsignalExampleApp());
    expect(find.text('Airsignal'), findsWidgets);
    expect(find.text('Request permission'), findsOneWidget);
  });
}
