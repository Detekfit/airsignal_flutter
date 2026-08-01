import 'package:airsignal_flutter/airsignal_flutter.dart';
import 'package:flutter/material.dart';
import 'package:flutter_dotenv/flutter_dotenv.dart';

/// Latest notification open / foreground payload for the example UI.
final ValueNotifier<AirsignalNotification?> lastNotification =
    ValueNotifier<AirsignalNotification?>(null);

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();

  await dotenv.load(fileName: '.env.example');

  final appId = dotenv.env['AIRSIGNAL_APP_ID']?.trim() ?? '';

  if (appId.isEmpty || appId.contains('your_id')) {
    throw StateError(
      'Set AIRSIGNAL_APP_ID in example/.env.example '
      '(public appId only — never nsk_ keys).',
    );
  }

  Airsignal.debug.setLogLevel(AirsignalLogLevel.info);

  // Register listeners BEFORE initialize so cold-start opens are delivered.
  Airsignal.notifications.addClickListener((event) {
    lastNotification.value = event.notification;
    debugPrint(
      'Airsignal click: title=${event.notification.title} '
      'launchUrl=${event.notification.launchUrl} '
      'data=${event.notification.additionalData}',
    );
  });

  Airsignal.notifications.addForegroundWillDisplayListener((event) {
    lastNotification.value = event.notification;
    debugPrint('Airsignal foreground: ${event.notification.body}');
  });

  await Airsignal.initialize(appId: appId);

  runApp(AirsignalExampleApp(appId: appId));
}

class AirsignalExampleApp extends StatelessWidget {
  const AirsignalExampleApp({super.key, required this.appId});

  final String appId;

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Airsignal Flutter Example',
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: const Color(0xFF0F766E)),
        useMaterial3: true,
      ),
      home: HomePage(appId: appId),
    );
  }
}

class HomePage extends StatefulWidget {
  const HomePage({super.key, required this.appId});

  final String appId;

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

  void _showNotificationSheet(AirsignalNotification notification) {
    showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      showDragHandle: true,
      builder: (context) {
        return DraggableScrollableSheet(
          expand: false,
          initialChildSize: 0.55,
          minChildSize: 0.35,
          maxChildSize: 0.92,
          builder: (context, scrollController) {
            return _NotificationDataSheet(
              notification: notification,
              scrollController: scrollController,
            );
          },
        );
      },
    );
  }

  @override
  Widget build(BuildContext context) {
    final sub = Airsignal.pushSubscription;
    final theme = Theme.of(context);
    return Scaffold(
      appBar: AppBar(title: const Text('Airsignal Flutter')),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          Text('Airsignal example', style: theme.textTheme.titleLarge),
          const SizedBox(height: 8),
          Text('appId: ${widget.appId}'),
          Text('subscriberId: ${sub.subscriberId ?? '—'}'),
          Text(
            'push token: ${sub.token == null || sub.token!.isEmpty ? '— (missing — sync push in Airsignal Settings, then Request permission)' : '${sub.token!.substring(0, 16)}…'}',
          ),
          Text('optedIn: ${sub.optedIn}'),
          const SizedBox(height: 16),
          Text(_status),
          const SizedBox(height: 12),
          ValueListenableBuilder<AirsignalNotification?>(
            valueListenable: lastNotification,
            builder: (context, notification, _) {
              if (notification == null) {
                return const SizedBox.shrink();
              }
              return FilledButton.icon(
                onPressed: () => _showNotificationSheet(notification),
                icon: const Icon(Icons.notifications_active_outlined),
                label: const Text('View notification data'),
              );
            },
          ),
          const SizedBox(height: 16),
          FilledButton(
            onPressed: () => _run('requestPermission', () async {
              await Airsignal.notifications.requestPermission(true);
              await Future<void>.delayed(const Duration(seconds: 2));
            }),
            child: const Text('1. Request permission'),
          ),
          const SizedBox(height: 12),
          TextField(
            controller: _externalIdController,
            decoration: const InputDecoration(
              labelText: 'externalId',
              border: OutlineInputBorder(),
            ),
          ),
          const SizedBox(height: 8),
          FilledButton.tonal(
            onPressed: () => _run('login', () async {
              await Airsignal.login(_externalIdController.text);
              await Future<void>.delayed(const Duration(seconds: 2));
            }),
            child: const Text('2. login (switch user context)'),
          ),
          const SizedBox(height: 8),
          OutlinedButton(
            onPressed: () => _run('logout', () async {
              await Airsignal.logout();
              await Future<void>.delayed(const Duration(seconds: 1));
            }),
            child: const Text('logout (anonymous device user)'),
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
            decoration: const InputDecoration(
              labelText: 'email',
              border: OutlineInputBorder(),
            ),
          ),
          const SizedBox(height: 8),
          TextField(
            controller: _nameController,
            decoration: const InputDecoration(
              labelText: 'name',
              border: OutlineInputBorder(),
            ),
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
          OutlinedButton(
            onPressed: () => _run('refresh', () async {
              await Airsignal.refreshPushSubscription();
            }),
            child: const Text('Refresh subscription'),
          ),
        ],
      ),
    );
  }
}

class _NotificationDataSheet extends StatelessWidget {
  const _NotificationDataSheet({
    required this.notification,
    required this.scrollController,
  });

  final AirsignalNotification notification;
  final ScrollController scrollController;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final rows = <MapEntry<String, String>>[
      MapEntry('title', notification.title ?? '—'),
      MapEntry('body', notification.body ?? '—'),
      MapEntry('launchUrl', notification.launchUrl ?? '—'),
      MapEntry('imageUrl', notification.imageUrl ?? '—'),
      MapEntry('actionId', notification.actionId ?? '—'),
    ];

    final additional = notification.additionalData.entries.toList()
      ..sort((a, b) => a.key.compareTo(b.key));

    return ListView(
      controller: scrollController,
      padding: const EdgeInsets.fromLTRB(16, 0, 16, 24),
      children: [
        Text('Notification data', style: theme.textTheme.titleLarge),
        const SizedBox(height: 12),
        Text('Fields', style: theme.textTheme.titleSmall),
        const SizedBox(height: 8),
        _KeyValueTable(rows: rows),
        const SizedBox(height: 20),
        Text('Additional data', style: theme.textTheme.titleSmall),
        const SizedBox(height: 8),
        if (additional.isEmpty)
          Text('No additional data', style: theme.textTheme.bodyMedium)
        else
          _KeyValueTable(
            rows: [
              for (final e in additional)
                MapEntry(e.key, e.value?.toString() ?? '—'),
            ],
          ),
      ],
    );
  }
}

class _KeyValueTable extends StatelessWidget {
  const _KeyValueTable({required this.rows});

  final List<MapEntry<String, String>> rows;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final border = TableBorder.all(
      color: theme.colorScheme.outlineVariant,
      width: 1,
    );

    return Table(
      border: border,
      columnWidths: const {0: FlexColumnWidth(1.1), 1: FlexColumnWidth(2)},
      children: [
        TableRow(
          decoration: BoxDecoration(
            color: theme.colorScheme.surfaceContainerHighest,
          ),
          children: [
            _cell('key', theme.textTheme.labelLarge),
            _cell('value', theme.textTheme.labelLarge),
          ],
        ),
        for (final row in rows)
          TableRow(
            children: [
              _cell(row.key, theme.textTheme.bodyMedium),
              _cell(row.value, theme.textTheme.bodyMedium),
            ],
          ),
      ],
    );
  }

  Widget _cell(String text, TextStyle? style) {
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
      child: SelectableText(text, style: style),
    );
  }
}
