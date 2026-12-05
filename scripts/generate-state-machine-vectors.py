#!/usr/bin/env python3
"""Regenerates docs/02-specifications/state_machine_vectors.json.

The expected outcome of every (state, event) pair is written down explicitly in
EXPECTED below; every pair that is not listed is, by specification, "event not
accepted, state unchanged". The Dart reference engine and the Kotlin enforcement
engine are both verified against the generated file, so the table here is the
independent oracle (ADR-0016). Run from the repository root.
"""
import json
import pathlib

STATES = {
    # name: (variant, setup events)
    "disarmed": ("", []),
    "arming": ("", ["arm"]),
    "protected": ("", ["arm", "anchor_present"]),
    "grace": ("", ["arm", "anchor_present", "anchor_absent"]),
    "alarm": ("", ["arm", "anchor_present", "anchor_absent", "grace_expired_due"]),
    "degraded": ("", ["arm", "anchor_present", "degraded"]),
    "challenge": ("", ["arm", "anchor_present", "radio_off"]),
    "flight": ("", ["arm", "anchor_present", "declare_flight"]),
}
# ARMING reached by re-validation (after DEGRADED / FLIGHT) behaves differently from a fresh arm.
REVALIDATING = ("arming", "revalidating", ["arm", "anchor_present", "degraded", "runtime_recovered"])

EVENTS = [
    "arm", "disarm", "anchor_present", "anchor_absent", "grace_expired_early",
    "grace_expired_due", "degraded", "runtime_recovered", "authenticated_dismissal",
    "service_restarted", "radio_off", "radio_on", "challenge_confirmed",
    "challenge_expired", "declare_flight", "revalidation_expired", "flight_expired",
]

T, F = True, False
EXPECTED = {
    ("disarmed", "arm"): ("arming", T),
    ("disarmed", "disarm"): ("disarmed", T),

    ("arming", "disarm"): ("disarmed", T),
    ("arming", "anchor_present"): ("protected", T),
    ("arming", "anchor_absent"): ("disarmed", T),
    ("arming", "degraded"): ("degraded", T),
    ("arming", "service_restarted"): ("degraded", T),
    ("arming", "radio_off"): ("degraded", T),

    ("arming/revalidating", "disarm"): ("disarmed", T),
    ("arming/revalidating", "anchor_present"): ("protected", T),
    ("arming/revalidating", "anchor_absent"): ("arming", T),
    ("arming/revalidating", "degraded"): ("degraded", T),
    ("arming/revalidating", "service_restarted"): ("degraded", T),
    ("arming/revalidating", "radio_off"): ("challenge", T),
    ("arming/revalidating", "revalidation_expired"): ("alarm", T),

    ("protected", "disarm"): ("disarmed", T),
    ("protected", "anchor_present"): ("protected", T),
    ("protected", "anchor_absent"): ("grace", T),
    ("protected", "degraded"): ("degraded", T),
    ("protected", "service_restarted"): ("degraded", T),
    ("protected", "radio_off"): ("challenge", T),
    ("protected", "declare_flight"): ("flight", T),

    ("grace", "disarm"): ("disarmed", T),
    ("grace", "anchor_present"): ("protected", T),
    ("grace", "anchor_absent"): ("grace", T),
    ("grace", "grace_expired_early"): ("grace", T),
    ("grace", "grace_expired_due"): ("alarm", T),
    ("grace", "degraded"): ("alarm", T),            # D-1
    ("grace", "service_restarted"): ("alarm", T),   # D-1
    ("grace", "radio_off"): ("challenge", T),

    ("alarm", "authenticated_dismissal"): ("disarmed", T),
    # alarm + anchor_present: stays ALARM under the default policy (D-2); see AUTO_CLEAR below.

    ("degraded", "disarm"): ("disarmed", T),
    ("degraded", "degraded"): ("degraded", T),
    ("degraded", "runtime_recovered"): ("arming", T),
    ("degraded", "service_restarted"): ("arming", T),

    ("challenge", "challenge_confirmed"): ("flight", T),
    ("challenge", "challenge_expired"): ("alarm", T),
    ("challenge", "anchor_present"): ("protected", T),

    # flight + anchor_present: ignored on purpose (declared flight ends only via radio_on / expiry / disarm).
    ("flight", "radio_on"): ("arming", T),
    ("flight", "flight_expired"): ("challenge", T),
    ("flight", "disarm"): ("disarmed", T),
}


def vector(state, variant, setup, event, to, accepted, policy=None):
    entry = {"from": state}
    if variant:
        entry["variant"] = variant
    entry["setup"] = setup
    entry["event"] = event
    if policy:
        entry["policy"] = policy
    entry["to"] = to
    entry["accepted"] = accepted
    return entry


vectors = []
rows = [(s, v, setup) for s, (v, setup) in STATES.items()]
rows.insert(2, REVALIDATING)
for state, variant, setup in rows:
    key = f"{state}/{variant}" if variant else state
    for event in EVENTS:
        to, accepted = EXPECTED.get((key, event), (state, F))
        vectors.append(vector(state, variant, setup, event, to, accepted))

# D-2: with the "auto clear" policy a returning anchor clears a real alarm (0.0.0.1 behaviour).
alarm_setup = STATES["alarm"][1]
vectors.append(vector("alarm", "", alarm_setup, "anchor_present", "protected", T, "auto_clear"))
vectors.append(vector("alarm", "", alarm_setup, "authenticated_dismissal", "disarmed", T, "auto_clear"))

doc = {
    "description": (
        "Cross-implementation conformance vectors for the protection state machine. "
        "Setup events run at t=0ms (arm), 1ms (anchor_present), 100ms (anchor_absent, degraded, radio_off, "
        "declare_flight), 200ms (runtime_recovered) and 3100ms (grace_expired_due); grace period 3000ms "
        "(deadline 3100ms); the tested event runs at t=5000ms except grace_expired_early (3099ms) and "
        "grace_expired_due (3100ms). 'variant: revalidating' is ARMING entered by re-validation "
        "(DEGRADED -> ARMING), which must never silently disarm. 'policy: auto_clear' enables the optional "
        "'anchor return clears alarm' setting (D-2); the default requires authentication. "
        "Both packages/domain (Dart) and native/android (Kotlin) must satisfy every vector. "
        "Generated by scripts/generate-state-machine-vectors.py."
    ),
    "gracePeriodMs": 3000,
    "vectors": vectors,
}
path = pathlib.Path(__file__).resolve().parent.parent / "docs/02-specifications/state_machine_vectors.json"
path.write_text(json.dumps(doc, indent=1) + "\n")
print(f"{len(vectors)} vectors written to {path}")
