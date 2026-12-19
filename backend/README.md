# Trend discovery backend

This service periodically reads RSS metadata from feeds you explicitly configure, deduplicates entries, assigns categories and produces original wallpaper prompts. It does not download or republish source images.

## Run
- Use Python 3.11+
- Install `requirements.txt`
- Copy `.env.example` to `.env` and configure `TREND_RSS_FEEDS` with RSS URLs whose terms permit automated retrieval.
- Set a strong `ADMIN_TOKEN`.
- Add `GEMINI_API_KEY` to the backend host's private environment/secrets (never commit the real key). The default image model is `gemini-3.1-flash-image`.
- Start with `uvicorn app:app --host 0.0.0.0 --port 8000`.

The default trend scan interval is every 60 minutes (configurable with `SCAN_INTERVAL_MINUTES`, minimum 1 minute). The target generation plan is one wallpaper per category per hourly cycle across the nine configured categories (9 wallpapers/hour, 216/day), controlled by `WALLPAPERS_PER_CATEGORY_PER_HOUR`. The service stores trend metadata and generated wallpaper records in SQLite. It exposes `/trends`, `/health`, `/wallpapers`, `/generation/status`, a protected manual scan endpoint and a protected `/admin/generate-now` endpoint. Gemini generation is scheduled hourly and attempts one wallpaper for each of the nine categories (9/hour target). A failed category does not stop the remaining categories.

## Important limitations
- This is an initial RSS-based trend collector, not a universal web scraper.
- Add source adapters only for websites/APIs that permit automated access. Respect robots.txt, terms, rate limits, attribution and copyright.
- It analyses trend metadata and generates original prompts. It does not copy wallpaper images from websites.
- Gemini image generation requires a valid API key, model access, available quota and any required billing setup. Nine images per hour is a target, not a guarantee; model latency, quotas, rate limits, safety responses and service availability can reduce output. Check current Gemini pricing and limits before enabling a 216-image/day workload.
- Generated files are saved to `WALLPAPER_OUTPUT_DIR` (default `generated_wallpapers`). Use persistent disk/object storage in deployment; ephemeral hosting files can be lost on restart.
- The `/wallpapers` endpoint lists saved records and each record's `url` points to the backend image file. The Android app still needs to be wired to this API before images appear in its gallery.
- Keep the API key on the server, never in the Android APK or source control.
- For continuous scans while the Android app is closed, deploy this backend on an always-on server or scheduled worker. A phone-only background task cannot reliably run 24/7.
