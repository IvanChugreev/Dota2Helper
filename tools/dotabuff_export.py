#!/usr/bin/env python3
"""Export Dotabuff counter pages into Dota2Helper import JSON.

This script is intentionally separate from the desktop application. It prepares
an optional import file that the app can read as `data/import_matchups.json` or
`import_matchups.json`.
"""

from __future__ import annotations

import argparse
import html as html_lib
import json
import re
import sys
import time
import urllib.error
import urllib.request
from dataclasses import dataclass
from datetime import datetime, timezone
from html.parser import HTMLParser
from pathlib import Path
from typing import Iterable


DOTABUFF_COUNTERS_URL = "https://www.dotabuff.com/heroes/{slug}/counters"
DEFAULT_USER_AGENT = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
    "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0 Safari/537.36"
)


@dataclass(frozen=True)
class HeroRef:
    id: int
    name: str
    slug: str


class TextExtractor(HTMLParser):
    def __init__(self) -> None:
        super().__init__()
        self.texts: list[str] = []

    def handle_data(self, data: str) -> None:
        text = " ".join(data.split())
        if text:
            self.texts.append(text)


class FetchBlockedError(RuntimeError):
    pass


def main() -> int:
    args = parse_args()
    heroes = load_heroes(args.heroes)
    by_slug = {hero.slug: hero for hero in heroes}
    by_name = {hero.name.lower(): hero for hero in heroes}

    requested_slugs = [hero.slug for hero in heroes] if args.all else args.slugs
    if not requested_slugs:
        print("Provide hero slugs or pass --all.", file=sys.stderr)
        return 2

    unknown = [slug for slug in requested_slugs if slug not in by_slug]
    if unknown:
        print(f"Unknown hero slug(s): {', '.join(unknown)}", file=sys.stderr)
        return 2

    urls = [DOTABUFF_COUNTERS_URL.format(slug=slug) for slug in requested_slugs]
    if args.dry_run:
        for url in urls:
            print(url)
        return 0

    records: list[dict[str, object]] = load_existing_records(args.out) if args.resume else []
    done_pairs = {
        (int(record["candidateHeroId"]), int(record["enemyHeroId"]))
        for record in records
        if "candidateHeroId" in record and "enemyHeroId" in record
    }
    done_page_slugs = {
        str(record.get("enemySlug"))
        for record in records
        if record.get("enemySlug")
    }
    for index, slug in enumerate(requested_slugs, start=1):
        page_hero = by_slug[slug]
        if args.resume and page_hero.slug in done_page_slugs:
            print(f"[{index}/{len(requested_slugs)}] {page_hero.name}: already exported", file=sys.stderr)
            continue

        print(f"[{index}/{len(requested_slugs)}] {page_hero.name}", file=sys.stderr)
        try:
            page_html = load_page_html(page_hero, args)
            page_records = parse_matchups(page_html, page_hero, by_name)
            new_records = [
                record
                for record in page_records
                if (int(record["candidateHeroId"]), int(record["enemyHeroId"])) not in done_pairs
            ]
            records.extend(new_records)
            done_pairs.update(
                (int(record["candidateHeroId"]), int(record["enemyHeroId"]))
                for record in new_records
            )
            write_payload(args.out, records)
        except FetchBlockedError as error:
            print(f"ERROR: {error}", file=sys.stderr)
            print(
                "Dotabuff blocks direct script downloads from this environment. "
                "Wait and rerun with --resume, increase --rate-limit, or parse saved pages with --html-dir.",
                file=sys.stderr,
            )
            return 3
        except RuntimeError as error:
            if not args.continue_on_error:
                raise
            print(f"WARNING: {page_hero.slug}: {error}", file=sys.stderr)

        if args.html_dir is None and index < len(requested_slugs):
            time.sleep(args.rate_limit)

    write_payload(args.out, records)
    print(f"Wrote {len(records)} matchup records to {args.out}", file=sys.stderr)
    return 0


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Export Dotabuff hero counters to Dota2Helper JSON.")
    parser.add_argument("slugs", nargs="*", help="Dotabuff hero slugs, for example anti-mage axe queen-of-pain.")
    parser.add_argument("--all", action="store_true", help="Export counters for every hero in the heroes file.")
    parser.add_argument("--heroes", type=Path, default=Path("src/main/resources/data/heroes.json"))
    parser.add_argument("--out", type=Path, default=Path("dotabuff_matchups.json"))
    parser.add_argument("--rate-limit", type=float, default=4.0, help="Delay between requests in seconds.")
    parser.add_argument("--retries", type=int, default=3)
    parser.add_argument("--blocked-retries", type=int, default=5, help="Retries for Dotabuff 403 responses.")
    parser.add_argument("--blocked-backoff", type=float, default=60.0, help="Initial delay after Dotabuff 403.")
    parser.add_argument("--timeout", type=float, default=30.0)
    parser.add_argument("--user-agent", default=DEFAULT_USER_AGENT)
    parser.add_argument(
        "--html-dir",
        type=Path,
        help=(
            "Read saved Dotabuff pages instead of downloading. Expected names: "
            "anti-mage.html, anti-mage.htm, anti-mage/counters.html, or anti-mage/counters.htm."
        ),
    )
    parser.add_argument("--continue-on-error", action="store_true", help="Skip pages that fail to parse.")
    parser.add_argument("--resume", action="store_true", help="Append to an existing output file and skip exported pages.")
    parser.add_argument("--dry-run", action="store_true", help="Print URLs without downloading pages.")
    return parser.parse_args()


def load_heroes(path: Path) -> list[HeroRef]:
    if not path.exists():
        raise SystemExit(f"Hero data file not found: {path}")

    raw = json.loads(path.read_text(encoding="utf-8"))
    heroes: list[HeroRef] = []
    for row in raw:
        name = row["localized_name"]
        heroes.append(HeroRef(id=int(row["id"]), name=name, slug=to_dotabuff_slug(name)))
    return heroes


def load_existing_records(path: Path) -> list[dict[str, object]]:
    if not path.exists():
        return []
    data = json.loads(path.read_text(encoding="utf-8"))
    records = data.get("records", [])
    if not isinstance(records, list):
        raise SystemExit(f"Existing output has no records list: {path}")
    return [record for record in records if isinstance(record, dict)]


def write_payload(path: Path, records: list[dict[str, object]]) -> None:
    payload = {
        "source": "dotabuff",
        "generatedAt": datetime.now(timezone.utc).isoformat(),
        "records": records,
    }
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")


def to_dotabuff_slug(name: str) -> str:
    return (
        name.lower()
        .replace("'", "")
        .replace(".", "")
        .replace(" ", "-")
    )


def load_page_html(page_hero: HeroRef, args: argparse.Namespace) -> str:
    if args.html_dir is not None:
        return read_saved_html(args.html_dir, page_hero.slug)

    url = DOTABUFF_COUNTERS_URL.format(slug=page_hero.slug)
    print(f"  {url}", file=sys.stderr)
    return fetch(
        url=url,
        retries=args.retries,
        blocked_retries=args.blocked_retries,
        blocked_backoff=args.blocked_backoff,
        timeout=args.timeout,
        user_agent=args.user_agent,
    )


def read_saved_html(html_dir: Path, slug: str) -> str:
    candidates = [
        html_dir / f"{slug}.html",
        html_dir / f"{slug}.htm",
        html_dir / slug / "counters.html",
        html_dir / slug / "counters.htm",
    ]
    for path in candidates:
        if path.exists():
            return path.read_text(encoding="utf-8", errors="replace")

    tried = ", ".join(str(path) for path in candidates)
    raise RuntimeError(f"Saved HTML not found for {slug}. Tried: {tried}")


def fetch(
    url: str,
    retries: int,
    blocked_retries: int,
    blocked_backoff: float,
    timeout: float,
    user_agent: str,
) -> str:
    last_error: Exception | None = None
    blocked_attempts = 0
    attempt = 1
    while attempt <= retries:
        request = urllib.request.Request(
            url,
            headers={
                "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                "Accept-Language": "en-US,en;q=0.9",
                "Referer": "https://www.dotabuff.com/heroes",
                "User-Agent": user_agent,
            },
        )
        try:
            with urllib.request.urlopen(request, timeout=timeout) as response:
                if response.status < 200 or response.status >= 300:
                    raise RuntimeError(f"HTTP {response.status}")
                return response.read().decode("utf-8", errors="replace")
        except urllib.error.HTTPError as error:
            if error.code == 403:
                blocked_attempts += 1
                if blocked_attempts > blocked_retries:
                    raise FetchBlockedError(f"HTTP 403 Forbidden for {url}") from error
                delay = blocked_backoff * blocked_attempts
                print(
                    f"  HTTP 403 from Dotabuff, waiting {delay:.0f}s before retry "
                    f"{blocked_attempts}/{blocked_retries}",
                    file=sys.stderr,
                )
                time.sleep(delay)
                continue
            last_error = error
            if attempt < retries:
                time.sleep(1.5 * attempt)
        except (urllib.error.URLError, TimeoutError, RuntimeError) as error:
            last_error = error
            if attempt < retries:
                time.sleep(1.5 * attempt)
        attempt += 1

    raise RuntimeError(f"Failed to fetch {url}: {last_error}")


def parse_matchups(html: str, page_hero: HeroRef, by_name: dict[str, HeroRef]) -> list[dict[str, object]]:
    json_records = parse_embedded_next_data(html, page_hero, by_name)
    if json_records:
        return json_records

    parser = TextExtractor()
    parser.feed(html)
    tokens = parser.texts
    start = find_matchups_start(tokens)
    records: list[dict[str, object]] = []

    i = start
    while i < len(tokens) - 3:
        candidate = by_name.get(tokens[i].lower())
        if candidate is None:
            i += 1
            continue

        advantage = parse_percent(tokens[i + 1])
        winrate = parse_percent(tokens[i + 2])
        games = parse_int(tokens[i + 3])
        if advantage is None or winrate is None or games is None:
            i += 1
            continue

        records.append(
            record(page_hero, candidate, advantage, winrate, games)
        )
        i += 4

    if not records:
        raise RuntimeError(
            "Could not parse Dotabuff Matchups table. The page layout may have changed "
            f"or the requested page is unavailable for {page_hero.slug}."
        )
    return records


def parse_embedded_next_data(page_html: str, page_hero: HeroRef, by_name: dict[str, HeroRef]) -> list[dict[str, object]]:
    match = re.search(
        r'<script[^>]+id=["\']__NEXT_DATA__["\'][^>]*>(.*?)</script>',
        page_html,
        flags=re.IGNORECASE | re.DOTALL,
    )
    if not match:
        return []

    try:
        payload = json.loads(html_lib.unescape(match.group(1)))
    except json.JSONDecodeError:
        return []

    records: list[dict[str, object]] = []
    for row in find_matchup_like_dicts(payload):
        name = first_string(row, "name", "localizedName", "localized_name", "heroName")
        if not name:
            continue
        candidate = by_name.get(name.lower())
        if candidate is None:
            continue
        advantage = first_number(row, "advantage", "disadvantage", "advantagePp", "disadvantagePct")
        winrate = first_number(row, "winRate", "winrate", "heroWinRate", "candidateWinrateVsEnemy")
        games = first_int(row, "matches", "matchesPlayed", "games", "gamesPlayed")
        if advantage is None or winrate is None or games is None:
            continue
        records.append(record(page_hero, candidate, advantage, winrate, games))
    return records


def find_matchup_like_dicts(value: object) -> list[dict[str, object]]:
    found: list[dict[str, object]] = []
    if isinstance(value, dict):
        keys = set(value.keys())
        has_name = bool(keys & {"name", "localizedName", "localized_name", "heroName"})
        has_advantage = bool(keys & {"advantage", "disadvantage", "advantagePp", "disadvantagePct"})
        has_games = bool(keys & {"matches", "matchesPlayed", "games", "gamesPlayed"})
        if has_name and has_advantage and has_games:
            found.append(value)
        for child in value.values():
            found.extend(find_matchup_like_dicts(child))
    elif isinstance(value, list):
        for child in value:
            found.extend(find_matchup_like_dicts(child))
    return found


def record(page_hero: HeroRef, candidate: HeroRef, advantage: float, winrate: float, games: int) -> dict[str, object]:
    return {
        "pageHeroId": page_hero.id,
        "pageHeroSlug": page_hero.slug,
        "candidateHeroId": candidate.id,
        "candidateSlug": candidate.slug,
        "enemyHeroId": page_hero.id,
        "enemySlug": page_hero.slug,
        "advantagePp": advantage,
        "candidateWinrateVsEnemy": winrate,
        "gamesPlayed": games,
    }


def find_matchups_start(tokens: Iterable[str]) -> int:
    token_list = list(tokens)
    for index, token in enumerate(token_list):
        if token == "Matchups":
            return index + 1
    raise RuntimeError("Could not find the Dotabuff Matchups section.")


def first_string(row: dict[str, object], *keys: str) -> str | None:
    for key in keys:
        value = row.get(key)
        if isinstance(value, str) and value.strip():
            return value.strip()
    return None


def first_number(row: dict[str, object], *keys: str) -> float | None:
    for key in keys:
        value = row.get(key)
        if isinstance(value, (int, float)):
            return float(value)
        if isinstance(value, str):
            parsed = parse_percent(value) if value.endswith("%") else parse_plain_number(value)
            if parsed is not None:
                return parsed
    return None


def first_int(row: dict[str, object], *keys: str) -> int | None:
    for key in keys:
        value = row.get(key)
        if isinstance(value, int):
            return value
        if isinstance(value, float):
            return int(value)
        if isinstance(value, str):
            parsed = parse_int(value)
            if parsed is not None:
                return parsed
    return None


def parse_percent(text: str) -> float | None:
    if not re.fullmatch(r"[+-]?\d+(?:\.\d+)?%", text):
        return None
    return float(text.removesuffix("%"))


def parse_plain_number(text: str) -> float | None:
    if not re.fullmatch(r"[+-]?\d+(?:\.\d+)?", text):
        return None
    return float(text)


def parse_int(text: str) -> int | None:
    if not re.fullmatch(r"\d{1,3}(?:,\d{3})*|\d+", text):
        return None
    return int(text.replace(",", ""))


if __name__ == "__main__":
    raise SystemExit(main())
