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


if __name__ == "__main__":
    unittest.main()
