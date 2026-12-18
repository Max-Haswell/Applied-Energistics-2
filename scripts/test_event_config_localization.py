#!/usr/bin/env python3
"""Check that every AppEng.cfg property has a Russian description."""

import re
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
CONFIG_SOURCE = ROOT / "src/main/java/com/gamerforea/ae/EventConfig.java"
RUSSIAN_LANG = ROOT / "src/main/resources/assets/appliedenergistics2/lang/ru_RU.lang"
LANG_PREFIX = "gamerforea.config."
PROPERTY_PATTERN = re.compile(r'\bread(?:Boolean|Int|Float|String|List)\(config,\s*"([^"]+)"')


def main():
    source = CONFIG_SOURCE.read_text(encoding="utf-8")
    lang_lines = RUSSIAN_LANG.read_text(encoding="utf-8").splitlines()

    properties = set(PROPERTY_PATTERN.findall(source))
    translations = {}
    for line_number, line in enumerate(lang_lines, start=1):
        if not line.startswith(LANG_PREFIX):
            continue
        key, separator, value = line.partition("=")
        if not separator or not value.strip():
            raise SystemExit(f"{RUSSIAN_LANG}:{line_number}: malformed or empty config translation")
        if not any("\u0400" <= character <= "\u04ff" for character in value):
            raise SystemExit(f"{RUSSIAN_LANG}:{line_number}: config description is not translated to Russian")
        if key in translations:
            raise SystemExit(f"{RUSSIAN_LANG}:{line_number}: duplicate translation key {key}")
        translations[key] = value

    expected_keys = {LANG_PREFIX + name for name in properties}
    actual_keys = set(translations)
    missing = sorted(expected_keys - actual_keys)
    extra = sorted(actual_keys - expected_keys)
    if missing or extra:
        raise SystemExit(f"Russian config translation keys mismatch; missing={missing}, extra={extra}")

    if 'EventConfig.class.getResourceAsStream("/assets/appliedenergistics2/lang/ru_RU.lang")' not in source:
        raise SystemExit("EventConfig does not load the bundled ru_RU.lang resource")
    if "new InputStreamReader(input, StandardCharsets.UTF_8)" not in source:
        raise SystemExit("EventConfig must read ru_RU.lang as UTF-8")
    localized_getters = (
        "return config.getBoolean(name, category, defaultValue, translatedComment(name, comment));",
        "return config.getInt(name, category, defaultValue, min, max, translatedComment(name, comment));",
        "return config.getFloat(name, category, defaultValue, min, max, translatedComment(name, comment));",
        "return config.getString(name, category, defaultValue, translatedComment(name, comment));",
    )
    for expected in localized_getters:
        if expected not in source:
            raise SystemExit(f"A typed AppEng.cfg description is not localized: {expected}")
    if "translatedComment(name, \"Registry names, optionally followed by @metadata.\")" not in source:
        raise SystemExit("blacklist config descriptions are not localized")

    print(f"Verified Russian descriptions for all {len(properties)} AppEng.cfg properties")


if __name__ == "__main__":
    main()
