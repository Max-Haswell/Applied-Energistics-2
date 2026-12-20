#!/usr/bin/env python3
"""Verify release JARs isolate AE2's cell-search provider from plain NEI searches."""

import argparse
from pathlib import Path
from zipfile import BadZipFile, ZipFile

PROVIDER_CLASS = "appeng/integration/modules/NEIHelpers/NEICellSearchFilter.class"
FILTER_CLASS = "appeng/integration/modules/NEIHelpers/NEICellSearchFilter$Filter.class"


def verify_jar(jar_path):
    try:
        with ZipFile(jar_path) as jar:
            entries = set(jar.namelist())
            missing = {PROVIDER_CLASS, FILTER_CLASS} - entries
            if missing:
                raise SystemExit(f"Missing AE2 NEI search override classes in {jar_path}: {sorted(missing)}")

            provider_class = jar.read(PROVIDER_CLASS)
            filter_class = jar.read(FILTER_CLASS)
    except BadZipFile as error:
        raise SystemExit(f"Invalid JAR {jar_path}: {error}") from error

    # The bundled version is ALWAYS, which contaminates ordinary NEI name queries.
    if b"PREFIX" not in provider_class or b"ALWAYS" in provider_class:
        raise SystemExit(f"The NEI provider in {jar_path} is not isolated behind an explicit prefix")

    # Keep the replacement independent of NEI's internal PatternItemFilter implementation.
    if b"ItemList$PatternItemFilter" in provider_class + filter_class:
        raise SystemExit(f"The NEI search override in {jar_path} depends on NEI's internal PatternItemFilter")

    print(f"Verified isolated AE2 NEI search provider in {Path(jar_path).name}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jars", nargs="+", type=Path)
    args = parser.parse_args()
    for jar_path in args.jars:
        verify_jar(jar_path)


if __name__ == "__main__":
    main()
