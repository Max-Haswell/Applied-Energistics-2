#!/usr/bin/env python3
"""Ensure spatial region swaps enforce protection on nested mounts and riders."""

from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "src/main/java/appeng/spatial/StorageHelper.java"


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


def main():
    source = SOURCE.read_text(encoding="utf-8")
    entry_point = method_body(source, "private Entity teleportEntity(final Entity entity,")
    if "this.teleportEntity(entity, link, actor, true)" not in entry_point:
        raise SystemExit("Normal spatial transfers must enable entity protection checks")

    teleport = method_body(
        source,
        "private Entity teleportEntity(Entity entity, final TelDestination link, final FakePlayer actor, final boolean enforceProtection)",
    )
    protection_check = "if (enforceProtection && this.isEntityProtected(actor, entity, oldWorld))"
    passenger_route = "if (entity.riddenByEntity != null)"
    mount_route = "Entity cart = entity.ridingEntity;"
    guard_position = teleport.find(protection_check)
    if guard_position < 0:
        raise SystemExit("Every teleported entity must pass EventHelper protection")
    if guard_position > teleport.find(passenger_route) or guard_position > teleport.find(mount_route):
        raise SystemExit("Protection must be checked before recursively transferring a rider or mount")

    for call in (
        "this.teleportEntity(entity.riddenByEntity, link, actor, enforceProtection)",
        "this.teleportEntity(originalCart, link, actor, enforceProtection)",
    ):
        if call not in teleport:
            raise SystemExit("Nested mount/rider transfer must retain the protection check: " + call)

    protection = method_body(source, "private boolean isEntityProtected(")
    required_protection = (
        "actor.worldObj = world;",
        "EventHelperHooks.cantDamage(actor, entity)",
        "actor.worldObj = previousPlayerWorld;",
    )
    positions = [protection.find(fragment) for fragment in required_protection]
    if any(position < 0 for position in positions) or positions != sorted(positions):
        raise SystemExit("Protection checks must run in the entity's current world and restore the fake player's world")

    rollback = method_body(source, "private Entity restoreRiderAfterTransferFailure(")
    if "this.teleportEntity(cart, reverseLink, actor, false)" not in rollback:
        raise SystemExit("Mount rollback must bypass protection checks to restore a failed transfer")

    swap = method_body(source, "public void swapRegions(final FakePlayer player")
    if swap.count("this.teleportEntity(e, new TelDestination(") != 2 or "EventHelperHooks.cantDamage" in swap:
        raise SystemExit("Both region-swap directions must route entities through the centralized guard")

    print("Verified EventHelper protection covers spatially transferred mounts and riders, with rollback recovery preserved")


if __name__ == "__main__":
    main()
