import 'package:flutter/material.dart';

import '../controllers/protection_controller.dart';
import '../l10n/codes.dart';
import '../l10n/tr.dart';
import '../widgets/prerequisite_tile.dart';

class SetupScreen extends StatelessWidget {
  const SetupScreen({
    super.key,
    required this.controller,
    required this.onDone,
  });

  final ProtectionController controller;
  final VoidCallback onDone;

  @override
  Widget build(BuildContext context) {
    final snapshot = controller.snapshot;
    final selectedName = snapshot.anchorName;

    return Scaffold(
      appBar: AppBar(title: Text(tr(context, 'Protection setup'))),
      body: RefreshIndicator(
        onRefresh: controller.refresh,
        child: ListView(
          padding: const EdgeInsets.all(20),
          children: [
            Text(
              tr(context, 'Permissions'),
              style: Theme.of(context).textTheme.titleLarge,
            ),
            const SizedBox(height: 8),
            for (final item in snapshot.prerequisites)
              PrerequisiteTile(
                item: item,
                onAction: () => controller.prerequisiteAction(item.id),
              ),
            if (controller.actionError != null)
              Padding(
                padding: const EdgeInsets.only(top: 12),
                child: Text(
                  nativeText(context, controller.actionError!),
                  key: const Key('setupError'),
                  style: TextStyle(color: Theme.of(context).colorScheme.error),
                ),
              ),
            const SizedBox(height: 24),
            Text(
              tr(context, 'Trusted watch'),
              style: Theme.of(context).textTheme.titleLarge,
            ),
            const SizedBox(height: 12),
            if (controller.anchors.isEmpty)
              Card(
                child: Padding(
                  padding: const EdgeInsets.all(18),
                  child: Text(
                    tr(
                        context,
                        'No Garmin watch was found. '
                        'Open Garmin Connect, confirm the watch is connected, then refresh.'),
                  ),
                ),
              )
            else
              ...controller.anchors.map(
                (anchor) {
                  final selected = selectedName == anchor.name;
                  return Card(
                    child: ListTile(
                      onTap: () => controller.enrollAnchor(anchor.id),
                      leading: Icon(
                        selected
                            ? Icons.radio_button_checked
                            : Icons.radio_button_unchecked,
                      ),
                      title: Text(anchor.name),
                      subtitle: Text(tr(context, 'Status: {s}',
                          {'s': codeText(context, anchor.status)})),
                      trailing: selected
                          ? const Icon(Icons.check_circle)
                          : const Icon(Icons.chevron_right),
                    ),
                  );
                },
              ),
            const SizedBox(height: 24),
            OutlinedButton.icon(
              onPressed: controller.refresh,
              icon: const Icon(Icons.refresh),
              label: Text(tr(context, 'Search again')),
            ),
            const SizedBox(height: 12),
            FilledButton(
              onPressed: snapshot.requiredPrerequisitesReady &&
                      snapshot.anchorName != null
                  ? onDone
                  : null,
              child: Text(tr(context, 'Continue')),
            ),
          ],
        ),
      ),
    );
  }
}
