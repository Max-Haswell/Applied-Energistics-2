#!/usr/bin/env python3
"""Ensure the Entropy Manipulator enforces EventHelper protection for attacks and fire placement."""

from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "src/main/java/appeng/items/tools/powered/ToolEntropyManipulator.java"


def main():
    source = SOURCE.read_text(encoding="utf-8")
    branch_start = source.index("final ForgeDirection dir = ForgeDirection.getOrientation(side);")
    fire_placement = source.index("w.setBlock(x, y, z, Blocks.fire);", branch_start)
    branch = source[branch_start:fire_placement]

    required_in_order = (
        "x += dir.offsetX;",
        "y += dir.offsetY;",
        "z += dir.offsetZ;",
        "if (!p.canPlayerEdit(x, y, z, side, item))",
        "if (EventHelperHooks.cantBreak(p, w, x, y, z))",
    )
    positions = [branch.find(fragment) for fragment in required_in_order]
    if any(position < 0 for position in positions):
        raise SystemExit("Missing vanilla or EventHelper permission check for fire placement")
    if positions != sorted(positions):
        raise SystemExit("Fire placement permissions must be checked after offsetting to the target block")

    clicked_block_check = source.find("if (EventHelperHooks.cantBreak(p, x, y, z))")
    if clicked_block_check < 0 or clicked_block_check >= branch_start:
        raise SystemExit("The original clicked block must remain protected as well")

    hit_entity_start = source.index("public boolean hitEntity(")
    hit_entity_end = source.index("\n\t@Override\n\tpublic ItemStack onItemRightClick", hit_entity_start)
    hit_entity = source[hit_entity_start:hit_entity_end]
    attack_checks = (
        "if (EventHelperHooks.cantDamage(hitter, target))",
        "if (this.getAECurrentPower(item) > 1600)",
        "this.extractAEPower(item, 1600);",
        "target.setFire(8);",
    )
    attack_positions = [hit_entity.find(fragment) for fragment in attack_checks]
    if any(position < 0 for position in attack_positions):
        raise SystemExit("Missing EventHelper damage check for the Entropy Manipulator's melee fire effect")
    if attack_positions != sorted(attack_positions):
        raise SystemExit("Damage protection must run before the Entropy Manipulator consumes power or sets a target on fire")

    print("Verified EventHelper protection for the clicked block, fire placement target, and melee target")


if __name__ == "__main__":
    main()
