import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nearsentry/src/l10n/translations.dart';
import 'package:nearsentry/src/l10n/tr.dart';

final _placeholder = RegExp(r'\{[a-z]+\}');

Set<String> _placeholders(String s) =>
    _placeholder.allMatches(s).map((m) => m.group(0)!).toSet();

void main() {
  const languages = ['he', 'ru', 'es', 'fr', 'de'];

  test('every language translates exactly the same keys', () {
    final keys = nearSentryTranslations['he']!.keys.toSet();
    for (final language in languages) {
      expect(nearSentryTranslations[language]!.keys.toSet(), keys,
          reason: language);
    }
  });

  test('placeholders survive translation unchanged', () {
    for (final language in languages) {
      nearSentryTranslations[language]!.forEach((english, translated) {
        expect(_placeholders(translated), _placeholders(english),
            reason: '$language: $english');
        expect(translated.trim(), isNotEmpty, reason: '$language: $english');
      });
    }
  });

  test('every literal tr(context, ...) key in the source has a translation',
      () {
    final pattern = RegExp(
        r'''\btr\(\s*context\s*,\s*((?:'(?:[^'\\]|\\.)*'\s*)+|(?:"(?:[^"\\]|\\.)*"\s*)+)''');
    final part = RegExp(r''''((?:[^'\\]|\\.)*)'|"((?:[^"\\]|\\.)*)"''');
    final missing = <String>{};
    for (final entity in Directory('lib').listSync(recursive: true)) {
      if (entity is! File || !entity.path.endsWith('.dart')) continue;
      if (entity.path.contains('translations.dart')) continue;
      final source = entity.readAsStringSync();
      for (final match in pattern.allMatches(source)) {
        final key = part
            .allMatches(match.group(1)!)
            .map((m) => m.group(1) ?? m.group(2)!)
            .join()
            .replaceAll("\\'", "'");
        if (!nearSentryTranslations['he']!.containsKey(key)) missing.add(key);
      }
    }
    expect(missing, isEmpty);
  });

  test('missing translation falls back to English, never throws', () {
    Translations.table = nearSentryTranslations;
    expect(trFor('he', 'a string nobody translated'),
        'a string nobody translated');
    expect(trFor('he', '{n} s', {'n': 5}), '5 שנ׳');
    expect(trFor('en', 'Save'), 'Save');
    expect(trFor('de', 'Save'), 'Speichern');
  });

  testWidgets('Hebrew locale renders right-to-left with the translated text',
      (tester) async {
    Translations.table = nearSentryTranslations;
    await tester.pumpWidget(MaterialApp(
      locale: const Locale('he'),
      supportedLocales: const [Locale('he'), Locale('en')],
      localizationsDelegates: const [
        GlobalMaterialLocalizations.delegate,
        GlobalWidgetsLocalizations.delegate,
        GlobalCupertinoLocalizations.delegate,
      ],
      home: Builder(
        builder: (context) => Scaffold(body: Text(tr(context, 'Save'))),
      ),
    ));
    expect(find.text('שמור'), findsOneWidget);
    final direction = Directionality.of(tester.element(find.text('שמור')));
    expect(direction, TextDirection.rtl);
  });
}
