import 'package:airsignal_flutter/airsignal_flutter.dart';
import 'package:airsignal_flutter_example/branding.dart';
import 'package:airsignal_flutter_example/example_state.dart';
import 'package:material_ui/material_ui.dart';

class ExampleHome extends StatefulWidget {
  const ExampleHome({super.key});

  @override
  State<ExampleHome> createState() => _ExampleHomeState();
}

class _ExampleHomeState extends State<ExampleHome> {
  final TextEditingController externalIdController = TextEditingController(
    text: 'user_123',
  );
  final TextEditingController emailController = TextEditingController();
  final TextEditingController nameController = TextEditingController();
  final TextEditingController tagKeyController = TextEditingController(
    text: 'plan',
  );
  final TextEditingController tagValueController = TextEditingController(
    text: 'pro',
  );
  final TextEditingController tagPlainController = TextEditingController(
    text: 'vip',
  );
  final TextEditingController aliasKeyController = TextEditingController(
    text: 'facebookId',
  );
  final TextEditingController aliasValueController = TextEditingController();

  String statusMessage = 'Ready';
  bool busy = false;

  @override
  void dispose() {
    externalIdController.dispose();
    emailController.dispose();
    nameController.dispose();
    tagKeyController.dispose();
    tagValueController.dispose();
    tagPlainController.dispose();
    aliasKeyController.dispose();
    aliasValueController.dispose();
    super.dispose();
  }

  Future<void> runAction(String label, Future<void> Function() action) async {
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

  @override
  Widget build(BuildContext context) {
    final sub = Airsignal.pushSubscription;

    return Scaffold(
      appBar: const BrandAppBar(),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(16, 4, 16, 24),
        children: [
          Text(
            'SDK example',
            style: Theme.of(context).textTheme.titleMedium?.copyWith(
              fontWeight: FontWeight.w600,
              color: brandInk,
            ),
          ),
          const SizedBox(height: 2),
          const Text(
            'Push, identity, and click demo.',
            style: TextStyle(color: brandMuted, fontSize: 13),
          ),
          const SizedBox(height: 14),
          StatusCard(
            appId: demoAppId,
            subscriberId: sub.subscriberId ?? '—',
            optedIn: sub.optedIn,
            statusMessage: statusMessage,
          ),
          const SizedBox(height: 10),
          ValueListenableBuilder<AirsignalNotification?>(
            valueListenable: lastNotification,
            builder: (context, notification, _) {
              if (notification == null) return const SizedBox.shrink();
              return Padding(
                padding: const EdgeInsets.only(bottom: 10),
                child: OutlinedButton(
                  onPressed: () => showNotificationSheet(context, notification),
                  child: const Text('View last notification'),
                ),
              );
            },
          ),
          SectionCard(
            title: 'Push',
            child: Column(
              children: [
                SizedBox(
                  width: double.infinity,
                  child: FilledButton(
                    onPressed: busy
                        ? null
                        : () => runAction('requestPermission', () async {
                            await Airsignal.notifications.requestPermission(
                              true,
                            );
                            await Future<void>.delayed(
                              const Duration(seconds: 2),
                            );
                          }),
                    child: const Text('Request permission'),
                  ),
                ),
                const SizedBox(height: 8),
                CompactButtonRow(
                  children: [
                    OutlinedButton(
                      onPressed: busy
                          ? null
                          : () => runAction('optIn', Airsignal.optIn),
                      child: const Text('Opt in'),
                    ),
                    OutlinedButton(
                      onPressed: busy
                          ? null
                          : () => runAction('optOut', Airsignal.optOut),
                      child: const Text('Opt out'),
                    ),
                  ],
                ),
                const SizedBox(height: 8),
                SizedBox(
                  width: double.infinity,
                  child: OutlinedButton(
                    onPressed: busy
                        ? null
                        : () => runAction(
                            'refresh',
                            Airsignal.refreshPushSubscription,
                          ),
                    child: const Text('Refresh subscription'),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: 10),
          SectionCard(
            title: 'Identity',
            child: Column(
              children: [
                TextField(
                  controller: externalIdController,
                  decoration: const InputDecoration(labelText: 'externalId'),
                ),
                const SizedBox(height: 8),
                CompactButtonRow(
                  children: [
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
              ],
            ),
          ),
          const SizedBox(height: 10),
          SectionCard(
            title: 'Profile',
            child: Column(
              children: [
                TextField(
                  controller: emailController,
                  keyboardType: TextInputType.emailAddress,
                  decoration: const InputDecoration(labelText: 'email'),
                ),
                const SizedBox(height: 8),
                TextField(
                  controller: nameController,
                  decoration: const InputDecoration(labelText: 'name'),
                ),
                const SizedBox(height: 8),
                SizedBox(
                  width: double.infinity,
                  child: FilledButton(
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
                ),
              ],
            ),
          ),
          const SizedBox(height: 10),
          SectionCard(
            title: 'Tags',
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Text(
                  'Key → value',
                  style: TextStyle(color: brandMuted, fontSize: 12),
                ),
                const SizedBox(height: 6),
                CompactButtonRow(
                  children: [
                    TextField(
                      controller: tagKeyController,
                      decoration: const InputDecoration(labelText: 'key'),
                    ),
                    TextField(
                      controller: tagValueController,
                      decoration: const InputDecoration(labelText: 'value'),
                    ),
                  ],
                ),
                const SizedBox(height: 8),
                CompactButtonRow(
                  children: [
                    FilledButton(
                      onPressed: busy
                          ? null
                          : () => runAction('addTag', () async {
                              final key = tagKeyController.text.trim();
                              final value = tagValueController.text.trim();
                              if (key.isEmpty || value.isEmpty) {
                                throw ArgumentError('key and value required');
                              }
                              await Airsignal.user.addTags({key: value});
                            }),
                      child: const Text('Add'),
                    ),
                    OutlinedButton(
                      onPressed: busy
                          ? null
                          : () => runAction('removeTag', () async {
                              final key = tagKeyController.text.trim();
                              if (key.isEmpty) {
                                throw ArgumentError('key required');
                              }
                              await Airsignal.user.removeTags(keys: [key]);
                            }),
                      child: const Text('Delete'),
                    ),
                  ],
                ),
                const SizedBox(height: 12),
                const Text(
                  'Value-only',
                  style: TextStyle(color: brandMuted, fontSize: 12),
                ),
                const SizedBox(height: 6),
                TextField(
                  controller: tagPlainController,
                  decoration: const InputDecoration(labelText: 'tag'),
                ),
                const SizedBox(height: 8),
                CompactButtonRow(
                  children: [
                    FilledButton(
                      onPressed: busy
                          ? null
                          : () => runAction('addPlainTag', () async {
                              final value = tagPlainController.text.trim();
                              if (value.isEmpty) {
                                throw ArgumentError('tag required');
                              }
                              await Airsignal.user.addTags([value]);
                            }),
                      child: const Text('Add'),
                    ),
                    OutlinedButton(
                      onPressed: busy
                          ? null
                          : () => runAction('removePlainTag', () async {
                              final value = tagPlainController.text.trim();
                              if (value.isEmpty) {
                                throw ArgumentError('tag required');
                              }
                              await Airsignal.user.removeTags(values: [value]);
                            }),
                      child: const Text('Delete'),
                    ),
                  ],
                ),
              ],
            ),
          ),
          const SizedBox(height: 10),
          SectionCard(
            title: 'Aliases',
            child: Column(
              children: [
                CompactButtonRow(
                  children: [
                    TextField(
                      controller: aliasKeyController,
                      decoration: const InputDecoration(labelText: 'key'),
                    ),
                    TextField(
                      controller: aliasValueController,
                      decoration: const InputDecoration(labelText: 'value'),
                    ),
                  ],
                ),
                const SizedBox(height: 8),
                CompactButtonRow(
                  children: [
                    FilledButton(
                      onPressed: busy
                          ? null
                          : () => runAction('addAlias', () async {
                              final key = aliasKeyController.text.trim();
                              final value = aliasValueController.text.trim();
                              if (key.isEmpty || value.isEmpty) {
                                throw ArgumentError('key and value required');
                              }
                              await Airsignal.user.addAliases({key: value});
                            }),
                      child: const Text('Add'),
                    ),
                    OutlinedButton(
                      onPressed: busy
                          ? null
                          : () => runAction('removeAlias', () async {
                              final key = aliasKeyController.text.trim();
                              if (key.isEmpty) {
                                throw ArgumentError('key required');
                              }
                              await Airsignal.user.removeAlias(key);
                            }),
                      child: const Text('Delete'),
                    ),
                  ],
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
