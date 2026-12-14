#!/usr/bin/env python3
"""Install the newest compatible stable dependency JARs before the Gradle build."""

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

# The artifact patterns deliberately include the Minecraft 1.7.10 variants where a
# repository publishes releases for more than one Minecraft version.
DEPENDENCIES = (
    {
        "name": "Applied Energistics 2 (GTNH)",
        "owner": "GTNewHorizons",
        "repository": "Applied-Energistics-2-Unofficial",
        "tag_prefix": "rv3-beta-",
        # Keep the selected upstream release explicit while validating the legacy source overlays.
        "max_tag_number": 1108,
        "artifact_asset": re.compile(r"^appliedenergistics2-(?:1\.7\.10-)?rv3-beta-\d+-GTNH-dev\.jar$"),
        "source_asset": re.compile(r"^appliedenergistics2-(?:1\.7\.10-)?rv3-beta-\d+-GTNH-sources\.jar$"),
        "additional_required_assets": {
            "runtime": re.compile(r"^appliedenergistics2-(?:1\.7\.10-)?rv3-beta-\d+-GTNH\.jar$")
        },
        "cleanup_patterns": ("appliedenergistics2-rv3-beta-*.jar", "appliedenergistics2-*-rv3-beta-*.jar"),
    },
    {
        "name": "GT5-Unofficial API (required by GTNH AE2)",
        "owner": "GTNewHorizons",
        "repository": "GT5-Unofficial",
        "tag_prefix": "5.09.54.195",
        "fixed_release_tag": "5.09.54.195",
        "artifact_asset": re.compile(r"^gregtech-(?:1\.7\.10-)?5\.09\.54\.195-dev\.jar$"),
        # The 5.09.54.195 source JAR is nearly 50 MB; the build only needs the dev API JAR.
        "source_asset": None,
        "cleanup_patterns": ("gregtech-*-dev.jar", "gregtech-*-sources.jar"),
    },
    {
        "name": "GTNHLib (required by GTNH AE2)",
        "owner": "GTNewHorizons",
        "repository": "GTNHLib",
        "tag_prefix": "0.12.14",
        "fixed_release_tag": "0.12.14",
        "artifact_asset": re.compile(r"^gtnhlib-0\.12\.14-dev\.jar$"),
        "source_asset": re.compile(r"^gtnhlib-0\.12\.14-sources\.jar$"),
        "cleanup_patterns": (
            "gtnhlib-*-dev.jar",
            "gtnhlib-*-sources.jar",
            "gtnhlib-*-api.jar",
            "gtnhlib-*-dev-preshadow.jar",
        ),
    },
    {
        "name": "EventHelper",
        "owner": "Max-Haswell",
        "repository": "EventHelper",
        "tag_prefix": "1.7.10-",
        "artifact_asset": re.compile(r"^EventHelper-v.+-dev\.jar$"),
        "source_asset": None,
        "cleanup_patterns": ("EventHelper-*-dev.jar", "EventHelper-*-sources.jar", "EventHelper-*-dev-sources.jar"),
    },
    {
        "name": "CodeChickenCore",
        "owner": "GTNewHorizons",
        "repository": "CodeChickenCore",
        "tag_prefix": None,
        "artifact_asset": re.compile(r"^CodeChickenCore-.+-dev\.jar$"),
        "source_asset": re.compile(r"^CodeChickenCore-.+-sources\.jar$"),
        "cleanup_patterns": ("CodeChickenCore-*-dev.jar", "CodeChickenCore-*-sources.jar"),
    },
    {
        "name": "NotEnoughItems (GTNH)",
        "owner": "GTNewHorizons",
        "repository": "NotEnoughItems",
        "tag_prefix": "2.9.27-GTNH",
        "fixed_release_tag": "2.9.27-GTNH",
        "artifact_asset": re.compile(r"^NotEnoughItems-.+-dev\.jar$"),
        "source_asset": re.compile(r"^NotEnoughItems-.+-sources\.jar$"),
        "cleanup_patterns": ("NotEnoughItems-*-dev.jar", "NotEnoughItems-*-sources.jar", "NotEnoughItems-*-dev-sources.jar"),
    },
    {
        "name": "ForgeMultipart (GTNH)",
        "owner": "GTNewHorizons",
        "repository": "ForgeMultipart",
        "tag_prefix": None,
        "artifact_asset": re.compile(r"^ForgeMultipart-.+-dev\.jar$"),
        "source_asset": re.compile(r"^ForgeMultipart-.+-sources\.jar$"),
        "cleanup_patterns": ("ForgeMultipart-*-dev.jar", "ForgeMultipart-*-sources.jar", "ForgeMultipart-*-dev-sources.jar"),
    },
    {
        "name": "Waila (GTNH)",
        "owner": "GTNewHorizons",
        "repository": "waila",
        "tag_prefix": None,
        "artifact_asset": re.compile(r"^Waila-.+-dev\.jar$"),
        "source_asset": re.compile(r"^Waila-.+-sources\.jar$"),
        "cleanup_patterns": ("Waila-*-dev.jar", "Waila-*-sources.jar", "Waila-*-dev-sources.jar"),
    },
    {
        "name": "BuildCraft (GTNH)",
        "owner": "GTNewHorizons",
        "repository": "BuildCraft",
        "tag_prefix": None,
        "artifact_asset": re.compile(r"^buildcraft-.+-dev\.jar$"),
        "source_asset": re.compile(r"^buildcraft-.+-sources\.jar$"),
        "cleanup_patterns": ("buildcraft-*-dev.jar", "buildcraft-*-sources.jar", "buildcraft-*-dev-sources.jar"),
    },
    {
        "name": "IndustrialCraft 2",
        "owner": "Max-Haswell",
        "repository": "Industrial-Craft-2",
        "tag_prefix": "v2.",
        "artifact_asset": re.compile(r"^Industrial\.Craft\.2-v2\..+-dev\.jar$"),
        "source_asset": re.compile(r"^Industrial\.Craft\.2-v2\..+-sources\.jar$"),
        "cleanup_patterns": (
            "Industrial.Craft.2-v*-dev.jar",
            "Industrial.Craft.2-v*-sources.jar",
            "industrial-craft-2-*-dev.jar",
            "industrial-craft-2-*-dev-sources.jar",
            "industrialcraft-2-*-dev.jar",
            "industrialcraft-2-*-dev-sources.jar",
        ),
    },
    {
        "name": "Mekanism Community Edition API (1.7.10)",
        "owner": "Thorfusion",
        "repository": "Mekanism-Community-Edition",
        "tag_prefix": None,
        "artifact_asset": re.compile(r"^Mekanism-Community-Edition-1\.7\.10-.+-API\.jar$"),
        "source_asset": None,
        "cleanup_patterns": (
            "Mekanism-Community-Edition-1.7.10-*-API.jar",
            "MekanismAPI-1.7.10-*-dev.jar",
            "MekanismAPI-1.7.10-*-sources.jar",
            "MekanismAPI-1.7.10-*-dev-sources.jar",
        ),
    },
)

PINNED_ARTIFACTS = (
    ("DragonAPI-1.7.10-V33b.jar", "b4f66b0ab76507c8e807c0d39e7a3f50fb46cfbbe4d44a44ca94c527f3ca439c"),
    ("RotaryCraftAPI-1.7.1-V13a-dev.jar", "614b2fd1ef4d4c17351e9b826cb196d329800f0edea6288b6a352f1aba786402"),
)


def request(url, accept):
    headers = {"Accept": accept, "User-Agent": USER_AGENT}
    if urllib.parse.urlparse(url).hostname == "api.github.com":
        token = os.environ.get("GITHUB_TOKEN")
        if token:
            headers["Authorization"] = f"Bearer {token}"
    http_request = urllib.request.Request(url, headers=headers)
    retryable_statuses = {408, 425, 429, 500, 502, 503, 504}

    for attempt in range(4):
        try:
            return urllib.request.urlopen(http_request, timeout=45)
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


def fetch_json(url, dependency_name):
    try:
        with request(url, "application/vnd.github+json") as response:
            return json.load(response)
    except (urllib.error.URLError, urllib.error.HTTPError, json.JSONDecodeError) as error:
        raise RuntimeError(f"Could not query {dependency_name} releases from GitHub") from error


def sha256_file(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def validate_pinned_artifacts():
    for filename, expected_digest in PINNED_ARTIFACTS:
        path = LIBRARY_DIR / filename
        if not path.is_file():
            raise RuntimeError(f"Required pinned dependency is missing: {path}")

        try:
            with zipfile.ZipFile(path) as archive:
                invalid_entry = archive.testzip()
                if invalid_entry is not None:
                    raise RuntimeError(f"Pinned dependency {filename} is corrupt at {invalid_entry!r}")
        except zipfile.BadZipFile as error:
            raise RuntimeError(f"Pinned dependency {filename} is not a valid JAR") from error

        actual_digest = sha256_file(path)
        if actual_digest != expected_digest:
            raise RuntimeError(f"Pinned dependency {filename} does not match its expected SHA-256 digest")
        print(f"Pinned dependency verified: {filename}")


def release_assets(dependency, release):
    if release.get("draft") or release.get("prerelease"):
        return None

    tag = release.get("tag_name", "")
    tag_prefix = dependency["tag_prefix"]
    if tag_prefix and not tag.startswith(tag_prefix):
        return None

    max_tag_number = dependency.get("max_tag_number")
    if max_tag_number is not None:
        version_match = re.fullmatch(r"rv3-beta-(\d+)-GTNH", tag)
        if version_match is None or int(version_match.group(1)) > max_tag_number:
            return None

    assets = release.get("assets", [])
    artifact_pattern = dependency["artifact_asset"]
    artifacts = [asset for asset in assets if artifact_pattern.fullmatch(asset.get("name", ""))]
    if not artifacts:
        return None
    if len(artifacts) != 1:
        raise RuntimeError(
            f"Expected one compatible JAR for {dependency['name']} release {tag!r}, found {len(artifacts)}"
        )

    selected_assets = {"artifact": artifacts[0]}
    source_pattern = dependency["source_asset"]
    if source_pattern is not None:
        sources = [asset for asset in assets if source_pattern.fullmatch(asset.get("name", ""))]
        if len(sources) > 1:
            raise RuntimeError(
                f"Expected at most one source JAR for {dependency['name']} release {tag!r}, found {len(sources)}"
            )
        if sources:
            selected_assets["sources"] = sources[0]

    for asset_key, pattern in dependency.get("additional_required_assets", {}).items():
        matches = [asset for asset in assets if pattern.fullmatch(asset.get("name", ""))]
        if len(matches) != 1:
            raise RuntimeError(
                f"Expected one {asset_key} JAR for {dependency['name']} release {tag!r}, found {len(matches)}"
            )
        selected_assets[asset_key] = matches[0]

    expected_path_prefix = f"/{dependency['owner']}/{dependency['repository']}/releases/download/"
    for asset in selected_assets.values():
        parsed_url = urllib.parse.urlparse(asset.get("browser_download_url", ""))
        if (
            parsed_url.scheme != "https"
            or parsed_url.hostname != "github.com"
            or not parsed_url.path.startswith(expected_path_prefix)
        ):
            raise RuntimeError(f"GitHub returned an unexpected URL for a {dependency['name']} release asset")

    return selected_assets


def latest_release(dependency):
    owner = dependency["owner"]
    repository = dependency["repository"]
    api_root = f"https://api.github.com/repos/{owner}/{repository}/releases"

    fixed_tag = dependency.get("fixed_release_tag")
    if fixed_tag is not None:
        encoded_tag = urllib.parse.quote(fixed_tag, safe="")
        release = fetch_json(f"{api_root}/tags/{encoded_tag}", dependency["name"])
        assets = release_assets(dependency, release)
        if assets is None:
            raise RuntimeError(
                f"Pinned {dependency['name']} release {fixed_tag!r} lacks the required JAR assets"
            )
        return release["tag_name"], assets

    # Prefer GitHub's marked latest release when it contains the right target
    # artifact. Mekanism CE also publishes 1.12.2, so it falls back to the newest
    # stable release that has the requested 1.7.10 API JAR.
    latest_url = f"{api_root}/latest"
    try:
        latest = fetch_json(latest_url, dependency["name"])
    except RuntimeError as error:
        cause = error.__cause__
        if not isinstance(cause, urllib.error.HTTPError) or cause.code != 404:
            raise
        latest = None

    if latest is not None:
        assets = release_assets(dependency, latest)
        if assets is not None:
            return latest["tag_name"], assets

    page = 1
    while True:
        releases_url = f"{api_root}?per_page=100&page={page}"
        releases = fetch_json(releases_url, dependency["name"])
        for release in releases:
            assets = release_assets(dependency, release)
            if assets is not None:
                return release["tag_name"], assets
        if len(releases) < 100:
            break
        page += 1

    raise RuntimeError(
        f"No stable {dependency['name']} release has an asset matching "
        f"{dependency['artifact_asset'].pattern!r}"
    )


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
    artifact_names = ", ".join(path.name for path in installed_files)
    print(f"{dependency['name']} release selected: {release_tag} ({artifact_names})")


def main():
    LIBRARY_DIR.mkdir(parents=True, exist_ok=True)
    validate_pinned_artifacts()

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
