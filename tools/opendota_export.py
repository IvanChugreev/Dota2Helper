#!/usr/bin/env python3
"""Export OpenDota hero matchups into a local Dota2Helper dataset."""

from __future__ import annotations

import argparse
import json
import os
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from concurrent.futures import Future, ThreadPoolExecutor, as_completed
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any


DEFAULT_BASE_URL = "https://api.opendota.com/api"
DEFAULT_USER_AGENT = "Dota2Helper-OpenDota-Exporter/1.0"


@dataclass(frozen=True)
class HeroRef:
    id: int
    name: str
    slug: str


@dataclass
class ExistingPayload:
    hero_meta: list[dict[str, Any]]
    records: list[dict[str, Any]]
    completed_candidate_ids: set[int]


class StartRateLimiter:
    def __init__(self, interval: float) -> None:
        self.interval = interval
        self.next_start = 0.0
        self.lock = threading.Lock()

    def wait(self) -> None:
        if self.interval <= 0:
            return
        with self.lock:
            now = time.monotonic()
            delay = max(0.0, self.next_start - now)
            self.next_start = max(now, self.next_start) + self.interval
        if delay > 0:
            time.sleep(delay)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    heroes = load_heroes(args.heroes)
    by_slug = {hero.slug: hero for hero in heroes}

    if args.all and args.slugs:
        print("Use either hero slugs or --all, not both.", file=sys.stderr)
        return 2

    requested = heroes if args.all else []
    if not args.all:
        unknown = [slug for slug in args.slugs if slug not in by_slug]
        if unknown:
            print(f"Unknown hero slug(s): {', '.join(unknown)}", file=sys.stderr)
            return 2
        requested = [by_slug[slug] for slug in args.slugs]

    if not requested:
        print("Provide hero slugs or pass --all.", file=sys.stderr)
        return 2

    hero_stats_url = f"{args.base_url.rstrip('/')}/heroStats"
    matchup_urls = [f"{args.base_url.rstrip('/')}/heroes/{hero.id}/matchups" for hero in requested]
    if args.dry_run:
        print(hero_stats_url)
        for url in matchup_urls:
            print(url)
        return 0

    existing = load_existing_payload(args.out) if args.resume else ExistingPayload([], [], set())
    hero_meta_rows = existing.hero_meta
    if not hero_meta_rows:
        try:
            raw_stats = fetch_json(
                hero_stats_url,
                api_key=args.api_key,
                retries=args.retries,
                backoff=args.backoff,
                timeout=args.timeout,
                user_agent=args.user_agent,
            )
            hero_meta_rows = aggregate_hero_meta(raw_stats, {hero.id for hero in heroes})
        except RuntimeError as error:
            print(f"ERROR: {error}", file=sys.stderr)
            return 3
    elif args.resume:
        print("Using heroMeta from the existing output file.", file=sys.stderr)

    hero_meta_by_id = {int(row["heroId"]): row for row in hero_meta_rows}
    heroes_by_id = {hero.id: hero for hero in heroes}
    records = existing.records
    completed = existing.completed_candidate_ids

    pending: list[tuple[int, HeroRef, str]] = []
    for index, (candidate, url) in enumerate(zip(requested, matchup_urls), start=1):
        if args.resume and candidate.id in completed:
            print(f"[{index}/{len(requested)}] {candidate.name}: already exported", file=sys.stderr)
            continue
        pending.append((index, candidate, url))

    executor = ThreadPoolExecutor(max_workers=args.concurrency)
    futures: dict[Future[list[dict[str, Any]]], tuple[int, HeroRef]] = {}
    rate_limiter = StartRateLimiter(args.rate_limit)
    for index, candidate, url in pending:
        print(f"[{index}/{len(requested)}] {candidate.name}: {url}", file=sys.stderr)
        future = executor.submit(
            download_candidate,
            candidate,
            url,
            hero_meta_by_id,
            heroes_by_id,
            args,
            rate_limiter,
        )
        futures[future] = (index, candidate)

    failed = False
    for future in as_completed(futures):
        index, candidate = futures[future]
        try:
            new_records = future.result()
        except RuntimeError as error:
            if not args.continue_on_error:
                print(f"ERROR: {error}", file=sys.stderr)
                failed = True
                for queued in futures:
                    queued.cancel()
                break
            print(f"WARNING: {candidate.slug}: {error}", file=sys.stderr)
        else:
            records = [record for record in records if int(record["candidateHeroId"]) != candidate.id]
            records.extend(new_records)
            completed.add(candidate.id)
            write_payload_atomic(args.out, hero_meta_rows, records, completed)
            print(
                f"[{index}/{len(requested)}] {candidate.name}: saved {len(new_records)} records",
                file=sys.stderr,
            )

    executor.shutdown(wait=True, cancel_futures=failed)

    write_payload_atomic(args.out, hero_meta_rows, records, completed)
    print(
        f"Wrote {len(records)} matchup records for {len(completed)} candidates to {args.out}",
        file=sys.stderr,
    )
    return 3 if failed else 0


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Export OpenDota matchups to Dota2Helper JSON.")
    parser.add_argument("slugs", nargs="*", help="Hero slugs, for example anti-mage axe queen-of-pain.")
    parser.add_argument("--all", action="store_true", help="Export matchups for every hero in heroes.json.")
    parser.add_argument("--heroes", type=Path, default=Path("src/main/resources/data/heroes.json"))
    parser.add_argument("--out", type=Path, default=Path("data/opendota_matchups.json"))
    parser.add_argument("--base-url", default=DEFAULT_BASE_URL)
    parser.add_argument("--rate-limit", type=float, default=1.1, help="Delay between hero requests in seconds.")
    parser.add_argument("--concurrency", type=int, default=4, help="Maximum simultaneous hero requests.")
    parser.add_argument("--retries", type=int, default=4, help="Maximum attempts for each HTTP request.")
    parser.add_argument("--backoff", type=float, default=2.0, help="Initial retry delay in seconds.")
    parser.add_argument("--timeout", type=float, default=30.0)
    parser.add_argument("--api-key", default=os.environ.get("OPENDOTA_API_KEY"))
    parser.add_argument("--user-agent", default=DEFAULT_USER_AGENT)
    parser.add_argument("--resume", action="store_true", help="Continue an existing output file.")
    parser.add_argument("--continue-on-error", action="store_true", help="Skip heroes that fail to download.")
    parser.add_argument("--dry-run", action="store_true", help="Print URLs without making HTTP requests.")
    args = parser.parse_args(argv)
    if args.retries < 1 or args.concurrency < 1:
        parser.error("--retries and --concurrency must be at least 1")
    if args.rate_limit < 0 or args.backoff < 0 or args.timeout <= 0:
        parser.error("rate limit/backoff must be non-negative and timeout must be positive")
    return args


def download_candidate(
    candidate: HeroRef,
    url: str,
    hero_meta_by_id: dict[int, dict[str, Any]],
    heroes_by_id: dict[int, HeroRef],
    args: argparse.Namespace,
    rate_limiter: StartRateLimiter,
) -> list[dict[str, Any]]:
    rate_limiter.wait()
    rows = fetch_json(
        url,
        api_key=args.api_key,
        retries=args.retries,
        backoff=args.backoff,
        timeout=args.timeout,
        user_agent=args.user_agent,
    )
    return build_matchup_records(candidate, rows, hero_meta_by_id, heroes_by_id)


def load_heroes(path: Path) -> list[HeroRef]:
    if not path.exists():
        raise SystemExit(f"Hero data file not found: {path}")
    raw = json.loads(path.read_text(encoding="utf-8"))
    heroes = [
        HeroRef(
            id=int(row["id"]),
            name=str(row["localized_name"]),
            slug=to_slug(str(row["localized_name"])),
        )
        for row in raw
    ]
    return sorted(heroes, key=lambda hero: hero.id)


def to_slug(name: str) -> str:
    return name.lower().replace("'", "").replace(".", "").replace(" ", "-")


def aggregate_hero_meta(raw_rows: Any, known_hero_ids: set[int]) -> list[dict[str, int]]:
    if not isinstance(raw_rows, list):
        raise RuntimeError("OpenDota /heroStats returned a non-list response")

    result: list[dict[str, int]] = []
    for row in raw_rows:
        if not isinstance(row, dict) or "id" not in row:
            continue
        hero_id = int(row["id"])
        if hero_id not in known_hero_ids:
            continue
        games = sum(as_int(row.get(f"{rank}_pick")) for rank in range(1, 9))
        games += as_int(row.get("pro_pick")) + as_int(row.get("turbo_picks"))
        wins = sum(as_int(row.get(f"{rank}_win")) for rank in range(1, 9))
        wins += as_int(row.get("pro_win")) + as_int(row.get("turbo_wins"))
        result.append({"heroId": hero_id, "gamesPlayed": games, "wins": wins})
    if not result:
        raise RuntimeError("OpenDota /heroStats contained no known heroes")
    return sorted(result, key=lambda row: row["heroId"])


def build_matchup_records(
    candidate: HeroRef,
    raw_rows: Any,
    hero_meta_by_id: dict[int, dict[str, Any]],
    heroes_by_id: dict[int, HeroRef],
) -> list[dict[str, Any]]:
    if not isinstance(raw_rows, list):
        raise RuntimeError(f"OpenDota matchups for {candidate.slug} returned a non-list response")

    meta = hero_meta_by_id.get(candidate.id, {})
    overall_games = as_int(meta.get("gamesPlayed"))
    overall_wins = as_int(meta.get("wins"))
    overall_winrate = overall_wins / overall_games if overall_games > 0 else 0.5

    records: list[dict[str, Any]] = []
    for row in raw_rows:
        if not isinstance(row, dict):
            continue
        enemy_id = as_int(row.get("hero_id"))
        games = as_int(row.get("games_played"))
        candidate_wins = as_int(row.get("wins"))
        enemy = heroes_by_id.get(enemy_id)
        if enemy is None or enemy.id == candidate.id or games <= 0:
            continue
        matchup_winrate = candidate_wins / games
        records.append(
            {
                "candidateHeroId": candidate.id,
                "candidateSlug": candidate.slug,
                "enemyHeroId": enemy.id,
                "enemySlug": enemy.slug,
                "advantagePp": round((matchup_winrate - overall_winrate) * 100.0, 6),
                "candidateWinrateVsEnemy": round(matchup_winrate * 100.0, 6),
                "gamesPlayed": games,
                "candidateWins": candidate_wins,
            }
        )
    return sorted(records, key=lambda record: int(record["enemyHeroId"]))


def fetch_json(
    url: str,
    *,
    api_key: str | None,
    retries: int,
    backoff: float,
    timeout: float,
    user_agent: str,
) -> Any:
    request_url = append_api_key(url, api_key)
    last_error: Exception | None = None
    for attempt in range(1, retries + 1):
        request = urllib.request.Request(
            request_url,
            headers={"Accept": "application/json", "User-Agent": user_agent},
        )
        try:
            with urllib.request.urlopen(request, timeout=timeout) as response:
                return json.loads(response.read().decode("utf-8"))
        except urllib.error.HTTPError as error:
            last_error = error
            retryable = error.code == 429 or error.code >= 500
            if not retryable or attempt == retries:
                break
            delay = retry_delay(error.headers.get("Retry-After"), backoff, attempt)
        except (urllib.error.URLError, TimeoutError, json.JSONDecodeError) as error:
            last_error = error
            if attempt == retries:
                break
            delay = backoff * (2 ** (attempt - 1))
        print(f"  Request failed ({last_error}); retrying in {delay:.1f}s", file=sys.stderr)
        time.sleep(delay)
    raise RuntimeError(f"Failed to fetch {url} after {retries} attempt(s): {last_error}")


def append_api_key(url: str, api_key: str | None) -> str:
    if not api_key:
        return url
    parsed = urllib.parse.urlsplit(url)
    query = urllib.parse.parse_qsl(parsed.query, keep_blank_values=True)
    query.append(("api_key", api_key))
    return urllib.parse.urlunsplit(parsed._replace(query=urllib.parse.urlencode(query)))


def retry_delay(retry_after: str | None, backoff: float, attempt: int) -> float:
    if retry_after:
        try:
            return max(0.0, float(retry_after))
        except ValueError:
            pass
    return backoff * (2 ** (attempt - 1))


def load_existing_payload(path: Path) -> ExistingPayload:
    if not path.exists():
        return ExistingPayload([], [], set())
    try:
        payload = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as error:
        raise SystemExit(f"Cannot read existing output {path}: {error}") from error
    if payload.get("source") != "opendota":
        raise SystemExit(f"Cannot resume non-OpenDota dataset: {path}")
    hero_meta = payload.get("heroMeta", [])
    records = payload.get("records", [])
    completed = payload.get("completedCandidateHeroIds", [])
    if not isinstance(hero_meta, list) or not isinstance(records, list) or not isinstance(completed, list):
        raise SystemExit(f"Invalid OpenDota dataset structure: {path}")
    return ExistingPayload(
        hero_meta=[row for row in hero_meta if isinstance(row, dict)],
        records=[row for row in records if isinstance(row, dict)],
        completed_candidate_ids={int(hero_id) for hero_id in completed},
    )


def write_payload_atomic(
    path: Path,
    hero_meta: list[dict[str, Any]],
    records: list[dict[str, Any]],
    completed_candidate_ids: set[int],
) -> None:
    payload = {
        "schemaVersion": 1,
        "source": "opendota",
        "generatedAt": datetime.now(timezone.utc).isoformat(),
        "completedCandidateHeroIds": sorted(completed_candidate_ids),
        "heroMeta": sorted(hero_meta, key=lambda row: int(row["heroId"])),
        "records": sorted(
            records,
            key=lambda row: (int(row["candidateHeroId"]), int(row["enemyHeroId"])),
        ),
    }
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_name(f"{path.name}.tmp")
    temporary.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
    os.replace(temporary, path)


def as_int(value: Any) -> int:
    if value is None or value == "":
        return 0
    try:
        return int(value)
    except (TypeError, ValueError):
        return 0


if __name__ == "__main__":
    raise SystemExit(main())
