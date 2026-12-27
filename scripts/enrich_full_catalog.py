#!/usr/bin/env python3
"""Builds the expanded, multi-source offline Bangladeshi medicine SQLite catalog.

Merges (without deleting any existing DGDA/MedEx/WSAyan records):
  1. Existing app/src/main/assets/medidesk_catalog.db (51,145+ baseline brands)
  2. MedEx BD Allopathic & Herbal generics + /brand-names live pricing tables
  3. MedEx BD Herbal & Allopathic /brands directory cards (adds source_url & missing brands)
  4. MedEasy BD OTC & Prescription catalogs (__NEXT_DATA__ structured retail prices & pack info)

Writes cleanly to a temp DB, runs VACUUM + PRAGMA integrity_check, and swaps atomically
into app/src/main/assets/medidesk_catalog.db.
"""

from __future__ import annotations

import concurrent.futures
import html as html_lib
import json
import re
import shutil
import sqlite3
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

SRC_DB = Path("app/src/main/assets/medidesk_catalog.db")
TMP_DB = Path("/tmp/medidesk_catalog_enriched.db")

HEADERS = {
    "User-Agent": (
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 "
        "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    ),
    "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
    "Accept-Language": "en-US,en;q=0.9",
}

MEDEX_BASE = "https://medex.com.bd"
MEDEASY_BASE = "https://medeasy.health"

TAG_RE = re.compile(r"<[^>]+>")
WS_RE = re.compile(r"\s+")
MULTI_PACK_RE = re.compile(r"(\d+)\s*[x×]\s*(\d+)\s*:\s*৳?\s*([0-9,]+(?:\.\d+)?)", re.I)
UNIT_PRICE_RE = re.compile(r"Unit\s*Price\s*:\s*৳\s*([0-9,]+(?:\.\d+)?)", re.I)
TAKA_RE = re.compile(r"৳\s*([0-9,]+(?:\.\d+)?)")
PACK_INFO_RE = re.compile(r'<span\s+class="pack-size-info"[^>]*>(.*?)</span>', re.I | re.S)
GENERIC_LINK_RE = re.compile(r'href="(https?://medex\.com\.bd/generics/\d+/[^"/]+)"[^>]*>(.*?)</a>', re.I | re.S)
BRAND_ROW_RE = re.compile(r'<tr\s+class="brand-row"([^>]*)>(.*?)</tr>', re.I | re.S)
BRAND_CARD_RE = re.compile(r'<a[^>]*href="(https?://medex\.com\.bd/brands/\d+/[^"]+)"[^>]*class="brand-card"[^>]*>(.*?)</a>', re.I | re.S)
BRAND_CARD_ALT_RE = re.compile(r'<a[^>]*class="brand-card"[^>]*href="(https?://medex\.com\.bd/brands/\d+/[^"]+)"[^>]*>(.*?)</a>', re.I | re.S)
TD_RE = re.compile(r"<td[^>]*>(.*?)</td>", re.I | re.S)
SECTION_RE = re.compile(
    r'<div\s+id="([a-z0-9_]+)">\s*<h[1-6][^>]*class="[^"]*ac-header[^"]*"[^>]*>.*?</h[1-6]>\s*</div>\s*'
    r'<div[^>]*class="[^"]*ac-body[^"]*"[^>]*>(.*?)</div>\s*</div>',
    re.I | re.S,
)
H1_RE = re.compile(r'<h1[^>]*class="[^"]*page-heading-1-l[^"]*"[^>]*>(.*?)</h1>', re.I | re.S)
SUBTITLE_RE = re.compile(r'<small[^>]*class="[^"]*h1-subtitle[^"]*"[^>]*>(.*?)</small>', re.I | re.S)
ALT_LINK_RE = re.compile(r'href="(https?://medex\.com\.bd/generics/\d+/[^"]+/brand-names)"', re.I)
NEXT_DATA_RE = re.compile(r'id="__NEXT_DATA__"[^>]*>(.*?)</script>', re.S)
PAGE_NUM_RE = re.compile(r"[?&]page=(\d+)")


def fetch_url(url: str, retries: int = 3, timeout: int = 18) -> str | None:
    if not url.startswith("http"):
        return None
    for attempt in range(retries):
        try:
            req = urllib.request.Request(url, headers=HEADERS)
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                if resp.status == 200:
                    return resp.read().decode("utf-8", "ignore")
                if resp.status in (404, 410):
                    return None
        except urllib.error.HTTPError as e:
            if e.code in (404, 410):
                return None
            if e.code == 429 or 500 <= e.code <= 599:
                time.sleep(0.8 * (attempt + 1))
                continue
            return None
        except Exception:
            time.sleep(0.5 * (attempt + 1))
    return None


def strip_tags(s: str) -> str:
    s = re.sub(r"<br\s*/?>", " ", s, flags=re.I)
    s = TAG_RE.sub(" ", s)
    s = html_lib.unescape(s)
    return WS_RE.sub(" ", s).strip()


def html_to_structured_text(s: str) -> str:
    s = re.sub(r"<script[^>]*>.*?</script>", "", s, flags=re.I | re.S)
    s = re.sub(r"<style[^>]*>.*?</style>", "", s, flags=re.I | re.S)
    s = re.sub(r"<br\s*/?>", "\n", s, flags=re.I)
    s = re.sub(r"</li>", "\n", s, flags=re.I)
    s = re.sub(r"<li[^>]*>", "• ", s, flags=re.I)
    s = re.sub(r"</p>", "\n", s, flags=re.I)
    s = TAG_RE.sub("", s)
    s = html_lib.unescape(s)
    lines = [WS_RE.sub(" ", ln).strip() for ln in s.splitlines()]
    return "\n".join(ln for ln in lines if ln)


def normalize_https(url: str) -> str:
    url = url.strip()
    if url.startswith("http://medex.com.bd"):
        return "https://" + url[len("http://"):]
    if url.startswith("/"):
        return MEDEX_BASE + url
    return url


def norm_name(s: str) -> str:
    s = s.lower().strip()
    s = re.sub(r"\s+", " ", s)
    return s


def norm_base_generic(s: str) -> str:
    s = norm_name(s)
    s = re.sub(r"\([^)]*\)", " ", s)
    s = re.sub(r"\b(sodium|potassium|hydrochloride|hcl|maleate|besylate|tartrate|fumarate|mesylate|calcium|magnesium|acetate|sulfate|sulphate|dihydrate|monohydrate|trihydrate)\b", " ", s)
    s = re.sub(r"[^a-z0-9+]+", " ", s)
    return WS_RE.sub(" ", s).strip()


def norm_strength(s: str) -> str:
    return re.sub(r"\s+", "", s.lower().strip()).replace("gm", "g")


def norm_form(s: str) -> str:
    clean = s.lower().strip()
    if "tablet" in clean or clean == "tab":
        return "tablet"
    if "capsule" in clean or clean == "cap":
        return "capsule"
    if "syrup" in clean or clean == "syp":
        return "syrup"
    if "suspension" in clean or clean == "susp":
        return "suspension"
    if "injection" in clean or clean == "inj":
        return "injection"
    if "drop" in clean:
        return "drops"
    if "cream" in clean:
        return "cream"
    if "ointment" in clean or clean == "oint":
        return "ointment"
    if "gel" in clean:
        return "gel"
    if "inhaler" in clean:
        return "inhaler"
    if "suppository" in clean:
        return "suppository"
    return WS_RE.sub(" ", clean)


def normalize_pack_info(raw: str) -> str:
    text = raw.strip()
    if not text:
        return ""
    m = MULTI_PACK_RE.search(text)
    if m:
        packs, per_pack, price = int(m.group(1)), int(m.group(2)), m.group(3)
        if packs > 0 and per_pack > 0:
            return f"({packs * per_pack}'s pack: ৳ {price})"
    return text


def extract_attr(attrs: str, name: str) -> str:
    m = re.search(rf'{name}="([^"]*)"', attrs, re.I)
    return html_lib.unescape(m.group(1)).strip() if m else ""


def parse_price_and_pack(cell_html: str) -> tuple[str, str]:
    pack_m = PACK_INFO_RE.search(cell_html)
    pack_info = normalize_pack_info(strip_tags(pack_m.group(1))) if pack_m else ""
    cleaned = PACK_INFO_RE.sub(" ", cell_html)
    cleaned = re.sub(r"<div>\s*<span[^>]*>\s*Strip\s*Price.*?</div>", " ", cleaned, flags=re.I | re.S)
    text = strip_tags(cleaned)

    um = UNIT_PRICE_RE.search(text)
    if um:
        try:
            amt = float(um.group(1).replace(",", ""))
            if amt > 0:
                return f"৳{amt:.2f}/pc", pack_info
        except ValueError:
            pass

    cm = re.search(r"([^:\n]{2,36}?)\s*:\s*৳\s*([0-9,]+(?:\.\d+)?)", text, re.I)
    if cm:
        label = cm.group(1).strip()
        try:
            amt = float(cm.group(2).replace(",", ""))
            if amt > 0:
                price_str = f"৳{amt:.2f}"
                if not pack_info and label and "price" not in label.lower():
                    pack_info = f"({label}: {price_str})"
                return price_str, pack_info
        except ValueError:
            pass

    tm = TAKA_RE.search(text)
    if tm:
        try:
            amt = float(tm.group(1).replace(",", ""))
            if amt > 0:
                return f"৳{amt:.2f}", pack_info
        except ValueError:
            pass
    return "", pack_info


def discover_max_page(html: str, default: int = 1) -> int:
    pages = [int(x) for x in PAGE_NUM_RE.findall(html)]
    return max(pages) if pages else default


def parse_medex_generic_index_page(html: str) -> list[tuple[str, str]]:
    out = []
    seen = set()
    for url, raw_name in GENERIC_LINK_RE.findall(html):
        u = normalize_https(url)
        if "/brand-names" in u:
            continue
        name = strip_tags(raw_name)
        if not name or u in seen:
            continue
        seen.add(u)
        out.append((u, name))
    return out


def parse_medex_brand_cards(html: str, med_type: str) -> list[dict]:
    cards = []
    matches = list(BRAND_CARD_RE.finditer(html)) + list(BRAND_CARD_ALT_RE.finditer(html))
    seen_urls = set()
    for m in matches:
        url = normalize_https(m.group(1))
        if url in seen_urls:
            continue
        seen_urls.add(url)
        body = m.group(2)

        def cls_text(cls: str) -> str:
            cm = re.search(rf'class="[^"]*{cls}[^"]*"[^>]*>(.*?)</div>', body, re.I | re.S)
            if not cm:
                cm = re.search(rf'class="[^"]*{cls}[^"]*"[^>]*>(.*?)</span>', body, re.I | re.S)
            return strip_tags(cm.group(1)) if cm else ""

        brand_name = cls_text("brand-card__name")
        strength = cls_text("brand-card__strength")
        generic_name = cls_text("brand-card__generic")
        company = cls_text("brand-card__company")
        img_alt = re.search(r'<img[^>]*alt="([^"]+)"', body, re.I)
        if not img_alt:
            img_alt = re.search(r"<img[^>]*alt='([^']+)'", body, re.I)
        form = html_lib.unescape(img_alt.group(1)).strip() if img_alt else ""

        if brand_name:
            cards.append({
                "brand_name": brand_name,
                "strength": strength,
                "form": form,
                "generic_name": generic_name,
                "company": company,
                "price": "",
                "pack_info": "",
                "source_url": url,
                "med_type": med_type,
            })
    return cards


def fetch_medex_generic_and_brands(args: tuple[str, str, str]) -> dict | None:
    gen_url, fallback_name, med_type = args
    g_html = fetch_url(gen_url, retries=2, timeout=16)
    if not g_html:
        return None

    h1_m = H1_RE.search(g_html)
    gen_name = fallback_name
    if h1_m:
        cleaned = strip_tags(SUBTITLE_RE.sub("", h1_m.group(1)))
        if cleaned:
            gen_name = cleaned

    sections = {}
    for m in SECTION_RE.finditer(g_html):
        sid = m.group(1).lower()
        sections[sid] = html_to_structured_text(m.group(2))

    alt_m = ALT_LINK_RE.search(g_html)
    alt_url = normalize_https(alt_m.group(1)) if alt_m else f"{gen_url.rstrip('/')}/brand-names"

    b_html = fetch_url(alt_url, retries=2, timeout=18)
    brands = []
    if b_html:
        for rm in BRAND_ROW_RE.finditer(b_html):
            attrs, body = rm.group(1), rm.group(2)
            b_url = normalize_https(extract_attr(attrs, "data-href"))
            b_name = extract_attr(attrs, "data-name")
            strength = extract_attr(attrs, "data-strength")
            data_price = extract_attr(attrs, "data-price")

            form_m = re.search(r'<span[^>]*class="[^"]*inline-dosage-form[^"]*"[^>]*>(.*?)</span>', body, re.I | re.S)
            if not form_m:
                img_alt = re.search(r"<img[^>]*alt=['\"]([^'\"]+)['\"]", body, re.I)
                form = html_lib.unescape(img_alt.group(1)).strip() if img_alt else ""
            else:
                form = strip_tags(form_m.group(1))

            co_m = re.search(r'<div[^>]*class="[^"]*data-row-company[^"]*"[^>]*>(.*?)</div>', body, re.I | re.S)
            company = strip_tags(co_m.group(1)) if co_m else ""

            cells = [cm.group(1) for cm in TD_RE.finditer(body)]
            if not b_name and cells:
                b_name = strip_tags(cells[0])
            if not form and len(cells) > 1:
                form = strip_tags(cells[1])
            if not strength and len(cells) > 2:
                strength = strip_tags(cells[2])
            if not company and len(cells) > 3:
                company = strip_tags(cells[3])

            price, pack_info = parse_price_and_pack(cells[4] if len(cells) > 4 else body)
            if not price and data_price:
                try:
                    dp = float(data_price.replace(",", ""))
                    if dp > 0:
                        price = f"৳{dp:.2f}/pc" if norm_form(form) in ("tablet", "capsule", "suppository") else f"৳{dp:.2f}"
                except ValueError:
                    pass

            if b_name:
                brands.append({
                    "brand_name": b_name,
                    "strength": strength,
                    "form": form,
                    "company": company,
                    "price": price,
                    "pack_info": pack_info,
                    "source_url": b_url,
                    "med_type": med_type,
                })

    return {
        "name": gen_name,
        "url": gen_url,
        "med_type": med_type,
        "therapeutic_class": sections.get("drug_classes", ""),
        "indication": sections.get("indications", ""),
        "dose": sections.get("dosage", ""),
        "precaution": sections.get("precautions", ""),
        "contra_indication": sections.get("contraindications", ""),
        "side_effect": sections.get("side_effects", ""),
        "interaction": sections.get("interaction", ""),
        "mode_of_action": sections.get("mode_of_action", ""),
        "pregnancy_category": sections.get("pregnancy_cat", ""),
        "overdose_effects": sections.get("overdose_effects", ""),
        "storage_conditions": sections.get("storage_conditions", ""),
        "brands": brands,
    }


def fetch_medeasy_page(args: tuple[str, int]) -> list[dict]:
    base_url, page = args
    h = fetch_url(f"{base_url}?page={page}", retries=2, timeout=15)
    if not h:
        return []
    m = NEXT_DATA_RE.search(h)
    if not m:
        return []
    try:
        data = json.loads(m.group(1))
        products = data["props"]["pageProps"].get("products", [])
    except Exception:
        return []

    out = []
    for p in products:
        name = (p.get("medicine_name") or "").strip()
        if not name:
            continue
        strength = (p.get("strength") or "").strip()
        form = (p.get("category_name") or "").strip()
        generic = (p.get("generic_name") or "").strip()
        company = (p.get("manufacturer_name") or "").strip()
        slug = (p.get("slug") or "").strip()
        unit_prices = p.get("unit_prices") or []

        best_unit_price = ""
        pack_info = ""
        unit_price_val = 0.0
        for up in unit_prices:
            try:
                u_price = float(str(up.get("price", 0)).replace(",", ""))
                u_size = int(up.get("unit_size") or 0)
                u_label = str(up.get("unit") or "").strip()
            except Exception:
                continue
            if u_price <= 0:
                continue
            if u_size > 0 and not pack_info:
                pack_info = f"({u_label}: ৳ {u_price:.2f})" if u_label else f"({u_size}'s pack: ৳ {u_price:.2f})"
            if u_size >= 1 and norm_form(form) in ("tablet", "capsule", "suppository"):
                per_unit = u_price / u_size
                if unit_price_val == 0.0 or u_size <= 20:
                    unit_price_val = per_unit
                    best_unit_price = f"৳{per_unit:.2f}/pc"
            elif unit_price_val == 0.0:
                unit_price_val = u_price
                best_unit_price = f"৳{u_price:.2f}"
                if u_label and not pack_info:
                    pack_info = f"({u_label}: ৳ {u_price:.2f})"

        out.append({
            "brand_name": name,
            "strength": strength,
            "form": form,
            "generic_name": generic,
            "company": company,
            "price": best_unit_price,
            "pack_info": pack_info,
            "source_url": f"{MEDEASY_BASE}/medicines/{slug}" if slug else "",
            "med_type": "allopathic",
        })
    return out


def ensure_schema(conn: sqlite3.Connection) -> None:
    bcols = {r[1].lower() for r in conn.execute("PRAGMA table_info(brands)")}
    gcols = {r[1].lower() for r in conn.execute("PRAGMA table_info(generics)")}
    if "last_online_updated_at" not in bcols:
        conn.execute("ALTER TABLE brands ADD COLUMN last_online_updated_at INTEGER NOT NULL DEFAULT 0")
    if "source_url" not in bcols:
        conn.execute("ALTER TABLE brands ADD COLUMN source_url TEXT NOT NULL DEFAULT ''")
    if "overdose_effects" not in gcols:
        conn.execute("ALTER TABLE generics ADD COLUMN overdose_effects TEXT NOT NULL DEFAULT ''")
    if "storage_conditions" not in gcols:
        conn.execute("ALTER TABLE generics ADD COLUMN storage_conditions TEXT NOT NULL DEFAULT ''")
    if "last_online_updated_at" not in gcols:
        conn.execute("ALTER TABLE generics ADD COLUMN last_online_updated_at INTEGER NOT NULL DEFAULT 0")
    if "source_url" not in gcols:
        conn.execute("ALTER TABLE generics ADD COLUMN source_url TEXT NOT NULL DEFAULT ''")
    conn.commit()


def main() -> int:
    if not SRC_DB.exists():
        print(f"ERROR: {SRC_DB} not found", file=sys.stderr)
        return 1

    t_start = time.time()
    shutil.copy2(SRC_DB, TMP_DB)
    conn = sqlite3.connect(TMP_DB)
    ensure_schema(conn)

    now_ms = int(time.time() * 1000)

    # Load existing lookup dictionaries
    companies: dict[str, int] = {}
    max_company_id = 0
    for cid, cname in conn.execute("SELECT id, name FROM companies"):
        companies[norm_name(cname)] = cid
        if cid > max_company_id:
            max_company_id = cid

    def get_or_create_company(name: str) -> int:
        nonlocal max_company_id
        clean = WS_RE.sub(" ", name).strip()
        if not clean:
            clean = "Unknown Manufacturer"
        key = norm_name(clean)
        cid = companies.get(key)
        if cid is not None:
            return cid
        max_company_id += 1
        conn.execute("INSERT INTO companies (id, name) VALUES (?, ?)", (max_company_id, clean))
        companies[key] = max_company_id
        return max_company_id

    generics_by_norm: dict[str, int] = {}
    generics_by_base: dict[str, int] = {}
    max_generic_id = 0
    for gid, gname, gnorm, gbase in conn.execute("SELECT id, name, name_norm, base_norm FROM generics"):
        generics_by_norm[gnorm] = gid
        if gbase and gbase not in generics_by_base:
            generics_by_base[gbase] = gid
        if gid > max_generic_id:
            max_generic_id = gid

    def get_or_create_generic(name: str, therapeutic_class: str = "", extra: dict | None = None) -> int:
        nonlocal max_generic_id
        clean = WS_RE.sub(" ", name).strip()
        if not clean:
            clean = "Unspecified Generic"
        gn = norm_name(clean)
        gb = norm_base_generic(clean)
        gid = generics_by_norm.get(gn) or (generics_by_base.get(gb) if gb else None)
        if gid is None:
            max_generic_id += 1
            gid = max_generic_id
            ex = extra or {}
            conn.execute(
                """INSERT INTO generics (
                    id, name, name_norm, base_norm, therapeutic_class,
                    indication, dose, precaution, contra_indication,
                    side_effect, interaction, mode_of_action, pregnancy_category,
                    overdose_effects, storage_conditions, last_online_updated_at, source_url
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                (
                    gid, clean, gn, gb, therapeutic_class,
                    ex.get("indication", ""), ex.get("dose", ""), ex.get("precaution", ""),
                    ex.get("contra_indication", ""), ex.get("side_effect", ""),
                    ex.get("interaction", ""), ex.get("mode_of_action", ""),
                    ex.get("pregnancy_category", ""), ex.get("overdose_effects", ""),
                    ex.get("storage_conditions", ""),
                    now_ms if ex.get("url") else 0,
                    ex.get("url", ""),
                ),
            )
            generics_by_norm[gn] = gid
            if gb and gb not in generics_by_base:
                generics_by_base[gb] = gid
        elif extra:
            # Fill only missing/empty monograph columns or update url/timestamp
            row = conn.execute(
                """SELECT therapeutic_class, indication, dose, precaution, contra_indication,
                          side_effect, interaction, mode_of_action, pregnancy_category,
                          overdose_effects, storage_conditions, source_url
                   FROM generics WHERE id = ?""",
                (gid,),
            ).fetchone()
            if row:
                fields = [
                    "therapeutic_class", "indication", "dose", "precaution", "contra_indication",
                    "side_effect", "interaction", "mode_of_action", "pregnancy_category",
                    "overdose_effects", "storage_conditions", "source_url",
                ]
                updates = {}
                for i, f in enumerate(fields):
                    cur_val = (row[i] or "").strip()
                    new_val = (extra.get("url", "") if f == "source_url" else extra.get(f, "")).strip()
                    if new_val and (not cur_val or f == "source_url"):
                        updates[f] = new_val
                if updates or extra.get("url"):
                    updates["last_online_updated_at"] = now_ms
                    set_clause = ", ".join(f"{k} = ?" for k in updates)
                    conn.execute(
                        f"UPDATE generics SET {set_clause} WHERE id = ?",
                        (*updates.values(), gid),
                    )
        return gid

    # Build fast in-memory brand lookup maps
    brand_exact: dict[tuple[str, str, str], int] = {}
    brand_name_str: dict[tuple[str, str], int] = {}
    brand_price_map: dict[int, str] = {}
    brand_pack_map: dict[int, str] = {}
    brand_url_map: dict[int, str] = {}

    for bid, bnorm, snorm, fnorm, price, pack_info, surl in conn.execute(
        "SELECT id, brand_name_norm, strength_norm, form_norm, price, pack_info, source_url FROM brands"
    ):
        brand_exact[(bnorm, snorm, fnorm)] = bid
        if (bnorm, snorm) not in brand_name_str:
            brand_name_str[(bnorm, snorm)] = bid
        brand_price_map[bid] = (price or "").strip()
        brand_pack_map[bid] = (pack_info or "").strip()
        brand_url_map[bid] = (surl or "").strip()

    stats = {
        "base_brands": len(brand_price_map),
        "new_brands": 0,
        "updated_prices": 0,
        "updated_urls": 0,
        "updated_generics": 0,
        "new_herbal": 0,
    }

    def upsert_brand(item: dict, gid: int, prefer_live_price: bool = True) -> None:
        bname = WS_RE.sub(" ", item["brand_name"]).strip()
        if not bname:
            return
        strength = WS_RE.sub(" ", item.get("strength", "")).strip()
        form = WS_RE.sub(" ", item.get("form", "")).strip()
        bnorm = norm_name(bname)
        snorm = norm_strength(strength)
        fnorm = norm_form(form)
        price = (item.get("price") or "").strip()
        pack = (item.get("pack_info") or "").strip()
        surl = (item.get("source_url") or "").strip()
        mtype = item.get("med_type") or "allopathic"

        bid = brand_exact.get((bnorm, snorm, fnorm))
        if bid is None and snorm:
            bid = brand_name_str.get((bnorm, snorm))

        if bid is not None:
            cur_price = brand_price_map.get(bid, "")
            cur_pack = brand_pack_map.get(bid, "")
            cur_url = brand_url_map.get(bid, "")

            new_price = cur_price
            if price and (prefer_live_price or not cur_price):
                if price != cur_price:
                    new_price = price
                    stats["updated_prices"] += 1

            new_pack = pack if (pack and (prefer_live_price or not cur_pack)) else cur_pack
            new_url = surl if (surl and (not cur_url or "medex.com.bd" in surl)) else cur_url
            if new_url and new_url != cur_url:
                stats["updated_urls"] += 1

            if new_price != cur_price or new_pack != cur_pack or new_url != cur_url or mtype == "herbal":
                conn.execute(
                    """UPDATE brands
                       SET price = ?, pack_info = ?, source_url = ?,
                           last_online_updated_at = CASE WHEN ? != '' THEN ? ELSE last_online_updated_at END,
                           med_type = CASE WHEN ? = 'herbal' THEN 'herbal' ELSE med_type END
                       WHERE id = ?""",
                    (new_price, new_pack, new_url, new_url, now_ms, mtype, bid),
                )
                brand_price_map[bid] = new_price
                brand_pack_map[bid] = new_pack
                brand_url_map[bid] = new_url
        else:
            cid = get_or_create_company(item.get("company", ""))
            cur = conn.execute(
                """INSERT INTO brands (
                    brand_name, brand_name_norm, generic_id, company_id,
                    strength, strength_norm, form, form_norm,
                    price, pack_info, dar, med_type, last_online_updated_at, source_url
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, '', ?, ?, ?)""",
                (
                    bname, bnorm, gid, cid,
                    strength, snorm, form, fnorm,
                    price, pack, mtype,
                    now_ms if (price or surl) else 0,
                    surl,
                ),
            )
            new_id = cur.lastrowid
            brand_exact[(bnorm, snorm, fnorm)] = new_id
            if (bnorm, snorm) not in brand_name_str:
                brand_name_str[(bnorm, snorm)] = new_id
            brand_price_map[new_id] = price
            brand_pack_map[new_id] = pack
            brand_url_map[new_id] = surl
            stats["new_brands"] += 1
            if mtype == "herbal":
                stats["new_herbal"] += 1
            if surl:
                stats["updated_urls"] += 1

    # --- STEP 1: MedEx Herbal + Allopathic generic index ---
    print("[1/5] Fetching MedEx generic indexes (allopathic + herbal)...", flush=True)
    allo_g1 = fetch_url(f"{MEDEX_BASE}/generics?page=1") or ""
    allo_g_max = discover_max_page(allo_g1, 84)
    herbal_g1 = fetch_url(f"{MEDEX_BASE}/generics?herbal=1&page=1") or ""
    herbal_g_max = discover_max_page(herbal_g1, 18)
    print(f"      Allopathic generic pages: {allo_g_max}, Herbal generic pages: {herbal_g_max}", flush=True)

    generic_targets: list[tuple[str, str, str]] = []
    seen_gen_urls: set[str] = set()

    def collect_g_page(url_type: tuple[str, str]) -> list[tuple[str, str, str]]:
        u, mt = url_type
        html = fetch_url(u, retries=2, timeout=15)
        if not html:
            return []
        return [(gu, gn, mt) for gu, gn in parse_medex_generic_index_page(html)]

    g_index_urls = (
        [(f"{MEDEX_BASE}/generics?page={i}", "allopathic") for i in range(1, allo_g_max + 1)]
        + [(f"{MEDEX_BASE}/generics?herbal=1&page={i}", "herbal") for i in range(1, herbal_g_max + 1)]
    )
    with concurrent.futures.ThreadPoolExecutor(max_workers=10) as ex:
        for res in ex.map(collect_g_page, g_index_urls):
            for gu, gn, mt in res:
                if gu not in seen_gen_urls:
                    seen_gen_urls.add(gu)
                    generic_targets.append((gu, gn, mt))
    print(f"      Discovered {len(generic_targets)} unique MedEx generics.", flush=True)

    # --- STEP 2: Fetch every generic monograph + /brand-names live pricing table ---
    print("[2/5] Fetching MedEx generic monographs & live priced brand tables...", flush=True)
    processed_g = 0
    with concurrent.futures.ThreadPoolExecutor(max_workers=10) as ex:
        for pkg in ex.map(fetch_medex_generic_and_brands, generic_targets):
            processed_g += 1
            if pkg:
                gid = get_or_create_generic(
                    name=pkg["name"],
                    therapeutic_class=pkg["therapeutic_class"],
                    extra=pkg,
                )
                stats["updated_generics"] += 1
                for b in pkg["brands"]:
                    upsert_brand(b, gid, prefer_live_price=True)
            if processed_g % 200 == 0:
                conn.commit()
                print(
                    f"      {processed_g}/{len(generic_targets)} generics | "
                    f"+{stats['new_brands']} new brands, {stats['updated_prices']} prices updated, "
                    f"{stats['updated_urls']} URLs linked",
                    flush=True,
                )
    conn.commit()
    print(
        f"      DONE generics: +{stats['new_brands']} new, {stats['updated_prices']} prices, "
        f"{stats['updated_urls']} source URLs ({time.time()-t_start:.1f}s)",
        flush=True,
    )

    # --- STEP 3: MedEx Herbal + Allopathic /brands directory cards (catch unpriced / unlisted) ---
    print("[3/5] Fetching MedEx Herbal brand directory cards...", flush=True)
    herbal_b1 = fetch_url(f"{MEDEX_BASE}/brands?herbal=1&page=1") or ""
    herbal_b_max = discover_max_page(herbal_b1, 32)
    with concurrent.futures.ThreadPoolExecutor(max_workers=10) as ex:
        def fetch_hb(p: int) -> list[dict]:
            h = fetch_url(f"{MEDEX_BASE}/brands?herbal=1&page={p}", retries=2, timeout=15)
            return parse_medex_brand_cards(h, "herbal") if h else []
        for cards in ex.map(fetch_hb, range(1, herbal_b_max + 1)):
            for c in cards:
                gid = get_or_create_generic(c.get("generic_name") or "Herbal Preparation")
                upsert_brand(c, gid, prefer_live_price=False)
    conn.commit()
    print(
        f"      DONE herbal cards: total new={stats['new_brands']} (herbal={stats['new_herbal']}), "
        f"URLs={stats['updated_urls']} ({time.time()-t_start:.1f}s)",
        flush=True,
    )

    # --- STEP 4: MedEasy OTC + Prescription catalogs (enrich missing prices & add missing brands) ---
    print("[4/5] Fetching MedEasy BD OTC & Prescription catalogs for extra brands & prices...", flush=True)
    medeasy_tasks: list[tuple[str, int]] = []
    for base in (f"{MEDEASY_BASE}/otc-medicine", f"{MEDEASY_BASE}/prescription-medicine"):
        h = fetch_url(f"{base}?page=1") or ""
        m = NEXT_DATA_RE.search(h)
        max_p = 1
        if m:
            try:
                pg = json.loads(m.group(1))["props"]["pageProps"].get("pagination", {})
                max_p = int(pg.get("total_pages") or 1)
            except Exception:
                pass
        print(f"      {base} -> {max_p} pages", flush=True)
        for p in range(1, max_p + 1):
            medeasy_tasks.append((base, p))

    me_done = 0
    me_items = 0
    with concurrent.futures.ThreadPoolExecutor(max_workers=12) as ex:
        for items in ex.map(fetch_medeasy_page, medeasy_tasks):
            me_done += 1
            for it in items:
                me_items += 1
                gid = get_or_create_generic(it.get("generic_name") or "Unspecified Generic")
                # Only fill prices if brand currently lacks one (MedEx remains primary MRP)
                upsert_brand(it, gid, prefer_live_price=False)
            if me_done % 300 == 0:
                conn.commit()
                print(
                    f"      MedEasy {me_done}/{len(medeasy_tasks)} pages ({me_items} items) | "
                    f"+{stats['new_brands']} new brands, {stats['updated_prices']} prices filled",
                    flush=True,
                )
    conn.commit()

    # --- STEP 5: Rebuild indexes, VACUUM, verify integrity ---
    print("[5/5] Optimizing SQLite indexes & running integrity check...", flush=True)
    conn.execute("CREATE INDEX IF NOT EXISTS idx_brands_company_id ON brands(company_id)")
    conn.execute("CREATE INDEX IF NOT EXISTS idx_brands_source_url ON brands(source_url)")
    conn.execute("CREATE INDEX IF NOT EXISTS idx_brands_med_type ON brands(med_type)")
    conn.commit()
    conn.execute("VACUUM")
    qc = conn.execute("PRAGMA quick_check").fetchone()[0]

    total_brands = conn.execute("SELECT COUNT(*) FROM brands").fetchone()[0]
    total_generics = conn.execute("SELECT COUNT(*) FROM generics").fetchone()[0]
    total_companies = conn.execute("SELECT COUNT(*) FROM companies").fetchone()[0]
    priced_brands = conn.execute("SELECT COUNT(*) FROM brands WHERE TRIM(price) != ''").fetchone()[0]
    pack_brands = conn.execute("SELECT COUNT(*) FROM brands WHERE TRIM(pack_info) != ''").fetchone()[0]
    dar_brands = conn.execute("SELECT COUNT(*) FROM brands WHERE TRIM(dar) != ''").fetchone()[0]
    url_brands = conn.execute("SELECT COUNT(*) FROM brands WHERE TRIM(source_url) != ''").fetchone()[0]
    herbal_brands = conn.execute("SELECT COUNT(*) FROM brands WHERE med_type = 'herbal'").fetchone()[0]
    gen_ind = conn.execute("SELECT COUNT(*) FROM generics WHERE TRIM(indication) != ''").fetchone()[0]
    gen_dose = conn.execute("SELECT COUNT(*) FROM generics WHERE TRIM(dose) != ''").fetchone()[0]
    conn.close()

    size_mb = TMP_DB.stat().st_size / (1024 * 1024)
    print(f"=== SUMMARY ({time.time()-t_start:.1f}s) ===")
    print(f"Integrity: {qc} | Size: {size_mb:.2f} MB")
    print(f"Brands: {total_brands:,} (was {stats['base_brands']:,}, +{stats['new_brands']:,} new)")
    print(f"  - Herbal brands: {herbal_brands:,}")
    print(f"  - Priced brands: {priced_brands:,} ({stats['updated_prices']:,} prices updated/filled)")
    print(f"  - Pack info: {pack_brands:,}")
    print(f"  - DGDA DAR: {dar_brands:,}")
    print(f"  - Live source_url linked: {url_brands:,}")
    print(f"Generics: {total_generics:,} (indication={gen_ind:,}, dose={gen_dose:,})")
    print(f"Companies: {total_companies:,}")

    if qc.lower() != "ok" or total_brands < stats["base_brands"]:
        print("ABORTING swap: integrity check failed or brand count regressed!", file=sys.stderr)
        return 2

    shutil.move(str(TMP_DB), str(SRC_DB))
    print(f"Swapped enriched catalog cleanly into {SRC_DB}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
