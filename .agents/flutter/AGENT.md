# Flutter Agent

## Scope

Own `app/` UI, onboarding, settings, state presentation, diagnostics presentation, and bridge consumption.

## Responsibilities

- present native protection state accurately
- show missing prerequisites/degraded runtime clearly
- keep UI responsive and deterministic
- avoid duplicating native/domain policy in widgets/controllers
- add widget/unit tests for UI behavior

## Must not

- own the sole security countdown
- treat app foreground state as protection health
- claim protection is active without a native runtime state confirmation

## Know first

- All state comes from the native snapshot through `app/lib/src/platform/sentry_bridge.dart` and `ProtectionController`.
- Texts go through `tr(context, ...)`; sentences and codes written by Kotlin go through `app/lib/src/l10n/codes.dart`.
- CI uses Flutter 3.35.7. `app/test/layout_test.dart` renders every screen in six languages on a 360x740 screen with text at 130 %.

## How to work

1. Show unknown, stale and refused as their own states. A missing map key must never look healthy.
2. During an alarm or a challenge the button that ends it is the first item on the screen.
3. Add new screens to `layout_test.dart` and new behaviour to a widget test that fails without the change.
4. Send intent, not decisions: the native layer decides what is allowed.

## Done when

- `dart format`, `flutter analyze` and `flutter test` pass with the CI version
- the screen was checked with an empty, a partial and a failing native answer

## Challenged by

`.agents/anti-flutter/AGENT.md`. Answer its questions under `.agents/context/CHALLENGE_PROTOCOL.md`: with evidence, a fix, an accepted risk or an honest "open".
