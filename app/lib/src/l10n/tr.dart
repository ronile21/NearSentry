import 'package:flutter/widgets.dart';

/// English-text-as-key translation lookup (0.1.0.43). [tr] returns the English text unless the
/// current locale has a translation; a missing key can never break a screen or hide a string.
typedef TranslationTable = Map<String, Map<String, String>>;

abstract final class Translations {
  /// language code -> English text -> translated text. Filled by `translations.dart`.
  static TranslationTable table = const <String, Map<String, String>>{};

  static String lookup(String languageCode, String english) =>
      table[languageCode]?[english] ?? english;
}

String _expand(String text, Map<String, Object?>? args) {
  if (args == null || args.isEmpty) return text;
  var result = text;
  args.forEach((key, value) {
    result = result.replaceAll('{$key}', '$value');
  });
  return result;
}

/// Translates [english] for the locale of [context].
String tr(BuildContext context, String english, [Map<String, Object?>? args]) {
  final code = Localizations.maybeLocaleOf(context)?.languageCode ?? 'en';
  return _expand(Translations.lookup(code, english), args);
}

/// Translation without a context (tests, services).
String trFor(String languageCode, String english,
        [Map<String, Object?>? args]) =>
    _expand(Translations.lookup(languageCode, english), args);
