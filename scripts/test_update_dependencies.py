import unittest
from unittest.mock import patch

import update_dependencies


class EventHelperReleaseSelectionTest(unittest.TestCase):

    def test_selects_v_prefixed_eventhelper_dev_release(self):
        dependency = next(item for item in update_dependencies.DEPENDENCIES if item["name"] == "EventHelper")
        asset = {
            "name": "EventHelper-v1.13.12-dev.jar",
            "browser_download_url": (
                "https://github.com/Max-Haswell/EventHelper/releases/download/"
                "v1.13.12/EventHelper-v1.13.12-dev.jar"
            ),
        }
        release = {
            "tag_name": "v1.13.12",
            "draft": False,
            "prerelease": False,
            "assets": [asset],
        }

        with patch.object(update_dependencies, "fetch_json", return_value=release) as fetch_json:
            tag, selected_assets = update_dependencies.latest_release(dependency)

        self.assertEqual("v1.13.12", tag)
        self.assertEqual(asset, selected_assets["artifact"])
        fetch_json.assert_called_once_with(
            "https://api.github.com/repos/Max-Haswell/EventHelper/releases/latest",
            "EventHelper",
        )


class AppliedEnergisticsReleaseSelectionTest(unittest.TestCase):

    @staticmethod
    def make_release(number):
        tag = f"rv3-beta-{number}-GTNH"
        names = (
            f"appliedenergistics2-rv3-beta-{number}-GTNH-api.jar",
            f"appliedenergistics2-rv3-beta-{number}-GTNH-dev.jar",
            f"appliedenergistics2-rv3-beta-{number}-GTNH-sources.jar",
            f"appliedenergistics2-rv3-beta-{number}-GTNH.jar",
        )
        assets = [
            {
                "name": name,
                "browser_download_url": (
                    "https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/"
                    f"releases/download/{tag}/{name}"
                ),
            }
            for name in names
        ]
        return {
            "tag_name": tag,
            "draft": False,
            "prerelease": False,
            "assets": assets,
        }

    def test_selects_1109_and_rejects_unreviewed_1110_release(self):
        dependency = next(
            item for item in update_dependencies.DEPENDENCIES if item["name"] == "Applied Energistics 2 (GTNH)"
        )
        latest_release = self.make_release(1110)
        releases = [latest_release, self.make_release(1109), self.make_release(1108)]

        def fetch_json(url, dependency_name):
            self.assertEqual("Applied Energistics 2 (GTNH)", dependency_name)
            if url.endswith("/releases/latest"):
                return latest_release
            if url.endswith("/releases?per_page=100&page=1"):
                return releases
            self.fail("Unexpected release API request: " + url)

        with patch.object(update_dependencies, "fetch_json", side_effect=fetch_json):
            tag, selected_assets = update_dependencies.latest_release(dependency)

        self.assertEqual("rv3-beta-1109-GTNH", tag)
        self.assertEqual(
            {
                "artifact": "appliedenergistics2-rv3-beta-1109-GTNH-dev.jar",
                "sources": "appliedenergistics2-rv3-beta-1109-GTNH-sources.jar",
                "runtime": "appliedenergistics2-rv3-beta-1109-GTNH.jar",
            },
            {key: asset["name"] for key, asset in selected_assets.items()},
        )


if __name__ == "__main__":
    unittest.main()
