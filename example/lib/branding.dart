import 'package:airsignal_flutter/airsignal_flutter.dart';
import 'package:material_ui/material_ui.dart';
import 'package:flutter/services.dart';

const Color brandGreen = Color(0xFF1DBF63);
const Color brandInk = Color(0xFF111827);
const Color brandBg = Color(0xFFF7F8FA);
const Color brandSurface = Color(0xFFFFFFFF);
const Color brandMuted = Color(0xFF6B7280);
const Color brandBorder = Color(0xFFE5E7EB);
const double brandRadius = 8;
const double brandControlHeight = 48;

void applyBrandSystemUi() {
  SystemChrome.setSystemUIOverlayStyle(
    const SystemUiOverlayStyle(
      statusBarColor: Colors.transparent,
      statusBarIconBrightness: Brightness.dark,
    ),
  );
}

ButtonStyle _compactFilled() {
  return FilledButton.styleFrom(
    backgroundColor: brandGreen,
    foregroundColor: Colors.white,
    minimumSize: const Size(0, brandControlHeight),
    maximumSize: const Size(double.infinity, brandControlHeight),
    padding: const EdgeInsets.symmetric(horizontal: 12),
    tapTargetSize: MaterialTapTargetSize.shrinkWrap,
    visualDensity: VisualDensity.compact,
    shape: RoundedRectangleBorder(
      borderRadius: BorderRadius.circular(brandRadius),
    ),
    textStyle: const TextStyle(
      fontSize: 14,
      fontWeight: FontWeight.w600,
      height: 1.1,
    ),
  );
}

ButtonStyle _compactOutlined() {
  return OutlinedButton.styleFrom(
    foregroundColor: brandInk,
    minimumSize: const Size(0, brandControlHeight),
    maximumSize: const Size(double.infinity, brandControlHeight),
    padding: const EdgeInsets.symmetric(horizontal: 12),
    tapTargetSize: MaterialTapTargetSize.shrinkWrap,
    visualDensity: VisualDensity.compact,
    side: const BorderSide(color: brandBorder),
    shape: RoundedRectangleBorder(
      borderRadius: BorderRadius.circular(brandRadius),
    ),
    textStyle: const TextStyle(
      fontSize: 13,
      fontWeight: FontWeight.w600,
      height: 1.1,
    ),
  );
}

ThemeData buildBrandTheme() {
  return ThemeData(
    useMaterial3: true,
    brightness: Brightness.light,
    scaffoldBackgroundColor: brandBg,
    colorScheme: const ColorScheme.light(
      primary: brandGreen,
      onPrimary: Colors.white,
      surface: brandSurface,
      onSurface: brandInk,
      outline: brandBorder,
      outlineVariant: brandBorder,
    ),
    dividerColor: brandBorder,
    appBarTheme: const AppBarTheme(
      backgroundColor: brandBg,
      foregroundColor: brandInk,
      elevation: 0,
      scrolledUnderElevation: 0,
      centerTitle: false,
      titleTextStyle: TextStyle(
        color: brandInk,
        fontSize: 16,
        fontWeight: FontWeight.w600,
      ),
    ),
    inputDecorationTheme: InputDecorationTheme(
      isDense: true,
      filled: true,
      fillColor: brandSurface,
      contentPadding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      border: OutlineInputBorder(
        borderRadius: BorderRadius.circular(brandRadius),
        borderSide: const BorderSide(color: brandBorder),
      ),
      enabledBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(brandRadius),
        borderSide: const BorderSide(color: brandBorder),
      ),
      focusedBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(brandRadius),
        borderSide: const BorderSide(color: brandGreen),
      ),
      labelStyle: const TextStyle(color: brandMuted, fontSize: 13),
    ),
    filledButtonTheme: FilledButtonThemeData(style: _compactFilled()),
    outlinedButtonTheme: OutlinedButtonThemeData(style: _compactOutlined()),
  );
}

class AirsignalExampleApp extends StatelessWidget {
  const AirsignalExampleApp({super.key, required this.home});

  final Widget home;

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Airsignal',
      debugShowCheckedModeBanner: false,
      theme: buildBrandTheme(),
      home: home,
    );
  }
}

class BrandAppBar extends StatelessWidget implements PreferredSizeWidget {
  const BrandAppBar({super.key});

  @override
  Size get preferredSize => const Size.fromHeight(48);

  @override
  Widget build(BuildContext context) {
    return AppBar(
      toolbarHeight: 48,
      titleSpacing: 16,
      title: Row(
        children: [
          ClipRRect(
            borderRadius: BorderRadius.circular(6),
            child: Image.asset(
              'assets/logo.png',
              width: 18,
              height: 18,
              fit: BoxFit.cover,
            ),
          ),
          const SizedBox(width: 8),
          const Text('Airsignal'),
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
    required this.optedIn,
    required this.statusMessage,
  });

  final String appId;
  final String subscriberId;
  final bool optedIn;
  final String statusMessage;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: brandSurface,
        borderRadius: BorderRadius.circular(brandRadius),
        border: Border.all(color: brandBorder),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                width: 6,
                height: 6,
                decoration: const BoxDecoration(
                  color: brandGreen,
                  shape: BoxShape.circle,
                ),
              ),
              const SizedBox(width: 6),
              Text(
                'Status',
                style: Theme.of(context).textTheme.labelLarge?.copyWith(
                  color: brandInk,
                  fontWeight: FontWeight.w600,
                ),
              ),
            ],
          ),
          const SizedBox(height: 10),
          InfoRow(label: 'appId', value: appId),
          InfoRow(label: 'subscriberId', value: subscriberId),
          InfoRow(label: 'optedIn', value: optedIn.toString()),
          const SizedBox(height: 8),
          Text(
            statusMessage,
            style: Theme.of(
              context,
            ).textTheme.bodySmall?.copyWith(color: brandMuted, height: 1.35),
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
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: brandSurface,
        borderRadius: BorderRadius.circular(brandRadius),
        border: Border.all(color: brandBorder),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            title,
            style: Theme.of(context).textTheme.labelLarge?.copyWith(
              fontWeight: FontWeight.w600,
              color: brandInk,
            ),
          ),
          const SizedBox(height: 10),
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
      padding: const EdgeInsets.only(bottom: 4),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SizedBox(
            width: 96,
            child: Text(
              label,
              style: const TextStyle(
                color: brandMuted,
                fontSize: 12,
                fontWeight: FontWeight.w500,
              ),
            ),
          ),
          Expanded(
            child: SelectableText(
              value,
              style: const TextStyle(
                fontSize: 12,
                fontWeight: FontWeight.w600,
                color: brandInk,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class CompactButtonRow extends StatelessWidget {
  const CompactButtonRow({super.key, required this.children});

  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        for (var i = 0; i < children.length; i++) ...[
          if (i > 0) const SizedBox(width: 8),
          Expanded(child: children[i]),
        ],
      ],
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
          'Notification',
          style: Theme.of(context).textTheme.titleMedium?.copyWith(
            fontWeight: FontWeight.w600,
            color: brandInk,
          ),
        ),
        const SizedBox(height: 12),
        KeyValueTable(rows: rows),
        const SizedBox(height: 16),
        Text(
          'Additional data',
          style: Theme.of(context).textTheme.labelLarge?.copyWith(
            fontWeight: FontWeight.w600,
            color: brandInk,
          ),
        ),
        const SizedBox(height: 8),
        if (additional.isEmpty)
          const Text(
            'No additional data',
            style: TextStyle(color: brandMuted, fontSize: 13),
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
    return Container(
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(brandRadius),
        border: Border.all(color: brandBorder),
      ),
      clipBehavior: Clip.antiAlias,
      child: Table(
        border: TableBorder.symmetric(
          inside: const BorderSide(color: brandBorder),
        ),
        columnWidths: const {0: FlexColumnWidth(1.1), 1: FlexColumnWidth(2)},
        children: [
          TableRow(
            decoration: const BoxDecoration(color: Color(0xFFF3F4F6)),
            children: [cell('key', bold: true), cell('value', bold: true)],
          ),
          for (final row in rows)
            TableRow(children: [cell(row.key), cell(row.value)]),
        ],
      ),
    );
  }

  Widget cell(String text, {bool bold = false}) {
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
      child: SelectableText(
        text,
        style: TextStyle(
          fontSize: 12,
          fontWeight: bold ? FontWeight.w600 : FontWeight.w500,
          color: bold ? brandMuted : brandInk,
        ),
      ),
    );
  }
}

void showNotificationSheet(
  BuildContext context,
  AirsignalNotification notification,
) {
  showModalBottomSheet<void>(
    context: context,
    isScrollControlled: true,
    backgroundColor: brandSurface,
    showDragHandle: true,
    shape: const RoundedRectangleBorder(
      borderRadius: BorderRadius.vertical(top: Radius.circular(12)),
    ),
    builder: (context) {
      return DraggableScrollableSheet(
        expand: false,
        initialChildSize: 0.5,
        minChildSize: 0.32,
        maxChildSize: 0.9,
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
