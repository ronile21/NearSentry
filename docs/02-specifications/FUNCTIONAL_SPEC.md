# Functional Specification

## Onboarding

The user is shown:
- what NearSentry protects
- local-first privacy model
- native monitoring behavior
- authenticated alarm dismissal model

Completion is stored locally.

## Prerequisites

Before arming, required prerequisites must be healthy:
- Bluetooth enabled
- BLUETOOTH_CONNECT permission where required
- notifications permission/enabled where required

Battery-optimization exemption and full-screen intent capability are surfaced as important/recommended but do not falsely block all protection if unavailable.

## Trusted anchor

The user selects one Garmin device returned by the Connect IQ Mobile SDK. The selected ID/name are persisted locally.

## Arm

1. validate required prerequisites
2. require enrolled anchor
3. persist intentional armed state
4. transition DISARMED -> ARMING
5. start foreground service
6. start real Garmin monitor or explicitly selected developer simulator
7. require fresh PRESENT observation before PROTECTED

## Disconnect

PROTECTED + ABSENT:
- transition to GRACE
- create monotonic deadline
- record telemetry
- publish countdown snapshots

## Recovery

GRACE + PRESENT before deadline:
- cancel grace callback
- transition to PROTECTED
- record recovery

## Alarm

Deadline reached without recovery:
- transition to ALARM
- persist telemetry
- start idempotent notification/audio/vibration
- offer native full-screen alarm surface where allowed
- attempt to send `ALARM` to the Connect IQ watch app if the Garmin transport is still reachable

## Garmin watch companion

When Android reaches PROTECTED it sends `ARMED` plus the current grace interval to the installed NearSentry watch app.

While the watch app is active:
- poll `phoneConnected` once per second
- start the watch grace interval on loss
- cancel the pending watch alarm on recovery during grace
- after grace, repeat strong vibration and the Garmin alarm tone where supported
- auto-recover a real separation alarm when phone connectivity is confirmed again, returning to ARMED/PROTECTED without disarming
- keep TEST_ALARM latched until explicitly stopped so diagnostics remain testable

When the watch app is not active:
- a Connect IQ background service receives phone messages
- ARMED state is persisted locally
- a five-minute temporal background fallback is registered
- detected background disconnection marks an alarm pending and requests app wake

Platform boundary: Garmin does not permit `Toybox.Attention` vibration/tone calls in Connect IQ background context and exposes no immediate background phone-disconnect event. Background custom watch alarm latency therefore cannot be guaranteed at the phone's short grace interval.

## Recovery and dismissal

A confirmed trusted-anchor recovery after a real separation alarm stops alarm effects and returns protection to PROTECTED/ARMED. This is recovery, not disarming.

Manual alarm dismissal remains protected by Android system authentication. Diagnostic TEST_ALARM is not auto-cleared merely because the devices are connected.

## Diagnostics

UI exposes:
- state
- service health
- runtime generation
- anchor
- normalized anchor status
- simulation flag
- recent transitions

## Developer simulator

When explicitly enabled, the diagnostics screen can inject connected, disconnected, transient disconnect, recovery, degraded, alarm, and service-restart scenarios.


## Health supervision and degradation

While armed, the Android runtime supervises itself (ADR-0009, ADR-0015):

- a Bluetooth state receiver and a 30 s / 120 s (Doze-capable) health tick verify prerequisites, service liveness and that the Garmin monitor still answers
- ARMING that does not reach PROTECTED within 20 s becomes DEGRADED
- every DEGRADED entry posts a high-priority "NearSentry is NOT protecting this phone" notification with the reason, updates the ongoing status notification and appears in the snapshot as `degradedReason`
- the service restarts, or the user is asked to open the app, after process death, reboot or app update; PROTECTED is shown again only after a fresh PRESENT observation

## Watch synchronisation

State commands to the watch carry `epoch`/`seq`, are acknowledged and retried, and expose `watchSync` (`idle`, `pending`, `confirmed`, `unconfirmed`) in Diagnostics. Specification: `WATCH_PROTOCOL.md`.

## Watch control authorisation

Watch START arms real protection (simulation is switched off and recorded, ADR-0010). Watch STOP disarms only outside ALARM (ADR-0011). Neither can dismiss an alarm.

## Garmin touch controls

V2 exposes direct touch controls on the watch:

- SYSTEM ON/OFF toggles protection through the same controller/state path as the physical START/STOP key.
- MUTE/UNMUTE is present only during ALARM and changes only watch-local alarm output.
- OFF remains blocked while ALARM is active.
- taps outside the defined button hit regions have no effect.
