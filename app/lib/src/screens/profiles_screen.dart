import 'package:flutter/material.dart';

import '../controllers/protection_controller.dart';
import '../l10n/codes.dart';
import '../l10n/tr.dart';

/// 0.1.0.9 profiles, 0.1.0.10 automatic selection, 0.1.0.15 maximum protection.
class ProfilesScreen extends StatelessWidget {
  const ProfilesScreen({super.key, required this.controller});

  final ProtectionController controller;

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: controller,
      builder: (context, _) {
        final snapshot = controller.snapshot;
        final profiles = snapshot.list('profiles');
        final activeId = snapshot.raw['activeProfileId']?.toString();
        final pending = snapshot.raw['pendingProfileId']?.toString();
        final effective = snapshot.section('effectiveConfig');
        final auto = snapshot.section('autoProfiles');
        return Scaffold(
          appBar: AppBar(title: Text(tr(context, 'Protection profiles'))),
          floatingActionButton: FloatingActionButton.extended(
            key: const Key('newProfile'),
            onPressed: () => _edit(context, null),
            icon: const Icon(Icons.add),
            label: Text(tr(context, 'New profile')),
          ),
          body: ListView(
            padding: const EdgeInsets.all(12),
            children: [
              Card(
                child: ListTile(
                  key: const Key('effectiveConfig'),
                  leading: const Icon(Icons.verified_user_outlined),
                  title: Text(tr(context, 'Effective now: {name}', {
                    'name': tr(context,
                        '${effective['profileName'] ?? 'my settings'}'),
                  })),
                  subtitle: Text(tr(
                    context,
                    'Grace {g} s, sensitivity {s}',
                    {
                      'g': effective['graceSeconds'],
                      's': codeText(context, effective['sensitivity'])
                    },
                  )),
                ),
              ),
              if (pending != null)
                Card(
                  color: Theme.of(context).colorScheme.tertiaryContainer,
                  child: ListTile(
                    key: const Key('pendingProfile'),
                    leading: const Icon(Icons.hourglass_bottom),
                    title: Text(tr(context,
                        'A profile change is waiting for the current incident to end.')),
                  ),
                ),
              RadioGroup<String>(
                groupValue: activeId ?? '',
                onChanged: (value) => controller.control(
                  'Selecting profile',
                  'selectProfile',
                  {'id': value ?? ''},
                ),
                child: Column(
                  children: [
                    RadioListTile<String>(
                      key: const Key('profile_none'),
                      value: '',
                      title: Text(tr(context, 'My settings (no profile)')),
                    ),
                    for (final profile in profiles)
                      _ProfileTile(
                        profile: profile,
                        onEdit: profile['builtIn'] == true
                            ? null
                            : () => _edit(context, profile),
                        onDelete: profile['builtIn'] == true
                            ? null
                            : () => controller.control(
                                  'Deleting profile',
                                  'deleteProfile',
                                  {'id': profile['id']},
                                ),
                      ),
                  ],
                ),
              ),
              const Divider(height: 32),
              Text(tr(context, 'Automatic selection'),
                  style: Theme.of(context).textTheme.titleMedium),
              SwitchListTile(
                key: const Key('autoProfilesSwitch'),
                value: auto['enabled'] == true,
                onChanged: (value) => controller.control(
                  'Automatic profiles',
                  'configureAutoProfiles',
                  {
                    'enabled': value,
                    'fallbackProfileId': auto['fallbackProfileId'] ?? '',
                  },
                ),
                title: Text(tr(context, 'Pick a profile from place and time')),
                subtitle: Text(tr(
                  context,
                  'Uses the last known location only while protecting. Nothing leaves the phone. Falls back to your fallback profile when location is unavailable.',
                )),
              ),
              if ((auto['overrideRemainingMs'] as num? ?? 0) > 0)
                ListTile(
                  leading: const Icon(Icons.pan_tool_outlined),
                  title: Text(tr(context, 'Manual choice is active')),
                  trailing: TextButton(
                    onPressed: () => controller.control(
                        'Resume automatic', 'resumeAutomaticProfiles'),
                    child: Text(tr(context, 'Resume automatic')),
                  ),
                ),
              for (final rule in _rules(auto))
                ListTile(
                  leading: Icon(rule['kind'] == 'geofence'
                      ? Icons.place_outlined
                      : Icons.schedule),
                  title: Text(
                      '${_ruleText(context, rule)} → ${_profileName(context, profiles, rule['profileId'])}'),
                  trailing: IconButton(
                    tooltip: tr(context, 'Delete'),
                    icon: const Icon(Icons.delete_outline),
                    onPressed: () => controller.control(
                        'Deleting rule', 'deleteRule', {'id': rule['id']}),
                  ),
                ),
              Wrap(
                spacing: 8,
                children: [
                  OutlinedButton.icon(
                    key: const Key('addTimeRule'),
                    onPressed: () => _addTimeRule(context, profiles),
                    icon: const Icon(Icons.schedule),
                    label: Text(tr(context, 'Add time rule')),
                  ),
                  OutlinedButton.icon(
                    key: const Key('addPlaceRule'),
                    onPressed: () => _addPlaceRule(context, profiles),
                    icon: const Icon(Icons.place_outlined),
                    label: Text(tr(context, 'Add a rule for this place')),
                  ),
                  OutlinedButton.icon(
                    key: const Key('resetCalibration'),
                    onPressed: () => controller.control(
                        'Reset learning', 'resetAdaptiveCalibration'),
                    icon: const Icon(Icons.restart_alt),
                    label: Text(tr(context, 'Reset learned data')),
                  ),
                ],
              ),
            ],
          ),
        );
      },
    );
  }

  List<Map<Object?, Object?>> _rules(Map<Object?, Object?> auto) {
    final rules = auto['rules'];
    return rules is List
        ? rules.whereType<Map>().cast<Map<Object?, Object?>>().toList()
        : const <Map<Object?, Object?>>[];
  }

  String _profileName(
      BuildContext context, List<Map<Object?, Object?>> profiles, Object? id) {
    for (final p in profiles) {
      if (p['id'] == id) return tr(context, '${p['name']}');
    }
    return '$id';
  }

  String _ruleText(BuildContext context, Map<Object?, Object?> rule) {
    if (rule['kind'] == 'geofence') {
      return tr(
          context, 'Within {n} m of a saved place', {'n': rule['radiusM']});
    }
    String clock(Object? minutes) {
      final m = (minutes as num?)?.toInt() ?? 0;
      return '${(m ~/ 60).toString().padLeft(2, '0')}:${(m % 60).toString().padLeft(2, '0')}';
    }

    return '${clock(rule['startMinute'])}-${clock(rule['endMinute'])}';
  }

  /// The place is where the phone is now; the native layer reads it, so no coordinates pass through here.
  Future<void> _addPlaceRule(
    BuildContext context,
    List<Map<Object?, Object?>> profiles,
  ) async {
    if (controller.snapshot.raw['locationPermission'] == 'no_permission') {
      await controller.prerequisiteAction('locationPermission');
      if (!context.mounted) return;
    }
    final chosen = await _chooseProfile(context, profiles);
    if (chosen == null) return;
    await controller.control('Adding rule', 'saveRule', {
      'kind': 'geofence',
      'profileId': chosen,
      'radiusM': 150,
      'useCurrentLocation': true,
    });
  }

  Future<String?> _chooseProfile(
          BuildContext context, List<Map<Object?, Object?>> profiles) =>
      showDialog<String>(
        context: context,
        builder: (context) => SimpleDialog(
          title: Text(tr(context, 'Use which profile?')),
          children: [
            for (final profile in profiles)
              SimpleDialogOption(
                onPressed: () =>
                    Navigator.of(context).pop(profile['id'].toString()),
                child: Text(tr(context, '${profile['name']}')),
              ),
          ],
        ),
      );

  Future<void> _addTimeRule(
    BuildContext context,
    List<Map<Object?, Object?>> profiles,
  ) async {
    final start = await showTimePicker(
      context: context,
      initialTime: const TimeOfDay(hour: 22, minute: 0),
      helpText: tr(context, 'Rule starts'),
    );
    if (start == null || !context.mounted) return;
    final end = await showTimePicker(
      context: context,
      initialTime: const TimeOfDay(hour: 6, minute: 0),
      helpText: tr(context, 'Rule ends'),
    );
    if (end == null || !context.mounted) return;
    final chosen = await _chooseProfile(context, profiles);
    if (chosen == null) return;
    await controller.control('Saving rule', 'saveRule', {
      'profileId': chosen,
      'kind': 'time_window',
      'startMinute': start.hour * 60 + start.minute,
      'endMinute': end.hour * 60 + end.minute,
      'priority': 5,
    });
  }

  Future<void> _edit(
      BuildContext context, Map<Object?, Object?>? profile) async {
    final name =
        TextEditingController(text: profile?['name']?.toString() ?? '');
    var grace = (profile?['graceSeconds'] as num?)?.toInt() ?? 4;
    var sensitivity = profile?['sensitivity']?.toString() ?? 'normal';
    var reduce = profile?['falseAlarmReduction'] == true;
    final saved = await showDialog<bool>(
      context: context,
      builder: (context) => StatefulBuilder(
        builder: (context, setState) => AlertDialog(
          title: Text(profile == null
              ? tr(context, 'New profile')
              : tr(context, 'Edit profile')),
          content: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                TextField(
                  key: const Key('profileName'),
                  controller: name,
                  maxLength: 24,
                  decoration: InputDecoration(labelText: tr(context, 'Name')),
                ),
                Text(tr(context, 'Grace: {n} s', {'n': grace})),
                Slider(
                  value: grace.toDouble(),
                  min: 1,
                  max: 15,
                  divisions: 14,
                  onChanged: (v) => setState(() => grace = v.round()),
                ),
                SegmentedButton<String>(
                  segments: [
                    ButtonSegment(
                        value: 'low', label: Text(tr(context, 'Low'))),
                    ButtonSegment(
                        value: 'normal', label: Text(tr(context, 'Normal'))),
                    ButtonSegment(
                        value: 'high', label: Text(tr(context, 'High'))),
                  ],
                  selected: {sensitivity},
                  onSelectionChanged: (v) => setState(() {
                    sensitivity = v.first;
                    if (sensitivity == 'high') reduce = false;
                  }),
                ),
                SwitchListTile(
                  value: reduce,
                  onChanged: sensitivity == 'high'
                      ? null
                      : (v) => setState(() => reduce = v),
                  title: Text(tr(context, 'Reduce false alarms')),
                ),
              ],
            ),
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.of(context).pop(false),
              child: Text(tr(context, 'Cancel')),
            ),
            FilledButton(
              key: const Key('saveProfile'),
              onPressed: () => Navigator.of(context).pop(true),
              child: Text(tr(context, 'Save')),
            ),
          ],
        ),
      ),
    );
    if (saved != true) return;
    await controller.control('Saving profile', 'saveProfile', {
      'id': profile?['id'] ?? '',
      'name': name.text,
      'graceSeconds': grace,
      'sensitivity': sensitivity,
      'falseAlarmReduction': reduce,
      'extensionMaxMs': 3000,
    });
  }
}

class _ProfileTile extends StatelessWidget {
  const _ProfileTile({required this.profile, this.onEdit, this.onDelete});

  final Map<Object?, Object?> profile;
  final VoidCallback? onEdit;
  final VoidCallback? onDelete;

  @override
  Widget build(BuildContext context) {
    final locked = profile['locked'] == true;
    return RadioListTile<String>(
      key: Key('profile_${profile['id']}'),
      value: profile['id'].toString(),
      title: Text(tr(context, '${profile['name']}')),
      subtitle: Text(tr(
        context,
        'Grace {g} s · {s}{lock}',
        {
          'g': profile['graceSeconds'],
          's': codeText(context, profile['sensitivity']),
          'lock': locked ? ' · ${tr(context, 'fingerprint/PIN to leave')}' : '',
        },
      )),
      secondary: locked
          ? const Icon(Icons.lock_outline)
          : onEdit == null
              ? null
              : Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    IconButton(
                      tooltip: tr(context, 'Edit'),
                      icon: const Icon(Icons.edit_outlined),
                      onPressed: onEdit,
                    ),
                    IconButton(
                      tooltip: tr(context, 'Delete'),
                      icon: const Icon(Icons.delete_outline),
                      onPressed: onDelete,
                    ),
                  ],
                ),
    );
  }
}
