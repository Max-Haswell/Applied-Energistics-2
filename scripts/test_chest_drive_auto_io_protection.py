#!/usr/bin/env python3
"""Ensure the chest/drive automation opt-out blocks every sided-inventory path."""

from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
CHEST = ROOT / "src/main/java/appeng/tile/storage/TileChest.java"
DRIVE = ROOT / "src/main/java/appeng/tile/storage/TileDrive.java"


def method_body(source, signature):
    start = source.index(signature)
    opening = source.index("{", start)
    depth = 0
    state = "code"
    escaped = False
    index = opening

    while index < len(source):
        char = source[index]
        next_char = source[index + 1] if index + 1 < len(source) else ""

        if state == "line_comment":
            if char == "\n":
                state = "code"
        elif state == "block_comment":
            if char == "*" and next_char == "/":
                state = "code"
                index += 1
        elif state in ("string", "char"):
            if escaped:
                escaped = False
            elif char == "\\":
                escaped = True
            elif (state == "string" and char == '"') or (state == "char" and char == "'"):
                state = "code"
        elif char == "/" and next_char == "/":
            state = "line_comment"
            index += 1
        elif char == "/" and next_char == "*":
            state = "block_comment"
            index += 1
        elif char == '"':
            state = "string"
        elif char == "'":
            state = "char"
        elif char == "{":
            depth += 1
        elif char == "}":
            depth -= 1
            if depth == 0:
                return source[opening + 1:index]
        index += 1

    raise SystemExit("Unterminated Java method: " + signature)


def assert_guarded_method(source, signature, denied_return):
    body = method_body(source, signature)
    guard = "EventConfig.chestDriveDenyAutoInsertExtract"
    guard_position = body.find(guard)
    denied_search_start = 0 if denied_return.startswith("return !EventConfig.") else guard_position
    denied_position = body.find(denied_return, denied_search_start)
    if guard_position < 0 or denied_position < 0:
        raise SystemExit(signature + " must block automation when the protection option is enabled")
    return body, guard_position, denied_position


def main():
    chest = CHEST.read_text(encoding="utf-8")
    drive = DRIVE.read_text(encoding="utf-8")

    chest_insert, insert_guard, insert_deny = assert_guarded_method(
        chest,
        "public boolean canInsertItem(",
        "return false;",
    )
    special_cell_branch = chest_insert.find("if (slotIndex == 1)")
    if special_cell_branch < 0 or insert_guard > special_cell_branch or insert_deny > special_cell_branch:
        raise SystemExit("Chest automation protection must run before the cell-slot special case")

    chest_slots, slots_guard, slots_deny = assert_guarded_method(
        chest,
        "public int[] getAccessibleSlotsBySide(",
        "return NO_SLOTS;",
    )
    south_slot_branch = chest_slots.find("if (ForgeDirection.SOUTH == side)")
    if south_slot_branch < 0 or slots_guard > south_slot_branch or slots_deny > south_slot_branch:
        raise SystemExit("Chest must expose no sided slots when automated I/O is disabled")

    assert_guarded_method(chest, "public boolean canExtractItem(", "return false;")
    for signature, denied_return in (
        ("public boolean canInsertItem(", "return !EventConfig.chestDriveDenyAutoInsertExtract"),
        ("public boolean canExtractItem(", "return !EventConfig.chestDriveDenyAutoInsertExtract"),
        ("public int[] getAccessibleSlotsBySide(", "return ArrayUtils.EMPTY_INT_ARRAY;"),
    ):
        assert_guarded_method(drive, signature, denied_return)

    print("Verified chest and drive sided automation is blocked whenever the option is enabled")


if __name__ == "__main__":
    main()
