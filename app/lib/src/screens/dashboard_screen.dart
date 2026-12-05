import 'package:flutter/material.dart';
import 'package:nearsentry_domain/nearsentry_domain.dart';

import '../controllers/protection_controller.dart';
import '../l10n/tr.dart';
import '../widgets/protection_status_card.dart';

class DashboardScreen extends StatelessWidget {
  const DashboardScreen({super.key, required this.controller});

  final ProtectionController controller;

  @override
  Widget build(BuildContext context) {
    final snapshot = controller.snapshot;
    final armed = snapshot.state != ProtectionState.disarmed;

    return ListView(
      padding: const EdgeInsets.all(20),
      children: [
        ProtectionStatusCard(
          state: snapshot.state,
          message: snapshot.message,
          anchorName: snapshot.anchorName,
          graceRemainingMs: snapshot.graceRemainingMs,
          challengeRemainingMs: snapshot.challengeRemainingMs,
        ),
        if (controller.actionError != null) ...[
          const SizedBox(height: 12),
          Card(
            key: const Key('actionError'),
            color: Theme.of(context).colorScheme.errorContainer,
            child: ListTile(
              leading: const Icon(Icons.error_outline),
              title: Text(controller.actionError!),
              trailing: IconButton(
                tooltip: 'Dismiss message',
                icon: const Icon(Icons.close),
                onPressed: controller.dismissActionError,
              ),
            ),
          ),
        ],
        if (snapshot.simulationMode) ...[
          const SizedBox(height: 12),
          Card(
            color: Theme.of(context).colorScheme.tertiaryContainer,
            child: const Padding(
              padding: EdgeInsets.all(16),
              child: Row(
                children: [
                  Icon(Icons.science_outlined),
                  SizedBox(width: 12),
                  Expanded(
                    child: Text(
                      'Developer simulation mode is ON. This is not verified Garmin protection.',
                    ),
                  ),
                ],
              ),
            ),
          ),
        ],
        const SizedBox(height: 20),
        Card(
          child: Padding(
            padding: const EdgeInsets.all(18),
            child: Column(
              children: [
                _StatusRow(
                  label: 'Native runtime',
                  value: snapshot.serviceHealthy ? 'Healthy' : 'Unavailable',
                ),
                _StatusRow(
                  label: 'Trusted device',
                  value: snapshot.anchorName ?? 'Not configured',
                ),
                _StatusRow(
                  label: 'Anchor signal',
                  value: snapshot.anchorStatus,
                ),
                _StatusRow(
                  label: 'Runtime generation',
                  value: '#${snapshot.runtimeGeneration}',
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 12),
        _PolicyCard(controller: controller),
        _HealthCard(controller: controller),
        const SizedBox(height: 20),
        if (snapshot.state == ProtectionState.protected) ...[
          OutlinedButton.icon(
            key: const Key('flightButton'),
            onPressed: controller.declareFlightMode,
            icon: const Icon(Icons.flight),
            label: const Text('Flight / sleep mode (fingerprint or PIN)'),
          ),
          const SizedBox(height: 12),
        ],
        if (snapshot.state == ProtectionState.flight) ...[
          FilledButton.tonalIcon(
            key: const Key('endFlightButton'),
            onPressed: controller.endFlightMode,
            icon: const Icon(Icons.flight_land),
            label: const Text('End flight mode and resume protection'),
          ),
          const SizedBox(height: 12),
        ],
        SizedBox(
          height: 60,
          child: switch (snapshot.state) {
            ProtectionState.alarm => FilledButton.icon(
                onPressed: controller.requestDismissal,
                icon: const Icon(Icons.fingerprint),
                label: const Text('Authenticate to dismiss alarm'),
              ),
            ProtectionState.challenge => FilledButton.icon(
                key: const Key('confirmChallengeButton'),
                onPressed: controller.confirmChallenge,
                icon: const Icon(Icons.fingerprint),
                label: const Text("Confirm it's me (fingerprint or PIN)"),
              ),
            _ => FilledButton.icon(
                onPressed: armed
                    ? controller.disarm
                    : snapshot.requiredPrerequisitesReady &&
                            snapshot.anchorName != null
                        ? controller.arm
                        : null,
                icon: Icon(armed ? Icons.shield_outlined : Icons.shield),
                label: Text(armed ? 'Disarm protection' : 'Arm NearSentry'),
              ),
          },
        ),
      ],
    );
  }
}

class _StatusRow extends StatelessWidget {
  const _StatusRow({super.key, required this.label, required this.value});

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 7),
        child: Row(
          children: [
            Expanded(child: Text(label)),
            Text(value, style: const TextStyle(fontWeight: FontWeight.w700)),
          ],
        ),
      );
}

/// Effective protection policy and live evidence (0.1.0.39 builds on this card).
class _PolicyCard extends StatelessWidget {
  const _PolicyCard({required this.controller});

  final ProtectionController controller;

  @override
  Widget build(BuildContext context) {
    final snapshot = controller.snapshot;
    final effective = snapshot.section('effectiveConfig');
    if (effective.isEmpty) return const SizedBox.shrink();
    final risk = snapshot.section('risk');
    final signal = snapshot.section('signal');
    final warning = snapshot.section('earlyWarning');
    return Card(
      key: const Key('policyCard'),
      child: Padding(
        padding: const EdgeInsets.all(18),
        child: Column(
          children: [
            _StatusRow(
              label: tr(context, 'Profile'),
              value:
                  '${effective['profileName'] ?? tr(context, 'my settings')}',
            ),
            _StatusRow(
              label: tr(context, 'Grace'),
              value:
                  '${effective['graceSeconds']} s · ${effective['sensitivity']}',
            ),
            _StatusRow(
              label: tr(context, 'Signal evidence'),
              value: signal['capability'] == 'available'
                  ? '${signal['quality']} / ${signal['trend']}'
                  : tr(context, 'not available (link state only)'),
            ),
            if ((risk['contributions'] as List?)?.isNotEmpty ?? false)
              _StatusRow(
                label: tr(context, 'Last risk'),
                value: '${risk['level']} (${risk['score']})',
              ),
            if (warning.isNotEmpty)
              _StatusRow(
                key: const Key('earlyWarningRow'),
                label: tr(context, 'Early warning'),
                value: '${warning['reason']}',
              ),
          ],
        ),
      ),
    );
  }
}

/// 0.1.0.39 unified dashboard: one place that says whether protection is trustworthy right now.
/// It never shows green while the native layer reports a tamper finding, a broken journal or a
/// protection state other than PROTECTED (AGENTS.md: fail visibly).
class _HealthCard extends StatelessWidget {
  const _HealthCard({required this.controller});

  final ProtectionController controller;

  @override
  Widget build(BuildContext context) {
    final snapshot = controller.snapshot;
    final stage = '${snapshot.raw['stage'] ?? 'none'}';
    final tamper = snapshot.list('tamper');
    final journalIntact = snapshot.raw['journalIntact'] != false;
    final incident = snapshot.section('incident');
    final problems = <String>[
      for (final t in tamper) '${t['id']} (${t['severity']})',
      if (!journalIntact) 'journal_broken',
    ];
    final healthy = problems.isEmpty;
    return Card(
      key: const Key('healthCard'),
      color: healthy ? null : Theme.of(context).colorScheme.errorContainer,
      child: Padding(
        padding: const EdgeInsets.all(18),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(children: [
              Icon(healthy
                  ? Icons.verified_user_outlined
                  : Icons.report_problem),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  healthy
                      ? tr(context, 'No tamper findings')
                      : tr(context, 'Needs attention'),
                  style: Theme.of(context).textTheme.titleMedium,
                ),
              ),
            ]),
            if (stage != 'none')
              _StatusRow(
                key: const Key('stageRow'),
                label: tr(context, 'Alarm stage'),
                value: stage,
              ),
            if (incident.isNotEmpty)
              _StatusRow(
                label: tr(context, 'Incident'),
                value: '${incident['trigger']}',
              ),
            for (final p in problems) Text(p, key: Key('problem_$p')),
          ],
        ),
      ),
    );
  }
}
