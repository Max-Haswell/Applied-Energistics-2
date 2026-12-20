#!/usr/bin/env python3
"""Verify release JARs disable AE2's legacy global NEI search provider."""

import argparse
from pathlib import Path
from zipfile import BadZipFile, ZipFile

PROVIDER_CLASS = "appeng/integration/modules/NEIHelpers/NEICellSearchFilter.class"
LEGACY_FILTER_CLASS = "appeng/integration/modules/NEIHelpers/NEICellSearchFilter$Filter.class"


def verify_jar(jar_path):
    try:
        with ZipFile(jar_path) as jar:
            entries = set(jar.namelist())
            if PROVIDER_CLASS not in entries:
                raise SystemExit(f"Missing AE2 NEI provider override in {jar_path}")
            provider_class = jar.read(PROVIDER_CLASS)
            if LEGACY_FILTER_CLASS in entries:
                raise SystemExit(f"Legacy AE2 NEI cell filter remains in {jar_path}")
    except BadZipFile as error:
        raise SystemExit(f"Invalid JAR {jar_path}: {error}") from error

    # The bundled implementation was ALWAYS and filtered every plain NEI query.
    if b"NEVER" not in provider_class or b"ALWAYS" in provider_class or b"PREFIX" in provider_class:
        raise SystemExit(f"AE2's global NEI provider is not disabled in {jar_path}")

    print(f"Verified disabled AE2 global NEI provider in {Path(jar_path).name}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jars", nargs="+", type=Path)
    args = parser.parse_args()
    for jar_path in args.jars:
        verify_jar(jar_path)


if __name__ == "__main__":
    main()
