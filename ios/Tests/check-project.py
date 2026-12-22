#!/usr/bin/env python3
# This Source Code Form is subject to the terms of the Mozilla Public
# License, v. 2.0. If a copy of the MPL was not distributed with this
# file, You can obtain one at https://mozilla.org/MPL/2.0/.

"""Check the native target graph and shipping metadata without an Apple SDK."""

import json
import plistlib
import re
import struct
import xml.etree.ElementTree as ET
from pathlib import Path
from xml.parsers.expat import ExpatError

IOS = Path(__file__).resolve().parents[1]
APP = "BlackWhitePhone"
TESTS = APP + "UITests"
PROJECT = IOS / (APP + ".xcodeproj")
BUNDLE = "dev.blackwhite.phone"
EXTENSIONS = {
    "FavoritesWidget": ("widgetkit-extension", None),
    "ScreenTimeMonitor": ("deviceactivity.monitor-extension", "ScreenTimeMonitor"),
    "UsageReport": ("deviceactivityui.report-extension", None),
    "ShieldConfiguration": ("ManagedSettingsUI.shield-configuration-service", "ShieldConfigurationProvider"),
    "ShieldAction": ("ManagedSettings.shield-action-service", "ShieldActionHandler"),
}
SHARED = {
    APP: "SupportHistory Favorite FavoriteCatalog FavoriteStore FeedShieldNotice FocusIntents FocusMode FocusPolicy FocusRules "
         "FocusSwitchStatus UsageContexts UsageWindows",
    "FavoritesWidget": "Favorite FavoriteStore FocusIntents FocusSwitchStatus",
    "ScreenTimeMonitor": "FocusPolicy FocusRules",
    "ShieldConfiguration": "FeedShieldNotice FocusPolicy FocusRules",
    "UsageReport": "UsageContexts UsageWindows",
}


def check(condition, message):
    if not condition:
        raise ValueError(message)


def read_project():
    # Xcode's OpenStep plist syntax. Follow IDs, never the optional /* labels */.
    source = (PROJECT / "project.pbxproj").read_text(encoding="utf-8")
    pattern = r'//[^\n]*|/\*.*?\*/|"(?:\\.|[^"\\])*"|[\w./+-]+|\S'
    tokens = [s for s in re.findall(pattern, source, re.S) if not s.startswith(("//", "/*"))]
    tokens.reverse()

    def value():
        token = tokens.pop()
        if token == "{":
            result = {}
            while tokens[-1] != "}":
                key = value()
                check(key not in result, f"Duplicate project key {key}")
                check(tokens.pop() == "=", f"Expected '=' after {key}")
                result[key] = value()
                check(tokens.pop() == ";", f"Missing ';' after {key}")
            tokens.pop()
            return result
        if token == "(":
            items = []
            while tokens[-1] != ")":
                items.append(value())
                if tokens[-1] != ")":
                    check(tokens.pop() == ",", f"Missing ',' after {items[-1]}")
            tokens.pop()
            return items
        return json.loads(token) if token.startswith('"') else token

    project = value()
    check(not tokens, "Trailing tokens in project.pbxproj")
    return project["objects"], project["objects"][project["rootObject"]]


def check_scheme(target_ids):
    scheme = ET.parse(PROJECT / "xcshareddata/xcschemes" / (APP + ".xcscheme"))
    for ref in scheme.findall(".//BuildableReference"):
        name = ref.get("BlueprintName")
        check(ref.get("BlueprintIdentifier") == target_ids[name], f"Stale scheme reference to {name}")
    check(scheme.find(f".//BuildActionEntry[@buildForArchiving='YES']/BuildableReference[@BlueprintName='{APP}']")
          is not None, "Missing app in scheme archive action")
    check(scheme.find(f".//TestableReference[@skipped='NO']/BuildableReference[@BlueprintName='{TESTS}']")
          is not None, "UI tests missing or skipped in scheme")
    check(scheme.find("./ArchiveAction[@buildConfiguration='Release']") is not None, "Archive must use Release")


def check_metadata(name, settings):
    bundle = BUNDLE if name == APP else f"{BUNDLE}.{name}"
    check(settings["PRODUCT_BUNDLE_IDENTIFIER"] == bundle, f"{name} bundle ID must be {bundle}")
    check(settings.get("IPHONEOS_DEPLOYMENT_TARGET") == "17.4", f"{name} must target iOS 17.4")
    flags = settings.get("SWIFT_ACTIVE_COMPILATION_CONDITIONS", "")
    check(("WIDGET_EXTENSION" in flags) == (name == "FavoritesWidget"), f"{name} incorrect widget build flag")
    info = plistlib.loads((IOS / settings["INFOPLIST_FILE"]).read_bytes())
    check(info["CFBundleIdentifier"] == "$(PRODUCT_BUNDLE_IDENTIFIER)", f"{name} hard-coded bundle ID")
    entitlements = plistlib.loads((IOS / settings["CODE_SIGN_ENTITLEMENTS"]).read_bytes())
    check(entitlements.get("com.apple.developer.family-controls", False) is (name != "FavoritesWidget"),
          f"{name} incorrect Family Controls entitlement")
    shared = name in {APP, "FavoritesWidget", "ScreenTimeMonitor", "ShieldConfiguration"}
    check(entitlements.get("com.apple.security.application-groups", []) == (["group." + BUNDLE] if shared else []),
          f"{name} missing or mismatched App Group")
    if name == APP:
        check(info["CFBundlePackageType"] == "APPL", "Expected an application bundle")
        check(settings["ASSETCATALOG_COMPILER_APPICON_NAME"] == "AppIcon", "Missing app icon setting")
        check(info.get("NSPhotoLibraryAddUsageDescription", "").strip(), "Missing add-only Photos explanation")
        check(info.get("NSScreenCaptureUsageDescription", "").strip(), "Missing screen sharing explanation")
        check(any("blackwhitephone" in url["CFBundleURLSchemes"] for url in info["CFBundleURLTypes"]),
              "Missing widget URL scheme")
    else:
        check(settings["APPLICATION_EXTENSION_API_ONLY"] == settings["SKIP_INSTALL"] == "YES",
              f"{name} must be built as an app extension")
        point, principal = EXTENSIONS[name]
        extension = info["NSExtension"]
        check(info["CFBundlePackageType"] == "XPC!"
              and extension["NSExtensionPointIdentifier"] == "com.apple." + point,
              f"{name} wrong extension point or bundle type")
        expected = f"$(PRODUCT_MODULE_NAME).{principal}" if principal else None
        check(extension.get("NSExtensionPrincipalClass") == expected, f"{name} wrong principal class")
    version = info["CFBundleShortVersionString"]
    build = info["CFBundleVersion"]
    check(re.fullmatch(r"\d+(?:\.\d+){1,2}", version) and re.fullmatch(r"[1-9]\d*", build),
          f"{name} invalid release version {version} or build {build}")
    return version, build


def check_resources(resources):
    for resource in ("Privacy.md", "PrivacyInfo.xcprivacy", "Assets.xcassets"):
        check(f"{APP}/{resource}" in resources, f"{resource} missing from app resources")
    privacy = plistlib.loads((IOS / APP / "PrivacyInfo.xcprivacy").read_bytes())
    check(privacy["NSPrivacyTracking"] is False and privacy["NSPrivacyCollectedDataTypes"] == [],
          "Privacy manifest conflicts with no tracking or data collection")
    check((IOS / APP / "Privacy.md").read_text(encoding="utf-8").startswith("# Black&White Phone for iPhone"),
          "Missing bundled iPhone policy")
    check(any(api["NSPrivacyAccessedAPIType"] == "NSPrivacyAccessedAPICategoryUserDefaults"
              and "CA92.1" in api["NSPrivacyAccessedAPITypeReasons"]
              for api in privacy["NSPrivacyAccessedAPITypes"]), "Missing app preferences privacy reason")
    for api in privacy["NSPrivacyAccessedAPITypes"]:
        check(api["NSPrivacyAccessedAPITypeReasons"], f"Missing privacy reason for {api['NSPrivacyAccessedAPIType']}")
    icons = IOS / APP / "Assets.xcassets/AppIcon.appiconset"
    images = json.loads((icons / "Contents.json").read_text())["images"]
    icon = next((i for i in images if i["platform"] == "ios" and i["size"] == "1024x1024"), None)
    check(icon, "No 1024 × 1024 iOS app icon in the asset catalog")
    png = (icons / icon["filename"]).read_bytes()
    check(png.startswith(b"\x89PNG\r\n\x1a\n") and png[16:26] == struct.pack(">IIBB", 1024, 1024, 8, 2),
          "Expected a 1024 × 1024 RGB app icon without an alpha channel")


def main():
    objects, project = read_project()
    expo = json.loads((IOS.parent / "app.json").read_text())["expo"]
    check(expo["ios"]["bundleIdentifier"] == BUNDLE, "Expo and native app bundle IDs disagree")
    ids = {objects[key]["name"]: key for key in project["targets"]}
    check(len(ids) == len(project["targets"]) and set(ids) == {APP, TESTS, *EXTENSIONS},
          f"Unexpected app targets {sorted(ids)}")
    check_scheme(ids)
    paths = {}

    def walk(key, parent=Path()):
        obj = objects[key]
        path = parent / obj.get("path", "")
        if obj["isa"] == "PBXGroup":
            for child in obj["children"]:
                walk(child, path)
        else:
            paths[key] = str(path)

    walk(project["mainGroup"])

    def files(name, phase_type):
        result = []
        for key in objects[ids[name]]["buildPhases"]:
            phase = objects[key]
            if phase["isa"] == phase_type:
                if phase_type == "PBXCopyFilesBuildPhase" and phase["dstSubfolderSpec"] != "13":
                    continue
                result.extend(paths[objects[item]["fileRef"]] for item in phase["files"])
        check(len(set(result)) == len(result), f"{name} has duplicate files in {phase_type}")
        return set(result)

    shared = {file.stem for file in (IOS / "Shared").glob("*.swift")}
    assigned = {file for group in SHARED.values() for file in group.split()}
    check(shared == assigned, f"Check target assignments for shared Swift files {sorted(shared ^ assigned)}")
    check_resources(files(APP, "PBXResourcesBuildPhase"))
    embedded = files(APP, "PBXCopyFilesBuildPhase")
    check(embedded == {f"{ext}.appex" for ext in EXTENSIONS}, f"Unexpected embedded extensions {embedded}")
    dependencies = {objects[dep]["target"] for dep in objects[ids[APP]]["dependencies"]}
    check(dependencies == {ids[ext] for ext in EXTENSIONS}, "Missing or unexpected app target dependencies")
    defaults = {objects[key]["name"]: objects[key]["buildSettings"]
                for key in objects[project["buildConfigurationList"]]["buildConfigurations"]}
    versions = set()
    for name, key in ids.items():
        target = objects[key]
        expected = {str(f.relative_to(IOS)) for f in (IOS / name).rglob("*.swift")}
        expected.update(f"Shared/{file}.swift" for file in SHARED.get(name, "").split())
        if name == TESTS:
            expected = {"Tests/LauncherSmokeTests.swift"}
        sources = files(name, "PBXSourcesBuildPhase")
        for source in sources:
            check((IOS / source).is_file(), f"{name} source file does not exist: {source}")
        check(sources == expected and sources,
              f"{name} missing {sorted(expected - sources)}, extra {sorted(sources - expected)}")
        if name in EXTENSIONS:
            check(paths[target["productReference"]] == f"{name}.appex", f"Wrong product reference for {name}")
        configs = objects[target["buildConfigurationList"]]["buildConfigurations"]
        check({objects[c]["name"] for c in configs} == {"Debug", "Release"}, f"{name} missing configuration")
        for config in configs:
            config = objects[config]
            settings = {**defaults[config["name"]], **config["buildSettings"]}
            if name == TESTS:
                check(settings["TEST_TARGET_NAME"] == APP, "UI tests target the wrong app")
            else:
                versions.add(check_metadata(name, settings))
    check(len(versions) == 1, f"App and extension versions disagree: {sorted(versions)}")
    version, build = versions.pop()
    print(f"iOS project checks passed for {APP} {version} ({build}), {len(EXTENSIONS)} extensions and UI tests")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, IndexError, OSError, ET.ParseError, ExpatError, plistlib.InvalidFileException) as error:
        raise SystemExit(f"iOS project check failed: {error}") from error
