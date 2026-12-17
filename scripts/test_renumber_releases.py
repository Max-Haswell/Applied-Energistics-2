import unittest

from renumber_releases import rewrite_manifest, rewrite_release_body


class ReleaseRenumberingTests(unittest.TestCase):
    def test_body_renumbers_versions_and_removes_ci_dependency_rows(self):
        body = "\n".join(
            [
                "### Внесённые изменения",
                "",
                "| # | Описание изменения | Коммит |",
                "|---:|---|---|",
                "| 1 | Исправлена ошибка. | [`abc1234`](https://example.invalid/abc1234) |",
                "| 2 | Обновлены JAR-зависимости из сборки 67. | [`def5678`](https://example.invalid/def5678) |",
                "| 3 | Исправлена ещё одна ошибка. | [`fedcba9`](https://example.invalid/fedcba9) |",
                "",
                "`Applied.Energistics.2-rv3-beta-v1108-GTNH-v26-client.jar`",
                "[v1108-GTNH-v26](https://example.invalid/releases/tag/v1108-GTNH-v26)",
            ]
        )

        rewritten, removed = rewrite_release_body(body)

        self.assertEqual(removed, 1)
        self.assertIn("| 1 | Исправлена ошибка.", rewritten)
        self.assertIn("| 2 | Исправлена ещё одна ошибка.", rewritten)
        self.assertNotIn("JAR-зависимости", rewritten)
        self.assertIn("Applied.Energistics.2-rv3-beta-v1108-GTNH-v17-client.jar", rewritten)
        self.assertIn("releases/tag/v1108-GTNH-v17", rewritten)

    def test_body_maps_oldest_release_to_one_and_keeps_other_numbers(self):
        body = "v1108-GTNH-v10 / v1108-GTNH-v9"
        rewritten, removed = rewrite_release_body(body)
        self.assertEqual(removed, 0)
        self.assertEqual(rewritten, "v1108-GTNH-v1 / v1108-GTNH-v9")

    def test_manifest_updates_existing_implementation_version(self):
        manifest = (
            b"Manifest-Version: 1.0\r\n"
            b"Implementation-Version: rv3-beta-v1108-GTNH-v26\r\n"
            b"FMLCorePlugin: appeng.transformer.AppEngCore\r\n"
            b"\r\n"
        )
        rewritten = rewrite_manifest(manifest, 26)
        self.assertIn(b"Implementation-Version: rv3-beta-v1108-GTNH-v17\r\n", rewritten)
        self.assertNotIn(b"Implementation-Version: rv3-beta-v1108-GTNH-v26", rewritten)

    def test_manifest_adds_implementation_version_when_missing(self):
        manifest = b"Manifest-Version: 1.0\r\nCreated-By: test\r\n\r\n"
        rewritten = rewrite_manifest(manifest, 10)
        self.assertIn(b"Implementation-Version: rv3-beta-v1108-GTNH-v1\r\n", rewritten)
        self.assertIn(b"Created-By: test\r\n", rewritten)


if __name__ == "__main__":
    unittest.main()
