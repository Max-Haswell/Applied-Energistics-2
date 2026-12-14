#!/usr/bin/env python3
"""Download the latest stable EventHelper development JAR before building AE2."""

import hashlib
import json
import os
import re
import shutil
import tempfile
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path

OWNER = "Max-Haswell"
REPOSITORY = "EventHelper"
GAME_VERSION_PREFIX = "1.7.10-"
RELEASES_API = f"https://api.github.com/repos/{OWNER}/{REPOSITORY}/releases/latest"
USER_AGENT = "Applied-Energistics-2-dependency-updater"
ASSET_NAME = re.compile(r"^EventHelper-v.+-dev\.jar$")
SHA256 = re.compile(r"^[0-9a-fA-F]{64}$")

ROOT = Path(__file__).resolve().parents[1]
LIBRARY_DIR = ROOT / "lib"


def request(url, accept):
    headers = {"Accept": accept, "User-Agent": USER_AGENT}
    return urllib.request.urlopen(urllib.request.Request(url, headers=headers), timeout=45)


def sha256_file(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def latest_eventhelper_asset():
    try:
        with request(RELEASES_API, "application/vnd.github+json") as response:
            release = json.load(response)
    except (urllib.error.URLError, urllib.error.HTTPError, json.JSONDecodeError) as error:
        raise RuntimeError("Could not query the latest EventHelper release from GitHub") from error

    tag = release.get("tag_name", "")
    if not tag.startswith(GAME_VERSION_PREFIX) or release.get("prerelease") or release.get("draft"):
        raise RuntimeError(f"Latest EventHelper release is not a stable Minecraft 1.7.10 release: {tag!r}")

    assets = [asset for asset in release.get("assets", []) if ASSET_NAME.fullmatch(asset.get("name", ""))]
    if len(assets) != 1:
        raise RuntimeError(f"Expected one EventHelper development JAR in release {tag!r}, found {len(assets)}")

    asset = assets[0]
    download_url = asset.get("browser_download_url", "")
    parsed_url = urllib.parse.urlparse(download_url)
    expected_path_prefix = f"/{OWNER}/{REPOSITORY}/releases/download/"
    if parsed_url.scheme != "https" or parsed_url.hostname != "github.com" or not parsed_url.path.startswith(expected_path_prefix):
        raise RuntimeError("GitHub returned an unexpected URL for the EventHelper release asset")

    digest = asset.get("digest")
    expected_sha256 = None
    if digest:
        algorithm, separator, value = digest.partition(":")
        if algorithm != "sha256" or not separator or not SHA256.fullmatch(value):
            raise RuntimeError(f"Unsupported EventHelper asset digest: {digest!r}")
        expected_sha256 = value.lower()

    return tag, asset, expected_sha256


def download_asset(asset, target, expected_sha256):
    descriptor, temporary_name = tempfile.mkstemp(prefix=".eventhelper-", suffix=".download", dir=LIBRARY_DIR)
    os.close(descriptor)
    temporary = Path(temporary_name)

    try:
        try:
            with request(asset["browser_download_url"], "application/octet-stream") as response, temporary.open("wb") as output:
                shutil.copyfileobj(response, output, length=1024 * 1024)
        except (urllib.error.URLError, urllib.error.HTTPError, KeyError) as error:
            raise RuntimeError("Could not download the EventHelper release JAR from GitHub") from error

        expected_size = asset.get("size")
        if expected_size is not None and temporary.stat().st_size != expected_size:
            raise RuntimeError(
                f"Downloaded EventHelper JAR has an unexpected size: "
                f"{temporary.stat().st_size} bytes (expected {expected_size})"
            )

        try:
            with zipfile.ZipFile(temporary) as archive:
                invalid_entry = archive.testzip()
                if invalid_entry is not None:
                    raise RuntimeError(f"Downloaded EventHelper JAR is corrupt at entry {invalid_entry!r}")
        except zipfile.BadZipFile as error:
            raise RuntimeError("Downloaded EventHelper release asset is not a valid JAR") from error

        actual_sha256 = sha256_file(temporary)
        if expected_sha256 and actual_sha256 != expected_sha256:
            raise RuntimeError("Downloaded EventHelper JAR does not match GitHub's SHA-256 digest")

        if target.exists() and sha256_file(target) == actual_sha256:
            temporary.unlink()
        else:
            os.replace(temporary, target)
    finally:
        if temporary.exists():
            temporary.unlink()


def remove_old_eventhelper_jars(current_jar):
    for path in LIBRARY_DIR.glob("EventHelper-*-dev.jar"):
        if path != current_jar:
            path.unlink()


def main():
    LIBRARY_DIR.mkdir(parents=True, exist_ok=True)
    release_tag, asset, expected_sha256 = latest_eventhelper_asset()
    target = LIBRARY_DIR / asset["name"]

    if target.exists() and expected_sha256 and sha256_file(target) == expected_sha256:
        print(f"EventHelper is up to date: {release_tag} ({target.name})")
    else:
        download_asset(asset, target, expected_sha256)
        print(f"Updated EventHelper to {release_tag} ({target.name})")

    remove_old_eventhelper_jars(target)


if __name__ == "__main__":
    try:
        main()
    except RuntimeError as error:
        raise SystemExit(f"Dependency update failed: {error}") from error
