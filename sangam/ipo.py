"""IPO details and grey-market premium (GMP), plus which creators discussed each IPO.

GMP is an unofficial street quote. Trackers often copy each other, go stale, or
switch the figure off, so every quote is stored with its source and the time that
source gave it. The ipo_board view averages only quotes of a similar age.

Only pages that openly display the figure and allow crawling in robots.txt are
read. SEBI's advisory of 16 Dec 2026 tells regulated entities not to publish GMP;
some sites now hide it while leaving old numbers in their page data, so do not
add a source without checking that a visitor can actually see the figure.
"""
from __future__ import annotations

import html
import json
import re
from datetime import date, datetime, timedelta, timezone
from difflib import SequenceMatcher

from . import db
from .outcome import StageResult

IST = timezone(timedelta(hours=5, minutes=30))
ALPHAVE_URL = "https://www.alphave.in/ipo"
IPO4U_URL = "https://www.ipo4u.in/ipo-grey-market"
GMPONIPO_URL = "https://gmponipo.com/"

# IPOs that everyone calls by a brand name, not the company name on the issue.
_BRANDS = {"oyo": "oravel", "ओयो": "oravel"}
_LEGAL = {"limited", "ltd", "ipo", "the", "private", "pvt", "co", "company"}


# --- Reading pages ---

def _page(url: str) -> str:
    response = db.fetch_external(url, follow_redirects=True)
    response.raise_for_status()
    return response.text


def _text(fragment: str) -> str:
    fragment = re.sub(r"<(script|style)\b.*?</\1>", " ", fragment, flags=re.S)
    return re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", fragment))).strip()


def _rupees(text: str) -> float | None:
    match = re.search(r"([+-]?)\s*₹\s*(-?[\d,]+(?:\.\d+)?)", text)
    if not match:
        return None
    value = float(match[2].replace(",", ""))
    return -value if match[1] == "-" else value


def parse_alphave(page: str) -> list[dict]:
    """IPO records from the data Alphave's own listing table is drawn from."""
    chunks = re.findall(r'self\.__next_f\.push\(\[1,"((?:[^"\\]|\\.)*)"\]\)', page, re.S)
    data = "".join(json.loads(f'"{chunk}"') for chunk in chunks)
    decoder, found = json.JSONDecoder(), {}
    for match in re.finditer(r'\{"slug":"', data):
        try:
            record, _ = decoder.raw_decode(data, match.start())
        except json.JSONDecodeError:
            continue
        if "priceHigh" in record and "openDate" in record:
            found[record["slug"]] = record
    return list(found.values())


def parse_ipo4u(page: str) -> list[dict]:
    pattern = re.compile(
        r"(?:Details|Search All Mainboard SME|Actual Listing ₹[\d,.]+) (?:GMP Trend )?"
        r"(?P<name>[^₹]{3,70}?) (?:Mainboard|SME) · [^₹]*?Unofficial GMP (?P<gmp>[+-]?₹-?[\d,.]+)"
        r".*?Updated (?P<at>\d{1,2} \w{3} \d{4}, \d{1,2}:\d{2} [ap]m)"
    )
    return [
        {
            "name": m["name"],
            "gmp": _rupees(m["gmp"]),
            "as_of": datetime.strptime(m["at"].upper(), "%d %b %Y, %I:%M %p").replace(tzinfo=IST),
        }
        for m in pattern.finditer(_text(page))
    ]


def parse_gmponipo(page: str, now: datetime) -> list[dict]:
    """Rows are only dated by day ("Updated 30 Dec IST"), stored as midnight IST."""
    quotes = []
    for table in re.findall(r"<table.*?</table>", page, re.S):
        rows = [
            [_text(cell) for cell in re.findall(r"<t[hd]\b.*?</t[hd]>", row, re.S)]
            for row in re.findall(r"<tr.*?</tr>", table, re.S)
        ]
        if not rows or "Unlisted / Est.*" not in rows[0]:
            continue
        column = rows[0].index("Unlisted / Est.*")
        for cells in rows[1:]:
            # The first letter is the logo placeholder: "T Transline Technologies Ltd. Updated 30 Dec IST".
            named = re.match(r"(?:\w )?(.+?) Updated (\d{1,2} \w{3}) IST", cells[0]) if cells else None
            gmp = _rupees(cells[column]) if len(cells) > column else None
            if not named or gmp is None:
                continue
            year = now.astimezone(IST).year
            day = datetime.strptime(f"{named[2]} {year}", "%d %b %Y").replace(tzinfo=IST)
            if day > now:
                day = day.replace(year=year - 1)
            quotes.append({"name": named[1], "gmp": gmp, "as_of": day})
    return quotes


# --- Matching names ---

def _words(name: str) -> list[str]:
    return [w for w in re.findall(r"[a-z0-9]+", name.casefold()) if w not in _LEGAL]


def same_company(a: str, b: str) -> bool:
    """For names written by two websites: equal, or one is the start of the other."""
    x, y = _words(a), _words(b)
    if "".join(x) == "".join(y):
        return bool(x)
    n = min(len(x), len(y))
    return n >= 2 and x[:n] == y[:n]


_DEVANAGARI = {
    **dict.fromkeys("कखचछक़", "k"), **dict.fromkeys("गघजझज़", "j"),
    **dict.fromkeys("टठतथडढदध", "t"), **dict.fromkeys("पफ", "p"), **dict.fromkeys("बभ", "b"),
    **dict.fromkeys("नणङञंँ", "n"), **dict.fromkeys("शषस", "s"),
    "म": "m", "र": "r", "ल": "l", "व": "v",
}
_LATIN = {
    **dict.fromkeys("ckq", "k"), **dict.fromkeys("gjz", "j"), **dict.fromkeys("td", "t"),
    **dict.fromkeys("pf", "p"), **dict.fromkeys("vw", "v"),
    "b": "b", "n": "n", "m": "m", "r": "r", "l": "l", "s": "s", "x": "s",
}


def _sound(word: str) -> str:
    """Consonants only, similar ones merged, so "ओसवाल" and "Oswal" are both "svl"."""
    word = word.casefold()
    word = re.sub(r"ph", "f", word)
    word = re.sub(r"c(?=[eiy])", "s", word)
    out = "".join(_DEVANAGARI.get(ch) or _LATIN.get(ch, "") for ch in word)
    return re.sub(r"(.)\1+", r"\1", out)


def _spoken_words(name: str) -> list[str]:
    words = re.findall(r"[a-z0-9\u0900-\u097f]+", name.casefold())
    return [w for w in words if w not in _LEGAL and w not in {"लिमिटेड", "आईपीओ"}]


def _similar(a: str, b: str) -> float:
    return SequenceMatcher(None, a, b, autojunk=False).ratio()


def spoken_match(spoken: str, ipo_name: str) -> float:
    """0 to 1: how well a creator's (often Hindi, often misheard) name fits an IPO.

    Loose on purpose, so only use it on videos about IPOs and on the few IPOs that
    were current when the video came out.
    """
    if same_company(spoken, ipo_name):
        return 1.0
    said, real = [_BRANDS.get(w, w) for w in _spoken_words(spoken)], _spoken_words(re.sub(r"\(.*?\)", " ", ipo_name))
    if not said or not real:
        return 0.0
    if len(said) == 1 and said[0] in _words(ipo_name)[:1]:
        return 0.95
    first = _similar(_sound(said[0]), _sound(real[0]))
    if len(_sound(said[0])) < 2 or first < 0.8:
        return 0.0
    if said[0].isascii() and _similar(said[0], real[0]) < 0.5:
        return 0.0   # "Indian" and "Neptune" share consonants but nobody mixes them up
    if len(said) == 1:
        return first if len(_sound(said[0])) >= 3 and first >= 0.85 else 0.0
    whole = _similar("".join(map(_sound, said)), "".join(map(_sound, real[:max(2, len(said))])))
    return whole if whole >= 0.75 else 0.0


# --- Building rows ---

def _day(value) -> date | None:
    return date.fromisoformat(value[:10]) if value else None


def ipo_rows(records: list[dict]) -> list[dict]:
    rows = []
    for r in records:
        if r.get("status") == "withdrawn" or not r.get("openDate"):
            continue   # only filed with SEBI: no dates or price to show yet
        rows.append({
            "ipo_id": r["slug"],
            "name": re.sub(r"\s+(limited|ltd\.?)$", "", r["name"].strip(), flags=re.I),
            "symbol": r.get("symbol"),
            "segment": r.get("type"),
            "price_low": r.get("priceLow"),
            "price_high": r.get("priceHigh"),
            "min_shares": r.get("lotSize"),
            "issue_size_cr": r.get("issueSizeCr"),
            "open_date": r.get("openDate"),
            "close_date": r.get("closeDate"),
            "listing_date": r.get("listingDate"),
            "listing_price": r.get("listingPrice"),
            "subscribed_times": (r.get("subscription") or {}).get("total"),
            "updated_at": datetime.now(timezone.utc).isoformat(),
        })
    return rows


def _quote_row(ipo_id: str, source: str, gmp: float, as_of: datetime) -> dict:
    return {
        "ipo_id": ipo_id, "source": source, "gmp": gmp,
        "quote_date": as_of.astimezone(IST).date().isoformat(), "as_of": as_of.isoformat(),
    }


def alphave_quotes(records: list[dict], ipos: list[dict]) -> list[dict]:
    known = {i["ipo_id"] for i in ipos}
    return [
        _quote_row(r["slug"], "Alphave", r["gmp"], datetime.fromisoformat(r["gmpAsOf"].replace("Z", "+00:00")))
        for r in records
        if r["slug"] in known and r.get("gmp") is not None and r.get("gmpAsOf")
    ]


def tracker_quotes(source: str, quotes: list[dict], ipos: list[dict], today: date) -> list[dict]:
    """Quotes for IPOs that have not listed yet; after that a "GMP" means nothing."""
    waiting = [i for i in ipos if not i["listing_date"] or _day(i["listing_date"]) > today]
    rows = {}
    for quote in quotes:
        match = next((i for i in waiting if same_company(quote["name"], i["name"])), None)
        if match and quote["gmp"] is not None and match["price_high"]:
            rows[match["ipo_id"]] = _quote_row(match["ipo_id"], source, quote["gmp"], quote["as_of"])
    return list(rows.values())


def link_mentions(mentions: list[dict], ipos: list[dict]) -> list[dict]:
    """Which creators' comments are about which IPO, while it was still an IPO."""
    links = []
    for m in mentions:
        video = m.get("video") or {}
        said, published = m.get("raw_mention"), _day(video.get("published_at"))
        if not said or not published:
            continue
        about_ipos = "ipo" in " ".join(
            filter(None, (video.get("title"), m.get("note"), m.get("evidence")))
        ).casefold() or "आईपीओ" in (video.get("title") or "")
        best, best_score = None, 0.0
        for ipo in ipos:
            opened = _day(ipo["open_date"])
            listed = _day(ipo["listing_date"]) or opened + timedelta(days=14)
            if not opened - timedelta(days=30) <= published <= listed:
                continue
            if m.get("resolved_symbol"):
                score = 1.0 if m["resolved_symbol"] == ipo["symbol"] else 0.0
            else:
                score = spoken_match(said, ipo["name"]) if about_ipos else float(same_company(said, ipo["name"]))
            if score > best_score:
                best, best_score = ipo, score
        if best:
            links.append({"mention_id": m["id"], "ipo_id": best["ipo_id"]})
    return links


# --- Stage ---

def run() -> StageResult:
    errors: list[str] = []
    now = datetime.now(timezone.utc)
    records = parse_alphave(_page(ALPHAVE_URL))
    ipos = ipo_rows(records)
    if not ipos:
        raise RuntimeError("Alphave's IPO page had no IPOs; its layout may have changed")

    quotes = alphave_quotes(records, ipos)
    for source, url, parse in (
        ("IPO4U", IPO4U_URL, parse_ipo4u),
        ("GMP on IPO", GMPONIPO_URL, lambda page: parse_gmponipo(page, now)),
    ):
        try:
            parsed = parse(_page(url))
            if not parsed:
                raise RuntimeError("no GMP rows found; its layout may have changed")
            quotes += tracker_quotes(source, parsed, ipos, now.astimezone(IST).date())
        except Exception as e:
            errors.append(f"GMP from {source} failed: {e}")
            print(f"  ! {errors[-1]}")

    db.upsert("ipos", ipos, "ipo_id")
    db.upsert("ipo_gmp", quotes, "ipo_id,source,quote_date")
    links = link_mentions(db.recent_stock_mentions(days=45), ipos)
    db.upsert("ipo_mentions", links, "mention_id")
    print(f"ipos: {len(ipos)} IPO(s), {len(quotes)} GMP quote(s), {len(links)} creator comment(s)")
    return StageResult("ipos", len(ipos), len(ipos), errors)
