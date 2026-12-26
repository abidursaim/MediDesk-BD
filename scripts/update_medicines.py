#!/usr/bin/env python3
"""
Automated Bangladesh medicine catalog & price updater for MediDesk.

Crawls paginated public brand listings from:
  https://medex.com.bd/brands?alpha=<a..z>&page=<1..15>

Merges results into data/medicines.json keyed by unique `id` (e.g. `medex_12345`)
so partial runs never wipe previously synced medicines. Writes checkpoints every
250 medicines and outputs minified UTF-8 JSON for low-RAM streaming on Android.
"""

from __future__ import annotations

import json
import os
import random
import re
import sys
import time
from datetime import datetime, timezone
from pathlib import Path
from typing import Any
from urllib.parse import urljoin

import requests
from bs4 import BeautifulSoup

BASE_URL = "https://medex.com.bd"
OUTPUT_PATH = Path("data/medicines.json")
CHECKPOINT_INTERVAL = 250
DEFAULT_ALPHAS = "abcdefghijklmnopqrstuvwxyz"
DEFAULT_MAX_PAGES = 15

HEADERS = {
    "User-Agent": (
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 "
        "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
    ),
    "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
    "Accept-Language": "en-US,en;q=0.9",
}

PRICE_NUMBER_RE = re.compile(r"৳\s*([0-9,]+(?:\.[0-9]+)?)")
BRAND_ID_RE = re.compile(r"/brands/(\d+)/")
MULTI_PACK_RE = re.compile(r"(\d+)\s*[x×]\s*(\d+)\s*:\s*৳?\s*([0-9,]+(?:\.[0-9]+)?)", re.I)


def polite_delay() -> None:
    time.sleep(random.uniform(0.45, 0.60))


def fetch_html(session: requests.Session, url: str, retries: int = 4) -> str | None:
    for attempt in range(retries):
        try:
            resp = session.get(url, headers=HEADERS, timeout=25)
            if resp.status_code == 429:
                wait = (2 ** attempt) * 3.0 + random.uniform(0.5, 1.5)
                print(f"[429] Rate limited on {url}; backing off {wait:.1f}s", file=sys.stderr)
                time.sleep(wait)
                continue
            if resp.status_code >= 500:
                wait = (2 ** attempt) * 1.8
                print(f"[{resp.status_code}] Server error on {url}; retrying in {wait:.1f}s", file=sys.stderr)
                time.sleep(wait)
                continue
            if resp.status_code == 404:
                return None
            resp.raise_for_status()
            return resp.text
        except requests.RequestException as exc:
            wait = (2 ** attempt) * 1.5 + random.uniform(0.2, 0.8)
            print(f"[NET] Attempt {attempt + 1}/{retries} failed for {url}: {exc}", file=sys.stderr)
            if attempt < retries - 1:
                time.sleep(wait)
    return None


def parse_price(text: str | None) -> float | None:
    if not text:
        return None
    m = PRICE_NUMBER_RE.search(text)
    if not m:
        return None
    try:
        val = float(m.group(1).replace(",", ""))
        return round(val, 2) if val > 0 else None
    except ValueError:
        return None


def extract_brand_id(url: str) -> str | None:
    m = BRAND_ID_RE.search(url)
    return f"medex_{m.group(1)}" if m else None


def normalize_pack_info(raw: str | None) -> str | None:
    if not raw:
        return None
    cleaned = re.sub(r"\s+", " ", raw).strip()
    if not cleaned:
        return None
    m = MULTI_PACK_RE.search(cleaned)
    if m:
        packs = int(m.group(1))
        per_pack = int(m.group(2))
        price = m.group(3)
        if packs > 0 and per_pack > 0:
            return f"({packs * per_pack}'s pack: ৳ {price})"
    return cleaned


def clean_text(el: Any) -> str:
    if el is None:
        return ""
    return re.sub(r"\s+", " ", el.get_text(" ", strip=True)).strip()


def load_existing_catalog(path: Path) -> dict[str, dict[str, Any]]:
    if not path.exists():
        return {}
    try:
        with path.open("r", encoding="utf-8") as fh:
            data = json.load(fh)
        entries = data.get("medicines", []) if isinstance(data, dict) else data
        catalog: dict[str, dict[str, Any]] = {}
        for item in entries:
            if isinstance(item, dict) and item.get("id"):
                catalog[str(item["id"])] = item
        print(f"Loaded {len(catalog)} existing medicines from {path}")
        return catalog
    except Exception as exc:
        print(f"[WARN] Could not read existing {path}: {exc}", file=sys.stderr)
        return {}


def save_catalog(catalog: dict[str, dict[str, Any]], path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    sorted_items = sorted(
        catalog.values(),
        key=lambda m: (
            str(m.get("brandName", "")).lower(),
            str(m.get("strength", "")).lower(),
            str(m.get("dosageForm", "")).lower(),
            str(m.get("id", "")),
        ),
    )
    payload = {
        "schemaVersion": 1,
        "generatedAt": datetime.now(timezone.utc).isoformat().replace("+00:00", "Z"),
        "totalCount": len(sorted_items),
        "medicines": sorted_items,
    }
    tmp_path = path.with_suffix(".json.tmp")
    with tmp_path.open("w", encoding="utf-8") as fh:
        json.dump(payload, fh, ensure_ascii=False, separators=(",", ":"))
    tmp_path.replace(path)
    print(f"Saved {len(sorted_items)} medicines to {path}")


def extract_listing_urls(html: str) -> list[str]:
    soup = BeautifulSoup(html, "html.parser")
    seen: set[str] = set()
    urls: list[str] = []
    for anchor in soup.select("a.hoverable-block[href*='/brands/'], a[href*='/brands/']"):
        href = anchor.get("href", "").strip()
        if not href:
            continue
        full_url = urljoin(BASE_URL, href)
        if not BRAND_ID_RE.search(full_url):
            continue
        if full_url not in seen:
            seen.add(full_url)
            urls.append(full_url)
    return urls


def parse_brand_page(html: str, source_url: str) -> dict[str, Any] | None:
    med_id = extract_brand_id(source_url)
    if not med_id:
        return None

    soup = BeautifulSoup(html, "html.parser")
    h1 = soup.select_one("h1.page-heading-1-l")
    if not h1:
        return None

    subtitle = h1.select_one("small.h1-subtitle")
    dosage_form = clean_text(subtitle)
    if subtitle:
        subtitle.decompose()
    brand_name = clean_text(h1)
    if not brand_name:
        return None

    generic_name = ""
    strength = ""
    manufacturer = ""

    for div in soup.select("div[title]"):
        title = (div.get("title") or "").strip().lower()
        if title == "generic name":
            g_link = div.select_one("a")
            generic_name = clean_text(g_link) if g_link else clean_text(div)
        elif title == "strength":
            strength = clean_text(div)
        elif title == "manufactured by":
            m_link = div.select_one("a")
            manufacturer = clean_text(m_link) if m_link else clean_text(div)

    unit_price: float | None = None
    strip_price: float | None = None
    pack_info: str | None = None

    pkg_wrapper = soup.select_one("div.packages-wrapper") or soup.select_one("div.package-container")
    if pkg_wrapper:
        pack_span = pkg_wrapper.select_one("span.pack-size-info")
        if pack_span:
            pack_info = normalize_pack_info(clean_text(pack_span))

        wrapper_text = clean_text(pkg_wrapper)
        unit_match = re.search(r"Unit\s*Price\s*:\s*৳\s*([0-9,]+(?:\.[0-9]+)?)", wrapper_text, re.I)
        if unit_match:
            try:
                unit_price = round(float(unit_match.group(1).replace(",", "")), 2)
            except ValueError:
                unit_price = None

        strip_match = re.search(r"Strip\s*Price\s*:\s*৳\s*([0-9,]+(?:\.[0-9]+)?)", wrapper_text, re.I)
        if strip_match:
            try:
                strip_price = round(float(strip_match.group(1).replace(",", "")), 2)
            except ValueError:
                strip_price = None

        if unit_price is None:
            unit_price = parse_price(wrapper_text)

    if strip_price is None and unit_price is not None:
        form_lower = dosage_form.lower()
        if any(tok in form_lower for tok in ("tablet", "capsule", "caplet")):
            strip_price = round(unit_price * 10.0, 2)

    return {
        "id": med_id,
        "brandName": brand_name,
        "dosageForm": dosage_form,
        "strength": strength,
        "genericName": generic_name,
        "manufacturer": manufacturer,
        "unitPriceBdt": unit_price if unit_price is not None else 0.0,
        "stripPriceBdt": strip_price,
        "packInfo": pack_info,
        "sourceUrl": source_url,
        "lastUpdated": int(time.time() * 1000),
        "source": "Auto-Sync DB",
    }


def crawl_catalog(
    alphas: str = DEFAULT_ALPHAS,
    max_pages: int = DEFAULT_MAX_PAGES,
) -> None:
    catalog = load_existing_catalog(OUTPUT_PATH)
    session = requests.Session()
    updated_since_checkpoint = 0
    total_fetched = 0

    try:
        for alpha in alphas:
            for page in range(1, max_pages + 1):
                list_url = f"{BASE_URL}/brands?alpha={alpha}&page={page}"
                print(f"Fetching listing: {list_url}")
                listing_html = fetch_html(session, list_url)
                polite_delay()
                if not listing_html:
                    break

                brand_urls = extract_listing_urls(listing_html)
                if not brand_urls:
                    print(f"No more brands for alpha='{alpha}' page={page}; moving to next letter.")
                    break

                for brand_url in brand_urls:
                    brand_html = fetch_html(session, brand_url)
                    polite_delay()
                    if not brand_html:
                        continue
                    record = parse_brand_page(brand_html, brand_url)
                    if not record:
                        continue
                    catalog[record["id"]] = record
                    total_fetched += 1
                    updated_since_checkpoint += 1

                    if updated_since_checkpoint >= CHECKPOINT_INTERVAL:
                        save_catalog(catalog, OUTPUT_PATH)
                        updated_since_checkpoint = 0
    except KeyboardInterrupt:
        print("\nInterrupted — saving checkpoint before exit.", file=sys.stderr)
    finally:
        save_catalog(catalog, OUTPUT_PATH)
        print(f"Sync complete. Fetched/updated {total_fetched} entries in this run. Total: {len(catalog)}.")


if __name__ == "__main__":
    alphas_arg = os.environ.get("MEDEX_ALPHAS", DEFAULT_ALPHAS).strip().lower() or DEFAULT_ALPHAS
    try:
        max_pages_arg = max(1, int(os.environ.get("MEDEX_MAX_PAGES", str(DEFAULT_MAX_PAGES))))
    except ValueError:
        max_pages_arg = DEFAULT_MAX_PAGES
    crawl_catalog(alphas=alphas_arg, max_pages=max_pages_arg)
