import 'package:flutter/material.dart';

import '../controllers/protection_controller.dart';
import '../l10n/tr.dart';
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
    return ListView(
      padding: const EdgeInsets.all(12),
      children: [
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
      ],
    );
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

/// Extension point filled in by later versions (incidents, reliability, self-check, backup, find).
List<ToolEntry> extraTools(
        BuildContext context, ProtectionController controller) =>
    const <ToolEntry>[];
