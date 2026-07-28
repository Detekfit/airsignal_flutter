import 'package:flutter/material.dart';
import 'package:flutter_dotenv/flutter_dotenv.dart';
import 'package:airsignal_flutter/airsignal_flutter.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();

  // Only `.env.example` is a Flutter asset (`.env` is gitignored and must not
  // be listed in pubspec assets — CI would fail with asset_does_not_exist).
  await dotenv.load(fileName: '.env.example');

  final appId = dotenv.env['AIRSIGNAL_APP_ID']?.trim() ?? '';
  final apiBaseUrl = dotenv.env['AIRSIGNAL_API_BASE_URL']?.trim() ?? '';

  if (appId.isEmpty || appId.contains('your_id') || apiBaseUrl.isEmpty || apiBaseUrl.contains('airsignal.example.com')) {
    throw StateError(
      'Edit example/.env.example (or CI secrets) and set AIRSIGNAL_APP_ID + '
      'AIRSIGNAL_API_BASE_URL (public appId only — never nsk_ keys).',
    );
  }

  Airsignal.debug.setLogLevel(AirsignalLogLevel.info);

  // Register listeners BEFORE initialize so cold-start opens are delivered.
  Airsignal.notifications.addClickListener((event) {
    debugPrint('Airsignal click: ${event.notification.title} data=${event.notification.additionalData}');
  });

  Airsignal.notifications.addForegroundWillDisplayListener((event) {
    debugPrint('Airsignal foreground: ${event.notification.body}');
  });

  await Airsignal.initialize(appId: appId, apiBaseUrl: apiBaseUrl);

  runApp(AirsignalExampleApp(appId: appId, apiBaseUrl: apiBaseUrl));
}

class AirsignalExampleApp extends StatelessWidget {
  const AirsignalExampleApp({super.key, required this.appId, required this.apiBaseUrl});

  final String appId;
  final String apiBaseUrl;

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Airsignal Flutter Example',
      theme: ThemeData(colorScheme: ColorScheme.fromSeed(seedColor: const Color(0xFF0F766E)), useMaterial3: true),
      home: HomePage(appId: appId, apiBaseUrl: apiBaseUrl),
    );
  }
}

class HomePage extends StatefulWidget {
  const HomePage({super.key, required this.appId, required this.apiBaseUrl});

  final String appId;
  final String apiBaseUrl;

  @override
  State<HomePage> createState() => _HomePageState();
}

class _HomePageState extends State<HomePage> {
  final _externalIdController = TextEditingController(text: 'user_123');
  final _emailController = TextEditingController();
  final _nameController = TextEditingController();
  String _status = 'Ready';

  @override
  void dispose() {
    _externalIdController.dispose();
    _emailController.dispose();
    _nameController.dispose();
    super.dispose();
  }

  Future<void> _run(String label, Future<void> Function() action) async {
    setState(() => _status = '$label…');
    try {
      await action();
      final sub = Airsignal.pushSubscription;
      setState(() {
        _status =
            '$label OK — subscriberId=${sub.subscriberId ?? 'none'} '
            'optedIn=${sub.optedIn}';
      });
    } catch (e) {
      setState(() => _status = '$label failed: $e');
    }
  }

  @override
  Widget build(BuildContext context) {
    final sub = Airsignal.pushSubscription;
    return Scaffold(
      appBar: AppBar(title: const Text('Airsignal Flutter')),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          Text('Self-hosted Airsignal example', style: Theme.of(context).textTheme.titleLarge),
          const SizedBox(height: 8),
          Text('apiBaseUrl: ${widget.apiBaseUrl}'),
          Text('appId: ${widget.appId}'),
          Text('subscriberId: ${sub.subscriberId ?? '—'}'),
          Text('push token: ${sub.token == null || sub.token!.isEmpty ? '— (missing — Sync FCM in Airsignal Settings, then Request permission)' : '${sub.token!.substring(0, 16)}…'}'),
          Text('optedIn: ${sub.optedIn}'),
          const SizedBox(height: 16),
          Text(_status),
          const SizedBox(height: 16),
          FilledButton(
            onPressed: () => _run('requestPermission', () async {
              await Airsignal.notifications.requestPermission(true);
              await Future<void>.delayed(const Duration(seconds: 2));
            }),
            child: const Text('1. Request permission (gets FCM token)'),
          ),
          const SizedBox(height: 12),
          TextField(
            controller: _externalIdController,
            decoration: const InputDecoration(labelText: 'externalId', border: OutlineInputBorder()),
          ),
          const SizedBox(height: 8),
          FilledButton.tonal(
            onPressed: () => _run('setExternalId', () async {
              await Airsignal.user.setExternalId(_externalIdController.text);
              await Future<void>.delayed(const Duration(seconds: 2));
            }),
            child: const Text('2. setExternalId (link identity)'),
          ),
          const SizedBox(height: 8),
          OutlinedButton(
            onPressed: () => _run('optOut', Airsignal.optOut),
            child: const Text('optOut (push soft-unsubscribe)'),
          ),
          const SizedBox(height: 8),
          OutlinedButton(
            onPressed: () => _run('optIn', Airsignal.optIn),
            child: const Text('optIn'),
          ),
          const SizedBox(height: 16),
          TextField(
            controller: _emailController,
            decoration: const InputDecoration(labelText: 'email', border: OutlineInputBorder()),
          ),
          const SizedBox(height: 8),
          TextField(
            controller: _nameController,
            decoration: const InputDecoration(labelText: 'name', border: OutlineInputBorder()),
          ),
          const SizedBox(height: 8),
          FilledButton.tonal(
            onPressed: () => _run('set profile', () async {
              if (_emailController.text.trim().isNotEmpty) {
                await Airsignal.user.setEmail(_emailController.text);
              }
              if (_nameController.text.trim().isNotEmpty) {
                await Airsignal.user.setName(_nameController.text);
              }
            }),
            child: const Text('Save profile'),
          ),
          const SizedBox(height: 8),
          OutlinedButton(onPressed: () => _run('refresh', () async {
            await Airsignal.refreshPushSubscription();
          }), child: const Text('Refresh subscription')),
        ],
      ),
    );
  }
}
