#!/usr/bin/env python3
"""Resolve and install the latest stable build JARs for selected dependencies."""

import hashlib
import json
import os
import re
import shutil
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path

USER_AGENT = "Applied-Energistics-2-dependency-updater"
SHA256 = re.compile(r"^[0-9a-fA-F]{64}$")
ROOT = Path(__file__).resolve().parents[1]
LIBRARY_DIR = ROOT / "lib"

DEPENDENCIES = (
    {
        "name": "EventHelper",
        "owner": "Max-Haswell",
        "repository": "EventHelper",
        "tag_prefix": "1.7.10-",
        "dev_asset": re.compile(r"^EventHelper-v.+-dev\.jar$"),
        "source_asset": None,
        "cleanup_patterns": ("EventHelper-*-dev.jar",),
    },
    {
        "name": "CodeChickenCore",
        "owner": "GTNewHorizons",
        "repository": "CodeChickenCore",
        "tag_prefix": None,
        "dev_asset": re.compile(r"^CodeChickenCore-.+-dev\.jar$"),
        "source_asset": re.compile(r"^CodeChickenCore-.+-sources\.jar$"),
        "cleanup_patterns": (
            "CodeChickenCore-*-dev.jar",
            "CodeChickenCore-*-sources.jar",
        ),
    },
)


def request(url, accept):
    headers = {"Accept": accept, "User-Agent": USER_AGENT}
    request = urllib.request.Request(url, headers=headers)
    retryable_statuses = {408, 425, 429, 500, 502, 503, 504}

    for attempt in range(4):
        try:
            return urllib.request.urlopen(request, timeout=45)
        except urllib.error.HTTPError as error:
            if error.code not in retryable_statuses or attempt == 3:
                raise
            error.close()
        except urllib.error.URLError:
            if attempt == 3:
                raise

        delay = 2 ** attempt
        print(f"Transient GitHub request failure; retrying in {delay}s (attempt {attempt + 2}/4).")
        time.sleep(delay)

    raise RuntimeError("GitHub request retry loop ended unexpectedly")


def sha256_file(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def latest_release(dependency):
    owner = dependency["owner"]
    repository = dependency["repository"]
    api_url = f"https://api.github.com/repos/{owner}/{repository}/releases/latest"
    try:
        with request(api_url, "application/vnd.github+json") as response:
            release = json.load(response)
    except (urllib.error.URLError, urllib.error.HTTPError, json.JSONDecodeError) as error:
        raise RuntimeError(f"Could not query the latest {dependency['name']} release from GitHub") from error

    tag = release.get("tag_name", "")
    tag_prefix = dependency["tag_prefix"]
    if release.get("prerelease") or release.get("draft") or (tag_prefix and not tag.startswith(tag_prefix)):
        raise RuntimeError(f"Latest {dependency['name']} release is not a supported stable release: {tag!r}")

    selected_assets = {}
    for asset_kind in ("dev_asset", "source_asset"):
        pattern = dependency[asset_kind]
        if pattern is None:
            continue
        matches = [asset for asset in release.get("assets", []) if pattern.fullmatch(asset.get("name", ""))]
        is_required = asset_kind == "dev_asset"
        if len(matches) > 1 or (is_required and len(matches) != 1):
            raise RuntimeError(
                f"Expected one {asset_kind.replace('_', ' ')} for {dependency['name']} "
                f"release {tag!r}, found {len(matches)}"
            )
        if matches:
            selected_assets[asset_kind] = matches[0]

    if "dev_asset" not in selected_assets:
        raise RuntimeError(f"No development JAR found in {dependency['name']} release {tag!r}")

    expected_path_prefix = f"/{owner}/{repository}/releases/download/"
    for asset in selected_assets.values():
        parsed_url = urllib.parse.urlparse(asset.get("browser_download_url", ""))
        if (
            parsed_url.scheme != "https"
            or parsed_url.hostname != "github.com"
            or not parsed_url.path.startswith(expected_path_prefix)
        ):
            raise RuntimeError(f"GitHub returned an unexpected URL for a {dependency['name']} release asset")

    return tag, selected_assets


def expected_digest(asset):
    digest = asset.get("digest")
    if not digest:
        return None
    algorithm, separator, value = digest.partition(":")
    if algorithm != "sha256" or not separator or not SHA256.fullmatch(value):
        raise RuntimeError(f"Unsupported dependency asset digest: {digest!r}")
    return value.lower()


def install_asset(dependency_name, asset):
    target = LIBRARY_DIR / asset["name"]
    digest = expected_digest(asset)
    if target.exists() and digest and sha256_file(target) == digest:
        print(f"{dependency_name} asset is already current: {target.name}")
        return target

    descriptor, temporary_name = tempfile.mkstemp(prefix=".dependency-", suffix=".download", dir=LIBRARY_DIR)
    os.close(descriptor)
    temporary = Path(temporary_name)

    try:
        try:
            with request(asset["browser_download_url"], "application/octet-stream") as response:
                with temporary.open("wb") as output:
                    shutil.copyfileobj(response, output, length=1024 * 1024)
        except (urllib.error.URLError, urllib.error.HTTPError, KeyError) as error:
            raise RuntimeError(
                f"Could not download {dependency_name} asset {asset.get('name', '')}: {error}"
            ) from error

        expected_size = asset.get("size")
        if expected_size is not None and temporary.stat().st_size != expected_size:
            raise RuntimeError(
                f"Downloaded {dependency_name} asset has an unexpected size: "
                f"{temporary.stat().st_size} bytes (expected {expected_size})"
            )

        try:
            with zipfile.ZipFile(temporary) as archive:
                invalid_entry = archive.testzip()
                if invalid_entry is not None:
                    raise RuntimeError(f"Downloaded {dependency_name} JAR is corrupt at {invalid_entry!r}")
        except zipfile.BadZipFile as error:
            raise RuntimeError(f"Downloaded {dependency_name} asset is not a valid JAR") from error

        actual_digest = sha256_file(temporary)
        if digest and actual_digest != digest:
            raise RuntimeError(f"Downloaded {dependency_name} asset does not match GitHub's SHA-256 digest")

        if target.exists() and sha256_file(target) == actual_digest:
            temporary.unlink()
        else:
            os.replace(temporary, target)
        print(f"Installed {dependency_name} asset: {target.name}")
    finally:
        if temporary.exists():
            temporary.unlink()

    return target


def remove_old_assets(dependency, current_files):
    current_files = set(current_files)
    for pattern in dependency["cleanup_patterns"]:
        for path in LIBRARY_DIR.glob(pattern):
            if path not in current_files:
                path.unlink()


def update_dependency(dependency):
    release_tag, assets = latest_release(dependency)
    installed_files = [install_asset(dependency["name"], asset) for asset in assets.values()]
    remove_old_assets(dependency, installed_files)
    print(f"{dependency['name']} release selected: {release_tag}")


def main():
    LIBRARY_DIR.mkdir(parents=True, exist_ok=True)
    for dependency in DEPENDENCIES:
        update_dependency(dependency)

    # GTNH's CodeChickenCore release bundles CodeChickenLib, so no standalone CCL JAR is used.
    for path in LIBRARY_DIR.glob("CodeChickenLib-*.jar"):
        path.unlink()
    print("Standalone CodeChickenLib JARs removed; using the copy bundled in GTNH CodeChickenCore.")


if __name__ == "__main__":
    try:
        main()
    except RuntimeError as error:
        raise SystemExit(f"Dependency update failed: {error}") from error
