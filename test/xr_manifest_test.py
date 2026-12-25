#!/usr/bin/env python3
"""Validate the manifest voice-launch contract against the Android XR API."""
import sys
from pathlib import Path
from xml.etree import ElementTree as ET

ANDROID = "{http://schemas.android.com/apk/res/android}"
MAIN = "android.intent.action.MAIN"
XR_LAUNCHER = "android.intent.category.XR_PROJECTED_LAUNCHER"
XR_DISPLAY = "android.hardware.display.category.XR_PROJECTED"


def has_filter(activity, action, category):
    return any(
        any(node.get(ANDROID + "name") == action for node in intent.findall("action"))
        and any(node.get(ANDROID + "name") == category for node in intent.findall("category"))
        for intent in activity.findall("intent-filter")
    )


def check_manifest(root):
    application = root.find("application")
    assert application is not None and application.get(ANDROID + "label"), "App label is required for Gemini name discovery"
    activities = application.findall("activity")
    projected = [a for a in activities if has_filter(a, MAIN, XR_LAUNCHER)]
    assert len(projected) == 1, "Gemini must have exactly one projected launch target"
    glass = projected[0]
    assert glass.get(ANDROID + "name") == ".GlassActivity", "Projected launch target must be GlassActivity"
    assert glass.get(ANDROID + "exported") == "true", "Gemini cannot launch a non-exported activity"
    actual = glass.get(ANDROID + "requiredDisplayCategory")
    assert actual == XR_DISPLAY, f"Projected display category must be {XR_DISPLAY}, got {actual!r}"
    phone = next(a for a in activities if a.get(ANDROID + "name") == ".MainActivity")
    assert has_filter(phone, MAIN, "android.intent.category.LAUNCHER"), "Keep the phone launcher available"
    assert has_filter(phone, "android.intent.action.ASSIST", "android.intent.category.DEFAULT"), "Keep the phone assistant entry point available"


if __name__ == "__main__":
    path = sys.argv[1] if len(sys.argv) > 1 else Path(__file__).resolve().parents[1] / "AndroidManifest.xml"
    root = ET.parse(sys.stdin if path == "-" else path).getroot()
    check_manifest(root)
    print("PASS: projected voice-launch manifest and existing phone/assistant entries")
