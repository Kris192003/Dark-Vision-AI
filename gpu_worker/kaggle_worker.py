"""Free Kaggle GPU worker for Dark Vision AI.

Uses a public Hugging Face Diffusers model; no image-provider API key is used.
Run this script in a Kaggle Notebook with GPU enabled. Images and manifest are
written to /kaggle/working/dark_vision_wallpapers.
"""
import hashlib
import json
import os
import re
import time
from datetime import datetime, timezone
from pathlib import Path

import feedparser
import torch
from diffusers import AutoPipelineForText2Image

MODEL_ID = os.getenv("MODEL_ID", "stabilityai/sd-turbo")
INTERVAL_SECONDS = max(600, int(os.getenv("INTERVAL_SECONDS", "600")))
OUTPUT_DIR = Path(os.getenv("OUTPUT_DIR", "/kaggle/working/dark_vision_wallpapers"))
STATE_FILE = OUTPUT_DIR / "seen_trends.json"
MANIFEST_FILE = OUTPUT_DIR / "manifest.jsonl"
FEED_URLS = [
    "https://news.google.com/rss/search?q=AI+art+OR+digital+art&hl=en-IN&gl=IN&ceid=IN:en",
    "https://news.google.com/rss/search?q=anime+art+OR+fantasy+art&hl=en-IN&gl=IN&ceid=IN:en",
    "https://news.google.com/rss/search?q=space+OR+galaxy+OR+astronomy&hl=en-IN&gl=IN&ceid=IN:en",
    "https://news.google.com/rss/search?q=supercars+OR+automotive+design&hl=en-IN&gl=IN&ceid=IN:en",
    "https://news.google.com/rss/search?q=nature+photography+OR+landscape+art&hl=en-IN&gl=IN&ceid=IN:en",
]

CATEGORY_RULES = {
    "Anime": ["anime", "manga", "animation"],
    "Nature": ["nature", "forest", "mountain", "ocean", "flower", "wildlife"],
    "Galaxy": ["space", "galaxy", "nebula", "planet", "cosmic", "astronomy"],
    "Cars": ["car", "automotive", "supercar", "motorcycle", "racing"],
    "Luxury": ["luxury", "architecture", "interior", "fashion", "watch"],
    "Fantasy": ["fantasy", "dragon", "mythical", "magic", "surreal"],
    "Horror": ["horror", "gothic", "haunted", "dark fantasy"],
    "Minimalist": ["minimal", "minimalism", "abstract", "geometric"],
    "Technology": ["technology", "robot", "cyber", "AI", "futuristic"],
}

def classify(text):
    text = text.lower()
    scores = {name: sum(word.lower() in text for word in words)
              for name, words in CATEGORY_RULES.items()}
    category = max(scores, key=scores.get)
    return category if scores[category] else "Explore"

def make_prompt(title, category):
    subject = re.sub(r"[^a-zA-Z0-9 ,.'-]", " ", title)
    subject = re.sub(r"\s+", " ", subject).strip()[:180]
    style = {
        "Anime": "premium cinematic anime illustration, expressive atmosphere",
        "Nature": "photorealistic nature photography, atmospheric depth",
        "Galaxy": "spectacular deep-space nebula, celestial lighting, cosmic scale",
        "Cars": "premium automotive concept photography, dramatic studio lighting",
        "Luxury": "luxury editorial design, refined materials, elegant composition",
        "Fantasy": "epic fantasy environment, intricate details, magical lighting",
        "Horror": "dark cinematic gothic atmosphere, eerie fog, dramatic shadows",
        "Minimalist": "minimal abstract composition, elegant geometry, refined palette",
        "Technology": "futuristic sci-fi concept art, precise details, luminous accents",
        "Explore": "premium imaginative digital artwork, cinematic lighting",
    }.get(category, "premium imaginative digital artwork")
    return (
        f"Create an original smartphone wallpaper inspired by the broad topic: {subject}. "
        f"{style}. Strong focal subject, balanced composition, rich but tasteful colours, "
        "high detail, beautiful lighting, portrait orientation, no text, no letters, "
        "no logos, no watermark. Do not depict or imitate a specific copyrighted character, "
        "artist, existing image, or branded design."
    )

def load_seen():
    if STATE_FILE.exists():
        try:
            return set(json.loads(STATE_FILE.read_text(encoding="utf-8")))
        except Exception:
            pass
    return set()

def save_seen(seen):
    STATE_FILE.write_text(json.dumps(sorted(seen)), encoding="utf-8")

def collect_candidates(seen):
    candidates = []
    for url in FEED_URLS:
        feed = feedparser.parse(url)
        for entry in feed.entries[:20]:
            title = (entry.get("title") or "").strip()
            if not title:
                continue
            key = hashlib.sha256(title.lower().encode("utf-8")).hexdigest()
            if key not in seen:
                candidates.append((key, title, entry.get("link", "")))
    return candidates

def main():
    if not torch.cuda.is_available():
        raise RuntimeError("No GPU detected. In Kaggle: Settings > Accelerator > GPU.")
    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)
    print("Loading public model:", MODEL_ID)
    pipe = AutoPipelineForText2Text2Image.from_pretrained if False else None
    pipe = AutoPipelineForText2Image.from_pretrained(
        MODEL_ID, torch_dtype=torch.float16, variant="fp16"
    )
    pipe.to("cuda")
    try:
        pipe.enable_attention_slicing()
    except Exception:
        pass

    seen = load_seen()
    print("Dark Vision AI worker is running. One new wallpaper is attempted every 10 minutes.")
    while True:
        started = time.time()
        candidates = collect_candidates(seen)
        if not candidates:
            print("No unseen trend headlines found; waiting for next scan.")
        else:
            key, title, source_url = candidates[0]
            category = classify(title)
            prompt = make_prompt(title, category)
            try:
                result = pipe(
                    prompt=prompt,
                    num_inference_steps=2,
                    guidance_scale=0.0,
                    height=768,
                    width=512,
                )
                image = result.images[0]
                stamp = datetime.now(timezone.utc).strftime("%Y%m%d_%H%M%S")
                filename = f"{category.lower()}_{stamp}_{key[:8]}.jpg"
                image_path = OUTPUT_DIR / filename
                image.save(image_path, format="JPEG", quality=95, optimize=True)
                record = {
                    "filename": filename,
                    "category": category,
                    "trend_title": title,
                    "source_url": source_url,
                    "prompt": prompt,
                    "model": MODEL_ID,
                    "created_at": datetime.now(timezone.utc).isoformat(),
                }
                with MANIFEST_FILE.open("a", encoding="utf-8") as f:
                    f.write(json.dumps(record, ensure_ascii=False) + "\n")
                seen.add(key)
                save_seen(seen)
                print("Wallpaper saved:", image_path)
            except Exception as exc:
                print("Generation failed; trend will be retried next cycle:", repr(exc))

        elapsed = time.time() - started
        time.sleep(max(5, INTERVAL_SECONDS - elapsed))

if __name__ == "__main__":
    main()
