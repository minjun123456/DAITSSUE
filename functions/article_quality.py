import gzip
import logging
import json
import hashlib
import ipaddress
import re
import socket
import time
from collections import Counter, defaultdict
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta, timezone
from email.utils import parsedate_to_datetime
from urllib.parse import urljoin, urlsplit

import requests
from bs4 import BeautifulSoup

LOG = logging.getLogger(__name__)
LOG.setLevel(logging.INFO)

FOOTERS = {"독자들의 PICK", "관련 키워드", "관련 기사", "후원하기 정기후원"}

def download(url, image=False, deadline=None):
    deadline = min(deadline or float("inf"), time.monotonic() + 5)
    for _ in range(4):
        if time.monotonic() >= deadline:
            raise ValueError("deadline")
        parts = urlsplit(url)
        if not parts.hostname or parts.scheme not in ("https", "http") or parts.port not in (None, 80, 443) or parts.username is not None:
            raise ValueError("invalid_url")
        if not all(ipaddress.ip_address(a[4][0]).is_global for a in socket.getaddrinfo(parts.hostname, parts.port or 443)):
            raise ValueError("invalid_host")
        if not image and bnt_direct_on_hold(url, datetime.now(timezone.utc)):
            raise ValueError("publisher_route_paused")
        with requests.get(url, timeout=(2, 3), stream=True, allow_redirects=False) as response:
            if response.is_redirect:
                url = urljoin(url, response.headers["Location"])
                continue
            response.raise_for_status()
            if image:
                if not response.headers.get("Content-Type", "").lower().startswith(("image/", "application/octet-stream")):
                    return False
                prefix = next(response.iter_content(64), b"")
                return prefix.startswith((b"\xff\xd8\xff", b"\x89PNG", b"GIF8")) or prefix[8:12] in (b"WEBP", b"avif")
            data = bytearray()
            for block in response.iter_content(32768):
                if time.monotonic() >= deadline:
                    raise ValueError("deadline")
                data.extend(block)
                if len(data) > 2_000_000:
                    raise ValueError("oversize")
            return url, BeautifulSoup(bytes(data), "html.parser")
    raise ValueError("redirect")

def normalized(text):
    return re.sub(r"[^가-힣a-z0-9]", "", text.lower())


BNT_DIRECT_HOLD_UNTIL = datetime(2026, 12, 6, 3, 35, tzinfo=timezone.utc)


def bnt_direct_on_hold(url, now):
    host = (urlsplit(url).hostname or "").lower().rstrip(".")
    return now < BNT_DIRECT_HOLD_UNTIL and (
        host == "bntnews.co.kr" or host.endswith(".bntnews.co.kr")
    )


def representative_image(doc, node, final, deadline):
    declared = doc.select('meta[property="og:image"],meta[property="og:image:secure_url"],meta[name="twitter:image"]')
    urls = [tag.get("content") for tag in declared]
    for image in node.select("img, picture source"):
        label = " ".join([image.get("alt", ""), image.get("id", ""), *image.get("class", [])])
        if re.search(r"logo|avatar|profile|기자 프로필|로고", label, re.I):
            continue
        if any(str(image.get(key, "")).isdigit() and int(image[key]) < 100 for key in ("width", "height")):
            continue
        urls.extend(image.get(key) for key in ("data-src", "data-original", "data-lazy-src", "src"))
        for key in ("data-srcset", "srcset"):
            urls.extend(part.strip().split()[0] for part in image.get(key, "").split(",") if part.strip())
    candidates = []
    for url in filter(None, urls):
        resolved = urljoin(final, url)
        if not re.search(r"logo|avatar|profile|placeholder|favicon|spacer|pixel\.", urlsplit(resolved).path, re.I):
            candidates.append(resolved)
    attempted = False
    for url in list(dict.fromkeys(candidates))[:3]:
        if time.monotonic() >= deadline:
            break
        attempted = True
        try:
            if download(url, True, deadline):
                return url, "accessible", ""
        except (ValueError, OSError, requests.RequestException):
            continue
    if candidates:
        return "", "unresolved", "image_request_or_format" if attempted else "image_deadline"
    return "", "not_declared", ""


def inspect(row):
    deadline = time.monotonic() + 11
    reason = "missing_url"
    retryable = False
    retry_after = 0
    for url in dict.fromkeys(filter(None, (row.get("url"), row.get("link")))):
        try:
            now = datetime.now(timezone.utc)
            if bnt_direct_on_hold(url, now):
                reason = "publisher_route_paused"
                continue
            final, doc = download(url, deadline=deadline)
            if (urlsplit(final).hostname or "").lower() == "news.google.com":
                raise ValueError("unresolved_google_redirect")
            meta = doc.select_one('meta[property="og:title"]')
            headline = meta.get("content", "") if meta else doc.title.get_text() if doc.title else ""
            expected, found = normalized(row["title"]), normalized(headline)
            if not expected or not found or not (expected == found or min(len(expected), len(found)) >= 10 and (expected in found or found in expected)):
                raise ValueError("headline")
            selectors = (
                "#article-view-content-div", "#dic_area", "#comp_news_article ._article_content",
                ".article-veiw-body.view-page", "[itemprop=articleBody]", "#articleBody",
                ".article-body", ".article_body", ".news_contents", ".article-content",
            )
            node = next(filter(None, map(doc.select_one, selectors)), None)
            articles = doc.find_all("article", limit=2) if node is None else []
            if len(articles) == 1:
                node = articles[0]
            if node is None:
                raise ValueError("missing_body")
            for extra in node.select("aside,nav,footer,header,script,style,figure figcaption,.ad,.related,button,.byline,.reporter,.journalist,.advertisement,[class*=related-article]"):
                extra.decompose()
            lines = []
            for tag in node.select("p, div, section, blockquote, h2, h3, br"):
                tag.append("\n")
            for line in node.get_text().splitlines():
                if line.strip() in FOOTERS:
                    break
                line = " ".join(line.split())
                if line and not re.fullmatch(r"[\w.+-]+@[\w.-]+\.[a-zA-Z]{2,}", line):
                    lines.append(line)
            while lines and (
                lines[-1] in ("원문보기", "원문 보기", "원문보기 (View Original Korean Article)")
                or re.fullmatch(r"[\w가-힣· .()]{0,45}\s[\w.+-]+@[\w.-]+\.[a-zA-Z]{2,}", lines[-1])
            ):
                lines.pop()
            body = "\n".join(lines).strip()
            if len(body) < 80 or body.endswith(("…", "...")) or normalized(body) == normalized(row.get("description", "")):
                raise ValueError("incomplete_body")
            summary = re.split(r"(?<=[.!?])\s+", " ".join(body.split()), maxsplit=1)[0]
            try:
                image_url, state, image_reason = representative_image(doc, node, final, deadline)
            except ValueError:
                image_url, state, image_reason = "", "unresolved", "invalid_image_url"
            if len(body.encode("utf8")) >= 300000:
                raise ValueError("body_oversize")
            return {"ok": True, "body": body, "description": summary if len(summary) <= 500 else "",
                    "image_status": state, "image_reason": image_reason, "image_url": image_url, "verified_url": final}
        except requests.HTTPError as exc:
            status = exc.response.status_code
            reason = f"http_{status}"
            retryable |= status in (408, 429) or status >= 500
            delay = exc.response.headers.get("Retry-After", "")
            if delay.isdigit() and len(delay) <= 9:
                retry_after = max(retry_after, int(delay))
            elif delay:
                try:
                    when = parsedate_to_datetime(delay)
                    retry_after = max(retry_after, int((when - datetime.now(timezone.utc)).total_seconds()))
                except (TypeError, ValueError, OverflowError):
                    pass
        except (OSError, requests.RequestException):
            reason = "network"
            retryable = True
        except (ValueError, KeyError) as exc:
            reason = str(exc) if str(exc) in {
                "headline", "missing_body", "incomplete_body", "publisher_route_paused",
                "deadline", "unresolved_google_redirect", "body_oversize", "invalid_url", "invalid_host", "redirect", "oversize",
            } else "invalid_page"
            retryable |= reason == "deadline"
    return {"ok": False, "reason": reason, "retryable": retryable, "retry_after": retry_after}

def eligible(rows, cache, now, categories):
    def key(row):
        return hashlib.sha256((row["url"]+"|"+row["title"]+"|"+row.get("link","")).encode()).hexdigest()[:32]
    def publication_date(row):
        try:
            published = datetime.fromisoformat(row["published_at"])
            return published if published.tzinfo is not None else None
        except (KeyError, TypeError, ValueError):
            return None

    cutoff = now - timedelta(hours=24)
    newest_allowed = now + timedelta(minutes=10)
    for k in list(cache):
        if not (published := publication_date(cache[k]["row"])) or not cutoff <= published <= newest_allowed:
            del cache[k]
    for row in rows:
        if not all(row.get(k) for k in ("title", "url", "publisher", "published_at")):
            continue
        if not (published := publication_date(row)) or not cutoff <= published <= newest_allowed:
            continue
        cache.setdefault(key(row), {"row": row, "queued": now.isoformat()})
    pending = {c: [] for c in categories}
    for k, entry in sorted(cache.items(), key=lambda pair: pair[1]["queued"]):
        category = entry["row"].get("category")
        if category in pending and not entry.get("ok") and entry.get("attempts", 0) < 3 and entry.get("next", "") <= now.isoformat():
            pending[category].append(k)
    selected = [k for bucket in pending.values() for k in bucket[:2]]
    started = time.monotonic()
    stats = Counter()
    publishers = defaultdict(Counter)
    def inspect_article(key):
        try:
            return inspect(cache[key]["row"])
        except Exception:
            LOG.exception("news_quality_unexpected_article_error")
            return {"ok": False, "reason": "inspection_error", "retryable": True}

    if selected:
        with ThreadPoolExecutor(max_workers=min(len(selected), 18)) as pool:
            results = list(pool.map(inspect_article, selected))
    else:
        results = []
    for k, result in zip(selected, results):
        attempts = cache.get(k, {}).get("attempts", 0) + 1
        minutes = 1440 if result["ok"] or attempts >= 3 else 5 * attempts
        next_attempt = now + timedelta(seconds=max(minutes * 60, result.get("retry_after", 0)))
        outcome = "passed" if result["ok"] else result["reason"]
        stats[outcome] += 1
        publishers[cache[k]["row"]["publisher"]][outcome] += 1
        if attempts > 1:
            stats["retry_passed" if result["ok"] else "retry_failed"] += 1
        if result["ok"]:
            stats[result.get("image_status", "image_unknown")] += 1
            if result.get("image_reason"):
                stats[result["image_reason"]] += 1
        elif not result.get("retryable", True):
            attempts = 3
        if result.get("reason") == "publisher_route_paused":
            next_attempt = BNT_DIRECT_HOLD_UNTIL
            attempts = 0
        cache[k] = {**cache[k], **result, "attempts": attempts, "next": next_attempt.isoformat()}
    LOG.info("news_quality %s", json.dumps({
        "input": len(rows), "attempted": len(selected), "outcomes": stats,
        "publishers": publishers, "seconds": round(time.monotonic() - started, 2),
    }, ensure_ascii=False))
    return [{**entry["row"], **{field: entry[field] for field in ("description","verified_url","image_status","image_url")}}
            for entry in cache.values() if entry.get("ok")]

def qualify_batch(db, rows, now, categories):

    collection = db.collection("_daitssue_collector")
    refs = {format(i, "x"): collection.document("quality_queue_" + format(i, "x")) for i in range(16)}
    before = {}
    cache = {}
    for snap in db.get_all(list(refs.values())):
        blob = (snap.to_dict() or {}).get("entries")
        if blob:
            before[snap.id[-1]] = blob
            cache.update(json.loads(gzip.decompress(blob)))
    previous_keys = {k for k, entry in cache.items() if entry.get("body_key")}
    approved = eligible(rows, cache, now, categories)
    bodies = db.collection("_news_verified_bodies")
    batch = db.batch()
    for key, entry in cache.items():
        body = entry.pop("body", None)
        if body and len(body.encode("utf8")) < 300000:
            batch.set(bodies.document(key), {"text": body, "url": entry["verified_url"]})
            entry["body_key"] = key
    for row in approved:
        key = hashlib.sha256((row["url"]+"|"+row["title"]+"|"+row.get("link","")).encode()).hexdigest()[:32]
        if cache[key].get("body_key"):
            row["body_key"] = key
    shards = {prefix: {} for prefix in refs}
    for key, item in cache.items():
        shards[key[0]][key] = item
    for prefix, shard in shards.items():
        payload = gzip.compress(json.dumps(shard, ensure_ascii=False, sort_keys=True).encode(), compresslevel=3, mtime=0)
        if payload != before.get(prefix):
            batch.set(refs[prefix], {"entries": payload})
    batch.commit()
    expired = list(previous_keys - set(cache))
    for offset in range(0, len(expired), 400):
        cleanup = db.batch()
        for key in expired[offset:offset + 400]:
            cleanup.delete(bodies.document(key))
        cleanup.commit()
    return approved
