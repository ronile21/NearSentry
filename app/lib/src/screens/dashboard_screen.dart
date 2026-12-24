import 'package:flutter/material.dart';
import 'package:nearsentry_domain/nearsentry_domain.dart';

import '../controllers/protection_controller.dart';
import '../l10n/codes.dart';
import '../l10n/tr.dart';
import '../widgets/protection_status_card.dart';

class DashboardScreen extends StatelessWidget {
  const DashboardScreen({super.key, required this.controller});

  final ProtectionController controller;

  @override
  Widget build(BuildContext context) {
    final snapshot = controller.snapshot;
    final armed = snapshot.state != ProtectionState.disarmed;

    // An alarm or an "is it you?" countdown needs one action at once: that button is always the first thing.
    final urgent = snapshot.state == ProtectionState.alarm ||
        snapshot.state == ProtectionState.challenge;
    final mainButton = ConstrainedBox(
      constraints: const BoxConstraints(minHeight: 60),
      child: switch (snapshot.state) {
        ProtectionState.alarm => FilledButton.icon(
            onPressed: controller.requestDismissal,
            icon: const Icon(Icons.fingerprint),
            label: Text(tr(context, 'Authenticate to dismiss alarm')),
          ),
        ProtectionState.challenge => FilledButton.icon(
            key: const Key('confirmChallengeButton'),
            onPressed: controller.confirmChallenge,
            icon: const Icon(Icons.fingerprint),
            label: Text(tr(context, "Confirm it's me (fingerprint or PIN)")),
          ),
        _ => FilledButton.icon(
            onPressed: armed
                ? controller.disarm
                : snapshot.requiredPrerequisitesReady &&
                        snapshot.anchorName != null
                    ? controller.arm
                    : null,
            icon: Icon(armed ? Icons.shield_outlined : Icons.shield),
            label: Text(armed
                ? tr(context, 'Disarm protection')
                : tr(context, 'Arm NearSentry')),
          ),
      },
    );

    return ListView(
      padding: const EdgeInsets.all(20),
      children: [
        if (urgent) ...[mainButton, const SizedBox(height: 12)],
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
              title: Text(nativeText(context, controller.actionError!)),
              trailing: IconButton(
                tooltip: tr(context, 'Dismiss message'),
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
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Row(
                children: [
                  const Icon(Icons.science_outlined),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Text(
                      tr(context,
                          'Developer simulation mode is ON. This is not verified Garmin protection.'),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ],
        // Actions come before all details: during a countdown or an alarm nobody should have to scroll.
        const SizedBox(height: 20),
        if (!urgent) mainButton,
        if (snapshot.state == ProtectionState.protected) ...[
          const SizedBox(height: 12),
          OutlinedButton.icon(
            key: const Key('flightButton'),
            onPressed: controller.declareFlightMode,
            icon: const Icon(Icons.flight),
            label:
                Text(tr(context, 'Flight / sleep mode (fingerprint or PIN)')),
          ),
        ],
        if (snapshot.state == ProtectionState.flight) ...[
          const SizedBox(height: 12),
          FilledButton.tonalIcon(
            key: const Key('endFlightButton'),
            onPressed: controller.endFlightMode,
            icon: const Icon(Icons.flight_land),
            label: Text(tr(context, 'End flight mode and resume protection')),
          ),
        ],
        const SizedBox(height: 20),
        Card(
          child: Padding(
            padding: const EdgeInsets.all(18),
            child: Column(
              children: [
                _StatusRow(
                  label: tr(context, 'Monitoring service'),
                  value: codeText(context,
                      snapshot.serviceHealthy ? 'healthy' : 'unavailable'),
                ),
                _StatusRow(
                  label: tr(context, 'Trusted watch'),
                  value: snapshot.anchorName ?? tr(context, 'Not chosen'),
                ),
                _StatusRow(
                  key: const Key('observationRow'),
                  label: tr(context, 'Watch last seen'),
                  value: snapshot.simulationMode
                      ? tr(context, 'Simulated')
                      : _age(context, snapshot.raw['observationAgeMs']),
                ),
                _StatusRow(
                  key: const Key('watchSyncRow'),
                  label: tr(context, 'Watch app'),
                  value: codeText(context, snapshot.watchSync),
                ),
                _StatusRow(
                  key: const Key('linkRow'),
                  label: tr(context, 'Secure watch link'),
                  value: _link(context, snapshot.section('link')),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 12),
        _PolicyCard(controller: controller),
        _HealthCard(controller: controller),
      ],
    );
  }

  /// How old the evidence is. Without any observation this says so; it never implies that all is well.
  static String _age(BuildContext context, Object? ms) => ms is num
      ? tr(context, '{n} s ago', {'n': (ms / 1000).round()})
      : tr(context, 'Not checked now');

  static String _link(BuildContext context, Map<Object?, Object?> link) =>
      link['keyLost'] == true
          ? tr(context, 'Key lost')
          : link['paired'] == true
              ? tr(context, 'Verified')
              : tr(context, 'Not paired');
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
            const SizedBox(width: 12),
            Flexible(
              child: Text(value,
                  textAlign: TextAlign.end,
                  style: const TextStyle(fontWeight: FontWeight.w700)),
            ),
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
                  tr(context, '${effective['profileName'] ?? 'my settings'}'),
            ),
            _StatusRow(
              label: tr(context, 'Grace'),
              value: '${tr(context, '{n} s', {
                    'n': effective['graceSeconds']
                  })} · ${codeText(context, effective['sensitivity'])}',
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
                value: '${codeText(context, risk['level'])} (${risk['score']})',
              ),
            if (warning.isNotEmpty)
              _StatusRow(
                key: const Key('earlyWarningRow'),
                label: tr(context, 'Early warning'),
                value: codeText(context, warning['reason']),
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
      for (final t in tamper) '${t['id']}',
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
                value: codeText(context, stage),
              ),
            if (incident.isNotEmpty)
              _StatusRow(
                label: tr(context, 'Incident'),
                value: codeText(context, incident['trigger']),
              ),
            for (final p in problems)
              Text(
                p.startsWith('prerequisite_lost:')
                    ? '${codeText(context, 'prerequisite_lost')}: ${codeText(context, p.split(':').last)}'
                    : codeText(context, p),
                key: Key('problem_$p'),
              ),
          ],
        ),
      ),
    );
  }
}
