import 'package:airsignal_flutter/airsignal_flutter.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

const String demoAppId = 'app_76b31109f62fea5c1fdecb0b1c1899de';
const Color brandGreen = Color(0xFF26FF80);
const Color brandInk = Color(0xFF0B1220);
const Color brandSurface = Color(0xFF121A2B);

final ValueNotifier<AirsignalNotification?> lastNotification =
    ValueNotifier<AirsignalNotification?>(null);

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  SystemChrome.setSystemUIOverlayStyle(
    const SystemUiOverlayStyle(
      statusBarColor: Colors.transparent,
      statusBarIconBrightness: Brightness.light,
    ),
  );

  Airsignal.debug.setLogLevel(AirsignalLogLevel.warn);

  Airsignal.notifications.addClickListener((event) {
    lastNotification.value = event.notification;
  });

  Airsignal.notifications.addForegroundWillDisplayListener((event) {
    lastNotification.value = event.notification;
  });

  await Airsignal.initialize(appId: demoAppId);
  runApp(const AirsignalExampleApp());
}

class AirsignalExampleApp extends StatelessWidget {
  const AirsignalExampleApp({super.key});

  @override
  Widget build(BuildContext context) {
    final base = ColorScheme.fromSeed(
      seedColor: brandGreen,
      brightness: Brightness.dark,
    );

    return MaterialApp(
      title: 'Airsignal',
      debugShowCheckedModeBanner: false,
      theme: ThemeData(
        useMaterial3: true,
        brightness: Brightness.dark,
        scaffoldBackgroundColor: brandInk,
        colorScheme: base.copyWith(
          primary: brandGreen,
          onPrimary: brandInk,
          surface: brandSurface,
          onSurface: Colors.white,
          outlineVariant: const Color(0xFF2A3548),
        ),
        appBarTheme: const AppBarTheme(
          backgroundColor: brandInk,
          foregroundColor: Colors.white,
          elevation: 0,
          centerTitle: false,
        ),
        inputDecorationTheme: InputDecorationTheme(
          filled: true,
          fillColor: brandSurface,
          border: OutlineInputBorder(borderRadius: BorderRadius.circular(12)),
          enabledBorder: OutlineInputBorder(
            borderRadius: BorderRadius.circular(12),
            borderSide: const BorderSide(color: Color(0xFF2A3548)),
          ),
          focusedBorder: OutlineInputBorder(
            borderRadius: BorderRadius.circular(12),
            borderSide: const BorderSide(color: brandGreen, width: 1.4),
          ),
          labelStyle: const TextStyle(color: Color(0xFF9AA6B2)),
        ),
        filledButtonTheme: FilledButtonThemeData(
          style: FilledButton.styleFrom(
            backgroundColor: brandGreen,
            foregroundColor: brandInk,
            minimumSize: const Size.fromHeight(48),
            shape: RoundedRectangleBorder(
              borderRadius: BorderRadius.circular(12),
            ),
            textStyle: const TextStyle(fontWeight: FontWeight.w700),
          ),
        ),
        outlinedButtonTheme: OutlinedButtonThemeData(
          style: OutlinedButton.styleFrom(
            foregroundColor: Colors.white,
            minimumSize: const Size.fromHeight(48),
            side: const BorderSide(color: Color(0xFF2A3548)),
            shape: RoundedRectangleBorder(
              borderRadius: BorderRadius.circular(12),
            ),
          ),
        ),
      ),
      home: const HomePage(),
    );
  }
}

class HomePage extends StatefulWidget {
  const HomePage({super.key});

  @override
  State<HomePage> createState() => _HomePageState();
}

class _HomePageState extends State<HomePage> {
  final TextEditingController externalIdController =
      TextEditingController(text: 'user_123');
  final TextEditingController emailController = TextEditingController();
  final TextEditingController nameController = TextEditingController();

  String statusMessage = 'Ready';
  bool busy = false;

  @override
  void dispose() {
    externalIdController.dispose();
    emailController.dispose();
    nameController.dispose();
    super.dispose();
  }

  Future<void> runAction(
    String label,
    Future<void> Function() action,
  ) async {
    if (busy) return;
    setState(() {
      busy = true;
      statusMessage = '$label…';
    });
    try {
      await action();
      final sub = Airsignal.pushSubscription;
      setState(() {
        statusMessage =
            '$label OK · subscriberId=${sub.subscriberId ?? 'none'} · '
            'optedIn=${sub.optedIn}';
      });
    } catch (error) {
      setState(() => statusMessage = '$label failed: $error');
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  void openNotificationSheet(AirsignalNotification notification) {
    showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      backgroundColor: brandSurface,
      showDragHandle: true,
      builder: (context) {
        return DraggableScrollableSheet(
          expand: false,
          initialChildSize: 0.55,
          minChildSize: 0.35,
          maxChildSize: 0.92,
          builder: (context, scrollController) {
            return NotificationDataSheet(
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
    final token = sub.token;
    final tokenPreview = (token == null || token.isEmpty)
        ? '—'
        : '${token.substring(0, token.length.clamp(0, 16))}…';

    return Scaffold(
      appBar: AppBar(
        titleSpacing: 16,
        title: Row(
          children: [
            ClipRRect(
              borderRadius: BorderRadius.circular(8),
              child: Image.asset(
                'assets/logo.png',
                width: 32,
                height: 32,
                fit: BoxFit.cover,
              ),
            ),
            const SizedBox(width: 12),
            const Text(
              'Airsignal',
              style: TextStyle(fontWeight: FontWeight.w700, letterSpacing: 0.2),
            ),
          ],
        ),
      ),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(16, 8, 16, 32),
        children: [
          Text(
            'Flutter SDK example',
            style: Theme.of(context).textTheme.headlineSmall?.copyWith(
                  fontWeight: FontWeight.w700,
                ),
          ),
          const SizedBox(height: 6),
          Text(
            'Minimal production-style demo for push, identity, and clicks.',
            style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                  color: const Color(0xFF9AA6B2),
                ),
          ),
          const SizedBox(height: 20),
          StatusCard(
            appId: demoAppId,
            subscriberId: sub.subscriberId ?? '—',
            tokenPreview: tokenPreview,
            optedIn: sub.optedIn,
            statusMessage: statusMessage,
          ),
          const SizedBox(height: 12),
          ValueListenableBuilder<AirsignalNotification?>(
            valueListenable: lastNotification,
            builder: (context, notification, _) {
              if (notification == null) return const SizedBox.shrink();
              return Padding(
                padding: const EdgeInsets.only(bottom: 12),
                child: FilledButton.tonalIcon(
                  onPressed: () => openNotificationSheet(notification),
                  icon: const Icon(Icons.notifications_active_outlined),
                  label: const Text('View last notification'),
                  style: FilledButton.styleFrom(
                    backgroundColor: brandGreen.withValues(alpha: 0.16),
                    foregroundColor: brandGreen,
                    minimumSize: const Size.fromHeight(48),
                  ),
                ),
              );
            },
          ),
          SectionCard(
            title: 'Push',
            child: Column(
              children: [
                FilledButton(
                  onPressed: busy
                      ? null
                      : () => runAction('requestPermission', () async {
                            await Airsignal.notifications
                                .requestPermission(true);
                            await Future<void>.delayed(
                              const Duration(seconds: 2),
                            );
                          }),
                  child: const Text('Request permission'),
                ),
                const SizedBox(height: 10),
                Row(
                  children: [
                    Expanded(
                      child: OutlinedButton(
                        onPressed: busy
                            ? null
                            : () => runAction('optIn', Airsignal.optIn),
                        child: const Text('Opt in'),
                      ),
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: OutlinedButton(
                        onPressed: busy
                            ? null
                            : () => runAction('optOut', Airsignal.optOut),
                        child: const Text('Opt out'),
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 10),
                OutlinedButton(
                  onPressed: busy
                      ? null
                      : () => runAction(
                            'refresh',
                            Airsignal.refreshPushSubscription,
                          ),
                  child: const Text('Refresh subscription'),
                ),
              ],
            ),
          ),
          const SizedBox(height: 12),
          SectionCard(
            title: 'Identity',
            child: Column(
              children: [
                TextField(
                  controller: externalIdController,
                  decoration: const InputDecoration(labelText: 'externalId'),
                ),
                const SizedBox(height: 10),
                FilledButton(
                  onPressed: busy
                      ? null
                      : () => runAction('login', () async {
                            await Airsignal.login(externalIdController.text);
                            await Future<void>.delayed(
                              const Duration(seconds: 2),
                            );
                          }),
                  child: const Text('Login'),
                ),
                const SizedBox(height: 10),
                OutlinedButton(
                  onPressed: busy
                      ? null
                      : () => runAction('logout', () async {
                            await Airsignal.logout();
                            await Future<void>.delayed(
                              const Duration(seconds: 1),
                            );
                          }),
                  child: const Text('Logout'),
                ),
              ],
            ),
          ),
          const SizedBox(height: 12),
          SectionCard(
            title: 'Profile',
            child: Column(
              children: [
                TextField(
                  controller: emailController,
                  keyboardType: TextInputType.emailAddress,
                  decoration: const InputDecoration(labelText: 'email'),
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: nameController,
                  decoration: const InputDecoration(labelText: 'name'),
                ),
                const SizedBox(height: 10),
                FilledButton(
                  onPressed: busy
                      ? null
                      : () => runAction('saveProfile', () async {
                            final email = emailController.text.trim();
                            final name = nameController.text.trim();
                            if (email.isNotEmpty) {
                              await Airsignal.user.setEmail(email);
                            }
                            if (name.isNotEmpty) {
                              await Airsignal.user.setName(name);
                            }
                          }),
                  child: const Text('Save profile'),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class StatusCard extends StatelessWidget {
  const StatusCard({
    super.key,
    required this.appId,
    required this.subscriberId,
    required this.tokenPreview,
    required this.optedIn,
    required this.statusMessage,
  });

  final String appId;
  final String subscriberId;
  final String tokenPreview;
  final bool optedIn;
  final String statusMessage;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: brandSurface,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: const Color(0xFF2A3548)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                width: 8,
                height: 8,
                decoration: const BoxDecoration(
                  color: brandGreen,
                  shape: BoxShape.circle,
                ),
              ),
              const SizedBox(width: 8),
              Text(
                'Session',
                style: Theme.of(context).textTheme.titleSmall?.copyWith(
                      color: brandGreen,
                      fontWeight: FontWeight.w700,
                    ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          InfoRow(label: 'appId', value: appId),
          InfoRow(label: 'subscriberId', value: subscriberId),
          InfoRow(label: 'pushToken', value: tokenPreview),
          InfoRow(label: 'optedIn', value: optedIn.toString()),
          const SizedBox(height: 10),
          Text(
            statusMessage,
            style: Theme.of(context).textTheme.bodySmall?.copyWith(
                  color: const Color(0xFF9AA6B2),
                ),
          ),
        ],
      ),
    );
  }
}

class SectionCard extends StatelessWidget {
  const SectionCard({super.key, required this.title, required this.child});

  final String title;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: brandSurface,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: const Color(0xFF2A3548)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            title,
            style: Theme.of(context).textTheme.titleMedium?.copyWith(
                  fontWeight: FontWeight.w700,
                ),
          ),
          const SizedBox(height: 14),
          child,
        ],
      ),
    );
  }
}

class InfoRow extends StatelessWidget {
  const InfoRow({super.key, required this.label, required this.value});

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 6),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SizedBox(
            width: 108,
            child: Text(
              label,
              style: const TextStyle(
                color: Color(0xFF9AA6B2),
                fontWeight: FontWeight.w500,
              ),
            ),
          ),
          Expanded(
            child: SelectableText(
              value,
              style: const TextStyle(fontWeight: FontWeight.w600),
            ),
          ),
        ],
      ),
    );
  }
}

class NotificationDataSheet extends StatelessWidget {
  const NotificationDataSheet({
    super.key,
    required this.notification,
    required this.scrollController,
  });

  final AirsignalNotification notification;
  final ScrollController scrollController;

  @override
  Widget build(BuildContext context) {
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
        Text(
          'Notification data',
          style: Theme.of(context).textTheme.titleLarge?.copyWith(
                fontWeight: FontWeight.w700,
              ),
        ),
        const SizedBox(height: 16),
        KeyValueTable(rows: rows),
        const SizedBox(height: 20),
        Text(
          'Additional data',
          style: Theme.of(context).textTheme.titleSmall?.copyWith(
                fontWeight: FontWeight.w700,
              ),
        ),
        const SizedBox(height: 8),
        if (additional.isEmpty)
          const Text(
            'No additional data',
            style: TextStyle(color: Color(0xFF9AA6B2)),
          )
        else
          KeyValueTable(
            rows: [
              for (final entry in additional)
                MapEntry(entry.key, entry.value?.toString() ?? '—'),
            ],
          ),
      ],
    );
  }
}

class KeyValueTable extends StatelessWidget {
  const KeyValueTable({super.key, required this.rows});

  final List<MapEntry<String, String>> rows;

  @override
  Widget build(BuildContext context) {
    final border = TableBorder.all(
      color: const Color(0xFF2A3548),
      width: 1,
    );

    return Table(
      border: border,
      columnWidths: const {0: FlexColumnWidth(1.1), 1: FlexColumnWidth(2)},
      children: [
        TableRow(
          decoration: BoxDecoration(color: brandGreen.withValues(alpha: 0.12)),
          children: [
            cell('key', bold: true),
            cell('value', bold: true),
          ],
        ),
        for (final row in rows)
          TableRow(
            children: [
              cell(row.key),
              cell(row.value),
            ],
          ),
      ],
    );
  }

  Widget cell(String text, {bool bold = false}) {
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
      child: SelectableText(
        text,
        style: TextStyle(
          fontWeight: bold ? FontWeight.w700 : FontWeight.w500,
          color: bold ? brandGreen : Colors.white,
        ),
      ),
    );
  }
}
