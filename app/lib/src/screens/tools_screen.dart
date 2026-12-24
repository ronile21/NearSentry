import 'package:flutter/material.dart';

import '../controllers/protection_controller.dart';
import '../l10n/tr.dart';
import 'feature_screens.dart';
import 'link_screen.dart';
import 'profiles_screen.dart';

/// Hub for everything beyond the daily dashboard. Entries are added by the version that ships them.
class ToolsScreen extends StatelessWidget {
  const ToolsScreen({super.key, required this.controller});

  final ProtectionController controller;

  @override
  Widget build(BuildContext context) {
    final entries = <ToolEntry>[
      ToolEntry(
        key: 'toolProfiles',
        icon: Icons.tune,
        title: tr(context, 'Protection profiles'),
        subtitle: tr(
            context, 'Home, office, gym, street, travel, maximum and your own'),
        builder: (_) => ProfilesScreen(controller: controller),
      ),
      ...extraTools(context, controller),
    ];
    final language = '${controller.snapshot.raw['language'] ?? 'system'}';
    return ListView(
      padding: const EdgeInsets.all(12),
      children: [
        Card(
          child: ListTile(
            key: const Key('toolLanguage'),
            leading: const Icon(Icons.language),
            title: Text(tr(context, 'Language')),
            subtitle: Text(language == 'system'
                ? tr(context, 'System default')
                : languageNames[language] ?? language),
            onTap: () => _pickLanguage(context, language),
          ),
        ),
        for (final tool in entries)
          Card(
            child: ListTile(
              key: Key(tool.key),
              leading: Icon(tool.icon),
              title: Text(tool.title),
              subtitle: Text(tool.subtitle),
              trailing: const Icon(Icons.chevron_right),
              onTap: () => Navigator.of(context)
                  .push(MaterialPageRoute<void>(builder: tool.builder)),
            ),
          ),
        for (final (method, icon, title) in const [
          (
            'requestPinWidget',
            Icons.widgets_outlined,
            'Add the home screen widget'
          ),
          (
            'requestAddTile',
            Icons.dashboard_customize_outlined,
            'Add the quick settings tile'
          ),
        ])
          Card(
            child: ListTile(
              key: Key(method),
              leading: Icon(icon),
              title: Text(tr(context, title)),
              onTap: () => _addSurface(context, method),
            ),
          ),
      ],
    );
  }
}

const Map<String, String> languageNames = <String, String>{
  'system': 'System default',
  'en': 'English',
  'he': 'עברית',
  'ru': 'Русский',
  'es': 'Español',
  'fr': 'Français',
  'de': 'Deutsch',
};

extension on ToolsScreen {
  Future<void> _addSurface(BuildContext context, String method) async {
    final asked = await controller.control('Add shortcut', method);
    if (asked || !context.mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(
      content: Text(tr(context,
          'This phone cannot add it from here. Long-press the home screen, or edit the quick settings panel.')),
    ));
  }

  Future<void> _pickLanguage(BuildContext context, String current) async {
    final picked = await showDialog<String>(
      context: context,
      builder: (dialogContext) => SimpleDialog(
        title: Text(tr(dialogContext, 'Language')),
        children: [
          for (final entry in languageNames.entries)
            SimpleDialogOption(
              key: Key('language_${entry.key}'),
              onPressed: () => Navigator.of(dialogContext).pop(entry.key),
              child: Text(entry.key == 'system'
                  ? tr(dialogContext, 'System default')
                  : entry.value),
            ),
        ],
      ),
    );
    if (picked != null && picked != current) {
      await controller.control('Language', 'setLanguage', {'code': picked});
    }
  }
}

class ToolEntry {
  const ToolEntry({
    required this.key,
    required this.icon,
    required this.title,
    required this.subtitle,
    required this.builder,
  });

  final String key;
  final IconData icon;
  final String title;
  final String subtitle;
  final WidgetBuilder builder;
}

/// Tools added by 0.1.0.12-0.1.0.47.
List<ToolEntry> extraTools(
        BuildContext context, ProtectionController controller) =>
    <ToolEntry>[
      ToolEntry(
        key: 'toolEffects',
        icon: Icons.notifications_active_outlined,
        title: tr(context, 'Alarm and effects'),
        subtitle: tr(context, 'Early alert, silent mode, flash, phone lock'),
        builder: (_) => AlarmEffectsScreen(controller: controller),
      ),
      ToolEntry(
        key: 'toolLink',
        icon: Icons.phonelink_lock,
        title: tr(context, 'Secure watch link'),
        subtitle: tr(context, 'Pair the watch so that messages are verified'),
        builder: (_) => LinkScreen(controller: controller),
      ),
      ToolEntry(
        key: 'toolFind',
        icon: Icons.search,
        title: tr(context, 'Find my devices'),
        subtitle: tr(context, 'Ring the watch, ring the phone from the watch'),
        builder: (_) => FindDevicesScreen(controller: controller),
      ),
      ToolEntry(
        key: 'toolIncidents',
        icon: Icons.map_outlined,
        title: tr(context, 'Incidents and last known location'),
        subtitle:
            tr(context, 'Local history and map; nothing leaves the phone'),
        builder: (_) => IncidentsScreen(controller: controller),
      ),
      ToolEntry(
        key: 'toolJournal',
        icon: Icons.fact_check_outlined,
        title: tr(context, 'Security journal'),
        subtitle: tr(context, 'Tamper-evident record of security events'),
        builder: (_) => JournalScreen(controller: controller),
      ),
      ToolEntry(
        key: 'toolSelfCheck',
        icon: Icons.health_and_safety_outlined,
        title: tr(context, 'Self check'),
        subtitle: tr(context, 'What is wrong and how to fix it'),
        builder: (_) => SelfCheckScreen(controller: controller),
      ),
      ToolEntry(
        key: 'toolReliability',
        icon: Icons.insights_outlined,
        title: tr(context, 'Reliability and power'),
        subtitle: tr(context, 'Local counters, never uploaded'),
        builder: (_) => ReliabilityScreen(controller: controller),
      ),
      ToolEntry(
        key: 'toolBackup',
        icon: Icons.backup_outlined,
        title: tr(context, 'Encrypted backup'),
        subtitle: tr(context, 'Export or restore your configuration'),
        builder: (_) => BackupScreen(controller: controller),
      ),
    ];
