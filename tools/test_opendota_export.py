from __future__ import annotations

import io
import json
import tempfile
import unittest
import urllib.error
from contextlib import redirect_stdout
from pathlib import Path
from unittest import mock

from tools import opendota_export


class OpenDotaExportTest(unittest.TestCase):
    def test_aggregate_hero_meta_matches_application_buckets(self) -> None:
        rows = [
            {
                "id": 1,
                "1_pick": 10,
                "1_win": 6,
                "8_pick": 20,
                "8_win": 11,
                "pro_pick": 5,
                "pro_win": 3,
                "turbo_picks": 15,
                "turbo_wins": 7,
            }
        ]

        result = opendota_export.aggregate_hero_meta(rows, {1})

        self.assertEqual([{"heroId": 1, "gamesPlayed": 50, "wins": 27}], result)

    def test_build_matchup_records_uses_candidate_direction_and_advantage(self) -> None:
        candidate = opendota_export.HeroRef(1, "Anti-Mage", "anti-mage")
        enemy = opendota_export.HeroRef(2, "Axe", "axe")
        meta = {1: {"heroId": 1, "gamesPlayed": 1000, "wins": 500}}

        records = opendota_export.build_matchup_records(
            candidate,
            [{"hero_id": 2, "games_played": 200, "wins": 120}],
            meta,
            {1: candidate, 2: enemy},
        )

        self.assertEqual(1, len(records))
        self.assertEqual(1, records[0]["candidateHeroId"])
        self.assertEqual(2, records[0]["enemyHeroId"])
        self.assertEqual(60.0, records[0]["candidateWinrateVsEnemy"])
        self.assertEqual(10.0, records[0]["advantagePp"])
        self.assertEqual(120, records[0]["candidateWins"])

    def test_atomic_write_can_be_loaded_for_resume(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "opendota.json"
            opendota_export.write_payload_atomic(
                path,
                [{"heroId": 1, "gamesPlayed": 10, "wins": 6}],
                [
                    {
                        "candidateHeroId": 1,
                        "enemyHeroId": 2,
                        "advantagePp": 3.5,
                        "gamesPlayed": 10,
                        "candidateWins": 6,
                    }
                ],
                {1},
            )

            restored = opendota_export.load_existing_payload(path)

            self.assertEqual({1}, restored.completed_candidate_ids)
            self.assertEqual(1, len(restored.hero_meta))
            self.assertEqual(1, len(restored.records))
            self.assertFalse(path.with_name(f"{path.name}.tmp").exists())

    def test_dry_run_prints_urls_without_fetching(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            heroes = Path(directory) / "heroes.json"
            heroes.write_text(
                json.dumps([{"id": 1, "localized_name": "Anti-Mage"}]),
                encoding="utf-8",
            )
            output = io.StringIO()
            with redirect_stdout(output), mock.patch.object(
                opendota_export, "fetch_json", side_effect=AssertionError("must not fetch")
            ):
                exit_code = opendota_export.main(
                    ["anti-mage", "--heroes", str(heroes), "--dry-run"]
                )

        self.assertEqual(0, exit_code)
        self.assertIn("/heroStats", output.getvalue())
        self.assertIn("/heroes/1/matchups", output.getvalue())

    def test_fetch_json_retries_retryable_http_error(self) -> None:
        error = urllib.error.HTTPError(
            "https://example.test",
            429,
            "rate limited",
            {"Retry-After": "0"},
            None,
        )
        response = mock.MagicMock()
        response.__enter__.return_value = response
        response.read.return_value = b'{"ok": true}'
        with mock.patch.object(
            opendota_export.urllib.request,
            "urlopen",
            side_effect=[error, response],
        ), mock.patch.object(opendota_export.time, "sleep") as sleep:
            result = opendota_export.fetch_json(
                "https://example.test",
                api_key=None,
                retries=2,
                backoff=1.0,
                timeout=5.0,
                user_agent="test",
            )

        self.assertEqual({"ok": True}, result)
        sleep.assert_called_once_with(0.0)


if __name__ == "__main__":
    unittest.main()
