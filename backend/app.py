import os
import re
import sqlite3
import hashlib
import threading
import uuid
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from datetime import datetime, timezone
from urllib.parse import urlparse

import feedparser
from fastapi import FastAPI, Header, HTTPException, UploadFile, File, Form
from fastapi.staticfiles import StaticFiles
from google import genai
from google.genai import types

DB_PATH = os.getenv("DATABASE_PATH", "wallpaper_studio.db")
# Allow the requested 10-minute cadence; clamp invalid values to at least 1 minute.
SCAN_INTERVAL = max(1, int(os.getenv("SCAN_INTERVAL_MINUTES", "60")))
WALLPAPERS_PER_CATEGORY_PER_HOUR = max(1, int(os.getenv("WALLPAPERS_PER_CATEGORY_PER_HOUR", "1")))
ADMIN_TOKEN = os.getenv("ADMIN_TOKEN", "")
FEEDS = [x.strip() for x in os.getenv("TREND_RSS_FEEDS", "").split(",") if x.strip()]
GEMINI_API_KEY = os.getenv("GEMINI_API_KEY", "")
GEMINI_IMAGE_MODEL = os.getenv("GEMINI_IMAGE_MODEL", "gemini-3.1-flash-image")
WALLPAPER_DIR = Path(os.getenv("WALLPAPER_OUTPUT_DIR", "generated_wallpapers"))
WALLPAPER_DIR.mkdir(parents=True, exist_ok=True)
VIDEO_DIR = Path(os.getenv("VIDEO_OUTPUT_DIR", "generated_videos"))
VIDEO_DIR.mkdir(parents=True, exist_ok=True)
VIDEO_MODEL = os.getenv("GEMINI_VIDEO_MODEL", "veo-3.1-fast-generate-001")
video_jobs = {}
video_lock = threading.Lock()
video_executor = ThreadPoolExecutor(max_workers=1)
_generation_lock = threading.Lock()

app = FastAPI(title="Dark Vision AI Trend and Wallpaper Engine", version="0.3.0")
app.mount("/wallpaper-files", StaticFiles(directory=str(WALLPAPER_DIR)), name="wallpaper-files")
app.mount("/generated-videos", StaticFiles(directory=str(VIDEO_DIR)), name="generated-videos")

CATEGORY_RULES = {
    "Anime": ["anime", "manga", "kawaii", "shonen", "shojo"],
    "Cartoon": ["cartoon", "animation", "animated"],
    "Nature": ["nature", "forest", "mountain", "ocean", "flower", "wildlife"],
    "Wildlife": ["wildlife", "animal", "tiger", "lion", "elephant", "wolf"],
    "Birds": ["bird", "eagle", "owl", "parrot", "peacock"],
    "Ocean": ["ocean", "sea", "underwater", "coral", "wave"],
    "Mountains": ["mountain", "alpine", "himalaya", "peak", "snowy"],
    "Flowers": ["flower", "blossom", "rose", "tulip", "lotus"],
    "Galaxy": ["space", "galaxy", "nebula", "planet", "cosmic", "astronomy"],
    "Sci-Fi": ["sci-fi", "science fiction", "spaceship", "alien", "futuristic"],
    "Cyberpunk": ["cyberpunk", "neon city", "dystopian", "neon"],
    "Cars": ["car", "automotive", "supercar", "sports car", "racing"],
    "Bikes": ["motorcycle", "motorbike", "bike", "rider"],
    "Luxury": ["luxury", "premium", "gold", "watch", "jewelry"],
    "Architecture": ["architecture", "building", "interior", "skyscraper"],
    "Travel": ["travel", "destination", "landmark", "cityscape"],
    "Fantasy": ["fantasy", "dragon", "mythical", "magic", "surreal"],
    "Mythology": ["mythology", "mythological", "legend", "deity", "folklore"],
    "Horror": ["horror", "dark fantasy", "gothic", "haunted", "eerie"],
    "Gaming": ["gaming", "video game", "gamer", "console"],
    "Superheroes": ["superhero", "hero", "comic book", "vigilante"],
    "Movies": ["movie", "cinema", "film", "hollywood"],
    "Music": ["music", "musician", "concert", "instrument"],
    "Sports": ["sport", "football", "cricket", "basketball", "tennis"],
    "Fitness": ["fitness", "gym", "workout", "training"],
    "Love": ["love", "romance", "heart", "couple"],
    "Aesthetic": ["aesthetic", "vintage", "cozy", "pastel"],
    "Minimalist": ["minimal", "minimalism", "simple", "clean design"],
    "AMOLED": ["amoled", "black wallpaper", "dark screen"],
    "Abstract": ["abstract", "geometric", "fluid art", "pattern"],
    "3D Art": ["3d art", "3d render", "cgi", "octane render"],
    "Digital Art": ["digital art", "concept art", "illustration"],
    "Quotes": ["quote", "typography", "inspiration", "motivational"],
    "Devotional": ["devotional", "spiritual", "temple", "divine"],
    "Festivals": ["festival", "diwali", "holi", "christmas", "new year"],
    "Seasons": ["spring", "summer", "autumn", "winter", "seasonal"],
    "Food": ["food", "coffee", "dessert", "cuisine"],
    "Fashion": ["fashion", "style", "outfit", "runway"],
    "Photography": ["photography", "portrait", "landscape photo"],
    "Technology": ["technology", "robot", "artificial intelligence", "tech"],
}
def db():
    con = sqlite3.connect(DB_PATH)
    con.row_factory = sqlite3.Row
    con.execute("""CREATE TABLE IF NOT EXISTS trends (
        id TEXT PRIMARY KEY, title TEXT NOT NULL, summary TEXT,
        source TEXT NOT NULL, category TEXT NOT NULL, prompt TEXT NOT NULL,
        discovered_at TEXT NOT NULL, source_url TEXT
    )""")
    con.execute("""CREATE TABLE IF NOT EXISTS wallpapers (
        id TEXT PRIMARY KEY, category TEXT NOT NULL, trend_title TEXT NOT NULL,
        filename TEXT NOT NULL, prompt TEXT NOT NULL, model TEXT NOT NULL,
        created_at TEXT NOT NULL, source_url TEXT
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

def latest_trend_for_category(category):
    with db() as con:
        row = con.execute(
            "SELECT title, summary, source_url FROM trends WHERE category=? "
            "ORDER BY discovered_at DESC LIMIT 1", (category,)
        ).fetchone()
    if row:
        return dict(row)
    return {
        "title": f"Fresh visual concept for {category}",
        "summary": f"Create a distinctive original wallpaper in the {category} category.",
        "source_url": "",
    }

def generate_category_wallpaper(client, category):
    trend = latest_trend_for_category(category)
    prompt = make_original_prompt(trend["title"], trend.get("summary"), category)
    prompt += (
        " Portrait smartphone wallpaper, 9:16 aspect ratio. Make the image visually "
        "striking and original. No text, letters, logos, signatures or watermark. "
        "Do not imitate an existing artwork, copyrighted character, or branded design."
    )
    response = client.models.generate_content(
        model=GEMINI_IMAGE_MODEL,
        contents=prompt,
        config=types.GenerateContentConfig(
            response_modalities=["TEXT", "IMAGE"],
            image_config=types.ImageConfig(aspect_ratio="9:16"),
        ),
    )
    image_bytes = None
    mime_type = "image/png"
    for candidate in (response.candidates or []):
        content = getattr(candidate, "content", None)
        for part in (getattr(content, "parts", None) or []):
            inline = getattr(part, "inline_data", None)
            if inline and getattr(inline, "data", None):
                image_bytes = inline.data
                mime_type = getattr(inline, "mime_type", None) or mime_type
                break
        if image_bytes:
            break
    if not image_bytes:
        raise RuntimeError("Gemini response contained no image data")
    extension = "jpg" if "jpeg" in mime_type else "png"
    wallpaper_id = uuid.uuid4().hex
    filename = f"{category.lower()}_{wallpaper_id}.{extension}"
    (WALLPAPER_DIR / filename).write_bytes(image_bytes)
    created_at = datetime.now(timezone.utc).isoformat()
    with db() as con:
        con.execute(
            "INSERT INTO wallpapers VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            (wallpaper_id, category, trend["title"], filename, prompt,
             GEMINI_IMAGE_MODEL, created_at, trend.get("source_url", ""))
        )
    return {"id": wallpaper_id, "category": category, "filename": filename,
            "url": f"/wallpaper-files/{filename}", "created_at": created_at}

def generate_hourly_batch():
    if not GEMINI_API_KEY:
        return {"status": "skipped", "reason": "GEMINI_API_KEY is not configured"}
    if not _generation_lock.acquire(blocking=False):
        return {"status": "skipped", "reason": "A generation batch is already running"}
    generated, failures = [], []
    try:
        client = genai.Client(api_key=GEMINI_API_KEY)
        for category in CATEGORY_RULES:
            try:
                generated.append(generate_category_wallpaper(client, category))
            except Exception as exc:
                failures.append({"category": category, "error": str(exc)[:400]})
        return {"status": "completed", "target": len(CATEGORY_RULES),
                "generated": len(generated), "failed": failures,
                "wallpapers": generated}
    finally:
        _generation_lock.release()

@app.on_event("startup")
def start_scheduler():
    from apscheduler.schedulers.background import BackgroundScheduler
    scheduler = BackgroundScheduler(timezone="UTC")
    scheduler.add_job(scan_feeds, "interval", minutes=SCAN_INTERVAL,
                      id="trend_scan", replace_existing=True, max_instances=1,
                      coalesce=True)
    scheduler.add_job(generate_hourly_batch, "interval", hours=1,
                      id="hourly_wallpaper_generation", replace_existing=True,
                      max_instances=1, coalesce=True)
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

@app.post("/admin/upload-wallpaper")
async def upload_wallpaper(
    authorization: str | None = Header(default=None),
    file: UploadFile = File(...),
    category: str = Form(...),
    title: str = Form(...),
    is_ai_generated: bool = Form(default=False),
):
    if not ADMIN_TOKEN or authorization != f"Bearer {ADMIN_TOKEN}":
        raise HTTPException(status_code=401, detail="Unauthorized")
    allowed = {"image/jpeg": ".jpg", "image/png": ".png", "image/webp": ".webp"}
    extension = allowed.get(file.content_type or "")
    if not extension:
        raise HTTPException(status_code=415, detail="Only JPEG, PNG and WebP images are accepted")
    category = category.strip()
    title = title.strip()
    if category not in CATEGORY_RULES or not title:
        raise HTTPException(status_code=400, detail="Choose a supported category and provide a title")
    data = await file.read(12 * 1024 * 1024 + 1)
    if not data or len(data) > 12 * 1024 * 1024:
        raise HTTPException(status_code=413, detail="Image must be between 1 byte and 12 MB")
    if not (data.startswith(b"RIFF") or data.startswith(bytes([137, 80, 78, 71])) or data.startswith(bytes([255, 216, 255]))):
        raise HTTPException(status_code=415, detail="File content does not match a supported image")
    wallpaper_id = uuid.uuid4().hex
    filename = f"{category.lower().replace(' ', '_')}_{wallpaper_id}{extension}"
    (WALLPAPER_DIR / filename).write_bytes(data)
    created_at = datetime.now(timezone.utc).isoformat()
    prompt = f"User-uploaded wallpaper: {title}"
    model = "user-uploaded-ai" if is_ai_generated else "user-uploaded"
    with db() as con:
        con.execute(
            "INSERT INTO wallpapers VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            (wallpaper_id, category, title, filename, prompt, model, created_at, "")
        )
    return {"id": wallpaper_id, "category": category, "title": title,
            "url": f"/wallpaper-files/{filename}", "created_at": created_at,
            "is_ai_generated": is_ai_generated}

def _run_video_job(job_id, prompt, image_bytes=None, mime_type=None, aspect_ratio="9:16"):
    try:
        if not GEMINI_API_KEY:
            raise RuntimeError("GEMINI_API_KEY is not configured")
        client = genai.Client(api_key=GEMINI_API_KEY)
        source_args = {"prompt": prompt}
        if image_bytes:
            source_args["image"] = types.Image(image_bytes=image_bytes, mime_type=mime_type or "image/jpeg")
        source = types.GenerateVideosSource(**source_args)
        operation = client.models.generate_videos(
            model=VIDEO_MODEL,
            source=source,
            config=types.GenerateVideosConfig(
                number_of_videos=1,
                duration_seconds=5,
                aspect_ratio=aspect_ratio,
                enhance_prompt=True,
            ),
        )
        with video_lock:
            video_jobs[job_id] = {"status": "processing", "message": "Video is rendering"}
        deadline = time.time() + 1500
        while not operation.done and time.time() < deadline:
            time.sleep(10)
            operation = client.operations.get(operation)
        if not operation.done:
            raise TimeoutError("Video generation timed out. Please try again.")
        generated = (operation.response.generated_videos or []) if operation.response else []
        if not generated:
            raise RuntimeError("The video model returned no video. Check model access and billing.")
        filename = f"{job_id}.mp4"
        output_path = VIDEO_DIR / filename
        generated[0].video.save(str(output_path))
        with video_lock:
            video_jobs[job_id] = {"status": "completed", "video_url": f"/generated-videos/{filename}", "message": "Video ready"}
    except Exception as exc:
        with video_lock:
            video_jobs[job_id] = {"status": "failed", "message": str(exc)[:500]}

@app.post("/video/generate")
async def generate_video(
    prompt: str = Form(default=""),
    image: UploadFile | None = File(default=None),
    aspect_ratio: str = Form(default="9:16"),
):
    prompt = prompt.strip()
    if not prompt and image is None:
        raise HTTPException(status_code=400, detail="Enter a prompt or upload an image")
    if len(prompt) > 1800:
        raise HTTPException(status_code=400, detail="Prompt is too long (max 1800 characters)")
    if aspect_ratio not in ("9:16", "16:9"):
        raise HTTPException(status_code=400, detail="Aspect ratio must be 9:16 or 16:9")
    image_bytes, mime_type = None, None
    if image is not None:
        mime_type = image.content_type or ""
        if mime_type not in ("image/jpeg", "image/png", "image/webp"):
            raise HTTPException(status_code=415, detail="Upload a JPG, PNG or WebP image")
        image_bytes = await image.read(12 * 1024 * 1024 + 1)
        if not image_bytes or len(image_bytes) > 12 * 1024 * 1024:
            raise HTTPException(status_code=413, detail="Image must be under 12 MB")
    job_id = uuid.uuid4().hex
    with video_lock:
        video_jobs[job_id] = {"status": "queued", "message": "Waiting to start"}
    video_executor.submit(_run_video_job, job_id, prompt, image_bytes, mime_type, aspect_ratio)
    return {"job_id": job_id, "status": "queued", "message": "Video generation queued"}

@app.get("/video/status/{job_id}")
def video_status(job_id: str):
    with video_lock:
        job = video_jobs.get(job_id)
    if not job:
        raise HTTPException(status_code=404, detail="Video job not found (server may have restarted)")
    return {"job_id": job_id, **job}

@app.get("/wallpapers")
def wallpapers(category: str | None = None, limit: int = 100):
    limit = max(1, min(limit, 300))
    with db() as con:
        if category:
            rows = con.execute(
                "SELECT * FROM wallpapers WHERE category=? ORDER BY created_at DESC LIMIT ?",
                (category, limit)).fetchall()
        else:
            rows = con.execute(
                "SELECT * FROM wallpapers ORDER BY created_at DESC LIMIT ?",
                (limit,)).fetchall()
    return [
        {
            **dict(row),
            "url": f"/wallpaper-files/{row['filename']}",
            "is_ai_generated": ("gemini" in str(row["model"]).lower() or "ai" in str(row["model"]).lower())
        }
        for row in rows
    ]

@app.post("/admin/generate-now")
def generate_now(authorization: str | None = Header(default=None)):
    if not ADMIN_TOKEN or authorization != f"Bearer {ADMIN_TOKEN}":
        raise HTTPException(status_code=401, detail="Unauthorized")
    return generate_hourly_batch()

@app.get("/generation/status")
def generation_status():
    with db() as con:
        count = con.execute("SELECT COUNT(*) FROM wallpapers").fetchone()[0]
        latest = con.execute(
            "SELECT created_at FROM wallpapers ORDER BY created_at DESC LIMIT 1"
        ).fetchone()
    return {
        "configured": bool(GEMINI_API_KEY),
        "provider": "Google Gemini",
        "model": GEMINI_IMAGE_MODEL,
        "schedule": "one wallpaper per category every hour",
        "categories": list(CATEGORY_RULES),
        "target_per_hour": len(CATEGORY_RULES) * WALLPAPERS_PER_CATEGORY_PER_HOUR,
        "saved_wallpapers": count,
        "last_generated_at": latest[0] if latest else None,
        "message": "Gemini image generation is configured." if GEMINI_API_KEY
                   else "Add GEMINI_API_KEY to the backend environment to enable image generation."
    }
