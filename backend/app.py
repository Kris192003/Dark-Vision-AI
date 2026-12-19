import os
import re
import sqlite3
import hashlib
from datetime import datetime, timezone
from urllib.parse import urlparse

import feedparser
from fastapi import FastAPI, Header, HTTPException

DB_PATH = os.getenv("DATABASE_PATH", "wallpaper_studio.db")
# Allow the requested 10-minute cadence; clamp invalid values to at least 1 minute.
SCAN_INTERVAL = max(1, int(os.getenv("SCAN_INTERVAL_MINUTES", "60")))
WALLPAPERS_PER_CATEGORY_PER_HOUR = max(1, int(os.getenv("WALLPAPERS_PER_CATEGORY_PER_HOUR", "1")))
ADMIN_TOKEN = os.getenv("ADMIN_TOKEN", "")
FEEDS = [x.strip() for x in os.getenv("TREND_RSS_FEEDS", "").split(",") if x.strip()]

app = FastAPI(title="AI Wallpaper Studio Trend Engine", version="0.2.0")

CATEGORY_RULES = {
    "Anime": ["anime", "manga", "animation", "kawaii"],
    "Nature": ["nature", "forest", "mountain", "ocean", "flower", "wildlife"],
    "Galaxy": ["space", "galaxy", "nebula", "planet", "cosmic", "astronomy"],
    "Cars": ["car", "automotive", "supercar", "motorcycle", "racing"],
    "Luxury": ["luxury", "architecture", "interior", "fashion", "watch"],
    "Fantasy": ["fantasy", "dragon", "mythical", "magic", "surreal"],
    "Horror": ["horror", "dark fantasy", "gothic", "haunted"],
    "Minimalist": ["minimal", "minimalism", "abstract", "geometric"],
    "Technology": ["technology", "robot", "cyber", "ai", "futuristic"],
}

def db():
    con = sqlite3.connect(DB_PATH)
    con.row_factory = sqlite3.Row
    con.execute("""CREATE TABLE IF NOT EXISTS trends (
        id TEXT PRIMARY KEY, title TEXT NOT NULL, summary TEXT,
        source TEXT NOT NULL, category TEXT NOT NULL, prompt TEXT NOT NULL,
        discovered_at TEXT NOT NULL, source_url TEXT
    )""")
    return con

def classify(text):
    normalized = text.lower()
    scores = {category: sum(1 for word in words if word in normalized)
              for category, words in CATEGORY_RULES.items()}
    best = max(scores, key=scores.get)
    return best if scores[best] else "Explore"

def make_original_prompt(title, summary, category):
    context = re.sub(r"\\s+", " ", f"{title}. {summary or ''}").strip()[:500]
    return (
        f"Create an original premium {category.lower()} smartphone wallpaper inspired "
        f"by this public trend topic: {context}. Portrait 9:19.5 composition, "
        "high visual detail, refined colour palette, professional cinematic lighting, "
        "clean focal point, no text, no logos, no watermark. Do not recreate any "
        "existing photograph, artwork, character, or copyrighted composition."
    )

def scan_feeds():
    inserted = 0
    for feed_url in FEEDS:
        host = urlparse(feed_url).hostname or "unknown source"
        parsed = feedparser.parse(feed_url)
        if parsed.bozo and not parsed.entries:
            continue
        for entry in parsed.entries[:40]:
            title = (entry.get("title") or "").strip()
            if not title:
                continue
            summary = re.sub("<[^>]+>", " ", entry.get("summary", ""))
            summary = re.sub(r"\\s+", " ", summary).strip()[:700]
            category = classify(title + " " + summary)
            source_url = entry.get("link", "")
            fingerprint = hashlib.sha256((host + title.lower()).encode()).hexdigest()
            prompt = make_original_prompt(title, summary, category)
            with db() as con:
                cur = con.execute(
                    "INSERT OR IGNORE INTO trends VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    (fingerprint, title, summary, host, category, prompt,
                     datetime.now(timezone.utc).isoformat(), source_url)
                )
                inserted += cur.rowcount
    return {"sources_checked": len(FEEDS), "new_trends": inserted}

@app.on_event("startup")
def start_scheduler():
    from apscheduler.schedulers.background import BackgroundScheduler
    scheduler = BackgroundScheduler(timezone="UTC")
    scheduler.add_job(scan_feeds, "interval", minutes=SCAN_INTERVAL,
                      id="trend_scan", replace_existing=True)
    scheduler.start()
    app.state.scheduler = scheduler

@app.on_event("shutdown")
def stop_scheduler():
    scheduler = getattr(app.state, "scheduler", None)
    if scheduler:
        scheduler.shutdown(wait=False)

@app.get("/health")
def health():
    return {"status": "ok", "configured_sources": len(FEEDS),
            "scan_interval_minutes": SCAN_INTERVAL,
            "generation_cycle": "hourly",
            "wallpapers_per_category_per_hour": WALLPAPERS_PER_CATEGORY_PER_HOUR,
            "target_wallpapers_per_hour": len(CATEGORY_RULES) * WALLPAPERS_PER_CATEGORY_PER_HOUR,
            "categories": list(CATEGORY_RULES)}

@app.get("/trends")
def trends(category: str | None = None, limit: int = 100):
    limit = max(1, min(limit, 300))
    with db() as con:
        if category:
            rows = con.execute(
                "SELECT * FROM trends WHERE category=? ORDER BY discovered_at DESC LIMIT ?",
                (category, limit)).fetchall()
        else:
            rows = con.execute(
                "SELECT * FROM trends ORDER BY discovered_at DESC LIMIT ?",
                (limit,)).fetchall()
    return [dict(row) for row in rows]

@app.post("/admin/scan")
def manual_scan(authorization: str | None = Header(default=None)):
    if not ADMIN_TOKEN or authorization != f"Bearer {ADMIN_TOKEN}":
        raise HTTPException(status_code=401, detail="Unauthorized")
    return scan_feeds()

@app.get("/generation/status")
def generation_status():
    configured = bool(os.getenv("IMAGE_PROVIDER_URL") and os.getenv("IMAGE_PROVIDER_API_KEY"))
    return {
        "configured": configured,
        "message": "Provider credentials are present; implement the provider-specific adapter before generation."
        if configured else "Trend discovery is independent. Configure a licensed image provider to enable automatic image rendering."
    }
