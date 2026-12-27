#!/usr/bin/env python3
"""
Enrich MediDesk offline SQLite catalog with:
  1. Smart offline DGDA -> MedEx/MedEasy fuzzy linking (generic-guarded)
  2. Arogga BD v3 Public JSON API bulk enrichment (generics + unlinked base brands)
  3. Post-enrichment fuzzy linking, VACUUM, quick_check, and atomic swap.

Preserves all existing MedEx/MedEasy URLs as primary links and fills missing
source_url / price / pack_info fields with verified Arogga v3 records.
"""

from __future__ import annotations

import json
import os
import re
import shutil
import sqlite3
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor, as_completed
from decimal import Decimal, InvalidOperation

BASE_DB = os.environ.get("MEDIDESK_BASE_DB", "/tmp/medidesk_base.db")
WORK_DB = os.environ.get("MEDIDESK_WORK_DB", "/tmp/medidesk_work.db")
TARGET_DB = os.environ.get(
    "MEDIDESK_TARGET_DB", "app/src/main/assets/medidesk_catalog.db"
)
AROGGA_SEARCH_URL = "https://api.arogga.com/general/v3/search/"
USER_AGENT = "Mozilla/5.0 (Linux; Android 14) MediDeskCatalogEnricher/1.9"
WORKERS = 16
MAX_PAGES_PER_QUERY = 10
PER_PAGE = 100

STOP_FORM_WORDS = {
    "tablet", "tablets", "tab", "tabs", "tb",
    "capsule", "capsules", "cap", "caps", "cp",
    "syrup", "syr", "suspension", "susp",
    "injection", "injectable", "inj", "iv", "im", "i.v", "i.m", "vial", "ampoule", "amp", "infusion",
    "drops", "drop", "eye", "ear", "nasal", "ophthalmic", "otic", "oral",
    "cream", "ointment", "oint", "gel", "lotion", "spray", "inhaler", "solution", "soln", "sol",
    "powder", "sachet", "suppository", "supp", "granules", "elixir", "emulsion", "soap", "shampoo",
    "liquid", "mouthwash", "gargle", "nebuliser", "nebulizer", "respule", "prefilled", "syringe",
    "sr", "er", "xr", "cr", "dr", "mr", "ds", "plus", "forte", "max", "extra", "junior", "pediatric",
    "paediatric", "kids", "adult", "film", "coated", "enteric", "chewable", "dispersible", "effervescent",
    "sustained", "extended", "modified", "release", "hcl", "sodium", "potassium", "calcium",
}

UNIT_STRIP_RE = re.compile(
    r"\b\d+(?:\.\d+)?\s*(?:mg|mcg|ug|gm|g|kg|ml|l|iu|u|%|meq|mmol)(?:/\d*(?:\.\d+)?\s*(?:mg|mcg|gm|g|ml|l))?\b",
    re.I,
)
PAREN_RE = re.compile(r"\([^)]*\)")
NON_ALNUM_RE = re.compile(r"[^a-z0-9]+")
TRAILING_NUM_RE = re.compile(r"(?:\s+\d+(?:\.\d+)?(?:/\d+(?:\.\d+)?)?)+$")
STRENGTH_COMP_RE = re.compile(
    r"(\d+(?:\.\d+)?|\.\d+)\s*(mcg|ug|mg|gm|gms|gram|grams|g|kg|ml|l|iu|kiu|miu|units?|u|meq|mmol|%)"
    r"(?:\s*/\s*(\d+(?:\.\d+)?)?\s*(ml|l|g|gm|mg|dose|actuation|puff|drop|drops|cap|tab|vial|amp|5ml))?",
    re.I,
)


def norm_text(s: str) -> str:
    return re.sub(r"\s+", " ", (s or "").strip().lower())


def norm_alnum(s: str) -> str:
    return NON_ALNUM_RE.sub("", (s or "").lower())


def strip_base_brand(raw: str) -> str:
    s = (raw or "").strip().lower()
    s = PAREN_RE.sub(" ", s)
    s = s.replace("i.v.", " ").replace("i.m.", " ").replace("i.v/i.m", " ")
    s = UNIT_STRIP_RE.sub(" ", s)
    s = re.sub(r"[-_/.,:;+]+", " ", s)
    s = re.sub(r"\s+", " ", s).strip()
    tokens = [t for t in s.split() if t]
    while len(tokens) > 1 and (tokens[-1] in STOP_FORM_WORDS or re.fullmatch(r"\d+(?:\.\d+)?", tokens[-1])):
        tokens.pop()
    s = " ".join(tokens)
    s = TRAILING_NUM_RE.sub("", s).strip()
    alnum = norm_alnum(s)
    return alnum if alnum else norm_alnum(raw or "")


def base_brand_search_term(raw: str) -> str:
    s = (raw or "").strip()
    s = PAREN_RE.sub(" ", s)
    s = s.replace("I.V.", " ").replace("I.M.", " ").replace("i.v.", " ").replace("i.m.", " ")
    s = UNIT_STRIP_RE.sub(" ", s)
    s = re.sub(r"[-_/.,:;+]+", " ", s)
    tokens = [t for t in s.split() if t]
    while len(tokens) > 1 and (tokens[-1].lower() in STOP_FORM_WORDS or re.fullmatch(r"\d+(?:\.\d+)?", tokens[-1])):
        tokens.pop()
    res = " ".join(tokens).strip()
    return res if len(res) >= 2 else re.sub(r"\s+", " ", (raw or "").strip())


def fmt_dec(val: Decimal) -> str:
    try:
        txt = format(val.normalize(), "f")
        if "." in txt:
            txt = txt.rstrip("0").rstrip(".")
        return txt or "0"
    except Exception:
        return str(val)


def canonical_strength_token(num_s: str, unit_s: str, den_num_s: str | None, den_unit_s: str | None) -> str:
    try:
        num = Decimal(num_s)
    except InvalidOperation:
        return norm_alnum(f"{num_s}{unit_s}")
    u = unit_s.lower()
    if u in ("gm", "gms", "gram", "grams"):
        u = "g"
    elif u == "ug":
        u = "mcg"
    elif u in ("unit", "units"):
        u = "u"
    if u == "g" and num < Decimal("1"):
        num = num * Decimal("1000")
        u = "mg"
    elif u == "mg" and num >= Decimal("1000") and (num % Decimal("1000") == 0):
        num = num / Decimal("1000")
        u = "g"
    elif u == "mcg" and num >= Decimal("1000") and (num % Decimal("1000") == 0):
        num = num / Decimal("1000")
        u = "mg"

    if den_unit_s:
        du = den_unit_s.lower()
        if du == "gm":
            du = "g"
        if du == "5ml":
            den, du = Decimal("5"), "ml"
        else:
            den = Decimal(den_num_s) if den_num_s else Decimal("1")
        if u == "g" and du == "ml" and den == Decimal("100"):
            return f"{fmt_dec(num)}%"
        if u == "mg" and du == "ml" and den == Decimal("100"):
            return f"{fmt_dec(num / Decimal('1000'))}%"
        if den == Decimal("1"):
            return f"{fmt_dec(num)}{u}/{du}"
        return f"{fmt_dec(num)}{u}/{fmt_dec(den)}{du}"
    return f"{fmt_dec(num)}{u}"


def strength_keys(strength: str) -> set[str]:
    s = (strength or "").strip().lower()
    if not s:
        return set()
    s = s.replace(",", "").replace("×", "x")
    matches = list(STRENGTH_COMP_RE.finditer(s))
    if not matches:
        raw = norm_alnum(s)
        return {raw} if raw else set()
    toks, alt_toks, base_toks = [], [], []
    for m in matches:
        c = canonical_strength_token(m.group(1), m.group(2), m.group(3), m.group(4))
        toks.append(c)
        if c.endswith("%"):
            try:
                alt_toks.append(f"{fmt_dec(Decimal(c[:-1]) * Decimal('10'))}mg/ml")
            except InvalidOperation:
                alt_toks.append(c)
        elif c.endswith("mg/ml"):
            try:
                alt_toks.append(f"{fmt_dec(Decimal(c[:-5]) / Decimal('10'))}%")
            except InvalidOperation:
                alt_toks.append(c)
        else:
            alt_toks.append(c)
        base_toks.append(canonical_strength_token(m.group(1), m.group(2), None, None))
    return {"+".join(sorted(toks)), "+".join(sorted(alt_toks)), "BASE:" + "+".join(sorted(base_toks))}


def form_family(form: str) -> str:
    f = (form or "").lower()
    if not f:
        return "other"
    for k, v in (
        ("tab", "tab"), ("caplet", "tab"), ("cap", "cap"), ("susp", "susp"),
        ("syr", "syr"), ("elixir", "syr"), ("inj", "inj"), ("infus", "inj"),
        ("vial", "inj"), ("amp", "inj"), ("drop", "drop"), ("ophthalmic", "drop"),
        ("otic", "drop"), ("cream", "cream"), ("oint", "oint"), ("gel", "gel"),
        ("spray", "spray"), ("nasal", "spray"), ("inhal", "inh"), ("nebul", "inh"),
        ("respul", "inh"), ("supp", "supp"), ("powd", "pow"), ("sachet", "pow"),
        ("granul", "pow"), ("sol", "sol"), ("liquid", "sol"), ("mouth", "sol"),
        ("gargle", "sol"), ("lotion", "sol"),
    ):
        if k in f:
            return v
    return "other"


def generic_core_tokens(name: str) -> set[str]:
    s = PAREN_RE.sub(" ", (name or "").lower())
    s = re.sub(r"[^a-z0-9]+", " ", s)
    ignore = {
        "hcl", "hydrochloride", "sodium", "potassium", "calcium", "maleate", "tartrate",
        "succinate", "fumarate", "sulfate", "sulphate", "acetate", "citrate", "phosphate",
        "mesylate", "besylate", "bp", "usp", "inn", "and", "with", "base", "acid", "hydrate",
        "monohydrate", "dihydrate", "trihydrate", "anhydrous", "micronized",
    }
    return {t for t in s.split() if len(t) >= 3 and t not in ignore}


def generic_overlap_ok(g1: set[str], g2: set[str]) -> bool:
    if not g1 or not g2:
        return False
    inter = g1 & g2
    if not inter:
        return False
    smaller = min(len(g1), len(g2))
    return True if smaller == 1 else (len(inter) / smaller) >= 0.5


def format_arogga_price(item: dict) -> tuple[str, str]:
    pv_list = item.get("pv") or []
    pv = pv_list[0] if pv_list and isinstance(pv_list[0], dict) else {}
    mrp = pv.get("pv_mrp")
    b2c_mrp = pv.get("pv_b2c_mrp")
    base_unit = (pv.get("pu_base_unit_label") or "").strip() or "unit"
    sales_unit = (pv.get("pu_b2c_sales_unit_label") or "").strip()
    mult = pv.get("pu_b2c_base_unit_multiplier")

    price_str, pack_str = "", ""
    try:
        if mrp is not None and float(mrp) > 0:
            price_str = f"Unit Price: ৳ {float(mrp):.2f}"
    except (TypeError, ValueError):
        pass
    try:
        if b2c_mrp is not None and float(b2c_mrp) > 0:
            bv = float(b2c_mrp)
            if mult and int(mult) > 1 and sales_unit:
                pack_str = f"({int(mult)}'s {sales_unit}: ৳ {bv:.2f})"
            elif sales_unit:
                pack_str = f"({sales_unit}: ৳ {bv:.2f})"
            if not price_str:
                price_str = f"{sales_unit or base_unit}: ৳ {bv:.2f}"
    except (TypeError, ValueError):
        pass
    return price_str, pack_str


def fetch_json(url: str, retries: int = 3) -> dict | None:
    for attempt in range(retries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, "Accept": "application/json"})
            with urllib.request.urlopen(req, timeout=18) as resp:
                if resp.status == 200:
                    return json.loads(resp.read().decode("utf-8", errors="replace"))
                if resp.status in (429, 500, 502, 503, 504):
                    time.sleep(0.5 * (attempt + 1))
                    continue
                return None
        except (urllib.error.URLError, urllib.error.HTTPError, TimeoutError, json.JSONDecodeError, OSError):
            time.sleep(0.4 * (attempt + 1))
    return None


def fetch_arogga_query(query: str, max_pages: int = MAX_PAGES_PER_QUERY) -> list[dict]:
    q = (query or "").strip()
    if len(q) < 2:
        return []
    encoded = urllib.parse.quote(q)
    d1 = fetch_json(f"{AROGGA_SEARCH_URL}?_type=medicine&_search={encoded}&_page=1&_perPage={PER_PAGE}")
    if not d1 or not isinstance(d1.get("data"), list):
        return []
    items = list(d1["data"])
    total = int(d1.get("total") or 0)
    if total > PER_PAGE and len(items) == PER_PAGE:
        pages = min(max_pages, (total + PER_PAGE - 1) // PER_PAGE)
        for p in range(2, pages + 1):
            dp = fetch_json(f"{AROGGA_SEARCH_URL}?_type=medicine&_search={encoded}&_page={p}&_perPage={PER_PAGE}")
            if not dp or not dp.get("data"):
                break
            items.extend(dp["data"])
            if len(dp["data"]) < PER_PAGE:
                break
    return items


def run_offline_fuzzy_link(con: sqlite3.Connection, label: str) -> tuple[int, int]:
    cur = con.cursor()
    generics = {gid: generic_core_tokens(gname) for gid, gname in cur.execute("SELECT id, name FROM generics")}
    rows = cur.execute(
        "SELECT id, brand_name, generic_id, strength, form, price, pack_info, source_url FROM brands"
    ).fetchall()

    def host_prio(url: str) -> int:
        if "medex.com.bd" in url:
            return 3
        if "medeasy.health" in url:
            return 2
        if "arogga.com" in url:
            return 1
        return 0

    linked_by_base_gen: dict[tuple[str, int], list[tuple]] = defaultdict(list)
    linked_by_base: dict[str, list[tuple]] = defaultdict(list)
    unlinked = []

    for row in rows:
        bid, bname, gid, strength, form, price, pack_info, surl = row
        surl = (surl or "").strip()
        if surl:
            bkey = strip_base_brand(bname)
            entry = (bid, bkey, gid, strength_keys(strength), form_family(form), price or "", pack_info or "", surl, host_prio(surl))
            linked_by_base_gen[(bkey, gid)].append(entry)
            linked_by_base[bkey].append(entry)
        else:
            unlinked.append(row)

    updates = []
    price_fills = 0
    for bid, bname, gid, strength, form, price, pack_info, _ in unlinked:
        bkey = strip_base_brand(bname)
        if not bkey:
            continue
        skeys = strength_keys(strength)
        exact_skeys = {k for k in skeys if not k.startswith("BASE:")}
        base_skeys = {k for k in skeys if k.startswith("BASE:")}
        ffam = form_family(form)
        gtoks = generics.get(gid, set())

        cands = linked_by_base_gen.get((bkey, gid), [])
        strict_gen = True
        if not cands:
            cands = [c for c in linked_by_base.get(bkey, []) if generic_overlap_ok(gtoks, generics.get(c[2], set()))]
            strict_gen = False
        if not cands:
            continue

        best, best_score = None, -1
        for c in cands:
            _, _, _, cskeys, cffam, cprice, _, _, cprio = c
            c_exact = {k for k in cskeys if not k.startswith("BASE:")}
            c_base = {k for k in cskeys if k.startswith("BASE:")}
            score = 40 if strict_gen else 25
            if exact_skeys and (exact_skeys & c_exact):
                score += 45
            elif base_skeys and (base_skeys & c_base):
                score += 25
            elif not exact_skeys and not c_exact:
                score += 20
            elif strict_gen and len(cands) == 1 and (ffam == cffam or ffam == "other" or cffam == "other"):
                score += 12
            else:
                continue
            if ffam == cffam and ffam != "other":
                score += 15
            elif ffam == "other" or cffam == "other":
                score += 5
            if cprice:
                score += 4
            score += cprio
            if score > best_score:
                best_score, best = score, c

        if best and best_score >= 60:
            new_url = best[7]
            new_price = price if (price or "").strip() else best[5]
            new_pack = pack_info if (pack_info or "").strip() else best[6]
            if not (price or "").strip() and new_price:
                price_fills += 1
            updates.append((new_url, new_price, new_pack, bid))

    if updates:
        cur.executemany("UPDATE brands SET source_url = ?, price = ?, pack_info = ? WHERE id = ?", updates)
        con.commit()
    print(f"[{label}] Offline fuzzy linked {len(updates)} rows (price backfilled: {price_fills})", flush=True)
    return len(updates), price_fills


def main() -> int:
    t0 = time.time()
    if not os.path.exists(BASE_DB):
        print(f"ERROR: Base DB not found at {BASE_DB}")
        return 1
    shutil.copy2(BASE_DB, WORK_DB)
    con = sqlite3.connect(WORK_DB)
    con.execute("PRAGMA journal_mode = WAL")
    con.execute("PRAGMA synchronous = NORMAL")
    cur = con.cursor()

    def print_stats(tag: str) -> None:
        total = cur.execute("SELECT COUNT(*) FROM brands").fetchone()[0]
        linked = cur.execute("SELECT COUNT(*) FROM brands WHERE TRIM(COALESCE(source_url,'')) != ''").fetchone()[0]
        priced = cur.execute("SELECT COUNT(*) FROM brands WHERE TRIM(COALESCE(price,'')) != ''").fetchone()[0]
        hosts = dict(cur.execute(
            "SELECT CASE WHEN source_url LIKE '%medex%' THEN 'medex' "
            "WHEN source_url LIKE '%medeasy%' THEN 'medeasy' "
            "WHEN source_url LIKE '%arogga%' THEN 'arogga' "
            "WHEN TRIM(COALESCE(source_url,''))='' THEN 'empty' ELSE 'other' END h, "
            "COUNT(*) FROM brands GROUP BY h"
        ).fetchall())
        print(f"[{tag}] total={total}, linked={linked} ({linked*100/total:.1f}%), priced={priced} ({priced*100/total:.1f}%), hosts={hosts}", flush=True)

    print_stats("START")
    run_offline_fuzzy_link(con, "PASS-A1")
    print_stats("AFTER-A1")

    generics_rows = cur.execute("SELECT id, name FROM generics ORDER BY id").fetchall()
    gen_queries, seen_gq = [], set()
    for _, gname in generics_rows:
        q = PAREN_RE.sub("", gname).strip()
        if "+" in q:
            q = " ".join([p.strip() for p in q.split("+") if p.strip()][:2])
        q = re.sub(r"\s+", " ", q).strip()
        if len(q) >= 3 and q.lower() not in seen_gq:
            seen_gq.add(q.lower())
            gen_queries.append(q)

    print(f"[AROGGA-GEN] Querying {len(gen_queries)} generic terms with {WORKERS} threads...", flush=True)
    arogga_items: dict[int, dict] = {}
    t_gen, done = time.time(), 0
    with ThreadPoolExecutor(max_workers=WORKERS) as ex:
        futs = {ex.submit(fetch_arogga_query, q, MAX_PAGES_PER_QUERY): q for q in gen_queries}
        for fut in as_completed(futs):
            done += 1
            for item in fut.result():
                pid = item.get("p_id")
                if pid:
                    arogga_items[int(pid)] = item
            if done % 400 == 0 or done == len(gen_queries):
                print(f"  [AROGGA-GEN] {done}/{len(gen_queries)} unique={len(arogga_items)} ({time.time()-t_gen:.1f}s)", flush=True)

    def apply_arogga_matches(items_map: dict[int, dict], label: str, insert_new: bool = False) -> None:
        gen_map_id_toks = {gid: generic_core_tokens(gname) for gid, gname in cur.execute("SELECT id, name FROM generics")}
        gen_norm_to_id = {norm_text(gname): gid for gid, gname in cur.execute("SELECT id, name FROM generics")}
        gen_base_to_id = {}
        for gid, gname in cur.execute("SELECT id, name FROM generics"):
            bn = norm_text(PAREN_RE.sub("", gname))
            if bn and bn not in gen_base_to_id:
                gen_base_to_id[bn] = gid
        comp_norm_to_id = {norm_text(cname): cid for cid, cname in cur.execute("SELECT id, name FROM companies")}
        next_gen_id = (cur.execute("SELECT MAX(id) FROM generics").fetchone()[0] or 0) + 1
        next_comp_id = (cur.execute("SELECT MAX(id) FROM companies").fetchone()[0] or 0) + 1

        a_by_base: dict[str, list[tuple]] = defaultdict(list)
        for pid, item in items_map.items():
            pname = (item.get("p_name") or "").strip()
            if not pname:
                continue
            bkey = strip_base_brand(pname)
            if not bkey:
                continue
            price_str, pack_str = format_arogga_price(item)
            a_by_base[bkey].append((
                pid, bkey, strength_keys(item.get("p_strength") or ""),
                form_family(item.get("p_form") or ""), generic_core_tokens(item.get("p_generic_name") or ""),
                price_str, pack_str, f"{AROGGA_SEARCH_URL}?_product_id={pid}", item
            ))

        existing_rows = cur.execute(
            "SELECT id, brand_name, generic_id, strength, form, price, pack_info, source_url, brand_name_norm, strength_norm, form_norm FROM brands"
        ).fetchall()
        existing_keys, used_pids = set(), set()
        url_updates, price_updates = [], []

        for bid, bname, gid, strength, form, price, pack_info, surl, bnorm, snorm, fnorm in existing_rows:
            existing_keys.add((bnorm, snorm, fnorm))
            surl_clean = (surl or "").strip()
            price_clean = (price or "").strip()
            if surl_clean and price_clean:
                if "_product_id=" in surl_clean:
                    try:
                        used_pids.add(int(surl_clean.split("_product_id=")[-1].split("&")[0]))
                    except ValueError:
                        pass
                continue
            bkey = strip_base_brand(bname)
            cands = a_by_base.get(bkey)
            if not cands:
                continue
            skeys = strength_keys(strength)
            exact_skeys = {k for k in skeys if not k.startswith("BASE:")}
            base_skeys = {k for k in skeys if k.startswith("BASE:")}
            ffam = form_family(form)
            gtoks = gen_map_id_toks.get(gid, set())

            best, best_score = None, -1
            for c in cands:
                pid, _, cskeys, cffam, cgtoks, cprice, _, _, _ = c
                if gtoks and cgtoks and not generic_overlap_ok(gtoks, cgtoks):
                    continue
                c_exact = {k for k in cskeys if not k.startswith("BASE:")}
                c_base = {k for k in cskeys if k.startswith("BASE:")}
                score = 35 if (gtoks and cgtoks) else 10
                if exact_skeys and (exact_skeys & c_exact):
                    score += 45
                elif base_skeys and (base_skeys & c_base):
                    score += 28
                elif not exact_skeys and not c_exact:
                    score += 20
                elif len(cands) == 1 and (ffam == cffam or ffam == "other" or cffam == "other"):
                    score += 14
                else:
                    continue
                if ffam == cffam and ffam != "other":
                    score += 15
                elif ffam == "other" or cffam == "other":
                    score += 5
                if cprice:
                    score += 5
                if score > best_score:
                    best_score, best = score, c

            if best and best_score >= 60:
                pid, _, _, _, _, cprice, cpack, csurl, _ = best
                used_pids.add(pid)
                if not surl_clean:
                    url_updates.append((csurl, price_clean or cprice, (pack_info or "").strip() or cpack, bid))
                elif not price_clean and cprice:
                    price_updates.append((cprice, (pack_info or "").strip() or cpack, bid))

        if url_updates:
            cur.executemany("UPDATE brands SET source_url = ?, price = ?, pack_info = ? WHERE id = ?", url_updates)
        if price_updates:
            cur.executemany("UPDATE brands SET price = ?, pack_info = ? WHERE id = ?", price_updates)

        inserted = 0
        if insert_new:
            new_brands, new_generics, new_companies = [], [], []
            for pid, item in items_map.items():
                if pid in used_pids:
                    continue
                pname = re.sub(r"\s+", " ", (item.get("p_name") or "").strip())
                gname = re.sub(r"\s+", " ", (item.get("p_generic_name") or "").strip())
                cname = re.sub(r"\s+", " ", (item.get("p_brand") or "").strip())
                strength = re.sub(r"\s+", " ", (item.get("p_strength") or "").strip())
                form = re.sub(r"\s+", " ", (item.get("p_form") or "").strip())
                if len(pname) < 2 or not gname:
                    continue
                bnorm, snorm, fnorm = norm_text(pname), norm_alnum(strength), norm_text(form)
                key = (bnorm, snorm, fnorm)
                if key in existing_keys:
                    continue
                gnorm, gbase = norm_text(gname), norm_text(PAREN_RE.sub("", gname))
                gid = gen_norm_to_id.get(gnorm) or gen_base_to_id.get(gbase)
                if gid is None:
                    gid = next_gen_id
                    next_gen_id += 1
                    gen_norm_to_id[gnorm] = gid
                    if gbase:
                        gen_base_to_id[gbase] = gid
                    desc = (item.get("p_short_description") or "").strip()
                    new_generics.append((gid, gname, gnorm, gbase, desc[:600] if desc else ""))
                cnorm = norm_text(cname or "Unknown Manufacturer")
                cid = comp_norm_to_id.get(cnorm)
                if cid is None:
                    cid = next_comp_id
                    next_comp_id += 1
                    comp_norm_to_id[cnorm] = cid
                    new_companies.append((cid, cname or "Unknown Manufacturer"))
                price_str, pack_str = format_arogga_price(item)
                new_brands.append((
                    pname, bnorm, gid, cid, strength, snorm, form, fnorm,
                    price_str, pack_str, "", "allopathic", 0, f"{AROGGA_SEARCH_URL}?_product_id={pid}"
                ))
                existing_keys.add(key)
                inserted += 1

            if new_generics:
                cur.executemany("INSERT INTO generics (id, name, name_norm, base_norm, indication) VALUES (?, ?, ?, ?, ?)", new_generics)
            if new_companies:
                cur.executemany("INSERT INTO companies (id, name) VALUES (?, ?)", new_companies)
            if new_brands:
                cur.executemany(
                    "INSERT INTO brands (brand_name, brand_name_norm, generic_id, company_id, strength, strength_norm, form, form_norm, price, pack_info, dar, med_type, last_online_updated_at, source_url) "
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    new_brands,
                )

        con.commit()
        print(f"[{label}] Linked={len(url_updates)}, PriceFilled={len(price_updates)}, Inserted={inserted}", flush=True)

    apply_arogga_matches(arogga_items, "AROGGA-PASS1", insert_new=False)
    print_stats("AFTER-AROGGA1")

    unlinked_brands = cur.execute("SELECT DISTINCT brand_name FROM brands WHERE TRIM(COALESCE(source_url,'')) = ''").fetchall()
    brand_queries, seen_bq = [], set()
    for (bname,) in unlinked_brands:
        q = base_brand_search_term(bname)
        if len(q) >= 2 and q.lower() not in seen_bq:
            seen_bq.add(q.lower())
            brand_queries.append(q)

    print(f"[AROGGA-BRAND] Querying {len(brand_queries)} unlinked base brand terms with {WORKERS} threads...", flush=True)
    t_b, done, added_new = time.time(), 0, 0
    with ThreadPoolExecutor(max_workers=WORKERS) as ex:
        futs = {ex.submit(fetch_arogga_query, q, 2): q for q in brand_queries}
        for fut in as_completed(futs):
            done += 1
            for item in fut.result():
                pid = item.get("p_id")
                if pid and int(pid) not in arogga_items:
                    arogga_items[int(pid)] = item
                    added_new += 1
            if done % 1000 == 0 or done == len(brand_queries):
                print(f"  [AROGGA-BRAND] {done}/{len(brand_queries)} total_unique={len(arogga_items)} new={added_new} ({time.time()-t_b:.1f}s)", flush=True)

    apply_arogga_matches(arogga_items, "AROGGA-PASS2", insert_new=True)
    print_stats("AFTER-AROGGA2")

    run_offline_fuzzy_link(con, "PASS-C")
    print_stats("FINAL")

    print("[OPTIMIZE] Running VACUUM and PRAGMA quick_check...", flush=True)
    con.execute("PRAGMA journal_mode = DELETE")
    con.execute("VACUUM")
    chk = cur.execute("PRAGMA quick_check").fetchone()[0]
    con.close()
    print(f"[OPTIMIZE] quick_check={chk}, size={os.path.getsize(WORK_DB)/(1024*1024):.2f} MB, elapsed={time.time()-t0:.1f}s", flush=True)
    if chk != "ok":
        return 2
    os.makedirs(os.path.dirname(TARGET_DB), exist_ok=True)
    shutil.copy2(WORK_DB, TARGET_DB)
    print(f"[SWAP] Updated {TARGET_DB} ({os.path.getsize(TARGET_DB)/(1024*1024):.2f} MB)", flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
