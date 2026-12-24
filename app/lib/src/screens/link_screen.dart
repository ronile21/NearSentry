import 'package:flutter/material.dart';
import 'package:nearsentry_domain/nearsentry_domain.dart';

import '../controllers/protection_controller.dart';
import '../l10n/codes.dart';
import '../l10n/tr.dart';

/// 0.1.0.19 / 0.1.0.20 (ADR-0019): the owner compares six digits on both screens. The native layer owns the
/// protocol and the key; this screen never receives the key.
class LinkScreen extends StatelessWidget {
  const LinkScreen({super.key, required this.controller});

  final ProtectionController controller;

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: controller,
        builder: (context, _) {
          final snapshot = controller.snapshot;
          final link = snapshot.section('link');
          final pairing = link['pairing'] is Map ? link['pairing'] as Map : {};
          final phase = '${pairing['phase'] ?? 'idle'}';
          final running = phase == 'waiting_for_watch' || phase == 'compare';
          final paired = link['paired'] == true;
          final keyLost = link['keyLost'] == true;
          final off = snapshot.state == ProtectionState.disarmed;
          final scheme = Theme.of(context).colorScheme;
          return Scaffold(
            appBar: AppBar(title: Text(tr(context, 'Secure watch link'))),
            body: ListView(
              padding: const EdgeInsets.all(16),
              children: [
                Card(
                  color: keyLost ? scheme.errorContainer : null,
                  child: ListTile(
                    key: const Key('linkStatus'),
                    leading: Icon(paired && !keyLost
                        ? Icons.lock_outline
                        : Icons.lock_open_outlined),
                    title: Text(keyLost
                        ? tr(context, 'The key was lost. Pair again.')
                        : paired
                            ? tr(context, 'Paired: messages are verified')
                            : tr(context,
                                'Not paired: messages are not verified')),
                    subtitle: Text(tr(context,
                        'Pairing stops other apps and devices from pretending to be your watch or your phone. The loss alarm works with and without it.')),
                  ),
                ),
                if (controller.actionError != null)
                  Card(
                    color: scheme.errorContainer,
                    child: ListTile(
                      key: const Key('linkError'),
                      leading: const Icon(Icons.error_outline),
                      title: Text(nativeText(context, controller.actionError!)),
                    ),
                  ),
                if (phase == 'waiting_for_watch')
                  _step(context,
                      'Open NearSentry on the watch. The code appears on both screens.'),
                if (phase == 'compare') ...[
                  _step(context, 'Is this the same code as on the watch?'),
                  Semantics(
                    label: '${pairing['code']}'.split('').join(' '),
                    excludeSemantics: true,
                    child: Text(
                      '${pairing['code']}',
                      key: const Key('pairingCode'),
                      textAlign: TextAlign.center,
                      textDirection: TextDirection.ltr,
                      style: Theme.of(context)
                          .textTheme
                          .displayMedium
                          ?.copyWith(letterSpacing: 6),
                    ),
                  ),
                  const SizedBox(height: 8),
                  if (pairing['ownerConfirmed'] == true)
                    _step(context, 'Now press START on the watch.')
                  else
                    FilledButton(
                      key: const Key('confirmPairing'),
                      onPressed: () => controller.control(
                          'Confirm pairing', 'confirmPairing'),
                      child: Text(tr(context, 'Yes, the same code')),
                    ),
                ],
                if (running)
                  TextButton(
                    key: const Key('cancelPairing'),
                    onPressed: () =>
                        controller.control('Cancel pairing', 'cancelPairing'),
                    child: Text(tr(context, 'No, cancel')),
                  ),
                if (phase == 'failed')
                  _step(context, 'Pairing failed: {reason}',
                      {'reason': codeText(context, pairing['reason'])}),
                if (phase == 'done' && paired)
                  _step(context, 'The phone and the watch are now paired.'),
                if (!running) ...[
                  const SizedBox(height: 12),
                  FilledButton.icon(
                    key: const Key('beginPairing'),
                    onPressed: off
                        ? () =>
                            controller.control('Pair the watch', 'beginPairing')
                        : null,
                    icon: const Icon(Icons.link),
                    label: Text(paired
                        ? tr(context, 'Pair again')
                        : tr(context, 'Pair the watch')),
                  ),
                  if (paired)
                    TextButton(
                      key: const Key('unpairWatch'),
                      onPressed: off
                          ? () => controller.control(
                              'Remove the link', 'unpairWatch')
                          : null,
                      child: Text(tr(context, 'Remove the secure link')),
                    ),
                  if (!off)
                    Text(
                      tr(context,
                          'Switch protection off before you change the link.'),
                      textAlign: TextAlign.center,
                    ),
                ],
              ],
            ),
          );
        },
      );

  Widget _step(BuildContext context, String text,
          [Map<String, Object?>? args]) =>
      Padding(
        padding: const EdgeInsets.symmetric(vertical: 14),
        child: Text(tr(context, text, args),
            key: const Key('pairingStep'),
            textAlign: TextAlign.center,
            style: Theme.of(context).textTheme.titleMedium),
      );
}
