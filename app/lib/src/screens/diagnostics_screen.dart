import 'package:flutter/material.dart';

import '../controllers/protection_controller.dart';
import '../l10n/codes.dart';
import '../l10n/tr.dart';

class DiagnosticsScreen extends StatelessWidget {
  const DiagnosticsScreen({super.key, required this.controller});

  final ProtectionController controller;

  @override
  Widget build(BuildContext context) {
    final snapshot = controller.snapshot;
    return ListView(
      padding: const EdgeInsets.all(20),
      children: [
        _Row('State', snapshot.state.name),
        _Row('Service healthy', snapshot.serviceHealthy.toString()),
        _Row('Runtime generation', snapshot.runtimeGeneration.toString()),
        _Row('Anchor', snapshot.anchorName ?? 'none'),
        _Row('Anchor status', snapshot.anchorStatus),
        _Row('Watch app status', snapshot.watchAppStatus),
        _Row('Watch last command', snapshot.watchLastCommand),
        _Row('Watch last ACK', snapshot.watchLastAck),
        _Row('Watch sync', snapshot.watchSync),
        _Row('Watch transport', snapshot.watchTransportTrace),
        _Row('Simulation', snapshot.simulationMode.toString()),
        if (snapshot.degradedReason != null)
          _Row('Degraded reason', snapshot.degradedReason!),
        _Row('Message', snapshot.message),
        _Row('Signal', '${snapshot.section('signal')}'),
        _Row('Motion', '${snapshot.section('motion')}'),
        _Row('Last loss assessment', '${snapshot.section('assessment')}'),
        _Row('Last risk', '${snapshot.section('risk')}'),
        _Row('Last grace decision', '${snapshot.section('graceDecision')}'),
        _Row('Effective configuration',
            '${snapshot.section('effectiveConfig')}'),
        const SizedBox(height: 20),
        Text(
          tr(context, 'Watch app'),
          style: Theme.of(context).textTheme.titleLarge,
        ),
        const SizedBox(height: 12),
        if (controller.actionError != null)
          Padding(
            padding: const EdgeInsets.only(bottom: 12),
            child: Text(nativeText(context, controller.actionError!),
                key: const Key('diagnosticsError')),
          ),
        Wrap(
          spacing: 8,
          runSpacing: 8,
          children: [
            OutlinedButton.icon(
              onPressed: controller.pingWatch,
              icon: const Icon(Icons.wifi_tethering),
              label: Text(tr(context, 'Contact the watch')),
            ),
            OutlinedButton.icon(
              onPressed: controller.testWatchAlarm,
              icon: const Icon(Icons.watch),
              label: Text(tr(context, 'Test the watch alarm')),
            ),
            OutlinedButton.icon(
              onPressed: controller.stopWatchAlarm,
              icon: const Icon(Icons.stop_circle_outlined),
              label: Text(tr(context, 'Stop the test alarm')),
            ),
          ],
        ),
        const SizedBox(height: 20),
        if (controller.settings.simulationMode) ...[
          Text(tr(context, 'Simulation controls'),
              style: Theme.of(context).textTheme.titleLarge),
          const SizedBox(height: 12),
          Wrap(
            spacing: 8,
            runSpacing: 8,
            children: [
              for (final action in const <String>[
                'connected',
                'disconnected',
                'transientDisconnect',
                'recovery',
                'degraded',
                'alarm',
                'serviceRestart',
              ])
                OutlinedButton(
                  onPressed: () => controller.simulate(action),
                  child: Text(action),
                ),
            ],
          ),
        ],
      ],
    );
  }
}

class _Row extends StatelessWidget {
  const _Row(this.label, this.value);

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) => Card(
        margin: const EdgeInsets.only(bottom: 8),
        child: Padding(
          padding: const EdgeInsets.all(14),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SizedBox(width: 140, child: Text(label)),
              Expanded(
                child: SelectableText(
                  value,
                  style: const TextStyle(fontWeight: FontWeight.w600),
                ),
              ),
            ],
          ),
        ),
      );
}
