#!/usr/bin/env python3
"""Dynamically patch MeloX-Android applicationId (and CI-only build tweaks) without mutating tracked git files."""
import argparse
import pathlib
import re
import sys


def main():
    parser = argparse.ArgumentParser(description="Patch MeloX-Android applicationId for CI builds.")
    parser.add_argument("package", help="Target Android applicationId (e.g. com.apple.android.music)")
    parser.add_argument("--arm64-only", action="store_true", help="Build only arm64-v8a split APK to speed up CI")
    args = parser.parse_args()

    pkg = args.package.strip()
    if not re.fullmatch(r"[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+", pkg):
        sys.exit(f"invalid package: {pkg}")

    gradle_path = pathlib.Path("android/app/build.gradle.kts")
    gradle_text = gradle_path.read_text(encoding="utf-8")

    # 1. Patch applicationId ONLY (never touch namespace)
    new_gradle, n = re.subn(
        r'(?m)^(\s*applicationId\s*=\s*")[^"]+(")',
        rf'\g<1>{pkg}\g<2>',
        gradle_text,
        count=1,
    )
    if n != 1:
        sys.exit(f"applicationId not found exactly once in {gradle_path} (found {n})")
    gradle_text = new_gradle
    print(f"[patch] applicationId -> {pkg} (namespace unchanged)")

    # 2. Optional: narrow ABI split to arm64-v8a only (cuts native OpenJTalk build time in half)
    if args.arm64_only:
        narrowed, m = re.subn(
            r'include\(\s*"arm64-v8a"\s*,\s*"armeabi-v7a"\s*\)',
            'include("arm64-v8a")',
            gradle_text,
            count=1,
        )
        if m == 1:
            gradle_text = narrowed
            print("[patch] ABI splits narrowed to arm64-v8a only")
        else:
            print("[patch] ABI split pattern not matched; keeping upstream splits as-is")

    # 3. Self-healing shim: if upstream MeloXVersion.kt references BuildConfig.BUILD_REV
    #    before build.gradle.kts defines it, inject a fallback BuildConfig.BUILD_REV = 1.
    version_kt = pathlib.Path("android/app/src/main/kotlin/com/lladlam/melox/core/MeloXVersion.kt")
    if version_kt.is_file() and "BuildConfig.BUILD_REV" in version_kt.read_text(encoding="utf-8"):
        if '"BUILD_REV"' not in gradle_text:
            rev_line = '        buildConfigField("int", "BUILD_REV", (providers.gradleProperty("meloxBuildRev").orNull?.toIntOrNull() ?: 1).toString())'
            patched_rev, r = re.subn(
                r'(?m)^(\s*buildConfigField\(\s*"boolean"\s*,\s*"UNLOCK_ORIENTATION")',
                lambda match: rev_line + "\n" + match.group(1),
                gradle_text,
                count=1,
            )
            if r == 1:
                gradle_text = patched_rev
                print("[patch] Injected fallback BuildConfig.BUILD_REV = 1 (upstream missing field)")

    gradle_path.write_text(gradle_text, encoding="utf-8")

    # 4. Patch launcher shortcut targetPackage so long-press shortcut opens the disguised package
    shortcuts_path = pathlib.Path("android/app/src/main/res/xml/shortcuts.xml")
    if shortcuts_path.is_file():
        sc_text = shortcuts_path.read_text(encoding="utf-8")
        new_sc, sn = re.subn(
            r'(android:targetPackage=")[^"]+(")',
            rf'\g<1>{pkg}\g<2>',
            sc_text,
        )
        if sn > 0 and new_sc != sc_text:
            shortcuts_path.write_text(new_sc, encoding="utf-8")
            print(f"[patch] shortcuts.xml targetPackage -> {pkg} ({sn} occurrence(s))")


if __name__ == "__main__":
    main()
