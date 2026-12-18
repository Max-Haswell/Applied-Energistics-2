#!/usr/bin/env python3
"""Ensure invalid crafting-unit structures stop scanning as soon as they exceed limits."""

from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "src/main/java/appeng/me/cluster/MBCalculator.java"


def main():
    source = SOURCE.read_text(encoding="utf-8")
    start = source.index("public void calculateMultiblock(")
    end = source.index("\n\tprivate boolean isValidTileAt(", start)
    calculate = source[start:end]

    extensions = ("min.x--", "min.y--", "min.z--", "max.x++", "max.y++", "max.z++")
    for extension in extensions:
        position = calculate.index(extension) + len(extension) + 1
        following = calculate[position:position + 240].lstrip()
        required_guard = (
            "if (!this.checkMultiblockScale(min, max))"
            "\n\t\t\t\t{"
            "\n\t\t\t\t\tthis.disconnect();"
            "\n\t\t\t\t\treturn;"
        )
        if not following.startswith(required_guard):
            raise SystemExit("Multiblock search must stop immediately after an oversized boundary: " + extension)

    if calculate.count("if (!this.checkMultiblockScale(min, max))") != len(extensions):
        raise SystemExit("Every expanding boundary must enforce the maximum multiblock size")

    print("Verified multiblock boundary scans stop immediately when maximum dimensions are exceeded")


if __name__ == "__main__":
    main()
