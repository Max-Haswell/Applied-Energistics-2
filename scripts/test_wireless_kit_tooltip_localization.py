#!/usr/bin/env python3
"""Check Russian Wireless Kit tooltips accept the keybind arguments from AE2 1109."""

from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
RUSSIAN_LANG = ROOT / "src/main/resources/assets/appliedenergistics2/lang/ru_RU.lang"
EXPECTED_ARGUMENTS = {
    "item.appliedenergistics2.WirelessMessages.AdvancedHowToggle": 1,
    "item.appliedenergistics2.WirelessMessages.AdvancedQueueingHubQol": 1,
    "item.appliedenergistics2.WirelessMessages.AdvancedBindingHubQol": 1,
    "item.appliedenergistics2.WirelessMessages.SuperClear": 2,
}


def main():
    translations = {}
    for line_number, line in enumerate(RUSSIAN_LANG.read_text(encoding="utf-8").splitlines(), start=1):
        key, separator, value = line.partition("=")
        if key not in EXPECTED_ARGUMENTS:
            continue
        if not separator or not value.strip():
            raise SystemExit(f"{RUSSIAN_LANG}:{line_number}: malformed or empty Wireless Kit tooltip")
        if key in translations:
            raise SystemExit(f"{RUSSIAN_LANG}:{line_number}: duplicate Wireless Kit tooltip {key}")
        translations[key] = value

    missing = sorted(set(EXPECTED_ARGUMENTS) - set(translations))
    if missing:
        raise SystemExit(f"Missing Russian Wireless Kit tooltip translations: {missing}")

    for key, expected_count in EXPECTED_ARGUMENTS.items():
        value = translations[key]
        actual_count = value.count("%s")
        if actual_count != expected_count:
            raise SystemExit(
                f"{key} must accept {expected_count} keybind argument(s), found {actual_count}: {value}"
            )
        if not any("\u0400" <= character <= "\u04ff" for character in value):
            raise SystemExit(f"{key} is not translated to Russian")

    print("Verified Russian Wireless Kit tooltips match AE2 1109's configurable keybind arguments")


if __name__ == "__main__":
    main()
