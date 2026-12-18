#!/usr/bin/env python3
"""Check that failed spatial tile moves recover at their absolute destination."""

from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "src/main/java/appeng/spatial/CachedPlane.java"


def main():
    source = SOURCE.read_text(encoding="utf-8")
    start = source.index("private void addTile(")
    end = source.index("\n\tprivate void updateChunks()", start)
    add_tile = source[start:end]

    expected_coordinates = (
        "final int worldX = x + this.x_offset;",
        "final int worldY = y + this.y_offset;",
        "final int worldZ = z + this.z_offset;",
        "handler.moveTile(te, this.getWorld(), worldX, worldY, worldZ);",
        "te.xCoord = worldX;",
        "te.yCoord = worldY;",
        "te.zCoord = worldZ;",
        "c.c.func_150812_a(c.x, worldY, c.z, te);",
        "this.getWorld().markBlockForUpdate(worldX, worldY, worldZ);",
    )
    for expected in expected_coordinates:
        if expected not in add_tile:
            raise SystemExit("Spatial tile movement and recovery must use the same absolute coordinates: " + expected)

    if "y + y" in add_tile or "markBlockForUpdate(x, y, z)" in add_tile:
        raise SystemExit("Spatial tile recovery must not use region-relative coordinates as world coordinates")

    print("Verified failed spatial tile moves recover at the exact absolute destination")


if __name__ == "__main__":
    main()
