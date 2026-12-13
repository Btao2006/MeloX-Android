#!/usr/bin/env python3
"""Generate the update manifest that MeloX fetches before checking GitHub.

The JSON shape matches what MeloXUpdateClient.parseManifest already understands,
plus two optional additions a newer client can use (apkSha256 / apkBytes / assets).

Usage:
    python3 scripts/update-manifest.py --dist dist --tag 0.8.0 \
        --repo MeloX-Third/MeloX-Android \
        --public-base https://mdl.lladlam.top --out dist/latest.json
"""
from __future__ import annotations

import argparse
import hashlib
import json
import pathlib
import re
import subprocess
import sys
import urllib.request
from datetime import datetime, timezone

ABI_ORDER = ("arm64-v8a", "armeabi-v7a")


def sha256_of(path: pathlib.Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def abi_of(name: str) -> str:
    for abi in ABI_ORDER:
        if abi in name:
            return abi
    return "universal"


def release_metadata(repo: str, tag: str) -> tuple[str, str, str]:
    """Return (name, notes, publishedAt) from the GitHub API, best effort."""
    token = None
    try:
        token = subprocess.run(
            ["gh", "auth", "token"], capture_output=True, text=True, check=True
        ).stdout.strip()
    except Exception:  # noqa: BLE001 - token is optional
        pass
    request = urllib.request.Request(
        f"https://api.github.com/repos/{repo}/releases/tags/{tag}",
        headers={"Accept": "application/vnd.github+json", "User-Agent": "melox-manifest"},
    )
    if token:
        request.add_header("Authorization", f"Bearer {token}")
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            payload = json.load(response)
        return (
            payload.get("name") or tag,
            (payload.get("body") or "").strip(),
            payload.get("published_at") or datetime.now(timezone.utc).isoformat(),
        )
    except Exception as error:  # noqa: BLE001 - manifest must still be produced
        print(f"warning: cannot read release metadata: {error}", file=sys.stderr)
        return tag, "", datetime.now(timezone.utc).isoformat()


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--dist", required=True)
    parser.add_argument("--tag", required=True)
    parser.add_argument("--repo", required=True)
    parser.add_argument("--public-base", default="")
    parser.add_argument("--out", required=True)
    args = parser.parse_args()

    dist = pathlib.Path(args.dist)
    apks = sorted(
        dist.glob("*.apk"),
        key=lambda p: ABI_ORDER.index(abi_of(p.name)) if abi_of(p.name) in ABI_ORDER else 99,
    )
    if not apks:
        print("no APK found", file=sys.stderr)
        return 1

    base = args.public_base.rstrip("/")
    assets = []
    for apk in apks:
        abi = abi_of(apk.name)
        url = f"{base}/app/{args.tag}/{apk.name}" if base else apk.name
        assets.append(
            {
                "abi": abi,
                "name": apk.name,
                "url": url,
                "sha256": sha256_of(apk),
                "bytes": apk.stat().st_size,
            }
        )

    name, notes, published = release_metadata(args.repo, args.tag)
    preferred = next((a for a in assets if a["abi"] == "arm64-v8a"), assets[0])

    manifest = {
        "version": args.tag,
        "name": name,
        "notes": notes[:4000],
        "publishedAt": published,
        "pageUrl": f"https://github.com/{args.repo}/releases/tag/{args.tag}",
        "apkUrl": preferred["url"],
        "apkName": preferred["name"],
        "apkSha256": preferred["sha256"],
        "apkBytes": preferred["bytes"],
        "securityCritical": bool(re.search(r"-security$", args.tag)),
        "assets": assets,
    }

    out = pathlib.Path(args.out)
    out.write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"wrote {out} ({out.stat().st_size} bytes, {len(assets)} assets)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
