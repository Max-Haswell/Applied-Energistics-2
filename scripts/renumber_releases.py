#!/usr/bin/env python3
"""Renumber the historical v1108-GTNH releases v10-v26 to v1-v17.

This is a one-time, resumable GitHub migration. It preserves each release's
code and commit, updates JAR manifest versions and asset names, and removes
CI-only dependency refreshes from release notes.
"""

from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path
from typing import Any


REPOSITORY = "Max-Haswell/Applied-Energistics-2"
TAG_PREFIX = "v1108-GTNH-v"
ARTIFACT_PREFIX = "Applied.Energistics.2-rv3-beta-v1108-GTNH-v"
FIRST_OLD_RELEASE = 10
LAST_OLD_RELEASE = 26
RELEASE_OFFSET = 9

TAG_PATTERN = re.compile(r"^v1108-GTNH-v(\d+)$")
ASSET_PATTERN = re.compile(
    r"^Applied\.Energistics\.2-rv3-beta-v1108-GTNH-v(?P<number>\d+)-(?P<variant>client|server)\.jar$"
)
VERSION_IN_TEXT = re.compile(r"(?P<prefix>rv3-beta-)?v1108-GTNH-v(?P<number>\d+)")
CHANGE_ROW = re.compile(r"^(\|\s*)\d+(\s*\|)")
DEPENDENCY_REFRESH_NOTE = re.compile(
    r"(?:Обновлены JAR-зависимости из сборки \d+\.?|"
    r"Update dependency JARs from build \d+(?: \[skip ci\])?)",
    re.IGNORECASE,
)


def run(command: list[str], *, capture_output: bool = True) -> subprocess.CompletedProcess[str]:
    result = subprocess.run(command, text=True, capture_output=capture_output)
    if result.returncode != 0:
        if result.stdout:
            print(result.stdout, file=sys.stderr, end="")
        if result.stderr:
            print(result.stderr, file=sys.stderr, end="")
        raise subprocess.CalledProcessError(result.returncode, command)
    return result


def api_request(endpoint: str, method: str = "GET", payload: dict[str, Any] | None = None) -> Any:
    command = ["gh", "api", "--method", method, endpoint]
    if payload is not None:
        with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", suffix=".json") as request_body:
            json.dump(payload, request_body, ensure_ascii=False)
            request_body.flush()
            command.extend(["--input", request_body.name])
            result = run(command)
    else:
        result = run(command)

    if not result.stdout.strip():
        return None
    return json.loads(result.stdout)


def api_delete_if_present(endpoint: str) -> None:
    command = ["gh", "api", "--method", "DELETE", endpoint]
    result = subprocess.run(command, text=True, capture_output=True)
    if result.returncode == 0:
        return
    if "404" in result.stderr or "Not Found" in result.stderr:
        return
    if result.stdout:
        print(result.stdout, file=sys.stderr, end="")
    if result.stderr:
        print(result.stderr, file=sys.stderr, end="")
    raise subprocess.CalledProcessError(result.returncode, command)


def get_releases() -> list[dict[str, Any]]:
    response = api_request(f"repos/{REPOSITORY}/releases?per_page=100")
    if not isinstance(response, list):
        raise RuntimeError("GitHub returned an unexpected release list")

    releases = [
        release
        for release in response
        if not release.get("draft") and TAG_PATTERN.fullmatch(release.get("tag_name", ""))
    ]
    releases.sort(key=lambda release: (release.get("published_at") or "", release["id"]))
    expected_count = LAST_OLD_RELEASE - FIRST_OLD_RELEASE + 1
    if len(releases) != expected_count:
        raise RuntimeError(
            f"Expected {expected_count} published {TAG_PREFIX}<n> releases, found {len(releases)}"
        )
    return releases


def old_tag(old_number: int) -> str:
    return f"{TAG_PREFIX}{old_number}"


def new_tag(old_number: int) -> str:
    return f"{TAG_PREFIX}{old_number - RELEASE_OFFSET}"


def artifact_name(number: int, variant: str) -> str:
    return f"{ARTIFACT_PREFIX}{number}-{variant}.jar"


def translate_release_references(text: str) -> str:
    def translate(match: re.Match[str]) -> str:
        number = int(match.group("number"))
        if FIRST_OLD_RELEASE <= number <= LAST_OLD_RELEASE:
            number -= RELEASE_OFFSET
        return f"{match.group('prefix') or ''}{TAG_PREFIX}{number}"

    return VERSION_IN_TEXT.sub(translate, text)


def rewrite_release_body(body: str) -> tuple[str, int]:
    """Remove dependency-refresh rows and make the remaining table numbering contiguous."""
    output: list[str] = []
    change_number = 0
    removed_rows = 0

    for line in body.splitlines(keepends=True):
        if CHANGE_ROW.match(line):
            if DEPENDENCY_REFRESH_NOTE.search(line):
                removed_rows += 1
                continue
            change_number += 1
            line = CHANGE_ROW.sub(
                lambda match: f"{match.group(1)}{change_number}{match.group(2)}", line, count=1
            )
        output.append(line)

    return translate_release_references("".join(output)), removed_rows


def rewrite_manifest(manifest: bytes, old_number: int) -> bytes:
    """Set the JAR's Implementation-Version to the renumbered release."""
    target_version = f"rv3-beta-v1108-GTNH-v{old_number - RELEASE_OFFSET}".encode("ascii")
    accepted_versions = {
        f"rv3-beta-v1108-GTNH-v{old_number}".encode("ascii"),
        target_version,
    }
    newline = b"\r\n" if b"\r\n" in manifest else b"\n"
    lines = manifest.splitlines(keepends=True)

    main_section_end = len(lines)
    for index, line in enumerate(lines):
        if line.rstrip(b"\r\n") == b"":
            main_section_end = index
            break

    implementation_lines = [
        index
        for index, line in enumerate(lines[:main_section_end])
        if line.partition(b":")[0].lower() == b"implementation-version"
    ]
    if len(implementation_lines) > 1:
        raise RuntimeError("JAR manifest has multiple Implementation-Version attributes")

    if implementation_lines:
        index = implementation_lines[0]
        key, separator, value = lines[index].partition(b":")
        if not separator:
            raise RuntimeError("Malformed Implementation-Version manifest attribute")
        current_version = value.strip()
        if current_version not in accepted_versions:
            raise RuntimeError(
                "Unexpected JAR Implementation-Version: "
                f"{current_version.decode('ascii', errors='replace')}"
            )
        line_ending = b"\r\n" if lines[index].endswith(b"\r\n") else b"\n"
        lines[index] = key + b": " + target_version + line_ending
    else:
        manifest_version_lines = [
            index
            for index, line in enumerate(lines[:main_section_end])
            if line.partition(b":")[0].lower() == b"manifest-version"
        ]
        if not manifest_version_lines:
            raise RuntimeError("JAR manifest is missing Manifest-Version")
        insertion_point = manifest_version_lines[0] + 1
        lines.insert(insertion_point, b"Implementation-Version: " + target_version + newline)

    return b"".join(lines)


def is_signature_file(name: str) -> bool:
    upper_name = name.upper()
    if not upper_name.startswith("META-INF/"):
        return False
    basename = upper_name.rsplit("/", 1)[-1]
    return basename.startswith("SIG-") or basename.endswith((".SF", ".RSA", ".DSA", ".EC"))


def rewrite_jar(source_path: Path, output_path: Path, old_number: int) -> None:
    with zipfile.ZipFile(source_path, "r") as source:
        if source.testzip() is not None:
            raise RuntimeError(f"Corrupt input JAR: {source_path.name}")
        manifest_names = [
            info.filename
            for info in source.infolist()
            if info.filename.upper() == "META-INF/MANIFEST.MF"
        ]
        if len(manifest_names) != 1:
            raise RuntimeError(f"Expected one META-INF/MANIFEST.MF in {source_path.name}")

        signed_entries = [info.filename for info in source.infolist() if is_signature_file(info.filename)]
        if signed_entries:
            raise RuntimeError(
                f"Refusing to modify signed JAR {source_path.name}: {', '.join(signed_entries)}"
            )

        manifest_name = manifest_names[0]
        rewritten_manifest = rewrite_manifest(source.read(manifest_name), old_number)
        output_path.parent.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(output_path, "w") as destination:
            destination.comment = source.comment
            for info in source.infolist():
                data = rewritten_manifest if info.filename == manifest_name else source.read(info)
                destination.writestr(info, data)

    with zipfile.ZipFile(output_path, "r") as result:
        if result.testzip() is not None:
            raise RuntimeError(f"Repacked JAR failed ZIP validation: {output_path.name}")
        manifest = result.read(manifest_name)
        expected = f"Implementation-Version: rv3-beta-v1108-GTNH-v{old_number - RELEASE_OFFSET}".encode(
            "ascii"
        )
        if expected not in manifest:
            raise RuntimeError(f"Repacked JAR has the wrong Implementation-Version: {output_path.name}")


def get_release(release_id: int) -> dict[str, Any]:
    return api_request(f"repos/{REPOSITORY}/releases/{release_id}")


def get_ref_map() -> dict[str, str]:
    refs = api_request(f"repos/{REPOSITORY}/git/matching-refs/tags/{TAG_PREFIX}")
    if not isinstance(refs, list):
        raise RuntimeError("GitHub returned an unexpected tag reference list")
    return {
        ref["ref"].removeprefix("refs/tags/"): ref["object"]["sha"]
        for ref in refs
    }


def validate_release_assets(release: dict[str, Any], old_number: int, new_number: int) -> None:
    allowed_names = {
        artifact_name(old_number, variant) for variant in ("client", "server")
    } | {
        artifact_name(new_number, variant) for variant in ("client", "server")
    }
    names = [asset["name"] for asset in release.get("assets", [])]
    unexpected = sorted(set(names) - allowed_names)
    if unexpected:
        raise RuntimeError(
            f"Release {release['tag_name']} has unexpected assets: {', '.join(unexpected)}"
        )
    if len(names) != len(set(names)):
        raise RuntimeError(f"Release {release['tag_name']} contains duplicate asset names")

    for variant in ("client", "server"):
        if artifact_name(old_number, variant) not in names and artifact_name(new_number, variant) not in names:
            raise RuntimeError(
                f"Release {release['tag_name']} is missing its {variant} JAR"
            )


def validate_migration_state(releases: list[dict[str, Any]], refs: dict[str, str]) -> None:
    valid_ref_names = {
        old_tag(number) for number in range(FIRST_OLD_RELEASE, LAST_OLD_RELEASE + 1)
    } | {
        new_tag(number) for number in range(FIRST_OLD_RELEASE, LAST_OLD_RELEASE + 1)
    }
    unexpected_refs = sorted(set(refs) - valid_ref_names)
    if unexpected_refs:
        raise RuntimeError(
            f"Unexpected tags in the release sequence: {', '.join(unexpected_refs)}"
        )

    for index, release in enumerate(releases):
        old_number = FIRST_OLD_RELEASE + index
        new_number = index + 1
        expected_old_tag = old_tag(old_number)
        expected_new_tag = new_tag(old_number)
        if release.get("tag_name") not in (expected_old_tag, expected_new_tag):
            raise RuntimeError(
                f"Unexpected tag at release position {index + 1}: {release.get('tag_name')} "
                f"(expected {expected_old_tag} or {expected_new_tag})"
            )
        if release.get("prerelease"):
            raise RuntimeError(f"Refusing to renumber prerelease {release['tag_name']}")
        if not release.get("published_at"):
            raise RuntimeError(f"Release {release['tag_name']} is not published")

        current_tag = release["tag_name"]
        target_sha = refs.get(current_tag)
        if not target_sha:
            raise RuntimeError(f"No Git tag ref exists for release {current_tag}")
        target_commitish = release.get("target_commitish", "")
        if re.fullmatch(r"[0-9a-f]{40}", target_commitish) and target_commitish != target_sha:
            raise RuntimeError(
                f"Tag {current_tag} points to {target_sha}, not its release target {target_commitish}"
            )
        validate_release_assets(release, old_number, new_number)


def mapping_for(releases: list[dict[str, Any]]) -> list[tuple[dict[str, Any], int, int]]:
    return [
        (release, FIRST_OLD_RELEASE + index, index + 1)
        for index, release in enumerate(releases)
    ]


def print_plan(releases: list[dict[str, Any]]) -> None:
    print("Release renumbering plan (old -> new):")
    for release, old_number, new_number in mapping_for(releases):
        _, removed_rows = rewrite_release_body(release.get("body") or "")
        print(
            f"  {old_tag(old_number)} -> {new_tag(old_number)}; "
            f"release #{new_number}; remove {removed_rows} dependency-refresh note(s)"
        )
    next_number = LAST_OLD_RELEASE - RELEASE_OFFSET + 1
    print(f"Future automatic release number: {next_number}")


def download_and_relabel_asset(
    release: dict[str, Any], old_number: int, new_number: int, variant: str, temp_root: Path
) -> None:
    current_release = get_release(release["id"])
    current_tag = current_release["tag_name"]
    old_name = artifact_name(old_number, variant)
    new_name = artifact_name(new_number, variant)
    assets_by_name = {asset["name"]: asset for asset in current_release.get("assets", [])}
    if new_name in assets_by_name:
        return
    if old_name not in assets_by_name:
        raise RuntimeError(f"Cannot find {old_name} in release {current_tag}")

    download_dir = temp_root / f"{release['id']}-download"
    output_dir = temp_root / f"{release['id']}-renumbered"
    download_dir.mkdir(parents=True, exist_ok=True)
    output_dir.mkdir(parents=True, exist_ok=True)
    run(
        [
            "gh",
            "release",
            "download",
            current_tag,
            "--repo",
            REPOSITORY,
            "--pattern",
            old_name,
            "--dir",
            str(download_dir),
        ],
        capture_output=False,
    )
    source_path = download_dir / old_name
    output_path = output_dir / new_name
    if not source_path.is_file():
        raise RuntimeError(f"gh release download did not create {source_path}")

    rewrite_jar(source_path, output_path, old_number)
    run(
        [
            "gh",
            "release",
            "upload",
            current_tag,
            str(output_path),
            "--repo",
            REPOSITORY,
        ],
        capture_output=False,
    )

    updated_release = get_release(release["id"])
    uploaded = {asset["name"]: asset for asset in updated_release.get("assets", [])}.get(new_name)
    if uploaded is None or uploaded.get("size") != output_path.stat().st_size:
        raise RuntimeError(f"Could not verify uploaded asset {new_name} in {current_tag}")
    print(f"Uploaded {new_name} ({uploaded['size']} bytes)")


def ensure_tag(tag: str, target_sha: str) -> None:
    refs = get_ref_map()
    existing_sha = refs.get(tag)
    if existing_sha:
        if existing_sha != target_sha:
            raise RuntimeError(
                f"Tag collision: {tag} points to {existing_sha}, expected {target_sha}"
            )
        return

    api_request(
        f"repos/{REPOSITORY}/git/refs",
        method="POST",
        payload={"ref": f"refs/tags/{tag}", "sha": target_sha},
    )
    print(f"Created tag {tag} at {target_sha[:12]}")


def finalize_release(
    release: dict[str, Any],
    old_number: int,
    new_number: int,
    ordered_releases: list[dict[str, Any]],
) -> None:
    current_release = get_release(release["id"])
    old_release_tag = old_tag(old_number)
    new_release_tag = new_tag(old_number)
    if current_release["tag_name"] not in (old_release_tag, new_release_tag):
        raise RuntimeError(f"Unexpected current tag for release {release['id']}: {current_release['tag_name']}")

    refs = get_ref_map()
    current_target_sha = refs.get(current_release["tag_name"])
    if not current_target_sha:
        raise RuntimeError(f"No Git tag ref exists for {current_release['tag_name']}")
    ensure_tag(new_release_tag, current_target_sha)

    if current_release["tag_name"] == old_release_tag:
        rewritten_body, _ = rewrite_release_body(current_release.get("body") or "")
    else:
        # The release tag and body are patched together, so this body has already
        # been translated. Do not apply the overlapping 10-17 range twice.
        rewritten_body = current_release.get("body") or ""

    expected_title = f"Applied Energistics 2 - {new_release_tag}"
    payload = {
        "tag_name": new_release_tag,
        "name": expected_title,
        "body": rewritten_body,
    }
    if old_number == LAST_OLD_RELEASE:
        payload["make_latest"] = "true"
    api_request(
        f"repos/{REPOSITORY}/releases/{release['id']}",
        method="PATCH",
        payload=payload,
    )
    updated_release = get_release(release["id"])
    if updated_release.get("tag_name") != new_release_tag or updated_release.get("name") != expected_title:
        raise RuntimeError(f"Could not verify renamed GitHub release {new_release_tag}")

    expected_assets = {
        artifact_name(new_number, variant) for variant in ("client", "server")
    }
    actual_assets = {asset["name"] for asset in updated_release.get("assets", [])}
    if not expected_assets.issubset(actual_assets):
        raise RuntimeError(f"Renumbered assets are missing from release {new_release_tag}")

    for asset in updated_release.get("assets", []):
        if asset["name"] in {
            artifact_name(old_number, variant) for variant in ("client", "server")
        }:
            api_delete_if_present(
                f"repos/{REPOSITORY}/releases/assets/{asset['id']}"
            )

    refs = get_ref_map()
    old_ref_sha = refs.get(old_release_tag)
    if old_ref_sha:
        # Names v10-v17 are reused by the new sequence. Once migration is complete,
        # those refs must point at old releases v19-v26, not at the original v10-v17
        # commits, so a resumed run must not mistake them for stale refs to delete.
        reused_old_number = old_number + RELEASE_OFFSET
        if reused_old_number <= LAST_OLD_RELEASE:
            reused_release = get_release(ordered_releases[reused_old_number - FIRST_OLD_RELEASE]["id"])
            reused_sha = refs.get(reused_release["tag_name"])
            if old_ref_sha != current_target_sha and old_ref_sha == reused_sha:
                old_ref_sha = None
        if old_ref_sha:
            if old_ref_sha != current_target_sha:
                raise RuntimeError(
                    f"Refusing to delete {old_release_tag}: it points to {old_ref_sha}, "
                    f"not {current_target_sha}"
                )
            api_delete_if_present(f"repos/{REPOSITORY}/git/refs/tags/{old_release_tag}")

    print(f"Renamed {old_release_tag} -> {new_release_tag}")


def verify_finished(releases: list[dict[str, Any]]) -> None:
    final_releases = get_releases()
    expected_tags = {new_tag(number) for number in range(FIRST_OLD_RELEASE, LAST_OLD_RELEASE + 1)}
    actual_tags = {release["tag_name"] for release in final_releases}
    if actual_tags != expected_tags:
        raise RuntimeError(
            f"Final release tags differ from expected set: {sorted(actual_tags)}"
        )

    refs = get_ref_map()
    expected_ref_names = expected_tags
    actual_ref_names = {
        tag for tag in refs if TAG_PATTERN.fullmatch(tag)
    }
    if actual_ref_names != expected_ref_names:
        raise RuntimeError(
            f"Final Git tag refs differ from expected set: {sorted(actual_ref_names)}"
        )

    for index, release in enumerate(final_releases):
        expected_number = index + 1
        expected_assets = {
            artifact_name(expected_number, "client"),
            artifact_name(expected_number, "server"),
        }
        actual_assets = {asset["name"] for asset in release.get("assets", [])}
        if actual_assets != expected_assets:
            raise RuntimeError(f"Unexpected final assets in {release['tag_name']}: {actual_assets}")
        for line in (release.get("body") or "").splitlines():
            if DEPENDENCY_REFRESH_NOTE.search(line):
                raise RuntimeError(f"Dependency-refresh note remains in {release['tag_name']}")

    latest = api_request(f"repos/{REPOSITORY}/releases/latest")
    expected_latest = new_tag(LAST_OLD_RELEASE)
    if latest.get("tag_name") != expected_latest:
        raise RuntimeError(
            f"GitHub marks {latest.get('tag_name')} as latest, expected {expected_latest}"
        )
    print("Verified: 17 releases and matching tags/assets now run from v1 through v17; latest is v17.")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--apply",
        action="store_true",
        help="Download, relabel, and update the published GitHub releases (required for changes).",
    )
    args = parser.parse_args()

    releases = get_releases()
    refs = get_ref_map()
    validate_migration_state(releases, refs)
    print_plan(releases)

    if not args.apply:
        print("Dry run only; no GitHub releases, assets, or tags were changed.")
        return 0

    with tempfile.TemporaryDirectory(prefix="ae2-release-renumber-") as temporary_directory:
        temp_root = Path(temporary_directory)

        # Stage and verify every replacement JAR before changing any public tag or
        # deleting any asset. The operation is safe to resume if a network/API call
        # fails partway through; already-uploaded replacement assets are skipped.
        for release, old_number, new_number in mapping_for(releases):
            current_release = get_release(release["id"])
            validate_release_assets(current_release, old_number, new_number)
            for variant in ("client", "server"):
                download_and_relabel_asset(
                    current_release, old_number, new_number, variant, temp_root
                )

        # Process in ascending release order. Old tags v10-v17 must be moved out
        # of the way before they can be reused for the new releases v10-v17.
        for release, old_number, new_number in mapping_for(releases):
            finalize_release(release, old_number, new_number, releases)

    verify_finished(releases)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
